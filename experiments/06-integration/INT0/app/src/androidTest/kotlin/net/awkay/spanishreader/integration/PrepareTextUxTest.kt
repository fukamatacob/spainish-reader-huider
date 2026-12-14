package net.awkay.spanishreader.integration

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextRange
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
                List(30) { paragraph }.joinToString(" "), titleIsSuggested = false)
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
                compose.waitUntil(20_000) { vm.importDraftRestored && vm.startupResumeDecided }
                compose.onNodeWithText("Paste text").performClick()
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                assertFalse(vm.shortenAdaptation)
                compose.onNodeWithText("Web article").assertExists()
                assertSafeLayout(scenario)
                capture(app, "prepare-closed.png")
                compose.onNodeWithContentDescription("Adaptation settings").performClick()
                compose.onNodeWithText("Language level").assertExists()
                assertSafeLayout(scenario)
                assertControlAlignment()
                capture(app, "prepare-expanded.png")

                compose.onNodeWithText("B1").performClick()
                compose.onNodeWithTag("prepare-level-B1").assertIsSelected()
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
                compose.onNodeWithText("Cancel").performClick()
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
                compose.onNodeWithContentDescription("More options").performClick()
                compose.onNodeWithText("Use sample text").performClick()
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
            }
        } finally {
            cloud.gate?.complete(Unit)
            oldSettings.save(prefs)
            app.restoreProductionContainer()
            app.deleteDatabase(dbName)
            File(app.noBackupFilesDir, draftName).delete()
        }
    }

    @Test fun enlargedFontEditorAndFooterRemainReachableWithIme() {
        val app = ApplicationProvider.getApplicationContext<IntegrationApplication>()
        val store = AppContainer(app, "prepare-ime-synthetic.db", "prepare-ime-synthetic.json")
        app.installTestContainer(store)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var vm: AppViewModel
                scenario.onActivity { vm = ViewModelProvider(it)[AppViewModel::class.java] }
                compose.waitUntil(20_000) { vm.importDraftRestored && vm.startupResumeDecided }
                compose.onNodeWithText("Paste text").performClick()
                compose.runOnIdle { vm.setImportText("Un artículo sintético para verificar el teclado.") }
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                compose.onNodeWithContentDescription("Adaptation settings").performClick()
                val editor = compose.onNodeWithTag("import-text")
                if (!editor.isDisplayed()) editor.performScrollTo()
                editor.performClick()
                scenario.onActivity { activity ->
                    androidx.core.view.WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                        .show(WindowInsetsCompat.Type.ime())
                }
                var imeTop = 0f
                val deadline = android.os.SystemClock.uptimeMillis() + 8_000
                while (imeTop == 0f && android.os.SystemClock.uptimeMillis() < deadline) {
                    scenario.onActivity { activity ->
                        val view = activity.window.decorView
                        val insets = ViewCompat.getRootWindowInsets(view)
                        if (insets?.isVisible(WindowInsetsCompat.Type.ime()) == true) {
                            imeTop = (view.height - insets.getInsets(WindowInsetsCompat.Type.ime()).bottom).toFloat()
                        }
                    }
                    if (imeTop == 0f) Thread.sleep(100)
                }
                assertTrue("IME must be visible", imeTop > 0)
                for (tag in listOf("import-save-later", "import-start-reading")) {
                    val bounds = compose.onNodeWithTag(tag).assertIsEnabled().fetchSemanticsNode().boundsInRoot
                    assertTrue("$tag overlaps the IME: $bounds, IME top $imeTop",
                        bounds.height > 0 && bounds.bottom <= imeTop + 1)
                }
                compose.onNodeWithTag("import-text").performTextReplacement("Texto editable con el teclado abierto.")
                compose.waitUntil(20_000) { vm.importDraft?.text == "Texto editable con el teclado abierto." }
                val field = compose.onNodeWithTag("import-text")
                val longText = "Texto para cortar. " + "Una frase del artículo. ".repeat(420)
                field.performTextReplacement(longText)
                compose.waitUntil(20_000) { vm.importDraft?.text == longText }
                field.performTextInputSelection(TextRange(0, 6))
                field.performSemanticsAction(SemanticsActions.CopyText) { it() }
                field.performTextInputSelection(TextRange(0, 6))
                field.performSemanticsAction(SemanticsActions.CutText) { it() }
                compose.waitUntil(20_000) { vm.importDraft?.text == longText.drop(6) }
                field.performSemanticsAction(SemanticsActions.PasteText) { it() }
                compose.waitUntil(20_000) { vm.importDraft?.text == longText }
                field.performTextInputSelection(TextRange(6))
                field.performTextInput("nuevo ")
                compose.waitUntil(20_000) { vm.importDraft?.text == "Texto nuevo " + longText.drop(6) }
                var expected = "Texto nuevo " + longText.drop(6)
                repeat(2) { index ->
                    val offset = if (index == 0) expected.length / 2 else expected.length
                    field.performTextInputSelection(TextRange(offset))
                    field.performTextInput("EDIT")
                    expected = expected.substring(0, offset) + "EDIT" + expected.substring(offset)
                    compose.waitUntil(20_000) { vm.importDraft?.text == expected }
                }
                field.performTextInputSelection(TextRange(expected.length - 4, expected.length))
                scenario.onActivity { activity ->
                    androidx.core.view.WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                        .hide(WindowInsetsCompat.Type.ime())
                }
                compose.waitForIdle()
                field.performTextInput("fin")
                compose.waitUntil(20_000) { vm.importDraft?.text == expected.dropLast(4) + "fin" }


            }
        } finally {
            app.restoreProductionContainer()
            app.deleteDatabase("prepare-ime-synthetic.db")
            File(app.noBackupFilesDir, "prepare-ime-synthetic.json").delete()
        }
    }

    private fun assertControlAlignment() {
        fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val cells = listOf("A1", "A2", "B1", "B2", "C1").map { bounds("prepare-level-$it") }
        val track = bounds("prepare-level-track")
        assertTrue(cells.all { kotlin.math.abs(it.width - cells.first().width) <= 1f && it.top == cells.first().top })
        assertTrue(kotlin.math.abs(cells.first().left - track.left) <= 1f)
        assertTrue(kotlin.math.abs(cells.last().right - track.right) <= 1f)
        assertTrue(cells.zipWithNext().all { (left, right) -> kotlin.math.abs(left.right - right.left) <= 1f })
        compose.onNodeWithTag("prepare-level-A2").assertIsSelected()
        val indicatorXs = listOf("prepare-variant-mark-LATIN_AMERICAN",
            "prepare-variant-mark-EUROPEAN", "prepare-pinned-mark").map { bounds(it).center.x }
        val labelXs = listOf("prepare-variant-label-LATIN_AMERICAN",
            "prepare-variant-label-EUROPEAN", "prepare-pinned-label").map { bounds(it).left }
        assertTrue(indicatorXs.all { kotlin.math.abs(it - indicatorXs.first()) <= 1f })
        assertTrue(labelXs.all { kotlin.math.abs(it - labelXs.first()) <= 1f })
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
