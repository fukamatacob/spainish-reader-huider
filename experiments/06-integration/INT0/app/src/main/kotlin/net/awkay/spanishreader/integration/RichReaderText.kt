package net.awkay.spanishreader.integration

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em
import net.awkay.spanishreader.poc05a.document.Block
import net.awkay.spanishreader.poc05a.document.BlockType
import net.awkay.spanishreader.poc05a.document.InlineSpanType

internal fun richText(block: Block): AnnotatedString = buildAnnotatedString {
    append(block.text)
    block.inlineSpans.forEach { span ->
        val style = when (span.type) {
            InlineSpanType.STRONG -> SpanStyle(fontWeight = FontWeight.Bold)
            InlineSpanType.EMPHASIS -> SpanStyle(fontStyle = FontStyle.Italic)
            InlineSpanType.UNDERLINE -> SpanStyle(textDecoration = TextDecoration.Underline)
            InlineSpanType.STRIKE -> SpanStyle(textDecoration = TextDecoration.LineThrough)
            InlineSpanType.RELATIVE_SIZE -> SpanStyle(fontSize = (span.relativeSize ?: 1f).em)
            else -> null // Links and markup never take over Reader tap handling.
        }
        if (style != null) addStyle(style, span.blockStartUtf16, span.blockEndUtf16)
    }
}

internal fun richBlockStyle(block: Block?, base: TextStyle): TextStyle {
    if (block?.type != BlockType.HEADING) return base
    val level = (block.level ?: 1).coerceIn(1, 6)
    val ratio = 1f + (7 - level) * .075f
    return base.copy(fontWeight = FontWeight.Bold, fontSize = base.fontSize * ratio, lineHeight = base.lineHeight * ratio)
}

data class RichNavigationEntry(val title: String, val blockId: String, val depth: Int)

@androidx.compose.runtime.Composable
internal fun RichReaderBlock(block: Block?, content: @androidx.compose.runtime.Composable () -> Unit) {
    if (block?.type == BlockType.THEMATIC_BREAK) {
        androidx.compose.material3.HorizontalDivider(color = ReaderColors.outline)
    } else if (block?.list != null || (block?.quoteDepth ?: 0) > 0) {
        val list = block?.list
        val indent = (list?.depth?.minus(1)?.coerceIn(0, 5) ?: block?.quoteDepth?.coerceIn(0, 5) ?: 0) * 12
        Row(Modifier.fillMaxWidth().padding(start = indent.dp)) {
            val label = when {
                list?.ordered == true -> "${list.startNumber ?: 1}."
                list != null -> "•"
                else -> "│"
            }
            Text(label, Modifier.padding(end = 8.dp), style = LibraryType.ui, color = ReaderColors.inkMuted)
            Box(Modifier.weight(1f)) { content() }
        }
    } else content()
}

internal data class MarkerFontRun(
    val start: Int,
    val end: Int,
    val typeface: android.graphics.Typeface,
    val size: androidx.compose.ui.unit.TextUnit,
)

/** Resolve only the styling that can change the marker's native font metrics. */
@androidx.compose.runtime.Composable
internal fun markerFonts(text: AnnotatedString, base: TextStyle): List<MarkerFontRun> {
    val resolver = androidx.compose.ui.platform.LocalFontFamilyResolver.current
    val runs = androidx.compose.runtime.remember(text, base) {
        val relevant = text.spanStyles.filter {
            it.item.fontSize.type != androidx.compose.ui.unit.TextUnitType.Unspecified ||
                it.item.fontWeight != null || it.item.fontStyle != null
        }
        val starts = relevant.indices.groupBy { relevant[it].start }
        val ends = relevant.indices.groupBy { relevant[it].end }
        val points = (starts.keys + ends.keys + setOf(0, text.length)).sorted()
        val active = sortedSetOf<Int>()
        points.zipWithNext().map { (start, end) ->
            ends[start]?.let(active::removeAll)
            starts[start]?.filter { relevant[it].end > start }?.let(active::addAll)
            val emphasis = active.fold(base.toSpanStyle()) { style, index ->
                style.merge(relevant[index].item)
            }
            val fontSize = if (emphasis.fontSize.type == androidx.compose.ui.unit.TextUnitType.Em) {
                base.fontSize * emphasis.fontSize.value
            } else emphasis.fontSize
            Triple(start, end, emphasis.copy(fontSize = fontSize))
        }
    }
    return runs.map { (start, end, style) ->
        val typeface = resolver.resolve(
            fontFamily = style.fontFamily, fontWeight = style.fontWeight ?: FontWeight.Normal,
            fontStyle = style.fontStyle ?: FontStyle.Normal,
        ).value as? android.graphics.Typeface ?: android.graphics.Typeface.DEFAULT
        MarkerFontRun(start, end, typeface, style.fontSize)
    }
}
