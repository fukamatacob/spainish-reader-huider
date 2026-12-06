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
    /**
     * The automatic level for this cycle. Decay never assigns KNOWN, so this is the
     * level a reactivated marking decays through while KNOWN stays stored.
     */
    val automaticIntensity: LearningIntensity
        get() = DecayPolicy.automaticIntensity(encounterCount)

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
    /** The exact unit is not part of the saved collection (or is not a confirmed kind). */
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

    /** The exact span carries more than one value, or an unresolved ambiguity. */
    AMBIGUOUS_IDENTITY,
}

/**
 * Identity facts for one exact UTF-16 span, gathered without collapsing conflicts.
 *
 * [unitIds] holds every unit a committed RESOLVED event attributes to the span;
 * [hasUnresolvedAmbiguity] is true when the span also carries an ambiguous display
 * that was never promoted. A qualifying candidate exists only when exactly one unit
 * is present and no unresolved ambiguity remains.
 */
data class SpanIdentity(
    val unitIds: Set<String>,
    val hasUnresolvedAmbiguity: Boolean,
    val blockedByUnitKind: Boolean,
) {
    /** The single confirmed unit of this span, or null when it is not addressable. */
    val unitId: String?
        get() = if (unitIds.size == 1 && !hasUnresolvedAmbiguity && !blockedByUnitKind) {
            unitIds.single()
        } else {
            null
        }

    val isConflict: Boolean
        get() = unitIds.size > 1 || blockedByUnitKind
}

/**
 * One confirmed, unambiguous occurrence with the epoch and evidence that were valid
 * when it was indexed. Both travel with the candidate so a reset between
 * qualification and write is rejected transactionally rather than absorbed.
 */
data class ConfirmedEncounterSource(
    val lexicalUnitId: String,
    val blockId: String,
    val tokenStartUtf16: Int,
    val tokenEndUtf16: Int,
    val expectedEpoch: Int,
    val evidenceLookupEventId: String,
)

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
     * never start a second cycle. A different event always advances the epoch.
     *
     * [resetBlockId]/[resetSentenceStartUtf16]/[resetSentenceEndUtf16] identify the
     * sentence that contained the lookup. The frozen policy says that sentence is
     * not an encounter of the new cycle; for a migrated epoch 0 the same information
     * is derived from history (see [historicalResetSentences]).
     */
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
            val updated = db.update(
                "learning_epochs", values, "lexical_unit_id = ?", arrayOf(lexicalUnitId),
            )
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

    // -------------------------------------------------------------- identity

    /**
     * One row per distinct exact span of this document with every identity that
     * committed evidence attributes to it. Nothing is collapsed: two units on one
     * span, or a resolved event next to an unresolved ambiguity, stay visible as a
     * conflict so the caller can refuse to qualify it.
     */
    fun spanIdentities(documentId: String): Map<Span, SpanIdentity> {
        val unitIds = LinkedHashMap<Span, MutableSet<String>>()
        val unresolved = mutableSetOf<Span>()
        val badKind = mutableSetOf<Span>()
        db.rawQuery(
            """SELECT e.block_id, e.token_start_utf16, e.token_end_utf16,
                      e.display_resolution, e.resolution, e.lexical_unit_id, l.unit_kind
               FROM lookup_events e
               LEFT JOIN lexical_units l ON l.id = e.lexical_unit_id
               WHERE e.document_id = ? AND e.display_committed = 1""",
            arrayOf(documentId),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val span = Span(cursor.getString(0), cursor.getInt(1), cursor.getInt(2))
                val finalResolution = cursor.getString(4)
                val unitId = if (cursor.isNull(5)) null else cursor.getString(5)
                val unitKind = if (cursor.isNull(6)) null else cursor.getString(6)
                if (finalResolution == EncounterIdentity.CONFIRMED_RESOLUTION && unitId != null) {
                    unitIds.getOrPut(span) { mutableSetOf() } += unitId
                    if (unitKind != EncounterIdentity.CONFIRMED_UNIT_KIND) badKind += span
                } else {
                    // An event that is still ambiguous after any promotion is an
                    // unresolved identity on this span, whatever it displayed first.
                    unresolved += span
                }
            }
        }
        val result = LinkedHashMap<Span, SpanIdentity>()
        (unitIds.keys + unresolved).forEach { span ->
            val units = unitIds[span].orEmpty()
            result[span] = SpanIdentity(
                unitIds = units,
                hasUnresolvedAmbiguity = span in unresolved,
                blockedByUnitKind = span in badKind,
            )
        }
        return result
    }

    /** One exact block-local occurrence. */
    data class Span(val blockId: String, val startUtf16: Int, val endUtf16: Int)

    /**
     * Confirmed occurrences of every saved unit in this document, each with the epoch
     * and the single evidence event that were valid at read time.
     *
     * A span carrying conflicting values, an unresolved ambiguity, a non-confirmed
     * unit kind or more than one candidate evidence event is excluded instead of being
     * attributed to a guessed unit.
     */
    fun confirmedEncounterSources(documentId: String): List<ConfirmedEncounterSource> {
        val identities = spanIdentities(documentId)
        val result = mutableListOf<ConfirmedEncounterSource>()
        identities.forEach { (span, identity) ->
            val unitId = identity.unitId ?: return@forEach
            val epoch = epochRow(unitId)?.epoch ?: 0
            val status = savedStatus(unitId) ?: return@forEach
            if (!DecayPolicy.accumulatesEncounters(status)) return@forEach
            // Several committed RESOLVED events for the same unit and the same exact span
            // are one identity confirmed more than once, not a conflict. Pick the latest
            // confirmation deterministically: the same row every time, independent of
            // SQLite row order.
            val evidence = evidenceEventsForSpan(documentId, span, unitId)
            val evidenceEventId = evidence.maxWithOrNull(
                compareBy<EncounterEvidence> { it.confirmedAt }.thenBy { it.eventId },
            )?.eventId ?: return@forEach
            result += ConfirmedEncounterSource(
                lexicalUnitId = unitId,
                blockId = span.blockId,
                tokenStartUtf16 = span.startUtf16,
                tokenEndUtf16 = span.endUtf16,
                expectedEpoch = epoch,
                evidenceLookupEventId = evidenceEventId,
            )
        }
        return result
    }

    /**
     * Committed RESOLVED events of [lexicalUnitId] inside one exact span of one block.
     * Returned in a deterministic order so "the single evidence event" is never
     * ambiguous.
     */
    private fun evidenceEventsForSpan(
        documentId: String,
        span: Span,
        lexicalUnitId: String,
    ): List<EncounterEvidence> {
        val result = mutableListOf<EncounterEvidence>()
        db.rawQuery(
            """SELECT e.id, e.block_text_hash, e.token_start_utf16, e.token_end_utf16,
                      e.resolution, e.display_committed, e.lexical_unit_id,
                      COALESCE(
                          CASE e.resolution_source
                              WHEN 'USER_SELECTED' THEN e.selected_at
                              ELSE e.occurred_at
                          END,
                          e.occurred_at) AS confirmed_at
               FROM lookup_events e
               WHERE e.document_id = ?
                 AND e.block_id = ?
                 AND e.token_start_utf16 = ?
                 AND e.token_end_utf16 = ?
                 AND e.display_committed = 1
                 AND e.resolution = 'RESOLVED'
                 AND e.lexical_unit_id = ?
               ORDER BY confirmed_at, e.id""",
            arrayOf(
                documentId, span.blockId,
                span.startUtf16.toString(), span.endUtf16.toString(), lexicalUnitId,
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
                    confirmedAt = cursor.getLong(7),
                )
            }
        }
        return result
    }

    /**
     * All sentences that already carry durable evidence for [lexicalUnitId], in any
     * epoch. Deduplication survives a decay reset: the same sentence of the same unit
     * is only ever stored once.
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
     * The check-and-insert runs in one transaction and re-verifies everything the
     * caller assumed: exact unit and kind, accumulating status, the epoch captured at
     * qualification, the stored epoch, the document revision, the stored block text,
     * the exact segmenter bounds, the single evidence event, the absence of a
     * conflicting same-span identity, the reset sentence and the canonical key.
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
        val live = db.rawQuery(
            "SELECT 1 FROM documents WHERE id = ? AND deleted_at IS NULL", arrayOf(key.documentId),
        ).use { it.moveToFirst() }
        if (!live) return EncounterWrite.Rejected(RejectReason.STALE_REVISION)
        val status = savedStatus(key.lexicalUnitId)
            ?: return EncounterWrite.Rejected(RejectReason.UNKNOWN_UNIT)
        if (!DecayPolicy.accumulatesEncounters(status)) {
            return EncounterWrite.Rejected(RejectReason.NOT_ACCUMULATING)
        }
        if (unitKind(key.lexicalUnitId) != EncounterIdentity.CONFIRMED_UNIT_KIND) {
            return EncounterWrite.Rejected(RejectReason.UNKNOWN_UNIT)
        }
        // The epoch the caller qualified against, not whatever is stored now.
        val epoch = epochRow(key.lexicalUnitId)?.epoch ?: 0
        if (epoch != expectedEpoch) {
            return EncounterWrite.Rejected(RejectReason.STALE_EPOCH)
        }
        val block = db.rawQuery(
            "SELECT ordinal, block_text_hash, text FROM document_blocks " +
                "WHERE document_id = ? AND block_id = ?",
            arrayOf(key.documentId, key.blockId),
        ).use { cursor ->
            if (!cursor.moveToFirst()) null else StoredBlockRow(
                ordinal = cursor.getInt(0),
                blockTextHash = cursor.getString(1),
                text = cursor.getString(2),
            )
        } ?: return EncounterWrite.Rejected(RejectReason.STALE_REVISION)
        if (block.ordinal != key.blockOrdinal || block.blockTextHash != key.blockTextHash) {
            return EncounterWrite.Rejected(RejectReason.STALE_REVISION)
        }
        if (!EncounterIdentity.matchesBlock(block.text, block.ordinal, block.blockTextHash, key)) {
            return EncounterWrite.Rejected(RejectReason.STALE_REVISION)
        }
        val revision = db.rawQuery(
            "SELECT content_hash, document_model_version, blocks_revision " +
                "FROM documents WHERE id = ?",
            arrayOf(key.documentId),
        ).use { cursor ->
            if (!cursor.moveToFirst()) null else Triple(
                cursor.getString(0), cursor.getString(1), cursor.getInt(2),
            )
        }
        if (revision == null ||
            revision.first != key.contentHash ||
            revision.second != key.documentModelVersion ||
            revision.third != key.blocksRevision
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
                eventUnitKind = unitKind(key.lexicalUnitId),
                eventBlockTextHash = evidence.blockTextHash,
                eventRangeInsideSentence = rangeInsideSentence,
                key = key,
            )
        ) {
            return EncounterWrite.Rejected(RejectReason.EVIDENCE_MISMATCH)
        }
        // The stored bounds must be exactly the existing segmenter's bounds.
        if (!EncounterIdentity.matchesExactSentenceBounds(
                blockText = block.text,
                evidenceStartUtf16 = evidence.tokenStartUtf16,
                evidenceEndUtf16 = evidence.tokenEndUtf16,
                key = key,
            )
        ) {
            return EncounterWrite.Rejected(RejectReason.EVIDENCE_MISMATCH)
        }
        // The exact span must still carry one confirmed value and no open ambiguity.
        val span = Span(key.blockId, evidence.tokenStartUtf16, evidence.tokenEndUtf16)
        val identity = spanIdentities(key.documentId)[span]
        if (identity == null ||
            !EncounterIdentity.spanIsUnambiguous(identity.unitIds, identity.hasUnresolvedAmbiguity) ||
            identity.unitIds.singleOrNull() != key.lexicalUnitId
        ) {
            return EncounterWrite.Rejected(RejectReason.AMBIGUOUS_IDENTITY)
        }
        if (resetSentences(key.lexicalUnitId).any { it.matches(key) }) {
            return EncounterWrite.Rejected(RejectReason.RESET_SENTENCE)
        }
        val duplicate = db.rawQuery(
            "SELECT 1 FROM learning_encounters WHERE lexical_unit_id = ? AND sentence_key = ?",
            arrayOf(key.lexicalUnitId, key.digest),
        ).use { cursor -> cursor.moveToFirst() }
        if (duplicate) {
            return EncounterWrite.Duplicate(state(key.lexicalUnitId, epoch, status))
        }
        // Uniqueness is (lexical_unit_id, sentence_key) across all cycles: one
        // sentence is one encounter for the unit, however often the cycle resets.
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

    /**
     * Sentences that must not become an encounter of the current cycle.
     *
     * With a recorded reset event the stored sentence is authoritative. For a migrated
     * epoch 0 there is no reset event: the last confirmed historical lookups play that
     * role, and *every* sentence whose event shares the maximum timestamp is excluded,
     * because equal timestamps are not a defined order.
     *
     * This is canonical block-local identity, not a reconstruction of encounters.
     */
    fun resetSentences(lexicalUnitId: String): List<ResetSentence> {
        val epoch = epochRow(lexicalUnitId)?.epoch ?: 0
        val stored = resetSentenceOf(lexicalUnitId)
        if (stored != null) return listOf(stored)
        if (epoch != 0) return emptyList()
        return historicalResetSentences(lexicalUnitId)
    }

    /** The stored reset sentence of the current cycle, when the cycle recorded one. */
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
                    val blockId = cursor.getString(2)
                    val resetEventId = if (cursor.isNull(1)) null else cursor.getString(1)
                    ResetSentence(
                        epoch = cursor.getInt(0),
                        resetEventId = resetEventId,
                        blockId = blockId,
                        sentenceStartUtf16 = start,
                        sentenceEndUtf16 = end,
                        isHistorical = false,
                    ).withCanonicalIdentity(resetEventId, blockId)
                }
            }
        }

    /**
     * Sentences of the last confirmed historical lookups for a migrated epoch 0.
     *
     * The maximum timestamp is computed over committed RESOLVED events of this exact
     * unit, using the promotion moment for a user-selected resolution, and every event
     * tied at that maximum contributes its sentence.
     */
    fun historicalResetSentences(lexicalUnitId: String): List<ResetSentence> {
        val maxAt = db.rawQuery(
            """SELECT MAX(COALESCE(
                          CASE resolution_source
                              WHEN 'USER_SELECTED' THEN selected_at
                              ELSE occurred_at
                          END,
                          occurred_at))
               FROM lookup_events
               WHERE lexical_unit_id = ?
                 AND display_committed = 1
                 AND resolution = 'RESOLVED'""",
            arrayOf(lexicalUnitId),
        ).use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else null
        } ?: return emptyList()
        // The aggregate column can surface as text; compare as text in SQL below so the
        // exact-type coercion never silently excludes every tied row.
        val events = mutableListOf<HistoricalEvent>()
        db.rawQuery(
            """SELECT e.id, e.document_id, e.block_id, e.token_start_utf16, e.token_end_utf16,
                      d.deleted_at, p.sentence_start_utf16, p.sentence_end_utf16
               FROM lookup_events e JOIN documents d ON d.id = e.document_id
               LEFT JOIN deleted_context_positions p ON p.event_id = e.id
               WHERE e.lexical_unit_id = ?
                 AND display_committed = 1
                 AND resolution = 'RESOLVED'
                 AND COALESCE(
                         CASE resolution_source
                             WHEN 'USER_SELECTED' THEN selected_at
                             ELSE occurred_at
                         END,
                         occurred_at) = CAST(? AS INTEGER)
               ORDER BY e.id""",
            arrayOf(lexicalUnitId, maxAt.toString()),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                events += HistoricalEvent(
                    documentId = cursor.getString(1),
                    blockId = cursor.getString(2),
                    tokenStartUtf16 = cursor.getInt(3),
                    tokenEndUtf16 = cursor.getInt(4),
                    deleted = !cursor.isNull(5),
                    savedOffsets = if (cursor.isNull(6)) null else cursor.getInt(6) to cursor.getInt(7),
                )
            }
        }
        val result = LinkedHashMap<String, ResetSentence>()
        events.forEach { event ->
            val (start, end) = if (event.deleted) {
                event.savedOffsets ?: return@forEach
            } else {
                val text = blockText(event.documentId, event.blockId) ?: return@forEach
                if (event.tokenEndUtf16 > text.length) return@forEach
                val bounds = net.awkay.spanishreader.integration.core.reader.SentenceSegmenter.boundsAt(
                    text, event.tokenStartUtf16, event.tokenEndUtf16,
                )
                bounds.startUtf16 to bounds.endUtf16
            }
            val key = listOf(event.documentId, event.blockId, start, end).joinToString("|")
            result.getOrPut(key) {
                ResetSentence(
                    epoch = 0,
                    resetEventId = null,
                    blockId = event.blockId,
                    sentenceStartUtf16 = start,
                    sentenceEndUtf16 = end,
                    isHistorical = true,
                ).withCanonicalIdentity(null, event.blockId, event.documentId)
            }
        }
        return result.values.toList()
    }

    /**
     * Fills the canonical identity of a reset sentence from the stored event, block and
     * document. Nothing is invented: a missing row leaves the identity incomplete, and
     * an incomplete identity never matches an encounter key.
     */
    private fun ResetSentence.withCanonicalIdentity(
        eventId: String?,
        blockId: String,
        documentId: String? = null,
    ): ResetSentence {
        val resolvedDocumentId = documentId ?: eventId?.let { eventDocumentId(it) } ?: return this
        val revision = documentRevision(resolvedDocumentId) ?: return this
        val block = blockIdentity(resolvedDocumentId, blockId) ?: return this
        return copy(
            documentId = resolvedDocumentId,
            contentHash = revision.first,
            documentModelVersion = revision.second,
            blocksRevision = revision.third,
            blockOrdinal = block.first,
            blockTextHash = block.second,
        )
    }

    private fun eventDocumentId(eventId: String): String? =
        db.rawQuery(
            "SELECT document_id FROM lookup_events WHERE id = ?",
            arrayOf(eventId),
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }

    private fun documentRevision(documentId: String): Triple<String, String, Int>? =
        db.rawQuery(
            "SELECT content_hash, document_model_version, blocks_revision FROM documents WHERE id = ?",
            arrayOf(documentId),
        ).use { cursor ->
            if (!cursor.moveToFirst()) null else Triple(
                cursor.getString(0), cursor.getString(1), cursor.getInt(2),
            )
        }

    private fun blockIdentity(documentId: String, blockId: String): Pair<Int, String>? =
        db.rawQuery(
            "SELECT ordinal, block_text_hash FROM document_blocks " +
                "WHERE document_id = ? AND block_id = ?",
            arrayOf(documentId, blockId),
        ).use { cursor ->
            if (!cursor.moveToFirst()) null else cursor.getInt(0) to cursor.getString(1)
        }

    // --------------------------------------------------------------- helpers

    private fun blockText(documentId: String, blockId: String): String? =
        db.rawQuery(
            "SELECT text FROM document_blocks WHERE document_id = ? AND block_id = ?",
            arrayOf(documentId, blockId),
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }

    private fun unitKind(lexicalUnitId: String): String? =
        db.rawQuery(
            "SELECT unit_kind FROM lexical_units WHERE id = ?",
            arrayOf(lexicalUnitId),
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }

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
    )

    private data class HistoricalEvent(
        val documentId: String,
        val blockId: String,
        val tokenStartUtf16: Int,
        val tokenEndUtf16: Int,
        val deleted: Boolean,
        val savedOffsets: Pair<Int, Int>?,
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
    /** Confirmation moment: `selected_at` for a promotion, `occurred_at` otherwise. */
    val confirmedAt: Long = 0,
)

/** A sentence that must not become an encounter of the current cycle. */
data class ResetSentence(
    val epoch: Int,
    val resetEventId: String?,
    val blockId: String,
    val sentenceStartUtf16: Int,
    val sentenceEndUtf16: Int,
    val isHistorical: Boolean,
    /**
     * Canonical document identity of the reset occurrence. It comes from the stored
     * exactly like an encounter key, so a reset recorded against a different document,
     * revision or block text can never suppress an unrelated sentence that happens to
     * share a block id and offsets.
     */
    val documentId: String = "",
    val contentHash: String = "",
    val documentModelVersion: String = "",
    val blocksRevision: Int = -1,
    val blockOrdinal: Int = -1,
    val blockTextHash: String = "",
) {
    /**
     * Full canonical comparison. The offsets alone are not an identity: two documents,
     * two revisions of one document, or two blocks can legitimately contain the same
     * block id and the same sentence range.
     */
    fun matches(key: SentenceKey): Boolean =
        documentId == key.documentId &&
            blockId == key.blockId &&
            contentHash == key.contentHash &&
            documentModelVersion == key.documentModelVersion &&
            blocksRevision == key.blocksRevision &&
            blockOrdinal == key.blockOrdinal &&
            blockTextHash == key.blockTextHash &&
            sentenceStartUtf16 == key.sentenceStartUtf16 &&
            sentenceEndUtf16 == key.sentenceEndUtf16
}
