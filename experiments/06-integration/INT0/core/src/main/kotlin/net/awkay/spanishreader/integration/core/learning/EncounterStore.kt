package net.awkay.spanishreader.integration.core.learning

import android.content.ContentValues
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus

/**
 * Durable encounter state for one exact `lexical_unit_id`.
 *
 * The display projection is computed from three independent facts, never from a
 * cached "current level":
 *
 * 1. the manual status (`saved_words.status`) — the only thing that can assign
 *    PINNED or KNOWN;
 * 2. the current learning epoch (`learning_epochs.epoch`) — bumped by a confirmed
 *    translation or a promotion in the same transaction as the lookup event;
 * 3. the number of distinct qualified sentences recorded in that epoch.
 *
 * Nothing in this layer writes `saved_words` except the existing status
 * transitions, so decay can never assign KNOWN or move `updated_at`.
 */
data class EncounterState(
    val lexicalUnitId: String,
    val epoch: Int,
    val encounterCount: Int,
    val status: SavedWordStatus?,
) {
    val intensity: LearningIntensity
        get() = DecayPolicy.intensityFor(encounterCount, status)

    val collectsEncounters: Boolean
        get() = DecayPolicy.accumulatesEncounters(status)
}

/** Result of one attempted durable encounter insert. */
sealed interface EncounterWrite {
    /** A row was inserted in this transaction. */
    data class Inserted(val state: EncounterState) : EncounterWrite

    /** The row already existed: an idempotent retry, never a second encounter. */
    data class Duplicate(val state: EncounterState) : EncounterWrite

    /**
     * The claim was rejected because the durable evidence did not support it. The
     * caller must drop the candidate instead of retrying with adjusted values.
     */
    data class Rejected(val reason: RejectReason) : EncounterWrite
}

enum class RejectReason {
    /** The exact unit is not part of the saved collection (or is FORM_ONLY/absent). */
    UNKNOWN_UNIT,

    /** The unit is PINNED, so its marking must not accumulate encounters. */
    NOT_ACCUMULATING,

    /** The document/block revision or the stored block text hash no longer matches. */
    STALE_REVISION,

    /** The lookup event no longer proves the claimed unit and range. */
    EVIDENCE_MISMATCH,

    /** The expected epoch is not the stored epoch: a reset happened in between. */
    STALE_EPOCH,

    /** The sentence is the one that contained the lookup which started this cycle. */
    RESET_SENTENCE,
}

/**
 * Transactional epoch/encounter storage.
 *
 * Public operations open one SQLite transaction each. The `*Locked` operations are
 * for callers that already hold one — the repository uses them to reset an epoch in
 * the very same transaction that commits a lookup or a promotion.
 */
class EncounterStore(private val db: SQLiteDatabase) {

    // ---------------------------------------------------------------- epochs

    /**
     * Starts a new decay cycle for [lexicalUnitId]. Must be called inside the
     * transaction that records the confirmed lookup or promotion.
     *
     * Idempotency is keyed on the event: saving the same committed event again can
     * never start a second cycle, which is what makes the reset idempotent. A
     * different event always advances the epoch.
     *
     * [resetBlockId]/[resetSentenceStartUtf16]/[resetSentenceEndUtf16] identify the
     * sentence that contained the lookup. The frozen policy says that sentence is
     * not an encounter of the new cycle.
     */
    fun resetEpochForEvent(
        lexicalUnitId: String,
        lookupEventId: String,
        resetBlockId: String?,
        resetSentenceStartUtf16: Int?,
        resetSentenceEndUtf16: Int?,
    ): EncounterState? = inTransaction {
        resetEpochLocked(
            lexicalUnitId, lookupEventId, resetBlockId,
            resetSentenceStartUtf16, resetSentenceEndUtf16,
        )
    }

    /** [resetEpochForEvent] for an already open transaction. */
    fun resetEpochLocked(
        lexicalUnitId: String,
        lookupEventId: String,
        resetBlockId: String?,
        resetSentenceStartUtf16: Int?,
        resetSentenceEndUtf16: Int?,
    ): EncounterState? {
        val status = savedStatus(lexicalUnitId) ?: return null
        val current = epochRow(lexicalUnitId)
        if (current != null && current.resetEventId == lookupEventId) {
            return state(lexicalUnitId, current.epoch, status)
        }
        val nextEpoch = (current?.epoch ?: 0) + 1
        val values = ContentValues().apply {
            put("lexical_unit_id", lexicalUnitId)
            put("epoch", nextEpoch)
            put("reset_event_id", lookupEventId)
            put("reset_block_id", resetBlockId)
            put("reset_sentence_start_utf16", resetSentenceStartUtf16)
            put("reset_sentence_end_utf16", resetSentenceEndUtf16)
        }
        if (current == null) {
            db.insertOrThrow("learning_epochs", null, values)
        } else {
            val updated = db.update("learning_epochs", values, "lexical_unit_id = ?", arrayOf(lexicalUnitId))
            require(updated == 1) { "epoch reset lost its row" }
        }
        return state(lexicalUnitId, nextEpoch, status)
    }

    /**
     * Creates epoch=0 for a saved unit that has no cycle yet. Called from the two
     * places that can save a unit (a direct resolved display and a promotion), so a
     * new unit never lacks an epoch row.
     */
    fun ensureEpochLocked(lexicalUnitId: String): EncounterState? {
        val status = savedStatus(lexicalUnitId) ?: return null
        var epoch = epochRow(lexicalUnitId)
        if (epoch == null) {
            db.insertWithOnConflict(
                "learning_epochs", null,
                ContentValues().apply {
                    put("lexical_unit_id", lexicalUnitId)
                    put("epoch", 0)
                    putNull("reset_event_id")
                    putNull("reset_block_id")
                    putNull("reset_sentence_start_utf16")
                    putNull("reset_sentence_end_utf16")
                },
                SQLiteDatabase.CONFLICT_IGNORE,
            )
            epoch = epochRow(lexicalUnitId)
        }
        return state(lexicalUnitId, epoch?.epoch ?: 0, status)
    }

    /** Backfill used by the v1 -> v2 migration. */
    fun seedMissingEpochsLocked() {
        db.execSQL(
            "INSERT INTO learning_epochs (lexical_unit_id, epoch, reset_event_id, " +
                "reset_block_id, reset_sentence_start_utf16, reset_sentence_end_utf16) " +
                "SELECT lexical_unit_id, 0, NULL, NULL, NULL, NULL FROM saved_words " +
                "WHERE lexical_unit_id NOT IN (SELECT lexical_unit_id FROM learning_epochs)",
        )
    }

    /**
     * The current display state of one unit: the epoch, the number of distinct
     * qualified sentences inside it and the manual status. Null when the id is not
     * part of the saved collection.
     */
    fun stateOf(lexicalUnitId: String): EncounterState? {
        val status = savedStatus(lexicalUnitId) ?: return null
        val epoch = epochRow(lexicalUnitId)?.epoch ?: 0
        return state(lexicalUnitId, epoch, status)
    }

    /** Batch form for the visible projection; one statement, no N+1. */
    fun statesOf(lexicalUnitIds: Collection<String>): Map<String, EncounterState> {
        if (lexicalUnitIds.isEmpty()) return emptyMap()
        val ids = lexicalUnitIds.toSet().toList()
        val result = LinkedHashMap<String, EncounterState>(ids.size)
        val placeholders = ids.joinToString(",") { "?" }
        db.rawQuery(
            """SELECT s.lexical_unit_id, s.status,
                      COALESCE(e.epoch, 0) AS epoch,
                      (SELECT COUNT(*) FROM learning_encounters c
                        WHERE c.lexical_unit_id = s.lexical_unit_id
                          AND c.epoch = COALESCE(e.epoch, 0)) AS encounters
               FROM saved_words s
               LEFT JOIN learning_epochs e ON e.lexical_unit_id = s.lexical_unit_id
               WHERE s.lexical_unit_id IN ($placeholders)""",
            ids.toTypedArray(),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0)
                val status = runCatching { SavedWordStatus.valueOf(cursor.getString(1)) }.getOrNull()
                result[id] = EncounterState(id, cursor.getInt(2), cursor.getInt(3), status)
            }
        }
        return result
    }

    /**
     * Committed RESOLVED occurrences of [lexicalUnitId] inside one sentence of one
     * block. This is the only identity source the qualified path accepts: no lemma,
     * surface, gloss or previously unknown word is ever inferred.
     */
    fun evidenceEvents(
        documentId: String,
        lexicalUnitId: String,
        blockId: String,
        sentenceStartUtf16: Int,
        sentenceEndUtf16: Int,
    ): List<EncounterEvidence> {
        val result = mutableListOf<EncounterEvidence>()
        db.rawQuery(
            """SELECT e.id, e.block_text_hash, e.token_start_utf16, e.token_end_utf16,
                      e.resolution, e.display_committed, e.lexical_unit_id
               FROM lookup_events e
               WHERE e.document_id = ?
                 AND e.block_id = ?
                 AND e.display_committed = 1
                 AND e.resolution = 'RESOLVED'
                 AND e.lexical_unit_id = ?
                 AND e.token_start_utf16 >= ?
                 AND e.token_end_utf16 <= ?
               ORDER BY e.occurred_at, e.id""",
            arrayOf(
                documentId, blockId, lexicalUnitId,
                sentenceStartUtf16.toString(), sentenceEndUtf16.toString(),
            ),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += EncounterEvidence(
                    eventId = cursor.getString(0),
                    blockTextHash = cursor.getString(1),
                    tokenStartUtf16 = cursor.getInt(2),
                    tokenEndUtf16 = cursor.getInt(3),
                    resolution = cursor.getString(4),
                    displayCommitted = cursor.getInt(5) != 0,
                    lexicalUnitId = cursor.getString(6),
                )
            }
        }
        return result
    }

    /**
     * All sentences that already carry durable evidence for [lexicalUnitId], in any
     * epoch. Deduplication survives a decay reset: the same sentence of the same unit
     * is only ever stored once. Used to seed the tracker's `spent` set after a reopen,
     * so a restart cannot even attempt the same sentence again.
     */
    fun committedSentenceKeys(lexicalUnitId: String): Set<String> {
        val result = mutableSetOf<String>()
        db.rawQuery(
            "SELECT block_id, sentence_start_utf16, sentence_end_utf16 " +
                "FROM learning_encounters WHERE lexical_unit_id = ?",
            arrayOf(lexicalUnitId),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += "${lexicalUnitId}|${cursor.getString(0)}|" +
                    "${cursor.getInt(1)}|${cursor.getInt(2)}"
            }
        }
        return result
    }

    // ------------------------------------------------------------ encounters

    /**
     * Records one qualified encounter, or reports why it cannot be recorded.
     *
     * The check-and-insert runs in one transaction and re-reads the state the caller
     * assumed:
     *  - the exact unit must be saved (no FORM_ONLY, no guess);
     *  - its status must accumulate (PINNED does not);
     *  - the stored epoch must equal [expectedEpoch] (a reset in between wins);
     *  - the block revision/hash must still match the stored block text;
     *  - a committed RESOLVED event for the exact unit must cover the sentence;
     *  - the sentence must not be the reset sentence of this epoch;
     *  - the canonical key must not already exist.
     */
    fun recordEncounter(
        key: SentenceKey,
        evidenceLookupEventId: String,
        expectedEpoch: Int,
        recordedAt: Long,
    ): EncounterWrite = inTransaction {
        recordEncounterLocked(key, evidenceLookupEventId, expectedEpoch, recordedAt)
    }

    /** [recordEncounter] for an already open transaction. */
    fun recordEncounterLocked(
        key: SentenceKey,
        evidenceLookupEventId: String,
        expectedEpoch: Int,
        recordedAt: Long,
    ): EncounterWrite {
        val status = savedStatus(key.lexicalUnitId)
            ?: return EncounterWrite.Rejected(RejectReason.UNKNOWN_UNIT)
        if (!DecayPolicy.accumulatesEncounters(status)) {
            return EncounterWrite.Rejected(RejectReason.NOT_ACCUMULATING)
        }
        val epoch = epochRow(key.lexicalUnitId)?.epoch ?: 0
        if (epoch != expectedEpoch) {
            return EncounterWrite.Rejected(RejectReason.STALE_EPOCH)
        }
        val reset = resetSentenceOf(key.lexicalUnitId)
        if (reset != null && reset.blockId == key.blockId &&
            reset.sentenceStartUtf16 == key.sentenceStartUtf16 &&
            reset.sentenceEndUtf16 == key.sentenceEndUtf16
        ) {
            return EncounterWrite.Rejected(RejectReason.RESET_SENTENCE)
        }
        val block = db.rawQuery(
            "SELECT ordinal, block_text_hash, text, document_id FROM document_blocks " +
                "WHERE document_id = ? AND block_id = ?",
            arrayOf(key.documentId, key.blockId),
        ).use { cursor ->
            if (!cursor.moveToFirst()) null else StoredBlockRow(
                ordinal = cursor.getInt(0),
                blockTextHash = cursor.getString(1),
                text = cursor.getString(2),
                documentId = cursor.getString(3),
            )
        } ?: return EncounterWrite.Rejected(RejectReason.STALE_REVISION)
        if (block.ordinal != key.blockOrdinal || block.blockTextHash != key.blockTextHash) {
            return EncounterWrite.Rejected(RejectReason.STALE_REVISION)
        }
        if (!EncounterIdentity.matchesBlock(block.text, block.ordinal, block.blockTextHash, key)) {
            return EncounterWrite.Rejected(RejectReason.STALE_REVISION)
        }
        val documentRevision = db.rawQuery(
            "SELECT content_hash, document_model_version, blocks_revision " +
                "FROM documents WHERE id = ?",
            arrayOf(key.documentId),
        ).use { cursor ->
            if (!cursor.moveToFirst()) null else Triple(
                cursor.getString(0), cursor.getString(1), cursor.getInt(2),
            )
        }
        if (documentRevision == null ||
            documentRevision.first != key.contentHash ||
            documentRevision.second != key.documentModelVersion ||
            documentRevision.third != key.blocksRevision
        ) {
            return EncounterWrite.Rejected(RejectReason.STALE_REVISION)
        }
        val evidence = db.rawQuery(
            "SELECT lexical_unit_id, resolution, display_committed, block_text_hash, " +
                "token_start_utf16, token_end_utf16 " +
                "FROM lookup_events WHERE id = ? AND document_id = ? AND block_id = ?",
            arrayOf(evidenceLookupEventId, key.documentId, key.blockId),
        ).use { cursor ->
            if (!cursor.moveToFirst()) null else EncounterEvidence(
                eventId = evidenceLookupEventId,
                blockTextHash = cursor.getString(3),
                tokenStartUtf16 = cursor.getInt(4),
                tokenEndUtf16 = cursor.getInt(5),
                resolution = cursor.getString(1),
                displayCommitted = cursor.getInt(2) != 0,
                lexicalUnitId = cursor.getString(0),
            )
        } ?: return EncounterWrite.Rejected(RejectReason.EVIDENCE_MISMATCH)
        val rangeInsideSentence =
            evidence.tokenStartUtf16 >= key.sentenceStartUtf16 &&
                evidence.tokenEndUtf16 <= key.sentenceEndUtf16 &&
                evidence.tokenEndUtf16 > evidence.tokenStartUtf16
        if (!rangeInsideSentence) {
            return EncounterWrite.Rejected(RejectReason.EVIDENCE_MISMATCH)
        }
        if (!EncounterIdentity.evidenceSupports(
                eventUnitId = evidence.lexicalUnitId,
                eventResolution = evidence.resolution,
                eventDisplayCommitted = evidence.displayCommitted,
                eventBlockId = key.blockId,
                eventBlockTextHash = evidence.blockTextHash,
                eventRangeContainsSentence = rangeInsideSentence,
                key = key,
            )
        ) {
            return EncounterWrite.Rejected(RejectReason.EVIDENCE_MISMATCH)
        }
        val duplicate = db.rawQuery(
            "SELECT 1 FROM learning_encounters WHERE lexical_unit_id = ? AND sentence_key = ?",
            arrayOf(key.lexicalUnitId, key.digest),
        ).use { cursor -> cursor.moveToFirst() }
        if (duplicate) {
            return EncounterWrite.Duplicate(state(key.lexicalUnitId, epoch, status))
        }
        // A different epoch can legitimately hold the same sentence, so uniqueness is
        // (lexical_unit_id, sentence_key) across all cycles: one sentence is one
        // encounter for the unit, regardless of how often the cycle resets.
        val inserted = try {
            db.insertWithOnConflict(
                "learning_encounters", null,
                ContentValues().apply {
                    put("lexical_unit_id", key.lexicalUnitId)
                    put("sentence_key", key.digest)
                    put("epoch", epoch)
                    put("content_hash", key.contentHash)
                    put("document_model_version", key.documentModelVersion)
                    put("blocks_revision", key.blocksRevision)
                    put("document_id", key.documentId)
                    put("block_id", key.blockId)
                    put("block_ordinal", key.blockOrdinal)
                    put("block_text_hash", key.blockTextHash)
                    put("sentence_start_utf16", key.sentenceStartUtf16)
                    put("sentence_end_utf16", key.sentenceEndUtf16)
                    put("evidence_lookup_event_id", evidenceLookupEventId)
                    put("recorded_at", recordedAt)
                },
                SQLiteDatabase.CONFLICT_IGNORE,
            )
        } catch (error: SQLiteConstraintException) {
            -1L
        }
        val next = state(key.lexicalUnitId, epoch, status)
        return if (inserted == -1L) EncounterWrite.Duplicate(next) else EncounterWrite.Inserted(next)
    }

    /** Batch projection for visible candidates: unit id -> current intensity. */
    fun intensities(lexicalUnitIds: Collection<String>): Map<String, LearningIntensity> =
        statesOf(lexicalUnitIds).mapValues { (_, value) -> value.intensity }

    /** The sentence that contained the lookup which started the current cycle. */
    fun resetSentenceOf(lexicalUnitId: String): ResetSentence? =
        db.rawQuery(
            "SELECT epoch, reset_event_id, reset_block_id, reset_sentence_start_utf16, " +
                "reset_sentence_end_utf16 FROM learning_epochs WHERE lexical_unit_id = ?",
            arrayOf(lexicalUnitId),
        ).use { cursor ->
            if (!cursor.moveToFirst() || cursor.isNull(2)) {
                null
            } else {
                val start = if (cursor.isNull(3)) null else cursor.getInt(3)
                val end = if (cursor.isNull(4)) null else cursor.getInt(4)
                if (start == null || end == null) {
                    null
                } else {
                    ResetSentence(
                        epoch = cursor.getInt(0),
                        resetEventId = if (cursor.isNull(1)) null else cursor.getString(1),
                        blockId = cursor.getString(2),
                        sentenceStartUtf16 = start,
                        sentenceEndUtf16 = end,
                    )
                }
            }
        }

    // --------------------------------------------------------------- helpers

    private fun <T> inTransaction(block: () -> T): T {
        if (db.inTransaction()) return block()
        db.beginTransaction()
        try {
            val value = block()
            db.setTransactionSuccessful()
            return value
        } finally {
            db.endTransaction()
        }
    }

    private fun savedStatus(lexicalUnitId: String): SavedWordStatus? =
        db.rawQuery(
            "SELECT status FROM saved_words WHERE lexical_unit_id = ?",
            arrayOf(lexicalUnitId),
        ).use { cursor ->
            if (!cursor.moveToFirst()) null
            else runCatching { SavedWordStatus.valueOf(cursor.getString(0)) }.getOrNull()
        }

    private fun epochRow(lexicalUnitId: String): EpochRow? =
        db.rawQuery(
            "SELECT epoch, reset_event_id FROM learning_epochs WHERE lexical_unit_id = ?",
            arrayOf(lexicalUnitId),
        ).use { cursor ->
            if (!cursor.moveToFirst()) null else EpochRow(
                epoch = cursor.getInt(0),
                resetEventId = if (cursor.isNull(1)) null else cursor.getString(1),
            )
        }

    private fun state(lexicalUnitId: String, epoch: Int, status: SavedWordStatus?): EncounterState {
        val count = db.rawQuery(
            "SELECT COUNT(*) FROM learning_encounters WHERE lexical_unit_id = ? AND epoch = ?",
            arrayOf(lexicalUnitId, epoch.toString()),
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }
        return EncounterState(lexicalUnitId, epoch, count, status)
    }

    private data class EpochRow(val epoch: Int, val resetEventId: String?)

    private data class StoredBlockRow(
        val ordinal: Int,
        val blockTextHash: String,
        val text: String,
        val documentId: String,
    )
}

/** One committed RESOLVED lookup occurrence that can stand as identity evidence. */
data class EncounterEvidence(
    val eventId: String,
    val blockTextHash: String,
    val tokenStartUtf16: Int,
    val tokenEndUtf16: Int,
    val resolution: String,
    val displayCommitted: Boolean,
    val lexicalUnitId: String?,
)

/** The sentence that contained the lookup which started the current cycle. */
data class ResetSentence(
    val epoch: Int,
    val resetEventId: String?,
    val blockId: String,
    val sentenceStartUtf16: Int,
    val sentenceEndUtf16: Int,
)
