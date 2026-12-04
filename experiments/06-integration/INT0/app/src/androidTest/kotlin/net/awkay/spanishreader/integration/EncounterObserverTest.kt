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
import net.awkay.spanishreader.integration.core.learning.LearningIntensity
import net.awkay.spanishreader.integration.core.learning.MonotonicClock
import net.awkay.spanishreader.integration.core.learning.ReaderIdentity
import net.awkay.spanishreader.integration.core.learning.SentenceCandidate
import net.awkay.spanishreader.integration.core.userdb.ConfirmedOccurrence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Synthetic geometry tests for the app-side observer.
 *
 * The layouts are real [TextLayoutResult] instances produced by the same Compose text
 * stack the Reader uses; only the paragraph origin is supplied by the test so a
 * sentence can be positioned inside or outside the viewport deterministically.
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

    private fun observer(clock: FakeClock) = EncounterObserver(clock)

    private val reading = EncounterForegroundState(
        resumed = true,
        windowFocused = true,
        cardOpen = false,
        lookupInFlight = false,
    )

    private fun measurer(): (String) -> TextLayoutResult = { text ->
        textLayout(text)
    }

    @Test
    fun partiallyVisibleSentenceIsNotMeasuredAsInside() {
        val clock = FakeClock()
        val observer = observer(clock)
        val text = "Ayer comió una manzana. Hoy comió otra pera."
        val paragraph = paragraph(0, text)
        observer.start(identity, emptySet(), emptySet())
        observer.rebindCandidates(
            paragraphs = listOf(paragraph),
            occurrences = listOf(
                ConfirmedOccurrence(paragraph.blockId, 0, 5, "lu-comer"),
                ConfirmedOccurrence(paragraph.blockId, text.indexOf("comió", 1), text.indexOf("comió", 1) + 5, "lu-comer"),
            ),
            identity = identity,
            knownUnits = emptySet(),
        )
        val layout = measurer()(text)
        // A viewport that only shows the first line of the block: the second
        // sentence is below it, so only the first is even a candidate.
        val viewport = Rect(0f, 0f, 1000f, 40f)
        observer.observe(
            layouts = mapOf(0 to layout),
            origins = mapOf(0 to Offset.Zero),
            viewport = viewport,
            state = reading,
            userScroll = false,
        )
        clock.now = 3000
        val updates = observer.observe(
            layouts = mapOf(0 to layout),
            origins = mapOf(0 to Offset.Zero),
            viewport = viewport,
            state = reading,
            userScroll = false,
        )
        assertTrue(updates.none { it is EncounterUpdate.Prepared && it.visit.candidate.sentenceStartUtf16 > 0 })
    }

    @Test
    fun userScrollAwayCommitsButProgrammaticRestoreDoesNot() {
        val clock = FakeClock()
        val observer = observer(clock)
        val text = "Ayer comió una manzana. Hoy comió otra pera."
        val paragraph = paragraph(0, text)
        observer.start(identity, emptySet(), emptySet())
        observer.rebindCandidates(
            paragraphs = listOf(paragraph),
            occurrences = listOf(
                ConfirmedOccurrence(paragraph.blockId, 0, 5, "lu-comer"),
            ),
            identity = identity,
            knownUnits = emptySet(),
        )
        val layout = measurer()(text)
        val viewport = Rect(0f, 0f, 1000f, 60f)
        observer.onUserScrollStarted()
        observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading, true)
        clock.now = 2000
        observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading, true)
        clock.now = 2100
        observer.onUserScrollStopped()
        // The sentence left the viewport because the user scrolled.
        val committed = observer.observe(
            mapOf(0 to layout),
            mapOf(0 to Offset(0f, -500f)),
            viewport, reading, true,
        )
        assertEquals(1, committed.count { it is EncounterUpdate.Committed })

        // A fresh observer (reopen) with the same sentence: a programmatic restore
        // presents it again but must not commit.
        val reopened = observer(FakeClock(5000))
        reopened.start(identity, emptySet(), emptySet())
        reopened.rebindCandidates(
            listOf(paragraph),
            listOf(ConfirmedOccurrence(paragraph.blockId, 0, 5, "lu-comer")),
            identity,
            emptySet(),
        )
        reopened.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading, false)
        val restored = reopened.observe(
            mapOf(0 to layout),
            mapOf(0 to Offset(0f, -500f)),
            viewport, reading, false,
        )
        assertTrue(restored.none { it is EncounterUpdate.Committed })
    }

    @Test
    fun conflictingUnitForTheSameOccurrenceIsNotQualified() {
        val clock = FakeClock()
        val observer = observer(clock)
        val text = "Ayer comió una manzana."
        val paragraph = paragraph(0, text)
        observer.start(identity, emptySet(), emptySet())
        observer.rebindCandidates(
            paragraphs = listOf(paragraph),
            occurrences = listOf(
                ConfirmedOccurrence(paragraph.blockId, 0, 5, "lu-a"),
                ConfirmedOccurrence(paragraph.blockId, 0, 5, "lu-b"),
            ),
            identity = identity,
            knownUnits = emptySet(),
        )
        val layout = measurer()(text)
        val viewport = Rect(0f, 0f, 1000f, 200f)
        observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading, false)
        clock.now = 5000
        val updates = observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading, false)
        assertTrue(updates.none { it is EncounterUpdate.Prepared })
    }

    @Test
    fun knownUnitIsExcludedFromTheCandidateIndex() {
        val clock = FakeClock()
        val observer = observer(clock)
        val text = "Ayer comió una manzana."
        val paragraph = paragraph(0, text)
        observer.start(identity, emptySet(), setOf("lu-comer"))
        observer.rebindCandidates(
            listOf(paragraph),
            listOf(ConfirmedOccurrence(paragraph.blockId, 0, 5, "lu-comer")),
            identity,
            setOf("lu-comer"),
        )
        val layout = measurer()(text)
        observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), Rect(0f, 0f, 1000f, 200f), reading, false)
        clock.now = 5000
        val updates = observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), Rect(0f, 0f, 1000f, 200f), reading, false)
        assertTrue(updates.isEmpty())
    }

    @Test
    fun twoOccurrencesOfTheSameUnitInOneSentenceProduceOneCandidate() {
        val clock = FakeClock()
        val observer = observer(clock)
        // `vino` twice in one sentence, and once in a second sentence.
        val text = "Vino y vino otra vez. Luego vino tarde."
        val paragraph = paragraph(0, text)
        observer.start(identity, emptySet(), emptySet())
        val firstVino = text.indexOf("Vino")
        val secondVino = text.indexOf("vino y", firstVino) .let { text.indexOf("vino", firstVino + 1) }
        val thirdVino = text.indexOf("vino", secondVino + 1)
        observer.rebindCandidates(
            listOf(paragraph),
            listOf(
                ConfirmedOccurrence(paragraph.blockId, firstVino, firstVino + 4, "lu-vino"),
                ConfirmedOccurrence(paragraph.blockId, secondVino, secondVino + 4, "lu-vino"),
                ConfirmedOccurrence(paragraph.blockId, thirdVino, thirdVino + 4, "lu-vino"),
            ),
            identity,
            emptySet(),
        )
        val layout = measurer()(text)
        val viewport = Rect(0f, 0f, 2000f, 400f)
        observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading, false)
        clock.now = 3000
        val prepared = observer.observe(
            mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading, false,
        ).filterIsInstance<EncounterUpdate.Prepared>()
        // Two sentences, not three occurrences: the sentence with two `vino` yields
        // exactly one candidate.
        assertEquals(2, prepared.map { it.visit.candidate.stableId }.distinct().size)
        assertEquals(
            1,
            prepared.count { it.visit.candidate.sentenceStartUtf16 == 0 },
        )
    }

    @Test
    fun modalCardInterruptsThenRestartsTheTimer() {
        val clock = FakeClock()
        val observer = observer(clock)
        val text = "Ayer comió una manzana."
        val paragraph = paragraph(0, text)
        observer.start(identity, emptySet(), emptySet())
        observer.rebindCandidates(
            listOf(paragraph),
            listOf(ConfirmedOccurrence(paragraph.blockId, 0, 5, "lu-comer")),
            identity,
            emptySet(),
        )
        val layout = measurer()(text)
        val viewport = Rect(0f, 0f, 1000f, 200f)
        observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading, false)
        clock.now = 1500
        val modal = observer.observe(
            mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport,
            reading.copy(cardOpen = true), false,
        )
        assertTrue(modal.any { it is EncounterUpdate.Dropped })

        clock.now = 1600
        observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading, false)
        clock.now = 3000
        val stillShort = observer.observe(
            mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading, false,
        )
        assertTrue(stillShort.none { it is EncounterUpdate.Prepared })
        clock.now = 3700
        assertTrue(
            observer.observe(mapOf(0 to layout), mapOf(0 to Offset.Zero), viewport, reading, false)
                .any { it is EncounterUpdate.Prepared },
        )
    }
}

/**
 * A real Compose text layout for one string, produced through the same
 * [androidx.compose.ui.text.TextMeasurer] stack the Reader uses. Line geometry in
 * these tests is therefore not a hand-built approximation.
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
