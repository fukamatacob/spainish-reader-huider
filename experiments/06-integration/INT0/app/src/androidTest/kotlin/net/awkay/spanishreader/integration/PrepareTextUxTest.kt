package net.awkay.spanishreader.integration

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PrepareTextUxTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun inlineSettingsAndBoundedEditorRetainOriginalAndUseExistingRequest() {
        val app = ApplicationProvider.getApplicationContext<IntegrationApplication>()
        val draftName = "prepare-ux-synthetic.json"
        val dbName = "prepare-ux-synthetic.db"
        val prefs = app.getSharedPreferences("text-studio-settings", 0)
        val oldSettings = StudioSettings.load(prefs)
        StudioSettings().save(prefs)
        val paragraph = "В городском музее открылась выставка о старом трамвае. " +
            "Мастера восстановили вагон и показали, как жители добирались до работы сто лет назад."
        val draft = ImportDraft(DocumentSourceKind.PASTE, "Web · museum.example", "История городского трамвая",
            paragraph + "\n\n" + "На выставке можно увидеть фотографии, билеты и карты маршрутов.\n\n" +
                paragraph.repeat(30), titleIsSuggested = false)
        val cloud = MockReaderCloud(studioResponse =
            """{\"title\":\"El tranvía\",\"text\":\"El museo abrió una exposición sobre el tranvía.\",\"level\":\"B1\",\"usedTargetWords\":[],\"uncertainty\":\"CONFIDENT\"}""")
        runBlocking { cloud.coordinator.saveKey("synthetic-prepare-ux-key") }
        val store = AppContainer(app, dbName, draftName, llmFactory = { cloud.coordinator })
        assertTrue(store.importDraftStore.save(draft.toSnapshot()) is ImportDraftStore.SaveResult.Saved)
        app.installTestContainer(store)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var vm: AppViewModel
                scenario.onActivity { vm = ViewModelProvider(it)[AppViewModel::class.java] }
                compose.waitUntil(20_000) { vm.importDraftRestored }
                compose.onNodeWithText("Paste text").performClick()
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                assertFalse(vm.shortenAdaptation)
                compose.onNodeWithText("Web article").assertExists()
                assertSafeLayout(scenario)
                capture(app, "prepare-closed.png")
                compose.onNodeWithContentDescription("Adaptation settings").performClick()
                compose.onNodeWithText("Language level").assertExists()
                assertSafeLayout(scenario)
                capture(app, "prepare-expanded.png")

                compose.onNodeWithText("B1").performClick()
                compose.onNodeWithText("European").performClick()
                compose.onNodeWithTag("prepare-pinned").performClick()
                compose.waitUntil(20_000) { vm.adaptPinnedPreview?.words?.isEmpty() == true }
                compose.onNodeWithText("Pin words in Vocabulary or turn off pinned words.").assertExists()
                compose.onNodeWithTag("studio-adapt").assertIsNotEnabled()
                compose.onNodeWithTag("prepare-pinned").performClick()
                compose.onNodeWithTag("prepare-shorten").performClick()
                assertTrue(vm.shortenAdaptation)
                assertEquals(0, cloud.calls.get())
                compose.onNodeWithContentDescription("Adaptation settings").performClick()
                assertTrue(compose.onAllNodesWithText("Language level").fetchSemanticsNodes().isEmpty())
                assertEquals("B1", StudioSettings.load(prefs).level.name)
                assertEquals(StudioVariant.EUROPEAN, StudioSettings.load(prefs).variant)
                assertFalse(StudioSettings.load(prefs).shorter)

                compose.onNodeWithTag("import-title").performTextReplacement("История трамвая")
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                val original = vm.importDraft!!
                cloud.gate = CompletableDeferred()
                compose.onNodeWithTag("studio-adapt").performClick()
                compose.waitUntil(20_000) { cloud.calls.get() == 1 }
                assertTrue(cloud.lastRequestBody!!.contains("roughly half"))
                assertTrue(cloud.lastRequestBody!!.contains("European Spanish"))
                assertEquals(original.toSnapshot(), vm.importDraft!!.toSnapshot())
                compose.onNodeWithText("Cancel").performScrollTo().performClick()
                compose.waitUntil(20_000) { cloud.cancelled.get() == 1 && vm.importPreview is ImportPreview.Ready }
                assertEquals(original.toSnapshot(), vm.importDraft!!.toSnapshot())
                assertTrue(vm.shortenAdaptation)
                assertTrue(store.userRepository.listLibrary().isEmpty())
                cloud.gate!!.complete(Unit)
                cloud.gate = null
                compose.onNodeWithTag("studio-adapt").performClick()
                compose.waitUntil(20_000) { vm.studioResultEditing }
                compose.onNodeWithText("AI adapted · B1").assertExists()
                compose.onNodeWithText("Use original draft").performClick()
                compose.onNodeWithText("Discard result").performClick()
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                assertEquals(original.toSnapshot(), vm.importDraft!!.toSnapshot())
                compose.onNodeWithTag("import-save-later").assertIsEnabled().performClick()
                compose.waitUntil(20_000) { vm.screen == Screen.Library && !vm.importBusy }
                assertEquals(1, store.userRepository.listLibrary().size)
                assertNull(vm.reader)
                compose.onNodeWithText("Paste text").performClick()
                assertFalse(vm.shortenAdaptation)
            }
        } finally {
            cloud.gate?.complete(Unit)
            oldSettings.save(prefs)
            app.restoreProductionContainer()
            app.deleteDatabase(dbName)
            File(app.noBackupFilesDir, draftName).delete()
        }
    }

    private fun assertSafeLayout(scenario: ActivityScenario<MainActivity>) {
        var safe = Rect.Zero
        scenario.onActivity { activity ->
            val decor = activity.window.decorView
            val insets = ViewCompat.getRootWindowInsets(decor)!!
                .getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            safe = Rect(insets.left.toFloat(), insets.top.toFloat(),
                (decor.width - insets.right).toFloat(), (decor.height - insets.bottom).toFloat())
        }
        fun bounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        val save = bounds("import-save-later")
        val start = bounds("import-start-reading")
        val text = bounds("import-text")
        val adapt = bounds("studio-adapt")
        for (box in listOf(save, start, adapt, text)) {
            assertTrue(box.width > 0 && box.height > 0)
            assertTrue("control $box within $safe", box.left >= safe.left && box.top >= safe.top &&
                box.right <= safe.right && box.bottom <= safe.bottom + 1)
        }
        assertTrue(save.right < start.left)
        assertTrue(adapt.bottom < text.top && text.bottom <= save.top)
    }

    private fun capture(app: IntegrationApplication, name: String) {
        if (!app.packageName.endsWith(".anchored")) return
        val image = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        File(app.filesDir, name).outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        image.recycle()
    }
}
