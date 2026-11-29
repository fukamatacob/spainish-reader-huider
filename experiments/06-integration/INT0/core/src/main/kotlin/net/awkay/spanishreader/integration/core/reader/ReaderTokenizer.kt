package net.awkay.spanishreader.integration.core.reader

import net.awkay.spanishreader.integration.core.model.SpanishNormalizer

data class ReaderToken(
    val index: Int,
    val blockIndex: Int,
    val startUtf16: Int,
    val endUtf16: Int,
    val text: String,
    val normalized: String,
)

/**
 * Reader-facing word tokenizer. It is intentionally not the VG2 sentence tokenizer and
 * emits no model token-ID contract. Offsets are block-local UTF-16 indices.
 */
object ReaderTokenizer {
    private val wordRegex = Regex("[\\p{L}\\p{M}]+(?:['’][\\p{L}\\p{M}]+)?")

    fun tokenize(blockIndex: Int, text: String): List<ReaderToken> =
        wordRegex.findAll(text).mapIndexed { index, match ->
            val value = match.value
            ReaderToken(
                index = index,
                blockIndex = blockIndex,
                startUtf16 = match.range.first,
                endUtf16 = match.range.last + 1,
                text = value,
                normalized = SpanishNormalizer.normalize(value),
            )
        }.toList()

    fun tokenAt(blockIndex: Int, text: String, offsetUtf16: Int): ReaderToken? {
        val tokens = tokenize(blockIndex, text)
        tokens.firstOrNull { offsetUtf16 in it.startUtf16 until it.endUtf16 }?.let { return it }
        return tokens.minByOrNull { token ->
            when {
                offsetUtf16 < token.startUtf16 -> token.startUtf16 - offsetUtf16
                offsetUtf16 > token.endUtf16 -> offsetUtf16 - token.endUtf16
                else -> 0
            }
        }?.takeIf { token ->
            val distance = when {
                offsetUtf16 < token.startUtf16 -> token.startUtf16 - offsetUtf16
                offsetUtf16 > token.endUtf16 -> offsetUtf16 - token.endUtf16
                else -> 0
            }
            distance <= 2
        }
    }
}
