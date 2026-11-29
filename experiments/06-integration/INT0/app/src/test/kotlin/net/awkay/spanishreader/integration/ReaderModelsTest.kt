package net.awkay.spanishreader.integration

import net.awkay.spanishreader.poc05a.document.ImportResult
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
