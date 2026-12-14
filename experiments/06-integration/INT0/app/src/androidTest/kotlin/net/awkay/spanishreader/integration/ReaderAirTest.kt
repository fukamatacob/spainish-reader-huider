package net.awkay.spanishreader.integration

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.assertTextEquals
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
import net.awkay.spanishreader.integration.core.reader.ReaderToken
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderAirTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun bubbleWaitsForFinalContextAndIgnoresSupersededCompletions() {
        val app = ApplicationProvider.getApplicationContext<IntegrationApplication>()
        val originalProvider = ContextualTranslationSeam.provider
        val container = AppContainer(app, "stable-bubble.db", "stable-bubble-draft.json")
        val results = mutableListOf<(String, String?) -> Unit>()
        app.deleteDatabase("stable-bubble.db")
        app.installTestContainer(container)
        ContextualTranslationSeam.install(object : ContextualTranslationSeam.Provider {
            override val actionLabel = "Controlled context"
            override fun isAvailable(tokenText: String) = true
            override fun invalidate(sessionToken: String) = Unit
            override fun request(
                sessionToken: String, blockIndex: Int, tokenText: String, tokenStartUtf16: Int,
                tokenEndUtf16: Int, tapUtf16: Int?, displayVersion: Int,
                factory: LexicalLookupRequestFactory, paragraphId: String, paragraphText: String,
                publish: (ContextualTranslationSeam.View) -> Unit,
            ) {
                results += { state, text ->
                    publish(ContextualTranslationSeam.View(
                        state = state, text = text, displayVersion = displayVersion,
                        sourceStartUtf16 = tokenStartUtf16, sourceEndUtf16 = tokenEndUtf16,
                    ))
                }
            }
        })
        try {
            val share = android.content.Intent(app, MainActivity::class.java)
                .setAction(android.content.Intent.ACTION_SEND).setType("text/plain")
                .putExtra(android.content.Intent.EXTRA_TEXT, "El niño comió una manzana. Después abrió el libro.")
            ActivityScenario.launch<MainActivity>(share).use { scenario ->
                lateinit var vm: AppViewModel
                scenario.onActivity { vm = ViewModelProvider(it)[AppViewModel::class.java] }
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                compose.onNodeWithTag("import-start-reading").performClick()
                compose.waitUntil(20_000) { vm.reader?.readerDocument != null }
                val reader = requireNotNull(vm.reader)
                val tokens = requireNotNull(reader.readerDocument).tokens
                val ate = tokens.single { it.text == "comió" }
                val book = tokens.single { it.text == "libro" }
                fun tap(token: ReaderToken, timestamp: Long) {
                    compose.runOnIdle { reader.onTokenTap(token, timestamp, 500) }
                    compose.waitUntil(20_000) { reader.lookup is LookupUi.Success }
                    compose.onNodeWithTag("bubble-translation", useUnmergedTree = true).assertTextEquals("Looking up…")
                }
                tap(ate, 1000)
                assertTrue(container.userRepository.history().isEmpty())
                tap(book, 2000)
                compose.runOnIdle { results[0]("OK", "superseded") }
                compose.onNodeWithTag("bubble-translation", useUnmergedTree = true).assertTextEquals("Looking up…")
                compose.runOnIdle { results[1]("OK", "volume in context") }
                compose.onNodeWithTag("bubble-translation", useUnmergedTree = true).assertTextEquals("volume in context")
                compose.runOnIdle { results[1]("ERROR", null) }
                compose.onNodeWithTag("bubble-translation", useUnmergedTree = true).assertTextEquals("volume in context")
                tap(ate, 3000)
                val fallback = (reader.lookup as LookupUi.Success).entry.primary
                compose.runOnIdle { results[2]("ABSTAIN", null) }
                compose.onNodeWithTag("bubble-translation", useUnmergedTree = true).assertTextEquals(fallback)
                tap(book, 4000)
                val errorFallback = (reader.lookup as LookupUi.Success).entry.primary
                compose.runOnIdle { results[3]("ERROR", null) }
                compose.onNodeWithTag("bubble-translation", useUnmergedTree = true).assertTextEquals(errorFallback)
                tap(ate, 5000)
                compose.runOnIdle {
                    reader.dismissSelection()
                    results[4]("OK", "dismissed")
                }
                compose.onNodeWithTag("quick-popover").assertDoesNotExist()
            }
        } finally {
            ContextualTranslationSeam.install(originalProvider)
            app.restoreProductionContainer()
            app.deleteDatabase("stable-bubble.db")
            app.deleteFile("stable-bubble-draft.json")
        }
    }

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
                    if (app.resources.configuration.fontScale >= 1.25f ||
                        app.resources.configuration.screenWidthDp < 330) node.performScrollTo()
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
                val body = compose.onNodeWithTag("full-card-body")
                val heading = compose.onNodeWithText("comió")
                heading.performScrollTo()
                val bodyBounds = body.fetchSemanticsNode().boundsInRoot
                val headingBounds = heading.fetchSemanticsNode().boundsInRoot
                assertTrue(headingBounds.top >= bodyBounds.top && headingBounds.bottom <= bodyBounds.bottom)
                val primaryRow = compose.onNodeWithTag("full-card-translation")
                primaryRow.performScrollTo()
                val rowBounds = primaryRow.fetchSemanticsNode().boundsInRoot
                assertTrue(rowBounds.top >= bodyBounds.top && rowBounds.bottom <= bodyBounds.bottom)
                val ruButton = compose.onNodeWithTag("air-action-word_ru").fetchSemanticsNode().boundsInRoot
                val clarifyButton = compose.onNodeWithTag("full-card-ai-clarify").fetchSemanticsNode().boundsInRoot
                if (app.resources.configuration.fontScale >= 1.25f || app.resources.configuration.screenWidthDp < 330) {
                    assertTrue(clarifyButton.top >= ruButton.bottom)
                } else assertTrue(clarifyButton.left >= ruButton.right)
                assertEquals(0, cloud.calls.get())
                fun loading(operation: AirOperation, trigger: () -> Unit) {
                    val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
                    cloud.gate = gate
                    val calls = cloud.calls.get()
                    val captureAnimation = capture && operation == AirOperation.GRAMMAR
                    val freezeAnimation = captureAnimation && app.resources.configuration.fontScale < 1.25f
                    try {
                        if (freezeAnimation) compose.mainClock.autoAdvance = false
                        trigger()
                        if (freezeAnimation) compose.mainClock.advanceTimeBy(2750)
                        compose.waitUntil(20_000) { cloud.calls.get() == calls + 1 }
                        compose.onNodeWithTag("air-writing-${operation.name.lowercase()}").assertExists()
                        compose.onNodeWithTag("air-cancel").assertExists()
                        if (captureAnimation) screenshot("loading-grammar")
                    } finally {
                        if (freezeAnimation) compose.mainClock.autoAdvance = true
                        gate.complete(Unit)
                        cloud.gate = null
                    }
                    result(operation)
                    compose.onNodeWithTag("air-writing-${operation.name.lowercase()}").assertDoesNotExist()
                }
                loading(AirOperation.CLARIFY) { compose.onNodeWithTag("full-card-ai-clarify").performClick() }
                loading(AirOperation.WORD_RU) { compose.onNodeWithTag("air-action-word_ru").performClick() }
                val wordRequest = org.json.JSONObject(cloud.lastRequestBody!!)
                    .getJSONArray("messages").getJSONObject(1).getString("content").lineSequence().first()
                assertEquals("ru", org.json.JSONObject(wordRequest).getString("target_language"))
                compose.waitForIdle()
                compose.onNodeWithText("Russian · AI").assertExists()
                screenshot("translation")
                loading(AirOperation.SENTENCE_EN) { tab("sentence") }
                assertEquals(3, cloud.calls.get())
                loading(AirOperation.SENTENCE_RU) { compose.onNodeWithTag("air-action-sentence_ru").performClick() }
                screenshot("sentence")
                loading(AirOperation.GRAMMAR) { tab("grammar") }
                compose.onNodeWithTag("grammar-TENSE_TIMELINE").assertExists()
                if (app.resources.configuration.fontScale < 1.25f) {
                    val scroll = compose.onNodeWithTag("full-card-body").fetchSemanticsNode()
                        .config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange]
                    assertEquals(0f, scroll.maxValue(), 0f)
                }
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

                cloud.clock += 300_001L
                cloud.deliverLateResponse = false
                val pending = kotlinx.coroutines.CompletableDeferred<Unit>()
                cloud.gate = pending
                val callsBeforeSwitch = cloud.calls.get()
                val cancellationsBeforeSwitch = cloud.cancelled.get()
                compose.runOnIdle {
                    reader.dismissSelection()
                    reader.onTokenTap(token, 10000, 500)
                    reader.openCard()
                }
                tab("sentence")
                compose.waitUntil(20_000) { cloud.calls.get() == callsBeforeSwitch + 1 }
                tab("grammar")
                compose.waitUntil(20_000) {
                    cloud.calls.get() == callsBeforeSwitch + 2 &&
                        cloud.cancelled.get() == cancellationsBeforeSwitch + 1
                }
                tab("sentence")
                assertNotNull(reader.airSlot(AirOperation.SENTENCE_EN).request)
                compose.onNodeWithTag("air-cancel").performClick()
                compose.waitUntil(20_000) { cloud.cancelled.get() == cancellationsBeforeSwitch + 2 }
                pending.complete(Unit)
                assertEquals(callsBeforeSwitch + 2, cloud.calls.get())
                cloud.gate = null
                cloud.grammarResponse = "{"
                tab("grammar")
                compose.runOnIdle { reader.runAir(AirOperation.GRAMMAR, retry = true) }
                compose.waitUntil(20_000) { reader.airSlot(AirOperation.GRAMMAR).error != null }
                compose.onNodeWithText("DeepSeek couldn’t provide a usable grammar explanation. Try again.").assertExists()
                screenshot("failure-grammar")
                assertEquals(callsBeforeSwitch + 3, cloud.calls.get())
                cloud.grammarResponse = response
                compose.onNodeWithTag("full-card-ai-grammar").performClick()
                result(AirOperation.GRAMMAR)
                assertEquals(callsBeforeSwitch + 4, cloud.calls.get())
            }
        } finally {
            app.restoreProductionContainer()
            app.deleteDatabase(db)
            java.io.File(app.noBackupFilesDir, draft).delete()
        }
    }

    @Test fun grammarShowsAllSixVerifiedDiagramsInAir() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<IntegrationApplication>()
        val sentence = "Dímelo: cuando hablábamos, me di cuenta de que las casas blancas estaban vacías."
        val response = sixGrammarDiagramsFixture(sentence, sentence.indexOf("hablábamos"))
        val cloud = MockReaderCloud(grammarResponse = response)
        val db = "air-grammar-diagrams-test.db"
        val draft = "air-grammar-diagrams-test.json"
        app.deleteDatabase(db)
        val container = AppContainer(app, db, draft, llmFactory = { cloud.coordinator })
        cloud.coordinator.saveKey("synthetic-air-grammar")
        app.installTestContainer(container)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var vm: AppViewModel
                scenario.onActivity { vm = ViewModelProvider(it)[AppViewModel::class.java] }
                compose.waitUntil(20_000) { vm.importDraftRestored }
                compose.onNodeWithText("Paste text").performClick()
                val negative = "Si no quieres hacerlo, también está bien."
                compose.onNodeWithTag("import-text").performTextReplacement("$sentence\n\n$negative\n\nVi un quetzalzz.")
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                compose.onNodeWithTag("import-start-reading").performClick()
                compose.waitUntil(20_000) { vm.reader?.readerDocument != null }
                val reader = requireNotNull(vm.reader)
                val token = requireNotNull(reader.readerDocument).tokens.single { it.text == "hablábamos" }
                val negativeToken = requireNotNull(reader.readerDocument).tokens.single { it.text == "quieres" }
                compose.runOnIdle {
                    reader.onTokenTap(negativeToken, 1000, 500)
                    assertEquals(negative, reader.airSource()?.sentence)
                    reader.dismissSelection()
                }
                val short = requireNotNull(reader.readerDocument).tokens.single { it.text == "quetzalzz" }
                compose.runOnIdle { reader.onTokenTap(short, 1000, 500); reader.openCard() }
                compose.waitUntil(20_000) { reader.lookup is LookupUi.Missing }
                if (reader.contextualUiEnabled) compose.waitUntil(40_000) {
                    reader.contextualTranslation?.state in setOf("OK", "ABSTAIN")
                }
                val translation = compose.onNodeWithTag("full-card-body").fetchSemanticsNode()
                val range = translation.config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange]
                assertEquals(0f, range.maxValue(), 0f)
                val noResult = compose.onNodeWithText("No local translation for this form.").fetchSemanticsNode()
                assertTrue(noResult.boundsInRoot.top >= translation.boundsInRoot.top)
                assertTrue(noResult.boundsInRoot.bottom <= translation.boundsInRoot.bottom)
                compose.runOnIdle {
                    reader.dismissSelection()
                    reader.onTokenTap(token, 1000, 500)
                    reader.openCard()
                }
                val grammar = compose.onNodeWithTag("air-tab-grammar")
                if (app.resources.configuration.fontScale >= 1.25f ||
                    app.resources.configuration.screenWidthDp < 330) grammar.performScrollTo()
                grammar.performClick()
                compose.waitUntil(20_000) { reader.airSlot(AirOperation.GRAMMAR).answer != null }
                assertEquals(1, cloud.calls.get())
                val scroll = compose.onNodeWithTag("full-card-body").fetchSemanticsNode()
                    .config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange]
                assertTrue(scroll.maxValue() > 0f)
                val instrument = InstrumentationRegistry.getInstrumentation()
                val capture = InstrumentationRegistry.getArguments().getString("grammarScreenshots") == "true"
                for (kind in net.awkay.spanishreader.poc05d.llm.GrammarKind.entries) {
                    compose.onNodeWithTag("grammar-${kind.name}").performScrollTo().assertExists()
                    if (capture) {
                        compose.waitForIdle()
                        val image = requireNotNull(instrument.uiAutomation.takeScreenshot())
                        app.openFileOutput("air-diagram-${kind.name}.png", android.content.Context.MODE_PRIVATE).use {
                            check(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                        }
                        image.recycle()
                    }
                }
            }
        } finally {
            app.restoreProductionContainer()
            app.deleteDatabase(db)
            java.io.File(app.noBackupFilesDir, draft).delete()
        }
    }

}
