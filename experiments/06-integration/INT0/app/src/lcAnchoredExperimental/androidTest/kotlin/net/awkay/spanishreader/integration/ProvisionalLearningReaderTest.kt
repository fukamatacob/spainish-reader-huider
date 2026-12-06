package net.awkay.spanishreader.integration

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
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
import net.awkay.spanishreader.integration.core.userdb.LearningUnitRef
import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProvisionalLearningReaderTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun actuallyVisibleContextLearnsAndNavigatesPassivelyThroughTheSameVocabulary() {
        val app = ApplicationProvider.getApplicationContext<IntegrationApplication>()
        val name = "provisional-reader-${System.nanoTime()}.db"
        val draft = "$name.json"
        val container = AppContainer(app, name, draft)
        val store = container.userRepository
        val runtime = AnchoredReaderPresentationTest.ControlledRuntime()
        app.installTestContainer(container)
        AnchoredStartup.install(app)
        AnchoredProcessRuntime.installForTest(runtime)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var vm: AppViewModel
                scenario.onActivity {
                    vm = ViewModelProvider(it)[AppViewModel::class.java]
                    vm.readerTestSeams.lookupBindingOverride = fixtureBinding()
                }
                compose.waitUntil(20_000) { vm.importDraftRestored }
                compose.onNodeWithText("Paste text").performClick()
                compose.onNodeWithTag("import-text").performTextReplacement("La guagua llegó tarde. La guagua llegó tarde.")
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                compose.onNodeWithTag("import-start-reading").performClick()
                compose.waitUntil(20_000) { vm.reader?.readerDocument != null }
                val reader = requireNotNull(vm.reader)
                val tokens = requireNotNull(reader.readerDocument).tokens.filter { it.text == "guagua" }
                val token = tokens.last()
                compose.runOnIdle { reader.onTokenTap(token, 1000, 500) }
                runtime.awaitStarted()
                assertTrue(store.vocabularyEntries().isEmpty())
                runtime.complete()
                compose.waitUntil(20_000) { store.vocabularyEntries().size == 1 }
                val entry = store.vocabularyEntries().single()
                assertTrue(entry.unit is LearningUnitRef.Provisional)
                assertEquals(1, entry.encounterCount)
                assertEquals("bus", entry.gloss)
                assertEquals(listOf(token.startUtf16), store.highlights(store.history().single().documentId).map { it.tokenStartUtf16 })

                compose.onNodeWithTag("bubble-more").performClick()
                compose.waitUntil(20_000) { reader.contextualStatusTarget == entry.unit }
                compose.onNodeWithTag("full-card-pin").assertIsNotEnabled()
                compose.onNodeWithTag("full-card-context-pin").assertIsEnabled().performClick()
                compose.waitUntil(20_000) { store.learningStatus(entry.unit) == SavedWordStatus.PINNED }
                compose.waitUntil(20_000) { reader.contextualStatus == SavedWordStatus.PINNED && !reader.wordStatusBusy }
                compose.onNodeWithTag("full-card-context-known").performClick()
                compose.waitUntil(20_000) { reader.contextualStatus == SavedWordStatus.KNOWN && !reader.wordStatusBusy }
                val event = store.history().single()
                assertTrue(store.highlights(event.documentId).isEmpty())
                assertEquals(1, runtime.requests.get())

                compose.runOnIdle { vm.leaveReader() }
                compose.onNodeWithTag("tab-vocabulary").performClick()
                compose.waitUntil(20_000) { vm.vocabulary?.any { it.unit == entry.unit } == true }
                compose.onNodeWithTag("vocabulary-filter-known").performClick()
                compose.onNodeWithTag("vocabulary-row-${entry.lexicalUnitId}").performClick()
                compose.waitUntil(20_000) { vm.vocabularyDetail?.entry?.unit == entry.unit }
                compose.onNodeWithText("In context · This occurrence").assertExists()
                val savedContext = requireNotNull(vm.vocabularyDetail).contexts.single()
                val progress = store.loadProgress(event.documentId)
                val recency = store.loadDocument(event.documentId)!!.first.lastOpenedAt
                compose.onNodeWithTag("vocabulary-context-${savedContext.eventId}").performScrollTo().performClick()
                compose.waitUntil(20_000) { vm.reader?.readerDocument != null }
                assertEquals(1, store.history().size)
                assertEquals(progress, store.loadProgress(event.documentId))
                assertEquals(recency, store.loadDocument(event.documentId)!!.first.lastOpenedAt)
                assertEquals(1, runtime.requests.get())
                compose.runOnIdle { vm.leaveReader() }
                compose.waitUntil(20_000) { vm.vocabularyDetail?.entry?.unit == entry.unit && !vm.vocabularyStatusActionsBlocked }
                compose.onNodeWithTag("vocabulary-detail-pin").performClick()
                compose.waitUntil(20_000) { vm.vocabularyDetail?.entry?.status == SavedWordStatus.PINNED }
                assertEquals(SavedWordStatus.PINNED, store.learningStatus(entry.unit))
                assertEquals(1, store.history().size)
            }
        } finally {
            runtime.openGates()
            AnchoredProcessRuntime.resetForTest()
            app.restoreProductionContainer()
            app.deleteDatabase(name)
            java.io.File(app.noBackupFilesDir, draft).delete()
        }
    }
}
