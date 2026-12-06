package net.awkay.spanishreader.integration

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.poc05d.llm.LlmClient
import net.awkay.spanishreader.poc05d.llm.LlmHttpResponse
import net.awkay.spanishreader.poc05d.llm.LlmTransport
import net.awkay.spanishreader.poc05e.core.SecretStore
import net.awkay.spanishreader.poc05e.secure.AndroidKeystoreSecretStore
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeepSeekSettingsTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun savedKeyDiagnosticsAreFreshAndCancelledWithTheVisit() {
        val app = ApplicationProvider.getApplicationContext<IntegrationApplication>()
        val namespace = "settings-test-${System.nanoTime()}"
        val directory = File(app.noBackupFilesDir, namespace)
        val keystore = AndroidKeystoreSecretStore(app, directory)
        val store = object : SecretStore by keystore {
            private fun scoped(id: String) =
                java.util.UUID.nameUUIDFromBytes("$namespace-$id".toByteArray()).toString()
            override suspend fun putBound(profileId: String, secret: String, owner: String) =
                keystore.putBound(scoped(profileId), secret, owner)
            override suspend fun getBound(profileId: String, owner: String): String? =
                keystore.getBound(scoped(profileId), owner)
            override suspend fun exists(profileId: String): Boolean = keystore.exists(scoped(profileId))
            override suspend fun delete(profileId: String): Boolean = keystore.delete(scoped(profileId))
        }
        val calls = AtomicInteger()
        val cancelled = AtomicInteger()
        val online = java.util.concurrent.atomic.AtomicBoolean(true)
        val waiting = java.util.concurrent.atomic.AtomicReference<CompletableDeferred<Unit>?>()
        val expectedKey = java.util.concurrent.atomic.AtomicReference("settings-synthetic-first")
        val coordinator = LlmCoordinator(store, { online.get() }, { connections, credentials, admit ->
            LlmClient.createForTesting(connections, credentials, object : LlmTransport {
                override suspend fun execute(request: net.awkay.spanishreader.poc05d.llm.LlmHttpRequest): LlmHttpResponse {
                    assertTrue(request.headers["Authorization"] == "Bearer ${expectedKey.get()}")
                    calls.incrementAndGet()
                    try {
                        waiting.get()?.await()
                    } catch (error: kotlinx.coroutines.CancellationException) {
                        cancelled.incrementAndGet()
                        throw error
                    }
                    return LlmHttpResponse(200,
                        """{"choices":[{"message":{"content":"{\"meaning\":\"bench\",\"lemma\":\"banco\",\"partOfSpeech\":\"noun\",\"alternatives\":[],\"uncertainty\":\"CONFIDENT\"}"}}]}""",
                        "application/json", null, null)
                }
            }, admit)
        })
        app.installTestContainer(AppContainer(app, "$namespace.db", "$namespace.json", llmFactory = { coordinator }))
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var vm: AppViewModel
                scenario.onActivity { vm = ViewModelProvider(it)[AppViewModel::class.java] }
                compose.runOnIdle { vm.showSettings() }
                val button = compose.onNodeWithText("Test connection")
                val field = compose.onNodeWithTag("deepseek-key-field")
                button.assertIsNotEnabled()
                field.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
                field.performTextReplacement("settings-synthetic-before-recreation")
                scenario.recreate()
                compose.onNodeWithText("Save key").assertIsNotEnabled()
                field.performTextReplacement(expectedKey.get())
                compose.onNodeWithText("Save key").performClick()
                compose.waitUntil(10_000) { vm.keyConfigured }
                assertEquals(0, calls.get())
                field.performTextReplacement("settings-synthetic-unsaved")
                repeat(2) { index ->
                    button.performClick()
                    compose.waitUntil(10_000) { vm.connectionStatus?.startsWith("Connected") == true }
                    assertEquals(index + 1, calls.get())
                }
                online.set(false)
                button.performClick()
                compose.waitUntil(10_000) { vm.connectionStatus == LlmErrorPresenter.NO_INTERNET }
                assertEquals(2, calls.get())
                online.set(true)

                waiting.set(CompletableDeferred())
                button.performClick()
                compose.waitUntil(10_000) { calls.get() == 3 }
                compose.runOnIdle { repeat(3) { vm.testConnection() } }
                button.assertIsNotEnabled()
                expectedKey.set("settings-synthetic-second")
                field.performTextReplacement(expectedKey.get())
                compose.onNodeWithText("Save key").performClick()
                compose.waitUntil(10_000) { !vm.changingKey && cancelled.get() == 1 }
                assertNull(vm.connectionStatus)
                waiting.set(null)
                button.performClick()
                compose.waitUntil(10_000) { vm.connectionStatus?.startsWith("Connected") == true }
                assertEquals(4, calls.get())

                waiting.set(CompletableDeferred())
                button.performClick()
                compose.waitUntil(10_000) { calls.get() == 5 }
                compose.runOnIdle { vm.leaveSettings(); vm.showSettings() }
                compose.waitUntil(10_000) { cancelled.get() == 2 }
                assertNull(vm.connectionStatus)
                compose.onNodeWithText("Delete stored key").performClick()
                compose.waitUntil(10_000) { !vm.keyConfigured }
                button.assertIsNotEnabled()
                assertEquals(5, calls.get())
                assertTrue(runBlocking { keystore.listIds() }.isEmpty())
            }
        } finally {
            app.restoreProductionContainer()
            runBlocking { keystore.listIds().forEach { keystore.delete(it) } }
            directory.delete()
            app.deleteDatabase("$namespace.db")
        }
    }
}
