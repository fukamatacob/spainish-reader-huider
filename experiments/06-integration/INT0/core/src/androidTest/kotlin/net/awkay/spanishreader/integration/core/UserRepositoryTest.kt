package net.awkay.spanishreader.integration.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.dictionary.DictionaryInstaller
import net.awkay.spanishreader.integration.core.dictionary.LexicalIdentity
import net.awkay.spanishreader.integration.core.reader.ContextClipper
import net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.LookupAcknowledgement
import net.awkay.spanishreader.integration.core.userdb.LookupCandidateSnapshot
import net.awkay.spanishreader.integration.core.userdb.LookupResolution
import net.awkay.spanishreader.integration.core.userdb.LookupResultSource
import net.awkay.spanishreader.integration.core.userdb.LookupTrigger
import net.awkay.spanishreader.integration.core.userdb.ProgressRestore
import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus
import net.awkay.spanishreader.integration.core.userdb.UserDatabase
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UserRepositoryTest {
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

    @Test
    fun importedDocumentSurvivesRepositoryReopen() {
        val id = importSample()
        repository.close()
        database = UserDatabase(context, DB)
        repository = UserRepository(context, database)
        val library = repository.listLibrary()
        assertEquals(1, library.size)
        assertEquals(id, library.single().document.id)
        assertEquals("El niño comió una manzana en el mercado.", library.single().document.title)
    }

    @Test
    fun identicalImportOpensExistingDocument() {
        val first = importSample()
        val second = importSample()
        assertEquals(first, second)
        assertEquals(1, repository.listLibrary().size)
    }

    @Test
    fun progressRestoresAndNewLifetimeCanSaveAfterRelaunch() {
        val id = importSample()
        val document = repository.loadDocument(id)!!
        val block = document.second.first()
        repository.saveProgress(id, block.blockId, 3, 1, 1)
        val restored = repository.restoreProgress(id) as ProgressRestore.Valid
        assertEquals(3, restored.progress.anchorOffsetUtf16)
        val nextLifetime = repository.beginReaderLifetime(id)
        assertTrue(nextLifetime > restored.progress.readerLifetimeOrdinal)
        repository.saveProgress(id, block.blockId, 5, nextLifetime, 1)
        assertEquals(5, repository.loadProgress(id)!!.anchorOffsetUtf16)
    }

    @Test
    fun successfulLocalLookupIsRecordedOncePerSession() {
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("comió")
        assertEquals(1, result.candidates.size)
        val block = repository.loadDocument(id)!!.second.first()
        val tokenStart = block.text.indexOf("comió")
        val ack = acknowledgement(
            id, block.blockId, block.text, tokenStart, tokenStart + 5,
            "comió", "comió", result,
        )
        val eventId = repository.recordDisplayedLookup(ack)
        assertEquals(eventId, repository.recordDisplayedLookup(ack))
        assertEquals(1, repository.history().size)
        assertEquals("comió", repository.history().single().surfaceForm)
        assertEquals(LookupResolution.RESOLVED, repository.history().single().resolution)
        assertEquals(1, count("SELECT COUNT(*) FROM saved_words WHERE status='AUTO_TRACKED'"))
        assertEquals(1, repository.highlights(id).size)
        assertEquals(tokenStart, repository.highlights(id).single().tokenStartUtf16)
        dictionary.close()
    }

    @Test
    fun pinAndKnownTransitionsFollowTheSpecTableAndAreIdempotent() {
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("comió")
        assertEquals(1, result.candidates.size)
        val block = repository.loadDocument(id)!!.second.first()
        val start = block.text.indexOf("comió")
        repository.recordDisplayedLookup(
            acknowledgement(id, block.blockId, block.text, start, start + 5, "comió", "comió", result),
        )
        val unitId = LexicalIdentity.unitId(result.candidates.single())
        assertEquals(SavedWordStatus.AUTO_TRACKED, repository.savedWordStatus(unitId))

        // AUTO_TRACKED -> PINNED, and the same target again is idempotent.
        assertEquals(SavedWordStatus.PINNED, repository.setWordPinned(unitId, true))
        assertEquals(SavedWordStatus.PINNED, repository.setWordPinned(unitId, true))
        // PINNED -> AUTO_TRACKED.
        assertEquals(SavedWordStatus.AUTO_TRACKED, repository.setWordPinned(unitId, false))
        // AUTO_TRACKED -> KNOWN, idempotent.
        assertEquals(SavedWordStatus.KNOWN, repository.setWordKnown(unitId, true))
        assertEquals(SavedWordStatus.KNOWN, repository.setWordKnown(unitId, true))
        // KNOWN -> AUTO_TRACKED.
        assertEquals(SavedWordStatus.AUTO_TRACKED, repository.setWordKnown(unitId, false))
        assertEquals(SavedWordStatus.AUTO_TRACKED, repository.setWordKnown(unitId, false))

        // A pin does not silently clear an explicit learned mark.
        repository.setWordKnown(unitId, true)
        assertEquals(SavedWordStatus.KNOWN, repository.setWordPinned(unitId, true))
        // Marking learned from pinned drops the pin.
        repository.setWordKnown(unitId, false)
        repository.setWordPinned(unitId, true)
        assertEquals(SavedWordStatus.KNOWN, repository.setWordKnown(unitId, true))
        dictionary.close()
    }

    @Test
    fun statusWriteKeepsRowHistoryContextsProgressAndSurvivesReopen() {
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("comió")
        val block = repository.loadDocument(id)!!.second.first()
        val start = block.text.indexOf("comió")
        repository.recordDisplayedLookup(
            acknowledgement(id, block.blockId, block.text, start, start + 5, "comió", "comió", result),
        )
        val unitId = LexicalIdentity.unitId(result.candidates.single())
        val eventsBefore = count("SELECT COUNT(*) FROM lookup_events")
        val contextsBefore = repository.vocabularyDetail(unitId)!!.totalContextCount
        val progressBefore = count("SELECT COUNT(*) FROM reading_progress")
        val createdBefore = database.readableDatabase.rawQuery(
            "SELECT created_at FROM saved_words WHERE lexical_unit_id = ?", arrayOf(unitId),
        ).use { it.moveToFirst(); it.getLong(0) }

        repository.setWordPinned(unitId, true)
        repository.setWordKnown(unitId, true)

        // No history is created and the saved row itself is not replaced.
        assertEquals(eventsBefore, count("SELECT COUNT(*) FROM lookup_events"))
        assertEquals(1, count("SELECT COUNT(*) FROM saved_words WHERE lexical_unit_id = '$unitId'"))
        assertEquals(createdBefore, database.readableDatabase.rawQuery(
            "SELECT created_at FROM saved_words WHERE lexical_unit_id = ?", arrayOf(unitId),
        ).use { it.moveToFirst(); it.getLong(0) })
        assertEquals(contextsBefore, repository.vocabularyDetail(unitId)!!.totalContextCount)
        assertEquals(progressBefore, count("SELECT COUNT(*) FROM reading_progress"))

        repository.close()
        database = UserDatabase(context, DB)
        repository = UserRepository(context, database)
        assertEquals(SavedWordStatus.KNOWN, repository.savedWordStatus(unitId))
        assertEquals(1, repository.vocabularyDetail(unitId)!!.totalContextCount)
        dictionary.close()
    }

    @Test
    fun statusWriteRejectsUnknownUnitId() {
        assertThrows(IllegalArgumentException::class.java) {
            repository.setWordPinned("lu-unknown-not-saved", true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            repository.setWordKnown("lu-unknown-not-saved", true)
        }
        assertEquals(null, repository.savedWordStatus("lu-unknown-not-saved"))
        assertEquals(0, count("SELECT COUNT(*) FROM saved_words"))
    }

    @Test
    fun knownMarkAffectsOnlyTheConfirmedUnitNotTheSharedSurface() {
        // "vino" is ambiguous between wine and to come; promote one candidate so one
        // unit is confirmed while the other value never becomes saved.
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("vino")
        assertEquals(2, result.candidates.size)
        val block = repository.loadDocument(id)!!.second.first()
        val start = block.text.indexOf("vino")
        val eventId = repository.recordDisplayedLookup(
            acknowledgement(id, block.blockId, block.text, start, start + 4, "vino", "vino", result),
        )
        val chosen = result.candidates.first()
        repository.promoteCandidate(eventId, chosen.candidateKey)
        val unitId = LexicalIdentity.unitId(chosen)
        val otherId = LexicalIdentity.unitId(result.candidates[1])
        assertTrue(unitId != otherId)

        assertEquals(1, repository.highlights(id).size)
        repository.setWordKnown(unitId, true)
        // The confirmed occurrence of the learned unit loses its marking.
        assertEquals(0, repository.highlights(id).size)
        // The other value was never saved and never gained a status.
        assertEquals(null, repository.savedWordStatus(otherId))
        // Unmarking restores the automatic marking.
        repository.setWordKnown(unitId, false)
        assertEquals(1, repository.highlights(id).size)
        dictionary.close()
    }

    @Test
    fun knownMarkSurvivesANewLookupAndTheNewLookupRestoresItsOwnMarking() {
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("comió")
        val block = repository.loadDocument(id)!!.second.first()
        val first = block.text.indexOf("comió")
        val eventId = repository.recordDisplayedLookup(
            acknowledgement(id, block.blockId, block.text, first, first + 5, "comió", "comió", result),
        )
        val unitId = LexicalIdentity.unitId(result.candidates.single())
        repository.setWordKnown(unitId, true)
        assertEquals(0, repository.highlights(id).size)

        // A second committed lookup of the same unit is a new confirmed occurrence:
        // the explicit KNOWN status is not cleared, and the fresh occurrence is
        // marked again because it is a new, separately confirmed event.
        val secondStart = block.text.indexOf("mercado")
        val secondResult = dictionary.lookup("mercado")
        repository.recordDisplayedLookup(
            acknowledgement(id, block.blockId, block.text, secondStart, secondStart + 7,
                "mercado", "mercado", secondResult),
        )
        assertEquals(SavedWordStatus.KNOWN, repository.savedWordStatus(unitId))
        assertTrue(eventId.isNotBlank())
        dictionary.close()
    }

    @Test
    fun ambiguousLookupCanBePromotedWithoutReplacingDisplaySnapshot() {
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("vino")
        assertEquals(2, result.candidates.size)
        val block = repository.loadDocument(id)!!.second.first()
        val tokenStart = block.text.indexOf("vino")
        val ack = acknowledgement(
            id, block.blockId, block.text, tokenStart, tokenStart + 4,
            "vino", "vino", result,
        )
        val eventId = repository.recordDisplayedLookup(ack)
        assertEquals(LookupResolution.AMBIGUOUS, repository.history().single().resolution)
        assertEquals(1, repository.highlights(id).size)
        assertEquals(0, count("SELECT COUNT(*) FROM saved_words"))
        repository.promoteCandidate(eventId, result.candidates.first().candidateKey)
        assertEquals(LookupResolution.RESOLVED, repository.history().single().resolution)
        assertEquals(1, count("SELECT COUNT(*) FROM saved_words"))
        assertEquals(1, repository.highlights(id).size)
        dictionary.close()
    }

    @Test
    fun ambiguousCommittedLookupCreatesHighlightWithoutSavedWord() {
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("vino")
        assertEquals(2, result.candidates.size)
        val block = repository.loadDocument(id)!!.second.first()
        val start = block.text.indexOf("vino")
        val ack = acknowledgement(
            id, block.blockId, block.text, start, start + 4,
            "vino", "vino", result,
        )
        repository.recordDisplayedLookup(ack)
        assertEquals(LookupResolution.AMBIGUOUS, repository.history().single().resolution)
        val highlight = repository.highlights(id).single()
        assertEquals(block.blockId, highlight.blockId)
        assertEquals(start, highlight.tokenStartUtf16)
        assertEquals(start + 4, highlight.tokenEndUtf16)
        assertEquals(0, count("SELECT COUNT(*) FROM saved_words"))
        dictionary.close()
    }

    @Test
    fun repeatedLookupOfSameOccurrenceHasOneHighlight() {
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("vino")
        val block = repository.loadDocument(id)!!.second.first()
        val start = block.text.indexOf("vino")
        val ack = acknowledgement(
            id, block.blockId, block.text, start, start + 4,
            "vino", "vino", result,
        )
        repository.recordDisplayedLookup(ack)
        repository.recordDisplayedLookup(ack.copy(sessionId = "session-repeat", occurredAt = 3000))
        assertEquals(2, repository.history().size)
        assertEquals(1, repository.highlights(id).size)
        dictionary.close()
    }

    @Test
    fun highlightIsScopedToDocumentAndOccurrence() {
        val text = "vino ayer. vino hoy."
        val document = (TxtImporter.importText(text, "repeat.txt") as ImportResult.Success).document
        val id = repository.importDocument(document, DocumentSourceKind.PASTE, now = 1000)
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("vino")
        val block = repository.loadDocument(id)!!.second.single()
        val first = block.text.indexOf("vino")
        val ack = acknowledgement(
            id, block.blockId, block.text, first, first + 4,
            "vino", "vino", result,
        )
        repository.recordDisplayedLookup(ack)
        val highlight = repository.highlights(id).single()
        assertEquals(first, highlight.tokenStartUtf16)
        assertEquals(first + 4, highlight.tokenEndUtf16)
        assertEquals(1, repository.highlights(id).size)

        val otherId = repository.importDocument(
            (TxtImporter.importText("El vino llegó.", "other.txt") as ImportResult.Success).document,
            DocumentSourceKind.PASTE,
            now = 2000,
        )
        assertEquals(0, repository.highlights(otherId).size)
        dictionary.close()
    }

    @Test
    fun ambiguousHighlightSurvivesRepositoryReopen() {
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("vino")
        val block = repository.loadDocument(id)!!.second.first()
        val start = block.text.indexOf("vino")
        val ack = acknowledgement(
            id, block.blockId, block.text, start, start + 4,
            "vino", "vino", result,
        )
        repository.recordDisplayedLookup(ack)
        repository.close()
        database = UserDatabase(context, DB)
        repository = UserRepository(context, database)
        val restored = repository.highlights(id).single()
        assertEquals(start, restored.tokenStartUtf16)
        assertEquals(LookupResolution.AMBIGUOUS, repository.history().single().resolution)
        dictionary.close()
    }

    @Test
    fun missingDictionaryWordCreatesNoHistory() {
        val dictionary = DictionaryInstaller.open(context)
        assertEquals(0, dictionary.lookup("guagua").candidates.size)
        assertEquals(0, repository.history().size)
        dictionary.close()
    }

    @Test
    fun concurrentRetriesOfOneSessionWriteOneCommittedRow() {
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("comió")
        val block = repository.loadDocument(id)!!.second.first()
        val start = block.text.indexOf("comió")
        val ack = acknowledgement(
            id, block.blockId, block.text, start, start + 5,
            "comió", "comió", result,
        )
        runBlocking {
            coroutineScope {
                (1..4).map {
                    async(Dispatchers.IO) { repository.recordDisplayedLookup(ack) }
                }.awaitAll()
            }
        }
        assertEquals(1, repository.history().size)
        assertEquals(1, count("SELECT COUNT(*) FROM lookup_events"))
        dictionary.close()
    }

    @Test
    fun retryWithChangedTimestampIsRejectedEvenWhenDisplayHashMatches() {
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("comió")
        val block = repository.loadDocument(id)!!.second.first()
        val start = block.text.indexOf("comió")
        val ack = acknowledgement(
            id, block.blockId, block.text, start, start + 5,
            "comió", "comió", result,
        )
        repository.recordDisplayedLookup(ack)
        assertThrows(IllegalArgumentException::class.java) {
            repository.recordDisplayedLookup(ack.copy(occurredAt = ack.occurredAt + 1))
        }
        assertEquals(1, repository.history().size)
        dictionary.close()
    }

    @Test
    fun repeatedPromotionIsIdempotentButDifferentCandidateIsRejected() {
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("vino")
        val block = repository.loadDocument(id)!!.second.first()
        val start = block.text.indexOf("vino")
        val ack = acknowledgement(
            id, block.blockId, block.text, start, start + 4,
            "vino", "vino", result,
        )
        val eventId = repository.recordDisplayedLookup(ack)
        val first = result.candidates.first()
        repository.promoteCandidate(eventId, first.candidateKey)
        repository.promoteCandidate(eventId, first.candidateKey)
        assertThrows(IllegalArgumentException::class.java) {
            repository.promoteCandidate(eventId, result.candidates[1].candidateKey)
        }
        assertEquals(LookupResolution.RESOLVED, repository.history().single().resolution)
        dictionary.close()
    }

    @Test
    fun lifetimesAreDistinctBeforeAnyProgressIsSaved() {
        val id = importSample()
        val first = repository.beginReaderLifetime(id)
        val second = repository.beginReaderLifetime(id)
        assertTrue(second > first)
    }

    @Test
    fun largestAcceptedTxtCanBeListedAndReopened() {
        val text = "á".repeat(1_200_000)
        val document = (TxtImporter.importText(text, "large.txt") as ImportResult.Success).document
        assertEquals(1, document.chapters.first().blocks.size)
        val id = repository.importDocument(document, DocumentSourceKind.PASTE, now = 1000)

        val library = repository.listLibrary()
        assertEquals(1, library.size)
        assertEquals(id, library.single().document.id)
        assertEquals(null, library.single().document.sourceText)

        val loaded = repository.loadDocument(id)!!
        assertEquals(text, loaded.first.sourceText)
        assertEquals(text, loaded.second.single().text)
        repository.saveProgress(id, loaded.second.single().blockId, 600_000, 1, 1)
        val restored = repository.restoreProgress(id) as ProgressRestore.Valid
        assertEquals(600_000, restored.progress.anchorOffsetUtf16)
    }

    @Test
    fun trueCharacterCapCanBeListedReopenedAndSaved() {
        val text = "á".repeat(2_000_000)
        val document = (TxtImporter.importText(text, "cap.txt") as ImportResult.Success).document
        val id = repository.importDocument(document, DocumentSourceKind.PASTE, now = 1000)
        assertEquals(1, repository.listLibrary().size)
        val loaded = repository.loadDocument(id)!!
        assertEquals(2_000_000, loaded.second.single().text.length)
        repository.saveProgress(id, loaded.second.single().blockId, 1_000_000, 1, 1)
        val restored = repository.restoreProgress(id) as ProgressRestore.Valid
        assertEquals(1_000_000, restored.progress.anchorOffsetUtf16)
    }

    @Test
    fun nearByteCapTxtCanBeReopenedAndSaved() {
        val text = "€".repeat(1_666_666)
        val bytes = text.toByteArray(Charsets.UTF_8)
        assertEquals(4_999_998, bytes.size)
        val document = (TxtImporter.importBytes(bytes, "bytes.txt") as ImportResult.Success).document
        val id = repository.importDocument(document, DocumentSourceKind.TXT, now = 1000)
        assertEquals(1, repository.listLibrary().size)
        val loaded = repository.loadDocument(id)!!
        assertEquals(text, loaded.second.single().text)
        repository.saveProgress(id, loaded.second.single().blockId, 800_000, 1, 1)
        val restored = repository.restoreProgress(id) as ProgressRestore.Valid
        assertEquals(800_000, restored.progress.anchorOffsetUtf16)
    }

    @Test
    fun supplementaryCharacterBeforeTokenUsesUtf16Bounds() {
        val text = "😀 vino"
        val document = (TxtImporter.importText(text, "emoji.txt") as ImportResult.Success).document
        val id = repository.importDocument(document, DocumentSourceKind.PASTE, now = 1000)
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("vino")
        val block = repository.loadDocument(id)!!.second.single()
        val start = block.text.indexOf("vino")
        assertEquals(3, start)
        val ack = acknowledgement(
            id, block.blockId, block.text, start, start + 4,
            "vino", "vino", result,
        )
        repository.recordDisplayedLookup(ack)
        assertEquals(1, repository.history().size)
        dictionary.close()
    }

    @Test
    fun contextFromAnotherOccurrenceIsRejected() {
        val text = "vino ayer. vino hoy."
        val document = (TxtImporter.importText(text, "repeat-word.txt") as ImportResult.Success).document
        val id = repository.importDocument(document, DocumentSourceKind.PASTE, now = 1000)
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("vino")
        val block = repository.loadDocument(id)!!.second.single()
        val first = block.text.indexOf("vino")
        val ack = acknowledgement(
            id, block.blockId, block.text, first, first + 4,
            "vino", "vino", result,
        )
        assertThrows(IllegalArgumentException::class.java) {
            repository.recordDisplayedLookup(ack.copy(contextSentence = "vino hoy."))
        }
        assertEquals(0, repository.history().size)
        dictionary.close()
    }

    @Test
    fun preFixNulBlockIsRejectedWithoutLosingTheRow() {
        val id = importSample()
        val block = repository.loadDocument(id)!!.second.first()
        // Android's bindString truncates at NUL, so seed the pre-fix row with a
        // hex literal to model a database written by another SQLite client.
        database.writableDatabase.execSQL(
            "UPDATE document_blocks SET text = CAST(X'76696E6F00636F6D696F' AS TEXT) " +
                "WHERE document_id = ? AND block_id = ?",
            arrayOf(id, block.blockId),
        )
        assertThrows(IllegalStateException::class.java) {
            repository.loadDocument(id)
        }
        assertEquals(
            1,
            count("SELECT COUNT(*) FROM document_blocks WHERE document_id = '$id' AND block_id = '${block.blockId}'"),
        )
    }

    @Test
    fun nulTextIsRejectedBeforeCommit() {
        val text = "vino\u0000comió"
        val document = (TxtImporter.importText(text, "nul.txt") as ImportResult.Success).document
        assertThrows(IllegalArgumentException::class.java) {
            repository.importDocument(document, DocumentSourceKind.PASTE, now = 1000)
        }
        assertEquals(0, repository.listLibrary().size)
    }

    private fun importSample(): String {
        val text = "El niño comió una manzana en el mercado. El vino estaba frío.\n\nAyer fui al banco."
        val document = (TxtImporter.importText(text, "sample.txt", "El niño comió una manzana en el mercado.") as ImportResult.Success).document
        return repository.importDocument(document, DocumentSourceKind.PASTE, now = 1000)
    }

    private fun acknowledgement(
        documentId: String,
        blockId: String,
        blockText: String,
        start: Int,
        end: Int,
        surface: String,
        normalized: String,
        result: net.awkay.spanishreader.integration.core.dictionary.LocalLookupResult,
    ): LookupAcknowledgement {
        val sentence = SentenceSegmenter.boundsAt(blockText, start, end)
        val context = ContextClipper.clip(
            sentence.text,
            start - sentence.startUtf16,
            end - sentence.startUtf16,
        ) ?: throw AssertionError("no context for $surface")
        return LookupAcknowledgement(
            sessionId = "session-$surface-${result.candidates.size}",
            documentId = documentId,
            blockId = blockId,
            blockTextHash = net.awkay.spanishreader.integration.core.model.CanonicalHash.block(blockText),
            tokenStartUtf16 = start,
            tokenEndUtf16 = end,
            surfaceForm = surface,
            normalizedForm = normalized,
            contextSentence = context,
            dictionaryVersion = result.dictionaryVersion,
            displayResolution = if (result.candidates.size == 1) LookupResolution.RESOLVED else LookupResolution.AMBIGUOUS,
            candidates = result.candidates.map {
                LookupCandidateSnapshot(it, LexicalIdentity.unitId(it))
            },
            resultSource = LookupResultSource.LOCAL_DICTIONARY,
            trigger = LookupTrigger.SINGLE_TAP,
            occurredAt = 2000,
        )
    }

    private fun count(sql: String): Int =
        database.readableDatabase.rawQuery(sql, null).use { cursor ->
            cursor.moveToFirst(); cursor.getInt(0)
        }

    companion object {
        private const val DB = "int0-user-test.db"
    }
}
