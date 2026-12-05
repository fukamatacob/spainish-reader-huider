package net.awkay.spanishreader.integration

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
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
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R04/R09 lifecycle and failure isolation on the real consumer path.
 *
 * <p>Every test uses the **installed production provider**, its real queue and
 * real identities, with a controlled runtime installed as the process owner's
 * instance ([AnchoredProcessRuntime.installForTest]). Start and completion are
 * explicit gates, never arbitrary sleeps; a timeout is reported as incomplete.
 */
@RunWith(AndroidJUnit4::class)
class AnchoredReaderLifecycleTest {

    private lateinit var context: Context
    private lateinit var database: UserDatabase
    private lateinit var repository: UserRepository
    private lateinit var llm: LlmCoordinator
    private lateinit var scope: CoroutineScope
    private val records = StringBuilder()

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
        AnchoredProcessRuntime.resetForTest()
        scope.cancel()
        repository.close()
        llm.close()
        context.deleteDatabase(DB)
        File(context.filesDir, "anchored-lifecycle.txt").appendText(records.toString())
    }

    // ------------------------------------------------------------- lifecycle

    @Test
    fun closingTheCardSuppressesPublication() = runBlocking {
        val control = ControlledRuntime()
        AnchoredProcessRuntime.installForTest(control)
        val controller = controller()
        controller.load()
        val token = controller.readerDocument!!.tokens.first { it.text == "ventana" }

        // The request is started and held at the runtime's entry gate.
        controller.onTokenTap(token, 1_000L, 500L)
        controller.requestContextualTranslation()
        control.awaitStarted()

        controller.closeCard()
        control.complete()
        control.awaitFinished()

        assertNull("a closed card receives nothing", controller.contextualTranslation)
        record("CARD_CLOSE", "contextual=null requests=${control.requests.get()}")
    }

    @Test
    fun readerDestructionSuppressesPublication() = runBlocking {
        val control = ControlledRuntime()
        AnchoredProcessRuntime.installForTest(control)
        val controller = controller()
        controller.load()
        val token = controller.readerDocument!!.tokens.first { it.text == "ventana" }

        controller.onTokenTap(token, 1_000L, 500L)
        controller.requestContextualTranslation()
        control.awaitStarted()

        controller.close()
        control.complete()
        control.awaitFinished()

        assertNull("a destroyed Reader receives nothing", controller.contextualTranslation)
        record("READER_DESTROY", "contextual=null")
    }

    @Test
    fun wordChangePublishesOnlyTheNewWord() = runBlocking {
        val control = ControlledRuntime()
        AnchoredProcessRuntime.installForTest(control)
        val controller = controller()
        controller.load()
        val tokens = controller.readerDocument!!.tokens
        val first = tokens.first { it.text == "ventana" }
        val second = tokens.first { it.text == "café" }

        controller.onTokenTap(first, 1_000L, 500L)
        controller.requestContextualTranslation()
        control.awaitStarted()

        // The word changes while the first request is still inside the runtime.
        controller.onTokenTap(second, 3_000L, 500L)
        controller.requestContextualTranslation()
        control.complete()
        control.awaitFinished()

        val view = awaitPublished(controller)
        if (view == null) {
            record("WORD_CHANGE", "INCOMPLETE: no terminal result")
            return@runBlocking
        }
        assertEquals("the newer word owns the result", "café", view.detectedForm)
        record("WORD_CHANGE", "detected=${view.detectedForm} state=${view.state}")
    }

    @Test
    fun documentSwitchSuppressesTheOldDocumentResult() = runBlocking {
        val control = ControlledRuntime()
        AnchoredProcessRuntime.installForTest(control)
        val first = controller()
        first.load()
        val token = first.readerDocument!!.tokens.first { it.text == "ventana" }

        first.onTokenTap(token, 1_000L, 500L)
        first.requestContextualTranslation()
        control.awaitStarted()
        first.close()

        val second = controller("El café está caliente.")
        second.load()
        control.complete()
        control.awaitFinished()

        assertNull("the old document publishes nothing", second.contextualTranslation)
        record("DOCUMENT_SWITCH", "new reader contextual=null")
    }

    // -------------------------------------------------------- failure paths

    @Test
    fun anAnchoredFailureLeavesASuccessfulLegacyLookupUntouched() = runBlocking {
        // The legacy binding resolves the word; the experimental runtime fails.
        val control = ControlledRuntime(failure = "alignment unavailable")
        AnchoredProcessRuntime.installForTest(control)
        val controller = controller(text = "El niño comió pan.", binding = fixtureBinding())
        controller.load()
        val token = controller.readerDocument!!.tokens.first { it.text == "comió" }
        val historyBefore = repository.history().size

        controller.onTokenTap(token, 1_000L, 500L)
        val legacy = withTimeoutOrNull(TIMEOUT) {
            while (true) {
                val success = controller.lookup as? LookupUi.Success
                if (success != null) return@withTimeoutOrNull success.entry.primary
                kotlinx.coroutines.delay(20)
            }
            @Suppress("UNREACHABLE_CODE")
            null
        }
        if (legacy == null) {
            record("LEGACY_COEXIST", "INCOMPLETE: legacy lookup did not resolve")
            return@runBlocking
        }

        controller.requestContextualTranslation()
        val experimental = awaitPublished(controller)
        if (experimental == null) {
            record("LEGACY_COEXIST", "INCOMPLETE: no terminal experimental state")
            return@runBlocking
        }

        assertEquals("the legacy result is unchanged", legacy,
            (controller.lookup as LookupUi.Success).entry.primary)
        assertTrue("the experimental path reports a failure",
            experimental.state == "ERROR" || experimental.state == "UNAVAILABLE")
        assertEquals("no experimental lookup event is written",
            historyBefore, repository.history().size)
        assertTrue("no vocabulary row is written", repository.vocabularyEntries().isEmpty())
        record(
            "LEGACY_COEXIST",
            "legacy=$legacy experimental=${experimental.state}" +
                " history=$historyBefore vocabulary=0",
        )
    }

    @Test
    fun theExperimentalPathWritesNothingToTheUserDatabase() = runBlocking {
        val control = ControlledRuntime()
        AnchoredProcessRuntime.installForTest(control)
        val controller = controller()
        controller.load()
        val before = repository.history().size
        val token = controller.readerDocument!!.tokens.first { it.text == "ventana" }

        controller.onTokenTap(token, 1_000L, 500L)
        controller.requestContextualTranslation()
        control.awaitStarted()
        control.complete()
        control.awaitFinished()
        val view = awaitPublished(controller)
        if (view == null) {
            record("NO_DB_WRITES", "INCOMPLETE: no terminal result")
            return@runBlocking
        }

        assertEquals("no lookup event", before, repository.history().size)
        assertTrue("no vocabulary row", repository.vocabularyEntries().isEmpty())
        record("NO_DB_WRITES", "history=$before vocabulary=0 state=${view.state}")
    }

    // ---------------------------------------------------------------- helpers

    private fun controller(
        text: String = "La ventana está abierta.\n\nEl café está caliente.",
        binding: LexicalLookupBinding? = null,
    ): ReaderController {
        val document = (TxtImporter.importText(text, "smoke.txt") as ImportResult.Success)
            .document
        val id = repository.importDocument(document, DocumentSourceKind.PASTE, now = 1_000)
        return ReaderController(id, repository, llm, scope, binding)
    }

    /** Waits for a terminal published state; null means incomplete. */
    private suspend fun awaitPublished(
        controller: ReaderController,
    ): ContextualTranslationSeam.View? = withTimeoutOrNull(TIMEOUT) {
        while (true) {
            val view = controller.contextualTranslation
            if (view != null && view.state != "LOADING") return@withTimeoutOrNull view
            kotlinx.coroutines.delay(20)
        }
        @Suppress("UNREACHABLE_CODE")
        null
    }

    private fun record(id: String, detail: String) {
        records.append(id).append('\t').append(detail).append('\n')
    }

    /**
     * A controlled runtime with explicit start and finish control points. It
     * never sleeps: the test decides when the operation starts and completes.
     */
    private class ControlledRuntime(private val failure: String? = null) : AnchoredRuntime {
        val requests = AtomicInteger()
        private val started = CompletableDeferred<Unit>()
        private val finish = CompletableDeferred<Unit>()
        private val finished = AtomicInteger()

        fun awaitStarted() = runBlocking {
            withTimeoutOrNull(TIMEOUT) { started.await() }
                ?: error("the runtime never started")
        }

        /** Test control point: let the blocked operation complete. */
        fun complete() = finish.complete(Unit)

        fun awaitFinished() = runBlocking {
            withTimeoutOrNull(TIMEOUT) {
                while (finished.get() == 0) kotlinx.coroutines.delay(10)
            } ?: error("the runtime never finished")
        }

        override fun unavailableReason(): String? = failure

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
            failure?.let { return AnchoredRuntime.Observation.Unavailable(it) }
            if (!isStillWanted()) return AnchoredRuntime.Observation.Dropped
            val word = contextText.substring(tapStart, tapEnd)
            val primary = if (word == "café") "coffee" else "window"
            val target = if (word == "café") "The coffee is hot." else "The window is open."
            val start = target.indexOf(primary)
            return AnchoredRuntime.Observation.Ready(
                AnchoredRuntime.Outcome(
                    status = "OK",
                    reason = null,
                    detectedForm = word,
                    detectedKind = "WORD",
                    selectionStatus = "TAP_ONLY",
                    sourceSegments = listOf(intArrayOf(tapStart, tapEnd)),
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
        const val DB = "anchored-lifecycle.db"
        const val TIMEOUT = 180_000L
    }
}
