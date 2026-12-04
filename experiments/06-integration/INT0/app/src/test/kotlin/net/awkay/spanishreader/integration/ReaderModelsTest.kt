package net.awkay.spanishreader.integration

import net.awkay.spanishreader.poc05a.document.ImportResult
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderModelsTest {
    @Test
    fun whitespaceBetweenWordsDoesNotSnapToAToken() {
        val document = (TxtImporter.importText("vino guagua") as ImportResult.Success).document
        val reader = ReaderDocument.from(document)
        assertEquals("vino", reader.tokenAt(0, 0)?.text)
        assertNull(reader.tokenAt(0, 4))
        assertEquals("guagua", reader.tokenAt(0, 5)?.text)
    }

    @Test
    fun jointVisibilityRequiresOneCommonPositiveArea() {
        val viewport = Rect(0f, 0f, 100f, 100f)
        val ancestor = Rect(20f, 20f, 80f, 80f)
        assertTrue(hasPositiveJointIntersection(viewport, ancestor, Rect(60f, 60f, 120f, 120f)))
        assertFalse(hasPositiveJointIntersection(viewport, ancestor, Rect(90f, 90f, 120f, 120f)))
        assertFalse(hasPositiveJointIntersection(viewport, ancestor, Rect(0f, 0f, 10f, 10f)))
    }

    @Test
    fun admissionComparesOneScreenCoordinateSystemWithANonZeroWindowOffset() {
        // Split screen / freeform: the Reader window does not start at the screen
        // origin, and the popup is its own window with its own origin.
        val readerWindowOrigin = Offset(0f, 400f)
        val readerWindowInWindow = Rect(0f, 0f, 1080f, 600f)
        val readerWindowOnScreen = toScreen(readerWindowInWindow, readerWindowOrigin)

        val popupWindowOrigin = Offset(0f, 380f)
        val popupInWindow = Rect(0f, 0f, 400f, 80f)
        val candidateInWindow = Rect(24f, 20f, 360f, 70f)

        // Correct: each rect is shifted by its own window origin first.
        assertTrue(
            isCandidateAdmitted(
                toScreen(candidateInWindow, popupWindowOrigin),
                readerWindowOnScreen,
                toScreen(popupInWindow, popupWindowOrigin),
            ),
        )
        // Mixing the systems (raw popup-space candidate against a screen-space window)
        // rejects a row the user can plainly see. This is the defect being fixed.
        assertFalse(
            isCandidateAdmitted(
                candidateInWindow,
                readerWindowOnScreen,
                toScreen(popupInWindow, popupWindowOrigin),
            ),
        )
        // A row genuinely outside the window is not admitted in either reading.
        val offscreen = Rect(24f, 900f, 360f, 950f)
        assertFalse(
            isCandidateAdmitted(
                toScreen(offscreen, popupWindowOrigin),
                readerWindowOnScreen,
                toScreen(popupInWindow, popupWindowOrigin),
            ),
        )
    }

    @Test
    fun admissionRequiresPositiveAreaNotATouchingEdge() {
        val window = Rect(0f, 0f, 100f, 100f)
        val popup = Rect(10f, 10f, 90f, 100f)
        // Sitting exactly on the bottom boundary shares only an edge, so no area.
        assertFalse(isCandidateAdmitted(Rect(20f, 100f, 60f, 140f), window, popup))
        assertTrue(isCandidateAdmitted(Rect(20f, 99f, 60f, 140f), window, popup))
    }

    @Test
    fun viewportGapsResolveToAdjacentTextNotTheFirstBlock() {
        val paragraphs = (0..2).map { ReaderParagraph(it, "block-$it", "") }
        val tops = mapOf(0 to 0f, 1 to 100f, 2 to 200f)
        val heights = mapOf(0 to 50f, 1 to 50f, 2 to 50f)
        fun top(index: Int) = tops[index]
        fun height(index: Int) = heights[index]

        assertEquals(
            ParagraphScrollTarget(0, within = true, atEnd = false),
            paragraphTargetAtScroll(paragraphs, ::top, ::height, 25f),
        )
        assertEquals(
            ParagraphScrollTarget(0, within = false, atEnd = true),
            paragraphTargetAtScroll(paragraphs, ::top, ::height, 75f),
        )
        assertEquals(
            ParagraphScrollTarget(1, within = false, atEnd = true),
            paragraphTargetAtScroll(paragraphs, ::top, ::height, 160f),
        )
        assertEquals(
            ParagraphScrollTarget(2, within = false, atEnd = true),
            paragraphTargetAtScroll(paragraphs, ::top, ::height, 400f),
        )
        assertEquals(
            ParagraphScrollTarget(0, within = false, atEnd = false),
            paragraphTargetAtScroll(paragraphs, ::top, ::height, -10f),
        )
    }
}
