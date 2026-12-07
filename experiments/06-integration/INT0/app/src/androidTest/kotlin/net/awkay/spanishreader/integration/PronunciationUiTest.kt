package net.awkay.spanishreader.integration

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PronunciationUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun exactReaderAndSavedHeadingAndSettingsWithNoCloud() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<IntegrationApplication>()
        val fake = UiSpeechEngine()
        val cloud = MockReaderCloud()
        val db = "pronunciation-ui-test.db"
        val draft = "pronunciation-ui-test.json"
        app.deleteDatabase(db)
        val store = AppContainer(app, db, draft, llmFactory = { cloud.coordinator })
        store.speechFactoryForTest = { fake }
        store.speechPreferencesForTest = object : PronunciationPreferences {
            override var voice: VoiceChoice? = null
            override var rate = SpeechRate.NORMAL
        }
        app.installTestContainer(store)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var vm: AppViewModel
                scenario.onActivity { vm = ViewModelProvider(it)[AppViewModel::class.java] }
                compose.waitUntil(20_000) { vm.importDraftRestored }
                assertEquals(0, fake.initializations)
                fun screenshot(page: String) {
                    if (InstrumentationRegistry.getArguments().getString("ttsScreenshots") != "true") return
                    compose.waitForIdle()
                    val image = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
                    app.openFileOutput("tts-$page.png", android.content.Context.MODE_PRIVATE).use {
                        check(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                    }
                    image.recycle()
                }
                val sentence = "El niño no comió una manzana."
                compose.onNodeWithText("Paste text").performClick()
                compose.onNodeWithTag("import-text").performTextReplacement(sentence)
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                compose.onNodeWithTag("import-start-reading").performClick()
                compose.waitUntil(20_000) { vm.reader?.readerDocument != null }
                val reader = requireNotNull(vm.reader)
                val token = requireNotNull(reader.readerDocument).tokens.single { it.text == "comió" }
                compose.runOnIdle { reader.onTokenTap(token, 1000, 500) }
                compose.onNodeWithTag("pronounce-word").assertDoesNotExist()
                compose.runOnIdle { reader.openCard() }
                compose.waitUntil(20_000) { reader.lookup is LookupUi.Success }
                val word = compose.onNodeWithTag("pronounce-word").performScrollTo()
                assertEquals(0, fake.initializations)
                word.performClick()
                compose.waitForIdle()
                assertEquals(listOf("comió"), fake.spoken)
                screenshot("word")
                word.performClick()
                assertEquals(1, fake.stops)
                val tab = compose.onNodeWithTag("air-tab-sentence")
                if (app.resources.configuration.fontScale >= 1.25f || app.resources.configuration.screenWidthDp < 330) {
                    tab.performScrollTo()
                }
                tab.performClick()
                compose.onNodeWithTag("pronounce-rate-slow").performScrollTo().performClick()
                compose.onNodeWithTag("pronounce-sentence").performScrollTo().performClick()
                compose.waitForIdle()
                assertEquals(sentence, fake.spoken.last())
                screenshot("sentence")
                assertEquals(SpeechRate.SLOW, fake.configuredRate)
                scenario.moveToState(Lifecycle.State.CREATED)
                assertEquals(2, fake.stops)
                assertEquals(1, fake.shutdowns)
                scenario.moveToState(Lifecycle.State.RESUMED)
                assertEquals(2, fake.spoken.size)

                compose.runOnIdle {
                    reader.closeCard()
                    reader.dismissSelection()
                    reader.onTokenTap(token, 1000, 500)
                    reader.openCard()
                }
                compose.waitUntil(20_000) { reader.lookup is LookupUi.Success }
                val translation = compose.onNodeWithTag("air-tab-translation")
                if (app.resources.configuration.fontScale >= 1.25f || app.resources.configuration.screenWidthDp < 330) {
                    translation.performScrollTo()
                }
                translation.performClick()
                if (reader.contextualUiEnabled) compose.waitUntil(40_000) {
                    reader.contextualTranslation?.state in setOf("OK", "ABSTAIN")
                }
                val sense = if (reader.airDictionaryScope) "full-card-translation" else "full-card-context-translation"
                compose.onNodeWithTag(sense).performScrollTo()
                compose.waitUntil(20_000) { reader.airStatusTarget() != null }
                val pinTag = if (requireNotNull(reader.airStatusTarget()).dictionary) "full-card-pin" else "full-card-context-pin"
                compose.onNodeWithTag(pinTag).performScrollTo().performClick()
                compose.waitUntil(20_000) { store.userRepository.vocabularyEntries().isNotEmpty() }

                val pinned = store.userRepository.vocabularyEntries().single()
                compose.runOnIdle { vm.leaveReader() }
                compose.waitUntil(20_000) { vm.screen == Screen.Library }
                compose.runOnIdle { vm.openVocabularyDetail(pinned.lexicalUnitId) }
                compose.waitUntil(20_000) { vm.vocabularyDetail != null }
                val heading = compose.onNodeWithTag("vocabulary-detail-lemma").fetchSemanticsNode()
                    .config[androidx.compose.ui.semantics.SemanticsProperties.Text].single().text
                val history = store.userRepository.history()
                val savedEntries = store.userRepository.vocabularyEntries()
                compose.onNodeWithTag("pronounce-vocabulary").performClick()
                compose.waitForIdle()
                assertEquals(heading, fake.spoken.last())
                screenshot("vocabulary")
                compose.runOnIdle { vm.showSettings() }
                val sample = compose.onNodeWithTag("pronounce-settings").performScrollTo()
                assertTrue(fake.stops >= 3)
                compose.onNodeWithTag("pronounce-choose-voice").performScrollTo().performClick()
                compose.onNodeWithText("Spanish (Spain)").performScrollTo().performClick()
                sample.performScrollTo().performClick()
                compose.waitForIdle()
                assertEquals("es-ES", fake.configuredVoice)
                assertEquals("Hola. Me gusta leer en español.", fake.spoken.last())
                screenshot("settings")
                assertEquals(SpeechRate.SLOW, fake.configuredRate)
                assertEquals(0, cloud.calls.get())
                assertEquals(history, store.userRepository.history())
                assertEquals(savedEntries, store.userRepository.vocabularyEntries())
            }
        } finally {
            app.restoreProductionContainer()
            app.deleteDatabase(db)
            java.io.File(app.noBackupFilesDir, draft).delete()
        }
    }

    private class UiSpeechEngine : SpeechEngine {
        override val name = "fake.local"
        override val label = "Fake local engine"
        override val voices = listOf(
            SpeechVoice("local-mx", "es-MX", "Spanish (Mexico)", false, false),
            SpeechVoice("local-es", "es-ES", "Spanish (Spain)", false, false),
        )
        override val maxInputLength = 4000
        var initializations = 0
        var stops = 0
        var shutdowns = 0
        var configuredRate = SpeechRate.NORMAL
        var configuredVoice: String? = null
        val spoken = mutableListOf<String>()
        private lateinit var listener: (String, SpeechEvent) -> Unit
        override fun initialize(ready: (Boolean) -> Unit, event: (String, SpeechEvent) -> Unit) {
            initializations++
            listener = event
            ready(true)
        }
        override fun configure(voice: SpeechVoice, rate: SpeechRate): Boolean {
            configuredRate = rate
            configuredVoice = voice.locale
            return true
        }
        override fun speak(text: String, id: String): Boolean {
            spoken += text
            listener(id, SpeechEvent.START)
            return true
        }
        override fun stop() { stops++ }
        override fun shutdown() { shutdowns++ }
    }
}
