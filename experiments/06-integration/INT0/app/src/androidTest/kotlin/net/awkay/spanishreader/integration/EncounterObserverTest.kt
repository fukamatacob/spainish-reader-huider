package net.awkay.spanishreader.integration

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import net.awkay.spanishreader.integration.core.learning.EncounterForegroundState
import net.awkay.spanishreader.integration.core.learning.EncounterUpdate
import net.awkay.spanishreader.integration.core.learning.MonotonicClock
import net.awkay.spanishreader.integration.core.learning.ReaderIdentity
import net.awkay.spanishreader.integration.core.userdb.ConfirmedOccurrence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Synthetic geometry tests for the app-side observer.
 *
 * The layouts are real [TextLayoutResult] instances produced by the same Compose text
 * stack the Reader uses; only the paragraph origin is supplied by the test so a
 * sentence can be positioned inside or outside the viewport deterministically.
 *
 * Every test also follows the required P1-02 sequence: a real user gesture, its stop,
 * then a stationary dwell. There are no sleeps; the clock is advanced by hand.
 */
class EncounterObserverTest {
    private class FakeClock(var now: Long = 0L) : MonotonicClock {
        override fun nowMs(): Long = now
    }

    private val identity = ReaderIdentity("content-hash", "0.2", 1)

    private fun paragraph(index: Int, text: String) = ReaderParagraph(
        index = index,
        blockId = "block-$index",
        text = text,
        documentId = "doc-1",
        blockOrdinal = index,
        blockTextHash = "hash-$index",
    )

    private val reading = EncounterForegroundState(
        resumed = true,
        windowFocused = true,
        cardOpen = false,
        lookupInFlight = false,
    )

    /** A fresh observer plus one completed real gesture, as the screen would produce. */
    private fun scrolledObserver(clock: FakeClock): EncounterObserver {
        val observer = EncounterObserver(clock)
        observer.start(identity, emptySet(), emptySet())
        // Provenance comes from the gesture stream, exactly like the screen reports it.
        observer.beginUserGesture()
        observer.observe(emptyMap(), emptyMap(), Rect.Zero, reading)
        observer.onUserScrollStopped()
        return observer
    }

    /** A real user gesture: provenance then start, mirroring the screen's gesture stream. */
    private fun EncounterObserver.beginUserGesture() {
        setMovementProvenance(true)
        onUserScrollStarted()
    }

    private fun TextLayoutResult.viewportFitting(): Rect =
        Rect(0f, 0f, 2000f, size.height.toFloat() + 200f)

    @Test
    fun passiveMeasurementWithoutAGestureNeverQualifies() {
        val clock = FakeClock()
        val observer = EncounterObserver(clock)
        observer.start(identity, emptySet(), emptySet())
        val text = "Ayer comió una manzana."
        val p = paragraph(0, text)
        observer.rebindCandidates(
            listOf(p),
            listOf(ConfirmedOccurrence(p.blockId, 5, 10, "lu-a", 3, "event-1")),
            identity,
        )
        val layout = textLayout(text)
        val viewport = layout.viewportFitting()
        repeat(10) {
            observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
            clock.now += 1_000
        }
        // No prepared visit exists, and no commit can be produced by the measurement.
        val result = observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
        assertTrue(result.none { it is EncounterUpdate.Committed })
    }

    @Test
    fun movementNeverAccumulatesDwellTime() {
        val clock = FakeClock()
        val observer = scrolledObserver(clock)
        val text = "Ayer comió una manzana."
        val p = paragraph(0, text)
        observer.rebindCandidates(
            listOf(p),
            listOf(ConfirmedOccurrence(p.blockId, 5, 10, "lu-a", 3, "event-1")),
            identity,
        )
        val layout = textLayout(text)
        val viewport = layout.viewportFitting()
        // A long scroll: the sentence is measured on every pass but the gesture is in
        // progress, so the dwell must never accumulate.
        observer.beginUserGesture()
        repeat(20) {
            observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
            clock.now += 1_000
        }
        observer.onUserScrollStopped()
        val after = observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
        assertTrue("movement must not prepare", after.none { it is EncounterUpdate.Prepared })
    }

    @Test
    fun stationaryDwellThenLaterScrollCommits() {
        val clock = FakeClock()
        val observer = scrolledObserver(clock)
        val text = "Ayer comió una manzana."
        val p = paragraph(0, text)
        observer.rebindCandidates(
            listOf(p),
            listOf(ConfirmedOccurrence(p.blockId, 5, 10, "lu-a", 3, "event-1")),
            identity,
        )
        val layout = textLayout(text)
        val viewport = layout.viewportFitting()
        // Stationary dwell.
        observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
        clock.now = 1_999
        assertTrue(
            observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
                .none { it is EncounterUpdate.Prepared },
        )
        clock.now = 2_000
        assertTrue(
            observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
                .any { it is EncounterUpdate.Prepared },
        )
        // A subsequent gesture takes it away and commits.
        observer.beginUserGesture()
        val committed = observer.observe(
            mapOf(0 to layout), mapOf(0 to Offset(0f, -5_000f)), viewport, reading,
        )
        assertEquals(1, committed.count { it is EncounterUpdate.Committed })
    }

    @Test
    fun programmaticRestoreNeverQualifiesAndCancelsUnfinishedVisits() {
        val clock = FakeClock()
        val observer = scrolledObserver(clock)
        val text = "Ayer comió una manzana."
        val p = paragraph(0, text)
        observer.rebindCandidates(
            listOf(p),
            listOf(ConfirmedOccurrence(p.blockId, 5, 10, "lu-a", 3, "event-1")),
            identity,
        )
        val layout = textLayout(text)
        val viewport = layout.viewportFitting()
        observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
        clock.now = 1_500
        // The restore takes over: the unfinished visit must be cancelled.
        observer.onProgrammaticScrollStarted()
        observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
        observer.observe(mapOf(0 to layout), mapOf(0 to Offset(0f, -5_000f)), viewport, reading)
        // Even a later long dwell while the restore flag is set writes nothing.
        clock.now = 60_000
        val result = observer.observe(
            mapOf(0 to layout), mapOf(0 to Offset(0f, -5_000f)), viewport, reading,
        )
        assertTrue(result.none { it is EncounterUpdate.Committed })
    }

    @Test
    fun conflictingUnitForTheSameOccurrenceIsNotQualified() {
        val clock = FakeClock()
        val observer = scrolledObserver(clock)
        val text = "Ayer comió una manzana."
        val p = paragraph(0, text)
        // The store would never emit this; the observer must still refuse it.
        observer.rebindCandidates(
            listOf(p),
            listOf(
                ConfirmedOccurrence(p.blockId, 5, 10, "lu-a", 3, "event-1"),
                ConfirmedOccurrence(p.blockId, 5, 10, "lu-b", 3, "event-2"),
            ),
            identity,
        )
        val layout = textLayout(text)
        repeat(5) {
            observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), layout.viewportFitting(), reading)
            clock.now += 1_000
        }
        assertTrue(
            observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), layout.viewportFitting(), reading)
                .none { it is EncounterUpdate.Prepared },
        )
    }

    @Test
    fun twoOccurrencesOfTheSameUnitInOneSentenceProduceOneCandidate() {
        val clock = FakeClock()
        val observer = scrolledObserver(clock)
        // `vino` twice in one sentence, once in a second sentence.
        val text = "Vino y vino otra vez. Luego vino tarde."
        val p = paragraph(0, text)
        val first = text.indexOf("Vino")
        val second = text.indexOf("vino", first + 1)
        val third = text.indexOf("vino", second + 1)
        observer.rebindCandidates(
            listOf(p),
            listOf(
                ConfirmedOccurrence(p.blockId, first, first + 4, "lu-vino", 3, "e1"),
                ConfirmedOccurrence(p.blockId, second, second + 4, "lu-vino", 3, "e2"),
                ConfirmedOccurrence(p.blockId, third, third + 4, "lu-vino", 3, "e3"),
            ),
            identity,
        )
        val layout = textLayout(text)
        val viewport = Rect(0f, 0f, 2000f, 400f)
        observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
        clock.now = 3_000
        val prepared = observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
            .filterIsInstance<EncounterUpdate.Prepared>()
        // Two sentences, not three occurrences.
        assertEquals(2, prepared.map { it.visit.candidate.stableId }.distinct().size)
        assertEquals(1, prepared.count { it.visit.candidate.sentenceStartUtf16 == 0 })
    }

    @Test
    fun aContinuouslyOpenOverlayNeverQualifiesAnything() {
        val clock = FakeClock()
        val observer = scrolledObserver(clock)
        val text = "Ayer comió una manzana."
        val p = paragraph(0, text)
        observer.rebindCandidates(
            listOf(p),
            listOf(ConfirmedOccurrence(p.blockId, 5, 10, "lu-a", 3, "event-1")),
            identity,
        )
        val layout = textLayout(text)
        val viewport = layout.viewportFitting()

        // The popover opens and then stays open for a long time.
        observer.setOverlayVisible(true)
        repeat(30) {
            clock.now += 1_000
            observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
        }
        // Nothing accumulated while it was showing.
        observer.setOverlayVisible(false)
        clock.now += 100
        assertTrue(
            "a continuously open overlay must not leave a prepared visit behind",
            observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
                .none { it is EncounterUpdate.Prepared },
        )
    }

    @Test
    fun anOverlayThatReopensAfterEachPassStillBlocksQualification() {
        val clock = FakeClock()
        val observer = scrolledObserver(clock)
        val text = "Ayer comió una manzana."
        val p = paragraph(0, text)
        observer.rebindCandidates(
            listOf(p),
            listOf(ConfirmedOccurrence(p.blockId, 5, 10, "lu-a", 3, "event-1")),
            identity,
        )
        val layout = textLayout(text)
        val viewport = layout.viewportFitting()
        // A lookup that repeatedly becomes Loading is exactly the case where a one-shot
        // invalidation would let the timer restart while the popover is still visible.
        repeat(20) { step ->
            observer.setOverlayVisible(true)
            clock.now += 500
            observer.observe(
                mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport,
                reading.copy(lookupInFlight = step % 2 == 0),
            )
            observer.setOverlayVisible(false)
            clock.now += 200
            observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
            observer.setOverlayVisible(true)
        }
        assertTrue(
            observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
                .none { it is EncounterUpdate.Prepared },
        )
    }

    @Test
    fun aVisibleAfterSettleSentenceIsNotWrittenByAnUnrelatedDisappearance() {
        val clock = FakeClock()
        val observer = scrolledObserver(clock)
        val text = "Ayer comió una manzana."
        val p = paragraph(0, text)
        observer.rebindCandidates(
            listOf(p),
            listOf(ConfirmedOccurrence(p.blockId, 5, 10, "lu-a", 3, "event-1")),
            identity,
        )
        val layout = textLayout(text)
        val viewport = layout.viewportFitting()
        observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
        clock.now = 2_000
        assertTrue(
            observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
                .any { it is EncounterUpdate.Prepared },
        )

        // A small gesture that ends with the sentence still visible.
        observer.beginUserGesture()
        observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
        observer.onUserScrollStopped()
        observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)

        // Later the paragraph is simply not composed. This is the LazyColumn disposal
        // case and must produce no encounter.
        val result = observer.observe(emptyMap(), emptyMap(), viewport, reading)
        assertTrue(
            "an unrelated disappearance must not commit",
            result.none { it is EncounterUpdate.Committed },
        )
    }

    @Test
    fun twoDifferentConfirmedWordsInOneSentenceAreTwoPreparedEncounters() {
        val clock = FakeClock()
        val observer = scrolledObserver(clock)
        // Two different studied words in ONE sentence, in two different exact ranges.
        val text = "Ayer comió una manzana en el mercado."
        val p = paragraph(0, text)
        val comioStart = text.indexOf("comió")
        val manzanaStart = text.indexOf("manzana")
        val range1 = ConfirmedOccurrence(
            p.blockId, comioStart, comioStart + "comió".length, "lu-comer", 3, "event-comer",
        )
        val range2 = ConfirmedOccurrence(
            p.blockId, manzanaStart, manzanaStart + "manzana".length, "lu-manzana", 3, "event-manzana",
        )
        observer.rebindCandidates(listOf(p), listOf(range1, range2), identity)

        val layout = textLayout(text)
        val viewport = layout.viewportFitting()
        observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
        clock.now = 2_000
        val prepared = observer.observe(
            mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading,
        ).filterIsInstance<EncounterUpdate.Prepared>()

        // Both words of the same sentence are independent candidates.
        assertEquals(2, prepared.size)
        assertEquals(
            setOf("lu-comer", "lu-manzana"),
            prepared.map { it.visit.candidate.lexicalUnitId }.toSet(),
        )

        // Both qualify after a real gesture carries the sentence out, proven by measured
        // geometry outside the viewport.
        observer.beginUserGesture()
        // A real displacement: the paragraph is pushed far above the viewport, so its
        // *measured* geometry is outside it. This is the positive exit proof.
        val committed = observer.observe(
            mapOf(0 to layout), mapOf(0 to Offset(0f, -10_000f)), layout.viewportFitting(), reading,
        ).filterIsInstance<EncounterUpdate.Committed>()
        observer.onUserScrollStopped()
        assertEquals(2, committed.size)
        assertEquals(
            setOf("lu-comer", "lu-manzana"),
            committed.map { it.visit.candidate.lexicalUnitId }.toSet(),
        )
    }

    @Test
    fun aConflictingValueOnOneExactRangeIsStillRefused() {
        val clock = FakeClock()
        val observer = scrolledObserver(clock)
        val text = "Ayer comió una manzana."
        val p = paragraph(0, text)
        val start = text.indexOf("comió")
        // The store never emits this; the observer must still refuse one span with two
        // different values, while leaving other ranges of the sentence eligible.
        observer.rebindCandidates(
            listOf(p),
            listOf(
                ConfirmedOccurrence(p.blockId, start, start + 5, "lu-a", 3, "e1"),
                ConfirmedOccurrence(p.blockId, start, start + 5, "lu-b", 3, "e2"),
            ),
            identity,
        )
        val layout = textLayout(text)
        val viewport = layout.viewportFitting()
        observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
        clock.now = 5_000
        assertTrue(
            "a span carrying two values must not qualify",
            observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
                .none { it is EncounterUpdate.Prepared },
        )
    }

    @Test
    fun aPointerDownWithoutARealUserScrollNeverArms() {
        val clock = FakeClock()
        val observer = scrolledObserver(clock)
        val text = "Ayer comió una manzana."
        val p = paragraph(0, text)
        observer.rebindCandidates(
            listOf(p),
            listOf(ConfirmedOccurrence(p.blockId, 5, 10, "lu-a", 3, "event-1")),
            identity,
        )
        val layout = textLayout(text)
        val viewport = layout.viewportFitting()
        observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
        clock.now = 2_000
        assertTrue(
            observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
                .any { it is EncounterUpdate.Prepared },
        )

        // A touch-down with no user-origin scroll delta at all: the observer reports no
        // provenance, so the movement must be treated as programmatic.
        observer.setMovementProvenance(false)
        observer.onUserScrollStarted()
        val during = observer.observe(
            mapOf(0 to layout), mapOf(0 to Offset(0f, -10_000f)), viewport, reading,
        )
        observer.onUserScrollStopped()
        val settle = observer.observe(emptyMap(), emptyMap(), viewport, reading)
        assertTrue(
            "a pointer down alone must never qualify; during=$during settle=$settle",
            (during + settle).none { it is EncounterUpdate.Committed },
        )
    }

    @Test
    fun aMeasuredExitDuringARealUserScrollIsOneEncounter() {
        val clock = FakeClock()
        val observer = scrolledObserver(clock)
        val text = "Ayer comió una manzana."
        val p = paragraph(0, text)
        observer.rebindCandidates(
            listOf(p),
            listOf(ConfirmedOccurrence(p.blockId, 5, 10, "lu-a", 3, "event-1")),
            identity,
        )
        val layout = textLayout(text)
        val viewport = layout.viewportFitting()
        observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
        clock.now = 2_000
        assertTrue(
            observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
                .any { it is EncounterUpdate.Prepared },
        )

        // Real user scroll with the sentence's own geometry measured outside.
        observer.beginUserGesture()
        val committed = observer.observe(
            mapOf(0 to layout), mapOf(0 to Offset(0f, -10_000f)), viewport, reading,
        ).filterIsInstance<EncounterUpdate.Committed>()
        observer.onUserScrollStopped()
        assertEquals(1, committed.size)
    }

    @Test
    fun modalCardDropsAndRestartsTheDwell() {
        val clock = FakeClock()
        val observer = scrolledObserver(clock)
        val text = "Ayer comió una manzana."
        val p = paragraph(0, text)
        observer.rebindCandidates(
            listOf(p),
            listOf(ConfirmedOccurrence(p.blockId, 5, 10, "lu-a", 3, "event-1")),
            identity,
        )
        val layout = textLayout(text)
        val viewport = layout.viewportFitting()
        observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
        clock.now = 1_500
        val modal = observer.observe(
            mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading.copy(cardOpen = true),
        )
        assertTrue(modal.any { it is EncounterUpdate.Dropped })

        clock.now = 1_600
        observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
        clock.now = 3_000
        assertTrue(
            observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
                .none { it is EncounterUpdate.Prepared },
        )
        clock.now = 3_700
        assertTrue(
            observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading)
                .any { it is EncounterUpdate.Prepared },
        )
    }
}

/**
 * A real Compose text layout for one string, produced through the same
 * [TextMeasurer] stack the Reader uses. Line geometry in these tests is therefore not
 * a hand-built approximation.
 */
internal fun textLayout(text: String, maxWidthPx: Float = 1000f): TextLayoutResult {
    val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
    val measurer = TextMeasurer(
        defaultFontFamilyResolver = createFontFamilyResolver(context),
        defaultDensity = Density(1f),
        defaultLayoutDirection = LayoutDirection.Ltr,
        cacheSize = 0,
    )
    return measurer.measure(
        text = AnnotatedString(text),
        style = TextStyle(fontSize = 20.sp),
        constraints = Constraints(maxWidth = maxWidthPx.toInt()),
    )
}
