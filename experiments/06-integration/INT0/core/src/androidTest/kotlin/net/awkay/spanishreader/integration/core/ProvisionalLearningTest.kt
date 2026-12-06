package net.awkay.spanishreader.integration.core

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import net.awkay.spanishreader.integration.core.language.contract.DetectedUnitKind
import net.awkay.spanishreader.integration.core.language.contract.LexicalDisposition
import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupRequest
import net.awkay.spanishreader.integration.core.language.contract.LexicalProvenance
import net.awkay.spanishreader.integration.core.language.contract.LexicalRequestKind
import net.awkay.spanishreader.integration.core.language.contract.LexicalRole
import net.awkay.spanishreader.integration.core.language.contract.LexicalSpan
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.HistoryCandidateRole
import net.awkay.spanishreader.integration.core.userdb.HistoryDisplay
import net.awkay.spanishreader.integration.core.userdb.HistoryDisplayPart
import net.awkay.spanishreader.integration.core.userdb.HistoryPartSelection
import net.awkay.spanishreader.integration.core.userdb.ImportAdmission
import net.awkay.spanishreader.integration.core.userdb.LearningUnitRef
import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus
import net.awkay.spanishreader.integration.core.userdb.UserDatabase
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.integration.core.userdb.VocabularyContextLookup
import net.awkay.spanishreader.integration.core.userdb.VocabularyContextRequest
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProvisionalLearningTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "provisional-learning-test.db"
    private lateinit var db: UserDatabase
    private lateinit var repo: UserRepository

    @Before fun setUp() {
        context.deleteDatabase(name)
        reopen()
    }

    @After fun tearDown() {
        repo.close()
        context.deleteDatabase(name)
    }

    private fun reopen() {
        db = UserDatabase(context, name)
        repo = UserRepository(context, db)
    }

    @Test fun occurrenceStatusAndSnapshotsStayIndependentAcrossRestart() {
        val sample = sample()
        val tap = sample.first
        val word = row(tap, "bench")
        val phrase = row(tap, "wooden bench", "banco de madera")
        val id = admit("first", tap, word, 10)
        assertEquals(id, admit("first", tap, word, 10))
        assertEquals(1, repo.vocabularyEntries().single().encounterCount)
        assertEquals(1, repo.highlights(tap.documentId).size)
        assertEquals(SavedWordStatus.KNOWN, repo.setUnitKnown(id, true, 20))
        assertTrue(repo.highlights(tap.documentId).isEmpty())
        assertEquals(SavedWordStatus.KNOWN, repo.setUnitPinned(id, false, 25))
        assertEquals(20L, value("SELECT updated_at FROM provisional_learning_status"))
        assertEquals(id, admit("first", tap, word, 10))
        assertTrue(repo.highlights(tap.documentId).isEmpty())
        assertEquals(id, admit("first", tap, word.copy(slot = 1, role = HistoryCandidateRole.ALTERNATIVE,
            gloss = "sitting place"), 26))
        assertTrue(repo.highlights(tap.documentId).isEmpty())
        assertEquals(1, repo.vocabularyEntries().single().encounterCount)
        assertEquals(id, admit("second", tap, word.copy(gloss = "seat"), 30))
        assertEquals(SavedWordStatus.KNOWN, repo.learningStatus(id))
        assertEquals(listOf(tap.tokenHint!!.startUtf16), repo.highlights(tap.documentId).map { it.tokenStartUtf16 })

        val mwe = admit("third", tap, phrase, 31)
        val repeated = admit("fourth", sample.second, row(sample.second, "bench"), 32)
        assertEquals(3, setOf(id, mwe, repeated).size)
        assertEquals(SavedWordStatus.PINNED, repo.setUnitPinned(id, true, 33))
        assertEquals(SavedWordStatus.KNOWN, repo.setUnitKnown(mwe, true, 34))
        assertEquals(2, repo.highlights(tap.documentId).size)
        assertEquals(0L, value("SELECT COUNT(*) FROM learning_epochs"))
        assertEquals(0L, value("SELECT COUNT(*) FROM learning_encounters"))
        assertEquals(0L, value("SELECT COUNT(*) FROM saved_words"))
        assertTrue(repo.confirmedOccurrences(tap.documentId).isEmpty())

        repo.close()
        reopen()
        val detail = requireNotNull(repo.vocabularyDetail(id.id))
        assertEquals(2, detail.entry.encounterCount)
        assertEquals("seat", detail.entry.gloss)
        assertNull(detail.entry.lemma)
        assertEquals(SavedWordStatus.PINNED, detail.entry.status)
        assertEquals(listOf("seat", "sitting place", "bench"), detail.contextualEvidence.map { it.gloss })
        assertEquals(1, detail.totalContextCount)
        assertEquals(4, repo.history().size)
    }

    @Test fun exactContextRetainsSnapshotsThroughDeletionAndRestoration() {
        val sample = sample()
        val tap = sample.second
        val unit = admit("saved", tap, row(tap, "bench", "banco de madera"), 10)
        repo.setUnitPinned(unit, true, 11)
        fun request(): VocabularyContextRequest {
            val group = requireNotNull(repo.vocabularyDetail(unit.id)).distinctContexts.single()
            return VocabularyContextRequest(unit.id, group.representative.eventId, requireNotNull(group.identity),
                unit, group.representative.snapshotKey)
        }
        val original = request()
        val found = (repo.lookupVocabularyContext(original) as VocabularyContextLookup.Found).occurrence
        assertEquals(tap.tokenHint!!.startUtf16, found.tokenStartUtf16)
        assertEquals("banco de madera", found.surfaceForm)
        assertTrue(repo.lookupVocabularyContext(original.copy(identity = original.identity.copy(blockTextHash = "mismatch")))
            is VocabularyContextLookup.Unavailable)
        assertTrue(repo.lookupVocabularyContext(original.copy(snapshotKey = "other")) is VocabularyContextLookup.Unavailable)
        assertNull(repo.loadProgress(tap.documentId))
        repo.deleteDocument(tap.documentId)
        assertFalse(requireNotNull(repo.vocabularyDetail(unit.id)).contexts.single().sourceAvailable)
        assertTrue(repo.lookupVocabularyContext(original) is VocabularyContextLookup.Unavailable)
        assertEquals(SavedWordStatus.PINNED, repo.learningStatus(unit))
        val duplicate = repo.admitImport(sample.document, DocumentSourceKind.PASTE) as ImportAdmission.Duplicate
        assertEquals(tap.documentId, repo.confirmImportDuplicate(duplicate, false, restorationDocument = sample.document))
        assertEquals(found, (repo.lookupVocabularyContext(request()) as VocabularyContextLookup.Found).occurrence)
        assertEquals(1, repo.history().size)
        assertNull(repo.loadProgress(tap.documentId))
    }

    @Test fun populatedV5BackfillsAndRestoresAtomicallyOnMigrationFailure() {
        val tap = sample().first
        val shown = row(tap, "bench")
        val id = admit("a", tap, shown, 10)
        assertEquals(id, admit("b", tap, shown.copy(gloss = "seat"), 30))
        val oldHistory = repo.history()
        val v6Schema = schema(db.readableDatabase)
        db.writableDatabase.execSQL("DROP TABLE provisional_learning_status")
        db.writableDatabase.execSQL("DROP INDEX lookup_display_provisional_recency")
        db.writableDatabase.execSQL("CREATE INDEX lookup_display_provisional_recency ON lookup_display_snapshots(root_id)")
        db.writableDatabase.version = 5
        repo.close()
        UserDatabase(context, name).use { failing ->
            assertThrows(SQLiteException::class.java) { failing.writableDatabase }
        }
        SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use { v5 ->
            assertEquals(5, v5.version)
            assertFalse(schema(v5).any { it.contains("CREATE TABLE provisional_learning_status") })
            v5.execSQL("DROP INDEX lookup_display_provisional_recency")
        }
        reopen()
        assertEquals(6, db.writableDatabase.version)
        assertEquals(v6Schema, schema(db.readableDatabase))
        assertEquals(oldHistory, repo.history())
        assertEquals(id, repo.vocabularyEntries().single().unit)
        assertEquals(SavedWordStatus.AUTO_TRACKED, repo.learningStatus(id))
        assertEquals(10L, value("SELECT created_at FROM provisional_learning_status"))

        db.writableDatabase.execSQL("""
            CREATE TRIGGER reject_status BEFORE INSERT ON provisional_learning_status
            BEGIN SELECT RAISE(ABORT, 'fixture write failure'); END
        """.trimIndent())
        assertThrows(SQLiteConstraintException::class.java) {
            admit("failed", tap, row(tap, "wooden bench", "banco de madera"), 50)
        }
        assertEquals(oldHistory, repo.history())
        assertEquals(1L, value("SELECT COUNT(*) FROM contextual_provisional_units"))
    }

    private data class Sample(
        val document: net.awkay.spanishreader.poc05a.document.Document,
        val first: LexicalLookupRequest,
        val second: LexicalLookupRequest,
    )

    private fun sample(): Sample {
        val text = "😀 Hay un banco de madera y un banco de madera."
        val imported = (TxtImporter.importText(text, "fixture.txt") as ImportResult.Success).document
        val id = repo.importDocument(imported, DocumentSourceKind.PASTE, now = 1)
        val (document, blocks) = requireNotNull(repo.loadDocument(id))
        val block = blocks.single()
        fun request(start: Int) = LexicalLookupRequest(id, document.contentHash, document.documentModelVersion,
            document.blocksRevision, block.blockId, block.blockTextHash, block.text, block.text, 0,
            "es", "en", LexicalRequestKind.LEXICAL_TAP, start, LexicalSpan(start, start + 5, "banco"))
        return Sample(imported, request(block.text.indexOf("banco")), request(block.text.lastIndexOf("banco")))
    }

    private fun row(tap: LexicalLookupRequest, gloss: String, surface: String = "banco"): HistoryDisplay {
        val start = requireNotNull(tap.tokenHint).startUtf16
        val provenance = LexicalProvenance(LexicalRole.CONTEXTUAL_TRANSLATION, "fixture", "1")
        return HistoryDisplay(HistoryDisplayPart.CONTEXTUAL, 0, HistoryCandidateRole.PRIMARY,
            HistoryPartSelection.PRIMARY_DESIGNATED, LexicalDisposition.Selected,
            listOf(LexicalSpan(start, start + surface.length, surface)), gloss, provenance, provenance,
            null, if (surface == "banco") DetectedUnitKind.WORD else DetectedUnitKind.MULTIWORD, surface)
    }

    private fun admit(focus: String, request: LexicalLookupRequest, row: HistoryDisplay, whenMs: Long) =
        requireNotNull(repo.recordHistoryDisplay(focus, request, row, whenMs))

    private fun value(sql: String): Long = db.readableDatabase.rawQuery(sql, null)
        .use { assertTrue(it.moveToFirst()); it.getLong(0) }

    private fun schema(database: SQLiteDatabase): List<String> = database.rawQuery(
        """SELECT sql FROM sqlite_master WHERE name IN
            ('provisional_learning_status', 'lookup_display_provisional_recency') ORDER BY name""", null,
    ).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }
}
