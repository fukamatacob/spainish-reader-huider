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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.userdb.HistoryDisplayPart
import net.awkay.spanishreader.poc05d.llm.GrammarKind
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderTeachingGrammarTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun sixDiagramsCacheBackCancelAndMissingKey() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<IntegrationApplication>()
        val sentence = "Dímelo: cuando hablábamos, me di cuenta de que las casas blancas estaban vacías."
        val start = sentence.indexOf("hablábamos")
        val response = sixGrammarDiagramsFixture(sentence, start)
        val cloud = MockReaderCloud(grammarResponse = response)
        val database = "reader-teaching-grammar-test.db"
        val draft = "reader-teaching-grammar-test-draft.json"
        app.deleteDatabase(database)
        val store = AppContainer(app, database, draft, llmFactory = { cloud.coordinator })
        cloud.coordinator.saveKey("synthetic-grammar")
        app.installTestContainer(store)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var vm: AppViewModel
                scenario.onActivity { vm = ViewModelProvider(it)[AppViewModel::class.java] }
                compose.waitUntil(20_000) { vm.importDraftRestored }
                compose.onNodeWithText("Paste text").performClick()
                compose.onNodeWithTag("import-text").performTextReplacement(sentence)
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                compose.onNodeWithTag("import-start-reading").performClick()
                compose.waitUntil(20_000) { vm.reader?.readerDocument != null }
                val reader = requireNotNull(vm.reader)
                val token = requireNotNull(reader.readerDocument).tokens.single { it.text == "hablábamos" }
                compose.runOnIdle { reader.onTokenTap(token, 1000, 500); reader.openCard() }
                compose.waitUntil(20_000) { reader.selection?.text == "hablábamos" && reader.lookup !is LookupUi.Loading }
                if (reader.contextualUiEnabled) compose.waitUntil(30_000) {
                    reader.contextualTranslation?.state in setOf("OK", "ABSTAIN")
                }
                val contextualOk = reader.contextualTranslation?.state == "OK"
                compose.waitUntil(20_000) {
                    store.userRepository.history().any { event ->
                        event.originalDictionaryResolution != null &&
                            (!contextualOk || event.displays.any { it.part == HistoryDisplayPart.CONTEXTUAL })
                    }
                }
                reader.awaitAcceptedWrites()
                val history = store.userRepository.history()
                val vocabulary = store.userRepository.vocabularyEntries()
                assertEquals(0, cloud.calls.get())
                compose.onNodeWithTag("full-card-ai-translate").performClick()
                compose.waitUntil(20_000) { reader.ai is AiUi.Success }
                val translation = reader.ai
                compose.onNodeWithTag("full-card-ai-grammar").performClick()
                compose.waitUntil(20_000) { reader.ai is AiUi.Grammar }
                assertEquals(2, cloud.calls.get())
                compose.onNodeWithTag("grammar-agreement-group").assertExists()
                compose.onNodeWithTag("grammar-timeline-SIMULTANEOUS").assertExists()
                val instrument = InstrumentationRegistry.getInstrumentation()
                val capture = InstrumentationRegistry.getArguments().getString("grammarScreenshots") == "true"
                GrammarKind.entries.forEach { kind ->
                    compose.onNodeWithTag("grammar-${kind.name}").performScrollTo().assertExists()
                    if (capture) {
                        val image = requireNotNull(instrument.uiAutomation.takeScreenshot())
                        app.openFileOutput("grammar-${kind.name}.png", android.content.Context.MODE_PRIVATE).use {
                            check(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                        }
                        image.recycle()
                    }
                }
                compose.onNodeWithText("Back to word card").performClick()
                assertEquals(translation, compose.runOnIdle { reader.ai })
                assertEquals("hablábamos", reader.selection?.text)
                compose.onNodeWithTag("full-card-ai-grammar").performClick()
                compose.waitUntil(20_000) { reader.ai is AiUi.Grammar }
                assertEquals(2, cloud.calls.get())
                assertEquals(history, store.userRepository.history())
                assertEquals(vocabulary, store.userRepository.vocabularyEntries())

                cloud.clock = 300_001
                cloud.gate = CompletableDeferred()
                compose.runOnIdle { reader.dismissGrammar(); reader.grammar() }
                compose.waitUntil(20_000) { cloud.calls.get() == 3 }
                compose.onNodeWithText("Cancel grammar").performClick()
                compose.waitUntil(20_000) { cloud.cancelled.get() == 1 }
                cloud.gate!!.complete(Unit)
                assertEquals(translation, compose.runOnIdle { reader.ai })

                cloud.coordinator.deleteKey()
                compose.onNodeWithTag("full-card-ai-grammar").performClick()
                compose.waitUntil(20_000) { (reader.ai as? AiUi.Error)?.action == AiAction.GRAMMAR }
                assertEquals(3, cloud.calls.get())

                val phrase = "me di cuenta de"
                val phraseStart = sentence.indexOf(phrase)
                var releasePhrase: (() -> Unit)? = null
                val oldProvider = ContextualTranslationSeam.provider
                ContextualTranslationSeam.install(object : ContextualTranslationSeam.Provider {
                    override val actionLabel = "Synthetic exact phrase"
                    override fun isAvailable(tokenText: String) = tokenText == "cuenta"
                    override fun invalidate(sessionToken: String) = Unit
                    override fun request(
                        sessionToken: String, blockIndex: Int, tokenText: String, tokenStartUtf16: Int,
                        tokenEndUtf16: Int, tapUtf16: Int?, displayVersion: Int,
                        factory: LexicalLookupRequestFactory, paragraphId: String, paragraphText: String,
                        publish: (ContextualTranslationSeam.View) -> Unit,
                    ) {
                        if (isAvailable(tokenText)) {
                            releasePhrase = { publish(ContextualTranslationSeam.View(
                                state = "OK", detectedForm = phrase, multiword = true,
                                sourceStartUtf16 = phraseStart, sourceEndUtf16 = phraseStart + phrase.length,
                                displayVersion = displayVersion,
                            )) }
                        }
                    }
                })
                try {
                    cloud.coordinator.saveKey("synthetic-grammar-two")
                    cloud.grammarResponse = "{}"
                    val phraseToken = requireNotNull(reader.readerDocument).tokens.single { it.text == "cuenta" }
                    compose.runOnIdle {
                        reader.onTokenTap(phraseToken, 3000, 500)
                        reader.openCard()
                        reader.requestContextualTranslation()
                        reader.grammar()
                    }
                    compose.waitUntil(20_000) { reader.ai is AiUi.Error && cloud.calls.get() == 4 }
                    val requestBody = JSONObject(cloud.lastRequestBody!!)
                    val message = requestBody.getJSONArray("messages").getJSONObject(1).getString("content").lineSequence().first()
                    val wordStart = sentence.indexOf("cuenta")
                    assertEquals(wordStart, JSONObject(message).getInt("focusStart"))
                    assertEquals(wordStart + "cuenta".length, JSONObject(message).getInt("focusEnd"))
                    compose.runOnIdle { requireNotNull(releasePhrase).invoke() }
                    cloud.grammarResponse = """{"version":"2.0","sentence":${JSONObject.quote(sentence)},
                        "focusStart":$wordStart,"focusEnd":${wordStart + "cuenta".length},"uncertainty":"CONFIDENT",
                        "explanation":"The speaker realized something.","cards":[{"kind":"EXPRESSION",
                        "parts":[{"role":"EXPRESSION","segments":[{"first":6,"last":9,"text":"$phrase"}]}],
                        "meaning":"I realized","explanation":"A common Spanish expression."}]}"""
                    compose.onNodeWithTag("full-card-ai-retry").performClick()
                    compose.waitUntil(10_000) { cloud.calls.get() == 5 }
                    compose.waitUntil(10_000) { reader.ai != AiUi.GrammarLoading }
                    val retryPayload = JSONObject(cloud.lastRequestBody!!).getJSONArray("messages")
                        .getJSONObject(1).getString("content").lineSequence().first()
                    assertEquals(message, retryPayload)
                    assertTrue("Retry result: ${reader.ai}",
                        reader.ai is AiUi.Grammar)
                    assertEquals("cuenta", (reader.ai as AiUi.Grammar).analysis.focus)
                    assertEquals(5, cloud.calls.get())
                    cloud.gate = CompletableDeferred()
                    cloud.deliverLateResponse = true
                    compose.runOnIdle { reader.dismissGrammar(); reader.grammar() }
                    compose.waitUntil(20_000) { cloud.calls.get() == 6 }
                    val newPayload = JSONObject(cloud.lastRequestBody!!).getJSONArray("messages")
                        .getJSONObject(1).getString("content").lineSequence().first()
                    assertEquals(phraseStart, JSONObject(newPayload).getInt("focusStart"))
                    assertEquals(phraseStart + phrase.length, JSONObject(newPayload).getInt("focusEnd"))
                    cloud.coordinator.saveKey("synthetic-grammar-three")
                    compose.waitUntil(20_000) { cloud.cancelled.get() == 2 }
                    cloud.gate!!.complete(Unit)
                    compose.waitUntil(20_000) { cloud.lateResponses.get() == 1 && reader.ai == AiUi.Idle }
                } finally {
                    ContextualTranslationSeam.install(oldProvider)
                }
            }
        } finally {
            app.restoreProductionContainer()
            app.deleteDatabase(database)
            java.io.File(app.noBackupFilesDir, draft).delete()
        }
    }
}

internal fun sixGrammarDiagramsFixture(sentence: String, start: Int): String =
    """
            {"version":"2.0","sentence":${JSONObject.quote(sentence)},"focusStart":$start,"focusEnd":${start + 10},
            "explanation":"The sentence combines a request with an account of a past discovery.","uncertainty":"CONFIDENT","cards":[
            {"kind":"WORD_FORMATION","parts":[{"role":"STEM","segments":[{"first":4,"last":4,"text":"habl"}]},
            {"role":"ENDING","segments":[{"first":4,"last":4,"text":"ábamos"}]}],"formation":"INFLECTION","explanation":"The ending marks the imperfect and first person plural."},
            {"kind":"CLITIC_BREAKDOWN","parts":[{"role":"VERB","segments":[{"first":1,"last":1,"text":"Dí"}]},
            {"role":"INDIRECT","segments":[{"first":1,"last":1,"text":"me"}]},{"role":"DIRECT","segments":[{"first":1,"last":1,"text":"lo"}]}],
            "explanation":"The attached pronouns mean to me and it."},
            {"kind":"AGREEMENT","parts":[{"role":"PARTICIPANT","segments":[{"first":11,"last":11,"text":"las"}]},
            {"role":"PARTICIPANT","segments":[{"first":12,"last":12,"text":"casas"}]},
            {"role":"PARTICIPANT","segments":[{"first":13,"last":13,"text":"blancas"}]}],
            "features":["FEMININE","PLURAL"],"explanation":"All three forms agree."},
            {"kind":"SYNTAX","parts":[{"role":"VERB","segments":[{"first":4,"last":4,"text":"hablábamos"}]}],
            "inferredSubject":"we","explanation":"The verb ending tells you who was speaking."},
            {"kind":"TENSE_TIMELINE","parts":[{"role":"BACKGROUND","segments":[{"first":4,"last":4,"text":"hablábamos"}]},
            {"role":"BOUNDED","segments":[{"first":6,"last":9,"text":"me di cuenta de"}]}],
            "relation":"SIMULTANEOUS","explanation":"The realization happened during the conversation."},
            {"kind":"EXPRESSION","parts":[{"role":"EXPRESSION","segments":[{"first":6,"last":9,"text":"me di cuenta de"}]}],
            "meaning":"I realized","explanation":"In this context the expression describes realizing something."}]}
        """.trimIndent()
