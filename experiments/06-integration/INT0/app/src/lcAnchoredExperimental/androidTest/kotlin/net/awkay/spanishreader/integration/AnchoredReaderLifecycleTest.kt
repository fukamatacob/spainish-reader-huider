package net.awkay.spanishreader.integration

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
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
 * R04 lifecycle verification on the real consumer path.
 *
 * <p>The real [ReaderController] is driven exactly as the UI drives it, with a
 * real [ContextualTranslationSeam.Provider] that uses a controllable
 * [AnchoredRuntime]. The queue, the staleness identity and the publication rule
 * are the production ones; only the model is replaced, so blocking is
 * deterministic and no native call is needed.
 */
@RunWith(AndroidJUnit4::class)
class AnchoredReaderLifecycleTest {

    private lateinit var context: Context
    private lateinit var database: UserDatabase
    private lateinit var repository: UserRepository
    private lateinit var llm: LlmCoordinator
    private lateinit var scope: CoroutineScope
    private lateinit var provider: TestProvider
    private val records = StringBuilder()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DB)
        database = UserDatabase(context, DB)
        repository = UserRepository(context, database)
        llm = LlmCoordinator(context)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        provider = TestProvider()
        ContextualTranslationSeam.install(provider)
    }

    @After
    fun tearDown() {
        ContextualTranslationSeam.install(null)
        provider.stop()
        scope.cancel()
        repository.close()
        llm.close()
        context.deleteDatabase(DB)
        File(context.filesDir, "anchored-lifecycle.txt").appendText(records.toString())
    }

    @Test
    fun wordChangeSuppressesTheLateResultOfThePreviousWord() = runBlocking {
        val controller = controller()
        controller.load()
        val tokens = controller.readerDocument!!.tokens
        val first = tokens.first { it.text == "ventana" }
        val second = tokens.first { it.text == "café" }

        val gate = provider.block("ventana")
        controller.onTokenTap(first, 1_000L, 500L)
        awaitUntil { provider.startedCount == 1 }
        controller.requestContextualTranslation()
        awaitUntil { controller.contextualTranslation?.state == "LOADING" }

        // The user taps another word while the first request is still running.
        val secondGate = provider.block("café")
        controller.onTokenTap(second, 3_000L, 500L)
        // The user explicitly asks again for the newly tapped word.
        controller.requestContextualTranslation()
        gate.complete(Unit)
        awaitUntil { provider.startedCount == 2 }
        secondGate.complete(Unit)
        awaitUntil { controller.contextualTranslation?.text == "coffee" }

        assertEquals("the second-word result is the only published one",
            "coffee", controller.contextualTranslation?.text)
        record("WORD_CHANGE", "published=" + controller.contextualTranslation?.text)
    }

    @Test
    fun closingTheCardSuppressesTheLateResult() = runBlocking {
        val controller = controller()
        controller.load()
        val token = controller.readerDocument!!.tokens.first { it.text == "ventana" }

        val gate = provider.block("ventana")
        controller.onTokenTap(token, 1_000L, 500L)
        awaitUntil { provider.startedCount == 1 }
        controller.requestContextualTranslation()
        controller.closeCard()
        gate.complete(Unit)
        delay(500)

        assertNull("a closed card must not receive a late experimental result",
            controller.contextualTranslation)
        record("CARD_CLOSE", "contextual=null after close")
    }

    @Test
    fun readerDestructionSuppressesTheLateResult() = runBlocking {
        val controller = controller()
        controller.load()
        val token = controller.readerDocument!!.tokens.first { it.text == "ventana" }

        val gate = provider.block("ventana")
        controller.onTokenTap(token, 1_000L, 500L)
        awaitUntil { provider.startedCount == 1 }
        controller.requestContextualTranslation()
        controller.close()
        gate.complete(Unit)
        delay(500)

        assertNull("a destroyed Reader must not receive a late experimental result",
            controller.contextualTranslation)
        record("READER_DESTROY", "contextual=null after close")
    }

    @Test
    fun documentSwitchSuppressesTheLateResult() = runBlocking {
        val first = controller()
        first.load()
        val token = first.readerDocument!!.tokens.first { it.text == "ventana" }
        val gate = provider.block("ventana")
        first.onTokenTap(token, 1_000L, 500L)
        awaitUntil { provider.startedCount == 1 }
        first.requestContextualTranslation()
        first.close()

        val second = controller("El café está caliente.")
        second.load()
        gate.complete(Unit)
        delay(500)

        assertNull("the old document's request must not publish into the new one",
            second.contextualTranslation)
        record("DOCUMENT_SWITCH", "new reader contextual=null")
    }

    @Test
    fun theExperimentalPathWritesNothingToTheUserDatabase() = runBlocking {
        val controller = controller()
        controller.load()
        val before = repository.history().size
        val token = controller.readerDocument!!.tokens.first { it.text == "ventana" }

        controller.onTokenTap(token, 1_000L, 500L)
        awaitUntil { provider.startedCount == 1 }
        controller.requestContextualTranslation()
        provider.release("ventana")
        awaitUntil { controller.contextualTranslation?.state == "OK" }

        assertEquals("the read-only block must not create a lookup event",
            before, repository.history().size)
        assertTrue("no vocabulary row may be created",
            repository.vocabularyEntries().isEmpty())
        record("NO_DB_WRITES", "history=$before vocabulary=0")
    }

    @Test
    fun anAnchoredFailureLeavesASuccessfulLegacyLookupUntouched() = runBlocking {
        // The legacy binding resolves "comió"; the experimental request fails.
        provider.failure = "runtime unavailable"
        val controller = controller(
            text = "El niño comió pan.", binding = fixtureBinding())
        controller.load()
        val token = controller.readerDocument!!.tokens.first { it.text == "comió" }

        controller.onTokenTap(token, 1_000L, 500L)
        awaitUntil { controller.lookup is LookupUi.Success }
        val legacy = (controller.lookup as LookupUi.Success).entry.primary
        controller.requestContextualTranslation()
        // Wait for a terminal experimental state, not the intermediate LOADING.
        awaitUntil {
            val state = controller.contextualTranslation?.state
            state != null && state != "LOADING"
        }

        assertEquals("the legacy result must survive", legacy,
            (controller.lookup as LookupUi.Success).entry.primary)
        assertEquals("UNAVAILABLE", controller.contextualTranslation?.state)
        record("LEGACY_COEXIST", "legacy=$legacy experimental=" +
            controller.contextualTranslation?.state)
    }

    // ---------------------------------------------------------------- helpers

    private val documentA = "La ventana está abierta.\n\nEl café está caliente."

    private fun controller(
        text: String = documentA,
        binding: LexicalLookupBinding? = null,
    ): ReaderController = runBlocking {
        val id = importText(text)
        ReaderController(id, repository, llm, scope, binding)
    }

    private fun importText(text: String): String {
        val document = (TxtImporter.importText(text, "smoke.txt") as ImportResult.Success).document
        return repository.importDocument(
            document, net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind.PASTE,
            now = 1_000)
    }

    private suspend fun awaitUntil(condition: () -> Boolean) {
        withTimeoutOrNull(30_000) {
            while (!condition()) delay(20)
        }
    }

    private fun record(id: String, detail: String) {
        records.append(id).append('\t').append(detail).append('\n')
    }

    /** A provider over a controlled runtime; the queue is the production one. */
    private inner class TestProvider : ContextualTranslationSeam.Provider {
        @Volatile var startedCount = 0
        @Volatile var failure: String? = null
        private val gates = HashMap<String, CompletableDeferred<Unit>>()
        private val runtime = object : AnchoredRuntime {
            override fun unavailableReason(): String? = null
            override suspend fun analyze(
                contextText: String,
                tapStart: Int,
                tapEnd: Int,
                isStillWanted: () -> Boolean,
            ): AnchoredRuntime.Observation {
                startedCount += 1
                val gate = synchronized(gates) { gates[contextText] }
                gate?.await()
                if (!isStillWanted()) return AnchoredRuntime.Observation.Dropped
                failure?.let { return AnchoredRuntime.Observation.Unavailable(it) }
                val word = contextText.substring(tapStart, tapEnd)
                val primary = if (word == "café") "coffee" else "window"
                val target = if (word == "café") "The coffee is hot." else "The window is open."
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
                        targetSegments = listOf(intArrayOf(target.indexOf(primary),
                            target.indexOf(primary) + primary.length)),
                        baselineStatus = "OK",
                        baselinePrimary = primary,
                        attempted = true,
                        changedPrimary = false,
                    ),
                    "test",
                )
            }
        }
        private val adapter = AnchoredLanguageCoreAdapter(runtime)
        private val queue = AnchoredLookupQueue(
            analyze = { request, wanted -> adapter.analyzeValidated(request, wanted) },
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            workDispatcher = Dispatchers.Default,
            publishDispatcher = Dispatchers.Main,
        )

        fun block(contextText: String): CompletableDeferred<Unit> {
            val gate = CompletableDeferred<Unit>()
            synchronized(gates) { gates[contextText] = gate }
            return gate
        }

        fun release(contextText: String) {
            synchronized(gates) { gates[contextText] }?.complete(Unit)
        }

        fun stop() = queue.close()

        override val actionLabel: String = "Context translation (experimental)"

        override fun isAvailable(tokenText: String): Boolean = tokenText.isNotBlank()

        override fun request(
            sessionToken: String,
            blockIndex: Int,
            tokenText: String,
            tokenStartUtf16: Int,
            tokenEndUtf16: Int,
            tapUtf16: Int?,
            displayVersion: Int,
            factory: LexicalLookupRequestFactory,
            paragraphId: String,
            paragraphText: String,
            publish: (ContextualTranslationSeam.View) -> Unit,
        ) {
            val token = net.awkay.spanishreader.integration.core.reader.ReaderToken(
                index = 0, blockIndex = blockIndex, startUtf16 = tokenStartUtf16,
                endUtf16 = tokenEndUtf16, text = tokenText, normalized = tokenText)
            val request = factory.tapRequest(paragraphId, paragraphText, token, tapUtf16) ?: return
            queue.submit(AnchoredLookupQueue.Entry(
                id = "${sessionToken}#${queue.nextId()}",
                sessionToken = sessionToken,
                displayVersion = displayVersion,
                request = request,
                publish = publish,
            ))
        }

        override fun invalidate(sessionToken: String) = queue.invalidate()
    }

    private companion object {
        const val DB = "anchored-lifecycle.db"
    }
}
