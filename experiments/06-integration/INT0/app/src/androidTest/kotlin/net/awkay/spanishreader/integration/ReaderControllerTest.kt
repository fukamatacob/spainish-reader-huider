package net.awkay.spanishreader.integration

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.dictionary.DictionaryInstaller
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.LookupResolution
import net.awkay.spanishreader.integration.core.userdb.UserDatabase
import net.awkay.spanishreader.integration.core.language.LanguageCore
import net.awkay.spanishreader.integration.core.language.LexicalMeaning
import net.awkay.spanishreader.integration.core.language.MissingReason
import net.awkay.spanishreader.integration.core.language.WordAnalysis
import net.awkay.spanishreader.integration.core.language.WordTarget
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderControllerTest {
    private lateinit var context: Context
    private lateinit var database: UserDatabase
    private lateinit var repository: UserRepository
    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DB)
        database = UserDatabase(context, DB)
        repository = UserRepository(context, database)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    }

    @After
    fun tearDown() {
        scope.cancel()
        repository.close()
        context.deleteDatabase(DB)
    }

    @Test
    fun lateVinoPromotionCannotReplaceTheNextWordResult() = runBlocking {
        val dictionary = DictionaryInstaller.open(context)
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, dictionary, llm, scope)
        try {
            controller.load()
            val document = controller.readerDocument!!
            val vino = document.tokens.first { it.normalized == "vino" }
            val comio = document.tokens.first { it.normalized == "comió" }

            controller.onTokenTap(vino, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Multiple }
            val vinoLookup = controller.lookup as LookupUi.Multiple
            controller.selectCandidate(vinoLookup.entry.candidates.first())
            controller.acknowledgeDisplayed("wrong-session", vinoLookup.displayVersion)
            delay(250)
            assertEquals(0, repository.history().size)

            controller.acknowledgeDisplayed(vinoLookup.sessionId, vinoLookup.displayVersion)
            waitFor { repository.history().size == 1 }
            val vinoEvent = repository.history().single()
            assertEquals("vino", vinoEvent.surfaceForm)

            controller.selectCandidate(vinoLookup.entry.candidates.first())
            controller.onTokenTap(comio, 2L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            waitFor {
                repository.history().first { it.id == vinoEvent.id }.resolution == LookupResolution.RESOLVED
            }
            val current = controller.lookup as LookupUi.Success
            val expected = dictionary.lookup("comió").candidates.single()
            assertEquals(expected.gloss, current.entry.primary)
            assertEquals(expected.lemma, current.entry.lemma)
            assertTrue(current.sessionId != vinoLookup.sessionId)
        } finally {
            controller.close()
            llm.close()
            dictionary.close()
        }
    }

    @Test
    fun explicitAnchorIsCommittedBeforeTheNextReaderLoads() = runBlocking {
        val dictionary = DictionaryInstaller.open(context)
        val llm = LlmCoordinator(context)
        val id = importSample()
        val first = ReaderController(id, repository, dictionary, llm, scope)
        val second = ReaderController(id, repository, dictionary, llm, scope)
        try {
            first.load()
            val block = first.readerDocument!!.paragraphs.first()
            first.saveAnchor(ReadingAnchor(0, block.blockId, 5))
            first.awaitPendingProgress()
            second.load()
            assertEquals(5, second.pendingAnchor?.offsetInBlockUtf16)
        } finally {
            first.close()
            second.close()
            llm.close()
            dictionary.close()
        }
    }

    @Test
    fun cardExpansionAndDoubleTapReuseOneSessionAndOneHistoryRow() = runBlocking {
        val dictionary = DictionaryInstaller.open(context)
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, dictionary, llm, scope)
        try {
            controller.load()
            val comio = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            controller.onTokenTap(comio, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            val success = controller.lookup as LookupUi.Success
            controller.acknowledgeDisplayed(success.sessionId, success.displayVersion)
            waitFor { repository.history().size == 1 }

            controller.openCard()
            controller.acknowledgeDisplayed(success.sessionId, success.displayVersion)
            controller.closeCard()
            controller.onTokenTap(comio, 2L, 500L)
            controller.acknowledgeDisplayed(success.sessionId, success.displayVersion)
            delay(250)
            assertEquals(1, repository.history().size)
        } finally {
            controller.close()
            llm.close()
            dictionary.close()
        }
    }

    @Test
    fun longSecondSentenceContextStillContainsTheSelectedToken() = runBlocking {
        val dictionary = DictionaryInstaller.open(context)
        val llm = LlmCoordinator(context)
        val text = "Ayer fui al banco. " + "x".repeat(2500) + " vino " + "y".repeat(1200) + "."
        val document = (TxtImporter.importText(text, "long.txt") as ImportResult.Success).document
        val id = repository.importDocument(document, DocumentSourceKind.PASTE, now = 1000)
        val controller = ReaderController(id, repository, dictionary, llm, scope)
        try {
            controller.load()
            val vino = controller.readerDocument!!.tokens.first { it.normalized == "vino" }
            controller.onTokenTap(vino, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Multiple }
            val lookup = controller.lookup as LookupUi.Multiple
            controller.acknowledgeDisplayed(lookup.sessionId, lookup.displayVersion)
            waitFor { repository.history().size == 1 }
            val context = database.readableDatabase.rawQuery(
                "SELECT context_sentence FROM lookup_events",
                null,
            ).use { cursor -> cursor.moveToFirst(); cursor.getString(0) }
            assertTrue(context.contains("vino"))
            assertTrue(context.length <= 4000)
        } finally {
            controller.close()
            llm.close()
            dictionary.close()
        }
    }

    @Test
    fun dismissSelectionClearsCardAndFocus() = runBlocking {
        val dictionary = DictionaryInstaller.open(context)
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, dictionary, llm, scope)
        try {
            controller.load()
            val comio = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            controller.onTokenTap(comio, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            controller.openCard()
            controller.dismissSelection()
            assertNull(controller.selection)
            assertFalse(controller.cardVisible)
            assertTrue(controller.lookup is LookupUi.Idle)
        } finally {
            controller.close()
            llm.close()
            dictionary.close()
        }
    }

    @Test
    fun tappingAnotherWordReplacesTheCurrentLookup() = runBlocking {
        val dictionary = DictionaryInstaller.open(context)
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, dictionary, llm, scope)
        try {
            controller.load()
            val comio = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            val vino = controller.readerDocument!!.tokens.first { it.normalized == "vino" }
            controller.onTokenTap(comio, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            val firstSession = (controller.lookup as LookupUi.Success).sessionId
            controller.onTokenTap(vino, 2L, 500L)
            waitFor { controller.lookup is LookupUi.Multiple }
            assertEquals("vino", controller.selection?.text)
            assertTrue(firstSession != (controller.lookup as LookupUi.Multiple).sessionId)
        } finally {
            controller.close()
            llm.close()
            dictionary.close()
        }
    }

    @Test
    fun languageCoreEnglishResultReachesTheReaderCardPath() = runBlocking {
        val dictionary = DictionaryInstaller.open(context)
        val llm = LlmCoordinator(context)
        val text = "La ventana está abierta."
        val document = (TxtImporter.importText(text, "ventana.txt") as ImportResult.Success).document
        val id = repository.importDocument(document, DocumentSourceKind.PASTE, now = 1000)
        val core = object : LanguageCore {
            override val version = "test-english-1"
            override suspend fun analyze(target: WordTarget): WordAnalysis =
                if (target.normalizedForm == "ventana") {
                    WordAnalysis.Resolved(
                        target,
                        LexicalMeaning(
                            meaningId = "ventana:window",
                            form = "ventana",
                            lemma = "ventana",
                            pos = "NOUN",
                            upos = "NOUN",
                            translation = "window",
                            sourceId = "test",
                            sourceVersion = "1",
                            licenseId = "test-only",
                        ),
                    )
                } else {
                    WordAnalysis.Missing(target, MissingReason.NO_TRANSLATION)
                }
        }
        val controller = ReaderController(id, repository, dictionary, llm, scope, core)
        try {
            controller.load()
            val ventana = controller.readerDocument!!.tokens.first { it.normalized == "ventana" }
            controller.onTokenTap(ventana, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            val success = controller.lookup as LookupUi.Success
            assertEquals("window", success.entry.primary)
            assertEquals("ventana", success.entry.lemma)
            assertEquals("test-english-1", success.entry.candidates.single().dictionaryVersion)
        } finally {
            controller.close()
            llm.close()
            dictionary.close()
        }
    }

    @Test
    fun committedResolvedLookupCreatesHighlightOccurrence() = runBlocking {
        val dictionary = DictionaryInstaller.open(context)
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, dictionary, llm, scope)
        try {
            controller.load()
            val comio = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            controller.onTokenTap(comio, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            val success = controller.lookup as LookupUi.Success
            controller.acknowledgeDisplayed(success.sessionId, success.displayVersion)
            waitFor { repository.history().size == 1 }
            waitFor { controller.highlights.isNotEmpty() }
            val highlight = controller.highlights.single()
            assertEquals(comio.blockIndex.let { controller.readerDocument!!.paragraphs[it].blockId }, highlight.blockId)
            assertEquals(comio.startUtf16, highlight.tokenStartUtf16)
            assertEquals(comio.endUtf16, highlight.tokenEndUtf16)
        } finally {
            controller.close()
            llm.close()
            dictionary.close()
        }
    }

    @Test
    fun resolvedAlternativesWriteOnePrimaryHistoryCandidateAndHighlight() = runBlocking {
        val dictionary = DictionaryInstaller.open(context)
        val llm = LlmCoordinator(context)
        val id = importSample()
        val meaning = LexicalMeaning(
            meaningId = "comer:eat",
            form = "comió",
            lemma = "comer",
            pos = "VERB",
            upos = "VERB",
            translation = "to eat",
            sourceId = "test",
            sourceVersion = "1",
            licenseId = "test-only",
        )
        val alternative = LexicalMeaning(
            meaningId = "comer:lunch",
            form = "comió",
            lemma = "comer",
            pos = "VERB",
            upos = "VERB",
            translation = "to have lunch",
            sourceId = "test",
            sourceVersion = "1",
            licenseId = "test-only",
        )
        val core = object : LanguageCore {
            override val version = "test-english-2"
            override suspend fun analyze(target: WordTarget): WordAnalysis =
                if (target.normalizedForm == "comió") {
                    WordAnalysis.Resolved(target, meaning, alternatives = listOf(alternative))
                } else {
                    WordAnalysis.Missing(target, MissingReason.NO_FORM)
                }
        }
        val controller = ReaderController(id, repository, dictionary, llm, scope, core)
        try {
            controller.load()
            val comio = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            controller.onTokenTap(comio, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            val success = controller.lookup as LookupUi.Success
            assertEquals("to eat", success.entry.primary)
            assertEquals(listOf("to have lunch"), success.entry.alternatives)
            controller.acknowledgeDisplayed(success.sessionId, success.displayVersion)
            waitFor { repository.history().size == 1 }
            val event = repository.history().single()
            assertEquals(LookupResolution.RESOLVED, event.resolution)
            val candidateCount = database.readableDatabase.rawQuery(
                "SELECT COUNT(*) FROM lookup_candidates WHERE event_id = ?",
                arrayOf(event.id),
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }
            assertEquals(1, candidateCount)
            waitFor { controller.highlights.isNotEmpty() }
            assertEquals(comio.startUtf16, controller.highlights.single().tokenStartUtf16)
        } finally {
            controller.close()
            llm.close()
            dictionary.close()
        }
    }

    @Test
    fun ambiguousWithoutSelectionHasNoHighlightAndPromotionCreatesOne() = runBlocking {
        val dictionary = DictionaryInstaller.open(context)
        val llm = LlmCoordinator(context)
        val id = importSample()
        fun meaning(id: String, gloss: String) = LexicalMeaning(
            meaningId = id,
            form = "comió",
            lemma = "comer",
            pos = "VERB",
            upos = "VERB",
            translation = gloss,
            sourceId = "test",
            sourceVersion = "1",
            licenseId = "test-only",
        )
        val first = meaning("comer:eat", "to eat")
        val second = meaning("comer:lunch", "to have lunch")
        val core = object : LanguageCore {
            override val version = "test-english-3"
            override suspend fun analyze(target: WordTarget): WordAnalysis =
                if (target.normalizedForm == "comió") {
                    WordAnalysis.Ambiguous(target, listOf(first, second))
                } else {
                    WordAnalysis.Missing(target, MissingReason.NO_FORM)
                }
        }
        val controller = ReaderController(id, repository, dictionary, llm, scope, core)
        try {
            controller.load()
            val comio = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            controller.onTokenTap(comio, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Multiple }
            val multiple = controller.lookup as LookupUi.Multiple
            controller.acknowledgeDisplayed(multiple.sessionId, multiple.displayVersion)
            waitFor { repository.history().size == 1 }
            assertEquals(LookupResolution.AMBIGUOUS, repository.history().single().resolution)
            delay(100)
            assertEquals(0, controller.highlights.size)
            // Promote the second candidate, not the displayed first, so the
            // stored event proves the actually selected meaning is recorded.
            controller.selectCandidate(multiple.entry.candidates.last())
            waitFor {
                repository.history().single().resolution == LookupResolution.RESOLVED
            }
            assertEquals("to have lunch", repository.history().single().gloss)
            waitFor { controller.highlights.isNotEmpty() }
        } finally {
            controller.close()
            llm.close()
            dictionary.close()
        }
    }

    @Test
    fun committedHighlightSurvivesControllerRestart() = runBlocking {
        val dictionary = DictionaryInstaller.open(context)
        val llm = LlmCoordinator(context)
        val id = importSample()
        val comioStart: Int
        val comioEnd: Int
        val first = ReaderController(id, repository, dictionary, llm, scope)
        try {
            first.load()
            val comio = first.readerDocument!!.tokens.first { it.normalized == "comió" }
            comioStart = comio.startUtf16
            comioEnd = comio.endUtf16
            first.onTokenTap(comio, 1L, 500L)
            waitFor { first.lookup is LookupUi.Success }
            val success = first.lookup as LookupUi.Success
            first.acknowledgeDisplayed(success.sessionId, success.displayVersion)
            waitFor { first.highlights.isNotEmpty() }
        } finally {
            first.close()
        }
        delay(200)
        val second = ReaderController(id, repository, dictionary, llm, scope)
        try {
            second.load()
            waitFor { second.highlights.isNotEmpty() }
            val restored = second.highlights.single()
            assertEquals(comioStart, restored.tokenStartUtf16)
            assertEquals(comioEnd, restored.tokenEndUtf16)
            assertEquals(1, repository.history().size)
        } finally {
            second.close()
            llm.close()
            dictionary.close()
        }
    }

    @Test
    fun cacheAndHistorySeparateTwoOccurrencesOfOneWordInOneSentence() = runBlocking {
        val dictionary = DictionaryInstaller.open(context)
        val llm = LlmCoordinator(context)
        val id = importText("El vino estaba frío, pero Mateo vino después.")
        val core = object : LanguageCore {
            override val version = "cache-occurrence-test"
            override suspend fun analyze(target: WordTarget): WordAnalysis {
                if (target.normalizedForm != "vino") {
                    return WordAnalysis.Missing(target, MissingReason.NO_FORM)
                }
                val isWine = target.tokenStartUtf16 < 20
                val meaning = LexicalMeaning(
                    meaningId = if (isWine) "vino:wine" else "venir:come",
                    form = "vino",
                    lemma = if (isWine) "vino" else "venir",
                    pos = if (isWine) "NOUN" else "VERB",
                    upos = if (isWine) "NOUN" else "VERB",
                    translation = if (isWine) "wine" else "to come",
                    sourceId = "test",
                    sourceVersion = "1",
                    licenseId = "test-only",
                )
                return WordAnalysis.Resolved(target, meaning)
            }
        }

        suspend fun assertCommitted(
            controller: ReaderController,
            success: LookupUi.Success,
            expectedGloss: String,
        ) {
            controller.acknowledgeDisplayed(success.sessionId, success.displayVersion)
            waitFor { repository.history().any { it.id == success.sessionId } }
            database.readableDatabase.rawQuery(
                "SELECT e.display_committed, e.resolution, e.candidate_count, c.gloss " +
                    "FROM lookup_events e JOIN lookup_candidates c ON c.event_id = e.id " +
                    "WHERE e.id = ?",
                arrayOf(success.sessionId),
            ).use { cursor ->
                assertTrue("missing committed event ${success.sessionId}", cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
                assertEquals("RESOLVED", cursor.getString(1))
                assertEquals(1, cursor.getInt(2))
                assertEquals(expectedGloss, cursor.getString(3))
                assertFalse("event must have exactly one candidate", cursor.moveToNext())
            }
        }

        suspend fun checkOrder(controller: ReaderController, first: Int, second: Int) {
            val tokens = controller.readerDocument!!.tokens.filter { it.normalized == "vino" }
            assertEquals(2, tokens.size)
            controller.onTokenTap(tokens[first], 1L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            val firstSuccess = controller.lookup as LookupUi.Success
            val firstGloss = if (first == 0) "wine" else "to come"
            assertEquals(firstGloss, firstSuccess.entry.primary)
            assertCommitted(controller, firstSuccess, firstGloss)

            controller.onTokenTap(tokens[second], 2L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            val secondSuccess = controller.lookup as LookupUi.Success
            val secondGloss = if (second == 0) "wine" else "to come"
            assertEquals(secondGloss, secondSuccess.entry.primary)
            assertCommitted(controller, secondSuccess, secondGloss)
        }

        val first = ReaderController(id, repository, dictionary, llm, scope, core)
        try {
            first.load()
            checkOrder(first, 0, 1)
        } finally {
            first.close()
        }
        val second = ReaderController(id, repository, dictionary, llm, scope, core)
        try {
            second.load()
            checkOrder(second, 1, 0)
        } finally {
            second.close()
            llm.close()
            dictionary.close()
        }
    }

    @Test
    fun missingEnglishPackShowsExplicitFailureAndDoesNotUseFixture() = runBlocking {
        val dictionary = DictionaryInstaller.open(context)
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(
            id,
            repository,
            dictionary,
            llm,
            scope,
            languageCore = null,
            languageCoreError = "English language pack unavailable",
        )
        try {
            controller.load()
            val vino = controller.readerDocument!!.tokens.first { it.normalized == "vino" }
            controller.onTokenTap(vino, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Failure }
            assertEquals(
                "English language pack unavailable",
                (controller.lookup as LookupUi.Failure).message,
            )
            assertEquals(0, repository.history().size)
            assertTrue(controller.highlights.isEmpty())
        } finally {
            controller.close()
            llm.close()
            dictionary.close()
        }
    }

    @Test
    fun missingKeyReturnsExplicitConfigurationErrorAndKeepsItsAction() = runBlocking {
        val dictionary = DictionaryInstaller.open(context)
        val llm = LlmCoordinator(context)
        llm.deleteKey()
        val id = importSample()
        val controller = ReaderController(id, repository, dictionary, llm, scope)
        try {
            controller.load()
            val comio = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            controller.onTokenTap(comio, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            controller.openCard()
            controller.clarify()
            waitFor { controller.ai is AiUi.Error }
            val error = controller.ai as AiUi.Error
            assertTrue(error.message.contains("not configured"))
            assertEquals(AiAction.CLARIFY, error.action)
        } finally {
            controller.close()
            llm.close()
            dictionary.close()
        }
    }

    @Test
    fun missingWordNeverCreatesHistory() = runBlocking {
        val dictionary = DictionaryInstaller.open(context)
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, dictionary, llm, scope)
        try {
            controller.load()
            val guagua = controller.readerDocument!!.tokens.first { it.normalized == "guagua" }
            controller.onTokenTap(guagua, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Missing }
            controller.acknowledgeDisplayed("anything", 0)
            delay(250)
            assertEquals(0, repository.history().size)
        } finally {
            controller.close()
            llm.close()
            dictionary.close()
        }
    }

    private suspend fun waitFor(timeoutMillis: Long = 5_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (!condition()) {
            if (System.currentTimeMillis() > deadline) error("condition not met in ${timeoutMillis}ms")
            delay(20)
        }
    }

    private fun importSample(): String {
        val text = "El niño comió una manzana en el mercado. El vino estaba frío.\n\n" +
            "Ayer fui al banco. La guagua llegó tarde."
        return importText(text)
    }

    private fun importText(text: String, name: String = "sample.txt"): String {
        val document = (TxtImporter.importText(text, name) as ImportResult.Success).document
        return repository.importDocument(document, DocumentSourceKind.PASTE, now = 1000)
    }

    companion object {
        private const val DB = "int0-controller-test.db"
    }
}
