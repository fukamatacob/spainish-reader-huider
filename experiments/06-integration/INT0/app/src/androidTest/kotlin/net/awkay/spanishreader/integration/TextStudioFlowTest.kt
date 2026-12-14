package net.awkay.spanishreader.integration

import android.content.Intent
import android.net.Uri
import android.os.Debug
import android.os.Process
import android.util.Log
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.poc05d.llm.LlmError
import net.awkay.spanishreader.poc05d.llm.LlmHttpResponse
import net.awkay.spanishreader.poc05d.llm.LlmTransportException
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
            compose.onNodeWithTag("studio-adapt").performClick()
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
            compose.waitUntil(20_000) { vm.importDraftRestored && vm.startupResumeDecided }
            assertEquals(original, vm.importDraft?.text)
            assertEquals(1, cloud.calls.get())
        }
    }

    @Test fun clearLeavesResultReviewAndLateAdaptationCannotReplaceNewDraft() = withStudio { app, store, cloud ->
        val original = "La estación abrió a las ocho. Ana compró una entrada."
        val share = Intent(app, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, original)
        ActivityScenario.launch<MainActivity>(share).use { scenario ->
            val vm = viewModel(scenario)
            compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
            compose.onNodeWithTag("studio-adapt").performClick()
            compose.waitUntil(20_000) { vm.studioResultEditing }
            compose.onNodeWithContentDescription("More options").performClick()
            compose.onNodeWithText("Clear").performClick()
            compose.onNodeWithText("Clear").performClick()
            assertFalse(vm.studioResultEditing)

            val replacement = "La biblioteca abrió temprano. Los lectores buscaron novelas."
            compose.onNodeWithTag("import-text").performTextReplacement(replacement)
            compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
            val late = CompletableDeferred<Unit>()
            cloud.gate = late
            cloud.deliverLateResponse = true
            compose.onNodeWithTag("studio-adapt").performClick()
            compose.waitUntil(20_000) { cloud.calls.get() == 2 }
            val newer = "En el jardín crecieron flores. La vecina regó las plantas."
            compose.onNodeWithTag("import-text").performTextReplacement(newer)
            compose.waitUntil(20_000) { cloud.cancelled.get() == 1 }
            late.complete(Unit)
            compose.waitUntil(20_000) { cloud.lateResponses.get() == 1 && vm.importPreview is ImportPreview.Ready }
            assertEquals(newer, vm.importDraft?.text)
            assertFalse(vm.studioResultEditing)
            compose.onNodeWithTag("import-back").performClick()
            compose.waitUntil(20_000) { vm.screen == Screen.Library && !vm.importBusy }
            assertEquals(newer, (store.importDraftStore.load() as ImportDraftStore.LoadResult.Loaded).snapshot.text)
        }
    }

    @Test fun providerFailuresKeepTheOriginalAndAnExplicitRetryCanRecover() = withStudio { app, store, cloud ->
        val original = "La estación abrió a las ocho. Ana compró una entrada."
        val share = Intent(app, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, original)
        ActivityScenario.launch<MainActivity>(share).use { scenario ->
            val vm = viewModel(scenario)
            compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
            cloud.online = false
            compose.onNodeWithTag("studio-adapt").performClick()
            compose.waitUntil(20_000) { vm.studioError?.contains("No internet") == true && !vm.studioRunning }
            assertEquals(0, cloud.calls.get())
            cloud.online = true
            val responses = listOf(401 to "rejected the saved key", 429 to "rate limit",
                503 to "server error", 200 to "invalid response")
            for ((status, message) in responses) {
                cloud.transportOverride = { LlmHttpResponse(status, "{", "application/json", null, null) }
                compose.onNodeWithTag("studio-request").performClick()
                compose.waitUntil(20_000) { vm.studioError?.contains(message) == true && !vm.studioRunning }
                compose.onNodeWithText(vm.studioError!!).assertExists()
                assertEquals(original, vm.importDraft?.text)
            }
            cloud.transportOverride = { throw LlmTransportException(LlmError.Timeout) }
            compose.onNodeWithTag("studio-request").performClick()
            compose.waitUntil(20_000) { vm.studioError?.contains("timed out") == true && !vm.studioRunning }
            assertEquals(original, (store.importDraftStore.load() as ImportDraftStore.LoadResult.Loaded).snapshot.text)
            cloud.transportOverride = null
            compose.onNodeWithTag("studio-request").performClick()
            compose.waitUntil(20_000) { vm.studioResultEditing }
            assertEquals(6, cloud.calls.get())
        }
    }

    @Test fun practiceEmptyAndGenerateCancelDoNotWriteOrAcceptLateResults() = withStudio { _, store, cloud ->
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val vm = viewModel(scenario)
            compose.waitUntil(20_000) { vm.importDraftRestored && vm.startupResumeDecided }
            compose.onNodeWithText("Vocabulary").performClick()
            compose.onNodeWithText("Practice vocabulary").performClick()
            compose.waitUntil(20_000) { vm.studioPinned != null }
            assertTrue(vm.studioPinned!!.words.isEmpty())
            assertEquals(0, cloud.calls.get())
            compose.onNodeWithText("Back").performClick()
            compose.onNodeWithTag("tab-library").performClick()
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

    @Test fun libraryPracticeBackReturnsToLibraryWithoutCloudRequest() = withStudio { _, _, cloud ->
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val vm = viewModel(scenario)
            compose.waitUntil(20_000) { vm.importDraftRestored && vm.startupResumeDecided }
            compose.onNodeWithTag("bento-practice").performScrollTo().performClick()
            compose.waitUntil(20_000) { vm.studioPinned != null }
            assertTrue(vm.studioPinned!!.words.isEmpty())
            assertEquals(0, cloud.calls.get())
            compose.onNodeWithText("Back").performClick()
            compose.waitUntil(20_000) { vm.screen == Screen.Library }
            compose.onNodeWithTag("bento-practice").assertExists()
            assertEquals(0, cloud.calls.get())
        }
    }

    @Test fun txtAdaptOfflineAndMissingKeyRetainProvenanceAndDuplicateUsesExistingFlow() = withStudio { app, store, cloud ->
        val file = java.io.File(app.filesDir, "studio-synthetic.txt")
        file.writeText("\uFEFFLa estación abrió a las ocho.\n\nAna compró una entrada.")
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val vm = viewModel(scenario)
                compose.waitUntil(20_000) { vm.importDraftRestored && vm.startupResumeDecided }
                compose.runOnIdle { vm.importTxt(android.net.Uri.fromFile(file)) }
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                val source = vm.importDraft!!
                assertEquals(DocumentSourceKind.TXT, source.sourceKind)
                assertTrue(source.original!!.hadBom)
                cloud.online = false
                compose.onNodeWithTag("studio-adapt").performClick()
                compose.waitUntil(20_000) { vm.studioError?.contains("No internet") == true }
                assertEquals(0, cloud.calls.get())
                runBlocking { cloud.coordinator.deleteKey() }
                cloud.online = true
                compose.onNodeWithTag("studio-request").performScrollTo().performClick()
                compose.waitUntil(20_000) { vm.studioError?.contains("key") == true && !vm.studioRunning }
                assertEquals(0, cloud.calls.get())
                assertEquals(source.toSnapshot(), (store.importDraftStore.load() as ImportDraftStore.LoadResult.Loaded).snapshot)
                runBlocking { cloud.coordinator.saveKey("synthetic-studio-replacement") }
                compose.onNodeWithTag("studio-request").performScrollTo().performClick()
                compose.waitUntil(20_000) { vm.studioResultEditing }
                val generated = vm.importPreview as ImportPreview.Ready
                val id = store.userRepository.importDocument(generated.document, DocumentSourceKind.PASTE)
                compose.onNodeWithTag("import-save-later").performClick()
                compose.waitUntil(20_000) { vm.pendingImportDuplicate != null }
                compose.onNodeWithTag("import-duplicate-cancel").performClick()
                compose.onNodeWithText("Use original draft").performClick()
                compose.onNodeWithText("Discard result").performClick()
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                assertEquals(source.toSnapshot(), vm.importDraft!!.toSnapshot())
                assertEquals(id, store.userRepository.listLibrary().single().document.id)
                assertTrue(store.userRepository.history().isEmpty())
            }
        } finally {
            file.delete()
        }
    }

    @Test fun practiceSendsSelectedPinnedWordAndCanOpenReviewedResult() = withStudio { _, store, cloud ->
        val db = store.userRepository.databaseForTests()
        assertEquals(6, db.version)
        for ((term, status) in listOf("puesto" to "PINNED", "parque" to "KNOWN")) {
            db.execSQL(
                """INSERT INTO lexical_units(id,identity_key,unit_kind,lemma,normalized_lemma,dictionary_version,
                    gloss_snapshot,display_form,created_at,updated_at) VALUES (?,?, 'FORM_ONLY',?,?,'test',?,?,1,1)""",
                arrayOf("id-$term", "key-$term", term, term, "meaning", term),
            )
            db.execSQL("INSERT INTO saved_words VALUES (?,?,1,1)", arrayOf("id-$term", status))
        }
        val originalWords = store.userRepository.vocabularyEntries()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val vm = viewModel(scenario)
            compose.waitUntil(20_000) { vm.importDraftRestored && vm.startupResumeDecided }
            compose.onNodeWithText("Vocabulary").performClick()
            compose.onNodeWithText("Practice vocabulary").performClick()
            compose.waitUntil(20_000) { vm.studioPinned?.words == listOf("puesto — meaning") }
            compose.onNodeWithTag("studio-request").performScrollTo().performClick()
            compose.waitUntil(20_000) { vm.studioResultEditing }
            assertEquals(1, cloud.calls.get())
            assertTrue(cloud.lastRequestBody!!.contains("puesto"))
            assertFalse(cloud.lastRequestBody!!.contains("parque"))
            assertFalse(cloud.lastRequestBody!!.contains("id-puesto"))
            assertTrue(store.userRepository.listLibrary().isEmpty())
            compose.onNodeWithTag("import-start-reading").performClick()
            compose.waitUntil(20_000) { vm.reader?.readerDocument != null }
            assertEquals("AI generated text", store.userRepository.listLibrary().single().document.sourceName)
            assertEquals(originalWords, store.userRepository.vocabularyEntries())
            assertTrue(store.userRepository.history().isEmpty())
        }
    }

    @Test fun pickerKeepsPriorAdmissionAndCannotReplaceStudioRequestOrResult() = withStudio { app, store, cloud ->
        val file = java.io.File(app.filesDir, "studio-owner-synthetic.txt")
        file.writeText("\uFEFFEl mercado abrió a las ocho.")
        val uri = Uri.fromFile(file)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val vm = viewModel(scenario)
                compose.waitUntil(20_000) { vm.importDraftRestored && vm.startupResumeDecided }
                compose.runOnIdle {
                    assertTrue(vm.beginPickerLaunch())
                    vm.openTextStudio(StudioMode.GENERATE)
                    assertEquals(Screen.Library, vm.screen)
                    vm.clearMessage()
                    vm.finishPickerResult(uri)
                }
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                val original = vm.importDraft!!
                assertEquals(DocumentSourceKind.TXT, original.sourceKind)
                assertTrue(original.original!!.hadBom)
                assertEquals(0, cloud.calls.get())
                cloud.gate = CompletableDeferred()
                compose.runOnIdle { vm.openTextStudio(StudioMode.ADAPT, immediate = true) }
                compose.waitUntil(20_000) { cloud.calls.get() == 1 }
                compose.runOnIdle {
                    assertFalse(vm.beginPickerLaunch())
                    vm.finishPickerResult(uri)
                    assertNotNull(vm.message)
                    assertEquals(Screen.TextStudio, vm.screen)
                    assertSame(original, vm.importDraft)
                    assertNull(vm.pendingFileImport)
                    vm.clearMessage()
                }
                cloud.gate!!.complete(Unit)
                compose.waitUntil(20_000) { vm.studioResultEditing }
                val result = vm.importDraft!!
                val preview = vm.importPreview
                compose.runOnIdle {
                    vm.finishPickerResult(uri)
                    assertNotNull(vm.message)
                    vm.clearMessage()
                    assertSame(result, vm.importDraft)
                    assertSame(preview, vm.importPreview)
                    assertEquals("AI adaptation", result.sourceName)
                    assertEquals(result.text, (preview as ImportPreview.Ready).document.sourceText)
                }
                assertEquals(original.toSnapshot(), (store.importDraftStore.load() as ImportDraftStore.LoadResult.Loaded).snapshot)
                assertTrue(store.userRepository.listLibrary().isEmpty())
                assertEquals(1, cloud.calls.get())
            }
        } finally {
            file.delete()
        }
    }

    @Test fun oldPreviewCannotPublishAfterGeneratedResultAndNavigationCancelsRequest() = withStudio { _, store, cloud ->
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val resumed = CompletableDeferred<Unit>()
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val vm = viewModel(scenario)
                compose.waitUntil(20_000) { vm.importDraftRestored && vm.startupResumeDecided }
                compose.runOnIdle {
                    vm.showPasteEditor()
                    vm.importTestSeams.beforePreviewPublish = {
                        entered.complete(Unit)
                        withContext(NonCancellable) {
                            release.await()
                            resumed.complete(Unit)
                        }
                    }
                    vm.setImportTitle("Original")
                    vm.setImportText("Era una mañana tranquila.")
                }
                compose.waitUntil(20_000) { entered.isCompleted }
                val original = vm.importDraft!!
                compose.runOnIdle {
                    vm.importTestSeams.beforePreviewPublish = null
                    vm.showLibrary()
                    vm.openTextStudio(StudioMode.GENERATE)
                    vm.editStudioTopic("Mercado local")
                    vm.requestStudioText()
                }
                compose.waitUntil(20_000) { vm.studioResultEditing }
                val result = vm.importDraft!!
                release.complete(Unit)
                compose.waitUntil(20_000) { resumed.isCompleted }
                compose.runOnIdle {
                    assertEquals("AI generated text", result.sourceName)
                    assertSame(result, vm.importDraft)
                    assertEquals(result.text, (vm.importPreview as ImportPreview.Ready).document.sourceText)
                    vm.discardStudioResult()
                }
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                assertSame(original, vm.importDraft)
                assertEquals(original.text, (vm.importPreview as ImportPreview.Ready).document.sourceText)
                assertEquals(original.toSnapshot(), (store.importDraftStore.load() as ImportDraftStore.LoadResult.Loaded).snapshot)
                cloud.gate = CompletableDeferred()
                compose.runOnIdle {
                    vm.openTextStudio(StudioMode.GENERATE)
                    vm.editStudioTopic("Una biblioteca")
                    vm.requestStudioText()
                }
                compose.waitUntil(20_000) { cloud.calls.get() == 2 }
                compose.runOnIdle { vm.showHistory() }
                compose.waitUntil(20_000) { cloud.cancelled.get() == 1 }
                assertEquals(Screen.History, vm.screen)
                assertFalse(vm.studioRunning)
                assertSame(original, vm.importDraft)
                assertTrue(store.userRepository.listLibrary().isEmpty())
                assertTrue(store.userRepository.history().isEmpty())
            }
        } finally {
            release.complete(Unit)
        }
    }

    @Test fun boundedStudioAndOfflineReaderInOneProcess() = withStudio { app, store, cloud ->
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val vm = viewModel(scenario)
            compose.waitUntil(20_000) { vm.importDraftRestored && vm.startupResumeDecided }
            val pid = Process.myPid()
            fun sample(stage: String) {
                val runtime = Runtime.getRuntime()
                val memory = Debug.MemoryInfo().also(Debug::getMemoryInfo)
                val line = "stage=$stage pid=$pid heap_used_bytes=${runtime.totalMemory() - runtime.freeMemory()} " +
                    "heap_capacity_bytes=${runtime.totalMemory()} heap_limit_bytes=${runtime.maxMemory()} pss_kib=${memory.totalPss}"
                Log.i("StudioMemory", line)
                println("STUDIO_MEM $line")
            }
            sample("start")
            repeat(3) { iteration ->
                val calls = cloud.calls.get()
                cloud.gate = CompletableDeferred()
                compose.runOnIdle {
                    vm.openTextStudio(StudioMode.GENERATE)
                    vm.editStudioTopic("Tema de cancelación ${iteration + 1}")
                    vm.requestStudioText()
                }
                compose.waitUntil(20_000) { cloud.calls.get() == calls + 1 }
                compose.runOnIdle { vm.leaveTextStudio() }
                compose.waitUntil(20_000) { cloud.cancelled.get() == iteration + 1 }
                cloud.gate!!.complete(Unit)
                cloud.gate = null
                compose.runOnIdle {
                    vm.openTextStudio(StudioMode.GENERATE)
                    vm.editStudioTopic("El mercado ${iteration + 1}")
                    vm.requestStudioText()
                }
                compose.waitUntil(20_000) { vm.studioResultEditing }
                sample("generated-${iteration + 1}")
                compose.runOnIdle { vm.discardStudioResult(); vm.showPasteEditor() }
                val original = "El niño comió una manzana. La fruta era fresca. Número ${iteration + 1}."
                compose.runOnIdle { vm.setImportText(original) }
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                compose.runOnIdle { vm.openTextStudio(StudioMode.ADAPT, immediate = true) }
                compose.waitUntil(20_000) { vm.studioResultEditing }
                val edited = "El niño comió una manzana. La fruta estaba fresca. Día ${iteration + 1}."
                compose.runOnIdle { vm.setImportText(edited) }
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                compose.onNodeWithTag("import-start-reading").performClick()
                compose.waitUntil(20_000) {
                    compose.onAllNodesWithTag("reader-paragraph-0").fetchSemanticsNodes().isNotEmpty()
                }
                val controller = checkNotNull(vm.reader)
                val word = checkNotNull(controller.readerDocument).tokens.first { it.text == "comió" }
                // Fix the lookup input independently of emulator text geometry.
                compose.runOnIdle { controller.onTokenTap(word, System.currentTimeMillis(), 500L) }
                compose.waitUntil(20_000) {
                    val dictionary = controller.lookup
                    val context = controller.contextualTranslation
                    (dictionary is LookupUi.Success || dictionary is LookupUi.Multiple) &&
                        context != null && context.state != "LOADING" &&
                        compose.onAllNodesWithTag("quick-popover").fetchSemanticsNodes().isNotEmpty()
                }
                sample("reader-${iteration + 1}")
                compose.runOnIdle { vm.leaveReader() }
                compose.waitUntil(20_000) { vm.screen == Screen.Library && vm.reader == null }
                assertEquals(original, vm.importDraft?.text)
                assertEquals(pid, Process.myPid())
                assertSame(store, app.container)
                sample("library-${iteration + 1}")
            }
            assertEquals(9, cloud.calls.get())
            assertEquals(3, store.userRepository.listLibrary().size)
            sample("complete")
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
