package net.awkay.spanishreader.integration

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
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderAirTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun tabsKeepResultsAndOnlyExplicitActionsCallCloud() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<IntegrationApplication>()
        val sentence = "El niño comió una manzana."
        val start = sentence.indexOf("comió")
        val response = """{"version":"2.0","sentence":"$sentence","focusStart":$start,"focusEnd":${start + 5},
            "explanation":"A past action.","uncertainty":"CONFIDENT","cards":[{"kind":"TENSE_TIMELINE",
            "parts":[{"role":"BOUNDED","segments":[{"first":3,"last":3,"text":"comió"}]}],
            "relation":"UNKNOWN","explanation":"A completed past action."}]}"""
        val cloud = MockReaderCloud(grammarResponse = response)
        val db = "air-ui-test.db"
        val draft = "air-ui-test-draft.json"
        app.deleteDatabase(db)
        val container = AppContainer(app, db, draft, llmFactory = { cloud.coordinator })
        cloud.coordinator.saveKey("synthetic-air")
        app.installTestContainer(container)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var vm: AppViewModel
                scenario.onActivity { vm = ViewModelProvider(it)[AppViewModel::class.java] }
                compose.waitUntil(20_000) { vm.importDraftRestored }
                compose.onNodeWithText("Paste text").performClick()
                compose.onNodeWithTag("import-text").performTextReplacement("$sentence\n\nDespués leyó un libro. Su hermana entró en la habitación.")
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                compose.onNodeWithTag("import-start-reading").performClick()
                compose.waitUntil(20_000) { vm.reader?.readerDocument != null }
                val reader = requireNotNull(vm.reader)
                val token = requireNotNull(reader.readerDocument).tokens.single { it.text == "comió" }
                val paragraph = compose.onNodeWithTag("reader-paragraph-0")
                val before = paragraph.fetchSemanticsNode().boundsInRoot
                val capture = InstrumentationRegistry.getArguments().getString("grammarScreenshots") == "true"
                fun screenshot(page: String) {
                    if (!capture) return
                    compose.waitForIdle()
                    val image = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
                    app.openFileOutput("air-$page.png", android.content.Context.MODE_PRIVATE).use {
                        check(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                    }
                    image.recycle()
                }
                screenshot("reader-before")
                compose.runOnIdle { reader.onTokenTap(token, 1000, 500) }
                compose.waitUntil(20_000) { reader.lookup is LookupUi.Success }
                assertEquals(before, paragraph.fetchSemanticsNode().boundsInRoot)
                compose.onNodeWithTag("quick-popover").assertExists()
                screenshot("bubble")
                compose.onNodeWithTag("bubble-more").performClick()
                compose.onNodeWithTag("air-tab-translation").assertExists()
                InstrumentationRegistry.getInstrumentation().uiAutomation.waitForIdle(500, 5000)
                screenshot("translation-idle")
                fun tab(name: String) {
                    val node = compose.onNodeWithTag("air-tab-$name")
                    if (app.resources.configuration.fontScale >= 1.35f) node.performScrollTo()
                    node.performClick()
                }
                fun result(op: AirOperation) = compose.waitUntil(20_000) { reader.airSlot(op).answer != null }
                if (reader.contextualUiEnabled) compose.waitUntil(40_000) {
                    reader.contextualTranslation?.state in setOf("OK", "ABSTAIN")
                }
                val visibleSense = if (reader.airDictionaryScope) "full-card-translation" else "full-card-context-translation"
                compose.onNodeWithTag(visibleSense).performScrollTo()
                compose.waitUntil(20_000) { reader.airStatusTarget() != null }
                val status = requireNotNull(reader.airStatusTarget())
                val pinTag = if (status.dictionary) "full-card-pin" else "full-card-context-pin"
                compose.onNodeWithTag(pinTag).performScrollTo().performClick()
                compose.waitUntil(20_000) {
                    reader.airStatusTarget()?.status ==
                        net.awkay.spanishreader.integration.core.userdb.SavedWordStatus.PINNED
                }
                val unit = if (status.dictionary) {
                    net.awkay.spanishreader.integration.core.userdb.LearningUnitRef.Dictionary(status.id)
                } else requireNotNull(reader.contextualStatusTarget)
                assertEquals(net.awkay.spanishreader.integration.core.userdb.SavedWordStatus.PINNED,
                    container.userRepository.learningStatus(unit))
                val history = container.userRepository.history()
                tab("sentence")
                tab("grammar")
                tab("translation")
                assertEquals(0, cloud.calls.get())
                compose.onNodeWithTag("full-card-ai-clarify").performClick()
                result(AirOperation.CLARIFY)
                compose.onNodeWithTag("air-action-word_ru").performClick()
                result(AirOperation.WORD_RU)
                val wordRequest = org.json.JSONObject(cloud.lastRequestBody!!)
                    .getJSONArray("messages").getJSONObject(1).getString("content").lineSequence().first()
                assertEquals("ru", org.json.JSONObject(wordRequest).getString("target_language"))
                compose.waitForIdle()
                compose.onNodeWithText("Russian · AI").assertExists()
                screenshot("translation")
                tab("sentence")
                compose.onNodeWithTag("full-card-ai-translate").performClick()
                result(AirOperation.SENTENCE_EN)
                compose.onNodeWithTag("air-action-sentence_ru").performClick()
                result(AirOperation.SENTENCE_RU)
                screenshot("sentence")
                tab("grammar")
                compose.onNodeWithTag("full-card-ai-grammar").performClick()
                result(AirOperation.GRAMMAR)
                compose.onNodeWithTag("grammar-TENSE_TIMELINE").assertExists()
                screenshot("grammar")
                tab("translation")
                assertNotNull(reader.airSlot(AirOperation.CLARIFY).answer)
                tab("sentence")
                assertNotNull(reader.airSlot(AirOperation.SENTENCE_EN).answer)
                assertEquals(5, cloud.calls.get())
                assertEquals(history, container.userRepository.history())
                cloud.clock = 300_001L
                cloud.gate = kotlinx.coroutines.CompletableDeferred()
                compose.runOnIdle { reader.runAir(AirOperation.SENTENCE_EN) }
                compose.waitUntil(20_000) { cloud.calls.get() == 6 }
                tab("grammar")
                compose.onNodeWithTag("air-cancel").performClick()
                compose.waitUntil(20_000) { cloud.cancelled.get() == 1 }
                cloud.gate!!.complete(Unit)
                assertNotNull(reader.airSlot(AirOperation.SENTENCE_EN).answer)
                assertNotNull(reader.airSlot(AirOperation.GRAMMAR).answer)
                cloud.clock = 300_001L
                cloud.gate = kotlinx.coroutines.CompletableDeferred()
                cloud.deliverLateResponse = true
                compose.runOnIdle { reader.runAir(AirOperation.SENTENCE_EN) }
                compose.waitUntil(20_000) { cloud.calls.get() == 7 }
                tab("grammar")
                assertTrue(reader.airSlot(AirOperation.SENTENCE_EN).loading)
                assertNotNull(reader.airSlot(AirOperation.SENTENCE_EN).answer)
                cloud.coordinator.saveKey("synthetic-air-rotated")
                compose.waitUntil(20_000) { cloud.cancelled.get() == 2 }
                cloud.gate!!.complete(Unit)
                compose.waitUntil(20_000) { cloud.lateResponses.get() == 1 && !reader.airBusy }
                assertNull(reader.airSlot(AirOperation.SENTENCE_EN).answer)
                assertNull(reader.airSlot(AirOperation.CLARIFY).answer)

                cloud.online = false
                compose.runOnIdle { reader.runAir(AirOperation.SENTENCE_RU) }
                compose.waitUntil(20_000) { reader.airSlot(AirOperation.SENTENCE_RU).error != null }
                assertEquals(7, cloud.calls.get())
                val frozen = reader.airSlot(AirOperation.SENTENCE_RU).request
                cloud.online = true
                compose.runOnIdle { reader.runAir(AirOperation.SENTENCE_RU, retry = true) }
                result(AirOperation.SENTENCE_RU)
                assertEquals(frozen, reader.airSlot(AirOperation.SENTENCE_RU).request)
                assertEquals(8, cloud.calls.get())
                val oldProvider = ContextualTranslationSeam.provider
                var publishPhrase: (() -> Unit)? = null
                var phraseGloss = "ate an apple"
                ContextualTranslationSeam.install(object : ContextualTranslationSeam.Provider {
                    override val actionLabel = "Synthetic delayed phrase"
                    override fun isAvailable(tokenText: String) = tokenText == "comió"
                    override fun invalidate(sessionToken: String) = Unit
                    override fun request(
                        sessionToken: String, blockIndex: Int, tokenText: String, tokenStartUtf16: Int,
                        tokenEndUtf16: Int, tapUtf16: Int?, displayVersion: Int,
                        factory: LexicalLookupRequestFactory, paragraphId: String, paragraphText: String,
                        publish: (ContextualTranslationSeam.View) -> Unit,
                    ) {
                        if (!isAvailable(tokenText)) return
                        publishPhrase = {
                            val phrase = "comió una manzana"
                            publish(ContextualTranslationSeam.View(
                                state = "OK", text = phraseGloss, detectedForm = phrase, multiword = true,
                                sourceStartUtf16 = tokenStartUtf16, sourceEndUtf16 = tokenStartUtf16 + phrase.length,
                                displayVersion = displayVersion,
                            ))
                        }
                    }
                })
                try {
                    cloud.gate = null
                    compose.runOnIdle {
                        reader.dismissSelection()
                        reader.onTokenTap(token, 10000, 500)
                        reader.openCard()
                        reader.requestContextualTranslation()
                        reader.runAir(AirOperation.CLARIFY)
                    }
                    result(AirOperation.CLARIFY)
                    compose.runOnIdle { reader.runAir(AirOperation.SENTENCE_EN) }
                    result(AirOperation.SENTENCE_EN)
                    compose.runOnIdle { reader.runAir(AirOperation.SENTENCE_RU) }
                    result(AirOperation.SENTENCE_RU)

                    cloud.gate = kotlinx.coroutines.CompletableDeferred()
                    cloud.deliverLateResponse = true
                    val calls = cloud.calls.get()
                    compose.runOnIdle { reader.runAir(AirOperation.WORD_RU) }
                    compose.waitUntil(20_000) { cloud.calls.get() == calls + 1 }
                    compose.runOnIdle { requireNotNull(publishPhrase).invoke() }
                    compose.waitUntil(20_000) { cloud.cancelled.get() == 3 }
                    cloud.gate!!.complete(Unit)
                    compose.waitUntil(20_000) { cloud.lateResponses.get() == 2 }
                    assertNull(reader.airSlot(AirOperation.CLARIFY).answer)
                    assertNull(reader.airSlot(AirOperation.WORD_RU).answer)
                    assertNotNull(reader.airSlot(AirOperation.SENTENCE_EN).answer)
                    assertNotNull(reader.airSlot(AirOperation.SENTENCE_RU).answer)
                    tab("sentence")
                    val rendered = compose.onNodeWithTag("air-original-sentence").fetchSemanticsNode()
                        .config[androidx.compose.ui.semantics.SemanticsProperties.Text].single()
                    val highlight = rendered.spanStyles.single()
                    assertEquals("comió una manzana", rendered.text.substring(highlight.start, highlight.end))
                    screenshot("sentence-mwe")
                    assertEquals(calls + 1, cloud.calls.get())

                    compose.runOnIdle { reader.runAir(AirOperation.WORD_RU, retry = true) }
                    assertEquals(calls + 1, cloud.calls.get())
                    compose.runOnIdle {
                        phraseGloss = "ate an apple as part of the meal, finishing the whole piece of fruit"
                        publishPhrase = null
                        reader.dismissSelection()
                        reader.onTokenTap(token, 11000, 500)
                        reader.requestContextualTranslation()
                        requireNotNull(publishPhrase).invoke()
                    }
                    val bubble = compose.onNodeWithTag("quick-popover")
                    bubble.assertExists()
                    assertEquals(before, paragraph.fetchSemanticsNode().boundsInRoot)
                    screenshot("bubble-long-mwe")
                    compose.onNodeWithTag("bubble-more").performClick()
                    compose.onNodeWithTag("air-tab-translation").assertExists()
                    assertEquals(calls + 1, cloud.calls.get())
                } finally {
                    ContextualTranslationSeam.install(oldProvider)
                }
                compose.runOnIdle { reader.closeCard() }
                assertNull(reader.airSlot(AirOperation.SENTENCE_EN).answer)
            }
        } finally {
            app.restoreProductionContainer()
            app.deleteDatabase(db)
            java.io.File(app.noBackupFilesDir, draft).delete()
        }
    }
}
