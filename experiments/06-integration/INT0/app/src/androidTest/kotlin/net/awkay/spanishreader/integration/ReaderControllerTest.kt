package net.awkay.spanishreader.integration

import android.content.Context
import android.content.ContextWrapper
import android.provider.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.dictionary.LexicalIdentity
import net.awkay.spanishreader.integration.core.dictionary.LocalDictionaryCandidate
import net.awkay.spanishreader.integration.core.model.CanonicalHash
import net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.LookupAcknowledgement
import net.awkay.spanishreader.integration.core.userdb.LookupCandidateSnapshot
import net.awkay.spanishreader.integration.core.userdb.LookupResolution
import net.awkay.spanishreader.integration.core.userdb.LookupResultSource
import net.awkay.spanishreader.integration.core.userdb.LookupTrigger
import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus
import net.awkay.spanishreader.integration.core.userdb.SentenceIdentity
import net.awkay.spanishreader.integration.core.userdb.UserDatabase
import net.awkay.spanishreader.integration.core.userdb.VocabularyContextRequest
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderControllerTest {
    @get:Rule
    val composeRule = createComposeRule()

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
        // A cancelled IO read cannot be interrupted mid-statement. Drain it before the
        // database closes, otherwise teardown races a still-running read and the next
        // case sees an "already-closed object" failure unrelated to its assertions.
        runBlocking { scope.coroutineContext[Job]?.join() }
        repository.close()
        context.deleteDatabase(DB)
    }

    @Test
    fun lateVinoPromotionCannotReplaceTheNextWordResult() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, llm, scope, fixtureBinding())
        try {
            controller.load()
            val document = controller.readerDocument!!
            val vino = document.tokens.first { it.normalized == "vino" }
            val comio = document.tokens.first { it.normalized == "comió" }

            controller.onTokenTap(vino, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Multiple }
            val vinoLookup = controller.lookup as LookupUi.Multiple
            controller.selectCandidate(
                vinoLookup.sessionId,
                vinoLookup.displayVersion,
                vinoLookup.entry.candidates.first().candidateKey,
            )
            controller.acknowledgeDisplayed("wrong-session", vinoLookup.displayVersion)
            delay(250)
            assertEquals(0, repository.history().size)

            controller.acknowledgeDisplayed(vinoLookup.sessionId, vinoLookup.displayVersion)
            waitFor { repository.history().size == 1 }
            val vinoEvent = repository.history().single()
            assertEquals("vino", vinoEvent.surfaceForm)

            controller.selectCandidate(
                vinoLookup.sessionId,
                vinoLookup.displayVersion,
                vinoLookup.entry.candidates.first().candidateKey,
            )
            controller.onTokenTap(comio, 2L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            waitFor {
                repository.history().first { it.id == vinoEvent.id }.resolution == LookupResolution.RESOLVED
            }
            val current = controller.lookup as LookupUi.Success
            assertEquals("ate (preterite of comer)", current.entry.primary)
            assertEquals("comer", current.entry.lemma)
            assertTrue(current.sessionId != vinoLookup.sessionId)
        } finally {
            controller.close()
            llm.close()
        }
    }

    @Test
    fun explicitAnchorIsCommittedBeforeTheNextReaderLoads() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importSample()
        val first = ReaderController(id, repository, llm, scope, fixtureBinding())
        val second = ReaderController(id, repository, llm, scope, fixtureBinding())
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
        }
    }

    @Test
    fun cardExpansionAndDoubleTapReuseOneSessionAndOneHistoryRow() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, llm, scope, fixtureBinding())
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
        }
    }

    @Test
    fun longSecondSentenceContextStillContainsTheSelectedToken() = runBlocking {
        val llm = LlmCoordinator(context)
        val text = "Ayer fui al banco. " + "x".repeat(2500) + " vino " + "y".repeat(1200) + "."
        val document = (TxtImporter.importText(text, "long.txt") as ImportResult.Success).document
        val id = repository.importDocument(document, DocumentSourceKind.PASTE, now = 1000)
        val controller = ReaderController(id, repository, llm, scope, fixtureBinding())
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
        }
    }

    @Test
    fun dismissSelectionClearsCardAndFocus() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, llm, scope, fixtureBinding())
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
        }
    }

    @Test
    fun tappingAnotherWordReplacesTheCurrentLookup() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, llm, scope, fixtureBinding())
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
        }
    }

    @Test
    fun languageCoreEnglishResultReachesTheReaderCardPath() = runBlocking {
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
        val controller = ReaderController(id, repository, llm, scope, bindingFor(core))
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
        }
    }

    @Test
    fun committedResolvedLookupCreatesHighlightOccurrence() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, llm, scope, fixtureBinding())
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
        }
    }

    @Test
    fun resolvedAlternativesWriteOnePrimaryHistoryCandidateAndHighlight() = runBlocking {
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
        val controller = ReaderController(id, repository, llm, scope, bindingFor(core))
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
        }
    }

    @Test
    fun ambiguousCommittedLookupCreatesHighlightAndPromotionKeepsIt() = runBlocking {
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
        val controller = ReaderController(id, repository, llm, scope, bindingFor(core))
        try {
            controller.load()
            val comio = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            controller.onTokenTap(comio, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Multiple }
            val multiple = controller.lookup as LookupUi.Multiple
            controller.acknowledgeDisplayed(multiple.sessionId, multiple.displayVersion)
            waitFor { repository.history().size == 1 }
            assertEquals(LookupResolution.AMBIGUOUS, repository.history().single().resolution)
            waitFor { controller.highlights.size == 1 }
            val beforePromotion = controller.highlights.single()
            assertEquals(comio.startUtf16, beforePromotion.tokenStartUtf16)
            assertEquals(comio.endUtf16, beforePromotion.tokenEndUtf16)
            // Promote the second candidate, not the displayed first, so the
            // stored event proves the actually selected meaning is recorded.
            controller.selectCandidate(
                multiple.sessionId,
                multiple.displayVersion,
                multiple.entry.candidates.last().candidateKey,
            )
            waitFor {
                repository.history().single().resolution == LookupResolution.RESOLVED
            }
            assertEquals("to have lunch", repository.history().single().gloss)
            waitFor { controller.highlights.size == 1 }
            val afterPromotion = controller.highlights.single()
            assertEquals(beforePromotion.blockId, afterPromotion.blockId)
            assertEquals(beforePromotion.tokenStartUtf16, afterPromotion.tokenStartUtf16)
            assertEquals(beforePromotion.tokenEndUtf16, afterPromotion.tokenEndUtf16)
        } finally {
            controller.close()
            llm.close()
        }
    }

    @Test
    fun committedHighlightSurvivesControllerRestart() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importSample()
        val comioStart: Int
        val comioEnd: Int
        val first = ReaderController(id, repository, llm, scope, fixtureBinding())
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
        val second = ReaderController(id, repository, llm, scope, fixtureBinding())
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
        }
    }

    @Test
    fun cacheAndHistorySeparateTwoOccurrencesOfOneWordInOneSentence() = runBlocking {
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

        val first = ReaderController(id, repository, llm, scope, bindingFor(core))
        try {
            first.load()
            checkOrder(first, 0, 1)
        } finally {
            first.close()
        }
        val second = ReaderController(id, repository, llm, scope, bindingFor(core))
        try {
            second.load()
            checkOrder(second, 1, 0)
        } finally {
            second.close()
            llm.close()
        }
    }

    @Test
    fun missingEnglishPackShowsExplicitFailureAndDoesNotUseFixture() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(
            id,
            repository,
            llm,
            scope,
            lexicalLookupBinding = null,
            lexicalLookupError = "English language pack unavailable",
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
        }
    }

    @Test
    fun oldOccurrenceCandidateCannotPromoteCurrentOccurrenceWithSameKey() = runBlocking {
        val llm = LlmCoordinator(context)
        val text = "Bebimos vino tinto. El vino llegó."
        val document = (TxtImporter.importText(text, "two-vinos.txt") as ImportResult.Success).document
        val id = repository.importDocument(document, DocumentSourceKind.PASTE, now = 1000)
        val controller = ReaderController(id, repository, llm, scope, fixtureBinding())
        try {
            controller.load()
            val vinos = controller.readerDocument!!.tokens.filter { it.normalized == "vino" }
            assertEquals(2, vinos.size)

            controller.onTokenTap(vinos[0], 1L, 500L)
            waitFor { controller.lookup is LookupUi.Multiple }
            val firstLookup = controller.lookup as LookupUi.Multiple
            val sharedKey = firstLookup.entry.candidates.first().candidateKey

            controller.onTokenTap(vinos[1], 2L, 500L)
            waitFor { controller.lookup is LookupUi.Multiple }
            val secondLookup = controller.lookup as LookupUi.Multiple
            assertTrue(secondLookup.sessionId != firstLookup.sessionId)
            assertEquals(sharedKey, secondLookup.entry.candidates.first().candidateKey)

            controller.acknowledgeDisplayed(secondLookup.sessionId, secondLookup.displayVersion)
            waitFor { repository.history().size == 1 }
            assertEquals(LookupResolution.AMBIGUOUS, repository.history().single().resolution)

            controller.selectCandidate(
                firstLookup.sessionId,
                firstLookup.displayVersion,
                sharedKey,
            )
            delay(200)
            assertEquals(1, repository.history().size)
            assertEquals(LookupResolution.AMBIGUOUS, repository.history().single().resolution)
            assertEquals(0, database.readableDatabase.rawQuery(
                "SELECT COUNT(*) FROM lookup_events WHERE resolution_source='USER_SELECTED'",
                null,
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else -1 })

            controller.selectCandidate(
                secondLookup.sessionId,
                secondLookup.displayVersion,
                sharedKey,
            )
            waitFor { repository.history().single().resolution == LookupResolution.RESOLVED }
            assertEquals(1, database.readableDatabase.rawQuery(
                "SELECT COUNT(*) FROM lookup_events WHERE resolution_source='USER_SELECTED'",
                null,
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else -1 })
        } finally {
            controller.close()
            llm.close()
        }
    }

    @Test
    fun offlineClarifyReturnsAnErrorWithoutCreatingHistory() = runBlocking {
        val offlineLlm = MockReaderCloud(initialOnline = false).coordinator
        offlineLlm.saveKey("sk-test-offline-only")
        val id = importSample()
        val controller = ReaderController(id, repository, offlineLlm, scope, fixtureBinding())
        try {
            controller.load()
            val comio = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            controller.onTokenTap(comio, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            controller.openCard()
            controller.clarify()
            waitFor { controller.ai is AiUi.Error }
            val error = controller.ai as AiUi.Error
            assertTrue(error.message.contains("internet", ignoreCase = true))
            assertEquals(0, repository.history().size)
            assertEquals(0, controller.highlights.size)
        } finally {
            offlineLlm.deleteKey()
            controller.close()
            offlineLlm.close()
        }
    }

    @Test
    fun localErrorDoesNotCreateHighlight() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importSample()
        val core = object : LanguageCore {
            override val version = "test-local-error"
            override suspend fun analyze(target: WordTarget): WordAnalysis =
                error("local core failed")
        }
        val controller = ReaderController(id, repository, llm, scope, bindingFor(core))
        try {
            controller.load()
            val comio = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            controller.onTokenTap(comio, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Failure }
            delay(100)
            assertEquals(0, repository.history().size)
            assertEquals(0, controller.highlights.size)
        } finally {
            controller.close()
            llm.close()
        }
    }

    @Test
    fun bubbleShowsThreeSelectableMeaningsAndFullCardScrollsToFooter() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importSample()
        val core = candidateCore()
        val controller = ReaderController(id, repository, llm, scope, bindingFor(core))
        try {
            controller.load()
            val comio = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            composeRule.setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, fontScale = 1.5f),
                ) {
                    ReaderScreen(controller, onBack = {}, onSettings = {})
                }
            }
            composeRule.runOnIdle { controller.onTokenTap(comio, 1L, 500L) }
            composeRule.waitUntil(5_000) { controller.lookup is LookupUi.Multiple }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("quick-popover").assertExists()
            composeRule.onAllNodesWithTag("bubble-candidate-0").assertCountEquals(1)
            composeRule.onAllNodesWithTag("bubble-candidate-1").assertCountEquals(1)
            composeRule.onAllNodesWithTag("bubble-candidate-2").assertCountEquals(1)
            composeRule.onNodeWithTag("bubble-candidate-3").assertDoesNotExist()
            composeRule.onNodeWithTag("bubble-more").assertExists()
            val bubbleHeight = composeRule.onNodeWithTag("quick-popover")
                .getUnclippedBoundsInRoot().let { it.bottom - it.top }
            assertTrue("bubble height should stay bounded, was $bubbleHeight", bubbleHeight <= 600.dp)

            composeRule.onNodeWithTag("bubble-candidate-1").performClick()
            composeRule.waitUntil(5_000) {
                repository.history().singleOrNull()?.resolution == LookupResolution.RESOLVED
            }
            val source = database.readableDatabase.rawQuery(
                "SELECT resolution_source FROM lookup_events LIMIT 1",
                null,
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            assertEquals("USER_SELECTED", source)
            Unit
        } finally {
            controller.close()
            llm.close()
        }
    }

    @Test
    fun twoCandidateBubbleStillOffersFullCard() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, llm, scope, bindingFor(candidateCore(2)))
        try {
            controller.load()
            val comio = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }
            composeRule.runOnIdle { controller.onTokenTap(comio, 1L, 500L) }
            composeRule.waitUntil(5_000) { controller.lookup is LookupUi.Multiple }
            composeRule.onNodeWithTag("bubble-candidate-0").assertExists()
            composeRule.onNodeWithTag("bubble-candidate-1").assertExists()
            composeRule.onNodeWithTag("bubble-candidate-2").assertDoesNotExist()
            composeRule.onNodeWithTag("bubble-more").assertExists()
            composeRule.onNodeWithTag("bubble-more").performClick()
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag("full-card").fetchSemanticsNodes().isNotEmpty()
            }
            // Terra Compact: the surface word is the headline; the old "Word card"
            // eyebrow was removed.
            composeRule.onNodeWithTag("full-card-word").assertExists()
            Unit
        } finally {
            controller.close()
            llm.close()
        }
    }

    @Test
    fun longAiSuccessScrollsInBodyAndKeepsFooterAndCloseReachable() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, llm, scope, bindingFor(candidateCore(2)))
        try {
            controller.load()
            val comio = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            composeRule.setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, fontScale = 1.5f),
                ) {
                    ReaderScreen(controller, onBack = {}, onSettings = {})
                }
            }
            composeRule.runOnIdle { controller.onTokenTap(comio, 1L, 500L) }
            composeRule.waitUntil(5_000) { controller.lookup is LookupUi.Multiple }
            composeRule.onNodeWithTag("bubble-more").performClick()
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag("full-card").fetchSemanticsNodes().isNotEmpty()
            }
            val longAnswer = "DeepSeek answer ".repeat(188)
            composeRule.runOnIdle { setAi(controller, AiUi.Success(longAnswer, emptyList())) }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("full-card-ai-answer").assertExists()
            composeRule.onNodeWithTag("full-card-body")
                .performScrollToNode(hasTestTag("full-card-ai-answer"))
            // Terra Compact intentionally empties the AI row on success: the answer
            // itself lives in the scrolling body and the header cross is the exit.
            // The functional contract under test is that the long answer is reachable
            // by scrolling while the mandatory close action stays displayed.
            composeRule.onNodeWithContentDescription("Close card").assertIsDisplayed()
            val card = composeRule.onNodeWithTag("full-card").getUnclippedBoundsInRoot()
            val root = composeRule.onNodeWithTag("reader-root").getUnclippedBoundsInRoot()
            assertTrue("card must stay inside viewport", card.top >= root.top && card.bottom <= root.bottom)
            composeRule.onNodeWithContentDescription("Close card").performClick()
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag("full-card").fetchSemanticsNodes().isEmpty()
            }
            Unit
        } finally {
            controller.close()
            llm.close()
        }
    }

    @Test
    fun pinAndKnownActionsWriteStatusOnlyForTheCommittedResolvedUnit() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, llm, scope, fixtureBinding())
        try {
            controller.load()
            val comio = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }
            composeRule.runOnIdle { controller.onTokenTap(comio, 1L, 500L) }
            composeRule.waitUntil(5_000) { controller.lookup is LookupUi.Success }
            composeRule.runOnIdle { controller.openCard() }
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag("full-card").fetchSemanticsNodes().isNotEmpty()
            }
            // The action becomes available only after the lookup is committed.
            composeRule.waitUntil(5_000) { controller.wordStatus != null }
            assertEquals(SavedWordStatus.AUTO_TRACKED, controller.wordStatus)
            val eventsBefore = repository.history().size

            composeRule.onNodeWithTag("full-card-pin").performClick()
            composeRule.waitUntil(5_000) { controller.wordStatus == SavedWordStatus.PINNED }
            val unitId = repository.vocabularyEntries().single().lexicalUnitId
            assertEquals(SavedWordStatus.PINNED, repository.savedWordStatus(unitId))

            composeRule.onNodeWithTag("full-card-known").performClick()
            composeRule.waitUntil(5_000) { controller.wordStatus == SavedWordStatus.KNOWN }
            assertEquals(SavedWordStatus.KNOWN, repository.savedWordStatus(unitId))
            // A status change is metadata: it creates no additional history.
            assertEquals(eventsBefore, repository.history().size)
            dictionaryHighlightsCleared(controller)
        } finally {
            controller.close()
            llm.close()
        }
    }

    @Test
    fun ambiguousResultHasNoStatusActionUntilPromotionSucceeds() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, llm, scope, fixtureBinding())
        try {
            controller.load()
            val vino = controller.readerDocument!!.tokens.first { it.normalized == "vino" }
            composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }
            composeRule.runOnIdle { controller.onTokenTap(vino, 1L, 500L) }
            composeRule.waitUntil(5_000) { controller.lookup is LookupUi.Multiple }
            composeRule.runOnIdle { controller.openCard() }
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag("full-card").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitUntil(5_000) { controller.wordStatusBusy == false }
            // No committed unit yet: there is nothing to pin.
            assertNull(controller.wordStatus)
            assertNull(controller.airStatusTarget())
            assertEquals(0, repository.vocabularyEntries().size)

            val instrumentation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            if (androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("grammarScreenshots") == "true") {
                instrumentation.uiAutomation.waitForIdle(500, 5000)
                val image = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
                context.openFileOutput("air-ambiguity.png", android.content.Context.MODE_PRIVATE).use {
                    check(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                }
                image.recycle()
            }

            // Reveal and choose the first candidate through the production card.
            composeRule.onNodeWithTag("full-card-candidate-0").performScrollTo().performClick()
            composeRule.waitUntil(5_000) { controller.lookup is LookupUi.Success && controller.wordStatus != null }
            assertEquals(SavedWordStatus.AUTO_TRACKED, controller.wordStatus)

            composeRule.onNodeWithTag("full-card-pin").performClick()
            composeRule.waitUntil(5_000) { controller.wordStatus == SavedWordStatus.PINNED }
            val saved = repository.vocabularyEntries().single()
            assertEquals(SavedWordStatus.PINNED, saved.status)
            assertEquals(SavedWordStatus.PINNED, repository.savedWordStatus(saved.lexicalUnitId))
            val pinnedTarget = requireNotNull(controller.airStatusTarget())
            assertEquals(saved.lexicalUnitId, pinnedTarget.id)
            assertTrue(pinnedTarget.dictionary)
            composeRule.runOnIdle {
                controller.dismissSelection()
                controller.applyAirStatus(pinnedTarget, learned = true)
            }
            controller.awaitAcceptedWrites()
            assertEquals(SavedWordStatus.PINNED, repository.savedWordStatus(saved.lexicalUnitId))
        } finally {
            controller.close()
            llm.close()
        }
    }

    @Test
    fun statusWriteIsBoundToTheWordItStartedOnWhenFocusChanges() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, llm, scope, fixtureBinding())
        try {
            controller.load()
            val document = controller.readerDocument!!
            val comio = document.tokens.first { it.normalized == "comió" }
            val vino = document.tokens.first { it.normalized == "vino" }
            controller.onTokenTap(comio, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            // Admit the displayed row exactly as the UI layout callback would, so the
            // unit becomes addressable without needing a composition here.
            val first = controller.lookup as LookupUi.Success
            controller.acknowledgeDisplayed(first.sessionId, first.displayVersion)
            waitFor { controller.wordStatus != null }
            val firstUnit = repository.vocabularyEntries().single().lexicalUnitId
            controller.setCurrentWordPinned(true)
            // Move focus before the write publishes.
            controller.onTokenTap(vino, 2L, 500L)
            waitFor { controller.lookup is LookupUi.Multiple }
            // The status that lands belongs to the first unit, not to the new word.
            waitFor { repository.savedWordStatus(firstUnit) == SavedWordStatus.PINNED }
            assertNull(controller.wordStatus)
            assertEquals(1, repository.vocabularyEntries().size)
        } finally {
            controller.close()
            llm.close()
        }
    }

    @Test
    fun fullCardKeepsItsGeometryWithTheStatusActions() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, llm, scope, fixtureBinding())
        try {
            controller.load()
            val comio = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            composeRule.setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.3f)) {
                    ReaderScreen(controller, onBack = {}, onSettings = {})
                }
            }
            composeRule.runOnIdle { controller.onTokenTap(comio, 1L, 500L) }
            composeRule.waitUntil(5_000) { controller.lookup is LookupUi.Success }
            composeRule.runOnIdle { controller.openCard() }
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag("full-card").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitUntil(5_000) { controller.wordStatus != null }
            // Both actions and the close control stay visible and inside the card.
            composeRule.onNodeWithTag("full-card-pin").assertIsDisplayed()
            composeRule.onNodeWithTag("full-card-known").assertIsDisplayed()
            composeRule.onNodeWithContentDescription("Close card").assertIsDisplayed()
            val card = composeRule.onNodeWithTag("full-card").getUnclippedBoundsInRoot()
            val root = composeRule.onNodeWithTag("reader-root").getUnclippedBoundsInRoot()
            assertTrue("card must stay inside the viewport", card.top >= root.top && card.bottom <= root.bottom)
            val pin = composeRule.onNodeWithTag("full-card-pin").getUnclippedBoundsInRoot()
            val close = composeRule.onNodeWithContentDescription("Close card").getUnclippedBoundsInRoot()
            assertTrue("pin must not overlap close", pin.right <= close.left + 1.dp)
        } finally {
            controller.close()
            llm.close()
        }
    }

    @Test
    fun statusActionsBecomeAddressableOnlyAfterTheEventIsCommitted() = runBlocking {
        // Before admission there is no write at all, so nothing is addressable. After
        // admission the durable event id and the confirmed identity are what enable
        // the actions; the addressable unit is never derived from a display alone.
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, llm, scope, fixtureBinding())
        try {
            controller.load()
            val comio = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            controller.onTokenTap(comio, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            assertNull("a displayed result is not yet addressable", controller.statusActionUnitId)
            assertNull(controller.wordStatus)
            // Starting an action on an uncommitted unit is a no-op.
            controller.setCurrentWordPinned(true)
            assertNull(controller.wordStatus)
            assertEquals(0, repository.vocabularyEntries().size)

            val success = controller.lookup as LookupUi.Success
            controller.acknowledgeDisplayed(success.sessionId, success.displayVersion)
            waitFor { controller.statusActionUnitId != null }
            assertEquals(1, repository.history().size)
            assertEquals(SavedWordStatus.AUTO_TRACKED, controller.wordStatus)
        } finally {
            controller.close()
            llm.close()
        }
    }

    @Test
    fun successfulWriteAfterFocusChangeUpdatesMarkingWithoutPublishingTheOldStatus() = runBlocking {
        // Deterministic ordering with a real barrier: the test holds the SQLite write
        // connection, so the status write cannot commit until the barrier is released.
        // Focus moves while the write is provably still in flight, and only then is the
        // write allowed to finish. No sleeps and no timing assumptions.
        val id = importSample()
        val llm = LlmCoordinator(context)
        val controller = ReaderController(id, repository, llm, scope, fixtureBinding())
        val barrier = database.writableDatabase
        try {
            controller.load()
            val document = controller.readerDocument!!
            val comio = document.tokens.first { it.normalized == "comió" }
            val vino = document.tokens.first { it.normalized == "vino" }

            controller.onTokenTap(comio, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            val first = controller.lookup as LookupUi.Success
            controller.acknowledgeDisplayed(first.sessionId, first.displayVersion)
            waitFor { controller.statusActionUnitId != null }
            val firstUnit = requireNotNull(controller.statusActionUnitId)
            assertEquals(1, repository.highlights(id).size)

            // Hold the write connection, start the write, then move focus.
            barrier.beginTransaction()
            controller.setCurrentWordKnown(true)
            controller.onTokenTap(vino, 2L, 500L)
            waitFor { controller.lookup is LookupUi.Multiple }
            // The write cannot have committed: the barrier still owns the connection.
            assertEquals(SavedWordStatus.AUTO_TRACKED, repository.savedWordStatus(firstUnit))
            assertNull(controller.wordStatus)
            assertNull(controller.statusActionUnitId)

            // Release the barrier: the bound write now commits and its marking follows.
            barrier.setTransactionSuccessful()
            barrier.endTransaction()
            waitFor { repository.savedWordStatus(firstUnit) == SavedWordStatus.KNOWN }
            waitFor { controller.highlights.isEmpty() }
            // The new card belongs to the ambiguous word and must not show the old status.
            assertNull(controller.wordStatus)
            assertNull(controller.statusActionUnitId)
            assertEquals(1, repository.vocabularyEntries().size)
        } finally {
            if (barrier.inTransaction()) barrier.endTransaction()
            controller.close()
            llm.close()
        }
    }

    @Test
    fun pinOnKnownStoresPinnedAndTheCardShowsTheStoredStatus() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, llm, scope, fixtureBinding())
        try {
            controller.load()
            val comio = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }
            composeRule.runOnIdle { controller.onTokenTap(comio, 1L, 500L) }
            composeRule.waitUntil(5_000) { controller.lookup is LookupUi.Success }
            composeRule.runOnIdle { controller.openCard() }
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag("full-card").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitUntil(5_000) { controller.wordStatus != null }
            val unitId = repository.vocabularyEntries().single().lexicalUnitId

            composeRule.onNodeWithTag("full-card-known").performClick()
            composeRule.waitUntil(5_000) { controller.wordStatus == SavedWordStatus.KNOWN }
            // The approved table: KNOWN + Pin stores PINNED, and the card shows it.
            composeRule.onNodeWithTag("full-card-pin").performClick()
            composeRule.waitUntil(5_000) { controller.wordStatus == SavedWordStatus.PINNED }
            assertEquals(SavedWordStatus.PINNED, repository.savedWordStatus(unitId))
        } finally {
            controller.close()
            llm.close()
        }
    }

    @Test
    fun actionsStayInertUntilTheStoredStatusHasBeenReadBack() = runBlocking {
        // The buttons must never be enabled from the committed identity alone: the
        // stored status is what a write transitions from, so it has to be read first.
        // The read is held on a barrier, so the state between "committed" and "status
        // known" is observed deterministically rather than raced against SQLite.
        val readGate = CompletableDeferred<Unit>()
        val gate = object : StatusGate {
            override suspend fun beforeRead(lexicalUnitId: String) = readGate.await()
            override suspend fun beforeWrite(lexicalUnitId: String, status: SavedWordStatus) = Unit
            override suspend fun afterCommit(sessionId: String) = Unit
            override suspend fun afterRead(lexicalUnitId: String, status: SavedWordStatus?) = Unit
            override suspend fun afterStatusPass(sessionId: String) = Unit
        }
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, llm, scope, fixtureBinding(), statusGate = gate)
        try {
            controller.load()
            val comio = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            controller.onTokenTap(comio, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            val success = controller.lookup as LookupUi.Success
            controller.acknowledgeDisplayed(success.sessionId, success.displayVersion)

            // Committed, but the status read is held: nothing is actionable.
            waitFor { repository.history().size == 1 }
            assertEquals("the identity alone must not enable the actions", null, controller.statusActionUnitId)
            assertEquals(null, controller.wordStatus)
            val unitId = repository.vocabularyEntries().single().lexicalUnitId
            controller.setCurrentWordPinned(true)
            assertEquals(
                "an action before the stored status is known must be a no-op",
                SavedWordStatus.AUTO_TRACKED,
                repository.savedWordStatus(unitId),
            )

            // Release the read: status and action appear together.
            readGate.complete(Unit)
            waitFor { controller.statusActionUnitId == unitId }
            assertEquals(SavedWordStatus.AUTO_TRACKED, controller.wordStatus)
        } finally {
            readGate.complete(Unit)
            controller.close()
            llm.close()
        }
    }

    @Test
    fun aLateStatusPassForAClosedSessionCannotClearTheOpenCard() = runBlocking {
        // Residual P1-04, point 1: the post-commit status pass of a session that has
        // since been closed must not bump the read generation or clear the observable
        // state of the card that is open now.
        //
        // The first session's post-commit pass is held so it is still in flight when the
        // second card is fully settled. Releasing it then exercises the guard directly.
        val release = CompletableDeferred<Unit>()
        val firstPassDone = CompletableDeferred<Unit>()
        val firstSession = java.util.concurrent.atomic.AtomicReference<String?>(null)
        val gate = object : StatusGate {
            override suspend fun beforeRead(lexicalUnitId: String) = Unit
            override suspend fun beforeWrite(lexicalUnitId: String, status: SavedWordStatus) = Unit
            override suspend fun afterCommit(sessionId: String) {
                // Hold the first session between its durable commit and its status pass.
                if (sessionId == firstSession.get()) release.await()
            }
            override suspend fun afterRead(lexicalUnitId: String, status: SavedWordStatus?) = Unit
            override suspend fun afterStatusPass(sessionId: String) {
                if (sessionId == firstSession.get()) firstPassDone.complete(Unit)
            }
        }
        val core = object : LanguageCore {
            override val version = "two-resolved"
            override suspend fun analyze(target: WordTarget): WordAnalysis = when (target.normalizedForm) {
                "comió" -> WordAnalysis.Resolved(
                    target,
                    LexicalMeaning(
                        meaningId = "comer:eat", form = target.surfaceForm, lemma = "comer",
                        pos = "verb", upos = "VERB", translation = "ate",
                        sourceId = "test", sourceVersion = "1", licenseId = "test-only",
                    ),
                )
                "vino" -> WordAnalysis.Resolved(
                    target,
                    LexicalMeaning(
                        meaningId = "vino:wine", form = target.surfaceForm, lemma = "vino",
                        pos = "noun", upos = "NOUN", translation = "wine",
                        sourceId = "test", sourceVersion = "1", licenseId = "test-only",
                    ),
                )
                else -> WordAnalysis.Missing(target, MissingReason.NO_FORM)
            }
        }
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, llm, scope, bindingFor(core), statusGate = gate)
        try {
            controller.load()
            val document = controller.readerDocument!!
            val comio = document.tokens.first { it.normalized == "comió" }
            val vino = document.tokens.first { it.normalized == "vino" }

            // First session commits; its post-commit pass is held.
            controller.onTokenTap(comio, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            val first = controller.lookup as LookupUi.Success
            firstSession.set(first.sessionId)
            controller.acknowledgeDisplayed(first.sessionId, first.displayVersion)
            waitFor { repository.history().size == 1 }

            // Move on and fully settle the second card with a KNOWN status.
            controller.onTokenTap(vino, 2L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            val second = controller.lookup as LookupUi.Success
            controller.acknowledgeDisplayed(second.sessionId, second.displayVersion)
            waitFor { controller.statusActionUnitId != null }
            val secondUnit = requireNotNull(controller.statusActionUnitId)
            controller.setCurrentWordKnown(true)
            waitFor { controller.wordStatus == SavedWordStatus.KNOWN }

            // The closed session's pass is released only now and runs to completion
            // before the assertion.
            release.complete(Unit)
            firstPassDone.await()

            assertEquals(
                "a late pass for a closed session must not clear the open card",
                SavedWordStatus.KNOWN,
                controller.wordStatus,
            )
            assertEquals(secondUnit, controller.statusActionUnitId)
            assertEquals(SavedWordStatus.KNOWN, repository.savedWordStatus(secondUnit))
        } finally {
            release.complete(Unit)
            controller.close()
            llm.close()
        }
    }

    @Test
    fun onlyOneStatusWriteRunsAcrossAFocusChangeAndTheNextOneWaits() = runBlocking {
        // TL control: hold the first write, change focus, attempt a second write, come
        // back to the original unit, then release the first. Expected: the second write
        // never starts while the first is in flight, the confirmed first result reaches
        // the card of that unit, and the next action becomes available afterwards.
        val releaseFirst = CompletableDeferred<Unit>()
        val writes = java.util.concurrent.atomic.AtomicInteger(0)
        var firstHeld = false
        val gate = object : StatusGate {
            override suspend fun beforeRead(lexicalUnitId: String) = Unit
            override suspend fun beforeWrite(lexicalUnitId: String, status: SavedWordStatus) {
                writes.incrementAndGet()
                if (!firstHeld) {
                    firstHeld = true
                    releaseFirst.await()
                }
            }
            override suspend fun afterCommit(sessionId: String) = Unit
            override suspend fun afterRead(lexicalUnitId: String, status: SavedWordStatus?) = Unit
            override suspend fun afterStatusPass(sessionId: String) = Unit
        }
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, llm, scope, fixtureBinding(), statusGate = gate)
        try {
            controller.load()
            val document = controller.readerDocument!!
            val comio = document.tokens.first { it.normalized == "comió" }
            val vino = document.tokens.first { it.normalized == "vino" }

            controller.onTokenTap(comio, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            val first = controller.lookup as LookupUi.Success
            controller.acknowledgeDisplayed(first.sessionId, first.displayVersion)
            waitFor { controller.statusActionUnitId != null }
            val unitId = requireNotNull(controller.statusActionUnitId)

            // First write starts and is held inside the gate, i.e. really in flight.
            controller.setCurrentWordKnown(true)
            waitFor { writes.get() == 1 }

            // Change focus, then try a second status action on the new card.
            controller.onTokenTap(vino, 2L, 500L)
            waitFor { controller.lookup is LookupUi.Multiple }
            val second = controller.lookup as LookupUi.Multiple
            controller.acknowledgeDisplayed(second.sessionId, second.displayVersion)
            waitFor { repository.history().size >= 1 }
            controller.setCurrentWordPinned(true)
            // The single-in-flight slot is still held: no second write may have started,
            // and the busy indicator must not have been cleared by the focus change.
            assertEquals("a second write must not start while the first is in flight", 1, writes.get())
            assertTrue("busy must survive a focus change", controller.wordStatusBusy)

            // Return to the original unit while the first write is still in flight.
            controller.onTokenTap(comio, 3L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            val again = controller.lookup as LookupUi.Success
            controller.acknowledgeDisplayed(again.sessionId, again.displayVersion)
            // This card addresses the SAME unit and its actions are published, so only
            // the single-in-flight guard can stop a second concurrent write here.
            waitFor { controller.statusActionUnitId == unitId }
            controller.setCurrentWordPinned(true)
            assertEquals(
                "a second write on the same unit must wait for the first to finish",
                1,
                writes.get(),
            )
            assertTrue(controller.wordStatusBusy)

            // Release the first write. It is the only one, and it must land.
            releaseFirst.complete(Unit)
            waitFor { repository.savedWordStatus(unitId) == SavedWordStatus.KNOWN }
            waitFor { controller.wordStatus == SavedWordStatus.KNOWN }
            assertEquals(unitId, controller.statusActionUnitId)
            waitFor { !controller.wordStatusBusy }

            // Database and UI agree, and the next action is available again.
            assertEquals(SavedWordStatus.KNOWN, repository.savedWordStatus(unitId))
            assertEquals(SavedWordStatus.KNOWN, controller.wordStatus)
            assertEquals("still exactly one write overall", 1, writes.get())
            controller.setCurrentWordPinned(true)
            waitFor { writes.get() == 2 }
            waitFor { controller.wordStatus == SavedWordStatus.PINNED }
            assertEquals(SavedWordStatus.PINNED, repository.savedWordStatus(unitId))
        } finally {
            releaseFirst.complete(Unit)
            controller.close()
            llm.close()
        }
    }

    @Test
    fun aSnapshotReadForThePreviousCardCannotRepublishIntoTheNewOne() = runBlocking {
        // A read whose value has ALREADY been obtained is held with afterRead, so the
        // snapshot is in memory and only its publication is pending. Focus then moves to
        // another word. The held value belongs to the previous card and must not be
        // published into the new one.
        //
        // The held value is made distinguishable: the first card is KNOWN, the second
        // word has no committed unit at all, so publishing the old snapshot would put a
        // status on a card that must have none.
        val releaseSnapshot = CompletableDeferred<Unit>()
        val reads = java.util.concurrent.atomic.AtomicInteger(0)
        var heldOnce = false
        val gate = object : StatusGate {
            override suspend fun beforeRead(lexicalUnitId: String) = Unit
            override suspend fun beforeWrite(lexicalUnitId: String, status: SavedWordStatus) = Unit
            override suspend fun afterCommit(sessionId: String) = Unit
            override suspend fun afterRead(lexicalUnitId: String, status: SavedWordStatus?) {
                // Seed the first card normally; hold the next snapshot after it is read.
                if (reads.incrementAndGet() >= 2 && !heldOnce) {
                    heldOnce = true
                    releaseSnapshot.await()
                }
            }
            override suspend fun afterStatusPass(sessionId: String) = Unit
        }
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, llm, scope, fixtureBinding(), statusGate = gate)
        try {
            controller.load()
            val document = controller.readerDocument!!
            val comio = document.tokens.first { it.normalized == "comió" }
            val vino = document.tokens.first { it.normalized == "vino" }

            // First card becomes KNOWN, so its stored status is a visible value.
            controller.onTokenTap(comio, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            val first = controller.lookup as LookupUi.Success
            controller.acknowledgeDisplayed(first.sessionId, first.displayVersion)
            waitFor { controller.statusActionUnitId != null }
            val unitId = requireNotNull(controller.statusActionUnitId)
            controller.setCurrentWordKnown(true)
            waitFor { controller.wordStatus == SavedWordStatus.KNOWN }

            // Re-enter the same unit: its snapshot (KNOWN) is read and held.
            controller.close()
            controller.onTokenTap(comio, 2L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            val again = controller.lookup as LookupUi.Success
            controller.acknowledgeDisplayed(again.sessionId, again.displayVersion)
            waitFor { heldOnce }
            // The snapshot is genuinely held here: the card has no published status yet
            // because publication is what the gate is blocking.
            assertNull("the held snapshot has not published yet", controller.wordStatus)

            // Move to a word with no committed unit while that snapshot is held.
            controller.onTokenTap(vino, 3L, 500L)
            waitFor { controller.lookup is LookupUi.Multiple }
            val second = controller.lookup as LookupUi.Multiple
            controller.acknowledgeDisplayed(second.sessionId, second.displayVersion)

            // The held snapshot carries KNOWN for the previous unit. Release it and wait
            // for the BAD event explicitly: if the stale value is published it appears
            // here, and the wait succeeds, which fails the test. Its absence within the
            // bounded window is the pass criterion, so the control cannot silently pass by
            // asserting before the publication had a chance to run.
            releaseSnapshot.complete(Unit)
            // The released coroutine must actually get to run; give the main dispatcher a
            // chance before judging, then keep the bounded bad-event window below.
            waitFor { controller.lookup is LookupUi.Multiple }
            val stalePublished = runCatching {
                waitFor(2_000) { controller.wordStatus == SavedWordStatus.KNOWN }
            }.isSuccess
            assertFalse(
                "a snapshot read for the previous card must not publish into the new one",
                stalePublished,
            )
            assertNull(controller.wordStatus)
            assertNull(
                "the previous unit must not become actionable on the new card",
                controller.statusActionUnitId,
            )
            assertFalse(controller.wordStatusBusy)
            assertNull(controller.statusActionUnitId)
            // The stored truth of the first unit is untouched.
            assertEquals(SavedWordStatus.KNOWN, repository.savedWordStatus(unitId))
        } finally {
            releaseSnapshot.complete(Unit)
            controller.close()
            llm.close()
        }
    }

    @Test
    fun writeLandsOnTheSameUnitAfterReturningToItWhileInFlight() = runBlocking {
        // The user writes, moves to another word, and comes back to the same unit
        // before the write completes. The confirmed status must appear on the card that
        // addresses that unit, even though the originating session is closed.
        //
        // The write is held on a barrier, so its completion is ordered explicitly
        // instead of being raced against the UI.
        val writeGate = CompletableDeferred<Unit>()
        var held = false
        val gate = object : StatusGate {
            override suspend fun beforeRead(lexicalUnitId: String) = Unit
            override suspend fun beforeWrite(lexicalUnitId: String, status: SavedWordStatus) {
                if (!held) {
                    held = true
                    writeGate.await()
                }
            }

            override suspend fun afterCommit(sessionId: String) = Unit
            override suspend fun afterRead(lexicalUnitId: String, status: SavedWordStatus?) = Unit
            override suspend fun afterStatusPass(sessionId: String) = Unit
        }
        val id = importSample()
        val llm = LlmCoordinator(context)
        val controller = ReaderController(id, repository, llm, scope, fixtureBinding(), statusGate = gate)
        try {
            controller.load()
            val document = controller.readerDocument!!
            val comio = document.tokens.first { it.normalized == "comió" }
            val vino = document.tokens.first { it.normalized == "vino" }

            controller.onTokenTap(comio, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            val first = controller.lookup as LookupUi.Success
            controller.acknowledgeDisplayed(first.sessionId, first.displayVersion)
            waitFor { controller.statusActionUnitId != null }
            val unitId = requireNotNull(controller.statusActionUnitId)

            // Start the write; it is held before touching the database.
            controller.setCurrentWordKnown(true)

            // Move away, then return to the exact same unit while the write is in flight.
            controller.onTokenTap(vino, 2L, 500L)
            waitFor { controller.lookup is LookupUi.Multiple }
            controller.onTokenTap(comio, 3L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            val again = controller.lookup as LookupUi.Success
            controller.acknowledgeDisplayed(again.sessionId, again.displayVersion)
            waitFor { controller.statusActionUnitId == unitId }
            // The write has not run yet, so the stored status is still the old one.
            assertEquals(SavedWordStatus.AUTO_TRACKED, controller.wordStatus)
            assertEquals(SavedWordStatus.AUTO_TRACKED, repository.savedWordStatus(unitId))

            // Release: the write commits and the card addressing the same unit updates.
            writeGate.complete(Unit)
            waitFor { controller.wordStatus == SavedWordStatus.KNOWN }
            assertEquals(SavedWordStatus.KNOWN, repository.savedWordStatus(unitId))
            assertEquals(unitId, controller.statusActionUnitId)
            assertFalse(controller.wordStatusBusy)
        } finally {
            writeGate.complete(Unit)
            controller.close()
            llm.close()
        }
    }

    private fun dictionaryHighlightsCleared(controller: ReaderController) {
        // KNOWN removes the amber marking of the confirmed occurrence without a
        // document reload.
        assertTrue(controller.highlights.isEmpty())
    }

    @Test
    fun fullCardWithManyMeaningsScrollsToFooterAndCloses() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, llm, scope, bindingFor(candidateCore()))
        try {
            controller.load()
            val comio = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            composeRule.setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, fontScale = 1.5f),
                ) {
                    ReaderScreen(controller, onBack = {}, onSettings = {})
                }
            }
            composeRule.runOnIdle { controller.onTokenTap(comio, 1L, 500L) }
            composeRule.waitUntil(5_000) { controller.lookup is LookupUi.Multiple }
            composeRule.onNodeWithTag("bubble-more").performClick()
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag("full-card").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("full-card-footer").assertIsDisplayed()
            composeRule.onNodeWithContentDescription("Close card").assertIsDisplayed()
            composeRule.onNodeWithTag("full-card-body")
                .performScrollToNode(hasTestTag("full-card-candidate-14"))
            composeRule.onNodeWithTag("full-card-candidate-14").assertIsDisplayed()
            composeRule.onNodeWithTag("full-card-footer").assertIsDisplayed()
            composeRule.onNodeWithContentDescription("Close card").performClick()
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag("full-card").fetchSemanticsNodes().isEmpty()
            }
            Unit
        } finally {
            controller.close()
            llm.close()
        }
    }

    @Test
    fun staleBubbleSelectionFromReplacedSessionDoesNotRecord() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, llm, scope, fixtureBinding())
        try {
            controller.load()
            val document = controller.readerDocument!!
            val vino = document.tokens.first { it.normalized == "vino" }
            val comio = document.tokens.first { it.normalized == "comió" }
            controller.onTokenTap(vino, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Multiple }
            val oldLookup = controller.lookup as LookupUi.Multiple
            val oldCandidate = oldLookup.entry.candidates.first()
            controller.onTokenTap(comio, 2L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            val current = controller.lookup as LookupUi.Success
            controller.acknowledgeDisplayed(current.sessionId, current.displayVersion)
            waitFor { repository.history().size == 1 }
            controller.selectCandidate(
                oldLookup.sessionId,
                oldLookup.displayVersion,
                oldCandidate.candidateKey,
            )
            delay(200)
            assertEquals(1, repository.history().size)
            assertEquals(
                0,
                database.readableDatabase.rawQuery(
                    "SELECT COUNT(*) FROM lookup_events WHERE resolution_source='USER_SELECTED'",
                    null,
                ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else -1 },
            )
        } finally {
            controller.close()
            llm.close()
        }
    }

    @Test
    fun offlineTranslateSentenceKeepsItsSeparateAction() = runBlocking {
        val offlineLlm = MockReaderCloud(initialOnline = false).coordinator
        offlineLlm.saveKey("sk-test-offline-only")
        val id = importSample()
        val controller = ReaderController(id, repository, offlineLlm, scope, fixtureBinding())
        try {
            controller.load()
            val comio = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            controller.onTokenTap(comio, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            controller.openCard()
            controller.translateSentence()
            waitFor { controller.ai is AiUi.Error }
            val error = controller.ai as AiUi.Error
            assertEquals(AiAction.TRANSLATE, error.action)
            assertTrue(error.message.contains("internet", ignoreCase = true))
            assertEquals(0, repository.history().size)
        } finally {
            offlineLlm.deleteKey()
            controller.close()
            offlineLlm.close()
        }
    }

    @Test
    fun networkStatusPermissionFailureAndMissingServiceFailClosed() {
        val denied = object : ContextWrapper(context) {
            override fun getSystemService(name: String): Any? {
                if (name == Context.CONNECTIVITY_SERVICE) throw SecurityException("denied")
                return super.getSystemService(name)
            }
        }
        val deniedSnapshot = NetworkStatus.snapshot(denied)
        assertFalse(deniedSnapshot.hasValidatedInternet)
        assertTrue(deniedSnapshot.unknown)
        assertEquals("SecurityException", deniedSnapshot.error)

        val missing = object : ContextWrapper(context) {
            override fun getSystemService(name: String): Any? =
                if (name == Context.CONNECTIVITY_SERVICE) null else super.getSystemService(name)
        }
        val missingSnapshot = NetworkStatus.snapshot(missing)
        assertFalse(missingSnapshot.hasValidatedInternet)
        assertTrue(missingSnapshot.unknown)
        assertEquals("ConnectivityManager unavailable", missingSnapshot.error)
    }

    @Test
    fun airplaneModeSnapshotIsOfflineWhenEmulatorIsInAirplaneMode() {
        val airplane = Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
        Assume.assumeTrue("airplane mode is not enabled on this device", airplane)
        val snapshot = NetworkStatus.snapshot(context)
        assertFalse("airplane mode must not report validated internet: ${snapshot.forLog()}", snapshot.hasValidatedInternet)
    }

    @Test
    fun missingKeyReturnsExplicitConfigurationErrorAndKeepsItsAction() = runBlocking {
        val llm = LlmCoordinator(context)
        llm.deleteKey()
        val id = importSample()
        val controller = ReaderController(id, repository, llm, scope, fixtureBinding())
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
        }
    }

    @Test
    fun missingWordNeverCreatesHistory() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importSample()
        val controller = ReaderController(id, repository, llm, scope, fixtureBinding())
        try {
            controller.load()
            val guagua = controller.readerDocument!!.tokens.first { it.normalized == "guagua" }
            controller.onTokenTap(guagua, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Missing }
            controller.acknowledgeDisplayed("anything", 0)
            delay(250)
            assertEquals(0, repository.history().size)
            assertEquals(0, controller.highlights.size)
        } finally {
            controller.close()
            llm.close()
        }
    }

    @Test
    fun contextLoadPublishesOnlyAnExactTokenAnchorFromTheSameModel() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importText(
            "La casa estaba vacía y el jardín dormía.\n\n" +
                "Vi la ventana abierta desde la calle.\n\n" +
                "Después volví al trabajo.",
        )
        val request = recordContextRequest(id, "ventana", blockIndex = 1)
        val controller = ReaderController(
            id, repository, llm, scope, fixtureBinding(), contextRequest = request,
        )
        try {
            assertTrue(controller.load())
            assertEquals(1, controller.pendingAnchor?.paragraphIndex)
            assertEquals(request.identity.blockId, controller.pendingAnchor?.blockId)
            val start = request.identity.sentenceStartUtf16 + "Vi la ".length
            assertEquals(start, controller.pendingAnchor?.offsetInBlockUtf16)
            assertNotNull(controller.document)
            assertNotNull(controller.readerDocument)
            assertNull(controller.error)
        } finally {
            controller.close()
            llm.close()
        }

        // The same committed event with a wrong derived sentence must publish nothing:
        // the target is checked against the single loaded Reader model, not trusted.
        val corrupted = request.copy(
            identity = request.identity.copy(
                sentenceEndUtf16 = request.identity.sentenceEndUtf16 + 1,
            ),
        )
        val rejectedLlm = LlmCoordinator(context)
        val rejected = ReaderController(
            id, repository, rejectedLlm, scope, fixtureBinding(), contextRequest = corrupted,
        )
        try {
            assertFalse(rejected.load())
            assertNotNull("the card needs an actionable reason", rejected.error)
            assertNull("no partial Reader may be published", rejected.document)
            assertNull(rejected.readerDocument)
        } finally {
            rejected.close()
            rejectedLlm.close()
        }
    }

    @Test
    fun passiveContextLoadLeavesProgressAndRecencyUntouchedButNormalLoadDoesNot() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importText(
            "La ventana estava abierta.\n\n" +
                "El jardín dormía junto al río.",
        )
        val request = recordContextRequest(id, "ventana", blockIndex = 0)
        val (_, blocks) = repository.loadDocument(id)!!
        repository.saveProgress(id, blocks.first().blockId, 0, 1, 1, now = 900)
        repository.touchDocument(id, now = 1_500)
        val progressBefore = repository.loadProgress(id)!!
        val openedBefore = repository.loadDocument(id)!!.first.lastOpenedAt

        val inspection = ReaderController(
            id, repository, llm, scope, fixtureBinding(), contextRequest = request,
        )
        try {
            assertTrue(inspection.load())
            assertEquals("the stored row is preserved", progressBefore, repository.loadProgress(id))
            assertEquals("opening for inspection is not recency", openedBefore,
                repository.loadDocument(id)!!.first.lastOpenedAt)
        } finally {
            inspection.close()
            llm.close()
        }

        // A genuine user scroll is reading activity: recency may now move, and the
        // normal save path writes the new anchor.
        val readingLlm = LlmCoordinator(context)
        val reading = ReaderController(
            id, repository, readingLlm, scope, fixtureBinding(), contextRequest = request,
        )
        try {
            assertTrue(reading.load())
            reading.onGenuineUserScroll()
            waitFor {
                repository.loadDocument(id)!!.first.lastOpenedAt != openedBefore
            }
            val target = reading.readerDocument!!.paragraphs[1]
            reading.saveAnchor(ReadingAnchor(1, target.blockId, 4))
            reading.awaitPendingProgress()
            val after = repository.loadProgress(id)!!
            assertEquals(target.blockId, after.anchorBlockId)
            assertEquals(4, after.anchorOffsetUtf16)
        } finally {
            reading.close()
            readingLlm.close()
        }
    }

    @Test
    fun ordinaryLoadStillCreatesTheInitialProgressRowAndRecency() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importText("La ventana estaba abierta.")
        val controller = ReaderController(id, repository, llm, scope, fixtureBinding())
        try {
            assertTrue(controller.load())
            assertNotNull("ordinary open keeps its first-block progress", repository.loadProgress(id))
            assertNotNull("ordinary open keeps last-opened recency",
                repository.loadDocument(id)!!.first.lastOpenedAt)
        } finally {
            controller.close()
            llm.close()
        }
    }

    @Test
    fun awaitAcceptedWritesWaitsForADelayedAdmittedStatusWrite() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importSample()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val gate = object : StatusGate {
            override suspend fun beforeRead(lexicalUnitId: String) = Unit
            override suspend fun beforeWrite(lexicalUnitId: String, status: SavedWordStatus) {
                entered.complete(Unit)
                release.await()
            }
            override suspend fun afterCommit(sessionId: String) = Unit
            override suspend fun afterRead(lexicalUnitId: String, status: SavedWordStatus?) = Unit
            override suspend fun afterStatusPass(sessionId: String) = Unit
        }
        val controller = ReaderController(
            id, repository, llm, scope, fixtureBinding(), statusGate = gate,
        )
        try {
            controller.load()
            val comio = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            controller.onTokenTap(comio, 1L, 500L)
            waitFor { controller.lookup is LookupUi.Success }
            val lookup = controller.lookup as LookupUi.Success
            controller.acknowledgeDisplayed(lookup.sessionId, lookup.displayVersion)
            waitFor { controller.statusActionUnitId != null && controller.wordStatus != null }
            val unitId = requireNotNull(controller.statusActionUnitId)

            controller.setCurrentWordPinned(true)
            waitFor { entered.isCompleted }
            var drained = false
            val drain = launch {
                controller.awaitAcceptedWrites()
                drained = true
            }
            delay(200)
            assertFalse("the barrier must wait for the admitted status write", drained)
            assertEquals(SavedWordStatus.AUTO_TRACKED, repository.savedWordStatus(unitId))

            release.complete(Unit)
            waitFor { drained }
            drain.join()
            assertEquals(SavedWordStatus.PINNED, repository.savedWordStatus(unitId))
        } finally {
            release.complete(Unit)
            controller.close()
            llm.close()
        }
    }

    @Test
    fun awaitPendingProgressWaitsForDelayedAnchorAndRecencyWrites() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importText(
            "La ventana estaba abierta.\n\nEl jardín dormía junto al río.",
        )
        val request = recordContextRequest(id, "ventana", blockIndex = 0)
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val gate = object : ProgressWriteGate {
            override suspend fun beforeWrite(documentId: String) {
                entered.complete(Unit)
                release.await()
            }
        }
        val controller = ReaderController(
            id, repository, llm, scope, fixtureBinding(),
            contextRequest = request, progressGate = gate,
        )
        try {
            assertTrue(controller.load())
            val block = controller.readerDocument!!.paragraphs.first()
            controller.onGenuineUserScroll()
            controller.saveAnchor(ReadingAnchor(0, block.blockId, 2))
            waitFor { entered.isCompleted }

            var drained = false
            val drain = launch {
                controller.awaitPendingProgress()
                drained = true
            }
            delay(200)
            assertFalse("the barrier must wait for anchor and recency", drained)
            assertNull(repository.loadProgress(id))
            assertNull(repository.loadDocument(id)!!.first.lastOpenedAt)

            release.complete(Unit)
            waitFor { drained }
            drain.join()
            val saved = requireNotNull(repository.loadProgress(id))
            assertEquals(block.blockId, saved.anchorBlockId)
            assertEquals(2, saved.anchorOffsetUtf16)
            assertNotNull(repository.loadDocument(id)!!.first.lastOpenedAt)
        } finally {
            release.complete(Unit)
            controller.close()
            llm.close()
        }
    }

    @Test
    fun aDepartingControllerRejectsLateWritesButDrainsTheAcceptedOne() = runBlocking {
        val llm = LlmCoordinator(context)
        val id = importText("La ventana estaba abierta.")
        val request = recordContextRequest(id, "ventana", blockIndex = 0)
        val controller = ReaderController(
            id, repository, llm, scope, fixtureBinding(), contextRequest = request,
        )
        try {
            assertTrue(controller.load())
            val block = controller.readerDocument!!.paragraphs.first()
            val historyBefore = repository.history().size
            // Accepted immediately before departure.
            controller.saveAnchor(ReadingAnchor(0, block.blockId, 1))
            controller.freezeForExit()

            val token = controller.readerDocument!!.tokens.first { it.normalized == "ventana" }
            controller.onTokenTap(token, 1L, 500L)
            controller.saveAnchor(ReadingAnchor(0, block.blockId, 2))
            controller.onGenuineUserScroll()
            delay(250)
            assertEquals("late tap must not commit history", historyBefore, repository.history().size)

            controller.awaitAcceptedWrites()
            val saved = requireNotNull(repository.loadProgress(id))
            assertEquals("late progress callback is refused", 1, saved.anchorOffsetUtf16)
            assertNull(
                "late recency callback is refused",
                repository.loadDocument(id)!!.first.lastOpenedAt,
            )
        } finally {
            controller.close()
            llm.close()
        }
    }

    /**
     * Records one committed resolved lookup in [blockIndex] and returns the exact
     * request a Vocabulary card would build from its representative row.
     */
    private fun recordContextRequest(
        documentId: String,
        surface: String,
        blockIndex: Int,
        now: Long = 1_000,
    ): VocabularyContextRequest {
        val (_, blocks) = repository.loadDocument(documentId)!!
        val block = blocks[blockIndex]
        val start = block.text.indexOf(surface)
        val end = start + surface.length
        val sentence = SentenceSegmenter.boundsAt(block.text, start, end)
        val candidate = LocalDictionaryCandidate(
            candidateKey = "$surface:$blockIndex",
            lexemeUid = "lex:$surface",
            senseUid = "$surface:$blockIndex",
            formUid = "form:$surface",
            lemma = surface,
            normalizedLemma = surface,
            pos = "noun",
            upos = "NOUN",
            gloss = "window",
            dictionaryVersion = "int0-dict-v1",
            rank = 0,
        )
        val eventId = repository.recordDisplayedLookup(
            LookupAcknowledgement(
                sessionId = java.util.UUID.randomUUID().toString(),
                documentId = documentId,
                blockId = block.blockId,
                blockTextHash = CanonicalHash.block(block.text),
                tokenStartUtf16 = start,
                tokenEndUtf16 = end,
                surfaceForm = surface,
                normalizedForm = net.awkay.spanishreader.integration.core.model.SpanishNormalizer.normalize(surface),
                contextSentence = sentence.text,
                dictionaryVersion = candidate.dictionaryVersion,
                displayResolution = LookupResolution.RESOLVED,
                candidates = listOf(
                    LookupCandidateSnapshot(candidate, LexicalIdentity.unitId(candidate)),
                ),
                resultSource = LookupResultSource.LOCAL_DICTIONARY,
                trigger = LookupTrigger.SINGLE_TAP,
                occurredAt = now,
            ),
        )
        return VocabularyContextRequest(
            lexicalUnitId = LexicalIdentity.unitId(candidate),
            eventId = eventId,
            identity = SentenceIdentity(
                documentId = documentId,
                blockId = block.blockId,
                blockTextHash = CanonicalHash.block(block.text),
                sentenceStartUtf16 = sentence.startUtf16,
                sentenceEndUtf16 = sentence.endUtf16,
            ),
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun setAi(controller: ReaderController, value: AiUi) {
        val field = ReaderController::class.java.getDeclaredField("ai\$delegate")
        field.isAccessible = true
        (field.get(controller) as MutableState<AiUi>).value = value
    }

    private fun candidateCore(count: Int = 15): LanguageCore {
        val meanings = (1..count).map { index ->
            LexicalMeaning(
                meaningId = "comer:$index",
                form = "comió",
                lemma = "comer",
                pos = "VERB",
                upos = "VERB",
                translation = "meaning $index",
                sourceId = "test",
                sourceVersion = "1",
                licenseId = "test-only",
            )
        }
        return object : LanguageCore {
            override val version = "test-many-candidates"
            override suspend fun analyze(target: WordTarget): WordAnalysis =
                if (target.normalizedForm == "comió") {
                    WordAnalysis.Ambiguous(target, meanings)
                } else {
                    WordAnalysis.Missing(target, MissingReason.NO_FORM)
                }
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
