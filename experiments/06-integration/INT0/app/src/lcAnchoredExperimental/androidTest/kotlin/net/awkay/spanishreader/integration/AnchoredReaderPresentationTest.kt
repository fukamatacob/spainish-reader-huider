package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.userdb.HistoryDisplayPart
import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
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
 * R01 presentation policy on the real Reader surfaces.
 *
 * <p>These compose [ReaderScreen] against the installed production provider, its
 * real queue and the real adapter, with a controlled runtime. The runtime decides
 * the outcome, so every state (OK, ABSTAIN, ERROR, multiword) is exercised through
 * the same consumer path the owner uses: an ordinary tap, the single quick popover
 * and the full card.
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

    /** Installs a controlled runtime as the process instance and tracks its gate. */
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
        // A failed assertion may leave a controlled runtime holding the queue's
        // single running slot; release every gate so the next test starts clean.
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
    fun aLegacyMissingTapStillShowsTheContextualTranslationInTheOnePopover() = runBlocking {
        val control = ControlledRuntime()
        install(control)
        val controller = controller("La guagua llegó tarde.").also { it.load() }
        val token = controller.readerDocument!!.tokens.first { it.text == "guagua" }
        composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }

        composeRule.runOnIdle { controller.onTokenTap(token, 1_000L, 500L) }
        control.awaitStarted()
        assertEquals("the tap alone starts the inference", 1, control.requests.get())
        control.complete()
        composeRule.waitUntil(TIMEOUT) {
            controller.contextualTranslation?.state == "OK" &&
                controller.lookup is LookupUi.Missing
        }

        composeRule.onNodeWithTag("quick-popover").assertExists()
        composeRule.onAllNodesWithTag("quick-popover").assertCountEquals(1)
        composeRule.onNodeWithTag("bubble-context-translation").assertExists()
        composeRule.onNodeWithText("bus").assertExists()
        // The no-result dictionary must not replace the contextual translation.
        composeRule.onAllNodesWithTag("bubble-no-translation").assertCountEquals(0)
        composeRule.waitUntil(TIMEOUT) { repository.history().size == 1 }
        val record = repository.history().single()
        assertEquals(HistoryDisplayPart.CONTEXTUAL, record.displays.single().part)
        assertEquals("bus", record.displays.single().gloss)
        assertTrue(repository.vocabularyEntries().isEmpty())
        composeRule.onNodeWithTag("bubble-more").performClick()
        composeRule.onNodeWithTag("full-card-context-translation").assertExists()
        composeRule.runOnIdle { controller.freezeForExit() }
        controller.awaitAcceptedWrites()
        assertEquals(listOf(record), repository.history())
    }

    @Test
    fun theDictionaryStaysVisibleWhileTheContextIsStillLoading() = runBlocking {
        val control = ControlledRuntime()
        install(control)
        val controller = controller("El niño comió pan.").also { it.load() }
        val token = controller.readerDocument!!.tokens.first { it.text == "comió" }
        composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }

        composeRule.runOnIdle { controller.onTokenTap(token, 1_000L, 500L) }
        composeRule.waitUntil(TIMEOUT) { controller.lookup is LookupUi.Success }
        control.awaitStarted()
        composeRule.waitForIdle()

        // Legacy resolved; the contextual row is a compact indicator below it.
        composeRule.onNodeWithTag("bubble-translation").assertExists()
        composeRule.onNodeWithTag("bubble-context-loading").assertExists()
        composeRule.onNodeWithTag("bubble-context-translation").assertDoesNotExist()
        composeRule.onAllNodesWithTag("full-card").assertCountEquals(0)

        composeRule.waitUntil(TIMEOUT) { repository.history().singleOrNull()?.displays?.size == 1 }
        val first = repository.history().single()
        assertEquals(HistoryDisplayPart.DICTIONARY, first.displays.single().part)
        control.complete()
        composeRule.waitUntil(TIMEOUT) { controller.contextualTranslation?.state == "OK" }
        composeRule.onNodeWithTag("bubble-context-translation").assertExists()
        composeRule.onNodeWithTag("bubble-translation").assertExists()
        composeRule.waitUntil(TIMEOUT) { repository.history().singleOrNull()?.displays?.size == 2 }
        val combined = repository.history().single()
        assertEquals(first.id, combined.id)
        assertEquals(first.displays.single(), combined.displays.first())
        assertEquals(HistoryDisplayPart.CONTEXTUAL, combined.displays.last().part)
        controller.close()
    }

    @Test
    fun bothMechanismsEmptyProduceOneClearMessageAndNoCodes() = runBlocking {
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

        composeRule.onNodeWithTag("bubble-no-translation").assertExists()
        composeRule.onAllNodesWithTag("bubble-context-translation").assertCountEquals(0)
        composeRule.onAllNodesWithText("ABSTAIN", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("ANCHORED_", substring = true).assertCountEquals(0)
        assertTrue(repository.history().isEmpty())
        controller.close()
    }

    @Test
    fun anAbstainedContextKeepsTheLegacyDictionaryRow() = runBlocking {
        val control = ControlledRuntime(abstain = true)
        install(control)
        val controller = controller("El niño comió pan.").also { it.load() }
        val token = controller.readerDocument!!.tokens.first { it.text == "comió" }
        composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }

        composeRule.runOnIdle { controller.onTokenTap(token, 1_000L, 500L) }
        composeRule.waitUntil(TIMEOUT) { controller.lookup is LookupUi.Success }
        control.awaitStarted()
        control.complete()
        composeRule.waitUntil(TIMEOUT) { controller.contextualTranslation?.state == "ABSTAIN" }

        composeRule.onNodeWithTag("bubble-translation").assertExists()
        composeRule.onAllNodesWithTag("bubble-context-translation").assertCountEquals(0)
        composeRule.onAllNodesWithTag("bubble-no-translation").assertCountEquals(0)
        controller.close()
    }

    @Test
    fun anEngineFailureLeavesTheLegacyPopoverWorking() = runBlocking {
        val control = ControlledRuntime(analyzeFailure = "alignment unavailable")
        install(control)
        val controller = controller("El niño comió pan.").also { it.load() }
        val token = controller.readerDocument!!.tokens.first { it.text == "comió" }
        composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }

        composeRule.runOnIdle { controller.onTokenTap(token, 1_000L, 500L) }
        composeRule.waitUntil(TIMEOUT) { controller.lookup is LookupUi.Success }
        control.awaitStarted()
        control.complete()
        composeRule.waitUntil(TIMEOUT) {
            controller.contextualTranslation?.state == "ERROR" ||
                controller.contextualTranslation?.state == "UNAVAILABLE"
        }

        composeRule.onNodeWithTag("bubble-translation").assertExists()
        composeRule.onAllNodesWithTag("bubble-context-translation").assertCountEquals(0)
        composeRule.onAllNodesWithTag("bubble-no-translation").assertCountEquals(0)
        composeRule.onAllNodesWithText("alignment unavailable").assertCountEquals(0)
        controller.close()
    }

    // --------------------------------------------------------------- full card

    @Test
    fun theFullCardShowsTheMultiwordContextFirstAndHidesTechnicalDetail() = runBlocking {
        val block = "Cuando llegué, acababa de salir."
        val control = ControlledRuntime(multiword = " de")
        install(control)
        val controller = controller(block).also { it.load() }
        val token = controller.readerDocument!!.tokens.first { it.text == "acababa" }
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
        composeRule.onNodeWithText("was just").assertExists()
        composeRule.onNodeWithTag("full-card-context-source").assertExists()
        composeRule.onNodeWithText("acababa de").assertExists()
        // The dictionary produced nothing, so there is no empty Dictionary block.
        composeRule.onAllNodesWithTag("full-card-dictionary-label").assertCountEquals(0)

        // Internal diagnostics never reach the user view.
        composeRule.onAllNodesWithText("Anchored experimental", substring = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithText("baseline OK", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("span extended", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("EXPRESSION_SELECTED", substring = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithText("TAP_ONLY", substring = true).assertCountEquals(0)
        // The manual trigger is gone: the card only displays the tap's result.
        composeRule.onAllNodesWithText("Request context translation", substring = true)
            .assertCountEquals(0)

        // Opening the card did not run a second inference.
        assertEquals("one gesture, one inference", 1, control.requests.get())
        controller.close()
    }

    @Test
    fun theFullCardKeepsTheDictionaryInItsOwnBlockBelowTheContext() = runBlocking {
        val control = ControlledRuntime()
        install(control)
        val controller = controller("El niño comió pan.").also { it.load() }
        val token = controller.readerDocument!!.tokens.first { it.text == "comió" }
        composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }

        composeRule.runOnIdle { controller.onTokenTap(token, 1_000L, 500L) }
        composeRule.waitUntil(TIMEOUT) { controller.lookup is LookupUi.Success }
        control.awaitStarted()
        control.complete()
        composeRule.waitUntil(TIMEOUT) { controller.contextualTranslation?.state == "OK" }

        composeRule.onNodeWithTag("bubble-more").performClick()
        composeRule.waitUntil(TIMEOUT) {
            composeRule.onAllNodesWithTag("full-card").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("full-card-context-translation").assertExists()
        composeRule.onNodeWithTag("full-card-dictionary-label").assertExists()
        composeRule.onNodeWithText("ate (preterite of comer)").assertExists()
        assertEquals("opening the card repeats nothing", 1, control.requests.get())
        controller.close()
    }

    @Test
    fun closingTheCardRestoresTheReadersOwnSelectionState() = runBlocking {
        val control = ControlledRuntime()
        install(control)
        val controller = controller("La ventana está abierta.").also { it.load() }
        val token = controller.readerDocument!!.tokens.first { it.text == "ventana" }
        composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }

        composeRule.runOnIdle { controller.onTokenTap(token, 1_000L, 500L) }
        control.awaitStarted()
        control.complete()
        composeRule.waitUntil(TIMEOUT) { controller.contextualTranslation?.state == "OK" }
        composeRule.onNodeWithTag("bubble-more").performClick()
        composeRule.waitUntil(TIMEOUT) {
            composeRule.onAllNodesWithTag("full-card").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("Close card").performClick()
        composeRule.waitUntil(TIMEOUT) { !controller.cardVisible }
        composeRule.waitForIdle()

        // The accepted Reader clears its gesture on card close; the experimental
        // view and the multiword span must go with it and leave nothing behind.
        assertNull("the accepted selection is not resurrected", controller.selection)
        assertNull(controller.contextualTranslation)
        assertNull(controller.contextualSourceSpan)
        composeRule.onAllNodesWithTag("quick-popover").assertCountEquals(0)
        composeRule.onAllNodesWithTag("full-card").assertCountEquals(0)
        controller.close()
    }

    // ---------------------------------------------------------------- helpers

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

    /** A controlled runtime with explicit start and finish gates; never sleeps. */
    private class ControlledRuntime(
        private val analyzeFailure: String? = null,
        private val abstain: Boolean = false,
        private val multiword: String? = null,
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

        /** Test teardown: never leave the queue holding a blocked runtime. */
        fun openGates() {
            finish.complete(Unit)
            started.complete(Unit)
        }

        fun awaitFinished() = runBlocking {
            withTimeoutOrNull(60_000) {
                while (finished.get() == 0) kotlinx.coroutines.delay(10)
            } ?: error("the runtime never finished")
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
            val sourceEnd = tapEnd + (multiword?.length ?: 0)
            val form = contextText.substring(tapStart, sourceEnd)
            val kind = if (multiword != null) "MULTIWORD" else "WORD"
            val status = if (multiword != null) "EXPRESSION_SELECTED" else "TAP_ONLY"
            if (abstain) {
                return AnchoredRuntime.Observation.Ready(
                    AnchoredRuntime.Outcome(
                        status = "ABSTAIN",
                        reason = "ANCHORED_ABSTAIN_FOR_TEST",
                        detectedForm = form,
                        detectedKind = kind,
                        selectionStatus = status,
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
            val primary = multiword?.let { "was just" }
                ?: if (form == "guagua") "bus" else "ate"
            val target = when (primary) {
                "was just" -> "She was just leaving."
                "bus" -> "The bus arrives."
                else -> "The child ate bread."
            }
            val start = target.indexOf(primary)
            return AnchoredRuntime.Observation.Ready(
                AnchoredRuntime.Outcome(
                    status = "OK",
                    reason = null,
                    detectedForm = form,
                    detectedKind = kind,
                    selectionStatus = status,
                    sourceSegments = listOf(intArrayOf(tapStart, sourceEnd)),
                    primary = primary,
                    targetText = target,
                    targetSegments = listOf(intArrayOf(start, start + primary.length)),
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
