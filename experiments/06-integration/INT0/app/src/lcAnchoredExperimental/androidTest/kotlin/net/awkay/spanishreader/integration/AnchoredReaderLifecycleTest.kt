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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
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
 * <p>Runtime integration tests use the installed production provider, its real queue and
 * real identities, with a controlled runtime installed as the process owner's
 * instance ([AnchoredProcessRuntime.installForTest]). Start and completion are
 * explicit gates, and a missing result fails the test.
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
    fun freezingTheReaderClosesPublicationWithoutWaitingForNativeInference() = runBlocking {
        val control = ControlledRuntime()
        AnchoredProcessRuntime.installForTest(control)
        val controller = controller(autoContext = true)
        val tokens = withContext(Dispatchers.Main.immediate) {
            check(controller.load())
            controller.readerDocument!!.tokens
        }
        val first = tokens.first { it.text == "ventana" }
        val next = tokens.first { it.text == "café" }
        withContext(Dispatchers.Main.immediate) { controller.onTokenTap(first, 1_000L, 500L) }
        control.awaitStarted()

        try {
            withTimeout(5_000) {
                withContext(Dispatchers.Main.immediate) {
                    controller.freezeForExit()
                    controller.awaitAcceptedWrites()
                    controller.onTokenTap(next, 2_000L, 500L)
                    controller.requestContextualTranslation()
                    assertNull(controller.contextualTranslation)
                }
            }
        } finally {
            control.complete()
        }
        control.awaitFinished()
        withContext(Dispatchers.Main.immediate) {
            assertNull(controller.selection)
            assertNull(controller.contextualTranslation)
            assertEquals(1, control.requests.get())
        }
        assertTrue(repository.history().isEmpty())
    }

    @Test
    fun aLateProviderCallbackCannotReopenAClosedDisplayOrAffectItsReplacement() = runBlocking {
        val controller = controller(autoContext = true)
        val originalProvider = ContextualTranslationSeam.provider
        val callbacks = mutableListOf<() -> Unit>()
        val lateProvider = object : ContextualTranslationSeam.Provider {
            override val actionLabel = "Controlled delivery"
            override fun isAvailable(tokenText: String) = true
            override fun invalidate(sessionToken: String) = Unit

            override fun request(
                sessionToken: String, blockIndex: Int, tokenText: String, tokenStartUtf16: Int,
                tokenEndUtf16: Int, tapUtf16: Int?, displayVersion: Int, factory: LexicalLookupRequestFactory,
                paragraphId: String, paragraphText: String, publish: (ContextualTranslationSeam.View) -> Unit,
            ) {
                callbacks.add {
                    publish(ContextualTranslationSeam.View(state = "OK", text = tokenText, displayVersion = displayVersion))
                }
            }
        }
        withContext(Dispatchers.Main.immediate) {
            try {
                ContextualTranslationSeam.install(lateProvider)
                check(controller.load())
                val tokens = controller.readerDocument!!.tokens
                controller.onTokenTap(tokens.first { it.text == "ventana" }, 1_000L, 500L)
                controller.closeCard()
                callbacks[0]()
                assertNull(controller.contextualTranslation)
                controller.openCard()
                controller.requestContextualTranslation()
                assertEquals(1, callbacks.size)

                controller.onTokenTap(tokens.first { it.text == "café" }, 2_000L, 500L)
                callbacks[0]()
                assertEquals("LOADING", controller.contextualTranslation?.state)
                callbacks[1]()
                assertEquals("café", controller.contextualTranslation?.text)
                controller.freezeForExit()
                callbacks[1]()
                assertNull(controller.contextualTranslation)
            } finally {
                ContextualTranslationSeam.install(originalProvider)
            }
        }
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
        checkNotNull(view) { "no terminal result" }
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

    // ------------------------------------------------- automatic owner path

    @Test
    fun anOrdinaryTapStartsOneRequestAndOpeningTheCardDoesNotRepeatIt() = runBlocking {
        val control = ControlledRuntime()
        AnchoredProcessRuntime.installForTest(control)
        val controller = controller(autoContext = true)
        controller.load()
        val token = controller.readerDocument!!.tokens.first { it.text == "ventana" }

        // Only the ordinary tap starts the experimental request.
        controller.onTokenTap(token, 1_000L, 500L)
        control.awaitStarted()
        assertEquals("the tap starts exactly one inference", 1, control.requests.get())

        // Opening the card is display-only.
        controller.openCard()
        assertEquals("opening the card starts nothing", 1, control.requests.get())
        control.complete()
        control.awaitFinished()
        val view = awaitPublished(controller)
        checkNotNull(view) { "no terminal result" }
        assertEquals("OK", view.state)
        assertEquals("the whole gesture produced one inference", 1, control.requests.get())
        assertTrue(controller.cardVisible)
        record("AUTO_TAP", "state=${view.state} requests=${control.requests.get()}")
    }

    @Test
    fun aMultiwordResultPublishesItsExactSourceSpanAndTheReaderClearsIt() = runBlocking {
        val block = "Cuando llegué, acababa de salir."
        val control = ControlledRuntime(multiwordSuffix = " de")
        AnchoredProcessRuntime.installForTest(control)
        val controller = controller(text = block, autoContext = true)
        controller.load()
        val tokens = controller.readerDocument!!.tokens
        val token = tokens.first { it.text == "acababa" }

        controller.onTokenTap(token, 1_000L, 500L)
        control.awaitStarted()
        control.complete()
        control.awaitFinished()
        val view = awaitPublished(controller)
        checkNotNull(view) { "no terminal result" }

        val expectedStart = block.indexOf("acababa de")
        assertEquals("acababa de", view.detectedForm)
        assertTrue(view.multiword)
        assertEquals(expectedStart to expectedStart + "acababa de".length,
            controller.contextualSourceSpan)
        assertEquals("acababa de", block.substring(expectedStart, expectedStart + "acababa de".length))

        // A new word clears the old highlight before its own result exists.
        controller.onTokenTap(tokens.first { it.text == "salir" }, 5_000L, 500L)
        assertNull("a word change must clear the old span", controller.contextualSourceSpan)

        controller.closeCard()
        assertNull("closing the card must clear the span", controller.contextualSourceSpan)
        record("MULTIWORD_SPAN", "source=${view.detectedForm} start=$expectedStart")
    }

    @Test
    fun aRealLegacyDictionaryResultCoexistsWithTheContextualResult() = runBlocking {
        val container = (context.applicationContext as IntegrationApplication).container
        val realBinding = checkNotNull(container.lexicalLookupBinding) { "English pack is missing from this test APK" }
        val control = ControlledRuntime()
        AnchoredProcessRuntime.installForTest(control)
        val controller = controller(
            text = "El niño comió pan.",
            binding = realBinding,
            autoContext = true,
        )
        controller.load()
        val token = controller.readerDocument!!.tokens.first { it.text == "comió" }
        controller.onTokenTap(token, 1_000L, 500L)

        val legacy = withTimeoutOrNull(TIMEOUT) {
            while (true) {
                val success = controller.lookup as? LookupUi.Success
                if (success != null) return@withTimeoutOrNull success.entry
                kotlinx.coroutines.delay(20)
            }
            @Suppress("UNREACHABLE_CODE")
            null
        }
        checkNotNull(legacy) { "real dictionary did not resolve" }
        control.awaitStarted()
        control.complete()
        control.awaitFinished()
        val view = awaitPublished(controller)
        assertEquals("the real dictionary still resolves", "to eat", legacy.primary)
        assertEquals("the contextual result is published too", "OK", view?.state)
        assertEquals("the dictionary result is untouched", legacy.primary,
            (controller.lookup as LookupUi.Success).entry.primary)
        assertTrue("the contextual origin keeps its own text", view?.text == "window")
        record("REAL_PACK_COEXIST", "legacy=${legacy.primary} contextual=${view?.text}")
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
        checkNotNull(legacy) { "legacy lookup did not resolve" }

        controller.requestContextualTranslation()
        val experimental = awaitPublished(controller)
        checkNotNull(experimental) { "no terminal experimental state" }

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
    fun anAbstainedContextLeavesTheLegacyResultWorkingAndCarriesNoFakeSense() = runBlocking {
        val control = ControlledRuntime(abstain = true)
        AnchoredProcessRuntime.installForTest(control)
        val controller = controller(
            text = "El niño comió pan.",
            binding = fixtureBinding(),
            autoContext = true,
        )
        controller.load()
        val token = controller.readerDocument!!.tokens.first { it.text == "comió" }
        val before = repository.history().size

        controller.onTokenTap(token, 1_000L, 500L)
        control.awaitStarted()
        control.complete()
        control.awaitFinished()
        val view = awaitPublished(controller)
        checkNotNull(view) { "no terminal result" }

        assertEquals("ABSTAIN", view.state)
        assertNull("no translation is invented", view.text)
        assertNull("no source span is highlighted", view.sourceStartUtf16)
        assertEquals("the legacy dictionary result still works",
            "ate (preterite of comer)",
            (controller.lookup as? LookupUi.Success)?.entry?.primary)
        assertEquals("nothing is written to the experimental User DB",
            before, repository.history().size)
        assertTrue(repository.vocabularyEntries().isEmpty())
        record("ABSTAIN", "state=${view.state} legacy=ate history=$before")
    }

    @Test
    fun aReadyContextWithoutARenderedSurfaceDoesNotWriteHistory() = runBlocking {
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
        checkNotNull(view) { "no terminal result" }

        assertEquals("no lookup event", before, repository.history().size)
        assertTrue("no vocabulary row", repository.vocabularyEntries().isEmpty())
        record("NO_DB_WRITES", "history=$before vocabulary=0 state=${view.state}")
    }

    // ---------------------------------------------------------------- helpers

    private fun controller(
        text: String = "La ventana está abierta.\n\nEl café está caliente.",
        binding: LexicalLookupBinding? = null,
        autoContext: Boolean = false,
    ): ReaderController {
        val document = (TxtImporter.importText(text, "smoke.txt") as ImportResult.Success)
            .document
        val id = repository.importDocument(document, DocumentSourceKind.PASTE, now = 1_000)
        return ReaderController(
            id,
            repository,
            llm,
            scope,
            binding,
            autoContextTranslation = autoContext,
        )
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
    private class ControlledRuntime(
        private val failure: String? = null,
        private val multiwordSuffix: String? = null,
        private val abstain: Boolean = false,
    ) : AnchoredRuntime {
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
            val sourceEnd = tapEnd + (multiwordSuffix?.length ?: 0)
            val form = contextText.substring(tapStart, sourceEnd)
            if (abstain) {
                return AnchoredRuntime.Observation.Ready(
                    AnchoredRuntime.Outcome(
                        status = "ABSTAIN",
                        reason = "ANCHORED_ABSTAIN_TEST",
                        detectedForm = form,
                        detectedKind = if (multiwordSuffix != null) "MULTIWORD" else "WORD",
                        selectionStatus = "TAP_ONLY",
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
            val primary = when {
                multiwordSuffix != null -> "was just"
                word == "café" -> "coffee"
                word == "guagua" -> "bus"
                else -> "window"
            }
            val target = when (primary) {
                "was just" -> "She was just leaving."
                "coffee" -> "The coffee is hot."
                "bus" -> "The bus arrives."
                else -> "The window is open."
            }
            val start = target.indexOf(primary)
            return AnchoredRuntime.Observation.Ready(
                AnchoredRuntime.Outcome(
                    status = "OK",
                    reason = null,
                    detectedForm = form,
                    detectedKind = if (multiwordSuffix != null) "MULTIWORD" else "WORD",
                    selectionStatus = if (multiwordSuffix != null) {
                        "EXPRESSION_SELECTED"
                    } else {
                        "TAP_ONLY"
                    },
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
        const val DB = "anchored-lifecycle.db"
        const val TIMEOUT = 20_000L
    }
}
