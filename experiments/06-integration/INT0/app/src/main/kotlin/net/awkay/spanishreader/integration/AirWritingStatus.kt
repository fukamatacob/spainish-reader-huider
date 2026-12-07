package net.awkay.spanishreader.integration

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal val AirOperation.status: String
    get() = when (this) {
        AirOperation.CLARIFY -> "Clarifying the meaning…"
        AirOperation.WORD_RU -> "Translating the word to Russian…"
        AirOperation.SENTENCE_EN -> "Translating the sentence…"
        AirOperation.SENTENCE_RU -> "Translating the sentence to Russian…"
        AirOperation.GRAMMAR -> "Analyzing grammar…"
    }

@Composable
internal fun AirWritingStatus(operation: AirOperation) {
    var reducedMotion by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        reducedMotion = coroutineContext[MotionDurationScale]?.scaleFactor == 0f
    }
    val progress = if (reducedMotion) null else {
        rememberInfiniteTransition(label = "Writing Sparkle").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(durationMillis = 3200, easing = LinearEasing)),
            label = "Writing phase",
        )
    }
    Row(
        Modifier.testTag("air-writing-${operation.name.lowercase()}")
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Canvas(Modifier.size(48.dp)) {
            val p = progress?.value ?: .86f
            val fade = ((1f - p) / .11f).coerceIn(0f, 1f)
            val accent = ReaderColors.burntOrange
            scale(size.width / 100f, size.height / 100f, pivot = Offset.Zero) {
                val strokes = WritingStrokes
                for (line in strokes) {
                    val width = line.width * line.amount(p)
                    if (width > 0) drawRoundRect(accent, Offset(17f, line.y - 3f),
                        Size(width, 6f), CornerRadius(3f), alpha = .55f * fade)
                }
                val active = strokes.lastOrNull { p >= it.start } ?: strokes.first()
                val x = 17f + active.width * active.amount(p)
                val y = active.y
                val star = Path().apply {
                    moveTo(x, y - 15f)
                    cubicTo(x + 2f, y - 7f, x + 7f, y - 2f, x + 15f, y)
                    cubicTo(x + 7f, y + 2f, x + 2f, y + 7f, x, y + 15f)
                    cubicTo(x - 2f, y + 7f, x - 7f, y + 2f, x - 15f, y)
                    cubicTo(x - 7f, y - 2f, x - 2f, y - 7f, x, y - 15f)
                    close()
                }
                drawPath(star, accent, alpha = fade)
            }
        }
        Text(operation.status, style = AirType.body)
    }
}

private data class Stroke(val y: Float, val width: Float, val start: Float, val end: Float) {
    fun amount(progress: Float): Float = ((progress - start) / (end - start)).coerceIn(0f, 1f)
}

private val WritingStrokes = listOf(Stroke(23f, 67f, .04f, .28f),
    Stroke(50f, 51f, .35f, .56f), Stroke(77f, 36f, .63f, .83f))
