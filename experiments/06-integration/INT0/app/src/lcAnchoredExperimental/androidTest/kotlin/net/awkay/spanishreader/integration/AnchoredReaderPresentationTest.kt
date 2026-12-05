package net.awkay.spanishreader.integration

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.LookupResolution
import net.awkay.spanishreader.integration.core.userdb.UserDatabase
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The compact popover and the History/Vocabulary boundary on the real Reader.
 *
 * <p>Each case drives the installed production provider, its queue and the real
 * adapter with a controlled runtime. The popover must show exactly one primary
 * translation: the contextual result while it is available, otherwise the
 * dictionary. Geometry is asserted from the actual Compose bounds, not from the
 * presence of a node.
 */
@RunWith(AndroidJUnit4::class)
class AnchoredReaderPresentationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: UserDatabase
    private lateinit var repository: UserRepository
    private lateinit var llm: LlmCoordinator
    private lateinit var scope: CoroutineScope
    private val controls = ArrayList<ControlledRuntime>()

    private fun install(control: ControlledRuntime): ControlledRuntime {
        controls += control
        AnchoredProcessRuntime.installForTest(control)
        return control
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DB)
        database = UserDatabase(context, DB)
        repository = UserRepository(context, database)
        llm = LlmCoordinator(context)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        AnchoredStartup.install(context as android.app.Application)
    }

    @After
    fun tearDown() {
        controls.forEach { it.openGates() }
        controls.clear()
        AnchoredProcessRuntime.resetForTest()
        scope.cancel()
        repository.close()
        llm.close()
        context.deleteDatabase(DB)
    }

    // ------------------------------------------------------------ quick popover

    @Test
    fun oneTapShowsOnlyTheContextualTranslationAndDoesNotAcknowledgeTheDictionary() =
        runBlocking {
            val control = ControlledRuntime(primary = "ate")
            install(control)
            val controller = controller("El niño comió pan.").also { it.load() }
            val token = controller.readerDocument!!.tokens.first { it.text == "comió" }
            composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }

            composeRule.runOnIdle { controller.onTokenTap(token, 1_000L, 500L) }
            control.awaitStarted()
            assertEquals("the tap alone starts the inference", 1, control.requests.get())
            control.complete()
            composeRule.waitUntil(TIMEOUT) {
                controller.contextualTranslation?.state == "OK" &&
                    controller.lookup is LookupUi.Success
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("quick-popover").assertExists()
            composeRule.onAllNodesWithTag("quick-popover").assertCountEquals(1)
            composeRule.onNodeWithTag("bubble-context-translation").assertExists()
            composeRule.onNodeWithText("ate").assertExists()
            // One primary translation: the dictionary row is not shown beside it.
            composeRule.onAllNodesWithTag("bubble-translation").assertCountEquals(0)
            composeRule.onAllNodesWithText("In context", substring = true).assertCountEquals(0)
            composeRule.onAllNodesWithText("Dictionary", substring = true).assertCountEquals(0)

            val bounds = composeRule.onNodeWithTag("quick-popover").getUnclippedBoundsInRoot()
            val height = bounds.bottom - bounds.top
            val width = bounds.right - bounds.left
            assertTrue("short popover height $height must be 48–56 dp", height in 47.5.dp..56.5.dp)
            assertTrue("popover width $width must be content-sized", width <= 300.dp)

            // The dictionary candidate is not displayed, so it is not acknowledged.
            assertEquals("an Anchored-only popover writes no lookup event",
                0, repository.history().size)
            assertTrue("a contextual-only result creates no Vocabulary row",
                repository.vocabularyEntries().isEmpty())
            controller.close()
        }

    @Test
    fun aLongContextualTranslationStaysWithinTheHeightTarget() = runBlocking {
        val longText = "was just about to leave the house when the telephone rang loudly"
        val control = ControlledRuntime(primary = longText)
        install(control)
        val controller = controller("El niño comió pan.").also { it.load() }
        val token = controller.readerDocument!!.tokens.first { it.text == "comió" }
        composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }

        composeRule.runOnIdle { controller.onTokenTap(token, 1_000L, 500L) }
        control.awaitStarted()
        control.complete()
        composeRule.waitUntil(TIMEOUT) { controller.contextualTranslation?.state == "OK" }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("bubble-context-translation").assertExists()
        val bounds = composeRule.onNodeWithTag("quick-popover").getUnclippedBoundsInRoot()
        val height = bounds.bottom - bounds.top
        assertTrue("long popover height $height must stay <= 96 dp", height <= 96.dp)
        // The full text remains reachable from the card.
        composeRule.onNodeWithTag("bubble-more").performClick()
        composeRule.waitUntil(TIMEOUT) {
            composeRule.onAllNodesWithTag("full-card").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(longText).assertExists()
        controller.close()
    }

    @Test
    fun coldStartUsesOneCompactRowAndNeverBlocksTheDictionary() = runBlocking {
        val control = ControlledRuntime(primary = "ate")
        install(control)
        val controller = controller("El niño comió pan.").also { it.load() }
        val token = controller.readerDocument!!.tokens.first { it.text == "comió" }
        composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }

        composeRule.runOnIdle { controller.onTokenTap(token, 1_000L, 500L) }
        composeRule.waitUntil(TIMEOUT) { controller.lookup is LookupUi.Success }
        control.awaitStarted()
        composeRule.waitForIdle()

        // While the engine warms up the already available dictionary translation is
        // the one row; there is no second loading block.
        composeRule.onNodeWithTag("bubble-translation").assertExists()
        composeRule.onAllNodesWithTag("bubble-context-loading").assertCountEquals(0)
        composeRule.onAllNodesWithTag("bubble-context-translation").assertCountEquals(0)
        val loadingBounds = composeRule.onNodeWithTag("quick-popover")
            .getUnclippedBoundsInRoot()
        assertTrue(
            "loading popover height must stay compact",
            loadingBounds.bottom - loadingBounds.top <= 56.dp,
        )

        control.complete()
        composeRule.waitUntil(TIMEOUT) { controller.contextualTranslation?.state == "OK" }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bubble-context-translation").assertExists()
        composeRule.onAllNodesWithTag("bubble-translation").assertCountEquals(0)
        controller.close()
    }

    @Test
    fun coldStartWithNoDictionaryShowsOneCompactLoadingRow() = runBlocking {
        val control = ControlledRuntime(primary = "bus")
        install(control)
        val controller = controller("La guagua llegó tarde.").also { it.load() }
        val token = controller.readerDocument!!.tokens.first { it.text == "guagua" }
        composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }

        composeRule.runOnIdle { controller.onTokenTap(token, 1_000L, 500L) }
        control.awaitStarted()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("bubble-context-loading").assertExists()
        composeRule.onAllNodesWithTag("bubble-translation").assertCountEquals(0)
        val bounds = composeRule.onNodeWithTag("quick-popover").getUnclippedBoundsInRoot()
        assertTrue(
            "loading row height ${bounds.bottom - bounds.top} must be 48–56 dp",
            bounds.bottom - bounds.top in 47.5.dp..56.5.dp,
        )
        control.complete()
        controller.close()
    }

    @Test
    fun abstainFallsBackToTheCompactDictionaryTranslationWithoutHeaders() = runBlocking {
        val control = ControlledRuntime(abstain = true)
        install(control)
        val controller = controller("El niño comió pan.").also { it.load() }
        val token = controller.readerDocument!!.tokens.first { it.text == "comió" }
        composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }

        composeRule.runOnIdle { controller.onTokenTap(token, 1_000L, 500L) }
        control.awaitStarted()
        control.complete()
        composeRule.waitUntil(TIMEOUT) {
            controller.contextualTranslation?.state == "ABSTAIN" &&
                controller.lookup is LookupUi.Success
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("bubble-translation").assertExists()
        composeRule.onNodeWithText("ate (preterite of comer)").assertExists()
        composeRule.onAllNodesWithTag("bubble-context-translation").assertCountEquals(0)
        composeRule.onAllNodesWithTag("bubble-no-translation").assertCountEquals(0)
        val bounds = composeRule.onNodeWithTag("quick-popover").getUnclippedBoundsInRoot()
        assertTrue(
            "fallback popover height must stay compact",
            bounds.bottom - bounds.top in 47.5.dp..56.5.dp,
        )
        // The fallback dictionary really is shown, so the accepted visibility-based
        // acknowledgement still runs.
        waitFor { repository.history().size == 1 }
        controller.close()
    }

    @Test
    fun multipleFallbackShowsOnlyTheFirstCandidateAndKeepsAmbiguity() = runBlocking {
        val control = ControlledRuntime(abstain = true)
        install(control)
        val controller = controller("Bebimos vino tinto.").also { it.load() }
        val token = controller.readerDocument!!.tokens.first { it.text == "vino" }
        composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }

        composeRule.runOnIdle { controller.onTokenTap(token, 1_000L, 500L) }
        control.awaitStarted()
        control.complete()
        composeRule.waitUntil(TIMEOUT) {
            controller.contextualTranslation?.state == "ABSTAIN" &&
                controller.lookup is LookupUi.Multiple
        }
        composeRule.waitForIdle()

        // Exactly one ranked meaning is shown; no candidate list and no "more".
        composeRule.onNodeWithTag("bubble-translation").assertExists()
        composeRule.onAllNodesWithTag("bubble-candidate-0").assertCountEquals(0)
        composeRule.onAllNodesWithTag("bubble-candidate-1").assertCountEquals(0)
        composeRule.onNodeWithText("wine").assertExists()

        waitFor { repository.history().size == 1 }
        assertEquals("showing the first candidate must not resolve it",
            LookupResolution.AMBIGUOUS, repository.history().single().resolution)

        // The full card exposes the explicit choice and keeps one event.
        composeRule.onNodeWithContentDescription("Show full card, choose another meaning")
            .performClick()
        composeRule.waitUntil(TIMEOUT) {
            composeRule.onAllNodesWithTag("full-card").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("full-card-candidate-0").assertCountEquals(1)
        composeRule.onAllNodesWithTag("full-card-candidate-1").assertCountEquals(1)
        assertEquals("reopening does not duplicate the event", 1, repository.history().size)
        assertEquals("one gesture, one inference", 1, control.requests.get())
        controller.close()
    }

    @Test
    fun neitherMechanismShowsOneShortMessageWithoutCodes() = runBlocking {
        val control = ControlledRuntime(abstain = true)
        install(control)
        val controller = controller("La guagua llegó tarde.").also { it.load() }
        val token = controller.readerDocument!!.tokens.first { it.text == "guagua" }
        composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }

        composeRule.runOnIdle { controller.onTokenTap(token, 1_000L, 500L) }
        control.awaitStarted()
        control.complete()
        composeRule.waitUntil(TIMEOUT) {
            controller.contextualTranslation?.state == "ABSTAIN" &&
                controller.lookup is LookupUi.Missing
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("bubble-no-translation").assertExists()
        composeRule.onNodeWithText("No translation available.").assertExists()
        composeRule.onAllNodesWithText("ABSTAIN", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("ANCHORED_", substring = true).assertCountEquals(0)
        controller.close()
    }

    @Test
    fun anEngineFailureLeavesTheCompactDictionaryFallbackWorking() = runBlocking {
        val control = ControlledRuntime(analyzeFailure = "alignment unavailable")
        install(control)
        val controller = controller("El niño comió pan.").also { it.load() }
        val token = controller.readerDocument!!.tokens.first { it.text == "comió" }
        composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }

        composeRule.runOnIdle { controller.onTokenTap(token, 1_000L, 500L) }
        control.awaitStarted()
        control.complete()
        composeRule.waitUntil(TIMEOUT) {
            (controller.contextualTranslation?.state == "ERROR" ||
                controller.contextualTranslation?.state == "UNAVAILABLE") &&
                controller.lookup is LookupUi.Success
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("bubble-translation").assertExists()
        composeRule.onAllNodesWithText("alignment unavailable").assertCountEquals(0)
        composeRule.onAllNodesWithTag("bubble-no-translation").assertCountEquals(0)
        controller.close()
    }

    // --------------------------------------------------------------- full card

    @Test
    fun theFullCardShowsTheMultiwordContextFirstAndKeepsTheDictionaryBlock() =
        runBlocking {
            val block = "Cuando llegué, acababa de salir."
            val control = ControlledRuntime(multiwordSuffix = " de", primary = "had just")
            install(control)
            val controller = controller(block).also { it.load() }
            val tokens = controller.readerDocument!!.tokens
            val token = tokens.first { it.text == "acababa" }
            composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }

            composeRule.runOnIdle { controller.onTokenTap(token, 1_000L, 500L) }
            control.awaitStarted()
            control.complete()
            composeRule.waitUntil(TIMEOUT) { controller.contextualTranslation?.state == "OK" }
            composeRule.onNodeWithTag("bubble-context-translation").assertExists()
            composeRule.onNodeWithTag("bubble-more").performClick()
            composeRule.waitUntil(TIMEOUT) {
                composeRule.onAllNodesWithTag("full-card").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("full-card-context-translation").assertExists()
            composeRule.onNodeWithText("had just").assertExists()
            composeRule.onNodeWithTag("full-card-context-source").assertExists()
            composeRule.onNodeWithText("acababa de").assertExists()
            composeRule.onAllNodesWithText("Anchored experimental", substring = true)
                .assertCountEquals(0)
            composeRule.onAllNodesWithText("baseline OK", substring = true).assertCountEquals(0)
            composeRule.onAllNodesWithText("span extended", substring = true).assertCountEquals(0)
            composeRule.onAllNodesWithText("Request context translation", substring = true)
                .assertCountEquals(0)
            assertEquals("one gesture, one inference", 1, control.requests.get())
            controller.close()
        }

    @Test
    fun openingTheFullCardUsesTheStandardDictionaryAcknowledgementOnce() = runBlocking {
        val control = ControlledRuntime(primary = "ate")
        install(control)
        val controller = controller("El niño comió pan.").also { it.load() }
        val token = controller.readerDocument!!.tokens.first { it.text == "comió" }
        composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }

        composeRule.runOnIdle { controller.onTokenTap(token, 1_000L, 500L) }
        control.awaitStarted()
        control.complete()
        composeRule.waitUntil(TIMEOUT) { controller.contextualTranslation?.state == "OK" }
        assertEquals("hidden dictionary not acknowledged yet", 0, repository.history().size)

        composeRule.onNodeWithTag("bubble-more").performClick()
        composeRule.waitUntil(TIMEOUT) {
            composeRule.onAllNodesWithTag("full-card").fetchSemanticsNodes().isNotEmpty()
        }
        waitFor { repository.history().size == 1 }
        assertEquals("the displayed dictionary result is acknowledged once",
            LookupResolution.RESOLVED, repository.history().single().resolution)
        // Reopening the same session through the popover cannot add a second event.
        composeRule.runOnIdle { controller.closeCard() }
        composeRule.waitUntil(TIMEOUT) { !controller.cardVisible }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bubble-more").performClick()
        composeRule.waitUntil(TIMEOUT) {
            composeRule.onAllNodesWithTag("full-card").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        assertEquals("reopening does not duplicate the event", 1, repository.history().size)
        assertEquals("opening the card repeats no inference", 1, control.requests.get())
        controller.close()
    }

    @Test
    fun fontScale15KeepsTheExpandActionReachable() = runBlocking {
        val control = ControlledRuntime(primary = "ate")
        install(control)
        val controller = controller("El niño comió pan.").also { it.load() }
        val token = controller.readerDocument!!.tokens.first { it.text == "comió" }
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale = 1.5f),
            ) {
                ReaderScreen(controller, onBack = {}, onSettings = {})
            }
        }

        composeRule.runOnIdle { controller.onTokenTap(token, 1_000L, 500L) }
        control.awaitStarted()
        control.complete()
        composeRule.waitUntil(TIMEOUT) { controller.contextualTranslation?.state == "OK" }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("bubble-more").assertExists()
        composeRule.onNodeWithTag("bubble-more").assertIsDisplayed()
        val bounds = composeRule.onNodeWithTag("quick-popover").getUnclippedBoundsInRoot()
        assertTrue("font-scale popover stays bounded",
            bounds.bottom - bounds.top <= 96.dp)
        controller.close()
    }

    @Test
    fun wordsAtTheTopAndBottomBothGetTheSameCompactSurface() = runBlocking {
        val paragraphs = (1..24).joinToString("\n\n") {
            "Párrafo $it con una ventana abierta y un niño que come pan."
        }
        val control = ControlledRuntime(primary = "window")
        install(control)
        val controller = controller(paragraphs).also { it.load() }
        composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }

        val first = controller.readerDocument!!.tokens.first {
            it.blockIndex == 0 && it.text == "ventana"
        }
        composeRule.runOnIdle { controller.onTokenTap(first, 1_000L, 500L) }
        control.awaitStarted()
        control.complete()
        composeRule.waitUntil(TIMEOUT) { controller.contextualTranslation?.state == "OK" }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick-popover").assertExists()
        assertTrue(
            "top-word popover stays compact",
            composeRule.onNodeWithTag("quick-popover").getUnclippedBoundsInRoot().let {
                it.bottom - it.top
            } <= 96.dp,
        )
        controller.closeCard()

        val lastParagraph = controller.readerDocument!!.paragraphs.last().index
        composeRule.onNodeWithTag("reader-list")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("reader-paragraph-$lastParagraph"))
        composeRule.waitForIdle()
        val last = controller.readerDocument!!.tokens.first {
            it.blockIndex == lastParagraph && it.text == "ventana"
        }
        composeRule.runOnIdle { controller.onTokenTap(last, 9_000L, 500L) }
        control.awaitStarted()
        control.complete()
        composeRule.waitUntil(TIMEOUT) { controller.contextualTranslation?.state == "OK" }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick-popover").assertExists()
        composeRule.onNodeWithTag("bubble-more").assertIsDisplayed()
        assertTrue(
            "bottom-word popover stays compact",
            composeRule.onNodeWithTag("quick-popover").getUnclippedBoundsInRoot().let {
                it.bottom - it.top
            } <= 96.dp,
        )
        controller.close()
    }

    // ---------------------------------------------------------------- helpers

    private suspend fun waitFor(condition: () -> Boolean) {
        val end = System.currentTimeMillis() + TIMEOUT
        while (!condition()) {
            if (System.currentTimeMillis() > end) error("condition not met in ${TIMEOUT}ms")
            delay(20)
        }
    }

    private fun controller(text: String): ReaderController {
        val document = (TxtImporter.importText(text, "presentation.txt") as ImportResult.Success)
            .document
        val id = repository.importDocument(document, DocumentSourceKind.PASTE, now = 1_000)
        return ReaderController(
            id,
            repository,
            llm,
            scope,
            fixtureBinding(),
            autoContextTranslation = true,
        )
    }

    /** A controlled runtime with explicit start/finish gates; never sleeps. */
    private class ControlledRuntime(
        private val primary: String = "window",
        private val analyzeFailure: String? = null,
        private val abstain: Boolean = false,
        private val multiwordSuffix: String? = null,
    ) : AnchoredRuntime {
        val requests = AtomicInteger()
        private val started = CompletableDeferred<Unit>()
        private val finish = CompletableDeferred<Unit>()
        private val finished = AtomicInteger()

        fun awaitStarted() = runBlocking {
            withTimeoutOrNull(60_000) { started.await() }
                ?: error("the runtime never started")
        }

        fun complete() = finish.complete(Unit)

        fun openGates() {
            finish.complete(Unit)
            started.complete(Unit)
        }

        override fun unavailableReason(): String? = null

        override suspend fun analyze(
            contextText: String,
            tapStart: Int,
            tapEnd: Int,
            isStillWanted: () -> Boolean,
        ): AnchoredRuntime.Observation {
            requests.incrementAndGet()
            started.complete(Unit)
            finish.await()
            finished.incrementAndGet()
            analyzeFailure?.let { return AnchoredRuntime.Observation.Unavailable(it) }
            if (!isStillWanted()) return AnchoredRuntime.Observation.Dropped
            val sourceEnd = tapEnd + (multiwordSuffix?.length ?: 0)
            val form = contextText.substring(tapStart, sourceEnd)
            val kind = if (multiwordSuffix != null) "MULTIWORD" else "WORD"
            val selection = if (multiwordSuffix != null) "EXPRESSION_SELECTED" else "TAP_ONLY"
            if (abstain) {
                return AnchoredRuntime.Observation.Ready(
                    AnchoredRuntime.Outcome(
                        status = "ABSTAIN",
                        reason = "ANCHORED_ABSTAIN_FOR_TEST",
                        detectedForm = form,
                        detectedKind = kind,
                        selectionStatus = selection,
                        sourceSegments = listOf(intArrayOf(tapStart, sourceEnd)),
                        primary = null,
                        targetText = null,
                        targetSegments = emptyList(),
                        baselineStatus = "ABSTAIN",
                        baselinePrimary = null,
                        attempted = true,
                        changedPrimary = false,
                    ),
                    "test",
                )
            }
            val target = "The word means $primary."
            val start = target.indexOf(primary).coerceAtLeast(0)
            return AnchoredRuntime.Observation.Ready(
                AnchoredRuntime.Outcome(
                    status = "OK",
                    reason = null,
                    detectedForm = form,
                    detectedKind = kind,
                    selectionStatus = selection,
                    sourceSegments = listOf(intArrayOf(tapStart, sourceEnd)),
                    primary = primary,
                    targetText = target,
                    targetSegments = listOf(
                        intArrayOf(start, (start + primary.length).coerceAtMost(target.length)),
                    ),
                    baselineStatus = "OK",
                    baselinePrimary = primary,
                    attempted = true,
                    changedPrimary = false,
                ),
                "test",
            )
        }
    }

    private companion object {
        const val DB = "anchored-presentation.db"
        const val TIMEOUT = 120_000L
    }
}
