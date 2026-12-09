package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.userdb.LearningUnitRef
import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus
import net.awkay.spanishreader.integration.core.userdb.HistoryDisplayPart
import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import net.awkay.spanishreader.integration.core.reader.ReaderToken
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.UserDatabase
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The minimal owner smoke on the real engine: ordinary word, multiword
 * expression, ABSTAIN, and the screenshots of both surfaces.
 *
 * <p>It uses the resident runtime with the accepted models and the real English
 * pack, drives the ordinary tap (no explicit request), and captures the quick
 * popover and the full card exactly as the owner sees them. The engine's own
 * counters prove that opening the card runs no second inference.
 */
@RunWith(AndroidJUnit4::class)
class AnchoredOwnerSmokeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: UserDatabase
    private lateinit var repository: UserRepository
    private lateinit var llm: LlmCoordinator
    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DB)
        database = UserDatabase(context, DB)
        repository = UserRepository(context, database)
        llm = LlmCoordinator(context)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        AnchoredStartup.install(context as android.app.Application)
        AnchoredProcessRuntime.resetForTest()
    }

    @After
    fun tearDown() {
        // The owner smoke loads the real resident engine. Release it here so the
        // process does not carry ~450 MB of mapped models into unrelated tests;
        // terminal release is the same action the owner's teardown performs.
        runBlocking { AnchoredProcessRuntime.release() }
        AnchoredProcessRuntime.resetForTest()
        scope.cancel()
        repository.close()
        llm.close()
        context.deleteDatabase(DB)
    }

    @Test
    fun ownerSmokeOrdinaryWordMultiwordAndAbstain() = runBlocking {
        val binding = (context as IntegrationApplication).container.lexicalLookupBinding
        assertTrue("the real English pack must be present", binding != null)
        val controller = controller(binding).also { it.load() }
        val runtime = AnchoredProcessRuntime.runtime {
            EngineAnchoredRuntime(application())
        } as EngineAnchoredRuntime
        composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }

        // 1. An ordinary word: the real dictionary and the context translation
        //    both arrive from one ordinary tap, in the one popover.
        val comio = controller.readerDocument!!.tokens.first { it.text == "comió" }
        val wordStart = runtime.measurements()
        val coldMs = tapAndAwait(controller, comio)
        val wordEnd = runtime.measurements()
        val legacy = controller.lookup as? LookupUi.Success
        assertTrue("the real dictionary must resolve comió", legacy != null)
        val wordView = controller.contextualTranslation
        assertEquals("OK", wordView?.state)
        assertEquals("the tap ran one inference", 1, wordEnd.bergamotRequests - wordStart.bergamotRequests)
        assertEquals(1, wordEnd.onnxSessionRuns - wordStart.onnxSessionRuns)
        assertTrue("the first tap loaded the runtime", wordEnd.coldInitMs > 0)
        record(
            "WORD",
            "state=${wordView?.state} legacy=${legacy?.entry?.primary}" +
                " contextual=${wordView?.text} multiword=${wordView?.multiword}" +
                " tap_to_terminal_ms=$coldMs runtime_init_ms=${wordEnd.coldInitMs}",
        )
        saveScreenshot("anchored-owner-word-popover.png")

        // Opening the card is display-only: the counters must not move.
        composeRule.onNodeWithTag("bubble-more").performClick()
        composeRule.waitUntil(TIMEOUT) {
            composeRule.onAllNodesWithTag("full-card").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        val cardEnd = runtime.measurements()
        assertEquals(
            "opening the full card repeats no inference",
            wordEnd.bergamotRequests,
            cardEnd.bergamotRequests,
        )
        assertEquals(wordEnd.onnxSessionRuns, cardEnd.onnxSessionRuns)
        composeRule.waitUntil(TIMEOUT) { repository.history().size == 1 }
        composeRule.waitUntil(TIMEOUT) {
            repository.history().singleOrNull()?.displays?.map { it.part }?.toSet() ==
                setOf(HistoryDisplayPart.DICTIONARY, HistoryDisplayPart.CONTEXTUAL)
        }
        assertEquals("comió", repository.history().single().surfaceForm)
        assertTrue(
            "the full card must show the real dictionary block",
            composeRule.onAllNodesWithTag("full-card-dictionary-label")
                .fetchSemanticsNodes().isNotEmpty(),
        )
        saveScreenshot("anchored-owner-word-card.png")
        composeRule.onNodeWithContentDescription("Close word card").performClick()
        composeRule.waitUntil(TIMEOUT) { !controller.cardVisible }

        // 2. A real multiword expression through the accepted U-LONGEST inventory.
        val expression = controller.readerDocument!!.tokens.first { it.text == "acababa" }
        val multiMs = tapAndAwait(controller, expression)
        val multi = checkNotNull(controller.contextualTranslation)
        assertEquals("OK", multi.state)
        assertTrue(multi.multiword)
        assertEquals("acababa de", multi.detectedForm)
        assertEquals(expression.startUtf16 to (expression.startUtf16 + "acababa de".length), controller.contextualSourceSpan)
        val multiEnd = runtime.measurements()
        assertEquals(1, multiEnd.bergamotRequests - cardEnd.bergamotRequests)
        assertEquals(1, multiEnd.onnxSessionRuns - cardEnd.onnxSessionRuns)
        record(
            "MULTIWORD",
            "state=${multi.state} detected=${multi.detectedForm}" +
                " multiword=${multi.multiword} span=${controller.contextualSourceSpan} tap_to_terminal_ms=$multiMs",
        )
        saveScreenshot("anchored-owner-multiword-popover.png")

        // The card names the exact source unit above the dictionary block.
        composeRule.onNodeWithTag("bubble-more").performClick()
        composeRule.waitUntil(TIMEOUT) {
            composeRule.onAllNodesWithTag("full-card").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        assertEquals(multiEnd.bergamotRequests, runtime.measurements().bergamotRequests)
        assertEquals(multiEnd.onnxSessionRuns, runtime.measurements().onnxSessionRuns)
        saveScreenshot("anchored-owner-multiword-card.png")
        composeRule.onNodeWithContentDescription("Close word card").performClick()
        composeRule.waitUntil(TIMEOUT) { !controller.cardVisible }

        // 3. ABSTAIN keeps the legacy mechanism working and invents nothing.
        val abstainToken = controller.readerDocument!!.tokens.first { it.text == "Mañana" }
        val abstainMs = tapAndAwait(controller, abstainToken)
        val abstain = checkNotNull(controller.contextualTranslation)
        assertEquals("ABSTAIN", abstain.state)
        assertEquals(null, abstain.text)
        assertTrue("the legacy fallback remains available",
            controller.lookup is LookupUi.Success || controller.lookup is LookupUi.Multiple)
        assertEquals(1, runtime.measurements().bergamotRequests - multiEnd.bergamotRequests)
        assertEquals(1, runtime.measurements().onnxSessionRuns - multiEnd.onnxSessionRuns)
        record(
            "ABSTAIN",
            "state=${abstain.state} detected=${abstain.detectedForm}" +
                " legacy=${controller.lookup::class.simpleName} tap_to_terminal_ms=$abstainMs",
        )
        saveScreenshot("anchored-owner-abstain-popover.png")
        composeRule.waitUntil(TIMEOUT) { repository.history().size == 3 }
        composeRule.runOnIdle { controller.freezeForExit() }
        controller.awaitAcceptedWrites()
        val accepted = repository.history()
        assertTrue(accepted.any { item -> item.displays.any {
            it.part == HistoryDisplayPart.CONTEXTUAL && it.gloss == multi.text
        } })
        assertTrue(accepted.first().displays.all { it.part == HistoryDisplayPart.DICTIONARY })
        UserRepository(context, UserDatabase(context, DB)).use { reopened ->
            assertEquals(accepted, reopened.history())
        }

    }

    @Test
    fun realWordAndMwePersistContextLearning() = runBlocking<Unit> {
        val binding = requireNotNull((context as IntegrationApplication).container.lexicalLookupBinding)
        val reader = controller(binding).also { it.load() }
        composeRule.setContent { ReaderScreen(reader, onBack = {}, onSettings = {}) }
        val tokens = requireNotNull(reader.readerDocument).tokens
        val pinned = mutableListOf<LearningUnitRef.Provisional>()
        for ((word, source) in listOf("comió" to "comió", "acababa" to "acababa de")) {
            val token = tokens.first { it.text == word }
            val latency = tapAndAwait(reader, token)
            val view = requireNotNull(reader.contextualTranslation)
            assertEquals("OK", view.state)
            assertEquals(source, view.detectedForm)
            composeRule.waitUntil(TIMEOUT) { reader.contextualStatusTarget != null }
            val target = requireNotNull(reader.contextualStatusTarget)
            composeRule.onNodeWithTag("bubble-more").performClick()
            composeRule.onNodeWithTag("full-card-context-pin").performScrollTo().performClick()
            composeRule.waitUntil(TIMEOUT) { reader.contextualStatus == SavedWordStatus.PINNED && !reader.wordStatusBusy }
            assertEquals(SavedWordStatus.PINNED, repository.learningStatus(target))
            pinned += target
            record("LEARNING", "form=$source state=PINNED tap_to_terminal_ms=$latency")
            composeRule.onNodeWithContentDescription("Close word card").performClick()
            composeRule.waitUntil(TIMEOUT) { !reader.cardVisible }
        }
        composeRule.runOnIdle { reader.freezeForExit() }
        reader.awaitAcceptedWrites()
        UserRepository(context, UserDatabase(context, DB)).use { reopened ->
            val rows = reopened.vocabularyEntries()
            assertEquals(2, reopened.history().size)
            assertEquals(setOf("comió", "acababa de"), rows.filter { it.unit in pinned }.map { it.heading }.toSet())
            assertTrue(pinned.all { reopened.learningStatus(it) == SavedWordStatus.PINNED })
            assertTrue(rows.filter { it.unit is LearningUnitRef.Dictionary }.all { it.status == SavedWordStatus.AUTO_TRACKED })
            assertTrue(rows.any { it.heading == "comer" && it.unit is LearningUnitRef.Dictionary })
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun application(): android.app.Application = context.applicationContext as android.app.Application

    private fun controller(binding: LexicalLookupBinding?): ReaderController {
        val text = "El niño comió pan.\n\nCuando llegué, acababa de salir.\n\n" +
            "Mañana será otro día.\n\nLa guagua llegó tarde."
        val document = (TxtImporter.importText(text, "owner-smoke.txt") as ImportResult.Success)
            .document
        val id = repository.importDocument(document, DocumentSourceKind.PASTE, now = 1_000)
        return ReaderController(
            id,
            repository,
            llm,
            scope,
            binding,
            autoContextTranslation = true,
        )
    }

    /** The ordinary tap only: no explicit request anywhere in this path. */
    private suspend fun tapAndAwait(controller: ReaderController, token: ReaderToken): Long {
        val started = composeRule.runOnIdle {
            android.os.SystemClock.elapsedRealtime().also { controller.onTokenTap(token, System.currentTimeMillis(), 500L) }
        }
        val terminal = withTimeoutOrNull(TIMEOUT) {
            while (true) {
                val view = controller.contextualTranslation
                if (view != null && view.state != "LOADING") return@withTimeoutOrNull view
                composeRule.waitForIdle()
                delay(20)
            }
            @Suppress("UNREACHABLE_CODE")
            null
        }
        checkNotNull(terminal) { "No terminal context state after the ordinary tap" }
        return android.os.SystemClock.elapsedRealtime() - started
    }

    private fun saveScreenshot(name: String) {
        composeRule.waitForIdle()
        // The quick popover is its own window, so a Compose node capture would
        // miss it. The instrumentation screenshot is the whole display, exactly
        // what the owner sees.
        val bitmap = androidx.test.platform.app.InstrumentationRegistry
            .getInstrumentation().uiAutomation.takeScreenshot()
            ?: error("the device produced no screenshot")
        val out = File(context.getExternalFilesDir(null) ?: context.filesDir, name)
        out.parentFile?.mkdirs()
        out.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        record("SCREENSHOT", out.absolutePath)
    }

    private fun record(id: String, detail: String) {
        File(context.filesDir, "anchored-owner-smoke.txt").appendText("$id\t$detail\n")
        if (id != "SCREENSHOT") androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .sendStatus(2, android.os.Bundle().apply { putString("lc_smoke", "$id $detail") })
    }

    private companion object {
        const val DB = "anchored-owner-smoke.db"
        const val TIMEOUT = 240_000L
    }
}
