package net.awkay.spanishreader.integration

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import net.awkay.spanishreader.integration.core.learning.LearningIntensity
import net.awkay.spanishreader.integration.core.userdb.HighlightOccurrence

internal fun Modifier.learningMarker(
    layout: TextLayoutResult?,
    fonts: List<MarkerFontRun>,
    highlights: List<HighlightOccurrence>,
    focus: Pair<Int, Int>?,
    preferences: ReadingPreferences,
): Modifier {
    if (layout == null || highlights.isEmpty()) return this
    return drawWithCache {
        val metrics = fonts.map { font -> font to MarkerMetrics(font.typeface, font.size.toPx()) }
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
                val text = layout.layoutInput.text.text
                val rangeStart = mark.start.coerceIn(0, text.length)
                val rangeEnd = mark.end.coerceIn(rangeStart, text.length)
                val rangeSeed = rangeStart * 31 + rangeEnd * 17 + text.substring(rangeStart, rangeEnd).hashCode()
                lineBands(layout, mark, metrics).forEachIndexed { bandIndex, bounds ->
                    val expanded = Rect(bounds.left - padding, bounds.top, bounds.right + padding, bounds.bottom)
                    val seed = rangeSeed + bandIndex
                    val path = markerShape(expanded, seed, 1.dp.toPx())
                    add(MarkerStroke(path, markerPigment(expanded, color, seed)))
                }
            }
        }
        onDrawBehind {
            for (stroke in strokes) drawPath(stroke.path, stroke.brush)
        }
    }
}

private data class MarkerStroke(val path: Path, val brush: Brush)

/** Native metrics use the same resolved family and pixel size as the paragraph. */
private class MarkerMetrics(typeface: Typeface, private val sizePx: Float) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface
        textSize = sizePx
    }
    private val font = paint.fontMetrics
    private val ink = android.graphics.Rect()
    private val xHeight = run {
        paint.getTextBounds("x", 0, 1, ink)
        -ink.top.toFloat()
    }

    fun verticalBounds(text: String, start: Int, end: Int, baseline: Float, lineTop: Float, lineBottom: Float): Pair<Float, Float> {
        paint.getTextBounds(text, start, end, ink)
        val ascent = maxOf(xHeight + sizePx * .08f, minOf(-ink.top + sizePx * .025f, -font.ascent))
        val descent = maxOf(sizePx * .14f, minOf(ink.bottom + sizePx * .06f, font.descent + sizePx * .02f))
        return maxOf(lineTop, baseline - ascent) to minOf(lineBottom, baseline + descent)
    }
}

/** Keep separate visual runs on each line so a mark never bridges unselected glyphs. */
private fun lineBands(
    layout: TextLayoutResult,
    mark: VisibleLearningMark,
    metrics: List<Pair<MarkerFontRun, MarkerMetrics>>,
): List<Rect> = buildList {
    val length = layout.layoutInput.text.length
    val start = mark.start.coerceIn(0, length)
    val end = mark.end.coerceIn(start, length)
    if (start >= end) return@buildList
    for (line in layout.getLineForOffset(start)..layout.getLineForOffset(end - 1)) {
        val first = maxOf(start, layout.getLineStart(line))
        val last = minOf(end, layout.getLineEnd(line, visibleEnd = true))
        if (first >= last) continue
        val boxes = (first until last).map(layout::getBoundingBox)
            .filter { it.width > 0f && it.height > 0f }.sortedBy { it.left }
        val bounds = metrics.mapNotNull { (run, metric) ->
            val from = maxOf(first, run.start)
            val until = minOf(last, run.end)
            if (from >= until) null else metric.verticalBounds(layout.layoutInput.text.text, from, until,
                layout.getLineBaseline(line), layout.getLineTop(line), layout.getLineBottom(line))
        }
        val top = bounds.minOfOrNull { it.first } ?: continue
        val bottom = bounds.maxOf { it.second }
        if (bottom <= top) continue
        var band: Rect? = null
        fun emit(rect: Rect) {
            add(Rect(rect.left, top, rect.right, bottom))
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

/** Independent, repeatable samples from the text and segment, with no mutable seed. */
private fun variation(seed: Int, channel: Int): Float {
    var mixed = seed + channel * 0x1f123bb5
    mixed = (mixed xor (mixed ushr 16)) * 0x45d9f3b
    mixed = (mixed xor (mixed ushr 16)) * 0x45d9f3b
    return ((mixed xor (mixed ushr 16)) and 255) / 255f
}

private fun markerShape(rect: Rect, seed: Int, dp: Float): Path {
    val x = rect.left
    val y = rect.top
    val w = rect.width
    val h = rect.height
    val leftTip = minOf((1.6f + 2.2f * variation(seed, 1)) * dp, w * .22f)
    val rightTip = minOf((1.6f + 2.2f * variation(seed, 2)) * dp, w * .22f)
    val wave = minOf(2.2f * dp, h * .22f)
    val shoulder = .26f + .18f * variation(seed, 3)
    val knots = floatArrayOf(leftTip, w * .29f, w * .53f, w * .76f, w - rightTip)
    fun edge(channel: Int) = wave * (.1f + .9f * variation(seed, channel))

    return Path().apply {
        moveTo(x, y + h * shoulder)
        val top = FloatArray(knots.size) { y + edge(it + 4) }
        val bottom = FloatArray(knots.size) { y + h - edge(it + 9) }
        cubicTo(x, y + h * .10f, x + leftTip * .40f, top[0], x + leftTip, top[0])
        for (i in 0 until knots.lastIndex) {
            val middle = x + (knots[i] + knots[i + 1]) / 2f
            cubicTo(middle, top[i], middle, top[i + 1], x + knots[i + 1], top[i + 1])
        }
        cubicTo(x + w - rightTip * .25f, top.last(), x + w, y + h * .18f, x + w, y + h * .43f)
        cubicTo(x + w, y + h * .72f, x + w - rightTip * .22f, bottom.last(),
            x + w - rightTip, bottom.last())
        for (i in knots.lastIndex downTo 1) {
            val middle = x + (knots[i] + knots[i - 1]) / 2f
            cubicTo(middle, bottom[i], middle, bottom[i - 1], x + knots[i - 1], bottom[i - 1])
        }
        cubicTo(x + leftTip * .22f, bottom[0], x, y + h * .74f, x, y + h * shoulder)
        close()
    }
}

/** One hardware gradient for the feathered ends and a quiet dip in the pigment. */
private fun markerPigment(rect: Rect, color: Color, seed: Int): Brush {
    val fade = minOf(rect.height * .25f / rect.width, .20f)
    val dip = .39f + .20f * variation(seed, 14)
    val density = .51f + .14f * variation(seed, 15)
    return Brush.horizontalGradient(
        0f to color.copy(alpha = .14f),
        fade to color.copy(alpha = .70f),
        dip - .13f to color.copy(alpha = .70f),
        dip to color.copy(alpha = density),
        dip + .13f to color.copy(alpha = .70f),
        1f - fade to color.copy(alpha = .70f),
        1f to color.copy(alpha = .16f),
        startX = rect.left, endX = rect.right,
    )
}
