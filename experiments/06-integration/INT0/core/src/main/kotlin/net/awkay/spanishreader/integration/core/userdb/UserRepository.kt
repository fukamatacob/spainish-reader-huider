package net.awkay.spanishreader.integration.core.userdb

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import net.awkay.spanishreader.integration.core.dictionary.LocalDictionaryCandidate
import net.awkay.spanishreader.integration.core.dictionary.LexicalIdentity
import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupRequest
import net.awkay.spanishreader.integration.core.language.contract.invalidReason
import net.awkay.spanishreader.integration.core.language.contract.matchesSegments
import net.awkay.spanishreader.integration.core.language.contract.LexicalPart
import net.awkay.spanishreader.integration.core.language.contract.SenseReferenceKind
import net.awkay.spanishreader.integration.core.learning.EncounterEvidence
import net.awkay.spanishreader.integration.core.learning.EncounterIdentity
import net.awkay.spanishreader.integration.core.learning.EncounterState
import net.awkay.spanishreader.integration.core.learning.EncounterStore
import net.awkay.spanishreader.integration.core.learning.EncounterWrite
import net.awkay.spanishreader.integration.core.learning.LearningIntensity
import net.awkay.spanishreader.integration.core.learning.ResetSentence
import net.awkay.spanishreader.integration.core.learning.SentenceKey
import net.awkay.spanishreader.integration.core.learning.SpanIdentity
import net.awkay.spanishreader.integration.core.model.CanonicalHash
import net.awkay.spanishreader.integration.core.model.SpanishNormalizer
import net.awkay.spanishreader.integration.core.reader.ContextClipper
import net.awkay.spanishreader.integration.core.reader.SentenceBounds
import net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
import net.awkay.spanishreader.poc05a.document.Block
import net.awkay.spanishreader.poc05a.document.BlockType
import net.awkay.spanishreader.poc05a.document.Chapter
import net.awkay.spanishreader.poc05a.document.Document
import net.awkay.spanishreader.poc05a.document.DocumentSource
import net.awkay.spanishreader.poc05a.document.EncodingKind
import net.awkay.spanishreader.poc05a.document.SourceKind
import net.awkay.spanishreader.poc05a.document.RichDocumentPayload
import net.awkay.spanishreader.poc05a.document.storedWordCount
import java.io.Closeable
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.min

/**
 * SQLite user-data repository implementing the Checkpoint A contract. It never writes
 * to the dictionary asset and never stores an LLM answer as learning history.
 *
 * Large text values are read in bounded chunks. Android's default CursorWindow is
 * 2 MiB; a single SELECT of a 2,400,000-byte source or block would make the Library or
 * Reader fail after an otherwise accepted import.
 */
class UserRepository(
    context: Context,
    private val database: UserDatabase = UserDatabase(context),
) : Closeable {
    private val db: SQLiteDatabase get() = database.writableDatabase

    /**
     * Test-only handle for seeding and clearing synthetic rows. It is a plain
     * accessor: no schema, admission or identity logic changes.
     */
    fun databaseForTests(): SQLiteDatabase = db

    /**
     * Test-only counter of block reads performed by the Vocabulary context read.
     *
     * It exists to prove the read is per block, not per lookup event, without adding
     * SQL instrumentation. Production never reads or resets it; the value is only
     * meaningful within one read.
     */
    var blockSourceReadsForTest: Int = 0
        private set

    /** Resets the counter above. Test-only; production never calls it. */
    fun resetBlockSourceReadsForTest() {
        blockSourceReadsForTest = 0
    }

    private val lifetimeLock = Any()
    private var processLifetimeOrdinal = 0
    private val progressLocks = ConcurrentHashMap<String, ReentrantLock>()

    private fun <T> withProgressLock(documentId: String, block: () -> T): T =
        progressLocks.getOrPut(documentId) { ReentrantLock() }.withLock(block)

    fun importDocument(document: Document, sourceKind: DocumentSourceKind, now: Long = System.currentTimeMillis()): String =
        when (val admission = admitImportInternal(document, sourceKind, now, legacyImport = true)) {
            is ImportAdmission.Committed -> admission.documentId
            is ImportAdmission.Duplicate -> {
                if (admission.archivedAt != null) throw ArchivedDocumentConflict(admission.documentId)
                admission.documentId
            }
        }

    fun admitImport(
        document: Document,
        sourceKind: DocumentSourceKind,
        now: Long = System.currentTimeMillis(),
    ): ImportAdmission = admitImportInternal(document, sourceKind, now, legacyImport = false)

    private fun admitImportInternal(
        document: Document,
        sourceKind: DocumentSourceKind,
        now: Long,
        legacyImport: Boolean,
    ): ImportAdmission {
        require(!document.sourceText.contains('\u0000')) { "NUL is not supported in text documents" }
        require(document.chapters.flatMap { it.blocks }.none { it.text.contains('\u0000') }) {
            "NUL is not supported in text documents"
        }
        val rich = document.richPayload()
        val contentHash = document.importHash(rich)
        val id = UUID.randomUUID().toString()
        val wordCount = document.storedWordCount()
        db.beginTransaction()
        var insertedDocument = false
        try {
            findImportDuplicate(contentHash)?.let {
                db.setTransactionSuccessful()
                return it
            }
            findDeletedImportDuplicate(contentHash, legacyImport)?.let {
                db.setTransactionSuccessful()
                return it
            }
            db.insertOrThrow("documents", null, ContentValues().apply {
                put("id", id)
                put("title", document.title)
                put("source_kind", sourceKind.name)
                put("source_name", document.source.name)
                put("source_text", document.sourceText)
                put("content_hash", contentHash)
                put("document_model_version", DOCUMENT_MODEL_VERSION)
                put("blocks_revision", DOCUMENT_BLOCKS_REVISION)
                put("encoding", document.encoding.name)
                put("had_bom", if (document.hadBom) 1 else 0)
                put("ambiguous_encoding", if (document.ambiguousEncoding) 1 else 0)
                put("word_count", wordCount)
                put("created_at", now)
                put("updated_at", now)
            })
            insertedDocument = true
            if (rich != null) storeRichMetadata(id, rich)
            document.chapters.flatMap { chapter -> chapter.blocks.map { chapter.index to it } }
                .forEachIndexed { ordinal, (chapterIndex, block) ->
                    db.insertOrThrow("document_blocks", null, ContentValues().apply {
                        put("document_id", id)
                        put("block_id", block.id)
                        put("ordinal", if (rich == null) block.index else ordinal)
                        put("chapter_index", chapterIndex)
                        put("block_type", block.type.name)
                        put("text", block.text)
                        put("block_text_hash", CanonicalHash.block(block.text))
                        put("source_start_utf16", block.sourceStartUtf16.coerceAtLeast(0))
                        put("source_end_utf16", maxOf(0, block.sourceStartUtf16, block.sourceEndUtf16))
                        put("document_start_utf16", block.documentStartUtf16)
                        put("document_end_utf16", block.documentEndUtf16)
                    })
                }
            db.setTransactionSuccessful()
            return ImportAdmission.Committed(id)
        } catch (error: SQLiteConstraintException) {
            // The old API retains its unique-index recovery at the document insert boundary.
            // Admission itself must never offer a match from a transaction about to roll back.
            if (legacyImport && !insertedDocument) {
                findImportDuplicate(contentHash)?.let { return it }
            }
            throw error
        } finally {
            db.endTransaction()
        }
    }

    class ImportDuplicateChanged :
        IllegalStateException("The saved document changed. Choose Start reading or Save for later to try again.")

    fun confirmImportDuplicate(
        duplicate: ImportAdmission.Duplicate,
        resetPosition: Boolean,
        now: Long = System.currentTimeMillis(),
        restorationDocument: Document? = null,
    ): String = synchronized(lifetimeLock) {
        // Same lock order as beginReaderLifetime and saveProgress. A late save from
        // any already-issued lifetime must lose to the reset's persisted ordinal.
        withProgressLock(duplicate.documentId) {
            db.beginTransaction()
            try {
                val current = loadDocumentMetadata(duplicate.documentId)
                if (current == null || current.deletedAt != duplicate.deletedAt ||
                    current.contentHash != duplicate.contentHash ||
                    current.documentModelVersion != duplicate.documentModelVersion ||
                    current.blocksRevision != duplicate.blocksRevision ||
                    current.archivedAt != duplicate.archivedAt || current.title != duplicate.title
                ) throw ImportDuplicateChanged()

                if (current.deletedAt != null) {
                    restoreDeletedSource(current, restorationDocument)
                } else if (current.archivedAt != null) {
                    check(setDocumentArchived(current.id, archived = false) == ArchiveResult.Changed)
                }
                if (resetPosition) resetImportPosition(current, now)
                db.setTransactionSuccessful()
                current.id
            } finally {
                db.endTransaction()
            }
        }
    }

    private fun Document.richPayload(): String? = when (sourceKind) {
        SourceKind.MARKDOWN, SourceKind.EPUB, SourceKind.FB2 -> RichDocumentPayload.encode(this)
        else -> null
    }

    private fun Document.importHash(rich: String? = richPayload()): String =
        if (rich == null) CanonicalHash.document(DOCUMENT_MODEL_VERSION, DOCUMENT_BLOCKS_REVISION, sourceText)
        else CanonicalHash.hash("int0-rich-doc-v1", listOf(DOCUMENT_MODEL_VERSION, sourceText, rich))

    private fun storeRichMetadata(id: String, payload: String) {
        db.insertOrThrow("document_rich_metadata", null, ContentValues().apply {
            put("document_id", id)
            put("payload", payload)
        })
    }

    private fun restoreDeletedSource(document: StoredDocument, supplied: Document?) {
        val hash = document.contentHash
        val match = findDeletedImportDuplicate(hash, legacyImport = false)
        if (match?.documentId != document.id || findImportDuplicate(hash) != null) {
            throw ImportDuplicateChanged()
        }
        if (supplied == null || supplied.sourceText.isBlank() || supplied.sourceText.contains('\u0000') ||
            !SpanishNormalizer.isWellFormedUtf16(supplied.sourceText) ||
            supplied.importHash() != hash
        ) throw DeletedSourceIncompatible("provide the exact original text again")

        supplied.richPayload()?.let { storeRichMetadata(document.id, it) }
        val blocks = validateRestoredBlocks(document.id, supplied)
        validateRestoredProgress(document, blocks)
        validateRestoredLookups(document.id, blocks)
        validateRestoredHistory(document, blocks)
        validateRestoredLearning(document)

        blocks.forEach { (id, block) ->
            check(db.update("document_blocks", ContentValues().apply { put("text", block.text) },
                "document_id = ? AND block_id = ?", arrayOf(document.id, id)) == 1)
        }
        check(db.update("documents", ContentValues().apply {
            put("source_text", supplied.sourceText)
            putNull("deleted_at")
            putNull("archived_at")
        }, "id = ? AND deleted_at IS NOT NULL", arrayOf(document.id)) == 1)
        db.delete(
            "deleted_context_positions",
            "event_id IN (SELECT id FROM lookup_events WHERE document_id = ?)",
            arrayOf(document.id),
        )
    }

    private fun validateRestoredHistory(document: StoredDocument, blocks: Map<String, BlockSource>) {
        db.rawQuery(
            """SELECT r.block_id, r.request_binding, s.evidence
               FROM logical_lookup_roots r JOIN lookup_display_snapshots s ON s.root_id = r.id
               WHERE r.document_id = ? AND r.request_binding IS NOT NULL""",
            arrayOf(document.id),
        ).use { rows ->
            while (rows.moveToNext()) {
                val block = blocks[rows.getString(0)]
                    ?: throw DeletedSourceIncompatible("a lookup references a missing block")
                val binding = org.json.JSONObject(rows.getString(1))
                val spans = HistoryDisplayCodec.requestSpans(rows.getString(1)) +
                    HistoryDisplayCodec.sourceSegments(rows.getString(2))
                if (binding.getInt("revision") != document.blocksRevision ||
                    binding.getString("contentHash") != document.contentHash ||
                    binding.getString("model") != document.documentModelVersion ||
                    binding.getString("documentId") != document.id ||
                    binding.getString("blockId") != rows.getString(0) ||
                    (!binding.isNull("tap") && binding.getInt("tap").let {
                        it !in block.text.indices || !isCodePointBoundary(block.text, it)
                    }) ||
                    binding.getString("blockHash") != block.blockTextHash ||
                    spans.any { !listOf(it).matchesSegments(block.text) }
                ) throw DeletedSourceIncompatible("a lookup no longer matches its saved source")
            }
        }
    }

    private fun validateRestoredBlocks(documentId: String, supplied: Document): Map<String, BlockSource> {
        val prepared = supplied.chapters.flatMap { chapter -> chapter.blocks.map { chapter.index to it } }
        if (prepared.isEmpty()) throw DeletedSourceIncompatible("the supplied text has no readable blocks")
        val preparedById = prepared.withIndex().associateBy { (_, entry) -> entry.second.id }
        if (preparedById.size != prepared.size) throw DeletedSourceIncompatible("the supplied blocks have duplicate identities")
        val scrubbed = db.rawQuery(
            """SELECT 1 FROM documents d WHERE d.id = ? AND d.source_text = '' AND NOT EXISTS (
                   SELECT 1 FROM document_blocks b WHERE b.document_id = d.id AND b.text <> ''
               )""",
            arrayOf(documentId),
        ).use { it.moveToFirst() }
        if (!scrubbed) throw DeletedSourceIncompatible("the saved document is not a consistent deleted source")

        val blocks = LinkedHashMap<String, BlockSource>()
        var afterOrdinal = -1
        while (true) {
            val page = loadBlockMetadataPage(documentId, afterOrdinal, BLOCK_METADATA_PAGE, validateIdentity = true)
            if (page.isEmpty()) break
            for (stored in page) {
                val (ordinal, entry) = preparedById[stored.blockId]
                    ?: throw DeletedSourceIncompatible("the saved block identities do not match the supplied text")
                val (chapter, block) = entry
                val hash = CanonicalHash.block(block.text)
                if (stored.ordinal != ordinal || stored.chapterIndex != chapter ||
                    stored.blockType != block.type.name || stored.blockTextHash != hash ||
                    stored.sourceStartUtf16 != block.sourceStartUtf16.coerceAtLeast(0) ||
                    stored.sourceEndUtf16 != maxOf(0, block.sourceStartUtf16, block.sourceEndUtf16) ||
                    stored.documentStartUtf16 != block.documentStartUtf16 || stored.documentEndUtf16 != block.documentEndUtf16 ||
                    block.text.contains('\u0000') ||
                    !SpanishNormalizer.isWellFormedUtf16(block.text) || stored.blockId in blocks
                ) throw DeletedSourceIncompatible("the saved block metadata does not match the supplied text")
                blocks[stored.blockId] = BlockSource(stored.ordinal, hash, block.text)
            }
            afterOrdinal = page.last().ordinal
        }
        if (blocks.size != prepared.size) throw DeletedSourceIncompatible("one or more saved blocks are missing")
        return blocks
    }

    private fun validateRestoredProgress(document: StoredDocument, blocks: Map<String, BlockSource>) {
        db.rawQuery(
            """SELECT anchor_block_id, anchor_offset_utf16, content_hash, document_model_version,
                      blocks_revision, reader_lifetime_ordinal
               FROM reading_progress WHERE document_id = ?""",
            arrayOf(document.id),
        ).use { row ->
            if (!row.moveToFirst()) return
            val block = blocks[row.getString(0)]
            val offset = row.getInt(1)
            if (block == null || !row.matchesStoredInt(1, offset) || !validOffset(block.text, offset) ||
                row.getString(2) != document.contentHash || row.getString(3) != document.documentModelVersion ||
                !row.matchesStoredInt(4, document.blocksRevision) ||
                row.getType(5) != Cursor.FIELD_TYPE_INTEGER || row.getLong(5) !in 0L until Int.MAX_VALUE - 1L
            ) throw DeletedSourceIncompatible("the saved reading position cannot be verified")
        }
    }

    private fun Cursor.matchesStoredInt(column: Int, expected: Int): Boolean =
        getType(column) == Cursor.FIELD_TYPE_INTEGER && getLong(column) == expected.toLong()

    private fun validateRestoredLookups(documentId: String, blocks: Map<String, BlockSource>) {
        // A corrupt legacy payload must not exceed the cursor window. A surface
        // fits within a Reader block, and a clipped context is at most 4,000 UTF-16 units.
        db.rawQuery(
            """SELECT e.block_id, e.block_text_hash, e.token_start_utf16, e.token_end_utf16,
                      CASE WHEN length(CAST(e.surface_form AS BLOB)) <= 200000 THEN e.surface_form END,
                      CASE WHEN length(CAST(e.normalized_form AS BLOB)) <= 200000 THEN e.normalized_form END,
                      CASE WHEN length(CAST(e.context_sentence AS BLOB)) <= 16000 THEN e.context_sentence END,
                      e.occurrence_key, e.display_committed, p.sentence_start_utf16, p.sentence_end_utf16
               FROM lookup_events e LEFT JOIN deleted_context_positions p ON p.event_id = e.id
               WHERE e.document_id = ? ORDER BY e.block_id, e.token_start_utf16, e.token_end_utf16""",
            arrayOf(documentId),
        ).use { events ->
            var lastBlockId: String? = null
            val bounds = mutableMapOf<Pair<Int, Int>, SentenceBounds?>()
            while (events.moveToNext()) {
                val blockId = events.getString(0)
                val block = blocks[blockId]
                    ?: throw DeletedSourceIncompatible("a lookup references a missing block")
                if (blockId != lastBlockId) {
                    bounds.clear()
                    lastBlockId = blockId
                }
                val start = events.getInt(2)
                val end = events.getInt(3)
                val sentence = verifiedSentence(block, events.getString(1), start, end, bounds)
                if (!events.matchesStoredInt(8, 1) || sentence == null ||
                    !events.matchesStoredInt(9, sentence.startUtf16) || !events.matchesStoredInt(10, sentence.endUtf16)
                ) throw DeletedSourceIncompatible("a saved lookup has no verified sentence position")

                val surface = block.text.substring(start, end)
                val normalized = SpanishNormalizer.normalize(surface)
                val context = ContextClipper.clip(
                    sentence.text, start - sentence.startUtf16, end - sentence.startUtf16,
                )
                val occurrence = CanonicalHash.occurrence(documentId, blockId, start, end, normalized, block.blockTextHash)
                if (!events.matchesStoredInt(2, start) || !events.matchesStoredInt(3, end) ||
                    surface != events.getString(4) || normalized != events.getString(5) ||
                    context == null || context != events.getString(6) || occurrence != events.getString(7)
                ) throw DeletedSourceIncompatible("a saved lookup does not match the supplied text")
            }
        }
    }

    private fun validateRestoredLearning(document: StoredDocument) {
        // A stored reset must still name a resolved event at its verified position.
        // Epoch zero without an explicit reset uses the checked lookup positions.
        val invalidReset = db.rawQuery(
            """SELECT 1 FROM learning_epochs l
               LEFT JOIN lookup_events e ON e.id = l.reset_event_id
               LEFT JOIN deleted_context_positions p ON p.event_id = e.id
               WHERE (e.document_id = ? AND (
                   l.lexical_unit_id IS NOT e.lexical_unit_id OR e.resolution IS NOT 'RESOLVED'
                   OR p.event_id IS NULL OR l.reset_block_id IS NOT e.block_id
                   OR l.reset_sentence_start_utf16 IS NOT p.sentence_start_utf16
                   OR l.reset_sentence_end_utf16 IS NOT p.sentence_end_utf16
               )) OR (e.id IS NULL AND l.reset_block_id IN (
                   SELECT block_id FROM document_blocks WHERE document_id = ?
               )) LIMIT 1""",
            arrayOf(document.id, document.id),
        ).use { it.moveToFirst() }
        if (invalidReset) throw DeletedSourceIncompatible("a learning reset does not match its saved lookup")

        // The evidence row and exact sentence are checked above. Here compare the
        // persisted encounter's full identity, then verify its canonical digest.
        db.rawQuery(
            """SELECT c.lexical_unit_id, c.sentence_key, c.block_id, c.block_ordinal, c.block_text_hash,
                      c.sentence_start_utf16, c.sentence_end_utf16,
                      CASE WHEN c.document_id = ? AND e.document_id = c.document_id
                        AND e.block_id = c.block_id AND e.lexical_unit_id = c.lexical_unit_id
                        AND e.resolution = 'RESOLVED' AND lu.unit_kind = ?
                        AND e.block_text_hash = c.block_text_hash
                        AND b.ordinal = c.block_ordinal
                        AND p.sentence_start_utf16 = c.sentence_start_utf16
                        AND p.sentence_end_utf16 = c.sentence_end_utf16
                        AND c.content_hash = d.content_hash
                        AND c.document_model_version = d.document_model_version
                        AND c.blocks_revision = d.blocks_revision THEN 1 ELSE 0 END
               FROM learning_encounters c
               JOIN documents d ON d.id = c.document_id
               LEFT JOIN lookup_events e ON e.id = c.evidence_lookup_event_id
               LEFT JOIN deleted_context_positions p ON p.event_id = e.id
               LEFT JOIN document_blocks b ON b.document_id = c.document_id AND b.block_id = c.block_id
               LEFT JOIN lexical_units lu ON lu.id = c.lexical_unit_id
               WHERE c.document_id = ? OR e.document_id = ?""",
            arrayOf(document.id, EncounterIdentity.CONFIRMED_UNIT_KIND, document.id, document.id),
        ).use { rows ->
            while (rows.moveToNext()) {
                if (rows.getInt(7) != 1) throw DeletedSourceIncompatible("a learning encounter has incompatible evidence")
                val key = SentenceKey(
                    lexicalUnitId = rows.getString(0),
                    documentId = document.id,
                    blockId = rows.getString(2),
                    contentHash = document.contentHash,
                    documentModelVersion = document.documentModelVersion,
                    blocksRevision = document.blocksRevision,
                    blockOrdinal = rows.getInt(3),
                    blockTextHash = rows.getString(4),
                    sentenceStartUtf16 = rows.getInt(5),
                    sentenceEndUtf16 = rows.getInt(6),
                )
                if (key.digest != rows.getString(1)) {
                    throw DeletedSourceIncompatible("a learning encounter has an incompatible sentence identity")
                }
            }
        }
    }

    private fun resetImportPosition(document: StoredDocument, now: Long) {
        val progress = loadProgress(document.id) ?: return
        val firstBlock = checkNotNull(loadBlocks(document.id).firstOrNull { it.isReadingAnchor }?.blockId) {
            "The saved document has no readable blocks."
        }
        check(db.update("reading_progress", ContentValues().apply {
            put("anchor_block_id", firstBlock)
            put("anchor_offset_utf16", 0)
            put("content_hash", document.contentHash)
            put("document_model_version", document.documentModelVersion)
            put("blocks_revision", document.blocksRevision)
            put("reader_lifetime_ordinal", maxOf(progress.readerLifetimeOrdinal, processLifetimeOrdinal) + 1)
            put("activity_seq", 0)
            put("progress_permille", 0)
            put("anchor_status", "VALID")
            put("updated_at", now)
        }, "document_id = ?", arrayOf(document.id)) == 1)
    }

    class ArchivedDocumentConflict(val documentId: String) :
        IllegalStateException("This text is archived. Restore it from Archive, then try importing again.")

    class DeletedDocumentConflict(val documentId: String) :
        IllegalStateException("This text was previously deleted. Use the import editor to review restoration.")

    class DeletedSourceIncompatible internal constructor(reason: String) :
        IllegalStateException("Cannot restore this deleted document: $reason. Your draft is still available.")

    enum class DeleteResult { Deleted, AlreadyDeleted, NotFound }

    fun deleteDocument(documentId: String, now: Long = System.currentTimeMillis()): DeleteResult {
        db.beginTransaction()
        try {
            val document = loadDocumentMetadata(documentId) ?: return DeleteResult.NotFound
            if (document.deletedAt != null) return DeleteResult.AlreadyDeleted

            saveDeletedContextPositions(documentId)
            db.delete("document_rich_metadata", "document_id = ?", arrayOf(documentId))
            db.update("document_blocks", ContentValues().apply { put("text", "") },
                "document_id = ?", arrayOf(documentId))
            check(db.update("documents", ContentValues().apply {
                put("source_text", "")
                put("deleted_at", now)
                putNull("archived_at")
            }, "id = ? AND deleted_at IS NULL", arrayOf(documentId)) == 1)
            db.setTransactionSuccessful()
            return DeleteResult.Deleted
        } finally {
            db.endTransaction()
        }
    }

    private fun saveDeletedContextPositions(documentId: String) {
        db.rawQuery(
            """SELECT id, block_id, block_text_hash, token_start_utf16, token_end_utf16
               FROM lookup_events WHERE document_id = ? AND display_committed = 1
               ORDER BY block_id, token_start_utf16, token_end_utf16""",
            arrayOf(documentId),
        ).use { events ->
            var blockId: String? = null
            var block: BlockSource? = null
            val bounds = mutableMapOf<Pair<Int, Int>, SentenceBounds?>()
            while (events.moveToNext()) {
                val eventBlock = events.getString(1)
                if (blockId != eventBlock) {
                    blockId = eventBlock
                    block = readBlockSource(documentId, eventBlock)
                    bounds.clear()
                }
                val sentence = verifiedSentence(block, events.getString(2), events.getInt(3), events.getInt(4), bounds)
                    ?: continue
                db.insertOrThrow("deleted_context_positions", null, ContentValues().apply {
                    put("event_id", events.getString(0))
                    put("sentence_start_utf16", sentence.startUtf16)
                    put("sentence_end_utf16", sentence.endUtf16)
                })
            }
        }
    }

    enum class ArchiveResult { Changed, Unchanged, NotFound }

    fun setDocumentArchived(
        documentId: String,
        archived: Boolean,
        now: Long = System.currentTimeMillis(),
    ): ArchiveResult {
        db.beginTransaction()
        try {
            val changed = db.update(
                "documents",
                ContentValues().apply {
                    if (archived) put("archived_at", now) else putNull("archived_at")
                },
                "id = ? AND deleted_at IS NULL AND archived_at IS " + if (archived) "NULL" else "NOT NULL",
                arrayOf(documentId),
            )
            val result = if (changed != 0) {
                ArchiveResult.Changed
            } else {
                db.rawQuery(
                    "SELECT 1 FROM documents WHERE id = ? AND deleted_at IS NULL",
                    arrayOf(documentId),
                ).use { if (it.moveToFirst()) ArchiveResult.Unchanged else ArchiveResult.NotFound }
            }
            db.setTransactionSuccessful()
            return result
        } finally {
            db.endTransaction()
        }
    }

    fun listLibrary(includeArchived: Boolean = false): List<LibraryItem> {
        val documents = mutableListOf<StoredDocument>()
        val archivedFilter = if (includeArchived) "" else " AND archived_at IS NULL"
        db.rawQuery(
            "SELECT $DOCUMENT_METADATA_COLUMNS FROM documents " +
                "WHERE deleted_at IS NULL$archivedFilter ORDER BY COALESCE(last_opened_at, created_at) DESC",
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) documents += readDocument(cursor, sourceText = null)
        }
        return documents.map { LibraryItem(it, loadProgress(it.id)) }
    }

    fun loadDocument(documentId: String): Pair<StoredDocument, List<StoredBlock>>? {
        db.beginTransactionNonExclusive()
        try {
            val metadata = loadDocumentMetadata(documentId) ?: return null
            if (metadata.deletedAt != null) return null
            val sourceText = readTextChunked(
                table = "documents",
                where = "id = ?",
                args = arrayOf(documentId),
                column = "source_text",
            )
            val rich = readTextChunked("document_rich_metadata", "document_id = ?", arrayOf(documentId), "payload")
                .takeIf(String::isNotEmpty)
            return metadata.copy(sourceText = sourceText, richMetadata = rich) to loadBlocks(documentId)
        } finally {
            db.endTransaction()
        }
    }

    fun toDocument(document: StoredDocument, blocks: List<StoredBlock>): Document {
        val content = blocks.joinToString("\n\n") { it.text }
        val modelBlocks = blocks.map { stored ->
            Block(
                id = stored.blockId,
                chapterIndex = stored.chapterIndex,
                index = stored.ordinal,
                type = runCatching { BlockType.valueOf(stored.blockType) }.getOrDefault(BlockType.PARAGRAPH),
                text = stored.text,
                sourceStartUtf16 = stored.sourceStartUtf16,
                sourceEndUtf16 = stored.sourceEndUtf16,
                documentStartUtf16 = stored.documentStartUtf16,
                documentEndUtf16 = stored.documentEndUtf16,
            )
        }
        val chapter = Chapter(
            id = "chapter-0",
            index = 0,
            title = document.title,
            blocks = modelBlocks,
            contentStartUtf16 = 0,
            contentEndUtf16 = content.length,
        )
        val plain = Document(
            title = document.title,
            source = DocumentSource(
                name = document.sourceName ?: document.title,
                kind = SourceKind.TEXT,
                mimeType = "text/plain",
            ),
            // Metadata-only rows have no source text. The Reader only consumes blocks,
            // so a deterministic reconstruction is sufficient there; import always
            // writes and hashes the original source text.
            sourceText = document.sourceText ?: content,
            content = content,
            chapters = listOf(chapter),
            encoding = runCatching { EncodingKind.valueOf(document.encoding) }.getOrDefault(EncodingKind.UTF_8),
            hadBom = document.hadBom,
            ambiguousEncoding = document.ambiguousEncoding,
            warnings = emptyList(),
        )
        return document.richMetadata?.let { payload ->
            RichDocumentPayload.decode(payload, plain, blocks.associate { it.blockId to it.text }).also { decoded ->
                val decodedBlocks = decoded.chapters.flatMap { it.blocks }
                require(decodedBlocks.size == blocks.size)
                decodedBlocks.zip(blocks).forEachIndexed { index, (canonical, stored) ->
                    require(stored.ordinal == index && canonical.id == stored.blockId &&
                        canonical.chapterIndex == stored.chapterIndex && canonical.type.name == stored.blockType &&
                        canonical.sourceStartUtf16.coerceAtLeast(0) == stored.sourceStartUtf16 &&
                        maxOf(0, canonical.sourceStartUtf16, canonical.sourceEndUtf16) == stored.sourceEndUtf16 &&
                        canonical.documentStartUtf16 == stored.documentStartUtf16 &&
                        canonical.documentEndUtf16 == stored.documentEndUtf16) {
                        "Rich document block coordinates do not match persisted rows"
                    }
                }
            }
        } ?: plain
    }

    /**
     * Result of a rename attempt.
     *
     * Missing and blank are explicit failures rather than exceptions so the caller can
     * show an actionable message without guessing from a null.
     */
    sealed interface RenameResult {
        /** The title actually changed and the row was updated. */
        data object Renamed : RenameResult

        /** The stored title was already exactly the requested one; nothing was written. */
        data object Unchanged : RenameResult

        /** No active row with this id exists. Nothing was written. */
        data object NotFound : RenameResult

        /** The title is empty, NUL-bearing or contains a line break/control character. */
        data class Invalid(val message: String) : RenameResult
    }

    /**
     * Renames one active document, touching nothing else.
     *
     * Only `title` and `updated_at` change. Content identity, source metadata, blocks,
     * reading progress, lookups, vocabulary and encounters are separate rows and are
     * deliberately untouched: the canonical content hash excludes the title, so a
     * rename must never be modelled as a re-import.
     *
     * The update is a single conditional statement on the active row, so a missing or
     * soft-deleted document cannot be created or silently ignored. An equal effective
     * title short-circuits before any write, so it cannot move `updated_at`.
     */
    fun renameDocument(documentId: String, newTitle: String): RenameResult {
        // Validation runs on the raw value: an outer newline or tab is a rejected title,
        // not something to trim away silently.
        DocumentTitleRules.problem(newTitle)?.let { return RenameResult.Invalid(it) }
        val effective = DocumentTitleRules.effectiveTitle(newTitle)

        // One transaction serializes competing writers: the read that decides "unchanged"
        // and the write that applies the change observe the same row state, so a lost race
        // cannot be mistaken for a missing document.
        db.beginTransaction()
        try {
            val existing = db.rawQuery(
                "SELECT title FROM documents WHERE id = ? AND deleted_at IS NULL",
                arrayOf(documentId),
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                ?: run {
                    db.setTransactionSuccessful()
                    return RenameResult.NotFound
                }

            if (existing == effective) {
                db.setTransactionSuccessful()
                return RenameResult.Unchanged
            }

            db.update(
                "documents",
                ContentValues().apply {
                    put("title", effective)
                    put("updated_at", System.currentTimeMillis())
                },
                "id = ? AND deleted_at IS NULL",
                arrayOf(documentId),
            )
            db.setTransactionSuccessful()
            return RenameResult.Renamed
        } finally {
            db.endTransaction()
        }
    }

    fun touchDocument(documentId: String, now: Long = System.currentTimeMillis()) {
        db.update("documents", ContentValues().apply { put("last_opened_at", now) }, "id = ? AND deleted_at IS NULL", arrayOf(documentId))
    }

    /**
     * Allocates a distinct ordinal for every Reader instance. The persisted value is not
     * enough when two Reader instances overlap in one process, so the process-local
     * high-water mark is also consulted.
     */
    fun beginReaderLifetime(documentId: String): Int = synchronized(lifetimeLock) {
        val persisted = withProgressLock(documentId) {
            db.rawQuery(
                "SELECT reader_lifetime_ordinal FROM reading_progress WHERE document_id = ?",
                arrayOf(documentId),
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }
        }
        val next = maxOf(persisted, processLifetimeOrdinal) + 1
        processLifetimeOrdinal = next
        next
    }

    fun loadProgress(documentId: String): ReadingProgressRecord? = withProgressLock(documentId) {
        db.rawQuery("SELECT * FROM reading_progress WHERE document_id = ?", arrayOf(documentId)).use { cursor ->
            if (!cursor.moveToFirst()) null else readProgress(cursor)
        }
    }

    fun restoreProgress(documentId: String): ProgressRestore = withProgressLock(documentId) {
        db.beginTransactionNonExclusive()
        try {
            val progress = loadProgress(documentId) ?: return@withProgressLock ProgressRestore.None
            val document = loadDocumentMetadata(documentId) ?: return@withProgressLock ProgressRestore.None
            if (document.deletedAt != null) return@withProgressLock ProgressRestore.None
            val blocks = loadBlocks(documentId)
            val index = blocks.indexOfFirst { it.blockId == progress.anchorBlockId }
            val block = blocks.getOrNull(index)
                ?: return@withProgressLock ProgressRestore.Fallback(
                    blocks.firstOrNull { it.isReadingAnchor }?.blockId ?: return@withProgressLock ProgressRestore.None,
                )
            if (!block.isReadingAnchor) {
                val nearest = (index + 1 until blocks.size).firstOrNull { blocks[it].isReadingAnchor }
                    ?: (index - 1 downTo 0).firstOrNull { blocks[it].isReadingAnchor }
                    ?: return@withProgressLock ProgressRestore.None
                return@withProgressLock ProgressRestore.SafePosition(blocks[nearest].blockId)
            }
            val versionMatches = progress.contentHash == document.contentHash &&
                progress.documentModelVersion == document.documentModelVersion &&
                progress.blocksRevision == document.blocksRevision
            if (!versionMatches) return@withProgressLock ProgressRestore.Rebased(block.blockId)
            if (!validOffset(block.text, progress.anchorOffsetUtf16)) {
                return@withProgressLock ProgressRestore.SafePosition(block.blockId)
            }
            ProgressRestore.Valid(progress)
        } finally {
            db.endTransaction()
        }
    }

    fun saveProgress(
        documentId: String,
        blockId: String,
        offsetUtf16: Int,
        lifetimeOrdinal: Int,
        activitySeq: Int,
        now: Long = System.currentTimeMillis(),
    ) = withProgressLock(documentId) {
        saveProgressLocked(documentId, blockId, offsetUtf16, lifetimeOrdinal, activitySeq, now)
    }

    private fun saveProgressLocked(
        documentId: String,
        blockId: String,
        offsetUtf16: Int,
        lifetimeOrdinal: Int,
        activitySeq: Int,
        now: Long,
    ) {
        val document = loadDocumentMetadata(documentId) ?: throw IllegalArgumentException("unknown document")
        val block = loadBlockMetadata(documentId, blockId)
            ?: throw IllegalArgumentException("unknown block")
        val blockText = readTextChunked(
            table = "document_blocks",
            where = "document_id = ? AND block_id = ?",
            args = arrayOf(documentId, blockId),
            column = "text",
        )
        require(!blockText.contains('\u0000')) { "stored block contains unsupported NUL" }
        require(block.blockType != BlockType.THEMATIC_BREAK.name && blockText.isNotBlank()) {
            "Reading progress requires a readable block"
        }
        if (!validOffset(blockText, offsetUtf16)) throw IllegalArgumentException("invalid UTF-16 anchor")
        val maxEnd = db.rawQuery(
            "SELECT COALESCE(MAX(document_end_utf16), 1) FROM document_blocks WHERE document_id = ?",
            arrayOf(documentId),
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0).coerceAtLeast(1) else 1 }
        val permille = ((block.documentStartUtf16 + offsetUtf16).toLong() * 1000 / maxEnd)
            .coerceIn(0, 1000).toInt()
        val values = ContentValues().apply {
            put("document_id", documentId)
            put("anchor_block_id", blockId)
            put("anchor_offset_utf16", offsetUtf16)
            put("content_hash", document.contentHash)
            put("document_model_version", document.documentModelVersion)
            put("blocks_revision", document.blocksRevision)
            put("reader_lifetime_ordinal", lifetimeOrdinal)
            put("activity_seq", activitySeq)
            put("progress_permille", permille)
            put("anchor_status", "VALID")
            put("updated_at", now)
        }
        db.beginTransaction()
        try {
            requireLiveDocument(documentId)
            val current = loadProgress(documentId)
            if (current == null) {
                db.insertOrThrow("reading_progress", null, values)
            } else {
                val newer = lifetimeOrdinal > current.readerLifetimeOrdinal ||
                    (lifetimeOrdinal == current.readerLifetimeOrdinal && activitySeq > current.activitySeq)
                if (newer) db.update("reading_progress", values, "document_id = ?", arrayOf(documentId))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Records only an already displayed local result. The caller must have consumed the
     * visibility admission and must pass the frozen candidate snapshot.
     *
     * The existing-session check and the insert run in one transaction. A retry compares
     * every frozen display field, not merely the payload digest.
     */
    fun recordHistoryDisplay(
        focusId: String,
        request: LexicalLookupRequest,
        display: HistoryDisplay,
        admittedAt: Long,
        dictionary: LookupAcknowledgement? = null,
    ): LearningUnitRef.Provisional? {
        require(focusId.isNotBlank())
        require(request.invalidReason() == null && request.contextText.length <= 4_000)
        require(display.slot >= 0 && display.gloss.isNotBlank() && display.gloss.length <= 12_000)
        require(SpanishNormalizer.isWellFormedUtf16(display.gloss))
        require(display.sourceSegments.matchesSegments(request.blockText) &&
            display.sourceSegments.all { request.containsInContext(it) })
        require(display.sourceSegments.size <= 64)
        val target = (display.targetEvidence as? LexicalPart.Available)?.value
        if (target != null) {
            require(target.targetText.length <= 12_000 && target.segments.size <= 64)
            require(target.targetTextHash == CanonicalHash.block(target.targetText))
            require(target.segments.matchesSegments(target.targetText))
        }
        if (display.part == HistoryDisplayPart.DICTIONARY) {
            val gesture = request.selectedSpan ?: request.tokenHint
            require(gesture != null && display.sourceSegments == listOf(gesture))
            if (dictionary != null) {
                require(dictionary.sessionId == focusId && dictionary.documentId == request.documentId &&
                    dictionary.blockId == request.blockId && dictionary.blockTextHash == request.blockTextHash)
                require(gesture.startUtf16 == dictionary.tokenStartUtf16 && gesture.endUtf16 == dictionary.tokenEndUtf16)
                require(dictionary.displayResolution == LookupResolution.AMBIGUOUS ||
                    display.role == HistoryCandidateRole.PRIMARY) { "A hidden primary cannot confirm a unit" }
                val ref = requireNotNull(display.dictionaryRef) { "Dictionary projection has no displayed reference" }
                val resource = display.provenance.resource
                val candidate = dictionary.candidates.singleOrNull { it.candidate.senseUid == ref.opaqueId }?.candidate
                require(ref.kind == SenseReferenceKind.LEGACY_MEANING_ID &&
                    (resource == null || ref.namespace == resource.id && ref.resourceVersion == resource.version) &&
                    display.engine?.legacyVersion == dictionary.dictionaryVersion &&
                    candidate != null && candidate.gloss == display.gloss &&
                    candidate.dictionaryVersion == dictionary.dictionaryVersion) {
                    "Dictionary projection differs from the displayed candidate"
                }
            }
        } else {
            require(dictionary == null && display.dictionaryRef == null && display.detectedKind != null)
            require(request.isContextualFocus(display.sourceSegments))
            require(HistoryDisplayCodec.disposition(display.disposition) in setOf("SELECTED", "AMBIGUOUS"))
        }
        val binding = HistoryDisplayCodec.binding(request)
        val frozenProjection = dictionary?.let { it.copy(candidates = it.candidates.sortedBy { row -> row.candidate.rank }) }
        val evidence = HistoryDisplayCodec.evidence(display, frozenProjection)
        require(evidence.length <= 64_000) { "Lookup display evidence is too large" }
        val disposition = HistoryDisplayCodec.disposition(display.disposition)
        db.beginTransaction()
        try {
            val document = loadDocumentMetadata(request.documentId)
            require(document != null && document.deletedAt == null &&
                document.contentHash == request.contentHash && document.blocksRevision == request.blocksRevision &&
                document.documentModelVersion == request.documentModelVersion) { "Document revision changed" }
            val block = readBlockSource(request.documentId, request.blockId)
            require(block != null && block.blockTextHash == request.blockTextHash && block.text == request.blockText) {
                "Stored block no longer matches the admitted display"
            }
            ensureLookupRoot(focusId, request.documentId, request.blockId, admittedAt, binding)
            var committedProvisional: String? = null
            val exists = db.rawQuery(
                """SELECT part, candidate_role, disposition, gloss, evidence, admitted_at, provisional_unit_id
                   FROM lookup_display_snapshots WHERE root_id = ? AND snapshot_key = ?""",
                arrayOf(focusId, display.key),
            ).use { cursor ->
                if (!cursor.moveToFirst()) false else {
                    require(cursor.getString(0) == display.part.name && cursor.getString(1) == display.role.name &&
                        cursor.getString(2) == disposition && cursor.getString(3) == display.gloss &&
                        cursor.getString(4) == evidence && cursor.getLong(5) == admittedAt) {
                        "Conflicting lookup display replay"
                    }
                    committedProvisional = cursor.getNullableString(6)
                    true
                }
            }
            if (exists && frozenProjection != null) {
                require(readEventSnapshot(focusId) == frozenProjection.toStoredSnapshot(frozenProjection.displayPayloadHash())) {
                    "Conflicting dictionary projection replay"
                }
            }
            if (!exists) {
                // Nested SQLite transaction participates in the enclosing root/snapshot transaction.
                if (frozenProjection != null) recordDisplayedLookup(frozenProjection)
                val provisional = if (display.part == HistoryDisplayPart.CONTEXTUAL) {
                    ensureProvisionalUnit(HistoryDisplayCodec.occurrenceKey(request, display))
                } else null
                val ordinal = db.rawQuery(
                    "SELECT COALESCE(MAX(admission_order) + 1, 0) FROM lookup_display_snapshots WHERE root_id = ?",
                    arrayOf(focusId),
                ).use { cursor -> check(cursor.moveToFirst()); cursor.getLong(0) }
                db.insertOrThrow("lookup_display_snapshots", null, ContentValues().apply {
                    put("root_id", focusId)
                    put("snapshot_key", display.key)
                    put("admission_order", ordinal)
                    put("admitted_at", admittedAt)
                    put("codec_version", HistoryDisplayCodec.VERSION)
                    put("part", display.part.name)
                    put("candidate_role", display.role.name)
                    put("disposition", disposition)
                    put("gloss", display.gloss)
                    put("evidence", evidence)
                    put("provisional_unit_id", provisional)
                })
                if (provisional != null) {
                    val created = db.insertWithOnConflict("provisional_learning_status", null, ContentValues().apply {
                        put("provisional_unit_id", provisional)
                        put("status", SavedWordStatus.AUTO_TRACKED.name)
                        put("created_at", admittedAt)
                        put("updated_at", admittedAt)
                    }, SQLiteDatabase.CONFLICT_IGNORE)
                    check(created != -1L || learningStatus(LearningUnitRef.Provisional(provisional)) != null)
                    committedProvisional = provisional
                }
            }
            db.setTransactionSuccessful()
            return committedProvisional?.let { LearningUnitRef.Provisional(it) }
        } finally {
            db.endTransaction()
        }
    }

    private fun ensureLookupRoot(id: String, documentId: String, blockId: String, time: Long, binding: String?) {
        val exists = db.rawQuery(
            "SELECT document_id, block_id, request_binding FROM logical_lookup_roots WHERE id = ?", arrayOf(id),
        ).use { cursor ->
            if (!cursor.moveToFirst()) false else {
                require(cursor.getString(0) == documentId && cursor.getString(1) == blockId &&
                    (binding == null || cursor.getNullableString(2) == binding)) { "Conflicting lookup focus binding" }
                true
            }
        }
        if (!exists) db.insertOrThrow("logical_lookup_roots", null, ContentValues().apply {
            put("id", id)
            put("document_id", documentId)
            put("block_id", blockId)
            put("first_admitted_at", time)
            put("request_binding", binding)
        })
    }

    private fun ensureProvisionalUnit(binding: String): String {
        val existing = db.rawQuery(
            "SELECT id FROM contextual_provisional_units WHERE occurrence_binding = ?", arrayOf(binding),
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        if (existing != null) return existing
        val id = java.util.UUID.randomUUID().toString()
        db.insertOrThrow("contextual_provisional_units", null, ContentValues().apply {
            put("id", id)
            put("occurrence_binding", binding)
        })
        return id
    }

    fun recordDisplayedLookup(ack: LookupAcknowledgement): String {
        require(ack.contextSentence.isNotEmpty()) { "context sentence is empty" }
        require(ack.contextSentence.length <= 4000) { "context sentence too long" }
        val blockText = readTextChunked(
            table = "document_blocks",
            where = "document_id = ? AND block_id = ?",
            args = arrayOf(ack.documentId, ack.blockId),
            column = "text",
        )
        val block = loadBlockMetadata(ack.documentId, ack.blockId)
            ?: throw IllegalArgumentException("unknown block")
        require(block.blockTextHash == ack.blockTextHash) { "block changed" }
        require(!blockText.contains('\u0000')) { "stored block contains unsupported NUL" }
        require(ack.tokenStartUtf16 in 0..blockText.length)
        require(ack.tokenEndUtf16 in ack.tokenStartUtf16..blockText.length)
        require(ack.tokenEndUtf16 > ack.tokenStartUtf16) { "empty token slice" }
        require(isCodePointBoundary(blockText, ack.tokenStartUtf16)) { "token start splits a surrogate pair" }
        require(isCodePointBoundary(blockText, ack.tokenEndUtf16)) { "token end splits a surrogate pair" }
        require(blockText.substring(ack.tokenStartUtf16, ack.tokenEndUtf16) == ack.surfaceForm) {
            "surface form does not match the token slice"
        }
        require(ack.normalizedForm == SpanishNormalizer.normalize(ack.surfaceForm)) {
            "normalized form does not match the surface form"
        }
        val sentence = SentenceSegmenter.boundsAt(blockText, ack.tokenStartUtf16, ack.tokenEndUtf16)
        val relativeStart = ack.tokenStartUtf16 - sentence.startUtf16
        val relativeEnd = ack.tokenEndUtf16 - sentence.startUtf16
        require(relativeStart >= 0 && relativeEnd <= sentence.text.length) {
            "token is outside the sentence snapshot"
        }
        val expectedContext = ContextClipper.clip(sentence.text, relativeStart, relativeEnd)
        require(expectedContext != null && expectedContext == ack.contextSentence) {
            "context sentence does not match the selected occurrence"
        }
        if (ack.displayResolution == LookupResolution.RESOLVED) {
            require(ack.candidates.size == 1) { "resolved result must have one candidate" }
        } else {
            require(ack.candidates.size >= 2) { "ambiguous result must have at least two candidates" }
        }
        val sortedCandidates = ack.candidates.sortedBy { it.candidate.rank }
        require(sortedCandidates.map { it.candidate.candidateKey }.toSet().size == sortedCandidates.size) {
            "duplicate candidate key"
        }
        require(sortedCandidates.map { it.candidate.rank }.toSet().size == sortedCandidates.size) {
            "duplicate candidate rank"
        }
        sortedCandidates.forEach { candidateSnapshot ->
            require(candidateSnapshot.candidate.dictionaryVersion == ack.dictionaryVersion) {
                "candidate dictionary version differs from the event"
            }
            require(candidateSnapshot.lexicalUnitId == LexicalIdentity.unitId(candidateSnapshot.candidate)) {
                "candidate lexical unit identity mismatch"
            }
        }
        val snapshot = ack.copy(candidates = sortedCandidates)
        val expected = snapshot.toStoredSnapshot(snapshot.displayPayloadHash())
        val occurrenceSentence = OccurrenceSentence(sentence.startUtf16, sentence.endUtf16)
        var constraint: SQLiteConstraintException? = null
        repeat(2) {
            try {
                return recordDisplayedLookupOnce(snapshot, expected, occurrenceSentence)
            } catch (error: SQLiteConstraintException) {
                // A concurrent caller may have committed the same session. Compare the
                // complete frozen row rather than silently accepting a digest match.
                val existing = readEventSnapshot(snapshot.sessionId)
                if (existing != null) {
                    require(existing == expected) { "session already has a different display payload" }
                    return snapshot.sessionId
                }
                constraint = error
            }
        }
        throw constraint ?: IllegalStateException("lookup recording failed")
    }

    private fun recordDisplayedLookupOnce(
        snapshot: LookupAcknowledgement,
        expected: StoredEventSnapshot,
        sentence: OccurrenceSentence,
    ): String {
        db.beginTransaction()
        try {
            requireLiveDocument(snapshot.documentId)
            val existing = readEventSnapshot(snapshot.sessionId)
            if (existing != null) {
                require(existing == expected) { "session already has a different display payload" }
                db.setTransactionSuccessful()
                return snapshot.sessionId
            }
            val occurrenceKey = CanonicalHash.occurrence(
                snapshot.documentId, snapshot.blockId, snapshot.tokenStartUtf16,
                snapshot.tokenEndUtf16, snapshot.normalizedForm, snapshot.blockTextHash,
            )
            val units = expected.candidates.associateWith { stored ->
                val candidate = snapshot.candidates.first { it.candidate.rank == stored.rank }.candidate
                ensureLexicalUnit(candidate, snapshot.occurredAt)
            }
            val directUnit = if (snapshot.displayResolution == LookupResolution.RESOLVED) {
                units.getValue(expected.candidates.single())
            } else null
            val eventValues = ContentValues().apply {
                put("id", snapshot.sessionId)
                put("document_id", snapshot.documentId)
                put("block_id", snapshot.blockId)
                put("block_text_hash", snapshot.blockTextHash)
                put("occurrence_key", occurrenceKey)
                put("token_start_utf16", snapshot.tokenStartUtf16)
                put("token_end_utf16", snapshot.tokenEndUtf16)
                put("surface_form", snapshot.surfaceForm)
                put("normalized_form", snapshot.normalizedForm)
                put("context_sentence", snapshot.contextSentence)
                put("display_payload_hash", expected.displayPayloadHash)
                put("display_committed", 0)
                put("display_resolution", snapshot.displayResolution.name)
                put("display_lexical_unit_id", directUnit)
                put("candidate_count", expected.candidates.size)
                put("resolution", snapshot.displayResolution.name)
                put("resolution_source", if (directUnit != null) LookupResolutionSource.DIRECT.name else null)
                put("lexical_unit_id", directUnit)
                put("dictionary_version", snapshot.dictionaryVersion)
                put("result_source", snapshot.resultSource.name)
                put("trigger", snapshot.trigger.name)
                put("occurred_at", snapshot.occurredAt)
            }
            db.insertOrThrow("lookup_events", null, eventValues)
            expected.candidates.forEach { stored ->
                db.insertOrThrow("lookup_candidates", null, ContentValues().apply {
                    put("event_id", snapshot.sessionId)
                    put("candidate_key", stored.candidateKey)
                    put("rank", stored.rank)
                    put("lexeme_uid", stored.lexemeUid)
                    put("sense_uid", stored.senseUid)
                    put("form_uid", stored.formUid)
                    put("lexical_unit_id", stored.lexicalUnitId)
                    put("lemma", stored.lemma)
                    put("pos", stored.pos)
                    put("upos", stored.upos)
                    put("gloss", stored.gloss)
                    put("dictionary_version", stored.dictionaryVersion)
                })
            }
            val candidateCount = db.rawQuery(
                "SELECT COUNT(*) FROM lookup_candidates WHERE event_id = ?",
                arrayOf(snapshot.sessionId),
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }
            require(candidateCount == expected.candidateCount) { "candidate row count mismatch" }
            val versionMismatch = db.rawQuery(
                "SELECT COUNT(*) FROM lookup_candidates " +
                    "WHERE event_id = ? AND (dictionary_version <> ? OR lexical_unit_id IS NULL)",
                arrayOf(snapshot.sessionId, snapshot.dictionaryVersion),
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }
            require(versionMismatch == 0) { "candidate version or lexical unit mismatch" }
            if (directUnit != null) {
                val directMismatch = db.rawQuery(
                    "SELECT COUNT(*) FROM lookup_candidates " +
                        "WHERE event_id = ? AND lexical_unit_id = ?",
                    arrayOf(snapshot.sessionId, directUnit),
                ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }
                require(directMismatch == 1) { "direct display unit mismatch" }
            }
            val finalized = db.update(
                "lookup_events",
                ContentValues().apply { put("display_committed", 1) },
                "id = ? AND display_committed = 0",
                arrayOf(snapshot.sessionId),
            )
            require(finalized == 1) { "lookup event finalization failed" }
            ensureLookupRoot(snapshot.sessionId, snapshot.documentId, snapshot.blockId, snapshot.occurredAt, null)
            directUnit?.let { unitId ->
                db.insertWithOnConflict(
                    "saved_words", null,
                    ContentValues().apply {
                        put("lexical_unit_id", unitId)
                        put("status", SavedWordStatus.AUTO_TRACKED.name)
                        put("created_at", snapshot.occurredAt)
                        put("updated_at", snapshot.occurredAt)
                    },
                    SQLiteDatabase.CONFLICT_IGNORE,
                )
                // A confirmed resolved display starts a new decay cycle in the same
                // transaction as the event. The sentence that contains this lookup is
                // not an encounter of the new cycle.
                encounterStore.resetEpochLocked(
                    lexicalUnitId = unitId,
                    lookupEventId = snapshot.sessionId,
                    resetBlockId = snapshot.blockId,
                    resetSentenceStartUtf16 = sentence.startUtf16,
                    resetSentenceEndUtf16 = sentence.endUtf16,
                ) ?: encounterStore.ensureEpochLocked(unitId)
            }
            db.setTransactionSuccessful()
            return snapshot.sessionId
        } finally {
            db.endTransaction()
        }
    }

    fun promoteCandidate(eventId: String, candidateKey: String, now: Long = System.currentTimeMillis()) {
        db.beginTransaction()
        try {
            val event = db.rawQuery(
                "SELECT e.display_committed, e.display_resolution, e.resolution, e.selected_candidate_key, " +
                    "e.dictionary_version FROM lookup_events e JOIN documents d ON d.id = e.document_id " +
                    "WHERE e.id = ? AND d.deleted_at IS NULL",
                arrayOf(eventId),
            ).use { cursor ->
                if (!cursor.moveToFirst()) null else EventPromotionState(
                    displayCommitted = cursor.getInt(0),
                    displayResolution = cursor.getString(1),
                    resolution = cursor.getString(2),
                    selectedCandidateKey = cursor.getNullableString(3),
                    dictionaryVersion = cursor.getString(4),
                )
            }
            require(event != null) { "unknown lookup event" }
            require(event.displayCommitted == 1) { "lookup event is not committed" }
            if (event.resolution == LookupResolution.RESOLVED.name) {
                require(event.selectedCandidateKey == candidateKey) {
                    "lookup event was already resolved with a different candidate"
                }
                db.setTransactionSuccessful()
                return
            }
            require(event.displayResolution == LookupResolution.AMBIGUOUS.name &&
                event.resolution == LookupResolution.AMBIGUOUS.name) { "event is not promotable" }
            val unitId = db.rawQuery(
                "SELECT lexical_unit_id FROM lookup_candidates " +
                    "WHERE event_id = ? AND candidate_key = ? AND dictionary_version = ?",
                arrayOf(eventId, candidateKey, event.dictionaryVersion),
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                ?: throw IllegalArgumentException("candidate not found in event")
            val updated = db.update(
                "lookup_events",
                ContentValues().apply {
                    put("resolution", LookupResolution.RESOLVED.name)
                    put("resolution_source", LookupResolutionSource.USER_SELECTED.name)
                    put("lexical_unit_id", unitId)
                    put("selected_candidate_key", candidateKey)
                    put("selected_at", now)
                },
                "id = ? AND display_committed = 1 AND resolution = ?",
                arrayOf(eventId, LookupResolution.AMBIGUOUS.name),
            )
            require(updated == 1) { "candidate promotion lost a concurrent race" }
            db.insertWithOnConflict(
                "saved_words", null,
                ContentValues().apply {
                    put("lexical_unit_id", unitId)
                    put("status", SavedWordStatus.AUTO_TRACKED.name)
                    put("created_at", now)
                    put("updated_at", now)
                },
                SQLiteDatabase.CONFLICT_IGNORE,
            )
            // A durably recorded promotion is a confirmed identity too, so it starts a
            // new cycle exactly like a direct resolved display. The promoted
            // occurrence itself is not an encounter of the new cycle.
            val promoted = readEventSentence(eventId)
            if (promoted != null) {
                encounterStore.resetEpochLocked(
                    lexicalUnitId = unitId,
                    lookupEventId = eventId,
                    resetBlockId = promoted.blockId,
                    resetSentenceStartUtf16 = promoted.startUtf16,
                    resetSentenceEndUtf16 = promoted.endUtf16,
                ) ?: encounterStore.ensureEpochLocked(unitId)
            } else {
                encounterStore.ensureEpochLocked(unitId)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * A committed local display is a learning highlight even when the local
     * result is ambiguous. Ambiguity must not be promoted to a resolved lexical
     * unit just to make the occurrence visible. Repeated lookups of the same
     * occurrence share one highlight.
     *
     * An explicit "learned" mark suppresses the amber marking of an occurrence only
     * when that occurrence was confirmed for the exact unit *before* the mark was
     * set. Occurrences confirmed afterwards are new evidence: the user met the word
     * again after declaring it learned, so the marking of that later occurrence is
     * restored while the KNOWN status itself stays. An ambiguous occurrence (no
     * committed unit) always keeps its marking, because its identity was never
     * established and a status on one value must never spread to it.
     *
     * The moments come from existing columns only: `occurred_at` for a direct
     * resolved lookup, `selected_at` for a confirmed promotion, and
     * `saved_words.updated_at` for the manual status change. Equal timestamps are
     * not proof of a later event: suppression needs a strictly later confirmation.
     */
    fun highlights(documentId: String): List<HighlightOccurrence> {
        val legacy = dictionaryHighlights(documentId)
        val snapshots = provisionalVocabulary.markable(documentId)
        if (snapshots.isEmpty()) return legacy
        val document = loadDocumentMetadata(documentId)
        val blocks = mutableMapOf<String, BlockSource?>()
        val provisional = snapshots.flatMap { snapshot ->
            val id = snapshot.identity.blockId
            if (id !in blocks) blocks[id] = readBlockSource(documentId, id)
            if (!verifyProvisionalSource(snapshot, document, blocks[id])) emptyList() else {
                snapshot.source.segments.map { span ->
                    HighlightOccurrence(id, span.startUtf16, span.endUtf16, null, LearningIntensity.HIGH)
                }
            }
        }
        return legacy + provisional
    }

    private fun dictionaryHighlights(documentId: String): List<HighlightOccurrence> {
        val store = EncounterStore(db)
        val rows = mutableListOf<RawHighlight>()
        // One row per exact span with its *final* resolution, so a promoted occurrence
        // is treated as confirmed evidence and not as the ambiguity it originally
        // displayed. Conflicting values on one span are visible here, never collapsed.
        db.rawQuery(
            """SELECT e.block_id, e.token_start_utf16, e.token_end_utf16,
                      e.lexical_unit_id, e.resolution,
                      COALESCE(
                          CASE e.resolution_source
                              WHEN 'USER_SELECTED' THEN e.selected_at
                              ELSE e.occurred_at
                          END,
                          e.occurred_at) AS confirmed_at
               FROM lookup_events e
               WHERE e.document_id = ? AND e.display_committed = 1
               ORDER BY e.block_id, e.token_start_utf16, e.token_end_utf16,
                        confirmed_at, e.id""",
            arrayOf(documentId),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                rows += RawHighlight(
                    blockId = cursor.getString(0),
                    startUtf16 = cursor.getInt(1),
                    endUtf16 = cursor.getInt(2),
                    lexicalUnitId = if (cursor.isNull(3)) null else cursor.getString(3),
                    resolution = cursor.getString(4),
                    confirmedAt = cursor.getLong(5),
                )
            }
        }
        if (rows.isEmpty()) return emptyList()

        // Batch the two facts the projection needs: the manual status of every unit on
        // screen, and its current-cycle encounter count.
        val unitIds = rows.mapNotNull { it.lexicalUnitId }.toSet()
        val states = store.statesOf(unitIds)
        val knownSince = knownMarkedAt(unitIds)

        // One span can carry several events. Its marking is decided by the latest
        // confirmed value of that exact span, so a stale duplicate cannot resurrect a
        // suppressed highlight and a conflict cannot silently pick a winner.
        val bySpan = LinkedHashMap<String, MutableList<RawHighlight>>()
        rows.forEach { row ->
            bySpan.getOrPut("${row.blockId}|${row.startUtf16}|${row.endUtf16}") { mutableListOf() } += row
        }
        val result = mutableListOf<HighlightOccurrence>()
        bySpan.values.forEach { spanRows ->
            val confirmed = spanRows.filter {
                it.resolution == LookupResolution.RESOLVED.name && it.lexicalUnitId != null
            }
            val unresolved = spanRows.any {
                it.resolution != LookupResolution.RESOLVED.name || it.lexicalUnitId == null
            }
            val distinctUnits = confirmed.mapNotNull { it.lexicalUnitId }.toSet()
            val first = spanRows.first()

            // Precedence 1 and 2: an independent unresolved ambiguity, or a conflict of
            // two values on one exact span, is always HIGH and is never attributed to a
            // unit. A PINNED or KNOWN status on some other unit must not hide it, because
            // the independent marking has no established identity to gate.
            if (distinctUnits.size != 1 || unresolved) {
                result += HighlightOccurrence(
                    first.blockId, first.startUtf16, first.endUtf16,
                    lexicalUnitId = null, intensity = LearningIntensity.HIGH,
                )
                return@forEach
            }

            // Precedence 3: a PINNED unit is always HIGH for its confirmed marking.
            val unitId = distinctUnits.single()
            val state = states[unitId] ?: return@forEach
            if (state.status == SavedWordStatus.PINNED) {
                result += HighlightOccurrence(
                    first.blockId, first.startUtf16, first.endUtf16,
                    lexicalUnitId = unitId, intensity = LearningIntensity.HIGH,
                )
                return@forEach
            }

            // Precedence 4: KNOWN suppresses occurrences confirmed before (or at) the
            // manual mark, and is reactivated by a strictly later confirmation.
            val reactivated = knownSince[unitId]?.let { knownAt ->
                latestConfirmedUnitAt(spanRows, unitId) > knownAt
            } ?: false
            if (state.status == SavedWordStatus.KNOWN && !reactivated) return@forEach

            // Precedence 5: every other confirmed occurrence uses the automatic level.
            val level = state.automaticIntensity
            if (level != LearningIntensity.NONE) {
                result += HighlightOccurrence(
                    first.blockId, first.startUtf16, first.endUtf16,
                    lexicalUnitId = unitId, intensity = level,
                )
            }
        }
        return result.sortedWith(
            compareBy<HighlightOccurrence> { it.blockId }
                .thenBy { it.tokenStartUtf16 }
                .thenBy { it.tokenEndUtf16 },
        )
    }

    /**
     * The moment each unit was manually marked KNOWN, or absent when it is not KNOWN.
     * `saved_words.updated_at` is that moment; a no-op status write does not move it.
     */
    private fun knownMarkedAt(unitIds: Set<String>): Map<String, Long> {
        if (unitIds.isEmpty()) return emptyMap()
        val result = LinkedHashMap<String, Long>()
        val placeholders = unitIds.joinToString(",") { "?" }
        db.rawQuery(
            "SELECT lexical_unit_id, updated_at FROM saved_words " +
                "WHERE status = 'KNOWN' AND lexical_unit_id IN ($placeholders)",
            unitIds.toTypedArray(),
        ).use { cursor ->
            while (cursor.moveToNext()) result[cursor.getString(0)] = cursor.getLong(1)
        }
        return result
    }

    /**
     * The latest moment at which the exact span was confirmed for [unitId]. Only a
     * RESOLVED event counts, and a promotion contributes its `selected_at`.
     */
    private fun latestConfirmedUnitAt(spanRows: List<RawHighlight>, unitId: String): Long =
        spanRows.filter { it.lexicalUnitId == unitId && it.resolution == LookupResolution.RESOLVED.name }
            .maxOfOrNull { it.confirmedAt } ?: Long.MIN_VALUE

    /**
     * Committed occurrences that can qualify as encounters: only a confirmed
     * RESOLVED identity of the exact unit. An ambiguous display is excluded because
     * its value was never established, and a FORM_ONLY candidate is excluded because
     * it has no confirmed meaning.
     */
    fun confirmedOccurrences(documentId: String): List<ConfirmedOccurrence> =
        // The store resolves exact spans without collapsing conflicts: a span with two
        // values, an unresolved ambiguity or a non-confirmed unit kind yields no source.
        EncounterStore(db).confirmedEncounterSources(documentId).map { source ->
            ConfirmedOccurrence(
                blockId = source.blockId,
                tokenStartUtf16 = source.tokenStartUtf16,
                tokenEndUtf16 = source.tokenEndUtf16,
                lexicalUnitId = source.lexicalUnitId,
                expectedEpoch = source.expectedEpoch,
                evidenceLookupEventId = source.evidenceLookupEventId,
            )
        }

    fun history(limit: Int = 100): List<LookupEventRecord> {
        require(limit >= 0)
        val rows = linkedMapOf<String, LookupEventRecord>()
        val displays = mutableMapOf<String, MutableList<HistoryDisplayRecord>>()
        db.rawQuery(
            """WITH recent AS (
                   SELECT * FROM logical_lookup_roots
                   ORDER BY first_admitted_at DESC, id DESC LIMIT ?
               )
               SELECT r.id, r.document_id, d.title, e.surface_form, e.resolution, r.first_admitted_at,
                      l.lemma, e.display_resolution,
                      (SELECT GROUP_CONCAT(g.gloss, ' · ') FROM
                          (SELECT c.gloss FROM lookup_candidates c WHERE c.event_id = e.id ORDER BY c.rank) g),
                      (SELECT gloss FROM lookup_candidates
                          WHERE event_id = e.id AND candidate_key = e.selected_candidate_key),
                      s.part, s.candidate_role, s.disposition, s.gloss, s.evidence
               FROM recent r
               JOIN documents d ON d.id = r.document_id
               LEFT JOIN lookup_events e ON e.id = r.id AND e.display_committed = 1
               LEFT JOIN lexical_units l ON l.id = e.lexical_unit_id
               LEFT JOIN lookup_display_snapshots s ON s.root_id = r.id
               ORDER BY r.first_admitted_at DESC, r.id DESC, s.admission_order ASC""",
            arrayOf(limit.toString()),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0)
                val part = cursor.getNullableString(10)?.let(HistoryDisplayPart::valueOf)
                val gloss = cursor.getNullableString(13)
                val display = if (part != null && gloss != null) {
                    HistoryDisplayRecord(
                        part, HistoryCandidateRole.valueOf(cursor.getString(11)), cursor.getString(12), gloss,
                        HistoryDisplayCodec.sourceSegments(cursor.getString(14)),
                    )
                } else null
                if (display != null) displays.getOrPut(id) { mutableListOf() } += display
                if (id !in rows) {
                    val resolution = cursor.getNullableString(4)?.let(LookupResolution::valueOf)
                        ?: if (cursor.getNullableString(12) == "AMBIGUOUS") LookupResolution.AMBIGUOUS
                        else LookupResolution.RESOLVED
                    rows[id] = LookupEventRecord(
                        id = id,
                        documentId = cursor.getString(1),
                        documentTitle = cursor.getString(2),
                        surfaceForm = display?.sourceForm ?: cursor.getString(3),
                        lemma = cursor.getNullableString(6),
                        gloss = cursor.getNullableString(8) ?: gloss,
                        resolution = resolution,
                        occurredAt = cursor.getLong(5),
                        selectedCandidateGloss = cursor.getNullableString(9),
                        originalDictionaryResolution = cursor.getNullableString(7)?.let(LookupResolution::valueOf),
                        headingSourceSegments = display?.sourceSegments.orEmpty(),
                    )
                }
            }
        }
        return rows.values.map { it.copy(displays = displays[it.id].orEmpty()) }
    }

    /**
     * Read-only Vocabulary composition. `saved_words` is the source of the
     * collection; lexical units that exist only as unchosen ambiguous candidates
     * are excluded. Encounter counts and last-encounter times cover the whole
     * collection, not only the visible window, and count only committed resolved
     * events attributed to the exact `lexical_unit_id`.
     *
     * A single grouped statement supplies the list rows, so there is no N+1 query
     * per entry.
     */
    private val provisionalVocabulary get() = ProvisionalVocabulary(db)

    fun vocabularyEntries(): List<VocabularyEntry> {
        val dictionary = dictionaryVocabularyEntries()
        val provisional = provisionalVocabulary.entries()
        if (provisional.isEmpty()) return dictionary
        return (dictionary + provisional).sortedWith(
            compareByDescending<VocabularyEntry> { it.lastEncounterAt ?: 0L }
                .thenBy { SpanishNormalizer.normalize(it.heading) }.thenBy { it.lexicalUnitId },
        )
    }

    private fun dictionaryVocabularyEntries(): List<VocabularyEntry> {
        val result = mutableListOf<VocabularyEntry>()
        db.rawQuery(
            """SELECT l.id, l.lemma, l.gloss_snapshot, l.display_form, l.pos, l.upos,
                      s.status,
                      COALESCE(e.encounters, 0) AS encounters,
                      e.last_encounter
               FROM saved_words s
               JOIN lexical_units l ON l.id = s.lexical_unit_id
               LEFT JOIN (
                   SELECT lexical_unit_id,
                          COUNT(*) AS encounters,
                          MAX(occurred_at) AS last_encounter
                   FROM lookup_events
                   WHERE display_committed = 1
                     AND resolution = 'RESOLVED'
                     AND lexical_unit_id IS NOT NULL
                   GROUP BY lexical_unit_id
               ) e ON e.lexical_unit_id = l.id
               ORDER BY COALESCE(e.last_encounter, 0) DESC, l.normalized_lemma, l.id""",
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val unitId = cursor.getString(0)
                result += VocabularyEntry(
                    lexicalUnitId = unitId,
                    lemma = cursor.getString(1),
                    gloss = cursor.getNullableString(2),
                    displayForm = cursor.getString(3),
                    pos = cursor.getNullableString(4),
                    upos = cursor.getNullableString(5),
                    status = runCatching { SavedWordStatus.valueOf(cursor.getString(6)) }
                        .getOrDefault(SavedWordStatus.AUTO_TRACKED),
                    encounterCount = cursor.getInt(7),
                    lastEncounterAt = cursor.getNullableLong(8),
                    forms = emptyList(),
                )
            }
        }
        if (result.isEmpty()) return result

        // One grouped read for every encountered form of the whole collection.
        val forms = mutableMapOf<String, MutableList<String>>()
        db.rawQuery(
            """SELECT lexical_unit_id, surface_form, COUNT(*) AS uses
               FROM lookup_events
               WHERE display_committed = 1
                 AND resolution = 'RESOLVED'
                 AND lexical_unit_id IS NOT NULL
               GROUP BY lexical_unit_id, surface_form
               ORDER BY lexical_unit_id, uses DESC, surface_form""",
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                forms.getOrPut(cursor.getString(0)) { mutableListOf() } += cursor.getString(1)
            }
        }
        return result.map { entry -> entry.copy(forms = forms[entry.lexicalUnitId].orEmpty()) }
    }

    /**
     * Read-only detail for one exact vocabulary unit. Contexts come from the
     * committed resolved events attributed to that same unit; no other unit's
     * contexts are mixed in and nothing is generated or re-translated.
     */
    fun vocabularyDetail(lexicalUnitId: String): VocabularyDetail? {
        val entries = vocabularyEntries()
        val entry = entries.firstOrNull { it.lexicalUnitId == lexicalUnitId } ?: return null
        val unit = entry.unit
        if (unit is LearningUnitRef.Provisional) return provisionalDetail(entry, unit)
        val read = readVocabularyContexts(lexicalUnitId)
        return VocabularyDetail(
            entry = entry,
            contexts = read.groups.map { it.representative },
            totalContextCount = read.totalDistinct,
            distinctContexts = read.groups,
            unverifiedLookupEventCount = read.unverifiedEventCount,
            unavailableSnapshots = read.unavailableSnapshots,
        )
    }

    private fun provisionalDetail(entry: VocabularyEntry, unit: LearningUnitRef.Provisional): VocabularyDetail {
        val snapshots = provisionalVocabulary.snapshots(unit)
        val document = snapshots.firstOrNull()?.let { loadDocumentMetadata(it.identity.documentId) }
        val blocks = mutableMapOf<String, BlockSource?>()
        val byContext = snapshots.bySavedContext()
        val groups = byContext.values.take(VOCABULARY_CONTEXT_LIMIT).map { matches ->
            val snapshot = matches.first()
            val block = if (document?.deletedAt == null && document != null) {
                val key = snapshot.identity.blockId
                if (key !in blocks) blocks[key] = readBlockSource(document.id, key)
                blocks[key]
            } else null
            VocabularyContextGroup(snapshot.identity, snapshot.context(verifyProvisionalSource(snapshot, document, block)),
                matches.map { it.evidence.eventId }.distinct().size)
        }
        return VocabularyDetail(entry, groups.map { it.representative }, byContext.size, groups,
            contextualEvidence = snapshots.map { it.evidence })
    }

    private fun verifyProvisionalSource(
        snapshot: ProvisionalSnapshot,
        document: StoredDocument?,
        block: BlockSource?,
    ): Boolean {
        val source = snapshot.source
        return document != null && document.deletedAt == null && snapshot.identity.documentId == document.id &&
            document.contentHash == source.contentHash && document.documentModelVersion == source.documentModelVersion &&
            document.blocksRevision == source.blocksRevision && block != null &&
            block.blockTextHash == snapshot.identity.blockTextHash &&
            listOf(source.context).matchesSegments(block.text) && source.segments.matchesSegments(block.text) &&
            source.segments.all { it.startUtf16 >= source.context.startUtf16 && it.endUtf16 <= source.context.endUtf16 }
    }

    /**
     * Distinct saved contexts of one exact unit, newest first, deduplicated *before*
     * the display cap.
     *
     * Identity is the typed sentence tuple, derived from the stored block with the
     * existing segmenter. Text equality and the token span are deliberately not used:
     * the same sentence reached through different words or repeated taps is one
     * context, while identical text elsewhere is another. A group's representative is
     * its newest event (then the lowest event id), matching the established order.
     *
     * Blocks are read once per (document, block) with the chunk-safe reader and reused
     * for every event of that block, so a long context history does not issue one full
     * block read per event. The whole read is one pass: the verified distinct groups,
     * their events and the unverifiable count come from the same traversal.
     */
    private fun readVocabularyContexts(lexicalUnitId: String): ContextRead {
        db.beginTransactionNonExclusive()
        try {
            return readVocabularyContextsSnapshot(lexicalUnitId)
        } finally {
            db.endTransaction()
        }
    }

    private fun readVocabularyContextsSnapshot(lexicalUnitId: String): ContextRead {
        db.rawQuery(
            """SELECT e.id, e.surface_form, e.context_sentence, e.document_id, d.title,
                      e.occurred_at, e.block_id, e.block_text_hash,
                      e.token_start_utf16, e.token_end_utf16, d.deleted_at,
                      p.sentence_start_utf16, p.sentence_end_utf16, b.block_text_hash
               FROM lookup_events e
               JOIN documents d ON d.id = e.document_id
               LEFT JOIN deleted_context_positions p ON p.event_id = e.id
               LEFT JOIN document_blocks b ON b.document_id = e.document_id AND b.block_id = e.block_id
               WHERE e.display_committed = 1
                 AND e.resolution = 'RESOLVED'
                 AND e.lexical_unit_id = ?
               ORDER BY e.occurred_at DESC, e.id ASC""",
            arrayOf(lexicalUnitId),
        ).use { cursor ->
            // One metadata query and one chunk-safe text read per block, cached together.
            // Absence is cached via containsKey below: a nullable getOrPut would treat the
            // stored null as "absent" and re-query the block for every event.
            val blocks = mutableMapOf<Pair<String, String>, BlockSource?>()
            // The same token span in the same block always segments to the same sentence.
            // The key must carry the FULL block identity: the same offsets in two blocks
            // of one document are different sentences, and a document-only key would
            // reuse one block's bounds for another.
            val bounds = mutableMapOf<Pair<String, String>, MutableMap<Pair<Int, Int>, SentenceBounds?>>()
            // Events arrive newest first, so the first event of a key is its representative.
            val grouped = LinkedHashMap<SentenceIdentity, VocabularyContextGroup>()
            var unverified = 0
            val unavailableSnapshots = mutableListOf<VocabularyContext>()
            while (cursor.moveToNext()) {
                val context = VocabularyContext(
                    eventId = cursor.getString(0),
                    surfaceForm = cursor.getString(1),
                    sentence = cursor.getString(2),
                    documentId = cursor.getString(3),
                    documentTitle = cursor.getString(4),
                    occurredAt = cursor.getLong(5),
                    sourceAvailable = cursor.isNull(10),
                )
                val blockId = cursor.getString(6)
                val eventBlockHash = cursor.getString(7)
                val tokenStart = cursor.getInt(8)
                val tokenEnd = cursor.getInt(9)
                val blockKey = context.documentId to blockId

                val offsets = if (context.sourceAvailable) {
                    val block = if (blocks.containsKey(blockKey)) blocks[blockKey] else {
                        readBlockSource(context.documentId, blockId).also { blocks[blockKey] = it }
                    }
                    verifiedSentence(block, eventBlockHash, tokenStart, tokenEnd, bounds.getOrPut(blockKey) { mutableMapOf() })
                        ?.let { it.startUtf16 to it.endUtf16 }
                } else if (!cursor.isNull(11) && eventBlockHash == cursor.getString(13)) {
                    cursor.getInt(11) to cursor.getInt(12)
                } else null
                if (offsets == null) {
                    unverified += 1
                    if (!context.sourceAvailable && unavailableSnapshots.size < VOCABULARY_CONTEXT_LIMIT) {
                        unavailableSnapshots += context
                    }
                    continue
                }
                val identity = SentenceIdentity(
                    context.documentId, blockId, eventBlockHash, offsets.first, offsets.second,
                )
                val existing = grouped[identity]
                grouped[identity] = if (existing == null) {
                    VocabularyContextGroup(identity, context, 1)
                } else {
                    existing.copy(eventCount = existing.eventCount + 1)
                }
            }
            return ContextRead(
                groups = grouped.values.take(VOCABULARY_CONTEXT_LIMIT),
                totalDistinct = grouped.size,
                unverifiedEventCount = unverified,
                unavailableSnapshots = unavailableSnapshots,
            )
        }
    }

    /**
     * Metadata and chunk-safe text of one stored block, read once per block.
     *
     * Returns null only when the block row genuinely does not exist. Any other failure
     * (an unreadable or malformed text column) is rethrown: an unexpected database
     * error must reach the caller's existing error path, not be reported as missing
     * vocabulary history.
     */
    private fun readBlockSource(documentId: String, blockId: String): BlockSource? {
        blockSourceReadsForTest += 1
        val metadata = db.rawQuery(
            "SELECT ordinal, block_text_hash FROM document_blocks " +
                "WHERE document_id = ? AND block_id = ?",
            arrayOf(documentId, blockId),
        ).use { row ->
            if (!row.moveToFirst()) null else row.getInt(0) to row.getString(1)
        } ?: return null
        val text = readTextChunked(
            table = "document_blocks",
            where = "document_id = ? AND block_id = ?",
            args = arrayOf(documentId, blockId),
            column = "text",
        )
        if (CanonicalHash.block(text) != metadata.second) return null
        return BlockSource(ordinal = metadata.first, blockTextHash = metadata.second, text = text)
    }

    private fun verifiedSentence(
        block: BlockSource?,
        eventBlockHash: String,
        tokenStart: Int,
        tokenEnd: Int,
        cache: MutableMap<Pair<Int, Int>, SentenceBounds?>,
    ): SentenceBounds? {
        if (block == null || block.blockTextHash != eventBlockHash) return null
        val text = block.text
        if (tokenStart < 0 || tokenEnd <= tokenStart || tokenEnd > text.length ||
            !isCodePointBoundary(text, tokenStart) || !isCodePointBoundary(text, tokenEnd)
        ) return null
        val key = tokenStart to tokenEnd
        if (cache.containsKey(key)) return cache[key]
        val bounds = SentenceSegmenter.boundsAt(text, tokenStart, tokenEnd)
        return bounds.takeIf {
            it.startUtf16 in 0..tokenStart && it.endUtf16 in tokenEnd..text.length &&
                isCodePointBoundary(text, it.startUtf16) && isCodePointBoundary(text, it.endUtf16)
        }.also { cache[key] = it }
    }

    private data class BlockSource(
        val ordinal: Int,
        val blockTextHash: String,
        val text: String,
    )

    /**
     * Resolves the exact committed RESOLVED event a Vocabulary card asked to open.
     *
     * Only the event row and its active document are read here; the block text is
     * deliberately left to the Reader, which validates the stored coordinates against
     * the single model it is about to publish. A missing, soft-deleted, uncommitted,
     * ambiguous or retargeted event is refused instead of being guessed. Nothing is
     * written: the lookup cannot alter history, progress or recency.
     */
    fun lookupVocabularyContext(request: VocabularyContextRequest): VocabularyContextLookup {
        if (request.unit.id != request.lexicalUnitId) return unavailableProvisionalContext()
        val unit = request.unit
        if (unit is LearningUnitRef.Provisional) {
            val key = request.snapshotKey ?: return unavailableProvisionalContext()
            val snapshot = provisionalVocabulary.snapshot(unit, request.eventId, key) ?: return unavailableProvisionalContext()
            if (snapshot.identity != request.identity) return unavailableProvisionalContext()
            val document = loadDocumentMetadata(snapshot.identity.documentId)
            val block = if (document?.deletedAt == null && document != null) {
                readBlockSource(document.id, snapshot.identity.blockId)
            } else null
            if (!verifyProvisionalSource(snapshot, document, block)) return unavailableProvisionalContext()
            val first = snapshot.source.segments.first()
            return VocabularyContextLookup.Found(CommittedVocabularyContext(
                snapshot.identity.documentId, snapshot.identity.blockId, snapshot.identity.blockTextHash,
                first.startUtf16, first.endUtf16, first.surface, snapshot.source,
            ))
        }
        return db.rawQuery(
            """SELECT e.document_id, e.block_id, e.block_text_hash, b.block_text_hash,
                      e.token_start_utf16, e.token_end_utf16, e.surface_form
               FROM lookup_events e
               JOIN documents d ON d.id = e.document_id
               JOIN document_blocks b
                 ON b.document_id = e.document_id AND b.block_id = e.block_id
               WHERE e.id = ?
                 AND e.lexical_unit_id = ?
                 AND e.document_id = ?
                 AND e.display_committed = 1
                 AND e.resolution = 'RESOLVED'
                 AND d.deleted_at IS NULL""",
            arrayOf(request.eventId, request.lexicalUnitId, request.identity.documentId),
        ).use { cursor ->
            if (!cursor.moveToFirst()) {
                return@use VocabularyContextLookup.Unavailable(
                    "This saved context is no longer available.",
                )
            }
            val documentId = cursor.getString(0)
            val blockId = cursor.getString(1)
            val eventBlockTextHash = cursor.getString(2)
            val storedBlockTextHash = cursor.getString(3)
            val tokenStart = cursor.getInt(4)
            val tokenEnd = cursor.getInt(5)
            val surfaceForm = cursor.getString(6)
            if (documentId != request.identity.documentId || blockId != request.identity.blockId) {
                return@use VocabularyContextLookup.Unavailable(
                    "This saved context no longer matches the stored source.",
                )
            }
            if (eventBlockTextHash != storedBlockTextHash ||
                storedBlockTextHash != request.identity.blockTextHash
            ) {
                return@use VocabularyContextLookup.Unavailable(
                    "The source for this saved context has changed.",
                )
            }
            if (tokenStart < 0 || tokenEnd <= tokenStart) {
                return@use VocabularyContextLookup.Unavailable(
                    "The saved position is not valid in the stored text.",
                )
            }
            VocabularyContextLookup.Found(
                CommittedVocabularyContext(
                    documentId = documentId,
                    blockId = blockId,
                    blockTextHash = storedBlockTextHash,
                    tokenStartUtf16 = tokenStart,
                    tokenEndUtf16 = tokenEnd,
                    surfaceForm = surfaceForm,
                ),
            )
        }

    }

    private fun unavailableProvisionalContext() =
        VocabularyContextLookup.Unavailable("This saved context no longer matches an available source.")

    /**
     * Total distinct saved contexts of a dictionary or provisional unit, before
     * the detail display cap. The provisional status primary key identifies its type.
     */
    fun vocabularyContextCount(lexicalUnitId: String): Int {
        val provisional = LearningUnitRef.Provisional(lexicalUnitId)
        if (learningStatus(provisional) != null) {
            return provisionalVocabulary.snapshots(provisional).bySavedContext().size
        }
        return readVocabularyContexts(lexicalUnitId).totalDistinct
    }

    private fun List<ProvisionalSnapshot>.bySavedContext() = groupBy { it.identity }

    private data class ContextRead(
        val groups: List<VocabularyContextGroup>,
        val totalDistinct: Int,
        /** Lookup events whose stored sentence could not be verified; not contexts. */
        val unverifiedEventCount: Int,
        val unavailableSnapshots: List<VocabularyContext>,
    )

    /**
     * Current manual learning status of an already saved unit, or null when that
     * exact `lexical_unit_id` is not part of the saved collection.
     *
     * Nothing is created or inferred: an unknown id and an ambiguous occurrence
     * both answer null, so a caller can never act on a guessed identity.
     */
    fun savedWordStatus(lexicalUnitId: String): SavedWordStatus? =
        learningStatus(LearningUnitRef.Dictionary(lexicalUnitId))

    fun learningStatus(unit: LearningUnitRef): SavedWordStatus? {
        val (table, key) = statusLocation(unit)
        return db.rawQuery(
            "SELECT status FROM $table WHERE $key = ?",
            arrayOf(unit.id),
        ).use { cursor ->
            if (!cursor.moveToFirst()) {
                null
            } else {
                runCatching { SavedWordStatus.valueOf(cursor.getString(0)) }.getOrNull()
            }
        }

    }

    private fun statusLocation(unit: LearningUnitRef) = when (unit) {
        is LearningUnitRef.Dictionary -> "saved_words" to "lexical_unit_id"
        is LearningUnitRef.Provisional -> "provisional_learning_status" to "provisional_unit_id"
    }

    /**
     * Toggle the explicit "+" pin of one saved unit.
     *
     * Only the exact `lexical_unit_id` is addressed. The approved transition table is
     * AUTO_TRACKED <-> PINNED, and pinning an already KNOWN unit stores PINNED: the
     * explicit pin wins, so the card never shows a pin that is not stored. Unpinning
     * a KNOWN unit has no pin to remove and leaves it KNOWN.
     *
     * Applying the same status twice is idempotent and does not touch updated_at, so
     * a no-op tap cannot masquerade as a later manual change. The row is never
     * deleted, so created_at, lookup history, contexts, forms and progress survive.
     *
     * Returns the status that is actually stored after the call.
     */
    fun setWordPinned(lexicalUnitId: String, pinned: Boolean, now: Long = System.currentTimeMillis()): SavedWordStatus =
        setUnitPinned(LearningUnitRef.Dictionary(lexicalUnitId), pinned, now)

    fun setUnitPinned(unit: LearningUnitRef, pinned: Boolean, now: Long = System.currentTimeMillis()): SavedWordStatus {
        db.beginTransaction()
        try {
            val current = requireSavedStatus(unit)
            val next = when {
                pinned -> SavedWordStatus.PINNED
                current == SavedWordStatus.KNOWN -> SavedWordStatus.KNOWN
                else -> SavedWordStatus.AUTO_TRACKED
            }
            if (next != current) applyStatus(unit, next, now)
            db.setTransactionSuccessful()
            return next
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Toggle the explicit "✓" learned mark of one saved unit.
     *
     * KNOWN becomes AUTO_TRACKED when unmarked, and any non-KNOWN status becomes
     * KNOWN when marked, which is the SPEC state table: marking learned also drops a
     * pin, while unmarking returns to the automatic status rather than restoring an
     * earlier pin that the user did not ask to restore.
     *
     * Setting the status that is already stored is idempotent and does not touch
     * updated_at: that timestamp is the manual-change moment the highlight rule
     * depends on, so a no-op must not move it forward.
     *
     * Returns the status that is actually stored after the call.
     */
    fun setWordKnown(lexicalUnitId: String, known: Boolean, now: Long = System.currentTimeMillis()): SavedWordStatus =
        setUnitKnown(LearningUnitRef.Dictionary(lexicalUnitId), known, now)

    fun setUnitKnown(unit: LearningUnitRef, known: Boolean, now: Long = System.currentTimeMillis()): SavedWordStatus {
        val target = if (known) SavedWordStatus.KNOWN else SavedWordStatus.AUTO_TRACKED
        db.beginTransaction()
        try {
            val current = requireSavedStatus(unit)
            if (current != target) applyStatus(unit, target, now)
            db.setTransactionSuccessful()
            return target
        } finally {
            db.endTransaction()
        }
    }

    private fun requireSavedStatus(unit: LearningUnitRef): SavedWordStatus =
        learningStatus(unit)
            ?: throw IllegalArgumentException("unknown saved lexical unit")

    /**
     * A status is metadata on an existing saved row. It never inserts, deletes or
     * touches lookup_events, so no history, context or progress is created by it.
     */
    private fun applyStatus(unit: LearningUnitRef, status: SavedWordStatus, now: Long) {
        val (table, key) = statusLocation(unit)
        val updated = db.update(
            table,
            ContentValues().apply {
                put("status", status.name)
                put("updated_at", now)
            },
            "$key = ?",
            arrayOf(unit.id),
        )
        require(updated == 1) { "saved word status update lost its row" }
    }

    // -------------------------------------------------------------- encounters

    private val encounterStore: EncounterStore get() = EncounterStore(db)

    /**
     * Current decay state of one exact saved unit, or null when the id is not part of
     * the saved collection. Decay never assigns KNOWN, never touches
     * `saved_words.updated_at` and never changes Vocabulary counters: this is a
     * read-only composition over the three independent facts.
     */
    fun encounterState(lexicalUnitId: String): EncounterState? = encounterStore.stateOf(lexicalUnitId)

    /**
     * The automatic amber intensity for one saved unit, ignoring the manual status.
     *
     * This is the level a reactivated marking decays through: a KNOWN unit that is met
     * again by a strictly later confirmed lookup shows this level while KNOWN stays
     * stored. Callers that need the fully projected marking use [highlights], which
     * also honours PINNED and the pre-mark suppression rule.
     */
    fun automaticLearningIntensity(lexicalUnitId: String): LearningIntensity? =
        encounterStore.stateOf(lexicalUnitId)?.automaticIntensity

    /** Batch form of [automaticLearningIntensity]. */
    fun automaticLearningIntensities(
        lexicalUnitIds: Collection<String>,
    ): Map<String, LearningIntensity> =
        encounterStore.statesOf(lexicalUnitIds).mapValues { (_, state) -> state.automaticIntensity }

    /**
     * Reads the committed evidence of the current epoch for a set of units, so the
     * in-memory tracker can be seeded after a reopen instead of re-qualifying
     * sentences that are already stored.
     */
    fun committedEncounterKeys(lexicalUnitIds: Collection<String>): Set<String> =
        lexicalUnitIds.flatMapTo(LinkedHashSet()) { encounterStore.committedSentenceKeys(it) }

    /**
     * Durable insert of one qualified encounter.
     *
     * The store re-reads the saved status, the expected epoch, the document revision,
     * the stored block and the evidence event inside a single transaction. A stale
     * calendar-day timer, a reset that happened in between, a changed block or a
     * duplicate sentence therefore cannot create a second encounter.
     */
    fun recordEncounter(
        key: SentenceKey,
        evidenceLookupEventId: String,
        expectedEpoch: Int,
        recordedAt: Long = System.currentTimeMillis(),
    ): EncounterWrite = encounterStore.recordEncounter(
        key, evidenceLookupEventId, expectedEpoch, recordedAt,
    )

    /**
     * Every distinct exact span of this document with all identities that committed
     * evidence attributes to it. Conflicting values are visible instead of collapsed.
     */
    fun spanIdentities(documentId: String): Map<EncounterStore.Span, SpanIdentity> =
        encounterStore.spanIdentities(documentId)

    /**
     * Sentences that must not become an encounter of the current cycle. For a migrated
     * epoch 0 this is derived from the last confirmed historical lookups, excluding all
     * sentences tied at the maximum timestamp.
     */
    fun resetSentences(lexicalUnitId: String): List<ResetSentence> =
        encounterStore.resetSentences(lexicalUnitId)

    /**
     * One row per saved unit with its epoch and distinct-sentence count. Used by the
     * Vocabulary projection only for reading; the TASK forbids changing stored
     * encounter counters or saved_words from the decay path.
     */
    fun encounterStates(lexicalUnitIds: Collection<String>): Map<String, EncounterState> =
        encounterStore.statesOf(lexicalUnitIds)

    private fun ensureLexicalUnit(candidate: LocalDictionaryCandidate, now: Long): String {
        val identity = LexicalIdentity.forCandidate(candidate)
        val id = LexicalIdentity.unitId(candidate)
        val existing = db.rawQuery(
            "SELECT identity_key, unit_kind, lemma, normalized_lemma, upos, pos, " +
                "dictionary_lexeme_uid, dictionary_sense_uid, dictionary_form_uid, " +
                "dictionary_version, gloss_snapshot, display_form FROM lexical_units WHERE id = ?",
            arrayOf(id),
        ).use { cursor ->
            if (!cursor.moveToFirst()) null else LexicalUnitIdentity(
                identityKey = cursor.getString(0),
                unitKind = cursor.getString(1),
                lemma = cursor.getString(2),
                normalizedLemma = cursor.getString(3),
                upos = cursor.getString(4),
                pos = cursor.getString(5),
                lexemeUid = cursor.getString(6),
                senseUid = cursor.getString(7),
                formUid = cursor.getString(8),
                dictionaryVersion = cursor.getString(9),
                gloss = cursor.getString(10),
                displayForm = cursor.getString(11),
            )
        }
        val expected = LexicalUnitIdentity(
            identityKey = identity,
            unitKind = "LEXEME_SENSE",
            lemma = candidate.lemma,
            normalizedLemma = candidate.normalizedLemma,
            upos = candidate.upos,
            pos = candidate.pos,
            lexemeUid = candidate.lexemeUid,
            senseUid = candidate.senseUid,
            formUid = candidate.formUid,
            dictionaryVersion = candidate.dictionaryVersion,
            gloss = candidate.gloss,
            displayForm = candidate.lemma,
        )
        if (existing != null) {
            require(existing == expected) { "lexical unit identity has conflicting snapshots" }
            return id
        }
        db.insertOrThrow("lexical_units", null, ContentValues().apply {
            put("id", id)
            put("identity_key", identity)
            put("unit_kind", "LEXEME_SENSE")
            put("lemma", candidate.lemma)
            put("normalized_lemma", candidate.normalizedLemma)
            put("upos", candidate.upos)
            put("pos", candidate.pos)
            put("dictionary_lexeme_uid", candidate.lexemeUid)
            put("dictionary_sense_uid", candidate.senseUid)
            put("dictionary_form_uid", candidate.formUid)
            put("dictionary_version", candidate.dictionaryVersion)
            put("gloss_snapshot", candidate.gloss)
            put("display_form", candidate.lemma)
            put("created_at", now)
            put("updated_at", now)
        })
        return id
    }

    private fun findImportDuplicate(hash: String): ImportAdmission.Duplicate? =
        db.rawQuery(
            """SELECT d.id, d.title, d.content_hash, d.document_model_version, d.blocks_revision,
                d.archived_at, p.progress_permille, d.last_opened_at
                FROM documents d LEFT JOIN reading_progress p ON p.document_id = d.id
                WHERE d.content_hash = ? AND d.deleted_at IS NULL
                ORDER BY d.archived_at IS NOT NULL, d.id LIMIT 1""",
            arrayOf(hash),
        ).use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            cursor.toImportDuplicate()
        }

    private fun Cursor.toImportDuplicate(deletedAt: Long? = null): ImportAdmission.Duplicate =
        ImportAdmission.Duplicate(
            documentId = getString(0),
            title = getString(1),
            contentHash = getString(2),
            documentModelVersion = getString(3),
            blocksRevision = getInt(4),
            archivedAt = if (isNull(5)) null else getLong(5),
            progressPermille = if (isNull(6)) null else getInt(6),
            lastOpenedAt = if (isNull(7)) null else getLong(7),
            deletedAt = deletedAt,
        )

    private fun findDeletedImportDuplicate(hash: String, legacyImport: Boolean): ImportAdmission.Duplicate? =
        db.rawQuery(
            """SELECT d.id, d.title, d.content_hash, d.document_model_version, d.blocks_revision,
                      d.archived_at, p.progress_permille, d.last_opened_at, d.deleted_at
               FROM documents d LEFT JOIN reading_progress p ON p.document_id = d.id
               WHERE d.content_hash = ? AND d.deleted_at IS NOT NULL
               ORDER BY d.id LIMIT 2""",
            arrayOf(hash),
        ).use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val match = cursor.toImportDuplicate(deletedAt = cursor.getLong(8))
            val currentRevision = cursor.matchesStoredInt(4, DOCUMENT_BLOCKS_REVISION) &&
                cursor.getType(8) == Cursor.FIELD_TYPE_INTEGER
            if (legacyImport) throw DeletedDocumentConflict(match.documentId)
            if (cursor.moveToNext()) throw DeletedSourceIncompatible("more than one deleted document matches this text")
            if (match.documentModelVersion != DOCUMENT_MODEL_VERSION || !currentRevision ||
                match.archivedAt != null
            ) throw DeletedSourceIncompatible("its stored revision or deletion state is incompatible")
            match
        }

    private fun requireLiveDocument(documentId: String) {
        val live = db.rawQuery(
            "SELECT 1 FROM documents WHERE id = ? AND deleted_at IS NULL", arrayOf(documentId),
        ).use { it.moveToFirst() }
        require(live) { "Document no longer has a live source." }
    }

    private fun loadDocumentMetadata(documentId: String): StoredDocument? =
        db.rawQuery(
            "SELECT $DOCUMENT_METADATA_COLUMNS FROM documents WHERE id = ?",
            arrayOf(documentId),
        ).use { cursor -> if (!cursor.moveToFirst()) null else readDocument(cursor, sourceText = null) }

    private fun loadBlockMetadata(documentId: String, blockId: String): BlockMetadata? =
        db.rawQuery(
            "SELECT document_id, block_id, ordinal, chapter_index, block_type, " +
                "block_text_hash, source_start_utf16, source_end_utf16, " +
                "document_start_utf16, document_end_utf16, length(text) AS text_length " +
                "FROM document_blocks WHERE document_id = ? AND block_id = ?",
            arrayOf(documentId, blockId),
        ).use { cursor -> if (cursor.moveToFirst()) cursor.toBlockMetadata() else null }

    private fun loadBlockMetadataPage(
        documentId: String,
        afterOrdinal: Int,
        limit: Int,
        validateIdentity: Boolean = false,
    ): List<BlockMetadata> {
        val blocks = mutableListOf<BlockMetadata>()
        db.rawQuery(
            "SELECT document_id, block_id, ordinal, chapter_index, block_type, " +
                "block_text_hash, source_start_utf16, source_end_utf16, " +
                "document_start_utf16, document_end_utf16, length(text) AS text_length " +
                "FROM document_blocks WHERE document_id = ? AND ordinal > ? " +
                "ORDER BY ordinal LIMIT ?",
            arrayOf(documentId, afterOrdinal.toString(), limit.toString()),
        ).use { cursor ->
            while (cursor.moveToNext()) blocks += cursor.toBlockMetadata(validateIdentity)
        }
        return blocks
    }

    private fun Cursor.toBlockMetadata(validateIdentity: Boolean = false): BlockMetadata {
        fun coordinate(name: String): Int {
            val column = getColumnIndexOrThrow(name)
            val value = getInt(column)
            if (validateIdentity && !matchesStoredInt(column, value)) {
                throw DeletedSourceIncompatible("a block has invalid saved coordinates")
            }
            return value
        }
        return BlockMetadata(
            documentId = getString(getColumnIndexOrThrow("document_id")),
            blockId = getString(getColumnIndexOrThrow("block_id")),
            ordinal = coordinate("ordinal"),
            chapterIndex = coordinate("chapter_index"),
            blockType = getString(getColumnIndexOrThrow("block_type")),
            blockTextHash = getString(getColumnIndexOrThrow("block_text_hash")),
            sourceStartUtf16 = coordinate("source_start_utf16"),
            sourceEndUtf16 = coordinate("source_end_utf16"),
            documentStartUtf16 = coordinate("document_start_utf16"),
            documentEndUtf16 = coordinate("document_end_utf16"),
            textLength = getInt(getColumnIndexOrThrow("text_length")),
        )
    }

    private fun loadBlocks(documentId: String): List<StoredBlock> {
        val blocks = mutableListOf<StoredBlock>()
        var afterOrdinal = -1
        while (true) {
            val page = loadBlockMetadataPage(documentId, afterOrdinal, BLOCK_METADATA_PAGE)
            if (page.isEmpty()) break
            val texts = loadBlockTexts(documentId, page)
            page.forEach { block ->
                blocks += StoredBlock(
                    documentId = block.documentId,
                    blockId = block.blockId,
                    ordinal = block.ordinal,
                    chapterIndex = block.chapterIndex,
                    blockType = block.blockType,
                    text = texts[block.blockId] ?: "",
                    blockTextHash = block.blockTextHash,
                    sourceStartUtf16 = block.sourceStartUtf16,
                    sourceEndUtf16 = block.sourceEndUtf16,
                    documentStartUtf16 = block.documentStartUtf16,
                    documentEndUtf16 = block.documentEndUtf16,
                )
            }
            afterOrdinal = page.last().ordinal
            if (page.size < BLOCK_METADATA_PAGE) break
        }
        return blocks
    }

    /**
     * Fetches block text in batches whose cumulative character count is below the
     * CursorWindow limit. A single oversized block is fetched in bounded chunks.
     */
    private fun loadBlockTexts(documentId: String, metadata: List<BlockMetadata>): Map<String, String> {
        val result = HashMap<String, String>(metadata.size)
        var index = 0
        while (index < metadata.size) {
            val first = metadata[index]
            if (first.textLength > TEXT_CHUNK_CHARS) {
                result[first.blockId] = readTextChunked(
                    table = "document_blocks",
                    where = "document_id = ? AND block_id = ?",
                    args = arrayOf(documentId, first.blockId),
                    column = "text",
                )
                index += 1
                continue
            }
            var end = index
            var chars = 0
            while (end < metadata.size && end - index < BLOCK_BATCH_ROWS) {
                val next = metadata[end]
                if (next.textLength > TEXT_CHUNK_CHARS) break
                if (end > index && chars + next.textLength > TEXT_BATCH_CHARS) break
                chars += next.textLength
                end += 1
            }
            if (end == index) end = index + 1
            val batch = metadata.subList(index, end)
            val placeholders = batch.joinToString(",") { "?" }
            val args = ArrayList<String>(batch.size + 1)
            args += documentId
            batch.forEach { args += it.ordinal.toString() }
            db.rawQuery(
                "SELECT block_id, text, instr(text, char(0)) AS has_nul FROM document_blocks " +
                    "WHERE document_id = ? AND ordinal IN ($placeholders)",
                args.toTypedArray(),
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    if (cursor.getInt(2) > 0) {
                        throw IllegalStateException("Stored text contains an unsupported NUL; row preserved")
                    }
                    result[cursor.getString(0)] = cursor.getString(1)
                }
            }
            index = end
        }
        return result
    }

    private fun readTextChunked(table: String, where: String, args: Array<String>, column: String): String {
        // SQLite TEXT length/substr stop at an embedded NUL. Detect it before
        // reconstructing the value, otherwise a pre-fix or externally edited row
        // would silently lose everything after the NUL.
        val hasNul = db.rawQuery(
            "SELECT instr($column, char(0)) FROM $table WHERE $where",
            args,
        ).use { cursor ->
            cursor.moveToFirst() && !cursor.isNull(0) && cursor.getInt(0) > 0
        }
        if (hasNul) throw IllegalStateException("Stored text contains an unsupported NUL; row preserved")
        val charCount = db.rawQuery(
            "SELECT length($column) FROM $table WHERE $where",
            args,
        ).use { cursor ->
            if (!cursor.moveToFirst() || cursor.isNull(0)) 0 else cursor.getInt(0)
        }
        if (charCount <= 0) return ""
        val builder = StringBuilder(charCount)
        var startChar = 1
        while (startChar <= charCount) {
            val take = min(TEXT_CHUNK_CHARS, charCount - startChar + 1)
            // The SQL has the substr placeholders before the WHERE placeholders.
            val chunkArgs = arrayOf(startChar.toString(), take.toString()) + args
            val chunk = db.rawQuery(
                "SELECT substr($column, ?, ?) FROM $table WHERE $where",
                chunkArgs,
            ).use { cursor ->
                if (!cursor.moveToFirst() || cursor.isNull(0)) "" else cursor.getString(0)
            }
            builder.append(chunk)
            startChar += take
        }
        return builder.toString()
    }

    /**
     * The block-local sentence bounds of the occurrence a committed/promoted event
     * refers to. Re-derived from the stored block text with the existing segmenter, so
     * it never trusts the clipped `context_sentence` snapshot.
     */
    private fun readEventSentence(eventId: String): EventSentence? {
        val location = db.rawQuery(
            "SELECT document_id, block_id, token_start_utf16, token_end_utf16 " +
                "FROM lookup_events WHERE id = ?",
            arrayOf(eventId),
        ).use { cursor ->
            if (!cursor.moveToFirst()) null else EventLocation(
                documentId = cursor.getString(0),
                blockId = cursor.getString(1),
                tokenStartUtf16 = cursor.getInt(2),
                tokenEndUtf16 = cursor.getInt(3),
            )
        } ?: return null
        val blockText = readTextChunked(
            table = "document_blocks",
            where = "document_id = ? AND block_id = ?",
            args = arrayOf(location.documentId, location.blockId),
            column = "text",
        )
        if (location.tokenEndUtf16 > blockText.length) return null
        val sentence = SentenceSegmenter.boundsAt(blockText, location.tokenStartUtf16, location.tokenEndUtf16)
        return EventSentence(
            blockId = location.blockId,
            startUtf16 = sentence.startUtf16,
            endUtf16 = sentence.endUtf16,
        )
    }

    private fun readEventSnapshot(sessionId: String): StoredEventSnapshot? {        val event = db.rawQuery(
            "SELECT id, document_id, block_id, block_text_hash, token_start_utf16, token_end_utf16, " +
                "surface_form, normalized_form, context_sentence, display_payload_hash, " +
                "display_committed, display_resolution, display_lexical_unit_id, candidate_count, " +
                "dictionary_version, result_source, trigger, occurred_at " +
                "FROM lookup_events WHERE id = ?",
            arrayOf(sessionId),
        ).use { cursor ->
            if (!cursor.moveToFirst()) null else StoredEventSnapshot(
                sessionId = cursor.getString(0),
                documentId = cursor.getString(1),
                blockId = cursor.getString(2),
                blockTextHash = cursor.getString(3),
                tokenStartUtf16 = cursor.getInt(4),
                tokenEndUtf16 = cursor.getInt(5),
                surfaceForm = cursor.getString(6),
                normalizedForm = cursor.getString(7),
                contextSentence = cursor.getString(8),
                displayPayloadHash = cursor.getString(9),
                displayCommitted = cursor.getInt(10),
                displayResolution = cursor.getString(11),
                displayLexicalUnitId = cursor.getNullableString(12),
                candidateCount = cursor.getInt(13),
                dictionaryVersion = cursor.getString(14),
                resultSource = cursor.getString(15),
                trigger = cursor.getString(16),
                occurredAt = cursor.getLong(17),
                candidates = emptyList(),
            )
        } ?: return null
        val candidates = mutableListOf<StoredCandidateSnapshot>()
        db.rawQuery(
            "SELECT candidate_key, rank, lexeme_uid, sense_uid, form_uid, lexical_unit_id, " +
                "lemma, pos, upos, gloss, dictionary_version " +
                "FROM lookup_candidates WHERE event_id = ? ORDER BY rank",
            arrayOf(sessionId),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                candidates += StoredCandidateSnapshot(
                    candidateKey = cursor.getString(0),
                    rank = cursor.getInt(1),
                    lexemeUid = cursor.getString(2),
                    senseUid = cursor.getString(3),
                    formUid = cursor.getString(4),
                    lexicalUnitId = cursor.getNullableString(5),
                    lemma = cursor.getString(6),
                    pos = cursor.getString(7),
                    upos = cursor.getString(8),
                    gloss = cursor.getString(9),
                    dictionaryVersion = cursor.getString(10),
                )
            }
        }
        return event.copy(candidates = candidates)
    }

    private fun readDocument(cursor: Cursor, sourceText: String?): StoredDocument = StoredDocument(
        id = cursor.getString(cursor.getColumnIndexOrThrow("id")),
        title = cursor.getString(cursor.getColumnIndexOrThrow("title")),
        sourceKind = DocumentSourceKind.valueOf(cursor.getString(cursor.getColumnIndexOrThrow("source_kind"))),
        sourceName = cursor.getNullableString(cursor.getColumnIndexOrThrow("source_name")),
        sourceText = sourceText,
        contentHash = cursor.getString(cursor.getColumnIndexOrThrow("content_hash")),
        documentModelVersion = cursor.getString(cursor.getColumnIndexOrThrow("document_model_version")),
        blocksRevision = cursor.getInt(cursor.getColumnIndexOrThrow("blocks_revision")),
        encoding = cursor.getString(cursor.getColumnIndexOrThrow("encoding")),
        hadBom = cursor.getInt(cursor.getColumnIndexOrThrow("had_bom")) != 0,
        ambiguousEncoding = cursor.getInt(cursor.getColumnIndexOrThrow("ambiguous_encoding")) != 0,
        wordCount = cursor.getInt(cursor.getColumnIndexOrThrow("word_count")),
        createdAt = cursor.getLong(cursor.getColumnIndexOrThrow("created_at")),
        updatedAt = cursor.getLong(cursor.getColumnIndexOrThrow("updated_at")),
        lastOpenedAt = cursor.getNullableLong(cursor.getColumnIndexOrThrow("last_opened_at")),
        deletedAt = cursor.getNullableLong(cursor.getColumnIndexOrThrow("deleted_at")),
        archivedAt = cursor.getNullableLong(cursor.getColumnIndexOrThrow("archived_at")),
    )

    private fun readProgress(cursor: Cursor): ReadingProgressRecord = ReadingProgressRecord(
        documentId = cursor.getString(cursor.getColumnIndexOrThrow("document_id")),
        anchorBlockId = cursor.getString(cursor.getColumnIndexOrThrow("anchor_block_id")),
        anchorOffsetUtf16 = cursor.getInt(cursor.getColumnIndexOrThrow("anchor_offset_utf16")),
        contentHash = cursor.getString(cursor.getColumnIndexOrThrow("content_hash")),
        documentModelVersion = cursor.getString(cursor.getColumnIndexOrThrow("document_model_version")),
        blocksRevision = cursor.getInt(cursor.getColumnIndexOrThrow("blocks_revision")),
        readerLifetimeOrdinal = cursor.getInt(cursor.getColumnIndexOrThrow("reader_lifetime_ordinal")),
        activitySeq = cursor.getInt(cursor.getColumnIndexOrThrow("activity_seq")),
        progressPermille = cursor.getInt(cursor.getColumnIndexOrThrow("progress_permille")),
        anchorStatus = cursor.getString(cursor.getColumnIndexOrThrow("anchor_status")),
        updatedAt = cursor.getLong(cursor.getColumnIndexOrThrow("updated_at")),
    )

    private fun validOffset(text: String, offset: Int): Boolean =
        offset in 0..text.length && isCodePointBoundary(text, offset)

    private fun isCodePointBoundary(text: String, offset: Int): Boolean {
        if (offset !in 0..text.length) return false
        if (offset in 1 until text.length &&
            Character.isLowSurrogate(text[offset]) && Character.isHighSurrogate(text[offset - 1])
        ) return false
        return true
    }

    override fun close() = database.close()

    private data class BlockMetadata(
        val documentId: String,
        val blockId: String,
        val ordinal: Int,
        val chapterIndex: Int,
        val blockType: String,
        val blockTextHash: String,
        val sourceStartUtf16: Int,
        val sourceEndUtf16: Int,
        val documentStartUtf16: Int,
        val documentEndUtf16: Int,
        val textLength: Int,
    )

    private data class LexicalUnitIdentity(
        val identityKey: String,
        val unitKind: String,
        val lemma: String,
        val normalizedLemma: String,
        val upos: String,
        val pos: String,
        val lexemeUid: String,
        val senseUid: String,
        val formUid: String,
        val dictionaryVersion: String,
        val gloss: String,
        val displayForm: String,
    )

    private data class EventPromotionState(
        val displayCommitted: Int,
        val displayResolution: String,
        val resolution: String,
        val selectedCandidateKey: String?,
        val dictionaryVersion: String,
    )

    private data class EventLocation(
        val documentId: String,
        val blockId: String,
        val tokenStartUtf16: Int,
        val tokenEndUtf16: Int,
    )

    private data class EventSentence(
        val blockId: String,
        val startUtf16: Int,
        val endUtf16: Int,
    )

    private data class OccurrenceSentence(
        val startUtf16: Int,
        val endUtf16: Int,
    )

    private data class RawHighlight(
        val blockId: String,
        val startUtf16: Int,
        val endUtf16: Int,
        val lexicalUnitId: String?,
        val resolution: String,
        val confirmedAt: Long = 0,
    )

    private data class StoredCandidateSnapshot(
        val candidateKey: String,
        val rank: Int,
        val lexemeUid: String,
        val senseUid: String,
        val formUid: String,
        val lexicalUnitId: String?,
        val lemma: String,
        val pos: String,
        val upos: String,
        val gloss: String,
        val dictionaryVersion: String,
    )

    private data class StoredEventSnapshot(
        val sessionId: String,
        val documentId: String,
        val blockId: String,
        val blockTextHash: String,
        val tokenStartUtf16: Int,
        val tokenEndUtf16: Int,
        val surfaceForm: String,
        val normalizedForm: String,
        val contextSentence: String,
        val displayPayloadHash: String,
        val displayCommitted: Int,
        val displayResolution: String,
        val displayLexicalUnitId: String?,
        val candidateCount: Int,
        val dictionaryVersion: String,
        val resultSource: String,
        val trigger: String,
        val occurredAt: Long,
        val candidates: List<StoredCandidateSnapshot>,
    )

    private fun LookupAcknowledgement.toStoredSnapshot(displayHash: String): StoredEventSnapshot {
        val ordered = candidates.sortedBy { it.candidate.rank }
        return StoredEventSnapshot(
            sessionId = sessionId,
            documentId = documentId,
            blockId = blockId,
            blockTextHash = blockTextHash,
            tokenStartUtf16 = tokenStartUtf16,
            tokenEndUtf16 = tokenEndUtf16,
            surfaceForm = surfaceForm,
            normalizedForm = normalizedForm,
            contextSentence = contextSentence,
            displayPayloadHash = displayHash,
            displayCommitted = 1,
            displayResolution = displayResolution.name,
            displayLexicalUnitId = if (displayResolution == LookupResolution.RESOLVED) {
                ordered.single().lexicalUnitId
            } else null,
            candidateCount = ordered.size,
            dictionaryVersion = dictionaryVersion,
            resultSource = resultSource.name,
            trigger = trigger.name,
            occurredAt = occurredAt,
            candidates = ordered.map { candidateSnapshot ->
                val candidate = candidateSnapshot.candidate
                StoredCandidateSnapshot(
                    candidateKey = candidate.candidateKey,
                    rank = candidate.rank,
                    lexemeUid = candidate.lexemeUid,
                    senseUid = candidate.senseUid,
                    formUid = candidate.formUid,
                    lexicalUnitId = candidateSnapshot.lexicalUnitId,
                    lemma = candidate.lemma,
                    pos = candidate.pos,
                    upos = candidate.upos,
                    gloss = candidate.gloss,
                    dictionaryVersion = candidate.dictionaryVersion,
                )
            },
        )
    }

    private companion object {
        const val DOCUMENT_METADATA_COLUMNS =
            "id, title, source_kind, source_name, content_hash, document_model_version, " +
                "blocks_revision, encoding, had_bom, ambiguous_encoding, word_count, " +
                "created_at, updated_at, last_opened_at, deleted_at, archived_at"

        // CursorWindow is 2 MiB by default. These limits keep each window well below it
        // even for four-byte UTF-8 characters.
        const val TEXT_CHUNK_CHARS = 200_000
        const val TEXT_BATCH_CHARS = 200_000
        const val BLOCK_BATCH_ROWS = 500
        const val BLOCK_METADATA_PAGE = 500

        /** Upper bound for stored contexts shown in one Vocabulary card. */
        const val VOCABULARY_CONTEXT_LIMIT = 200
    }
}

private fun Cursor.getNullableString(index: Int): String? = if (isNull(index)) null else getString(index)
private fun Cursor.getNullableLong(index: Int): Long? = if (isNull(index)) null else getLong(index)
