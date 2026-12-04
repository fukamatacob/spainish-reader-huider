package net.awkay.spanishreader.integration.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import net.awkay.spanishreader.integration.core.dictionary.DictionaryInstaller
import net.awkay.spanishreader.integration.core.dictionary.LexicalIdentity
import net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.LookupAcknowledgement
import net.awkay.spanishreader.integration.core.userdb.LookupCandidateSnapshot
import net.awkay.spanishreader.integration.core.userdb.LookupResolution
import net.awkay.spanishreader.integration.core.userdb.LookupResultSource
import net.awkay.spanishreader.integration.core.userdb.LookupTrigger
import net.awkay.spanishreader.integration.core.userdb.UserDatabase
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Rename contract for one active document.
 *
 * The point of these tests is that a rename is metadata-only: content identity, source
 * metadata, blocks, reading progress and learning/history rows must be identical before
 * and after, and only `title` and `updated_at` may move.
 */
@RunWith(AndroidJUnit4::class)
class DocumentRenameTest {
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
        repository.close()
        context.deleteDatabase(DB)
    }

    private fun importSample(title: String, text: String = TEXT): String {
        val document = (TxtImporter.importText(text, "sample.txt", title) as ImportResult.Success).document
        return repository.importDocument(document, DocumentSourceKind.PASTE, now = 1_000)
    }

    /** Seeds progress, a committed lookup and a qualified encounter for [id]. */
    private fun seedUserState(id: String): String {
        val block = repository.loadDocument(id)!!.second.first()
        repository.saveProgress(id, block.blockId, 4, lifetimeOrdinal = 3, activitySeq = 7, now = 2_000)

        val dictionary = DictionaryInstaller.open(context)
        val result = try {
            dictionary.lookup("comió")
        } finally {
            dictionary.close()
        }
        val start = block.text.indexOf("comió")
        val sentence = SentenceSegmenter.boundsAt(block.text, start, start + "comió".length)
        repository.recordDisplayedLookup(
            LookupAcknowledgement(
                sessionId = "rename-$id",
                documentId = id,
                blockId = block.blockId,
                blockTextHash = net.awkay.spanishreader.integration.core.model.CanonicalHash.block(block.text),
                tokenStartUtf16 = start,
                tokenEndUtf16 = start + "comió".length,
                surfaceForm = "comió",
                normalizedForm = net.awkay.spanishreader.integration.core.model.SpanishNormalizer.normalize("comió"),
                contextSentence = sentence.text,
                dictionaryVersion = result.dictionaryVersion,
                displayResolution = LookupResolution.RESOLVED,
                candidates = result.candidates.map {
                    LookupCandidateSnapshot(it, LexicalIdentity.unitId(it))
                },
                resultSource = LookupResultSource.LOCAL_DICTIONARY,
                trigger = LookupTrigger.SINGLE_TAP,
                occurredAt = 10,
            ),
        )
        val unit = LexicalIdentity.unitId(result.candidates.single())
        repository.setWordPinned(unit, true)
        return unit
    }

    private fun documentRow(id: String): Map<String, String?> =
        database.readableDatabase.rawQuery(
            "SELECT title, source_kind, source_name, content_hash, document_model_version, " +
                "blocks_revision, encoding, had_bom, ambiguous_encoding, word_count, " +
                "created_at, updated_at, last_opened_at, deleted_at " +
                "FROM documents WHERE id = ?",
            arrayOf(id),
        ).use { c ->
            if (!c.moveToFirst()) emptyMap() else (0 until c.columnCount).associate {
                c.getColumnName(it) to (if (c.isNull(it)) null else c.getString(it))
            }
        }

    private fun count(table: String, where: String = "1=1", args: Array<String> = emptyArray()): Int =
        database.readableDatabase.rawQuery("SELECT COUNT(*) FROM $table WHERE $where", args).use {
            it.moveToFirst(); it.getInt(0)
        }

    @Test
    fun renameChangesOnlyTheTitleAndUpdatedAt() {
        val id = importSample("Título original")
        seedUserState(id)
        val before = documentRow(id)
        // Make a timestamp change unambiguous even on a fast device.
        database.writableDatabase.execSQL(
            "UPDATE documents SET updated_at = 500 WHERE id = ?", arrayOf(id),
        )
        val beforeWithOldTimestamp = documentRow(id)

        assertEquals(UserRepository.RenameResult.Renamed, repository.renameDocument(id, "Título nuevo"))
        val after = documentRow(id)

        assertEquals("Título nuevo", after["title"])
        assertNotEquals(beforeWithOldTimestamp["updated_at"], after["updated_at"])
        assertTrue("updated_at must move forward", after["updated_at"]!!.toLong() > 500L)

        // Everything that is not title/updated_at must be byte-identical.
        val stableColumns = listOf(
            "source_kind", "source_name", "content_hash", "document_model_version",
            "blocks_revision", "encoding", "had_bom", "ambiguous_encoding", "word_count",
            "created_at", "last_opened_at", "deleted_at",
        )
        stableColumns.forEach { column ->
            assertEquals("$column must not change", before[column], after[column])
        }
        assertTrue("the row must still exist", before.isNotEmpty())
    }

    @Test
    fun blocksProgressHistoryAndLearningRowsAreUntouched() {
        val id = importSample("Título original")
        seedUserState(id)

        fun snapshot() = mapOf(
            "blocks" to count("document_blocks", "document_id = ?", arrayOf(id)),
            "progress" to count("reading_progress", "document_id = ?", arrayOf(id)),
            "lookups" to count("lookup_events", "document_id = ?", arrayOf(id)),
            "candidates" to count("lookup_candidates"),
            "saved" to count("saved_words"),
            "epochs" to count("learning_epochs"),
            "encounters" to count("learning_encounters"),
        )
        val blocksBefore = database.readableDatabase.rawQuery(
            "SELECT block_id, text, block_text_hash, document_start_utf16 FROM document_blocks " +
                "WHERE document_id = ? ORDER BY ordinal",
            arrayOf(id),
        ).use { c -> buildList { while (c.moveToNext()) add("${c.getString(0)}|${c.getString(1)}|${c.getString(2)}|${c.getInt(3)}") } }
        val progressBefore = repository.loadProgress(id)
        val before = snapshot()

        assertEquals(UserRepository.RenameResult.Renamed, repository.renameDocument(id, "Otro título"))

        assertEquals("no row group may gain or lose rows", before, snapshot())
        val blocksAfter = database.readableDatabase.rawQuery(
            "SELECT block_id, text, block_text_hash, document_start_utf16 FROM document_blocks " +
                "WHERE document_id = ? ORDER BY ordinal",
            arrayOf(id),
        ).use { c -> buildList { while (c.moveToNext()) add("${c.getString(0)}|${c.getString(1)}|${c.getString(2)}|${c.getInt(3)}") } }
        assertEquals("block ids, text, hashes and offsets must be identical", blocksBefore, blocksAfter)
        assertEquals("reading progress must be identical", progressBefore, repository.loadProgress(id))
    }

    @Test
    fun newTitleIsVisibleThroughTheExistingHistoryAndVocabularyJoins() {
        val id = importSample("Original")
        val unit = seedUserState(id)

        assertEquals(UserRepository.RenameResult.Renamed, repository.renameDocument(id, "Renombrado"))

        // Both joins read documents.title, so the new name appears without any copy.
        assertEquals("Renombrado", repository.history().first { it.documentId == id }.documentTitle)
        val detail = repository.vocabularyDetail(unit)
        assertNotNull(detail)
        assertTrue(
            "the vocabulary context must show the new title",
            detail!!.contexts.any { it.documentTitle == "Renombrado" },
        )
    }

    @Test
    fun duplicateContentImportStillReturnsTheOriginalIdAfterRename() {
        val id = importSample("Original")
        assertEquals(UserRepository.RenameResult.Renamed, repository.renameDocument(id, "Renombrado"))

        // The same content again must dedupe to the original row, not a renamed copy.
        val again = importSample("Diferente")
        assertEquals("content identity must exclude the title", id, again)
        assertEquals("Renombrado", repository.loadDocument(id)!!.first.title)
        assertEquals("no second document may exist", 1, count("documents"))
    }

    @Test
    fun documentsWithTheSameTitleAreIndependentlyTargetable() {
        val first = importSample("Mismo título", text = "Primer texto.")
        val second = importSample("Mismo título", text = "Segundo texto.")
        assertNotEquals(first, second)

        assertEquals(UserRepository.RenameResult.Renamed, repository.renameDocument(second, "Sólo el segundo"))
        assertEquals("Mismo título", repository.loadDocument(first)!!.first.title)
        assertEquals("Sólo el segundo", repository.loadDocument(second)!!.first.title)
    }

    @Test
    fun identicalTitleIsANoOpWithoutATimestampChange() {
        val id = importSample("Igual")
        database.writableDatabase.execSQL("UPDATE documents SET updated_at = 12345 WHERE id = ?", arrayOf(id))

        assertEquals(UserRepository.RenameResult.Unchanged, repository.renameDocument(id, "Igual"))
        assertEquals(12345L, documentRow(id)["updated_at"]!!.toLong())

        // Outer whitespace does not make it a different title.
        assertEquals(UserRepository.RenameResult.Unchanged, repository.renameDocument(id, "  Igual  "))
        assertEquals(12345L, documentRow(id)["updated_at"]!!.toLong())
        assertEquals("Igual", documentRow(id)["title"])
    }

    @Test
    fun invalidTitlesAreRejectedWithoutAnyWrite() {
        val id = importSample("Válido")
        database.writableDatabase.execSQL("UPDATE documents SET updated_at = 777 WHERE id = ?", arrayOf(id))
        val before = documentRow(id)

        val invalid = listOf("   ", "", "Con\nsalto", "Con\rsalto", "Nul\u0000aqui", "Tab\u0009aqui")
        invalid.forEach { candidate ->
            val result = repository.renameDocument(id, candidate)
            assertTrue("'$candidate' must be rejected, was $result", result is UserRepository.RenameResult.Invalid)
        }
        assertEquals("no invalid attempt may change the row", before, documentRow(id))
    }

    @Test
    fun missingAndDeletedDocumentsAreExplicitFailuresWithoutWrites() {
        assertEquals(UserRepository.RenameResult.NotFound, repository.renameDocument("no-such-id", "Algo"))
        assertEquals("a missing id must not insert", 0, count("documents"))

        val id = importSample("Original")
        val other = importSample("Otro", text = "Texto distinto.")
        database.writableDatabase.execSQL(
            "UPDATE documents SET deleted_at = 1000 WHERE id = ?", arrayOf(id),
        )
        assertEquals(UserRepository.RenameResult.NotFound, repository.renameDocument(id, "No debe aplicarse"))
        assertEquals("Original", documentRow(id)["title"])
        assertEquals("Otro", documentRow(other)["title"])
    }

    @Test
    fun outerWhitespaceIsTrimmedAndInteriorTitleIsPreserved() {
        val id = importSample("Original")

        assertEquals(UserRepository.RenameResult.Renamed, repository.renameDocument(id, "  Título  con   espacios  "))
        assertEquals("Título  con   espacios", documentRow(id)["title"])

        // Accents and case are not normalized away.
        assertEquals(UserRepository.RenameResult.Renamed, repository.renameDocument(id, "CANCIÓN"))
        assertEquals("CANCIÓN", documentRow(id)["title"])
    }

    @Test
    fun aLongValidTitleIsAccepted() {
        val id = importSample("Original")
        val long = "T".repeat(300)
        assertEquals(UserRepository.RenameResult.Renamed, repository.renameDocument(id, long))
        assertEquals(long, documentRow(id)["title"])
    }

    @Test
    fun renamedTitleSurvivesRepositoryReopen() {
        val id = importSample("Original")
        assertEquals(UserRepository.RenameResult.Renamed, repository.renameDocument(id, "Persistente"))

        repository.close()
        database = UserDatabase(context, DB)
        repository = UserRepository(context, database)

        assertEquals("Persistente", repository.loadDocument(id)!!.first.title)
    }

    private companion object {
        const val DB = "document-rename.db"
        const val TEXT = "Ayer comió una manzana. El perro dormía cerca."
    }
}
