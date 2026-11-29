package net.awkay.spanishreader.integration.core.reader

/**
 * Small deterministic sentence locator used for the local context snapshot and optional
 * DeepSeek clarification. It does not claim to be a full NLP sentence segmenter.
 *
 * [boundsAt] returns block-relative bounds, so callers can convert the token to
 * sentence-relative offsets before clipping. Returning only a substring loses that
 * information and can silently produce a context window that does not contain the
 * token.
 */
data class SentenceBounds(
    val startUtf16: Int,
    val endUtf16: Int,
    val text: String,
)

object SentenceSegmenter {
    private fun isTerminal(char: Char): Boolean =
        char == '.' || char == '?' || char == '!' || char == '…'

    private fun isOpening(char: Char): Boolean = char == '¿' || char == '¡'

    fun boundsAt(text: String, tokenStartUtf16: Int, tokenEndUtf16: Int): SentenceBounds {
        if (text.isEmpty()) return SentenceBounds(0, 0, "")
        var start = tokenStartUtf16.coerceIn(0, text.length)
        while (start > 0 && !isTerminal(text[start - 1])) start -= 1
        while (start < text.length && text[start].isWhitespace()) start += 1
        if (start > 0 && isOpening(text[start - 1])) start -= 1

        var end = tokenEndUtf16.coerceIn(start, text.length)
        while (end < text.length && !isTerminal(text[end])) end += 1
        if (end < text.length) end += 1
        while (end > start && text[end - 1].isWhitespace()) end -= 1
        return SentenceBounds(start, end, text.substring(start, end))
    }

    fun sentenceAt(text: String, tokenStartUtf16: Int, tokenEndUtf16: Int): String =
        boundsAt(text, tokenStartUtf16, tokenEndUtf16).text
}
