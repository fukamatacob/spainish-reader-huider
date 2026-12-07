package net.awkay.spanishreader.integration

import android.content.Intent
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
        val previewEntered = CompletableDeferred<Unit>()
        val releasePreview = CompletableDeferred<Unit>()
        val previewReleased = CompletableDeferred<Unit>()
        val html = """
            <html><head><title>La estación</title></head><body><main><article><h1>La estación</h1>
            <p>En la estación de la ciudad, los viajeros esperan el primer tren del día. El café está listo y los anuncios informan sobre el nuevo horario.</p>
            <p>María compró el billete 🎫 para visitar a su familia. La línea cruza dos valles y llega temprano a un pueblo junto al río.</p>
            <p>El próximo sábado los trabajadores limpiarán los andenes y pondrán nuevos carteles para explicar las rutas.</p>
            </article></main></body></html>
        """.trimIndent()
        val db = "synthetic-url-flow.db"
        val draft = "synthetic-url-flow.json"
        val cloud = MockReaderCloud(studioResponse =
            """{\"title\":\"Adaptada\",\"text\":\"La estación está abierta.\",\"level\":\"A2\",\"usedTargetWords\":[],\"uncertainty\":\"CONFIDENT\"}""")
        runBlocking { cloud.coordinator.saveKey("synthetic-url-fixture-key") }
        val store = AppContainer(app, db, draft, llmFactory = { cloud.coordinator }, articleImporter = WebArticleImporter(WebFetcher { url ->
            when (calls.incrementAndGet()) {
                1 -> try { firstFetch.await() } finally { cancelled.incrementAndGet() }
                2 -> return@WebFetcher WebFetchResult.Failure(WebError("NETWORK_ERROR", "Synthetic failure"))
            }
            WebFetchResult.Success(url, url, 200, "text/html", html, EncodingKind.UTF_8, false, false,
                html.toByteArray().size, emptyList())
        }))
        app.installTestContainer(store)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var vm: AppViewModel
                scenario.onActivity { vm = ViewModelProvider(it)[AppViewModel::class.java] }
                compose.waitUntil(20_000) { vm.importDraftRestored }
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
                val parsed = (TxtImporter.importText("Documento en lectura.\n\nPosición guardada.") as ImportResult.Success).document
                val id = store.userRepository.importDocument(parsed, DocumentSourceKind.TXT)
                val blocks = requireNotNull(store.userRepository.loadDocument(id)).second
                store.userRepository.saveProgress(id, blocks.last().blockId, 0,
                    store.userRepository.beginReaderLifetime(id), 1)
                compose.runOnIdle { vm.openDocument(id) }
                compose.waitUntil(20_000) { vm.reader?.readerDocument != null }
                val reader = requireNotNull(vm.reader)
                val position = store.userRepository.loadProgress(id)
                share("https://example.com/a?label=reader")
                compose.waitUntil(20_000) { vm.urlInput != null }
                compose.onNodeWithTag("url-input").assertExists()
                assertSame(reader, vm.reader)
                assertEquals(1, calls.get())
                compose.onNodeWithText("Cancel").performClick()
                assertSame(reader, vm.reader)
                assertSame(original, vm.importDraft)
                assertEquals(position, store.userRepository.loadProgress(id))
                compose.onNodeWithContentDescription("Back").performClick()
                compose.waitUntil(20_000) { vm.screen == Screen.Library && vm.reader == null }

                val prose = "La estación\r\nhttps://example.com/a?label=synthetic"
                share(prose)
                compose.onNodeWithTag("share-replace-confirm").performClick()
                compose.waitUntil(20_000) { vm.importDraft?.text == prose && vm.importPreview is ImportPreview.Ready }
                assertEquals(1, calls.get())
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
                assertEquals(2, calls.get())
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
                assertEquals(listOf(id), store.userRepository.listLibrary().map { it.document.id })
                assertEquals(0, cloud.calls.get())
                compose.onNodeWithTag("studio-adapt").performClick()
                compose.waitUntil(20_000) { vm.studioResultEditing }
                assertEquals(1, cloud.calls.get())
                assertEquals("AI adaptation", vm.importDraft!!.sourceName)
                compose.onNodeWithText("Use original draft").performClick()
                compose.onNodeWithText("Discard result").performClick()
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                assertEquals("Web · example.com", vm.importDraft!!.sourceName)
                compose.onNodeWithTag("import-text").performTextReplacement("La estación estaba abierta.")
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                compose.onNodeWithTag("import-save-later").performClick()
                compose.waitUntil(20_000) { vm.screen == Screen.Library && !vm.importBusy }
                val document = store.userRepository.listLibrary().single { it.document.id != id }.document
                assertEquals("Web · example.com", document.sourceName)
                assertEquals("La estación estaba abierta.", store.userRepository.loadDocument(document.id)!!.first.sourceText)
                compose.runOnIdle { vm.openDocument(document.id) }
                compose.waitUntil(20_000) { vm.reader?.readerDocument != null }
                assertEquals(3, calls.get())
            }
        } finally {
            firstFetch.complete(Unit)
            releasePreview.complete(Unit)
            app.restoreProductionContainer()
            app.deleteDatabase(db)
            java.io.File(app.noBackupFilesDir, draft).delete()
        }
    }
}
