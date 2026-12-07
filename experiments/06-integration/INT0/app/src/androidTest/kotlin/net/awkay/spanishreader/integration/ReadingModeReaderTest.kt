package net.awkay.spanishreader.integration

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.language.LanguageCore
import net.awkay.spanishreader.integration.core.language.LexicalMeaning
import net.awkay.spanishreader.integration.core.language.MissingReason
import net.awkay.spanishreader.integration.core.language.WordAnalysis
import net.awkay.spanishreader.integration.core.language.WordTarget
import net.awkay.spanishreader.integration.core.language.contract.LegacyLanguageCoreAdapter
import net.awkay.spanishreader.integration.core.language.contract.ReadOnlyLexicalLookup
import net.awkay.spanishreader.integration.core.learning.LearningIntensity
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus
import net.awkay.spanishreader.integration.core.userdb.UserDatabase
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Real-Reader acceptance for the display modes.
 *
 * A synthetic text with one previously marked word is opened in the actual Reader. The
 * test switches Reading/Learning and Normal/Subtle/Off through the real Aa menu, captures
 * the rendered amber, and compares the relevant User DB rows before and after, proving
 * that a display change writes nothing.
 */
@RunWith(AndroidJUnit4::class)
class ReadingModeReaderTest {
    @get:Rule
    val composeRule = createComposeRule()

    private class TestClock : net.awkay.spanishreader.integration.core.learning.MonotonicClock {
        var now: Long = 0
        override fun nowMs(): Long = now
    }

    private lateinit var context: Context
    private lateinit var repository: UserRepository
    private lateinit var scope: CoroutineScope
    private val clock = TestClock()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DB)
        context.getSharedPreferences("reader-display-preferences", Context.MODE_PRIVATE)
            .edit().clear().commit()
        repository = UserRepository(context, UserDatabase(context, DB))
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    }

    @After
    fun tearDown() {
        scope.cancel()
        runCatching { repository.close() }
        context.deleteDatabase(DB)
    }

    private fun core(): LanguageCore = object : LanguageCore {
        override val version = "reading-modes-1"
        override suspend fun analyze(target: WordTarget): WordAnalysis =
            if (target.normalizedForm == "comió") {
                WordAnalysis.Resolved(
                    target,
                    LexicalMeaning(
                        meaningId = "sense-comer-eat",
                        form = target.surfaceForm,
                        lemma = "comer",
                        pos = "verb",
                        upos = "VERB",
                        translation = "ate",
                        contextualTranslation = null,
                        sourceId = "reading-modes-test",
                        sourceVersion = "1",
                        licenseId = "test-only",
                    ),
                )
            } else {
                WordAnalysis.Missing(target, MissingReason.NO_FORM)
            }
    }

    private fun text(): String = buildString {
        append("Ayer comió una manzana en el mercado.\n\n")
        repeat(6) { append("La tarde era tranquila y el pueblo dormía sin prisa.\n\n") }
    }

    private fun controllerFor(documentId: String): ReaderController = ReaderController(
        documentId = documentId,
        repository = repository,
        llm = LlmCoordinator(context),
        scope = scope,
        lexicalLookupBinding = LexicalLookupBinding(
            "reading-modes-test",
            ReadOnlyLexicalLookup(LegacyLanguageCoreAdapter(core())),
        ),
        monotonicClock = clock,
    )

    private fun importDocument(): String {
        val imported = TxtImporter.importText(text(), title = "Modos") as ImportResult.Success
        return repository.importDocument(imported.document, DocumentSourceKind.PASTE, now = 1)
    }

    private suspend fun awaitLookup(controller: ReaderController): Pair<String, Int> {
        repeat(200) {
            when (val lookup = controller.lookup) {
                is LookupUi.Success -> return lookup.sessionId to lookup.displayVersion
                is LookupUi.Multiple -> return lookup.sessionId to lookup.displayVersion
                is LookupUi.Failure -> error("lookup failed: ${lookup.message}")
                else -> Unit
            }
            composeRule.waitForIdle()
            Thread.sleep(20)
        }
        error("lookup did not resolve")
    }

    private suspend fun awaitHistory(expected: Int) {
        repeat(200) {
            if (repository.history().size >= expected) return
            composeRule.waitForIdle()
            Thread.sleep(20)
        }
        error("history never reached $expected")
    }

    /** Amber pixels painted in the given capture, counted per approved token. */
    private fun amberPixels(): Map<String, Int> {
        val bitmap = composeRule.onNodeWithTag("reader-root").captureToImage().asAndroidBitmap()
        val targets = mapOf(
            "high" to ReaderColors.learningHigh,
            "mid" to ReaderColors.learningMid,
            "low" to ReaderColors.learningLow,
        ).mapValues { (_, pigment) -> pigment.copy(alpha = .70f).compositeOver(ReaderColors.paper).toArgb() }
        val counts = mutableMapOf("high" to 0, "mid" to 0, "low" to 0)
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        pixels.forEach { pixel ->
            targets.forEach { (name, color) ->
                if (listOf(0, 8, 16).all { shift ->
                    kotlin.math.abs(((pixel shr shift) and 255) - ((color shr shift) and 255)) <= 1
                }) {
                    counts[name] = counts.getValue(name) + 1
                }
            }
        }
        return counts
    }

    private fun totalAmber(counts: Map<String, Int>): Int = counts.values.sum()

    /**
     * Saves the current Reader frame as ordinary PNG evidence for the review. The files
     * stay inside the app's private storage and are pulled by the executor.
     */
    private fun capture(name: String) {
        val dir = File(
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                .targetContext.filesDir,
            "reading-modes",
        )
        dir.mkdirs()
        val bitmap = composeRule.onNodeWithTag("reader-root").captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { out ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    private fun openAaMenu() {
        composeRule.onNodeWithText("Aa").performClick()
        composeRule.waitForIdle()
    }

    private fun choose(label: String) {
        // The menu labels are unique inside the Aa dropdown.
        composeRule.onAllNodesWithText(label).onFirst().performClick()
        composeRule.waitForIdle()
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.onFirst() =
        this[0]

    /** A snapshot of every User DB fact a display toggle must not change. */
    private fun userDataSnapshot(unitId: String): List<Any?> {
        val state = repository.encounterState(unitId)!!
        return listOf(
            repository.history().size,
            repository.highlights(repository.listLibrary().single().document.id).size,
            repository.savedWordStatus(unitId),
            state.epoch,
            state.encounterCount,
            repository.vocabularyEntries().size,
        )
    }

    @Test
    fun markerComparisonUsesRealReaderLayoutAndStableFocus() = runBlocking<Unit> {
        val text = "Ágil, el pingüino leyó el libro en un día.\n\n" +
            "Cuidadosamente abrió la puerta.\n\n" +
            "Miró el dibujo sobre una hoja de papel durante la tarde."
        val imported = TxtImporter.importText(text, title = "Marcador") as ImportResult.Success
        val id = repository.importDocument(imported.document, DocumentSourceKind.PASTE, now = 1)
        val controller = controllerFor(id)
        controller.load()
        val document = requireNotNull(controller.readerDocument)
        val layouts = mutableMapOf<Int, androidx.compose.ui.text.TextLayoutResult>()
        var preferences by mutableStateOf(ReadingPreferences())
        fun mark(index: Int, phrase: String, level: LearningIntensity):
            net.awkay.spanishreader.integration.core.userdb.HighlightOccurrence {
            val paragraph = document.paragraphs[index]
            val start = paragraph.text.indexOf(phrase)
            require(start >= 0)
            return net.awkay.spanishreader.integration.core.userdb.HighlightOccurrence(
                paragraph.blockId, start, start + phrase.length, intensity = level,
            )
        }
        val marks = listOf(
            listOf(
                mark(0, "Ágil", LearningIntensity.HIGH),
                mark(0, "el", LearningIntensity.MID),
                mark(0, "pingüino", LearningIntensity.HIGH),
                mark(0, "leyó", LearningIntensity.HIGH),
                mark(0, "libro", LearningIntensity.HIGH),
                mark(0, "día", LearningIntensity.LOW),
            ),
            listOf(mark(1, "Cuidadosamente", LearningIntensity.MID)),
            listOf(
                mark(2, "una hoja de papel durante", LearningIntensity.LOW),
                mark(2, "dibujo sobre una hoja de papel", LearningIntensity.HIGH),
                mark(2, "durante la tarde", LearningIntensity.MID),
            ),
        )
        val args = androidx.test.platform.app.InstrumentationRegistry.getArguments()
        val settings = ReaderSettings(
            fontSizeSp = args.getString("markerSize")?.toFloatOrNull() ?: 20f,
            serif = args.getString("markerSerif") != "false",
        )
        composeRule.setContent {
            TerraBentoTheme {
                androidx.compose.foundation.layout.Column(
                    androidx.compose.ui.Modifier
                        .width(285.dp).background(ReaderColors.paper)
                        .padding(16.dp).testTag("reader-root"),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp),
                ) {
                    document.paragraphs.forEach { paragraph ->
                        ReaderParagraphText(
                            paragraph, document, controller, readerTextStyle(settings),
                            preferences, marks[paragraph.index], null,
                            onLayout = { index, layout -> layouts[index] = layout },
                            onPosition = { _, _ -> }, onForget = {},
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            val wrapped = marks[2][1]
            val layout = requireNotNull(layouts[2])
            assertTrue(layout.getLineForOffset(wrapped.tokenStartUtf16) <
                layout.getLineForOffset(wrapped.tokenEndUtf16 - 1))
        }
        val first = composeRule.onNodeWithTag("reader-root").captureToImage().asAndroidBitmap()
        capture("marker-unfocused")
        composeRule.runOnIdle { preferences = preferences.copy(intensity = MarkingIntensity.OFF) }
        composeRule.waitForIdle()
        val off = composeRule.onNodeWithTag("reader-root").captureToImage().asAndroidBitmap()
        assertTrue("amber is visible", !first.sameAs(off))
        composeRule.runOnIdle { preferences = ReadingPreferences() }
        composeRule.waitForIdle()
        assertTrue("a rebuilt marker is pixel-identical",
            first.sameAs(composeRule.onNodeWithTag("reader-root").captureToImage().asAndroidBitmap()))
        composeRule.runOnIdle {
            controller.onTokenTap(document.tokens.single { it.text == "papel" }, 1L, 300L)
        }
        composeRule.waitForIdle()
        capture("marker-focus")
    }

    @Test
    fun switchingModesChangesOnlyThePaintedAmber() = runBlocking<Unit> {
        val id = importDocument()
        val controller = controllerFor(id)
        controller.load()
        var preferences by mutableStateOf(ReadingPreferences())
        composeRule.setContent {
            ReaderScreen(
                controller = controller,
                onBack = {},
                onSettings = {},
                readingPreferences = preferences,
                onReadingModeSelected = { preferences = preferences.copy(mode = it) },
                onMarkingIntensitySelected = { preferences = preferences.copy(intensity = it) },
            )
        }
        composeRule.waitForIdle()

        // Create one genuinely marked word through the real lookup path.
        val token = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
        controller.onTokenTap(token, nowMillis = 1L, doubleTapWindow = 300L)
        val lookup = awaitLookup(controller)
        controller.acknowledgeDisplayed(lookup.first, lookup.second)
        awaitHistory(1)
        controller.dismissSelection()
        composeRule.waitForIdle()

        val unitId = repository.confirmedOccurrences(id).first().lexicalUnitId
        assertEquals(LearningIntensity.HIGH, repository.automaticLearningIntensity(unitId))

        // Learning + Normal is the default and shows the mark.
        val normal = amberPixels()
        assertTrue("the default Learning/Normal marking must be painted", totalAmber(normal) > 0)
        capture("learning-normal")
        val before = userDataSnapshot(unitId)

        // Reading hides it entirely, and writes nothing.
        openAaMenu()
        choose("Reading")
        composeRule.waitForIdle()
        assertEquals("Reading must paint no amber", 0, totalAmber(amberPixels()))
        capture("reading")
        assertEquals("a display change must not touch user data", before, userDataSnapshot(unitId))

        // Back to Learning restores the current underlying mark, not a stale one.
        openAaMenu()
        choose("Learning")
        composeRule.waitForIdle()
        val restored = amberPixels()
        assertTrue("Learning must reveal the current mark again", totalAmber(restored) > 0)
        assertEquals("the same approved token is used", normal["high"], restored["high"])
        assertEquals(before, userDataSnapshot(unitId))

        // Subtle attenuates one step: HIGH is painted as MID, so no HIGH remains.
        openAaMenu()
        choose("Subtle")
        composeRule.waitForIdle()
        val subtle = amberPixels()
        assertEquals("Subtle maps HIGH to MID", 0, subtle["high"])
        assertTrue("Subtle still paints the milder token", subtle["mid"]!! > 0)
        assertEquals(before, userDataSnapshot(unitId))

        // Off paints nothing.
        openAaMenu()
        choose("Off")
        composeRule.waitForIdle()
        assertEquals("Off must paint no amber", 0, totalAmber(amberPixels()))
        capture("learning-off")
        assertEquals(before, userDataSnapshot(unitId))
    }

    @Test
    fun aLookupInReadingStillWritesHistoryAndShowsFocus() = runBlocking<Unit> {
        val id = importDocument()
        val controller = controllerFor(id)
        controller.load()
        var preferences by mutableStateOf(ReadingPreferences(mode = ReadingMode.READING))
        composeRule.setContent {
            ReaderScreen(
                controller = controller,
                onBack = {},
                onSettings = {},
                readingPreferences = preferences,
                onReadingModeSelected = { preferences = preferences.copy(mode = it) },
                onMarkingIntensitySelected = { preferences = preferences.copy(intensity = it) },
            )
        }
        composeRule.waitForIdle()

        val token = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
        controller.onTokenTap(token, nowMillis = 1L, doubleTapWindow = 300L)
        val lookup = awaitLookup(controller)
        controller.acknowledgeDisplayed(lookup.first, lookup.second)
        awaitHistory(1)
        composeRule.waitForIdle()

        // Reading hides the persistent amber, but the blue focus is a separate state and
        // the durable history row was written.
        assertEquals(1, repository.history().size)
        assertNotNull("the focused word keeps its selection", controller.selection)
        assertEquals("Reading paints no persistent amber", 0, totalAmber(amberPixels()))
    }

    @Test
    fun pinnedWordIsHiddenInReadingAndShownInLearning() = runBlocking<Unit> {
        val id = importDocument()
        val controller = controllerFor(id)
        controller.load()
        var preferences by mutableStateOf(ReadingPreferences())
        composeRule.setContent {
            ReaderScreen(
                controller = controller,
                onBack = {},
                onSettings = {},
                readingPreferences = preferences,
                onReadingModeSelected = { preferences = preferences.copy(mode = it) },
                onMarkingIntensitySelected = { preferences = preferences.copy(intensity = it) },
            )
        }
        composeRule.waitForIdle()

        val token = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
        controller.onTokenTap(token, nowMillis = 1L, doubleTapWindow = 300L)
        val lookup = awaitLookup(controller)
        controller.acknowledgeDisplayed(lookup.first, lookup.second)
        awaitHistory(1)
        controller.dismissSelection()
        val unitId = repository.confirmedOccurrences(id).first().lexicalUnitId
        repository.setWordPinned(unitId, true)
        controller.refreshEncounterCandidates()
        composeRule.waitForIdle()
        assertEquals(SavedWordStatus.PINNED, repository.savedWordStatus(unitId))

        // PINNED is always HIGH in Learning.
        val pinned = amberPixels()
        assertTrue("a pinned word is marked in Learning", totalAmber(pinned) > 0)
        assertEquals(LearningIntensity.HIGH, repository.highlights(id).single().intensity)

        // Reading hides pins too.
        openAaMenu()
        choose("Reading")
        composeRule.waitForIdle()
        assertEquals("Reading hides even a pinned marking", 0, totalAmber(amberPixels()))
        assertEquals("the pin is untouched", SavedWordStatus.PINNED, repository.savedWordStatus(unitId))
    }

    @Test
    fun preferencesSurviveReopeningTheReader() = runBlocking<Unit> {
        val id = importDocument()
        val store = ReadingPreferencesStore(context)
        store.save(ReadingPreferences(ReadingMode.READING, MarkingIntensity.SUBTLE))

        // A new controller over the same document, with the stored preference loaded the
        // way AppViewModel does it, keeps both values.
        val controller = controllerFor(id)
        controller.load()
        var preferences by mutableStateOf(store.load())
        composeRule.setContent {
            ReaderScreen(
                controller = controller,
                onBack = {},
                onSettings = {},
                readingPreferences = preferences,
                onReadingModeSelected = { preferences = preferences.copy(mode = it) },
                onMarkingIntensitySelected = { preferences = preferences.copy(intensity = it) },
            )
        }
        composeRule.waitForIdle()
        assertEquals(ReadingMode.READING, preferences.mode)
        assertEquals(MarkingIntensity.SUBTLE, preferences.intensity)
    }

    private companion object {
        const val DB = "reading-modes-reader.db"
    }
}
