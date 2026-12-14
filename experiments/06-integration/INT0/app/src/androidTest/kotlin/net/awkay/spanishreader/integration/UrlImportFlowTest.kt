package net.awkay.spanishreader.integration

import android.content.Intent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.poc05a.document.EncodingKind
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import net.awkay.spanishreader.poc05c.web.WebArticleImporter
import net.awkay.spanishreader.poc05c.web.WebFetchResult
import net.awkay.spanishreader.poc05c.web.WebFetcher
import net.awkay.spanishreader.poc05c.web.WebError
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UrlImportFlowTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun libraryAndShareWaitForFetchAndReuseEditableImport() {
        val app = ApplicationProvider.getApplicationContext<IntegrationApplication>()
        val calls = AtomicInteger()
        val cancelled = AtomicInteger()
        val firstFetch = CompletableDeferred<Unit>()
        val readerFetch = CompletableDeferred<Unit>()
        val readerFetchStarted = CompletableDeferred<Unit>()
        val readerFetchCancelled = CompletableDeferred<Unit>()
        val heldProgress = CompletableDeferred<Unit>()
        val releaseProgress = CompletableDeferred<Unit>()
        var holdProgress = false
        val previewEntered = CompletableDeferred<Unit>()
        val releasePreview = CompletableDeferred<Unit>()
        val previewReleased = CompletableDeferred<Unit>()
        val html = """
            <html><head><title>La estación</title></head><body><main><article><h1>La estación</h1>
            <p>En la estación de la ciudad, los viajeros esperan el primer tren del día. El café está listo y los anuncios informan sobre el nuevo horario.</p>
            <p>María compró el billete 🎫 para visitar a su familia. La línea cruza dos valles y llega temprano a un pueblo junto al río.</p>
            <p>El próximo sábado los trabajadores limpiarán los andenes y pondrán nuevos carteles para explicar las rutas.</p>
            ${(1..160).joinToString("") { "<p>Parte $it. El tren atraviesa el campo y los pasajeros miran las montañas desde la ventana.</p>" }}
            </article></main></body></html>
        """.trimIndent()
        val db = "synthetic-url-flow.db"
        val draft = "synthetic-url-flow.json"
        val adaptedText = "La estación está abierta y los viajeros esperan. ".repeat(630).trim()
        val cloud = MockReaderCloud(studioResponse =
            """{\"title\":\"Adaptada\",\"text\":\"$adaptedText\",\"level\":\"A2\",\"usedTargetWords\":[],\"uncertainty\":\"CONFIDENT\"}""")
        runBlocking { cloud.coordinator.saveKey("synthetic-url-fixture-key") }
        val store = AppContainer(app, db, draft, llmFactory = { cloud.coordinator }, articleImporter = WebArticleImporter(WebFetcher { url ->
            when {
                "reader-cancel" in url.toString() -> {
                    readerFetchStarted.complete(Unit)
                    try { readerFetch.await() } finally { readerFetchCancelled.complete(Unit) }
                }
                "reader-error" in url.toString() ->
                    return@WebFetcher WebFetchResult.Failure(WebError("NETWORK_ERROR", "Synthetic Reader failure"))
            }
            when (calls.incrementAndGet()) {
                1 -> try { firstFetch.await() } finally { cancelled.incrementAndGet() }
                3 -> return@WebFetcher WebFetchResult.Failure(WebError("NETWORK_ERROR", "Synthetic failure"))
            }
            WebFetchResult.Success(url, url, 200, "text/html", html, EncodingKind.UTF_8, false, false,
                html.toByteArray().size, emptyList())
        }))
        app.installTestContainer(store)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var vm: AppViewModel
                scenario.onActivity { vm = ViewModelProvider(it)[AppViewModel::class.java] }
                compose.waitUntil(20_000) { vm.importDraftRestored && vm.startupResumeDecided }
                compose.onNodeWithText("Paste text").performClick()
                compose.onNodeWithTag("import-text").performTextReplacement("Texto anterior que debe conservarse.")
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                compose.runOnIdle { vm.leaveImportEditor() }
                compose.waitUntil(20_000) { vm.screen == Screen.Library && !vm.importBusy }
                val original = vm.importDraft
                compose.onNodeWithTag("bento-url").performScrollTo().performClick()
                compose.onNodeWithTag("url-input").performTextReplacement("https://example.com/a?label=synthetic")
                assertEquals(0, calls.get())
                compose.onNodeWithText("Fetch and replace draft").performClick()
                compose.waitUntil(20_000) { calls.get() == 1 }
                compose.onNodeWithText("Cancel").performClick()
                compose.waitUntil(20_000) { cancelled.get() == 1 }
                assertSame(original, vm.importDraft)
                assertTrue(store.userRepository.listLibrary().isEmpty())

                fun share(text: String) {
                    scenario.onActivity { activity ->
                        val launchIntent = activity.intent
                        try {
                            activity.onNewIntent(Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, text))
                        } finally {
                            activity.intent = launchIntent
                        }
                    }
                }
                val source = (1..45).joinToString("\n\n") { "Párrafo $it. El lector conserva su posición cuando cambia la pantalla." }
                val parsed = (TxtImporter.importText(source) as ImportResult.Success).document
                val id = store.userRepository.importDocument(parsed, DocumentSourceKind.TXT)
                val blocks = requireNotNull(store.userRepository.loadDocument(id)).second
                store.userRepository.saveProgress(id, blocks.first().blockId, 0,
                    store.userRepository.beginReaderLifetime(id), 1)
                compose.runOnIdle {
                    vm.readerTestSeams.progressGate = object : ProgressWriteGate {
                        override suspend fun beforeWrite(documentId: String) {
                            if (holdProgress && documentId == id) {
                                heldProgress.complete(Unit)
                                releaseProgress.await()
                            }
                        }
                    }
                    vm.openDocument(id)
                }
                compose.waitUntil(20_000) { vm.reader?.readerDocument != null && vm.reader?.pendingAnchor == null }
                val reader = requireNotNull(vm.reader)
                compose.onNodeWithTag("reader-list").performTouchInput { swipeUp(durationMillis = 400) }
                compose.waitUntil(20_000) {
                    store.userRepository.loadProgress(id)?.anchorBlockId?.let { it != blocks.first().blockId } == true
                }
                val position = requireNotNull(store.userRepository.loadProgress(id))
                fun assertReaderIntact() {
                    assertSame(reader, vm.reader)
                    assertSame(original, vm.importDraft)
                    val saved = requireNotNull(store.userRepository.loadProgress(id))
                    assertEquals(position.anchorBlockId, saved.anchorBlockId)
                    assertEquals(position.anchorOffsetUtf16, saved.anchorOffsetUtf16)
                }

                share("https://example.com/a?label=reader-cancel")
                compose.waitUntil(20_000) { vm.urlInput != null }
                assertEquals(1, calls.get())
                compose.onNodeWithText("Fetch and replace draft").performClick()
                compose.waitUntil(20_000) { readerFetchStarted.isCompleted && vm.urlLoading }
                compose.onNodeWithText("Cancel").performClick()
                compose.waitUntil(20_000) { readerFetchCancelled.isCompleted }
                assertReaderIntact()

                share("https://example.com/a?label=reader-error")
                compose.onNodeWithText("Fetch and replace draft").performClick()
                compose.waitUntil(20_000) { vm.urlError != null && !vm.urlLoading }
                assertReaderIntact()
                compose.onNodeWithText("Cancel").performClick()

                compose.runOnIdle {
                    holdProgress = true
                    val index = requireNotNull(reader.readerDocument).paragraphForBlock(position.anchorBlockId)!!
                    reader.saveAnchor(ReadingAnchor(index, position.anchorBlockId, position.anchorOffsetUtf16))
                }
                compose.waitUntil(20_000) { heldProgress.isCompleted }
                share("https://example.com/a?label=reader-success")
                compose.onNodeWithText("Fetch and replace draft").performClick()
                compose.waitUntil(20_000) { vm.urlInput == null && vm.reader === reader && calls.get() == 2 }
                share("https://example.com/a?label=reader-second")
                compose.waitUntil(20_000) {
                    vm.message == "The first article is opening. Share again when Prepare text is ready."
                }
                assertNull(vm.urlInput)
                assertSame(original, vm.importDraft)
                assertEquals(2, calls.get())
                compose.onNodeWithText("The first article is opening. Share again when Prepare text is ready.").assertExists()
                compose.onNodeWithText("OK").performClick()
                releaseProgress.complete(Unit)
                compose.waitUntil(20_000) {
                    vm.urlError != null || vm.reader == null && vm.screen == Screen.Import && vm.importPreview is ImportPreview.Ready
                }
                assertNull("URL remained open on ${vm.screen}, calls=${calls.get()}, error=${vm.urlError}", vm.urlInput)
                assertNull(vm.reader)
                assertEquals(Screen.Import, vm.screen)
                assertTrue(vm.importPreview is ImportPreview.Ready)
                val saved = requireNotNull(store.userRepository.loadProgress(id))
                assertEquals(position.anchorBlockId, saved.anchorBlockId)
                assertEquals(position.anchorOffsetUtf16, saved.anchorOffsetUtf16)
                assertTrue(vm.importDraft!!.text.length > 8_000)
                val firstArticle = vm.importDraft
                share("https://example.com/a?label=reader-second")
                compose.waitUntil(20_000) { vm.urlInput?.contains("reader-second") == true }
                compose.onNodeWithText("Cancel").performClick()
                assertSame(firstArticle, vm.importDraft)
                assertEquals(2, calls.get())
                compose.onNodeWithTag("studio-adapt").performClick()
                compose.waitUntil(20_000) { vm.studioResultEditing && vm.importPreview is ImportPreview.Ready }
                assertEquals(adaptedText, vm.importDraft!!.text)
                compose.onNodeWithTag("import-save-later").performClick()
                compose.waitUntil(20_000) { vm.screen == Screen.Library && !vm.importBusy }
                val adapted = store.userRepository.listLibrary().single { it.document.title == "Adaptada" }.document
                assertEquals(adaptedText, store.userRepository.loadDocument(adapted.id)!!.first.sourceText)

                val prose = "La estación\r\nhttps://example.com/a?label=synthetic"
                share(prose)
                compose.onNodeWithTag("share-replace-confirm").performClick()
                compose.waitUntil(20_000) { vm.importDraft?.text == prose && vm.importPreview is ImportPreview.Ready }
                assertEquals(2, calls.get())
                compose.onNodeWithText("Import shared link").performScrollTo().performClick()
                compose.onNodeWithText("Fetch and replace draft").performClick()
                compose.waitUntil(20_000) { vm.urlError != null }
                assertEquals(prose, vm.importDraft!!.text)
                compose.onNodeWithText("Cancel").performClick()

                compose.runOnIdle {
                    vm.importTestSeams.beforePreviewPublish = {
                        previewEntered.complete(Unit)
                        withContext(NonCancellable) {
                            releasePreview.await()
                            previewReleased.complete(Unit)
                            error("Synthetic stale preview failure")
                        }
                    }
                    vm.setImportTitle("Original shared title")
                }
                compose.waitUntil(20_000) { previewEntered.isCompleted }
                share("https://example.com/a?label=synthetic")
                compose.waitUntil(20_000) { vm.urlInput != null }
                assertEquals(3, calls.get())
                compose.runOnIdle { vm.setImportText("Stale callback must not modify the source") }
                assertEquals(prose, vm.importDraft!!.text)
                compose.onNodeWithText("Fetch and replace draft").performClick()
                compose.waitUntil(20_000) { vm.screen == Screen.Import && vm.urlInput == null && vm.importPreview is ImportPreview.Ready }
                val resultDraft = vm.importDraft!!
                val resultPreview = vm.importPreview as ImportPreview.Ready
                releasePreview.complete(Unit)
                compose.waitUntil(20_000) { previewReleased.isCompleted }
                compose.runOnIdle {
                    assertSame(resultDraft, vm.importDraft)
                    assertSame(resultPreview, vm.importPreview)
                    assertEquals(resultDraft.text, resultPreview.document.sourceText)
                    vm.importTestSeams.beforePreviewPublish = null
                }
                assertEquals("Web · example.com", vm.importDraft!!.sourceName)
                assertTrue(vm.importDraft!!.text.contains("café"))
                assertEquals(setOf(id, adapted.id), store.userRepository.listLibrary().map { it.document.id }.toSet())
                assertEquals(1, cloud.calls.get())
                compose.onNodeWithTag("studio-adapt").performClick()
                compose.waitUntil(20_000) { vm.studioResultEditing }
                assertTrue(cloud.calls.get() in 1..2)
                assertEquals("AI adaptation", vm.importDraft!!.sourceName)
                compose.onNodeWithText("Use original draft").performClick()
                compose.onNodeWithText("Discard result").performClick()
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                assertEquals("Web · example.com", vm.importDraft!!.sourceName)
                compose.onNodeWithTag("import-text").performTextReplacement("La estación estaba abierta.")
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                compose.onNodeWithTag("import-save-later").performClick()
                compose.waitUntil(20_000) { vm.screen == Screen.Library && !vm.importBusy }
                val document = store.userRepository.listLibrary().single { it.document.id != id && it.document.id != adapted.id }.document
                assertEquals("Web · example.com", document.sourceName)
                assertEquals("La estación estaba abierta.", store.userRepository.loadDocument(document.id)!!.first.sourceText)
                compose.runOnIdle { vm.openDocument(document.id) }
                compose.waitUntil(20_000) { vm.reader?.readerDocument != null }
                assertEquals(4, calls.get())
            }
        } finally {
            firstFetch.complete(Unit)
            readerFetch.complete(Unit)
            releaseProgress.complete(Unit)
            releasePreview.complete(Unit)
            app.restoreProductionContainer()
            app.deleteDatabase(db)
            java.io.File(app.noBackupFilesDir, draft).delete()
        }
    }
}
