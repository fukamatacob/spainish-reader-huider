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

    @Test fun savedKeyDiagnosticsAreFreshAndCancelledWithTheVisit() = withSettings {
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

    @Test fun failedReplacementShowsCurrentErrorAndRecovers() = withSettings {
        val button = compose.onNodeWithText("Test connection")
        val field = compose.onNodeWithTag("deepseek-key-field")
        val save = compose.onNodeWithText("Save key")
        field.performTextReplacement(expectedKey.get())
        save.performClick()
        compose.waitUntil(10_000) { vm.keyConfigured && !vm.changingKey }

        compose.runOnIdle { vm.saveKey("x".repeat(4_097)) }
        assertFalse(compose.runOnIdle { vm.changingKey })
        assertEquals(0, calls.get())

        val release = CompletableDeferred<Unit>()
        lateFailure.set(release)
        waiting.set(CompletableDeferred())
        button.performClick()
        compose.waitUntil(10_000) { calls.get() == 1 }

        rejectReplacement.set(true)
        field.performTextReplacement("settings-synthetic-rejected")
        save.performClick()
        compose.waitUntil(10_000) { !vm.changingKey && cancelled.get() == 1 }
        button.performClick()
        compose.waitUntil(10_000) { !vm.testingConnection }
        compose.onNodeWithText("Could not use the saved DeepSeek key. Re-enter it or delete it before retrying.")
            .assertExists()
        assertEquals(1, calls.get())

        rejectReplacement.set(false)
        expectedKey.set("settings-synthetic-recovery")
        field.performTextReplacement(expectedKey.get())
        save.performClick()
        compose.waitUntil(10_000) { vm.keyConfigured && !vm.changingKey }
        waiting.set(null)
        button.performClick()
        compose.waitUntil(10_000) { vm.connectionStatus?.startsWith("Connected") == true }
        val recovered = compose.runOnIdle { vm.connectionStatus }
        release.complete(Unit)
        compose.waitUntil(10_000) { lateDelivered.isCompleted }
        compose.waitForIdle()
        assertEquals(recovered, compose.runOnIdle { vm.connectionStatus })
        assertEquals(2, calls.get())
    }

    private class SettingsFixture(val keystore: AndroidKeystoreSecretStore) {
        lateinit var vm: AppViewModel
        lateinit var scenario: ActivityScenario<MainActivity>
        val calls = AtomicInteger()
        val cancelled = AtomicInteger()
        val online = java.util.concurrent.atomic.AtomicBoolean(true)
        val waiting = java.util.concurrent.atomic.AtomicReference<CompletableDeferred<Unit>?>()
        val expectedKey = java.util.concurrent.atomic.AtomicReference("settings-synthetic-first")
        val rejectReplacement = java.util.concurrent.atomic.AtomicBoolean(false)
        val lateFailure = java.util.concurrent.atomic.AtomicReference<CompletableDeferred<Unit>?>()
        val lateDelivered = CompletableDeferred<Unit>()
    }

    private fun withSettings(test: SettingsFixture.() -> Unit) {
        val app = ApplicationProvider.getApplicationContext<IntegrationApplication>()
        val namespace = "settings-test-${System.nanoTime()}"
        val directory = File(app.noBackupFilesDir, namespace)
        val keystore = AndroidKeystoreSecretStore(app, directory)
        val fixture = SettingsFixture(keystore)
        val store = object : SecretStore by keystore {
            private fun scoped(id: String) =
                java.util.UUID.nameUUIDFromBytes("$namespace-$id".toByteArray()).toString()
            override suspend fun putBound(profileId: String, secret: String, owner: String) {
                if (fixture.rejectReplacement.get()) throw java.io.IOException("Synthetic Keystore write failure")
                keystore.putBound(scoped(profileId), secret, owner)
            }
            override suspend fun getBound(profileId: String, owner: String): String? =
                keystore.getBound(scoped(profileId), owner)
            override suspend fun exists(profileId: String): Boolean = keystore.exists(scoped(profileId))
            override suspend fun delete(profileId: String): Boolean = keystore.delete(scoped(profileId))
        }
        val coordinator = LlmCoordinator(store, { fixture.online.get() }, { connections, credentials, admit ->
            LlmClient.createForTesting(connections, credentials, object : LlmTransport {
                override suspend fun execute(request: net.awkay.spanishreader.poc05d.llm.LlmHttpRequest): LlmHttpResponse {
                    assertTrue(request.headers["Authorization"] == "Bearer ${fixture.expectedKey.get()}")
                    fixture.calls.incrementAndGet()
                    try {
                        fixture.waiting.get()?.await()
                    } catch (error: kotlinx.coroutines.CancellationException) {
                        fixture.cancelled.incrementAndGet()
                        fixture.lateFailure.get()?.let { gate ->
                            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                                gate.await()
                                fixture.lateDelivered.complete(Unit)
                                throw java.io.IOException("Synthetic late transport failure")
                            }
                        }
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
                fixture.scenario = scenario
                scenario.onActivity { fixture.vm = ViewModelProvider(it)[AppViewModel::class.java] }
                compose.runOnIdle { fixture.vm.showSettings() }
                fixture.test()
            }
        } finally {
            fixture.lateFailure.get()?.complete(Unit)
            app.restoreProductionContainer()
            runBlocking { keystore.listIds().forEach { keystore.delete(it) } }
            directory.delete()
            app.deleteDatabase("$namespace.db")
        }
    }
}
