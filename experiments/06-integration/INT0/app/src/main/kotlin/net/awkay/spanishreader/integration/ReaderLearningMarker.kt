package net.awkay.spanishreader.integration

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import net.awkay.spanishreader.integration.core.learning.LearningIntensity
import net.awkay.spanishreader.integration.core.userdb.HighlightOccurrence

internal fun Modifier.learningMarker(
    layout: TextLayoutResult?,
    highlights: List<HighlightOccurrence>,
    focus: Pair<Int, Int>?,
    preferences: ReadingPreferences,
): Modifier {
    if (layout == null || highlights.isEmpty()) return this
    return drawWithCache {
        val marks = visibleLearningMarks(highlights, focus, preferences)
        val strokes = buildList {
            marks.forEachIndexed { index, mark ->
                val touchesOtherRange = marks.getOrNull(index - 1)?.end == mark.start ||
                    marks.getOrNull(index + 1)?.start == mark.end ||
                    focus?.second == mark.start || focus?.first == mark.end
                val padding = if (touchesOtherRange) 0f else .5.dp.toPx()
                val color = when (mark.level) {
                    LearningIntensity.HIGH -> ReaderColors.learningHigh
                    LearningIntensity.MID -> ReaderColors.learningMid
                    LearningIntensity.LOW -> ReaderColors.learningLow
                    LearningIntensity.NONE -> return@forEachIndexed
                }
                lineBands(layout, mark).forEachIndexed { bandIndex, bounds ->
                    val expanded = Rect(bounds.left - padding, bounds.top,
                        bounds.right + padding, bounds.bottom)
                    val path = markerShape(expanded, mark.start * 31 + mark.end * 17 + bandIndex, 1.dp.toPx())
                    // Pigment varies gently through the height; no grain bitmap or frame noise.
                    val brush = Brush.verticalGradient(
                        0f to color.copy(alpha = .57f),
                        .23f to color.copy(alpha = .70f),
                        .41f to color.copy(alpha = .70f),
                        .47f to color.copy(alpha = .66f),
                        .55f to color.copy(alpha = .70f),
                        .77f to color.copy(alpha = .70f),
                        1f to color.copy(alpha = .60f),
                        startY = bounds.top, endY = bounds.bottom,
                    )
                    add(MarkerStroke(path, brush))
                }
            }
        }
        onDrawBehind {
            for (stroke in strokes) drawPath(stroke.path, stroke.brush)
        }
    }
}

private data class MarkerStroke(val path: Path, val brush: Brush)

/** Keep separate visual runs on each line so a mark never bridges unselected glyphs. */
private fun lineBands(layout: TextLayoutResult, mark: VisibleLearningMark): List<Rect> = buildList {
    val length = layout.layoutInput.text.length
    val start = mark.start.coerceIn(0, length)
    val end = mark.end.coerceIn(start, length)
    if (start >= end) return@buildList
    for (line in layout.getLineForOffset(start)..layout.getLineForOffset(end - 1)) {
        val first = maxOf(start, layout.getLineStart(line))
        val last = minOf(end, layout.getLineEnd(line, visibleEnd = true))
        val boxes = (first until last).map(layout::getBoundingBox)
            .filter { it.width > 0f && it.height > 0f }.sortedBy { it.left }
        val lineTop = layout.getLineTop(line)
        val lineBottom = layout.getLineBottom(line)
        var band: Rect? = null
        fun emit(rect: Rect) {
            val inset = rect.height * .09f
            val top = maxOf(lineTop, rect.top + inset)
            val bottom = minOf(lineBottom, rect.bottom - inset)
            if (bottom > top) add(Rect(rect.left, top, rect.right, bottom))
        }
        for (box in boxes) {
            val previous = band
            band = if (previous != null && box.left <= previous.right + .5f) {
                Rect(previous.left, minOf(previous.top, box.top),
                    maxOf(previous.right, box.right), maxOf(previous.bottom, box.bottom))
            } else {
                if (previous != null) emit(previous)
                box
            }
        }
        band?.let(::emit)
    }
}

/** A broad center and soft tapered corners with sub-dp variation tied to the text range. */
private fun markerShape(rect: Rect, seed: Int, dp: Float): Path {
    val x = rect.left
    val y = rect.top
    val w = rect.width
    val h = rect.height
    val tip = minOf(3.2f * dp, w * .22f, h * .22f)
    val wobble = minOf(1.2f * dp, h * .075f)
    val bias = .35f + .06f * (seed and 7)
    return Path().apply {
        moveTo(x, y + h * .29f)
        cubicTo(x, y + h * .11f, x + tip * .45f, y + wobble, x + tip, y + wobble * bias)
        cubicTo(x + w * .20f, y + wobble * .17f, x + w * .38f, y + wobble * .40f,
            x + w * .53f, y + wobble * .25f)
        cubicTo(x + w * .66f, y + wobble * .13f, x + w * .82f, y + wobble * bias,
            x + w - tip, y + wobble * .95f)
        cubicTo(x + w - tip * .3f, y + wobble, x + w, y + h * .15f, x + w, y + h * .37f)
        cubicTo(x + w, y + h * .62f, x + w - tip * .12f, y + h * .96f, x + w - tip, y + h - wobble)
        cubicTo(x + w * .73f, y + h - wobble * .45f, x + w * .62f, y + h - wobble * .75f,
            x + w * .48f, y + h - wobble * .55f)
        cubicTo(x + w * .33f, y + h - wobble * .34f, x + w * .21f, y + h - wobble * .18f,
            x + tip, y + h - wobble * bias)
        cubicTo(x + tip * .16f, y + h - wobble, x, y + h * .76f, x, y + h * .29f)
        close()
    }
}
