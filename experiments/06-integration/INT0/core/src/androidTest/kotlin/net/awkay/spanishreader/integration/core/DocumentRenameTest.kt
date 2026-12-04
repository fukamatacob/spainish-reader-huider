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
        val blocks = repository.loadDocument(id)!!.second
        val first = blocks[0]
        val second = blocks[1]
        repository.saveProgress(id, first.blockId, 4, lifetimeOrdinal = 3, activitySeq = 7, now = 2_000)

        val dictionary = DictionaryInstaller.open(context)
        val (comioResult, manzanaResult) = try {
            dictionary.lookup("comió") to dictionary.lookup("manzana")
        } finally {
            dictionary.close()
        }

        fun acknowledge(session: String, blockId: String, blockText: String, surface: String, result: net.awkay.spanishreader.integration.core.dictionary.LocalLookupResult, at: Long): String {
            val start = blockText.indexOf(surface)
            require(start >= 0) { "block must contain $surface" }
            val sentence = SentenceSegmenter.boundsAt(blockText, start, start + surface.length)
            repository.recordDisplayedLookup(
                LookupAcknowledgement(
                    sessionId = session,
                    documentId = id,
                    blockId = blockId,
                    blockTextHash = net.awkay.spanishreader.integration.core.model.CanonicalHash.block(blockText),
                    tokenStartUtf16 = start,
                    tokenEndUtf16 = start + surface.length,
                    surfaceForm = surface,
                    normalizedForm = net.awkay.spanishreader.integration.core.model.SpanishNormalizer.normalize(surface),
                    contextSentence = sentence.text,
                    dictionaryVersion = result.dictionaryVersion,
                    displayResolution = LookupResolution.RESOLVED,
                    candidates = result.candidates.map {
                        LookupCandidateSnapshot(it, LexicalIdentity.unitId(it))
                    },
                    resultSource = LookupResultSource.LOCAL_DICTIONARY,
                    trigger = LookupTrigger.SINGLE_TAP,
                    occurredAt = at,
                ),
            )
            return session
        }

        // A pinned unit proves the status row is untouched.
        val pinnedUnit = LexicalIdentity.unitId(comioResult.candidates.single())
        acknowledge("rename-comio-$id", first.blockId, first.text, "comió", comioResult, 10)
        repository.setWordPinned(pinnedUnit, true)

        // A second unit with a real, durable encounter. "manzana" appears in both
        // paragraphs, so the lookups in the second paragraph reset the cycle and leave
        // the first paragraph's occurrence eligible for an encounter.
        val manzanaUnit = LexicalIdentity.unitId(manzanaResult.candidates.single())
        acknowledge("rename-manzana-1-$id", first.blockId, first.text, "manzana", manzanaResult, 20)
        acknowledge("rename-manzana-2-$id", second.blockId, second.text, "manzana", manzanaResult, 30)
        return pinnedUnit
    }

    /**
     * Records one real encounter for the second paragraph's "manzana" occurrence.
     *
     * The lookups already ran, so this only qualifies the span that remains eligible
     * after the cycle reset.
     */
    private fun recordRealEncounter(id: String) {
        val blocks = repository.loadDocument(id)!!.second
        val document = repository.loadDocument(id)!!.first
        val unit = repository.confirmedOccurrences(id)
            .first { it.lexicalUnitId != null && blocks.any { b -> b.blockId == it.blockId } }
            .lexicalUnitId!!
        // Use the occurrence in the paragraph that is not the current reset sentence.
        val resetBlocks = repository.resetSentences(unit).map { it.blockId }.toSet()
        val occurrence = repository.confirmedOccurrences(id)
            .first { it.lexicalUnitId == unit && it.blockId !in resetBlocks }
        val block = blocks.first { it.blockId == occurrence.blockId }
        val bounds = SentenceSegmenter.boundsAt(block.text, occurrence.tokenStartUtf16, occurrence.tokenEndUtf16)
        val epoch = repository.encounterState(unit)?.epoch ?: 0
        val write = repository.recordEncounter(
            net.awkay.spanishreader.integration.core.learning.SentenceKey(
                lexicalUnitId = unit,
                documentId = id,
                contentHash = document.contentHash,
                documentModelVersion = document.documentModelVersion,
                blocksRevision = document.blocksRevision,
                blockOrdinal = block.ordinal,
                blockTextHash = block.blockTextHash,
                sentenceStartUtf16 = bounds.startUtf16,
                sentenceEndUtf16 = bounds.endUtf16,
                blockId = block.blockId,
            ),
            occurrence.evidenceLookupEventId,
            epoch,
        )
        require(write is net.awkay.spanishreader.integration.core.learning.EncounterWrite.Inserted) {
            "fixture must produce a durable encounter, got $write"
        }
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
        val pinnedUnit = seedUserState(id)
        recordRealEncounter(id)

        // This test is only meaningful if a durable encounter actually exists.
        assertTrue(
            "the fixture must contain a real saved encounter",
            count("learning_encounters") > 0,
        )
        val encounterUnit = database.readableDatabase.rawQuery(
            "SELECT lexical_unit_id FROM learning_encounters LIMIT 1", null,
        ).use { it.moveToFirst(); it.getString(0) }

        fun encounterRow(): String = database.readableDatabase.rawQuery(
            "SELECT lexical_unit_id, sentence_key, evidence_lookup_event_id, epoch, recorded_at " +
                "FROM learning_encounters ORDER BY lexical_unit_id, sentence_key",
            null,
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add((0 until c.columnCount).joinToString("|") { c.getString(it) ?: "<null>" })
                }
            }.joinToString(";")
        }
        fun epochRow(unit: String): String? = database.readableDatabase.rawQuery(
            "SELECT epoch, reset_event_id, reset_block_id FROM learning_epochs WHERE lexical_unit_id = ?",
            arrayOf(unit),
        ).use { c ->
            if (!c.moveToFirst()) null
            else (0 until c.columnCount).joinToString("|") { c.getString(it) ?: "<null>" }
        }
        fun lookupRow(): String = database.readableDatabase.rawQuery(
            "SELECT id, resolution, display_committed, lexical_unit_id, surface_form FROM lookup_events " +
                "WHERE document_id = ? ORDER BY id",
            arrayOf(id),
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add((0 until c.columnCount).joinToString("|") { c.getString(it) ?: "<null>" })
                }
            }.joinToString(";")
        }

        val encounterBefore = encounterRow()
        val encounterEpochBefore = epochRow(encounterUnit)
        val pinnedEpochBefore = epochRow(pinnedUnit)
        val lookupBefore = lookupRow()
        val statusBefore = repository.savedWordStatus(encounterUnit) to repository.savedWordStatus(pinnedUnit)
        val sourceBefore = database.readableDatabase.rawQuery(
            "SELECT source_text, source_name, source_kind FROM documents WHERE id = ?", arrayOf(id),
        ).use { c -> c.moveToFirst(); (0 until c.columnCount).joinToString("|") { c.getString(it) ?: "<null>" } }
        val blocksBefore = database.readableDatabase.rawQuery(
            "SELECT block_id, text, block_text_hash, document_start_utf16 FROM document_blocks " +
                "WHERE document_id = ? ORDER BY ordinal",
            arrayOf(id),
        ).use { c -> buildList { while (c.moveToNext()) add("${c.getString(0)}|${c.getString(1)}|${c.getString(2)}|${c.getInt(3)}") } }
        val progressBefore = repository.loadProgress(id)

        assertEquals(UserRepository.RenameResult.Renamed, repository.renameDocument(id, "Otro título"))

        // The saved encounter itself, its epoch, the lookups that evidence it, both
        // learning statuses and the source text must be byte-identical.
        assertEquals("the saved encounter must be unchanged", encounterBefore, encounterRow())
        assertEquals("the encounter epoch must be unchanged", encounterEpochBefore, epochRow(encounterUnit))
        assertEquals("the pinned unit's epoch must be unchanged", pinnedEpochBefore, epochRow(pinnedUnit))
        assertEquals("lookup history must be unchanged", lookupBefore, lookupRow())
        assertEquals(
            "learning statuses must be unchanged",
            statusBefore,
            repository.savedWordStatus(encounterUnit) to repository.savedWordStatus(pinnedUnit),
        )
        assertEquals(
            "stored source text, name and kind must be unchanged",
            sourceBefore,
            database.readableDatabase.rawQuery(
                "SELECT source_text, source_name, source_kind FROM documents WHERE id = ?", arrayOf(id),
            ).use { c -> c.moveToFirst(); (0 until c.columnCount).joinToString("|") { c.getString(it) ?: "<null>" } },
        )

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


    /**
     * R01: forbidden characters are rejected on the raw value, not trimmed away first.
     *
     * An outer newline, tab or carriage return must be an invalid title rather than a
     * silently cleaned one, and the two Unicode line/paragraph separators are rejected
     * even though they are not ISO control characters.
     */
    @Test
    fun outerControlCharactersAreRejectedNotTrimmed() {
        val id = importSample("Válido")
        database.writableDatabase.execSQL("UPDATE documents SET updated_at = 4242 WHERE id = ?", arrayOf(id))
        val before = documentRow(id)

        val rejected = listOf(
            "\nTítulo",
            "Título\n",
            "\tTítulo",
            "Título\t",
            "\rTítulo",
            "Título\r",
            "Título\u2028continuación",
            "Título\u2029continuación",
            "A\u0000B",
            "A\u0007B",
        )
        rejected.forEach { candidate ->
            val result = repository.renameDocument(id, candidate)
            assertTrue(
                "'${candidate.replace("\n", "\\n").replace("\t", "\\t")}' must be rejected, was $result",
                result is UserRepository.RenameResult.Invalid,
            )
        }
        assertEquals("rejected titles must not change the row", before, documentRow(id))

        // Ordinary surrounding spaces are still allowed and trimmed.
        assertEquals(UserRepository.RenameResult.Renamed, repository.renameDocument(id, "  Con espacios  "))
        assertEquals("Con espacios", documentRow(id)["title"])
    }

    /**
     * R02: concurrent renames are serialized by one transaction and never report a
     * missing document for a row that exists.
     *
     * A lost compare-and-set used to be converted to `NotFound`, which is wrong: the row
     * exists. Two real writers race here, so every outcome must be a coherent success.
     */
    @Test
    fun concurrentRenamesNeverReportMissing() {
        val id = importSample("Original")
        val barrier = java.util.concurrent.CyclicBarrier(2)
        val results = java.util.concurrent.ConcurrentLinkedQueue<UserRepository.RenameResult>()

        val threads = listOf("Escritor A", "Escritor B").map { title ->
            Thread {
                barrier.await()
                repeat(5) {
                    results += repository.renameDocument(id, title)
                }
            }.apply { start() }
        }
        threads.forEach { it.join() }

        assertEquals("both writers must have produced results", 10, results.size)
        val outcomes = results.groupingBy { it::class.simpleName }.eachCount()
        assertTrue(
            "a concurrent rename must never report a missing document, got $outcomes",
            results.none { it is UserRepository.RenameResult.NotFound },
        )
        assertTrue(
            "a concurrent rename must never reject a valid title, got $outcomes",
            results.none { it is UserRepository.RenameResult.Invalid },
        )
        // The row is still the same document, with one of the two titles.
        val current = documentRow(id)
        assertTrue("the document must still exist", current.isNotEmpty())
        assertTrue(
            "the stored title must be one of the two written values",
            current["title"] in setOf("Escritor A", "Escritor B"),
        )
        assertEquals("no row may be created or lost", 1, count("documents"))
        assertTrue("at least one writer must have changed the title", outcomes["Renamed"] != null)
    }

    /** Two sequential renames still behave: a repeat is a no-op, a new value applies. */
    @Test
    fun sequentialRenamesAreCoherent() {
        val id = importSample("Original")
        val other = importSample("Otro", text = "Texto distinto.")

        assertEquals(UserRepository.RenameResult.Renamed, repository.renameDocument(id, "Primero"))
        assertEquals(UserRepository.RenameResult.Unchanged, repository.renameDocument(id, "Primero"))
        assertEquals(UserRepository.RenameResult.Renamed, repository.renameDocument(id, "Segundo"))

        assertEquals("Segundo", documentRow(id)["title"])
        assertEquals("Otro", documentRow(other)["title"])
        assertEquals("no row may be created or lost", 2, count("documents"))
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
        const val TEXT = "Ayer comió una manzana.\n\nEl perro miraba la manzana."
    }
}
