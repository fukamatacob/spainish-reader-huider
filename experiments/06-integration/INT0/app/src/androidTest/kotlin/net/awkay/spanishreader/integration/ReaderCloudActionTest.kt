package net.awkay.spanishreader.integration

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.userdb.HistoryDisplayPart
import net.awkay.spanishreader.poc05d.llm.LlmClient
import net.awkay.spanishreader.poc05d.llm.LlmHttpResponse
import net.awkay.spanishreader.poc05d.llm.LlmTransport
import net.awkay.spanishreader.poc05e.core.SecretStore
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

internal class MockReaderCloud(
    initialOnline: Boolean = true,
    private val studioResponse: String? = null,
    grammarResponse: String? = null,
) {
    @Volatile var grammarResponse = grammarResponse
    val calls = AtomicInteger()
    @Volatile var lastRequestBody: String? = null
        private set
    @Volatile var online = initialOnline
    @Volatile var clock = 0L
    @Volatile var gate: CompletableDeferred<Unit>? = null
    val cancelled = AtomicInteger()
    val lateResponses = AtomicInteger()
    @Volatile var deliverLateResponse = false

    private val store = object : SecretStore {
        private val entries = ConcurrentHashMap<String, Pair<String, String>>()
        override suspend fun putBound(profileId: String, secret: String, owner: String) {
            entries[profileId] = owner to secret
        }
        override suspend fun getBound(profileId: String, owner: String): String? =
            entries[profileId]?.takeIf { it.first == owner }?.second
        override suspend fun get(profileId: String): String? = entries[profileId]?.second
        override suspend fun put(profileId: String, secret: String) = error("Use the profile-bound operation")
        override suspend fun exists(profileId: String): Boolean = entries.containsKey(profileId)
        override suspend fun delete(profileId: String): Boolean = entries.remove(profileId) != null
        override suspend fun listIds(): List<String> = entries.keys.toList()
    }

    val coordinator = LlmCoordinator(store, { online }, { connections, credentials, admit ->
        LlmClient.createForTesting(connections, credentials, object : LlmTransport {
            override suspend fun execute(request: net.awkay.spanishreader.poc05d.llm.LlmHttpRequest): LlmHttpResponse {
                if (studioResponse != null || this@MockReaderCloud.grammarResponse != null) lastRequestBody = request.body
                calls.incrementAndGet()
                val pending = gate
                val returnAfterCancellation = deliverLateResponse
                try {
                    pending?.await()
                } catch (error: kotlinx.coroutines.CancellationException) {
                    cancelled.incrementAndGet()
                    if (!returnAfterCancellation) throw error
                    withContext(NonCancellable) { pending?.await() }
                    lateResponses.incrementAndGet()
                }
                val grammar = this@MockReaderCloud.grammarResponse
                if (grammar != null && request.body.contains("WORD_FORMATION")) {
                    val quoted = org.json.JSONObject.quote(grammar)
                    return LlmHttpResponse(200,
                        """{"choices":[{"finish_reason":"stop","message":{"content":$quoted}}]}""",
                        "application/json", null, null)
                }
                if (grammar != null) {
                    val message = org.json.JSONObject(request.body).getJSONArray("messages")
                        .getJSONObject(1).getString("content").lineSequence().first()
                    val input = org.json.JSONObject(message)
                    if (input.optString("target_language") == "ru") {
                        val content = if (input.has("form")) {
                            """{"meaning":"съел","alternatives":[],"uncertainty":"CONFIDENT"}"""
                        } else "Ребёнок съел яблоко."
                        return LlmHttpResponse(200,
                            """{"choices":[{"finish_reason":"stop","message":{"content":${org.json.JSONObject.quote(content)}}}]}""",
                            "application/json", null, null)
                    }
                }
                val content = if (studioResponse != null) {
                    studioResponse
                } else if (request.body.contains("partOfSpeech")) {
                    """{\"meaning\":\"ate\",\"lemma\":\"comer\",\"partOfSpeech\":\"verb\",\"alternatives\":[],\"uncertainty\":\"CONFIDENT\"}"""
                } else {
                    "The child ate an apple."
                }
                return LlmHttpResponse(200,
                    """{"choices":[{"finish_reason":"stop","message":{"content":"$content"}}]}""",
                    "application/json", null, null)
            }
        }, admit)
    }, clock = { clock })
}

@RunWith(AndroidJUnit4::class)
class ReaderCloudActionTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun explicitActionsCacheOfflineAndCancelWithReaderOrCredentialChanges() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<IntegrationApplication>()
        val cloud = MockReaderCloud()
        val dbName = "reader-cloud-action-test.db"
        val draftName = "reader-cloud-action-test-draft.json"
        app.deleteDatabase(dbName)
        val container = AppContainer(app, dbName, draftName, llmFactory = { cloud.coordinator })
        cloud.coordinator.saveKey("synthetic-profile-one")
        app.installTestContainer(container)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var vm: AppViewModel
                scenario.onActivity { vm = ViewModelProvider(it)[AppViewModel::class.java] }
                compose.waitUntil(20_000) { vm.importDraftRestored }
                assertEquals(0, cloud.calls.get())
                compose.onNodeWithText("Paste text").performClick()
                compose.onNodeWithTag("import-text").performTextReplacement(
                    "El niño comió una manzana. Después leyó un libro.\n\nLa niña tenía una ventana abierta."
                )
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                compose.onNodeWithTag("import-start-reading").performClick()
                compose.waitUntil(20_000) { vm.reader?.readerDocument != null }
                val reader = requireNotNull(vm.reader)
                val tokens = requireNotNull(reader.readerDocument).tokens
                fun open(word: String, time: Long) = compose.runOnIdle {
                    reader.onTokenTap(tokens.first { it.text == word }, time, 500L)
                    reader.openCard()
                }
                fun state(): AiUi = compose.runOnIdle { reader.ai }
                compose.runOnIdle { reader.onGenuineUserScroll() }
                open("comió", 1000)
                compose.waitUntil(20_000) { reader.lookup is LookupUi.Success }
                if (reader.contextualUiEnabled) compose.waitUntil(30_000) {
                    reader.contextualTranslation?.state in setOf("OK", "ABSTAIN")
                }
                val contextual = reader.contextualTranslation
                compose.waitUntil(20_000) {
                    val event = container.userRepository.history().singleOrNull() ?: return@waitUntil false
                    event.originalDictionaryResolution != null &&
                        (contextual?.state != "OK" || event.displays.any { it.part == HistoryDisplayPart.CONTEXTUAL })
                }
                // Compare against the completed local lookup, including its visible snapshots.
                reader.awaitAcceptedWrites()
                val history = container.userRepository.history()
                val saved = container.userRepository.vocabularyEntries()
                assertEquals(0, cloud.calls.get())

                cloud.gate = CompletableDeferred()
                compose.onNodeWithTag("full-card-ai-clarify").performClick()
                compose.waitUntil(20_000) { cloud.calls.get() == 1 }
                compose.runOnIdle { repeat(5) { reader.clarify() } }
                assertEquals(1, cloud.calls.get())
                cloud.gate!!.complete(Unit)
                compose.waitUntil(20_000) { reader.ai is AiUi.Success }
                val answer = state()

                cloud.online = false
                compose.runOnIdle { reader.translateSentence() }
                compose.waitUntil(20_000) { reader.ai is AiUi.Error }
                assertTrue((state() as AiUi.Error).message.contains("No internet"))
                assertEquals(1, cloud.calls.get())
                assertTrue(reader.lookup is LookupUi.Success)
                assertEquals(contextual, reader.contextualTranslation)

                cloud.online = true
                compose.runOnIdle { reader.closeCard(); reader.openCard(); reader.clarify() }
                compose.waitUntil(20_000) { reader.ai is AiUi.Success }
                assertEquals(answer, state())
                assertEquals(1, cloud.calls.get())

                cloud.online = false
                compose.runOnIdle { reader.closeCard(); reader.openCard(); reader.clarify() }
                compose.waitUntil(20_000) { reader.ai is AiUi.Success }
                assertEquals(answer, state())
                assertEquals(1, cloud.calls.get())

                cloud.online = true
                compose.runOnIdle { reader.translateSentence() }
                compose.waitUntil(20_000) { reader.ai is AiUi.Success }
                assertEquals("The child ate an apple.", (state() as AiUi.Success).clarification)
                assertEquals(2, cloud.calls.get())
                assertEquals(history, container.userRepository.history())
                assertEquals(saved, container.userRepository.vocabularyEntries())

                cloud.clock = 300_001L
                cloud.online = false
                compose.runOnIdle { reader.clarify() }
                compose.waitUntil(20_000) { reader.ai is AiUi.Error }
                assertEquals(2, cloud.calls.get())
                cloud.online = true
                cloud.gate = CompletableDeferred()
                cloud.deliverLateResponse = true
                compose.runOnIdle { reader.clarify() }
                compose.waitUntil(20_000) { cloud.calls.get() == 3 }
                open("leyó", 3000)
                compose.waitUntil(20_000) { cloud.cancelled.get() == 1 }
                cloud.gate!!.complete(Unit)
                compose.waitUntil(20_000) { cloud.lateResponses.get() == 1 }
                assertEquals(AiUi.Idle, state())
                cloud.gate = CompletableDeferred()
                cloud.deliverLateResponse = false

                compose.runOnIdle { reader.translateSentence() }
                compose.waitUntil(20_000) { cloud.calls.get() == 4 }
                compose.runOnIdle { reader.closeCard() }
                compose.waitUntil(20_000) { cloud.cancelled.get() == 2 }
                assertEquals(AiUi.Idle, state())

                compose.runOnIdle { reader.openCard(); reader.translateSentence() }
                compose.waitUntil(20_000) { cloud.calls.get() == 5 }
                cloud.coordinator.saveKey("synthetic-profile-two")
                compose.waitUntil(20_000) { cloud.cancelled.get() == 3 && reader.ai == AiUi.Idle }
                cloud.online = false
                open("comió", 5000)
                compose.runOnIdle { reader.clarify() }
                compose.waitUntil(20_000) { reader.ai is AiUi.Error }
                assertTrue((state() as AiUi.Error).message.contains("No internet"))
                cloud.coordinator.deleteKey()
                compose.runOnIdle { reader.clarify() }
                compose.waitUntil(20_000) {
                    (reader.ai as? AiUi.Error)?.message?.contains("key is not configured") == true
                }
                assertEquals(5, cloud.calls.get())

                cloud.coordinator.saveKey("synthetic-profile-three")
                cloud.online = true
                compose.runOnIdle { reader.clarify() }
                compose.waitUntil(20_000) { cloud.calls.get() == 6 }
                compose.runOnIdle { vm.leaveReader() }
                compose.waitUntil(20_000) { cloud.cancelled.get() == 4 && vm.reader == null }
                assertEquals(AiUi.Idle, state())
            }
        } finally {
            app.restoreProductionContainer()
            app.deleteDatabase(dbName)
            java.io.File(app.noBackupFilesDir, draftName).delete()
        }
    }
}
