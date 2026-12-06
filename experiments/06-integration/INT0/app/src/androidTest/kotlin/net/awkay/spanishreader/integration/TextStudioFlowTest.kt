package net.awkay.spanishreader.integration

import android.content.Intent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TextStudioFlowTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun shareAdaptRetainsOriginalAcrossRestartAndAfterSavingSeparateResult() = withStudio { app, store, cloud ->
        val original = "La estación abrió a las ocho. Ana compró una entrada."
        val share = Intent(app, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, original)
        ActivityScenario.launch<MainActivity>(share).use { scenario ->
            val vm = viewModel(scenario)
            compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
            val source = vm.importDraft!!
            cloud.gate = CompletableDeferred()
            compose.onNodeWithTag("studio-adapt").performScrollTo().performClick()
            compose.waitUntil(20_000) { cloud.calls.get() == 1 }
            scenario.recreate()
            assertEquals(1, cloud.calls.get())
            assertTrue(store.userRepository.listLibrary().isEmpty())
            cloud.gate!!.complete(Unit)
            compose.waitUntil(20_000) { vm.studioResultEditing }
            assertEquals(source.toSnapshot(), (store.importDraftStore.load() as ImportDraftStore.LoadResult.Loaded).snapshot)
            assertTrue(store.userRepository.listLibrary().isEmpty())
            compose.onNodeWithTag("import-text").performTextReplacement("Llegamos temprano al mercado.")
            compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
            compose.onNodeWithTag("import-save-later").performClick()
            compose.waitUntil(20_000) { vm.screen == Screen.Library && !vm.importSaving }
            val document = store.userRepository.listLibrary().single().document
            assertEquals(DocumentSourceKind.PASTE, document.sourceKind)
            assertEquals("AI adaptation", document.sourceName)
            assertEquals("Llegamos temprano al mercado.", store.userRepository.loadDocument(document.id)!!.first.sourceText)
            assertTrue(store.userRepository.history().isEmpty())
            assertEquals(source.toSnapshot(), vm.importDraft!!.toSnapshot())
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val vm = viewModel(scenario)
            compose.waitUntil(20_000) { vm.importDraftRestored }
            assertEquals(original, vm.importDraft?.text)
            assertEquals(1, cloud.calls.get())
        }
    }

    @Test fun practiceEmptyAndGenerateCancelDoNotWriteOrAcceptLateResults() = withStudio { _, store, cloud ->
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val vm = viewModel(scenario)
            compose.waitUntil(20_000) { vm.importDraftRestored }
            compose.onNodeWithText("Vocabulary").performClick()
            compose.onNodeWithText("Practice vocabulary").performClick()
            compose.waitUntil(20_000) { vm.studioPinned != null }
            assertTrue(vm.studioPinned!!.words.isEmpty())
            assertEquals(0, cloud.calls.get())
            compose.onNodeWithText("Back").performClick()
            compose.onNodeWithText("Library").performClick()
            compose.onNodeWithTag("bento-generate").performScrollTo().performClick()
            compose.onNodeWithTag("studio-topic").performTextReplacement("Una mañana en el mercado")
            cloud.gate = CompletableDeferred()
            cloud.deliverLateResponse = true
            compose.onNodeWithTag("studio-request").performScrollTo().performClick()
            compose.waitUntil(20_000) { cloud.calls.get() == 1 }
            compose.runOnIdle { repeat(3) { vm.requestStudioText() } }
            assertEquals(1, cloud.calls.get())
            compose.runOnIdle { vm.leaveTextStudio() }
            compose.waitUntil(20_000) { cloud.cancelled.get() == 1 }
            cloud.gate!!.complete(Unit)
            compose.waitUntil(20_000) { cloud.lateResponses.get() == 1 }
            assertEquals(Screen.Library, vm.screen)
            assertFalse(vm.studioResultEditing)
            assertTrue(store.userRepository.listLibrary().isEmpty())
            assertTrue(store.userRepository.history().isEmpty())
        }
    }

    private fun viewModel(scenario: ActivityScenario<MainActivity>): AppViewModel {
        lateinit var vm: AppViewModel
        scenario.onActivity { vm = ViewModelProvider(it)[AppViewModel::class.java] }
        return vm
    }

    private fun withStudio(block: (IntegrationApplication, AppContainer, MockReaderCloud) -> Unit) = runBlocking {
        val app = ApplicationProvider.getApplicationContext<IntegrationApplication>()
        val draft = "text-studio-synthetic-draft.json"
        val db = "text-studio-synthetic.db"
        val response = """{\"title\":\"El mercado\",\"text\":\"El mercado abrió a las ocho.\",\"level\":\"A2\",\"usedTargetWords\":[],\"uncertainty\":\"CONFIDENT\"}"""
        val cloud = MockReaderCloud(studioResponse = response)
        val store = AppContainer(app, db, draft, llmFactory = { cloud.coordinator })
        cloud.coordinator.saveKey("synthetic-studio-key")
        app.installTestContainer(store)
        try {
            block(app, store, cloud)
        } finally {
            cloud.gate?.complete(Unit)
            app.restoreProductionContainer()
            app.deleteDatabase(db)
            java.io.File(app.noBackupFilesDir, draft).delete()
        }
        Unit
    }
}
