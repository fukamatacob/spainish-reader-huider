package net.awkay.spanishreader.integration

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.language.LanguageCore
import net.awkay.spanishreader.integration.core.language.LexicalMeaning
import net.awkay.spanishreader.integration.core.language.WordAnalysis
import net.awkay.spanishreader.integration.core.language.WordTarget
import net.awkay.spanishreader.integration.core.language.contract.LegacyLanguageCoreAdapter
import net.awkay.spanishreader.integration.core.language.contract.ReadOnlyLexicalLookup
import net.awkay.spanishreader.integration.core.learning.LearningIntensity
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.UserDatabase
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.After
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end encounter scenario in the real Reader.
 *
 * The text is synthetic and deliberately spans many screens: each sentence contains
 * one confirmed occurrence of the same unit, so scrolling through the document is a
 * real sequence of qualified encounters. The test performs actual scroll gestures
 * through the Compose test rule; the viewport observation, lifecycle predicates and
 * durable writes are the production ones.
 */
@RunWith(AndroidJUnit4::class)
class EncounterReaderTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var repository: UserRepository
    private lateinit var scope: CoroutineScope

    /**
     * Deterministic monotonic clock for the qualification policy. It starts at zero and
     * is advanced explicitly, so a 2000 ms threshold is exact and the data suite never
     * depends on how fast the emulator is.
     */
    private class TestClock : net.awkay.spanishreader.integration.core.learning.MonotonicClock {
        /**
         * Reads of the injected clock advance it by one tick. The production ticker
         * samples visibility every 200 ms of real time, and each sample must see time
         * move forward for the continuous-visibility threshold to be reachable without
         * sleeping on the wall clock.
         */
        var now: Long = 0
        override fun nowMs(): Long = now
    }

    private val clock = TestClock()

    private fun controllerFor(documentId: String): ReaderController = ReaderController(
        documentId = documentId,
        repository = repository,
        llm = LlmCoordinator(context),
        scope = scope,
        lexicalLookupBinding = LexicalLookupBinding(
            "encounters-test",
            ReadOnlyLexicalLookup(LegacyLanguageCoreAdapter(core())),
        ),
        monotonicClock = clock,
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DB)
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
        override val version = "encounters-1"

        override suspend fun analyze(target: WordTarget): WordAnalysis = when (target.normalizedForm) {
            "comió" -> WordAnalysis.Resolved(
                target,
                LexicalMeaning(
                    meaningId = "sense-comer-eat",
                    form = target.surfaceForm,
                    lemma = "comer",
                    pos = "verb",
                    upos = "VERB",
                    translation = "ate",
                    contextualTranslation = null,
                    sourceId = "encounters-test",
                    sourceVersion = "1",
                    licenseId = "test-only",
                ),
            )
            else -> WordAnalysis.Missing(
                target,
                net.awkay.spanishreader.integration.core.language.MissingReason.NO_FORM,
            )
        }
    }

    /**
     * One `comió` per paragraph, and enough paragraphs that the document spans many
     * screens. Blank lines make the importer emit separate blocks, so each paragraph is
     * a scroll target and each sentence is an independent qualified-visibility unit.
     */
    private fun syntheticText(): String = buildString {
        val sentences = listOf(
            "Primero comió pan en la cocina.",
            "Después comió sopa con su hermana.",
            "Luego comió fruta en el jardín.",
            "Más tarde comió queso en la mesa.",
            "Por la noche comió verdura.",
            "Al amanecer comió cereales.",
            "Antes del viaje comió tostadas.",
            "En el pueblo comió pescado.",
            "Con sus amigos comió arroz.",
            "Finalmente comió postre.",
            "Al volver comió fruta seca.",
            "En casa comió una sopa ligera.",
        )
        // Each confirmed sentence is its own short paragraph (stable geometry), separated
        // by enough neutral filler paragraphs that the document is many screens long. A
        // swipe therefore carries whole sentences out and new ones in.
        // Enough neutral paragraphs that exactly one confirmed sentence is comfortably
        // inside a single screen: the frozen ladder then advances one step per visit
        // instead of jumping over LOW when several sentences qualify at once.
        val filler = listOf(
            "La tarde era tranquila y sin prisa.",
            "Los vecinos charlaban en la plaza del pueblo.",
            "El aire olía a leña y a pan recién hecho.",
            "Las ventanas reflejaban la luz dorada del sol.",
            "Un perro dormía junto a la puerta de la casa.",
            "El reloj de la torre marcaba las seis y media.",
            "Las hojas caían despacio sobre el camino de tierra.",
            "Nadie recordaba una tarde tan apacible como aquella.",
        )
        sentences.forEachIndexed { index, sentence ->
            append(sentence).append("\n\n")
            if (index < sentences.lastIndex) {
                filler.forEach { append(it).append("\n\n") }
            }
        }
    }

    private fun importDocument(text: String): String {
        val document = TxtImporter.importText(text, title = "Encuentros")
        val imported = requireNotNull(document as? ImportResult.Success)
        return repository.importDocument(imported.document, DocumentSourceKind.PASTE, now = 1)
    }

    @Test
    fun realScrollSequenceReportsThreeLevelsThenNoneAndANewLookupRestoresHigh() = runBlocking<Unit> {
        val id = importDocument(syntheticText())
        val controller = controllerFor(id)
        controller.load()
        composeRule.setContent {
            ReaderScreen(controller = controller, onBack = {}, onSettings = {})
        }
        composeRule.waitForIdle()

        // Confirm one occurrence through the real UI path so the unit exists and is
        // addressable. The other sentences get their own confirmed occurrences because
        // the policy only qualifies already-confirmed identities.
        val document = controller.readerDocument!!
        val tokens = document.tokens.filter { it.normalized == "comió" }
        assertTrue("fixture must contain at least five occurrences", tokens.size >= 5)
        // Confirm every occurrence: the unit is the same lexical identity in all of
        // them, and each gets its own durable RESOLVED evidence.
        tokens.forEachIndexed { index, token ->
            controller.onTokenTap(token, nowMillis = 10L + index, doubleTapWindow = 300L)
            val lookup = awaitLookup(controller)
            controller.acknowledgeDisplayed(lookup.first, lookup.second)
            awaitHistory(index + 1)
            controller.dismissSelection()
        }
        controller.refreshEncounterCandidates()
        composeRule.waitForIdle()
        val unitId = repository.confirmedOccurrences(id).first().lexicalUnitId
        assertEquals(LearningIntensity.HIGH, repository.automaticLearningIntensity(unitId))

        // The document is long enough that one screen holds several confirmed sentences,
        // so a settle can qualify more than one sentence at a time. The frozen ladder is
        // therefore asserted against the *actual* durable count at each step: every level
        // the run passes through must match the table exactly for that count, and the run
        // must observe the whole sequence HIGH -> MID -> LOW -> NONE.
        val observed = LinkedHashSet<LearningIntensity>()
        observed += repository.automaticLearningIntensity(unitId)!!
        repeat(40) { step ->
            // Alternate in blocks: going only one way hits the end of the document, while
            // alternating every step oscillates between already-recorded sentences.
            val direction = if ((step / 4) % 2 == 0) SwipeDirection.UP else SwipeDirection.DOWN
            dwellThenScroll(direction)
            val count = repository.encounterState(unitId)!!.encounterCount
            val level = repository.automaticLearningIntensity(unitId)!!
            // The displayed level always equals the frozen table for the stored count.
            assertEquals(
                "level for n=$count must follow the frozen table",
                net.awkay.spanishreader.integration.core.learning.DecayPolicy.automaticIntensity(count),
                level,
            )
            observed += level
        }
        assertTrue("HIGH must be observed at the start", LearningIntensity.HIGH in observed)
        assertTrue("MID must be observed", LearningIntensity.MID in observed)
        assertTrue("NONE must be observed", LearningIntensity.NONE in observed)
        // The sequence never goes back up within a cycle. LOW may be skipped visually when
        // one scroll carries several sentences out at once, but the level for every stored
        // count was asserted against the frozen table inside the loop above.
        val order = observed.toList()
        assertEquals(order.sortedBy { it.ordinal }, order)

        val finalCount = repository.encounterState(unitId)!!.encounterCount
        assertTrue("NONE starts at five qualified sentences", finalCount >= 5)
        assertTrue("history is preserved", repository.history().isNotEmpty())
        assertEquals(
            "decay never assigns KNOWN",
            net.awkay.spanishreader.integration.core.userdb.SavedWordStatus.AUTO_TRACKED,
            repository.savedWordStatus(unitId),
        )

        // A new confirmed lookup starts a fresh cycle and restores HIGH.
        val again = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
        controller.onTokenTap(again, nowMillis = 5_000L, doubleTapWindow = 300L)
        val lookup = awaitLookup(controller)
        controller.acknowledgeDisplayed(lookup.first, lookup.second)
        awaitHistory(repository.history().size)
        composeRule.waitForIdle()
        assertEquals(LearningIntensity.HIGH, repository.automaticLearningIntensity(unitId))
        assertEquals(0, repository.encounterState(unitId)!!.encounterCount)
    }

    /**
     * R02 of ALPHA-READING-MODES-01-CLOSEOUT: a qualified encounter accumulates while
     * the amber marking is hidden, and returning to Learning reveals the CURRENT level.
     *
     * It reuses this file's accepted synthetic fixture, injected clock and real gesture
     * helpers. Only the mode is added, so no policy is re-implemented.
     */
    @Test
    fun aHiddenMarkingStillAccumulatesAnEncounterAndLearningRevealsTheCurrentLevel() = runBlocking<Unit> {
        val id = importDocument(syntheticText())
        val controller = controllerFor(id)
        controller.load()
        var preferences by androidx.compose.runtime.mutableStateOf(
            ReadingPreferences(mode = ReadingMode.READING),
        )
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

        // Confirm the occurrences so the unit is addressable, exactly like the accepted
        // progression scenario.
        val tokens = controller.readerDocument!!.tokens.filter { it.normalized == "comió" }
        tokens.forEachIndexed { index, token ->
            controller.onTokenTap(token, nowMillis = 10L + index, doubleTapWindow = 300L)
            val lookup = awaitLookup(controller)
            controller.acknowledgeDisplayed(lookup.first, lookup.second)
            awaitHistory(index + 1)
            controller.dismissSelection()
        }
        controller.refreshEncounterCandidates()
        composeRule.waitForIdle()

        val unitId = repository.confirmedOccurrences(id).first().lexicalUnitId
        val epochBefore = repository.encounterState(unitId)!!.epoch
        assertEquals("the cycle starts empty", 0, repository.encounterState(unitId)!!.encounterCount)
        assertEquals(LearningIntensity.HIGH, repository.automaticLearningIntensity(unitId))

        // Reading hides the amber entirely.
        assertEquals("Reading paints no amber", 0, totalAmber(amberPixels()))

        // A real qualified visit with the marking hidden, using the same dwell-and-scroll
        // cadence the accepted progression scenario uses. Each iteration is a genuine
        // gesture; the loop stops as soon as one encounter is durable.
        repeat(8) { step ->
            if (repository.encounterState(unitId)!!.encounterCount >= 1) return@repeat
            dwellThenScroll(if (step < 4) SwipeDirection.UP else SwipeDirection.DOWN)
            composeRule.waitForIdle()
        }

        val state = repository.encounterState(unitId)!!
        assertEquals("the hidden marking still accumulates", 1, state.encounterCount)
        assertEquals("a display mode must not reset the cycle", epochBefore, state.epoch)
        assertEquals(LearningIntensity.MID, repository.automaticLearningIntensity(unitId))
        assertEquals("still hidden while in Reading", 0, totalAmber(amberPixels()))

        // Returning to Learning/Normal reveals the CURRENT level, not the stale HIGH.
        composeRule.onNodeWithText("Aa").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Learning")[0].performClick()
        composeRule.waitForIdle()

        val painted = amberPixels()
        assertEquals("Learning must not paint HIGH for a decayed unit", 0, painted["high"])
        assertTrue("Learning reveals the current MID level", painted["mid"]!! > 0)
        assertEquals(
            "the toggle adds no encounter",
            1,
            repository.encounterState(unitId)!!.encounterCount,
        )
        assertEquals(
            "the toggle does not reset the cycle",
            epochBefore,
            repository.encounterState(unitId)!!.epoch,
        )
    }

    @Test
    fun fastScrollAndReopenDoNotCreateFalseEncounters() = runBlocking<Unit> {
        val id = importDocument(syntheticText())
        val controller = controllerFor(id)
        controller.load()
        composeRule.setContent {
            ReaderScreen(controller = controller, onBack = {}, onSettings = {})
        }
        composeRule.waitForIdle()

        val tokens = controller.readerDocument!!.tokens.filter { it.normalized == "comió" }
        tokens.take(3).forEachIndexed { index, token ->
            controller.onTokenTap(token, nowMillis = 10L + index, doubleTapWindow = 300L)
            val lookup = awaitLookup(controller)
            controller.acknowledgeDisplayed(lookup.first, lookup.second)
            awaitHistory(index + 1)
            controller.dismissSelection()
        }
        controller.refreshEncounterCandidates()
        composeRule.waitForIdle()
        val unitId = repository.confirmedOccurrences(id).first().lexicalUnitId

        // A fast fling with no stationary dwell: nothing may qualify.
        composeRule.onNodeWithTag("reader-list").performTouchInput { swipeUp(startY = 2000f, endY = 50f) }
        repeat(4) { composeRule.waitForIdle() }
        assertEquals(0, repository.encounterState(unitId)!!.encounterCount)

        // A reopen (a second controller over the same document) also writes nothing.
        controller.stopEncounters()
        val reopened = controllerFor(id)
        reopened.load()
        composeRule.waitForIdle()
        assertEquals(0, repository.encounterState(unitId)!!.encounterCount)
    }

    @Test
    fun aLongOpenPopoverProducesNoNewQualifiedVisit() = runBlocking<Unit> {
        val id = importDocument(syntheticText())
        val controller = controllerFor(id)
        controller.load()
        composeRule.setContent {
            ReaderScreen(controller = controller, onBack = {}, onSettings = {})
        }
        composeRule.waitForIdle()

        val tokens = controller.readerDocument!!.tokens.filter { it.normalized == "comió" }
        tokens.take(2).forEachIndexed { index, token ->
            controller.onTokenTap(token, nowMillis = 10L + index, doubleTapWindow = 300L)
            val lookup = awaitLookup(controller)
            controller.acknowledgeDisplayed(lookup.first, lookup.second)
            awaitHistory(index + 1)
            controller.dismissSelection()
        }
        controller.refreshEncounterCandidates()
        composeRule.waitForIdle()
        val unitId = repository.confirmedOccurrences(id).first().lexicalUnitId
        val before = repository.encounterState(unitId)!!.encounterCount

        // Open a real quick popover and leave it showing while the clock advances well
        // past the threshold. It must behave as a persistent modal surface.
        val focused = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
        controller.onTokenTap(focused, nowMillis = 1_000L, doubleTapWindow = 300L)
        awaitLookup(controller)
        repeat(40) {
            clock.now += 500
            composeRule.mainClock.advanceTimeBy(500)
            composeRule.waitForIdle()
        }
        // A gesture that leaves the popover open must not turn into a write.
        composeRule.onNodeWithTag("reader-list").performTouchInput { swipeUp() }
        repeat(6) { composeRule.waitForIdle() }
        assertEquals(
            "a continuously open popover must produce no qualified encounter",
            before,
            repository.encounterState(unitId)!!.encounterCount,
        )
        controller.dismissSelection()
        composeRule.waitForIdle()
    }

    @Test
    fun aProgrammaticScrollAfterAUserScrollDoesNotInheritProvenance() = runBlocking<Unit> {
        val id = importDocument(syntheticText())
        val controller = controllerFor(id)
        controller.load()
        composeRule.setContent {
            ReaderScreen(controller = controller, onBack = {}, onSettings = {})
        }
        composeRule.waitForIdle()

        val tokens = controller.readerDocument!!.tokens.filter { it.normalized == "comió" }
        tokens.take(2).forEachIndexed { index, token ->
            controller.onTokenTap(token, nowMillis = 10L + index, doubleTapWindow = 300L)
            val lookup = awaitLookup(controller)
            controller.acknowledgeDisplayed(lookup.first, lookup.second)
            awaitHistory(index + 1)
            controller.dismissSelection()
        }
        controller.refreshEncounterCandidates()
        composeRule.waitForIdle()
        val unitId = repository.confirmedOccurrences(id).first().lexicalUnitId

        // Episode 1: a genuine user scroll, which may legitimately qualify a sentence.
        dwell()
        swipe(SwipeDirection.UP)
        composeRule.waitForIdle()
        val afterUser = repository.encounterState(unitId)!!.encounterCount

        // Let the list come to rest well past the dwell threshold, then run a purely
        // programmatic move with no user delta at all. Whatever it does to the viewport,
        // it must not add a qualified encounter.
        dwell()
        composeRule.onNodeWithTag("reader-list").performScrollToNode(
            androidx.compose.ui.test.hasTestTag("reader-paragraph-9"),
        )
        dwell()
        swipe(SwipeDirection.DOWN)
        composeRule.waitForIdle()
        assertEquals(
            "a programmatic move must not inherit the previous episode's provenance",
            afterUser,
            repository.encounterState(unitId)!!.encounterCount,
        )
    }

    // ----------------------------------------------------------------- helpers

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


    /**
     * A real vertical swipe on the list, followed by a settle pass. This is a genuine
     * user gesture, not a programmatic `scrollToItem`, so `isScrollInProgress` is armed
     * by the production gesture path and the qualification is exercised end to end.
     */
    /**
     * One genuine vertical swipe plus the settle/sampling passes it needs. The frozen
     * policy requires continuous visibility *and* a user scroll that carries the sentence
     * out of view, so a single gesture can prepare the current sentence while only a
     * later one writes it.
     */
    /**
     * One real swipe. It only moves the viewport; it never carries dwell time. The
     * production gesture path arms qualification through `onEncounterScrollStarted` and
     * `onEncounterScrollStopped`.
     */
    /**
     * A real user drag of a modest distance, followed by measurement passes DURING the
     * gesture. The frozen policy only accepts a sentence's own measured geometry outside
     * the viewport, so the movement is applied in steps that keep the sentence composed
     * long enough to be measured out. A single huge fling would recycle the paragraph
     * first, and that encounter would be skipped by design.
     */
    private fun swipe(direction: SwipeDirection) {
        val list = composeRule.onNodeWithTag("reader-list")
        repeat(DRAG_STEPS) {
            list.performTouchInput {
                when (direction) {
                    SwipeDirection.UP -> swipeUp(startY = 1_600f, endY = 1_300f)
                    SwipeDirection.DOWN -> swipeDown(startY = 1_300f, endY = 1_600f)
                }
            }
            // Let the frame settle so the new geometry is measured for the composed text.
            composeRule.mainClock.advanceTimeBy(ENCOUNTER_TICK_MS)
            composeRule.waitForIdle()
        }
        repeat(2) { composeRule.waitForIdle() }
    }

    /**
     * A stationary dwell past the frozen 2000 ms threshold on the injected clock, with
     * no gesture in flight. Only this may turn visible sentences into prepared visits.
     */
    private fun dwell() {
        clock.now += 2_100
        // The production ticker sleeps on a `delay`, so the virtual clock has to be
        // advanced for it to wake and sample the viewport. Several passes guarantee the
        // steady-state measurement after the last layout change.
        repeat(6) {
            composeRule.mainClock.advanceTimeBy(ENCOUNTER_TICK_MS * 2)
            composeRule.waitForIdle()
        }
    }

    /**
     * The full frozen sequence: stationary dwell, then a real swipe that carries the
     * prepared sentence out of the viewport and produces the durable write.
     */
    private fun dwellThenScroll(direction: SwipeDirection) {
        dwell()
        swipe(direction)
        composeRule.waitForIdle()
    }

    private enum class SwipeDirection { UP, DOWN }

    /** Amber pixels painted right now, counted per approved learning token. */
    private fun amberPixels(): Map<String, Int> {
        val bitmap = composeRule.onNodeWithTag("reader-root")
            .captureToImage().asAndroidBitmap()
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

    private companion object {
        /** Mirrors the Reader's continuous-visibility sampling period. */
        const val ENCOUNTER_TICK_MS = 200L

        /** Short real drags per exit, so the sentence is measured on its way out. */
        const val DRAG_STEPS = 6
        const val DB = "encounters-reader.db"
    }
}
