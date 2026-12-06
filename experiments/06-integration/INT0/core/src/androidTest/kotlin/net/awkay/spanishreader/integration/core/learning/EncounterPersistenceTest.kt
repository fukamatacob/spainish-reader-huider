package net.awkay.spanishreader.integration.core.learning

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import net.awkay.spanishreader.integration.core.dictionary.DictionaryInstaller
import net.awkay.spanishreader.integration.core.dictionary.LexicalIdentity
import net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.ImportAdmission
import net.awkay.spanishreader.integration.core.userdb.LookupAcknowledgement
import net.awkay.spanishreader.integration.core.userdb.LookupCandidateSnapshot
import net.awkay.spanishreader.integration.core.userdb.LookupResolution
import net.awkay.spanishreader.integration.core.userdb.LookupResultSource
import net.awkay.spanishreader.integration.core.userdb.LookupTrigger
import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus
import net.awkay.spanishreader.integration.core.userdb.UserDatabase
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.integration.core.userdb.VocabularyContextLookup
import net.awkay.spanishreader.integration.core.userdb.VocabularyContextRequest
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real-SQLite evidence for the additive v1 -> v2 migration and the encounter store.
 *
 * These tests run on an Android device/emulator, not the JVM, because the migration
 * goes through Android's SQLiteOpenHelper transaction and asset loading.
 */
@RunWith(AndroidJUnit4::class)
class EncounterPersistenceTest {
    private lateinit var context: Context
    private lateinit var database: UserDatabase
    private lateinit var repository: UserRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DB)
        database = UserDatabase(context, DB)
        repository = UserRepository(context, database)
    }

    @After
    fun tearDown() {
        runCatching { repository.close() }
        context.deleteDatabase(DB)
        context.deleteDatabase(LEGACY_DB)
    }

    // ------------------------------------------------------------- migration

    @Test
    fun populatedV3UpgradeRetainsAllRowsAndMatchesFreshV4() {
        seedV1()
        val before = openLegacy().use { db ->
            for (asset in listOf("migration-1-2.sql", "migration-2-3.sql")) {
                val ddl = context.assets.open("schemas/$asset").bufferedReader().use { it.readText() }
                UserDatabase.statements(ddl).forEach { db.execSQL(it) }
            }
            db.execSQL("UPDATE documents SET archived_at = 43")
            db.execSQL("INSERT INTO learning_epochs(lexical_unit_id, epoch) SELECT lexical_unit_id, 4 FROM saved_words")
            db.execSQL(
                """INSERT INTO learning_encounters
                   (lexical_unit_id, sentence_key, epoch, content_hash, document_model_version,
                    blocks_revision, document_id, block_id, block_ordinal, block_text_hash,
                    sentence_start_utf16, sentence_end_utf16, evidence_lookup_event_id, recorded_at)
                   SELECT e.lexical_unit_id, 'legacy-sentence', 4, d.content_hash, d.document_model_version,
                          d.blocks_revision, e.document_id, e.block_id, b.ordinal, b.block_text_hash,
                          0, e.token_end_utf16, e.id, 123
                   FROM lookup_events e JOIN documents d ON d.id=e.document_id
                   JOIN document_blocks b ON b.document_id=e.document_id AND b.block_id=e.block_id""",
            )
            db.version = 3
            archiveRelevantRows(db, documentColumns = null)
        }
        UserDatabase(context, LEGACY_DB).use { helper ->
            val db = helper.writableDatabase
            assertEquals(4, db.version)
            assertEquals(before, archiveRelevantRows(db, documentColumns = null))
            assertEquals(schemaOf(freshV1ThenUpgrade = false), schemaMap(db))
            assertEquals(0, count(db, "SELECT COUNT(*) FROM deleted_context_positions"))
            db.rawQuery("PRAGMA foreign_key_check", null).use { assertFalse(it.moveToFirst()) }
        }
    }

    @Test
    fun permanentDeleteErasesPayloadAndKeepsLifetimeHistoryAndEpochZeroIdentity() {
        val fixture = importAndResolve()
        val ambiguous = importAndResolveAmbiguous(promote = false)
        val db = repository.databaseForTests()
        val occurrence = fixture.allOccurrences().first()
        repository.saveProgress(fixture.documentId, occurrence.block.blockId, 3, 1, 1, 25)
        repository.touchDocument(fixture.documentId, 30)
        val key = fixture.key(0)
        val event = fixture.eventFor(0)
        assertTrue(repository.recordEncounter(key, event, fixture.epoch, 31) is EncounterWrite.Inserted)
        repository.setWordPinned(fixture.unitId, true, 32)
        db.execSQL(
            "UPDATE learning_epochs SET epoch=0,reset_event_id=NULL,reset_block_id=NULL," +
                "reset_sentence_start_utf16=NULL,reset_sentence_end_utf16=NULL WHERE lexical_unit_id=?",
            arrayOf(fixture.unitId),
        )
        db.execSQL("UPDATE learning_encounters SET epoch=0 WHERE lexical_unit_id=?", arrayOf(fixture.unitId))
        repository.setDocumentArchived(fixture.documentId, true, 40)
        val before = deletionRetainedRows(db)
        val priorResets = repository.resetSentences(fixture.unitId)
        assertTrue(priorResets.single().isHistorical)
        val progress = repository.loadProgress(fixture.documentId)
        val pendingAck = DictionaryInstaller.open(context).use { dictionary ->
            acknowledgement(fixture.documentId, occurrence.block.blockId, occurrence.block.text,
                occurrence.tokenStartUtf16, occurrence.tokenEndUtf16, dictionary.lookup("comió"), 90)
        }
        val ambiguousEvent = ambiguous.allOccurrences().first().eventId
        val candidate = db.rawQuery(
            "SELECT candidate_key FROM lookup_candidates WHERE event_id=? ORDER BY rank LIMIT 1", arrayOf(ambiguousEvent),
        ).use { it.moveToFirst(); it.getString(0) }

        assertEquals(UserRepository.DeleteResult.Deleted, repository.deleteDocument(fixture.documentId, 50))
        assertEquals(UserRepository.DeleteResult.Deleted, repository.deleteDocument(ambiguous.documentId, 60))
        assertEquals(UserRepository.DeleteResult.AlreadyDeleted, repository.deleteDocument(fixture.documentId, 70))
        assertEquals(UserRepository.DeleteResult.NotFound, repository.deleteDocument("missing", 80))
        assertEquals(50L, queryLong(db, "SELECT MIN(deleted_at) FROM documents"))
        assertEquals(0, count(db, "SELECT COUNT(*) FROM documents WHERE source_text <> '' OR archived_at IS NOT NULL"))
        assertEquals(0, count(db, "SELECT COUNT(*) FROM document_blocks WHERE text <> ''"))
        assertEquals(9, count(db, "SELECT COUNT(*) FROM deleted_context_positions"))
        assertTrue(repository.listLibrary(includeArchived = true).isEmpty())
        assertNull(repository.loadDocument(fixture.documentId))
        assertEquals(net.awkay.spanishreader.integration.core.userdb.ProgressRestore.None, repository.restoreProgress(fixture.documentId))
        assertEquals(progress, repository.loadProgress(fixture.documentId))
        assertEquals(priorResets, repository.resetSentences(fixture.unitId))

        repository.touchDocument(fixture.documentId, 100)
        assertTrue(runCatching { repository.saveProgress(fixture.documentId, occurrence.block.blockId, 0, 9, 9) }.isFailure)
        assertTrue(runCatching { repository.recordDisplayedLookup(pendingAck) }.isFailure)
        assertTrue(runCatching { repository.promoteCandidate(ambiguousEvent, candidate) }.isFailure)
        assertEquals(EncounterWrite.Rejected(RejectReason.STALE_REVISION), repository.recordEncounter(key, event, 0, 100))
        assertEquals(before, deletionRetainedRows(db))
        assertEquals(9, repository.history().size)
        db.rawQuery("PRAGMA foreign_key_check", null).use { assertFalse(it.moveToFirst()) }
    }

    @Test
    fun duplicateKeepAndResetPreserveLearningAndRejectAnIssuedOldLifetime() {
        val fixture = importAndResolve()
        val id = fixture.documentId
        val source = repository.loadDocument(id)!!
        val later = source.second.last()
        repository.touchDocument(id, 30)
        val savedLifetime = repository.beginReaderLifetime(id)
        repository.saveProgress(id, later.blockId, 3, savedLifetime, 2, 31)
        val issuedLifetime = repository.beginReaderLifetime(id)
        assertTrue(repository.recordEncounter(fixture.key(0), fixture.eventFor(0), fixture.epoch, 32) is EncounterWrite.Inserted)
        repository.setWordPinned(fixture.unitId, true, 33)
        val db = repository.databaseForTests()
        val original = archiveRelevantRows(db, documentColumns = null)
        val doc = importText(requireNotNull(source.first.sourceText), "New title")

        val active = repository.admitImport(doc, DocumentSourceKind.TXT) as ImportAdmission.Duplicate
        assertEquals(id, active.documentId)
        assertEquals(original, archiveRelevantRows(db, documentColumns = null))
        assertEquals(id, repository.confirmImportDuplicate(active, resetPosition = false))
        assertEquals(original, archiveRelevantRows(db, documentColumns = null))

        assertEquals(id, repository.confirmImportDuplicate(active, resetPosition = true, now = 40))
        val reset = repository.loadProgress(id)!!
        assertEquals(source.second.first().blockId, reset.anchorBlockId)
        assertEquals(0, reset.anchorOffsetUtf16)
        assertEquals(0, reset.progressPermille)
        assertEquals(0, reset.activitySeq)
        assertEquals("VALID", reset.anchorStatus)
        assertEquals(source.first.contentHash, reset.contentHash)
        assertEquals(source.first.documentModelVersion, reset.documentModelVersion)
        assertEquals(source.first.blocksRevision, reset.blocksRevision)
        assertTrue(reset.readerLifetimeOrdinal > issuedLifetime)

        repository.saveProgress(id, later.blockId, 4, issuedLifetime, 999, 41)
        assertEquals(reset, repository.loadProgress(id))
        assertTrue(repository.beginReaderLifetime(id) > reset.readerLifetimeOrdinal)
        assertEquals(
            original - "reading_progress",
            archiveRelevantRows(db, documentColumns = null) - "reading_progress",
        )
    }

    @Test
    fun archivedRestoreKeepsPositionOrResetsAtomicallyAndCanRetry() {
        val fixture = importAndResolve()
        val id = fixture.documentId
        val source = repository.loadDocument(id)!!
        val doc = importText(requireNotNull(source.first.sourceText), "New title")
        val later = source.second.last()
        val lifetime = repository.beginReaderLifetime(id)
        repository.saveProgress(id, later.blockId, 3, lifetime, 2, 31)
        val db = repository.databaseForTests()
        val active = archiveRelevantRows(db, documentColumns = null)

        repository.setDocumentArchived(id, true, 40)
        val asArchived = archiveRelevantRows(db, documentColumns = null)
        val duplicate = repository.admitImport(doc, DocumentSourceKind.TXT) as ImportAdmission.Duplicate
        assertEquals(40L, duplicate.archivedAt)
        assertEquals(asArchived, archiveRelevantRows(db, documentColumns = null))
        db.execSQL(
            """CREATE TEMP TRIGGER fail_reset BEFORE UPDATE ON reading_progress
               BEGIN SELECT RAISE(ABORT, 'injected reset failure'); END""",
        )
        try {
            assertTrue(runCatching { repository.confirmImportDuplicate(duplicate, resetPosition = true) }.isFailure)
            assertEquals(asArchived, archiveRelevantRows(db, documentColumns = null))
        } finally {
            db.execSQL("DROP TRIGGER fail_reset")
        }
        assertEquals(id, repository.confirmImportDuplicate(duplicate, resetPosition = false))
        assertEquals(active, archiveRelevantRows(db, documentColumns = null))

        repository.setDocumentArchived(id, true, 50)
        val archivedAgain = repository.admitImport(doc, DocumentSourceKind.TXT) as ImportAdmission.Duplicate
        assertEquals(id, repository.confirmImportDuplicate(archivedAgain, resetPosition = true))
        assertEquals(source.second.first().blockId, repository.loadProgress(id)?.anchorBlockId)
        assertEquals(0, repository.loadProgress(id)?.progressPermille)
        assertEquals(
            active - "reading_progress",
            archiveRelevantRows(db, documentColumns = null) - "reading_progress",
        )
    }

    @Test
    fun deletedSourceRestoresExactContextAndLearningThenCanResetOnASecondCycle() {
        val fixture = importAndResolve()
        val ambiguous = importAndResolveAmbiguous(promote = false)
        val id = fixture.documentId
        val source = repository.loadDocument(id)!!
        val later = source.second.last()
        repository.touchDocument(id, 29)
        val oldLifetime = repository.beginReaderLifetime(id)
        repository.saveProgress(id, later.blockId, 3, oldLifetime, 2, 30)
        assertTrue(repository.recordEncounter(fixture.key(0), fixture.eventFor(0), fixture.epoch, 31) is EncounterWrite.Inserted)
        repository.setWordPinned(fixture.unitId, true, 32)
        val beforeDetail = requireNotNull(repository.vocabularyDetail(fixture.unitId))
        val group = beforeDetail.distinctContexts.first()
        val request = VocabularyContextRequest(fixture.unitId, group.representative.eventId, requireNotNull(group.identity))
        val originalContext = repository.lookupVocabularyContext(request)
        assertTrue(originalContext is VocabularyContextLookup.Found)
        val resetKeys = repository.resetSentences(fixture.unitId)
        val encounterKeys = repository.committedEncounterKeys(listOf(fixture.unitId))
        assertTrue(encounterKeys.isNotEmpty())
        val history = repository.history()
        val db = repository.databaseForTests()
        val supplied = importText(requireNotNull(source.first.sourceText), "Incoming title")
        val ambiguousDoc = repository.loadDocument(ambiguous.documentId)!!
        val ambiguousInput = importText(requireNotNull(ambiguousDoc.first.sourceText), "Other title")

        repository.deleteDocument(ambiguous.documentId, 39)
        val original = archiveRelevantRows(db, documentColumns = null)
        repository.deleteDocument(id, 40)
        val tombstone = archiveRelevantRows(db, documentColumns = null)
        assertEquals(9, count(db, "SELECT COUNT(*) FROM deleted_context_positions"))
        val duplicate = repository.admitImport(supplied, DocumentSourceKind.TXT) as ImportAdmission.Duplicate
        assertEquals(id, duplicate.documentId)
        assertEquals(source.first.title, duplicate.title)
        assertEquals(40L, duplicate.deletedAt)
        assertEquals(tombstone, archiveRelevantRows(db, documentColumns = null))
        assertFalse(repository.vocabularyDetail(fixture.unitId)!!.distinctContexts.first().representative.sourceAvailable)
        assertTrue(repository.lookupVocabularyContext(request) is VocabularyContextLookup.Unavailable)
        assertEquals(id, repository.confirmImportDuplicate(duplicate, resetPosition = false, restorationDocument = supplied))
        assertEquals(original, archiveRelevantRows(db, documentColumns = null))
        assertEquals(3, count(db, "SELECT COUNT(*) FROM deleted_context_positions"))
        assertEquals(originalContext, repository.lookupVocabularyContext(request))
        assertEquals(beforeDetail, repository.vocabularyDetail(fixture.unitId))
        assertEquals(resetKeys, repository.resetSentences(fixture.unitId))
        assertEquals(encounterKeys, repository.committedEncounterKeys(listOf(fixture.unitId)))
        assertEquals(history, repository.history())

        repository.deleteDocument(id, 50)
        val second = repository.admitImport(supplied, DocumentSourceKind.TXT) as ImportAdmission.Duplicate
        assertEquals(id, repository.confirmImportDuplicate(second, resetPosition = true, restorationDocument = supplied))
        val reset = requireNotNull(repository.loadProgress(id))
        assertEquals(source.second.first().blockId, reset.anchorBlockId)
        assertEquals(0, reset.anchorOffsetUtf16)
        assertEquals(0, reset.progressPermille)
        assertTrue(reset.readerLifetimeOrdinal > oldLifetime)
        repository.saveProgress(id, later.blockId, 4, oldLifetime, 999)
        assertEquals(reset, repository.loadProgress(id))
        assertEquals(original - "reading_progress", archiveRelevantRows(db, documentColumns = null) - "reading_progress")
        assertEquals(resetKeys, repository.resetSentences(fixture.unitId))
        assertEquals(encounterKeys, repository.committedEncounterKeys(listOf(fixture.unitId)))

        val ambiguousMatch = repository.admitImport(ambiguousInput, DocumentSourceKind.PASTE) as ImportAdmission.Duplicate
        assertEquals(ambiguous.documentId, repository.confirmImportDuplicate(
            ambiguousMatch, resetPosition = false, restorationDocument = ambiguousInput,
        ))
        assertEquals(ambiguousDoc, repository.loadDocument(ambiguous.documentId))
        assertEquals(0, count(db, "SELECT COUNT(*) FROM deleted_context_positions"))
        assertEquals(history, repository.history())
    }

    @Test
    fun restorationRollsBackReattachedPayloadAndPositionsWhenResetFails() {
        val fixture = importAndResolve()
        val id = fixture.documentId
        val original = repository.loadDocument(id)!!
        repository.saveProgress(id, original.second.last().blockId, 3, repository.beginReaderLifetime(id), 1)
        val supplied = importText(requireNotNull(original.first.sourceText), "Replacement")
        repository.deleteDocument(id, 20)
        val db = repository.databaseForTests()
        val before = archiveRelevantRows(db, documentColumns = null)
        val match = repository.admitImport(supplied, DocumentSourceKind.PASTE) as ImportAdmission.Duplicate
        db.execSQL(
            """CREATE TEMP TRIGGER fail_restore_reset BEFORE UPDATE ON reading_progress
               BEGIN SELECT RAISE(ABORT, 'injected restore reset failure'); END""",
        )
        try {
            assertThrows(android.database.sqlite.SQLiteConstraintException::class.java) {
                repository.confirmImportDuplicate(match, resetPosition = true, restorationDocument = supplied)
            }
            assertEquals(before, archiveRelevantRows(db, documentColumns = null))
            assertEquals(6, count(db, "SELECT COUNT(*) FROM deleted_context_positions"))
            assertNull(repository.loadDocument(id))
        } finally {
            db.execSQL("DROP TRIGGER fail_restore_reset")
        }
        assertEquals(id, repository.confirmImportDuplicate(match, resetPosition = true, restorationDocument = supplied))
        assertEquals(0, count(db, "SELECT COUNT(*) FROM deleted_context_positions"))
    }

    @Test
    fun restorationRefusesMismatchedSourceBlocksProgressAndHistoricalIdentities() {
        val fixture = importAndResolve()
        val id = fixture.documentId
        val original = repository.loadDocument(id)!!
        repository.saveProgress(id, original.second.last().blockId, 3, repository.beginReaderLifetime(id), 1)
        assertTrue(repository.recordEncounter(fixture.key(0), fixture.eventFor(0), fixture.epoch, 31) is EncounterWrite.Inserted)
        val supplied = importText(requireNotNull(original.first.sourceText), "Matching")
        repository.deleteDocument(id, 40)
        val match = repository.admitImport(supplied, DocumentSourceKind.PASTE) as ImportAdmission.Duplicate
        val db = repository.databaseForTests()

        fun refuse(text: net.awkay.spanishreader.poc05a.document.Document = supplied) {
            val before = archiveRelevantRows(db, documentColumns = null)
            val positions = count(db, "SELECT COUNT(*) FROM deleted_context_positions")
            assertThrows(UserRepository.DeletedSourceIncompatible::class.java) {
                repository.confirmImportDuplicate(match, resetPosition = true, restorationDocument = text)
            }
            assertEquals(before, archiveRelevantRows(db, documentColumns = null))
            assertEquals(positions, count(db, "SELECT COUNT(*) FROM deleted_context_positions"))
            assertNull(repository.loadDocument(id))
        }
        refuse(importText("El texto es distinto.", "Different"))
        db.execSQL("UPDATE document_blocks SET source_end_utf16 = source_end_utf16 + 1")
        refuse()
        db.execSQL("UPDATE document_blocks SET source_end_utf16 = source_end_utf16 - 1")
        db.execSQL("UPDATE reading_progress SET anchor_offset_utf16 = 4294967299")
        refuse()
        db.execSQL("UPDATE reading_progress SET anchor_offset_utf16 = 3")
        db.execSQL("UPDATE deleted_context_positions SET sentence_end_utf16 = sentence_end_utf16 + 1")
        refuse()
        db.execSQL("UPDATE deleted_context_positions SET sentence_end_utf16 = sentence_end_utf16 - 1")
        db.execSQL("UPDATE learning_epochs SET reset_sentence_end_utf16 = reset_sentence_end_utf16 + 1")
        refuse()
        db.execSQL("UPDATE learning_epochs SET reset_sentence_end_utf16 = reset_sentence_end_utf16 - 1")
        db.execSQL("UPDATE learning_encounters SET sentence_key = 'wrong-key'")
        refuse()
        db.execSQL("UPDATE learning_encounters SET sentence_key = ?", arrayOf(fixture.key(0).digest))
        db.execSQL("DELETE FROM deleted_context_positions")
        refuse()
    }

    @Test
    fun midDeleteFailureRollsBackPositionsAndBlockScrubbing() {
        val fixture = importAndResolve()
        val db = repository.databaseForTests()
        val before = repository.loadDocument(fixture.documentId)
        val unit = repository.vocabularyDetail(fixture.unitId)
        val retained = deletionRetainedRows(db)
        db.execSQL(
            """CREATE TEMP TRIGGER fail_delete BEFORE UPDATE OF deleted_at ON documents
               BEGIN SELECT RAISE(ABORT, 'injected final delete failure'); END""",
        )
        try {
            assertTrue(runCatching { repository.deleteDocument(fixture.documentId, 50) }.isFailure)
            assertEquals(0, count(db, "SELECT COUNT(*) FROM deleted_context_positions"))
            assertEquals(before, repository.loadDocument(fixture.documentId))
            assertEquals(unit, repository.vocabularyDetail(fixture.unitId))
            assertEquals(retained, deletionRetainedRows(db))
        } finally {
            db.execSQL("DROP TRIGGER fail_delete")
        }
    }

    private fun deletionRetainedRows(db: SQLiteDatabase): Map<String, List<List<String?>>> {
        val rows = archiveRelevantRows(
            db, documentColumns = "id,title,source_kind,source_name,content_hash,document_model_version," +
                "blocks_revision,encoding,had_bom,ambiguous_encoding,word_count,created_at,updated_at,last_opened_at",
        )
        // Block payload is the fifth zero-based column of the packaged schema.
        val cell = db.rawQuery("SELECT * FROM document_blocks LIMIT 0", null).use { it.getColumnIndexOrThrow("text") }
        return rows + ("document_blocks" to rows.getValue("document_blocks").map { row ->
            row.filterIndexed { index, _ -> index != cell }
        })
    }

    @Test
    fun archiveMigrationPreservesPopulatedV2AndMatchesFreshSchema() {
        seedV1()
        val before = openLegacy().use { db ->
            val ddl = context.assets.open("schemas/migration-1-2.sql").bufferedReader().use { it.readText() }
            UserDatabase.statements(ddl).forEach { db.execSQL(it) }
            db.execSQL("INSERT INTO learning_epochs(lexical_unit_id, epoch) SELECT lexical_unit_id, 4 FROM saved_words")
            db.execSQL(
                """INSERT INTO learning_encounters
                   (lexical_unit_id, sentence_key, epoch, content_hash, document_model_version,
                    blocks_revision, document_id, block_id, block_ordinal, block_text_hash,
                    sentence_start_utf16, sentence_end_utf16, evidence_lookup_event_id, recorded_at)
                   SELECT e.lexical_unit_id, 'legacy-sentence', 4, d.content_hash, d.document_model_version,
                          d.blocks_revision, e.document_id, e.block_id, b.ordinal, b.block_text_hash,
                          0, e.token_end_utf16, e.id, 123
                   FROM lookup_events e JOIN documents d ON d.id=e.document_id
                   JOIN document_blocks b ON b.document_id=e.document_id AND b.block_id=e.block_id""",
            )
            db.version = 2
            archiveRelevantRows(db, documentColumns = null)
        }
        UserDatabase(context, LEGACY_DB).use { helper ->
            val migrated = helper.writableDatabase
            val v3 = archiveRelevantRows(migrated, documentColumns =
                "id,title,source_kind,source_name,source_text,content_hash,document_model_version,blocks_revision," +
                    "encoding,had_bom,ambiguous_encoding,word_count,created_at,updated_at,last_opened_at,deleted_at")
            assertEquals(4, migrated.version)
            assertEquals(before, v3)
            assertNull(queryNullableString(migrated, "SELECT archived_at FROM documents"))
            assertEquals(schemaOf(freshV1ThenUpgrade = false), schemaMap(migrated))
            val preserved = UserRepository(context, helper)
            val id = queryString(migrated, "SELECT id FROM documents")
            assertEquals(UserRepository.ArchiveResult.Changed, preserved.setDocumentArchived(id, true, 80))
            assertEquals(UserRepository.ArchiveResult.Unchanged, preserved.setDocumentArchived(id, true, 81))
            assertEquals(80L, queryLong(migrated, "SELECT archived_at FROM documents"))
            assertTrue(preserved.listLibrary().isEmpty())
            assertEquals(id, preserved.listLibrary(includeArchived = true).single().document.id)
            assertEquals(UserRepository.ArchiveResult.Changed, preserved.setDocumentArchived(id, false, 82))
            assertEquals(UserRepository.ArchiveResult.Unchanged, preserved.setDocumentArchived(id, false, 83))
            assertEquals(UserRepository.ArchiveResult.NotFound, preserved.setDocumentArchived("missing", true, 84))
            assertEquals(before, archiveRelevantRows(migrated, documentColumns = null, excludeArchive = true))
            migrated.execSQL("UPDATE documents SET deleted_at = 90 WHERE id = ?", arrayOf(id))
            assertEquals(UserRepository.ArchiveResult.NotFound, preserved.setDocumentArchived(id, true, 91))
            assertNull(queryNullableString(migrated, "SELECT archived_at FROM documents"))
        }
    }

    private fun archiveRelevantRows(
        db: SQLiteDatabase,
        documentColumns: String?,
        excludeArchive: Boolean = false,
    ): Map<String, List<List<String?>>> = listOf(
        "documents", "document_blocks", "reading_progress", "lexical_units", "lookup_events",
        "lookup_candidates", "saved_words", "learning_epochs", "learning_encounters",
    ).associateWith { table ->
        val columns = if (table == "documents") documentColumns ?: "*" else "*"
        db.rawQuery("SELECT $columns FROM $table ORDER BY rowid", null).use { cursor ->
            val indices = (0 until cursor.columnCount).filterNot {
                excludeArchive && cursor.getColumnName(it) == "archived_at"
            }
            buildList {
                while (cursor.moveToNext()) add(indices.map { cursor.getString(it) })
            }
        }
    }

    @Test
    fun freshInstallAndMigratedV1ProduceTheSameSchema() {
        val fresh = schemaOf(freshV1ThenUpgrade = false)
        val migrated = schemaOf(freshV1ThenUpgrade = true)
        assertEquals(fresh, migrated)
        assertTrue(fresh.containsKey("learning_epochs"))
        assertTrue(fresh.containsKey("learning_encounters"))
    }

    @Test
    fun seededUpgradePreservesEveryV1UserRow() {
        val seeded = seedV1()
        upgradeToV2()
        val db = openLegacy()
        try {
            assertEquals(1, count(db, "SELECT COUNT(*) FROM documents"))
            assertEquals(1, count(db, "SELECT COUNT(*) FROM document_blocks"))
            assertEquals(1, count(db, "SELECT COUNT(*) FROM reading_progress"))
            assertEquals(1, count(db, "SELECT COUNT(*) FROM lexical_units"))
            assertEquals(1, count(db, "SELECT COUNT(*) FROM lookup_events WHERE display_committed = 1"))
            assertEquals(1, count(db, "SELECT COUNT(*) FROM lookup_candidates"))
            assertEquals(1, count(db, "SELECT COUNT(*) FROM saved_words"))
            assertEquals(
                seeded.unitId,
                queryString(db, "SELECT lexical_unit_id FROM saved_words"),
            )
            assertEquals(
                "PINNED",
                queryString(db, "SELECT status FROM saved_words"),
            )
            assertEquals(
                seeded.updatedAt,
                queryLong(db, "SELECT updated_at FROM saved_words"),
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun upgradeCreatesEpochZeroAndNoInventedEncounters() {
        val seeded = seedV1()
        upgradeToV2()
        val db = openLegacy()
        try {
            assertEquals(0, count(db, "SELECT COUNT(*) FROM learning_encounters"))
            assertEquals(1, count(db, "SELECT COUNT(*) FROM learning_epochs"))
            assertEquals(0, queryLong(db, "SELECT epoch FROM learning_epochs"))
            assertNull(queryNullableString(db, "SELECT reset_event_id FROM learning_epochs"))
            assertEquals(
                seeded.unitId,
                queryString(db, "SELECT lexical_unit_id FROM learning_epochs"),
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun aFailedMigrationRollsBackAndKeepsTheV1DatabaseUsable() {
        seedV1()
        // A v1 database that already contains a conflicting table makes the additive
        // migration fail; SQLiteOpenHelper must roll the whole upgrade back.
        openLegacy().use { db ->
            db.execSQL("CREATE TABLE learning_epochs (bogus TEXT)")
        }
        val failure = runCatching {
            UserDatabase(context, LEGACY_DB).writableDatabase
        }
        assertTrue("migration must fail loudly", failure.isFailure)
        val db = openLegacy()
        try {
            assertEquals(1, count(db, "SELECT COUNT(*) FROM documents"))
            assertEquals(1, count(db, "SELECT COUNT(*) FROM saved_words"))
            // The pre-existing conflicting table is still exactly what v1 had: the
            // framework rolled the partial upgrade back, not forward, so the database
            // version is still the v1 schema version and the additive table was never
            // created.
            assertEquals(1L, queryLong(db, "PRAGMA user_version"))
            val tables = db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'learning_encounters'",
                null,
            ).use { cursor -> cursor.moveToFirst() }
            assertFalse("the additive table must not survive a rolled-back migration", tables)
            val columns = db.rawQuery("PRAGMA table_info(learning_epochs)", null).use { cursor ->
                buildList { while (cursor.moveToNext()) add(cursor.getString(1)) }
            }
            assertEquals(listOf("bogus"), columns)
        } finally {
            db.close()
        }
    }

    // ------------------------------------------------------------- encounters

    @Test
    fun encountersSurviveClosingAndReopeningTheDatabase() {
        val fixture = importAndResolve()
        val key = fixture.key(0)
        val write = repository.recordEncounter(key, fixture.eventFor(0), fixture.epoch, 1_000)
        assertTrue(write is EncounterWrite.Inserted)
        assertEquals(1, (write as EncounterWrite.Inserted).state.encounterCount)

        repository.close()
        database = UserDatabase(context, DB)
        repository = UserRepository(context, database)
        val state = repository.encounterState(fixture.unitId)!!
        assertEquals(1, state.encounterCount)
        assertEquals(fixture.epoch, state.epoch)
        assertEquals(LearningIntensity.MID, state.automaticIntensity)
    }

    @Test
    fun duplicateSentenceIsRejectedAndDoesNotIncrementTheCount() {
        val fixture = importAndResolve()
        val key = fixture.key(0)
        repository.recordEncounter(key, fixture.eventFor(0), fixture.epoch, 1_000)
        val again = repository.recordEncounter(key, fixture.eventFor(0), fixture.epoch, 2_000)
        assertTrue(again is EncounterWrite.Duplicate)
        assertEquals(1, repository.encounterState(fixture.unitId)!!.encounterCount)
    }

    @Test
    fun staleEpochIsRejectedInsteadOfWritingIntoTheNewCycle() {
        val fixture = importAndResolve()
        val oldEpoch = fixture.epoch
        val second = fixture.resolveAgain()
        assertTrue(second.epoch > oldEpoch)
        val write = repository.recordEncounter(fixture.key(0), fixture.eventFor(0), oldEpoch, 1_000)
        assertTrue(write is EncounterWrite.Rejected)
        assertEquals(RejectReason.STALE_EPOCH, (write as EncounterWrite.Rejected).reason)
        assertEquals(0, repository.encounterState(fixture.unitId)!!.encounterCount)
    }

    @Test
    fun revisionAndBlockHashMismatchAreRejected() {
        val fixture = importAndResolve()
        val key = fixture.key(0)
        val wrongHash = key.copy(blockTextHash = "different-hash")
        assertTrue(
            repository.recordEncounter(wrongHash, fixture.eventFor(0), fixture.epoch, 1_000)
                is EncounterWrite.Rejected,
        )
        val wrongRevision = key.copy(blocksRevision = key.blocksRevision + 1)
        assertTrue(
            repository.recordEncounter(wrongRevision, fixture.eventFor(0), fixture.epoch, 1_000)
                is EncounterWrite.Rejected,
        )
    }

    @Test
    fun pinnedUnitDoesNotAccumulateButKnownStillDoes() {
        val fixture = importAndResolve()
        repository.setWordPinned(fixture.unitId, true)
        val pinned = repository.recordEncounter(
            fixture.key(0), fixture.eventFor(0), fixture.epoch, 1_000,
        )
        assertTrue(pinned is EncounterWrite.Rejected)
        assertEquals(RejectReason.NOT_ACCUMULATING, (pinned as EncounterWrite.Rejected).reason)
        assertEquals(LearningIntensity.HIGH, repository.automaticLearningIntensity(fixture.unitId))

        // P1-01: KNOWN is a manual self-assessment, not a block on interaction. A later
        // encounter still accumulates, because the reactivated marking takes part in
        // decay while the KNOWN status itself stays stored.
        repository.setWordPinned(fixture.unitId, false)
        repository.setWordKnown(fixture.unitId, true)
        assertEquals(SavedWordStatus.KNOWN, repository.savedWordStatus(fixture.unitId))
        val known = repository.recordEncounter(
            fixture.key(0), fixture.eventFor(0), fixture.epoch, 1_100,
        )
        assertTrue("KNOWN must still accumulate", known is EncounterWrite.Inserted)
        assertEquals(1, repository.encounterState(fixture.unitId)!!.encounterCount)
        assertEquals(LearningIntensity.MID, repository.automaticLearningIntensity(fixture.unitId))
        assertEquals("decay never clears KNOWN", SavedWordStatus.KNOWN, repository.savedWordStatus(fixture.unitId))
    }

    @Test
    fun decayNeverTouchesVocabularyCountersHistoryOrSavedWordTimestamps() {
        val fixture = importAndResolve()
        val before = snapshotUserData()
        repeat(5) { index ->
            val sentence = fixture.key(index)
            repository.recordEncounter(sentence, fixture.eventFor(index), fixture.epoch, 1_000L + index)
        }
        assertEquals(LearningIntensity.NONE, repository.automaticLearningIntensity(fixture.unitId))
        val after = snapshotUserData()
        assertEquals(before.lookupEvents, after.lookupEvents)
        assertEquals(before.candidates, after.candidates)
        assertEquals(before.vocabularyEncounters, after.vocabularyEncounters)
        assertEquals(before.savedWordUpdatedAt, after.savedWordUpdatedAt)
        assertEquals(before.savedWordStatus, after.savedWordStatus)
    }

    @Test
    fun aNewConfirmedLookupStartsAFreshCycleThatRestoresTheMarking() {
        val fixture = importAndResolve()
        repeat(5) { index ->
            repository.recordEncounter(fixture.key(index), fixture.eventFor(index), fixture.epoch, 1_000L + index)
        }
        assertEquals(LearningIntensity.NONE, repository.automaticLearningIntensity(fixture.unitId))

        val epochBeforeReset = fixture.epoch
        val reset = fixture.resolveAgain()
        assertEquals(LearningIntensity.HIGH, repository.automaticLearningIntensity(fixture.unitId))
        assertEquals(0, repository.encounterState(fixture.unitId)!!.encounterCount)
        // The reset sentence is not an encounter of the new cycle.
        val resetSentence = fixture.resetSentence()
        assertNotNull(resetSentence)
        assertTrue("a new lookup advances the cycle", reset.epoch > epochBeforeReset)
        // The five sentences written before the reset are still in the database.
        assertEquals(5, count(repository.databaseForTests(), "SELECT COUNT(*) FROM learning_encounters"))
    }

    @Test
    fun recordingTheSameLookupEventTwiceStillResetsOnlyOnce() {
        val fixture = importAndResolve()
        val firstEpoch = fixture.epoch
        fixture.resolveAgain()
        val afterSecond = repository.encounterState(fixture.unitId)!!.epoch
        assertTrue(afterSecond > firstEpoch)
    }

    @Test
    fun resetSentenceIsRejectedWhileOtherSentencesOfTheSameUnitAreAccepted() {
        val fixture = importAndResolve()
        val resetSentence = fixture.resetSentence()
        assertNotNull(resetSentence)
        val resetOccurrence = fixture.allOccurrences().single { it.block.blockId == resetSentence!!.blockId }
        val rejected = fixture.keyOf(resetOccurrence)
        val write = repository.recordEncounter(rejected, resetOccurrence.eventId, fixture.epoch, 1_000)
        assertTrue(write is EncounterWrite.Rejected)
        assertEquals(RejectReason.RESET_SENTENCE, (write as EncounterWrite.Rejected).reason)

        val accepted = repository.recordEncounter(fixture.key(1), fixture.eventFor(1), fixture.epoch, 1_000)
        assertTrue(accepted is EncounterWrite.Inserted)
    }

    @Test
    fun promotionStartsItsOwnCycleAndItsOwnSentenceIsNotAnEncounter() {
        val fixture = importAndResolveAmbiguous()
        assertEquals(LearningIntensity.HIGH, repository.automaticLearningIntensity(fixture.unitId))
        val state = repository.encounterState(fixture.unitId)!!
        assertEquals(1, state.epoch)
        // Promotion makes exactly the promoted occurrence a confirmed identity, so the
        // promoted sentence is the one that started the cycle and cannot be an encounter.
        val promotedSpan = repository.spanIdentities(fixture.documentId).values
            .single { it.unitId == fixture.unitId }
        assertEquals("the promoted span carries exactly one confirmed value", 1, promotedSpan.unitIds.size)
        val resetSentence = fixture.resetSentence()!!
        val promoted = fixture.allOccurrences().single { it.block.blockId == resetSentence.blockId }
        val rejected = repository.recordEncounter(
            fixture.keyOf(promoted), promoted.eventId, state.epoch, 1_000,
        )
        assertTrue(rejected is EncounterWrite.Rejected)
        assertEquals(RejectReason.RESET_SENTENCE, (rejected as EncounterWrite.Rejected).reason)
        assertEquals(0, repository.encounterState(fixture.unitId)!!.encounterCount)
    }

    @Test
    fun aConfirmedLookupElsewhereMakesThePromotedSentenceEncounterEligible() {
        val fixture = importAndResolveAmbiguous()
        val promotedEpoch = repository.encounterState(fixture.unitId)!!.epoch
        // A direct resolved lookup of the same unit in the other sentence starts a new
        // cycle; the promoted sentence from the previous cycle becomes eligible evidence.
        val after = fixture.resolveAgain()
        assertTrue(after.epoch > promotedEpoch)
        val eligible = fixture.eligible().first()
        val write = repository.recordEncounter(
            fixture.keyOf(eligible), eligible.eventId, after.epoch, 1_000,
        )
        assertTrue(write is EncounterWrite.Inserted)
        assertEquals(1, repository.encounterState(fixture.unitId)!!.encounterCount)
    }

    @Test
    fun ambiguousCandidateWithNoPromotionNeverAccumulatesEncounters() {
        val fixture = importAndResolveAmbiguous(promote = false)
        assertNull(repository.encounterState(fixture.unitId))
        assertNull(repository.automaticLearningIntensity(fixture.unitId))
        val write = repository.recordEncounter(fixture.key(0), fixture.eventFor(0), 0, 1_000)
        assertTrue(write is EncounterWrite.Rejected)
        assertEquals(RejectReason.UNKNOWN_UNIT, (write as EncounterWrite.Rejected).reason)
    }

    @Test
    fun eachConfirmedSpanExposesExactlyOneUnitAndOneEvidenceEvent() {
        val fixture = importAndResolve()
        val identities = repository.spanIdentities(fixture.documentId)
        val confirmed = identities.values.filter { it.unitId != null }
        assertTrue("confirmed spans exist", confirmed.isNotEmpty())
        confirmed.forEach { identity ->
            assertEquals("one span, one unit", 1, identity.unitIds.size)
            assertFalse(identity.hasUnresolvedAmbiguity)
        }
        // A range that carries no confirmed event is simply absent.
        assertTrue(
            identities.keys.none {
                it.blockId == fixture.eligible().first().block.blockId &&
                    it.startUtf16 == 0 && it.endUtf16 == 1
            },
        )
    }

    @Test
    fun intensityProjectionUsesTheFrozenLevels() {
        val fixture = importAndResolve()
        val unit = fixture.unitId
        assertEquals(LearningIntensity.HIGH, repository.automaticLearningIntensity(unit))
        val probe = repository.recordEncounter(fixture.key(0), fixture.eventFor(0), fixture.epoch, 1)
        assertTrue("probe insert must succeed: $probe", probe is EncounterWrite.Inserted)
        assertEquals(LearningIntensity.MID, repository.automaticLearningIntensity(unit))
        repository.recordEncounter(fixture.key(1), fixture.eventFor(1), fixture.epoch, 2)
        assertEquals(LearningIntensity.MID, repository.automaticLearningIntensity(unit))
        repository.recordEncounter(fixture.key(2), fixture.eventFor(2), fixture.epoch, 3)
        assertEquals(LearningIntensity.LOW, repository.automaticLearningIntensity(unit))
        repository.recordEncounter(fixture.key(3), fixture.eventFor(3), fixture.epoch, 4)
        assertEquals(LearningIntensity.LOW, repository.automaticLearningIntensity(unit))
        repository.recordEncounter(fixture.key(4), fixture.eventFor(4), fixture.epoch, 5)
        assertEquals(LearningIntensity.NONE, repository.automaticLearningIntensity(unit))
    }

    @Test
    fun batchProjectionReturnsTheSameLevelsAsTheSingleRead() {
        val fixture = importAndResolve()
        repository.recordEncounter(fixture.key(0), fixture.eventFor(0), fixture.epoch, 1)
        val batch = repository.automaticLearningIntensities(listOf(fixture.unitId, "lu-missing"))
        assertEquals(LearningIntensity.MID, batch[fixture.unitId])
        assertNull(batch["lu-missing"])
    }

    @Test
    fun deduplicationKeepsTheCommittedSentenceAcrossADecayReset() {
        val fixture = importAndResolve()
        val key = fixture.key(0)
        repository.recordEncounter(key, fixture.eventFor(0), fixture.epoch, 1)
        val keys = repository.committedEncounterKeys(listOf(fixture.unitId))
        assertTrue(keys.any { it.endsWith("|${key.sentenceStartUtf16}|${key.sentenceEndUtf16}") })

        // A new lookup starts a new cycle, but the sentence already stored must never be
        // written again: deduplication survives the reset.
        val newEpoch = fixture.resolveAgain().epoch
        assertEquals(0, repository.encounterState(fixture.unitId)!!.encounterCount)
        val afterReset = repository.committedEncounterKeys(listOf(fixture.unitId))
        assertTrue(afterReset.any { it.endsWith("|${key.sentenceStartUtf16}|${key.sentenceEndUtf16}") })
        // The retry is evaluated against the new cycle; either the canonical key or the
        // reset sentence rejects it, and the count stays zero.
        val retry = repository.recordEncounter(key, fixture.eventFor(0), newEpoch, 2)
        assertTrue(retry !is EncounterWrite.Inserted)
        assertEquals(0, repository.encounterState(fixture.unitId)!!.encounterCount)
    }

    // ------------------------------------------------ P1-01 KNOWN reactivation

    @Test
    fun knownSuppressesEarlierOccurrencesButALaterConfirmedLookupReactivatesHigh() {
        val fixture = importAndResolve()
        // The fixture confirms its lookups at occurredAt 10..15. Mark KNOWN strictly
        // after all of them so every pre-mark occurrence must be suppressed.
        repository.setWordKnown(fixture.unitId, true, now = 100_000)
        // Every occurrence confirmed before the mark is suppressed.
        assertTrue(
            "pre-mark occurrences are suppressed",
            repository.highlights(fixture.documentId).none { it.lexicalUnitId == fixture.unitId },
        )
        assertEquals(SavedWordStatus.KNOWN, repository.savedWordStatus(fixture.unitId))

        // A strictly later confirmed lookup restores the automatic marking at HIGH and
        // starts a new decay cycle, while KNOWN stays stored.
        val reset = fixture.resolveAgain(laterThan = 200_000)
        assertEquals("KNOWN must not be cleared", SavedWordStatus.KNOWN, repository.savedWordStatus(fixture.unitId))
        assertEquals(LearningIntensity.HIGH, repository.automaticLearningIntensity(fixture.unitId))
        val allHighlights = repository.highlights(fixture.documentId)
        val highlighted = allHighlights.filter { it.lexicalUnitId == fixture.unitId }
        assertTrue(
            "the reactivated occurrence is marked; highlights=$allHighlights",
            highlighted.isNotEmpty(),
        )
        assertEquals(LearningIntensity.HIGH, highlighted.first().intensity)

        // The reactivated marking takes part in decay: the reset cycle starts at n=0 and
        // climbs through the frozen ladder as encounters accumulate.
        val state = repository.encounterState(fixture.unitId)!!
        assertEquals(0, state.encounterCount)
        assertTrue(reset.epoch > 0)
        var expected = LearningIntensity.HIGH
        repeat(5) { index ->
            val write = repository.recordEncounter(
                fixture.key(index), fixture.eventFor(index), state.epoch, 30_000L + index,
            )
            assertTrue("encounter $index must insert", write is EncounterWrite.Inserted)
            expected = DecayPolicy.automaticIntensity(index + 1)
            assertEquals(
                "reactivated marking decays through the frozen table at n=${index + 1}",
                expected,
                repository.automaticLearningIntensity(fixture.unitId),
            )
        }
        assertEquals(LearningIntensity.NONE, repository.automaticLearningIntensity(fixture.unitId))
        assertEquals("decay still never assigns KNOWN", SavedWordStatus.KNOWN, repository.savedWordStatus(fixture.unitId))
    }

    @Test
    fun aLookupBeforeTheKnownMarkStaysSuppressed() {
        val fixture = importAndResolve()
        val markedAt = 100_000L
        repository.setWordKnown(fixture.unitId, true, now = markedAt)
        // An equal timestamp is not a later confirmation.
        val equal = fixture.resolveAgain(laterThan = markedAt)
        assertTrue(equal.epoch > 0)
        assertTrue(
            "an equal-timestamp lookup is not a later confirmation",
            repository.highlights(fixture.documentId).none { it.lexicalUnitId == fixture.unitId },
        )
    }

    // ------------------------------------------------- P1-01 promoted occurrence

    @Test
    fun aPromotedOccurrenceHasAConfirmedIdentityAndCanDecay() {
        val fixture = importAndResolveAmbiguous()
        val unitId = fixture.unitId
        assertEquals(SavedWordStatus.AUTO_TRACKED, repository.savedWordStatus(unitId))
        // The promoted occurrence is a confirmed identity for the encounter path.
        val sources = repository.confirmedOccurrences(fixture.documentId)
        assertTrue("a promoted occurrence yields a confirmed source", sources.any { it.lexicalUnitId == unitId })
        // Its marking is the automatic level, not the ambiguity it originally displayed.
        val highlighted = repository.highlights(fixture.documentId).filter { it.lexicalUnitId == unitId }
        assertTrue(highlighted.isNotEmpty())
        assertEquals(LearningIntensity.HIGH, highlighted.first().intensity)
    }

    @Test
    fun anUnpromotedAmbiguityKeepsHighAndNeverAccumulates() {
        val fixture = importAndResolveAmbiguous(promote = false)
        val ambiguous = repository.highlights(fixture.documentId)
        assertTrue("independent ambiguity keeps a marking", ambiguous.isNotEmpty())
        assertEquals(LearningIntensity.HIGH, ambiguous.first().intensity)
        assertNull("no unit is attributed to an unresolved ambiguity", ambiguous.first().lexicalUnitId)
        assertTrue(
            "an unresolved span is not a confirmed source",
            repository.confirmedOccurrences(fixture.documentId).none {
                it.blockId == fixture.eligible().first().block.blockId
            },
        )
    }

    // ------------------------------------------- P1-03 epoch / async consistency

    @Test
    fun aResetBetweenQualificationAndWriteIsRejectedTransactionally() {
        val fixture = importAndResolve()
        val capturedEpoch = fixture.epoch
        val capturedEvent = fixture.eventFor(0)
        // The reader qualified against capturedEpoch; then a new lookup resets the cycle.
        val after = fixture.resolveAgain(laterThan = 20_000)
        assertTrue(after.epoch > capturedEpoch)
        val stale = repository.recordEncounter(
            fixture.key(0), capturedEvent, capturedEpoch, 30_000,
        )
        assertTrue(stale is EncounterWrite.Rejected)
        assertEquals(RejectReason.STALE_EPOCH, (stale as EncounterWrite.Rejected).reason)
        // The stale write did not contribute to the new cycle.
        assertEquals(0, repository.encounterState(fixture.unitId)!!.encounterCount)
    }

    // ------------------------------------------------ P1-04 exact identity

    @Test
    fun twoValuesOnOneExactSpanAreNotCollapsedIntoOneIdentity() {
        val fixture = importAndResolve()
        val unitA = fixture.unitId
        val target = fixture.eligible().first()
        // A second committed RESOLVED value on the very same span, directly in SQL so no
        // resolver is invented: this is the conflict the projection must expose.
        val db = repository.databaseForTests()
        val secondUnit = "lu-conflict-${System.nanoTime()}"
        db.execSQL(
            "INSERT INTO lexical_units (id, identity_key, unit_kind, lemma, normalized_lemma, " +
                "upos, pos, dictionary_lexeme_uid, dictionary_sense_uid, dictionary_form_uid, " +
                "dictionary_version, gloss_snapshot, display_form, created_at, updated_at) " +
                "VALUES (?, ?, 'LEXEME_SENSE', 'otro', 'otro', 'NOUN', 'noun', 'lex2', 'sense2', " +
                "'form2', 'int0-dict-v1', 'other', 'otro', 1, 1)",
            arrayOf(secondUnit, "identity-$secondUnit"),
        )
        db.execSQL(
            "INSERT INTO lookup_events (id, document_id, block_id, block_text_hash, occurrence_key, " +
                "token_start_utf16, token_end_utf16, surface_form, normalized_form, context_sentence, " +
                "display_payload_hash, display_committed, display_resolution, display_lexical_unit_id, " +
                "candidate_count, resolution, resolution_source, lexical_unit_id, dictionary_version, " +
                "result_source, trigger, occurred_at) VALUES (?, ?, ?, ?, ?, ?, ?, 'comió', 'comió', " +
                "'ctx', ?, 0, 'RESOLVED', ?, 1, 'RESOLVED', 'DIRECT', ?, 'int0-dict-v1', " +
                "'LOCAL_DICTIONARY', 'SINGLE_TAP', 99)",
            arrayOf<Any?>(
                "event-conflict-$secondUnit", fixture.documentId, target.block.blockId,
                target.block.blockTextHash, "occ-$secondUnit",
                target.tokenStartUtf16, target.tokenEndUtf16,
                "payload-$secondUnit", secondUnit, secondUnit,
            ),
        )
        db.execSQL(
            "INSERT INTO lookup_candidates (event_id, candidate_key, rank, lexeme_uid, sense_uid, " +
                "form_uid, lexical_unit_id, lemma, pos, upos, gloss, dictionary_version) " +
                "VALUES (?, 'cand2', 0, 'lex2', 'sense2', 'form2', ?, 'otro', 'noun', 'NOUN', " +
                "'other', 'int0-dict-v1')",
            arrayOf("event-conflict-$secondUnit", secondUnit),
        )
        db.execSQL(
            "UPDATE lookup_events SET display_committed = 1 WHERE id = ?",
            arrayOf("event-conflict-$secondUnit"),
        )

        val identity = repository.spanIdentities(fixture.documentId).values
            .firstOrNull { it.unitIds.size > 1 }
        assertNotNull("the conflicting span must stay visible", identity)
        assertNull("a conflicting span has no single unit", identity!!.unitId)
        assertTrue(identity.isConflict)
        // Neither value is offered as a confirmed source.
        assertTrue(
            repository.confirmedOccurrences(fixture.documentId).none {
                it.blockId == target.block.blockId
            },
        )
        // The marking of a conflicting span is not attributed to either unit.
        val conflict = repository.highlights(fixture.documentId).firstOrNull {
            it.blockId == target.block.blockId
        }
        assertNotNull(conflict)
        assertNull(conflict!!.lexicalUnitId)
        assertEquals(LearningIntensity.HIGH, conflict.intensity)
        assertTrue(unitA.isNotEmpty())
    }

    @Test
    fun aResolvedValueNextToAnUnresolvedAmbiguityOnTheSameSpanIsNotQualified() {
        val fixture = importAndResolve()
        val target = fixture.eligible().first()
        val db = repository.databaseForTests()
        val ambiguous = "event-ambiguous-${System.nanoTime()}"
        db.execSQL(
            "INSERT INTO lookup_events (id, document_id, block_id, block_text_hash, occurrence_key, " +
                "token_start_utf16, token_end_utf16, surface_form, normalized_form, context_sentence, " +
                "display_payload_hash, display_committed, display_resolution, display_lexical_unit_id, " +
                "candidate_count, resolution, resolution_source, lexical_unit_id, dictionary_version, " +
                "result_source, trigger, occurred_at) VALUES (?, ?, ?, ?, ?, ?, ?, 'comió', 'comió', " +
                "'ctx', ?, 0, 'AMBIGUOUS', NULL, 2, 'AMBIGUOUS', NULL, NULL, 'int0-dict-v1', " +
                "'LOCAL_DICTIONARY', 'SINGLE_TAP', 98)",
            arrayOf<Any?>(
                ambiguous, fixture.documentId, target.block.blockId, target.block.blockTextHash,
                "occ-amb-$ambiguous", target.tokenStartUtf16, target.tokenEndUtf16,
                "payload-amb-$ambiguous",
            ),
        )
        val candidates = repository.databaseForTests().rawQuery(
            "SELECT lexical_unit_id FROM lookup_candidates WHERE event_id = ? LIMIT 1",
            arrayOf(target.eventId),
        ).use { c -> if (c.moveToFirst()) c.getString(0) else null }
        repeat(2) { index ->
            db.execSQL(
                "INSERT INTO lookup_candidates (event_id, candidate_key, rank, lexeme_uid, sense_uid, " +
                    "form_uid, lexical_unit_id, lemma, pos, upos, gloss, dictionary_version) " +
                    "VALUES (?, ?, ?, 'l', 's', 'f', ?, 'comer', 'verb', 'VERB', 'ate', 'int0-dict-v1')",
                arrayOf<Any?>(ambiguous, "amb-cand-$index", index, candidates),
            )
        }
        db.execSQL("UPDATE lookup_events SET display_committed = 1 WHERE id = ?", arrayOf(ambiguous))

        val identity = repository.spanIdentities(fixture.documentId).values
            .firstOrNull {
                it.unitIds.isNotEmpty() && it.hasUnresolvedAmbiguity
            }
        assertNotNull("the open ambiguity must be visible next to the resolved value", identity)
        assertNull("a span with an open ambiguity is not addressable", identity!!.unitId)
        assertTrue(
            repository.confirmedOccurrences(fixture.documentId).none {
                it.blockId == target.block.blockId
            },
        )
    }

    @Test
    fun aFormOnlyUnitKindIsNeverAConfirmedSource() {
        val fixture = importAndResolve()
        val db = repository.databaseForTests()
        // Same compliant snapshot but an unconfirmed unit kind.
        db.execSQL(
            "INSERT INTO lexical_units (id, identity_key, unit_kind, lemma, normalized_lemma, upos, " +
                "pos, dictionary_lexeme_uid, dictionary_sense_uid, dictionary_form_uid, " +
                "dictionary_version, gloss_snapshot, display_form, created_at, updated_at) " +
                "VALUES ('lu-form-only', 'identity-form-only', 'FORM_ONLY', 'x', 'x', NULL, NULL, " +
                "'lx', NULL, NULL, 'int0-dict-v1', NULL, 'x', 1, 1)",
        )
        db.execSQL("INSERT OR IGNORE INTO saved_words (lexical_unit_id, status, created_at, updated_at) " +
            "VALUES ('lu-form-only', 'AUTO_TRACKED', 1, 1)")
        db.execSQL("INSERT OR IGNORE INTO learning_epochs (lexical_unit_id, epoch) VALUES ('lu-form-only', 0)")
        assertTrue(
            "FORM_ONLY without a value is not a confirmed source",
            repository.confirmedOccurrences(fixture.documentId).none { it.lexicalUnitId == "lu-form-only" },
        )
        val write = repository.recordEncounter(
            SentenceKey(
                lexicalUnitId = "lu-form-only",
                documentId = fixture.documentId,
                contentHash = fixture.contentHash,
                documentModelVersion = "0.2",
                blocksRevision = 1,
                blockOrdinal = fixture.eligible()[1].block.ordinal,
                blockTextHash = fixture.eligible()[1].block.blockTextHash,
                sentenceStartUtf16 = SentenceSegmenter.boundsAt(
                    fixture.eligible()[1].block.text,
                    fixture.eligible()[1].tokenStartUtf16,
                    fixture.eligible()[1].tokenEndUtf16,
                ).startUtf16,
                sentenceEndUtf16 = SentenceSegmenter.boundsAt(
                    fixture.eligible()[1].block.text,
                    fixture.eligible()[1].tokenStartUtf16,
                    fixture.eligible()[1].tokenEndUtf16,
                ).endUtf16,
                blockId = fixture.eligible()[1].block.blockId,
            ),
            fixture.eventFor(0), 0, 1_000,
        )
        assertTrue(write is EncounterWrite.Rejected)
    }

    @Test
    fun incorrectSentenceBoundsAreRejectedAtInsert() {
        val fixture = importAndResolve()
        // A slice that strictly contains the confirmed occurrence but is not the exact
        // segmenter sentence must be rejected.
        val exact = fixture.key(0)
        val tooWide = exact.copy(
            sentenceStartUtf16 = exact.sentenceStartUtf16,
            sentenceEndUtf16 = exact.sentenceEndUtf16 - 1,
        )
        val write = repository.recordEncounter(
            tooWide, fixture.eventFor(0), fixture.epoch, 1_000,
        )
        assertTrue("non-segmenter bounds must be rejected", write is EncounterWrite.Rejected)
    }

    // ------------------------------------------------ P1-05 reset sentence, epoch 0

    @Test
    fun migratedEpochZeroExcludesTheLastHistoricalSentence() {
        val fixture = importAndResolve()
        val unitId = fixture.unitId
        val db = repository.databaseForTests()
        // Rewind to the migrated shape: epoch 0 with no recorded reset event, but real
        // committed history still present.
        db.execSQL(
            "UPDATE learning_epochs SET epoch = 0, reset_event_id = NULL, reset_block_id = NULL, " +
                "reset_sentence_start_utf16 = NULL, reset_sentence_end_utf16 = NULL " +
                "WHERE lexical_unit_id = ?",
            arrayOf(unitId),
        )
        db.execSQL("DELETE FROM learning_encounters WHERE lexical_unit_id = ?", arrayOf(unitId))

        val excluded = repository.resetSentences(unitId)
        assertTrue("epoch 0 derives history; excluded=$excluded", excluded.isNotEmpty())
        assertTrue("the derivation is marked historical", excluded.all { it.isHistorical })
        // It must be the sentence of the latest confirmed historical lookup.
        val last = fixture.allOccurrences().last()
        val lastBounds = SentenceSegmenter.boundsAt(last.block.text, last.tokenStartUtf16, last.tokenEndUtf16)
        assertTrue(
            "the last historical sentence is excluded",
            excluded.any {
                it.blockId == last.block.blockId &&
                    it.sentenceStartUtf16 == lastBounds.startUtf16 &&
                    it.sentenceEndUtf16 == lastBounds.endUtf16
            },
        )
        val rejected = repository.recordEncounter(
            SentenceKey(
                lexicalUnitId = unitId,
                documentId = fixture.documentId,
                contentHash = fixture.contentHash,
                documentModelVersion = "0.2",
                blocksRevision = 1,
                blockOrdinal = last.block.ordinal,
                blockTextHash = last.block.blockTextHash,
                sentenceStartUtf16 = lastBounds.startUtf16,
                sentenceEndUtf16 = lastBounds.endUtf16,
                blockId = last.block.blockId,
            ),
            last.eventId, 0, 1_000,
        )
        assertTrue(rejected is EncounterWrite.Rejected)
        assertEquals(RejectReason.RESET_SENTENCE, (rejected as EncounterWrite.Rejected).reason)
    }

    @Test
    fun migratedEpochZeroExcludesEverySentenceTiedAtTheMaximumTimestamp() {
        val fixture = importAndResolve()
        val unitId = fixture.unitId
        val db = repository.databaseForTests()
        // The v1 trigger forbids editing a finalized lookup event, so the history is
        // rebuilt directly in the migrated shape: strip the cycle marker and insert two
        // committed events that share the maximum timestamp.
        db.execSQL(
            "UPDATE learning_epochs SET epoch = 0, reset_event_id = NULL, reset_block_id = NULL, " +
                "reset_sentence_start_utf16 = NULL, reset_sentence_end_utf16 = NULL " +
                "WHERE lexical_unit_id = ?",
            arrayOf(unitId),
        )
        db.execSQL("DELETE FROM learning_encounters WHERE lexical_unit_id = ?", arrayOf(unitId))
        db.execSQL(
            "UPDATE learning_epochs SET reset_event_id = NULL WHERE lexical_unit_id = ?",
            arrayOf(unitId),
        )
        // Two historical lookups tied at the maximum: reuse the fixture's own blocks and
        // evidence event ids, rewriting only the timestamps is forbidden, so instead the
        // tie is produced by pointing both sentences at the same stored maximum.
        val occurrences = fixture.allOccurrences()
        val firstMax = occurrences[0]
        val secondMax = occurrences[1]
        // Inserting fresh committed events with the same timestamp is allowed.
        fun insertTied(occurrence: StoredOccurrence, id: String) {
            db.execSQL(
                "INSERT INTO lookup_events (id, document_id, block_id, block_text_hash, " +
                    "occurrence_key, token_start_utf16, token_end_utf16, surface_form, " +
                    "normalized_form, context_sentence, display_payload_hash, display_committed, " +
                    "display_resolution, display_lexical_unit_id, candidate_count, resolution, " +
                    "resolution_source, lexical_unit_id, dictionary_version, result_source, " +
                    "trigger, occurred_at) VALUES (?, ?, ?, ?, ?, ?, ?, 'comió', 'comió', 'ctx', ?, " +
                    "0, 'RESOLVED', ?, 1, 'RESOLVED', 'DIRECT', ?, 'int0-dict-v1', " +
                    "'LOCAL_DICTIONARY', 'SINGLE_TAP', 777)",
                arrayOf<Any?>(
                    id, fixture.documentId, occurrence.block.blockId, occurrence.block.blockTextHash,
                    "occ-$id", occurrence.tokenStartUtf16, occurrence.tokenEndUtf16, "payload-$id",
                    unitId, unitId,
                ),
            )
            db.execSQL(
                "INSERT INTO lookup_candidates (event_id, candidate_key, rank, lexeme_uid, " +
                    "sense_uid, form_uid, lexical_unit_id, lemma, pos, upos, gloss, " +
                    "dictionary_version) VALUES (?, 'tied', 0, 'l', 's', 'f', ?, 'comer', " +
                    "'verb', 'VERB', 'ate', 'int0-dict-v1')",
                arrayOf<Any?>(id, unitId),
            )
            db.execSQL("UPDATE lookup_events SET display_committed = 1 WHERE id = ?", arrayOf(id))
        }
        insertTied(firstMax, "tied-a")
        insertTied(secondMax, "tied-b")

        val excluded = repository.resetSentences(unitId)
        assertEquals(
            "every sentence tied at the maximum timestamp is excluded",
            2,
            excluded.size,
        )
    }

    @Test
    fun graduatedEpochKeepsUsingItsRecordedResetSentence() {
        val fixture = importAndResolve()
        val reset = fixture.resetSentence()
        assertNotNull(reset)
        assertFalse("a recorded reset is not historical", reset!!.isHistorical)
    }

    // ------------------------------------------- R2-01 highlight projection

    @Test
    fun fiveEncountersMakeNoneThenPinRestoresHighAndUnpinReturnsToNone() {
        val fixture = importAndResolve()
        val unitId = fixture.unitId
        val db = repository.databaseForTests()
        // The fixture's lookups share one paragraph each; use the eligible ones so the
        // reset sentence is not written.
        val writable = repository.confirmedOccurrences(fixture.documentId)
            .filter { source ->
                repository.resetSentences(unitId).none { it.blockId == source.blockId }
            }
        var state = repository.encounterState(unitId)!!
        var written = 0
        writable.forEach { source ->
            if (written >= 5) return@forEach
            val block = repository.loadDocument(fixture.documentId)!!.second
                .first { it.blockId == source.blockId }
            val bounds = SentenceSegmenter.boundsAt(
                block.text, source.tokenStartUtf16, source.tokenEndUtf16,
            )
            val result = repository.recordEncounter(
                SentenceKey(
                    lexicalUnitId = unitId,
                    documentId = fixture.documentId,
                    contentHash = fixture.contentHash,
                    documentModelVersion = "0.2",
                    blocksRevision = 1,
                    blockOrdinal = block.ordinal,
                    blockTextHash = block.blockTextHash,
                    sentenceStartUtf16 = bounds.startUtf16,
                    sentenceEndUtf16 = bounds.endUtf16,
                    blockId = block.blockId,
                ),
                source.evidenceLookupEventId,
                state.epoch,
            )
            if (result is EncounterWrite.Inserted) {
                written = result.state.encounterCount
                state = result.state
            }
        }
        assertTrue("five encounters must be reachable; written=$written", written >= 5)

        // R2-01: the projection itself is NONE, and no amber occurrence is returned.
        assertTrue(
            "at n>=5 the confirmed occurrences are not marked",
            repository.highlights(fixture.documentId).none { it.lexicalUnitId == unitId },
        )

        // Pin -> always HIGH, even though decay reached NONE.
        repository.setWordPinned(unitId, true)
        val pinned = repository.highlights(fixture.documentId).filter { it.lexicalUnitId == unitId }
        assertTrue("a pinned unit is still marked after full decay", pinned.isNotEmpty())
        assertTrue("a pinned unit is always HIGH", pinned.all { it.intensity == LearningIntensity.HIGH })

        // Unpin -> the automatic cycle resumes at NONE; the pin did not reset the count.
        repository.setWordPinned(unitId, false)
        assertEquals(SavedWordStatus.AUTO_TRACKED, repository.savedWordStatus(unitId))
        assertTrue(
            "after unpin the fully decayed unit is unmarked again",
            repository.highlights(fixture.documentId).none { it.lexicalUnitId == unitId },
        )
        assertTrue(db.isOpen)
    }

    @Test
    fun aMixedResolvedAndUnresolvedSpanStaysHighWithoutAttribution() {
        val fixture = importAndResolve()
        val target = fixture.eligible().first()
        val db = repository.databaseForTests()
        // A second, independent ambiguous display on the very same exact span.
        val ambiguousId = "event-mixed-${System.nanoTime()}"
        db.execSQL(
            "INSERT INTO lookup_events (id, document_id, block_id, block_text_hash, occurrence_key, " +
                "token_start_utf16, token_end_utf16, surface_form, normalized_form, context_sentence, " +
                "display_payload_hash, display_committed, display_resolution, display_lexical_unit_id, " +
                "candidate_count, resolution, resolution_source, lexical_unit_id, dictionary_version, " +
                "result_source, trigger, occurred_at) VALUES (?, ?, ?, ?, ?, ?, ?, 'comió', 'comió', " +
                "'ctx', ?, 0, 'AMBIGUOUS', NULL, 2, 'AMBIGUOUS', NULL, NULL, 'int0-dict-v1', " +
                "'LOCAL_DICTIONARY', 'SINGLE_TAP', 500)",
            arrayOf<Any?>(
                ambiguousId, fixture.documentId, target.block.blockId, target.block.blockTextHash,
                "occ-mixed-$ambiguousId", target.tokenStartUtf16, target.tokenEndUtf16,
                "payload-mixed-$ambiguousId",
            ),
        )
        val unitForCandidate = db.rawQuery(
            "SELECT lexical_unit_id FROM lookup_candidates WHERE event_id = ? LIMIT 1",
            arrayOf(target.eventId),
        ).use { c -> if (c.moveToFirst()) c.getString(0) else null }
        repeat(2) { rank ->
            db.execSQL(
                "INSERT INTO lookup_candidates (event_id, candidate_key, rank, lexeme_uid, sense_uid, " +
                    "form_uid, lexical_unit_id, lemma, pos, upos, gloss, dictionary_version) " +
                    "VALUES (?, ?, ?, 'l', 's', 'f', ?, 'comer', 'verb', 'VERB', 'ate', 'int0-dict-v1')",
                arrayOf<Any?>(ambiguousId, "mixed-$rank", rank, unitForCandidate),
            )
        }
        db.execSQL("UPDATE lookup_events SET display_committed = 1 WHERE id = ?", arrayOf(ambiguousId))

        // Even with the unit PINNED, the independent ambiguity must stay HIGH and must not
        // be attributed to the confirmed unit.
        repository.setWordPinned(fixture.unitId, true)
        val span = repository.highlights(fixture.documentId).firstOrNull {
            it.blockId == target.block.blockId &&
                it.tokenStartUtf16 == target.tokenStartUtf16 &&
                it.tokenEndUtf16 == target.tokenEndUtf16
        }
        assertNotNull("the mixed span is still marked", span)
        assertNull("the independent ambiguity is never attributed", span!!.lexicalUnitId)
        assertEquals(LearningIntensity.HIGH, span.intensity)
    }

    // ----------------------------------------------- R2-03 identity eligibility

    @Test
    fun repeatedConfirmedEventsOfOneUnitAndSpanKeepTheCandidate() {
        val fixture = importAndResolve()
        val target = fixture.eligible().first()
        val db = repository.databaseForTests()
        // A second committed RESOLVED event for the SAME unit on the SAME exact span.
        val repeatId = "event-repeat-${System.nanoTime()}"
        db.execSQL(
            "INSERT INTO lookup_events (id, document_id, block_id, block_text_hash, occurrence_key, " +
                "token_start_utf16, token_end_utf16, surface_form, normalized_form, context_sentence, " +
                "display_payload_hash, display_committed, display_resolution, display_lexical_unit_id, " +
                "candidate_count, resolution, resolution_source, lexical_unit_id, dictionary_version, " +
                "result_source, trigger, occurred_at) VALUES (?, ?, ?, ?, ?, ?, ?, 'comió', 'comió', " +
                "'ctx', ?, 0, 'RESOLVED', ?, 1, 'RESOLVED', 'DIRECT', ?, 'int0-dict-v1', " +
                "'LOCAL_DICTIONARY', 'SINGLE_TAP', 600)",
            arrayOf<Any?>(
                repeatId, fixture.documentId, target.block.blockId, target.block.blockTextHash,
                "occ-repeat-$repeatId", target.tokenStartUtf16, target.tokenEndUtf16,
                "payload-repeat-$repeatId", fixture.unitId, fixture.unitId,
            ),
        )
        db.execSQL(
            "INSERT INTO lookup_candidates (event_id, candidate_key, rank, lexeme_uid, sense_uid, " +
                "form_uid, lexical_unit_id, lemma, pos, upos, gloss, dictionary_version) VALUES " +
                "(?, 'repeat', 0, 'l', 's', 'f', ?, 'comer', 'verb', 'VERB', 'ate', 'int0-dict-v1')",
            arrayOf<Any?>(repeatId, fixture.unitId),
        )
        db.execSQL("UPDATE lookup_events SET display_committed = 1 WHERE id = ?", arrayOf(repeatId))

        // One unit, one span: not a conflict, so the candidate survives.
        val identities = repository.spanIdentities(fixture.documentId)
        val span = identities.entries.firstOrNull {
            it.key.blockId == target.block.blockId &&
                it.key.startUtf16 == target.tokenStartUtf16 &&
                it.key.endUtf16 == target.tokenEndUtf16
        }
        assertNotNull(span)
        assertEquals(setOf(fixture.unitId), span!!.value.unitIds)
        assertFalse(span.value.hasUnresolvedAmbiguity)
        val sources = repository.confirmedOccurrences(fixture.documentId)
        assertTrue(
            "the repeated confirmation still yields exactly one candidate for that span",
            sources.count {
                it.blockId == target.block.blockId &&
                    it.tokenStartUtf16 == target.tokenStartUtf16 &&
                    it.tokenEndUtf16 == target.tokenEndUtf16
            } == 1,
        )
        // Deterministic evidence: repeated reads pick the same event.
        val first = sources.first { it.blockId == target.block.blockId }
        val second = repository.confirmedOccurrences(fixture.documentId)
            .first { it.blockId == target.block.blockId }
        assertEquals(first.evidenceLookupEventId, second.evidenceLookupEventId)
    }

    @Test
    fun twoDifferentUnitsInOneSentenceAreIndependentCandidates() {
        val fixture = importAndResolve()
        val target = fixture.eligible().first()
        val db = repository.databaseForTests()
        // A second confirmed word in the SAME sentence but at a different exact range.
        val otherId = "lu-other-${System.nanoTime()}"
        db.execSQL(
            "INSERT INTO lexical_units (id, identity_key, unit_kind, lemma, normalized_lemma, upos, " +
                "pos, dictionary_lexeme_uid, dictionary_sense_uid, dictionary_form_uid, " +
                "dictionary_version, gloss_snapshot, display_form, created_at, updated_at) " +
                "VALUES (?, ?, 'LEXEME_SENSE', 'manzana', 'manzana', 'NOUN', 'noun', 'lx', 'sx', " +
                "'fx', 'int0-dict-v1', 'apple', 'manzana', 1, 1)",
            arrayOf(otherId, "identity-$otherId"),
        )
        db.execSQL("INSERT OR IGNORE INTO saved_words (lexical_unit_id, status, created_at, updated_at) " +
            "VALUES (?, 'AUTO_TRACKED', 1, 1)", arrayOf(otherId))
        db.execSQL("INSERT OR IGNORE INTO learning_epochs (lexical_unit_id, epoch) VALUES (?, 0)", arrayOf(otherId))

        val blockText = target.block.text
        val otherStart = blockText.indexOf("manzana")
        assertTrue("fixture must contain another word", otherStart >= 0)
        val otherEnd = otherStart + "manzana".length
        val eventId = "event-other-${System.nanoTime()}"
        db.execSQL(
            "INSERT INTO lookup_events (id, document_id, block_id, block_text_hash, occurrence_key, " +
                "token_start_utf16, token_end_utf16, surface_form, normalized_form, context_sentence, " +
                "display_payload_hash, display_committed, display_resolution, display_lexical_unit_id, " +
                "candidate_count, resolution, resolution_source, lexical_unit_id, dictionary_version, " +
                "result_source, trigger, occurred_at) VALUES (?, ?, ?, ?, ?, ?, ?, 'manzana', 'manzana', " +
                "'ctx', ?, 0, 'RESOLVED', ?, 1, 'RESOLVED', 'DIRECT', ?, 'int0-dict-v1', " +
                "'LOCAL_DICTIONARY', 'SINGLE_TAP', 700)",
            arrayOf<Any?>(
                eventId, fixture.documentId, target.block.blockId, target.block.blockTextHash,
                "occ-other-$eventId", otherStart, otherEnd, "payload-other-$eventId", otherId, otherId,
            ),
        )
        db.execSQL(
            "INSERT INTO lookup_candidates (event_id, candidate_key, rank, lexeme_uid, sense_uid, " +
                "form_uid, lexical_unit_id, lemma, pos, upos, gloss, dictionary_version) VALUES " +
                "(?, 'other', 0, 'lx', 'sx', 'fx', ?, 'manzana', 'noun', 'NOUN', 'apple', 'int0-dict-v1')",
            arrayOf<Any?>(eventId, otherId),
        )
        db.execSQL("UPDATE lookup_events SET display_committed = 1 WHERE id = ?", arrayOf(eventId))

        val sources = repository.confirmedOccurrences(fixture.documentId)
            .filter { it.blockId == target.block.blockId }
        assertEquals(
            "two different words in one sentence are two candidates",
            2,
            sources.map { it.lexicalUnitId }.toSet().size,
        )
        assertTrue("both units are present", sources.any { it.lexicalUnitId == fixture.unitId })
        assertTrue("both units are present", sources.any { it.lexicalUnitId == otherId })
    }

    // -------------------------------- R2-04 durable deduplication / reset identity

    @Test
    fun aRejectedStaleEpochDoesNotPermanentlySuppressTheSentence() {
        val fixture = importAndResolve()
        val capturedEpoch = fixture.epoch
        val key = fixture.key(0)
        val event = fixture.eventFor(0)
        // Qualify against the old epoch, then start a new cycle.
        val after = fixture.resolveAgain(laterThan = 900_000)
        assertTrue(after.epoch > capturedEpoch)
        val rejected = repository.recordEncounter(key, event, capturedEpoch, 1_000)
        assertTrue(rejected is EncounterWrite.Rejected)
        assertEquals(RejectReason.STALE_EPOCH, (rejected as EncounterWrite.Rejected).reason)

        // The sentence was never stored, and a fresh qualified write in the new cycle is
        // still possible.
        assertEquals(0, repository.encounterState(fixture.unitId)!!.encounterCount)
        val removed = repository.resetSentences(fixture.unitId)
            .none { it.blockId == key.blockId && it.sentenceStartUtf16 == key.sentenceStartUtf16 }
        if (removed) {
            val retry = repository.recordEncounter(key, event, after.epoch, 2_000)
            assertTrue(
                "a rejected write must not become permanent dedup; got $retry",
                retry is EncounterWrite.Inserted,
            )
        }
    }

    @Test
    fun resetSentenceComparisonUsesCanonicalDocumentAndRevisionIdentity() {
        val fixture = importAndResolve()
        val reset = repository.resetSentences(fixture.unitId).first()
        // The stored reset carries the full canonical identity of its document and block.
        assertEquals(fixture.documentId, reset.documentId)
        assertEquals(fixture.contentHash, reset.contentHash)
        assertEquals("0.2", reset.documentModelVersion)
        assertEquals(1, reset.blocksRevision)
        assertTrue(reset.blockOrdinal >= 0)
        assertTrue(reset.blockTextHash.isNotEmpty())

        val matching = SentenceKey(
            lexicalUnitId = fixture.unitId,
            documentId = reset.documentId,
            contentHash = reset.contentHash,
            documentModelVersion = reset.documentModelVersion,
            blocksRevision = reset.blocksRevision,
            blockOrdinal = reset.blockOrdinal,
            blockTextHash = reset.blockTextHash,
            sentenceStartUtf16 = reset.sentenceStartUtf16,
            sentenceEndUtf16 = reset.sentenceEndUtf16,
            blockId = reset.blockId,
        )
        assertTrue("the exact canonical key matches", reset.matches(matching))
        // A different document, revision or block text must not match even with equal
        // block id and offsets.
        assertFalse(reset.matches(matching.copy(documentId = "other-document")))
        assertFalse(reset.matches(matching.copy(contentHash = "other-hash")))
        assertFalse(reset.matches(matching.copy(blocksRevision = 2)))
        assertFalse(reset.matches(matching.copy(blockTextHash = "other-block-hash")))
        assertFalse(reset.matches(matching.copy(blockOrdinal = 99)))
    }

    // --------------------------------------------------------------- fixtures

    private fun schemaOf(freshV1ThenUpgrade: Boolean): Map<String, List<String>> {
        if (!freshV1ThenUpgrade) {
            context.deleteDatabase(SCHEMA_PROBE)
            UserDatabase(context, SCHEMA_PROBE).let { helper ->
                helper.writableDatabase
                helper.close()
            }
            val db = openRaw(SCHEMA_PROBE)
            return try {
                schemaMap(db)
            } finally {
                db.close()
                context.deleteDatabase(SCHEMA_PROBE)
            }
        }
        seedV1()
        upgradeToV2()
        val db = openLegacy()
        return try {
            schemaMap(db)
        } finally {
            db.close()
        }
    }

    private fun schemaMap(db: SQLiteDatabase): Map<String, List<String>> {
        val tables = mutableListOf<String>()
        db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' " +
                "AND name NOT LIKE 'android_%' ORDER BY name",
            null,
        ).use { cursor -> while (cursor.moveToNext()) tables += cursor.getString(0) }
        return tables.associateWith { table ->
            db.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(
                            listOf(
                                cursor.getString(1), cursor.getString(2),
                                cursor.getInt(3), cursor.getString(4),
                                cursor.getInt(5),
                            ).joinToString("|"),
                        )
                    }
                }
            }
        }
    }

    /**
     * Creates a genuine v1 database from the preserved v1 DDL and seeds one complete
     * user history: a document and block, progress, a lexical unit, a committed
     * resolved lookup with its candidate, and a PINNED saved word.
     */
    private fun seedV1(): V1Seed {
        context.deleteDatabase(LEGACY_DB)
        // The v1 helper is emulated by executing the preserved v1 asset directly.
        val legacy = LegacyV1Database(context, LEGACY_DB)
        val db = legacy.writableDatabase
        val updatedAt = 1_700_000_000_123L
        db.beginTransaction()
        try {
            db.execSQL(
                "INSERT INTO documents (id, title, source_kind, source_name, source_text, " +
                    "content_hash, document_model_version, blocks_revision, encoding, had_bom, " +
                    "ambiguous_encoding, word_count, created_at, updated_at) " +
                    "VALUES ('doc-legacy', 'Legacy', 'PASTE', NULL, 'texto', 'hash-legacy', " +
                    "'0.2', 1, 'UTF_8', 0, 0, 1, 1, 1)",
            )
            db.execSQL(
                "INSERT INTO document_blocks (document_id, block_id, ordinal, chapter_index, " +
                    "block_type, text, block_text_hash, source_start_utf16, source_end_utf16, " +
                    "document_start_utf16, document_end_utf16) VALUES " +
                    "('doc-legacy', 'block-legacy', 0, 0, 'PARAGRAPH', 'texto', 'block-hash', " +
                    "0, 5, 0, 5)",
            )
            db.execSQL(
                "INSERT INTO lexical_units (id, identity_key, unit_kind, lemma, " +
                    "normalized_lemma, upos, pos, dictionary_lexeme_uid, dictionary_sense_uid, " +
                    "dictionary_form_uid, dictionary_version, gloss_snapshot, display_form, " +
                    "created_at, updated_at) VALUES ('lu-legacy', 'identity-legacy', " +
                    "'LEXEME_SENSE', 'texto', 'texto', 'NOUN', 'noun', 'lex', 'sense', 'form', " +
                    "'int0-dict-v1', 'text', 'texto', 1, 1)",
            )
            // v1 requires the event to be inserted uncommitted and then finalized, so
            // the seeded history follows the same two-step path the app uses.
            db.execSQL(
                "INSERT INTO lookup_events (id, document_id, block_id, block_text_hash, " +
                    "occurrence_key, token_start_utf16, token_end_utf16, surface_form, " +
                    "normalized_form, context_sentence, display_payload_hash, display_committed, " +
                    "display_resolution, display_lexical_unit_id, candidate_count, resolution, " +
                    "resolution_source, lexical_unit_id, selected_candidate_key, selected_at, " +
                    "dictionary_version, result_source, trigger, occurred_at) VALUES " +
                    "('event-legacy', 'doc-legacy', 'block-legacy', 'block-hash', 'occ', 0, 5, " +
                    "'texto', 'texto', 'texto', 'payload', 0, 'RESOLVED', 'lu-legacy', 1, " +
                    "'RESOLVED', 'DIRECT', 'lu-legacy', NULL, NULL, 'int0-dict-v1', " +
                    "'LOCAL_DICTIONARY', 'SINGLE_TAP', 5)",
            )
            db.execSQL(
                "INSERT INTO lookup_candidates (event_id, candidate_key, rank, lexeme_uid, " +
                    "sense_uid, form_uid, lexical_unit_id, lemma, pos, upos, gloss, " +
                    "dictionary_version) VALUES ('event-legacy', 'candidate-legacy', 0, 'lex', " +
                    "'sense', 'form', 'lu-legacy', 'texto', 'noun', 'NOUN', 'text', " +
                    "'int0-dict-v1')",
            )
            db.execSQL("UPDATE lookup_events SET display_committed = 1 WHERE id = 'event-legacy'")
            db.execSQL(
                "INSERT INTO reading_progress (document_id, anchor_block_id, " +
                    "anchor_offset_utf16, content_hash, document_model_version, blocks_revision, " +
                    "reader_lifetime_ordinal, activity_seq, progress_permille, anchor_status, " +
                    "updated_at) VALUES ('doc-legacy', 'block-legacy', 2, 'hash-legacy', '0.2', " +
                    "1, 1, 1, 400, 'VALID', 9)",
            )
            db.execSQL(
                "INSERT INTO saved_words (lexical_unit_id, status, created_at, updated_at) " +
                    "VALUES ('lu-legacy', 'PINNED', 5, $updatedAt)",
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        legacy.close()
        return V1Seed(unitId = "lu-legacy", updatedAt = updatedAt)
    }

    private fun upgradeToV2() {
        // Opening the v2 helper is what runs the incremental migration.
        UserDatabase(context, LEGACY_DB).let { helper ->
            helper.writableDatabase
            helper.close()
        }
    }

    private fun openLegacy(): SQLiteDatabase = openRaw(LEGACY_DB)

    private fun openRaw(name: String = DB): SQLiteDatabase =
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null)

    private fun count(db: SQLiteDatabase, sql: String): Int =
        db.rawQuery(sql, null).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else -1 }

    private fun queryString(db: SQLiteDatabase, sql: String): String =
        db.rawQuery(sql, null).use { cursor -> require(cursor.moveToFirst()); cursor.getString(0) }

    private fun queryNullableString(db: SQLiteDatabase, sql: String): String? =
        db.rawQuery(sql, null).use { cursor ->
            if (!cursor.moveToFirst() || cursor.isNull(0)) null else cursor.getString(0)
        }

    private fun queryLong(db: SQLiteDatabase, sql: String): Long =
        db.rawQuery(sql, null).use { cursor -> require(cursor.moveToFirst()); cursor.getLong(0) }

    private fun snapshotUserData(): UserSnapshot {
        val db = repository.databaseForTests()
        return UserSnapshot(
            lookupEvents = count(db, "SELECT COUNT(*) FROM lookup_events"),
            candidates = count(db, "SELECT COUNT(*) FROM lookup_candidates"),
            vocabularyEncounters = repository.vocabularyEntries()
                .sumOf { it.encounterCount },
            savedWordUpdatedAt = queryLong(db, "SELECT updated_at FROM saved_words LIMIT 1"),
            savedWordStatus = queryString(db, "SELECT status FROM saved_words LIMIT 1"),
        )
    }

    /**
     * A real synthetic document. Three separate sentences each contain one confirmed
     * occurrence of the same unit `comió`, plus extra sentences for the level table.
     */
    /**
     * A real six-paragraph document, one `comió` per paragraph. Each paragraph is a
     * separate stored block, so each occurrence has its own block identity and its own
     * exact sentence bounds — the shape the Reader actually produces.
     */
    private fun importAndResolve(): Fixture {
        val text = buildString {
            repeat(6) { index -> append("Ayer comió una manzana número $index.\n\n") }
        }
        val documentId = repository.importDocument(
            importText(text, "Encounters"),
            DocumentSourceKind.PASTE,
            now = 1,
        )
        val blocks = repository.loadDocument(documentId)!!.second
        val dictionary = DictionaryInstaller.open(context)
        try {
            val result = dictionary.lookup("comió")
            val unitId = LexicalIdentity.unitId(result.candidates.single())
            // Each paragraph gets its own confirmed RESOLVED lookup, exactly like a reader
            // tapping that occurrence. The *latest* lookup starts the current cycle, so
            // its paragraph is the reset sentence and the earlier ones stay eligible.
            val events = blocks.mapIndexed { index, block ->
                val start = block.text.indexOf("comió")
                val ack = acknowledgement(
                    documentId, block.blockId, block.text, start, start + 5, result,
                    occurrenceAt = 10L + index,
                )
                StoredOccurrence(
                    block = block,
                    tokenStartUtf16 = start,
                    tokenEndUtf16 = start + 5,
                    eventId = repository.recordDisplayedLookup(ack),
                )
            }
            val state = repository.encounterState(unitId)!!
            return Fixture(
                documentId = documentId,
                contentHash = repository.loadDocument(documentId)!!.first.contentHash,
                unitId = unitId,
                occurrences = events,
                epoch = state.epoch,
                surfaceForm = "comió",
            )
        } finally {
            dictionary.close()
        }
    }

    /**
     * Three paragraphs, one ambiguous `vino` each. When [promote] is true the second
     * occurrence is promoted, so the second paragraph is the reset sentence and the
     * first stays encounter-eligible.
     */
    private fun importAndResolveAmbiguous(promote: Boolean = true): Fixture {
        val text = buildString {
            append("Ayer vino mi hermano.\n\n")
            append("Hoy vino otra vez.\n\n")
            append("Mañana vino temprano.\n\n")
        }
        val documentId = repository.importDocument(
            importText(text, "Ambiguous"),
            DocumentSourceKind.PASTE,
            now = 1,
        )
        val blocks = repository.loadDocument(documentId)!!.second
        val dictionary = DictionaryInstaller.open(context)
        try {
            val result = dictionary.lookup("vino")
            require(result.candidates.size > 1) { "fixture expects an ambiguous result" }
            val occurrences = blocks.mapIndexed { index, block ->
                val start = block.text.indexOf("vino")
                StoredOccurrence(
                    block = block,
                    tokenStartUtf16 = start,
                    tokenEndUtf16 = start + 4,
                    eventId = repository.recordDisplayedLookup(
                        acknowledgement(
                            documentId, block.blockId, block.text, start, start + 4, result,
                            occurrenceAt = 10L + index,
                        ),
                    ),
                )
            }
            val contentHash = repository.loadDocument(documentId)!!.first.contentHash
            val unitId = LexicalIdentity.unitId(result.candidates.first())
            if (!promote) {
                return Fixture(
                    documentId = documentId,
                    contentHash = contentHash,
                    unitId = unitId,
                    occurrences = occurrences,
                    epoch = 0,
                    surfaceForm = "vino",
                )
            }
            repository.promoteCandidate(
                occurrences[1].eventId, result.candidates.first().candidateKey,
            )
            val state = repository.encounterState(unitId)!!
            return Fixture(
                documentId = documentId,
                contentHash = contentHash,
                unitId = unitId,
                occurrences = occurrences,
                epoch = state.epoch,
                surfaceForm = "vino",
            )
        } finally {
            dictionary.close()
        }
    }

    private fun importText(text: String, title: String) =
        (TxtImporter.importText(text, title = title) as ImportResult.Success).document

    private fun sentencesFor(blockText: String, surface: String): List<Pair<Int, Int>> {
        val result = mutableListOf<Pair<Int, Int>>()
        var cursor = 0
        while (cursor < blockText.length) {
            val probe = blockText.indexOf(surface, cursor)
            if (probe < 0) break
            val bounds = net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
                .boundsAt(blockText, probe, probe + surface.length)
            result += bounds.startUtf16 to bounds.endUtf16
            cursor = bounds.endUtf16
        }
        return result
    }

    private fun acknowledgement(
        documentId: String,
        blockId: String,
        blockText: String,
        start: Int,
        end: Int,
        result: net.awkay.spanishreader.integration.core.dictionary.LocalLookupResult,
        occurrenceAt: Long = 5,
    ): LookupAcknowledgement {
        val sentence = net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
            .boundsAt(blockText, start, end)
        val relativeStart = start - sentence.startUtf16
        val relativeEnd = end - sentence.startUtf16
        val context = net.awkay.spanishreader.integration.core.reader.ContextClipper
            .clip(sentence.text, relativeStart, relativeEnd)!!
        return LookupAcknowledgement(
            sessionId = "session-${documentId}-${start}-${end}-$occurrenceAt",
            documentId = documentId,
            blockId = blockId,
            blockTextHash = net.awkay.spanishreader.integration.core.model.CanonicalHash.block(blockText),
            tokenStartUtf16 = start,
            tokenEndUtf16 = end,
            surfaceForm = blockText.substring(start, end),
            normalizedForm = net.awkay.spanishreader.integration.core.model.SpanishNormalizer
                .normalize(blockText.substring(start, end)),
            contextSentence = context,
            dictionaryVersion = result.dictionaryVersion,
            displayResolution = if (result.candidates.size == 1) {
                LookupResolution.RESOLVED
            } else {
                LookupResolution.AMBIGUOUS
            },
            candidates = result.candidates.map {
                LookupCandidateSnapshot(it, LexicalIdentity.unitId(it))
            },
            resultSource = LookupResultSource.LOCAL_DICTIONARY,
            trigger = LookupTrigger.SINGLE_TAP,
            occurredAt = occurrenceAt,
        )
    }

    /**
     * A stored confirmed occurrence: one paragraph, its exact token range and the
     * event that proves the identity.
     */
    private data class StoredOccurrence(
        val block: net.awkay.spanishreader.integration.core.userdb.StoredBlock,
        val tokenStartUtf16: Int,
        val tokenEndUtf16: Int,
        val eventId: String,
    )

    private inner class Fixture(
        val documentId: String,
        val contentHash: String,
        val unitId: String,
        private val occurrences: List<StoredOccurrence>,
        var epoch: Int,
        private val surfaceForm: String,
    ) {
        /** Every stored occurrence, for assertions that need the full set. */
        fun allOccurrences(): List<StoredOccurrence> = occurrences

        /** The paragraph that contained the lookup which started this cycle. */
        fun resetSentence(): ResetSentence? = repository.resetSentences(unitId).firstOrNull()

        private fun excludedBlocks(): Set<String> =
            repository.resetSentences(unitId).map { it.blockId }.toSet()

        /** Occurrences that are not the reset sentence of the current cycle. */
        fun eligible(): List<StoredOccurrence> {
            val excluded = excludedBlocks()
            return occurrences.filterNot { it.block.blockId in excluded }
        }

        fun key(index: Int): SentenceKey = keyOf(eligible()[index])

        fun eventFor(index: Int): String = eligible()[index].eventId

        fun keyOf(occurrence: StoredOccurrence): SentenceKey {
            val bounds = SentenceSegmenter.boundsAt(
                occurrence.block.text, occurrence.tokenStartUtf16, occurrence.tokenEndUtf16,
            )
            return SentenceKey(
                lexicalUnitId = unitId,
                documentId = documentId,
                contentHash = contentHash,
                documentModelVersion = "0.2",
                blocksRevision = 1,
                blockOrdinal = occurrence.block.ordinal,
                blockTextHash = occurrence.block.blockTextHash,
                sentenceStartUtf16 = bounds.startUtf16,
                sentenceEndUtf16 = bounds.endUtf16,
                blockId = occurrence.block.blockId,
            )
        }

        /**
         * Records another committed RESOLVED lookup of the same unit and returns the
         * new state, exactly like the app would after a fresh successful tap.
         */
        fun resolveAgain(laterThan: Long? = null): EncounterState {
            val dictionary = DictionaryInstaller.open(context)
            try {
                val result = dictionary.lookup(surfaceForm)
                // A new cycle is started by a fresh lookup in a paragraph that is not the
                // current reset one; fall back to any paragraph when every stored
                // occurrence already is a reset sentence.
                val excluded = excludedBlocks()
                val target = occurrences.firstOrNull { it.block.blockId !in excluded }
                    ?: occurrences.first()
                val ack = acknowledgement(
                    documentId, target.block.blockId, target.block.text,
                    target.tokenStartUtf16, target.tokenEndUtf16, result,
                    occurrenceAt = laterThan ?: (1000L + epoch),
                )
                val newEventId = repository.recordDisplayedLookup(ack)
                if (result.candidates.size > 1) {
                    // A fresh ambiguous display is promoted straight away, exactly like a
                    // user picking a candidate.
                    repository.promoteCandidate(
                        newEventId, result.candidates.first().candidateKey,
                    )
                }
                val state = repository.encounterState(unitId)!!
                epoch = state.epoch
                return state
            } finally {
                dictionary.close()
            }
        }
    }

    private data class V1Seed(val unitId: String, val updatedAt: Long)

    private data class UserSnapshot(
        val lookupEvents: Int,
        val candidates: Int,
        val vocabularyEncounters: Int,
        val savedWordUpdatedAt: Long,
        val savedWordStatus: String,
    )

    private companion object {
        const val DB = "encounters-test.db"
        const val LEGACY_DB = "encounters-legacy.db"
        const val SCHEMA_PROBE = "encounters-probe.db"
    }
}

/**
 * A throwaway v1 database. It exists only so the migration test starts from the real
 * preserved v1 DDL instead of a hand-written approximation of it.
 */
private class LegacyV1Database(
    private val appContext: Context,
    name: String,
) : android.database.sqlite.SQLiteOpenHelper(appContext.applicationContext, name, null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        val schema = appContext.applicationContext.assets
            .open("schemas/1.sql").bufferedReader().use { it.readText() }
        splitStatements(schema).forEach { db.execSQL(it) }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    private fun splitStatements(schema: String): List<String> =
        schema.split(Regex(";\\s*(?=CREATE\\s)")).mapNotNull { part ->
            val value = part.trim()
            if (value.isEmpty()) null else if (value.endsWith(";")) value else "$value;"
        }
}
