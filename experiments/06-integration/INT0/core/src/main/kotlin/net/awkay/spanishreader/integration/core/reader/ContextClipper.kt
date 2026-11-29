package net.awkay.spanishreader.integration.core.reader

/**
 * Token-preserving context clipping from the User DB contract. The window is at most
 * 4000 UTF-16 units, always includes the full token, snaps the start backward and the
 * end inward to code-point boundaries, and never backfills after snapping.
 */
object ContextClipper {
    private const val MAX_UNITS = 4000

    fun clip(sentence: String, tokenStartUtf16: Int, tokenEndUtf16: Int): String? {
        if (sentence.length <= MAX_UNITS) return sentence
        if (tokenEndUtf16 - tokenStartUtf16 > MAX_UNITS) return null
        val tokenStart = tokenStartUtf16.coerceIn(0, sentence.length)
        val tokenEnd = tokenEndUtf16.coerceIn(tokenStart, sentence.length)

        var start = maxOf(0, tokenStart - 1000)
        var end = minOf(sentence.length, start + MAX_UNITS)
        if (end < tokenEnd) {
            end = tokenEnd
            start = maxOf(0, end - MAX_UNITS)
        }
        if (start > tokenStart) {
            start = tokenStart
            end = minOf(sentence.length, start + MAX_UNITS)
        }
        if (end - start < MAX_UNITS) {
            start = maxOf(0, end - MAX_UNITS)
        }

        start = floorBoundary(sentence, start)
        end = floorBoundary(sentence, end)
        if (end < tokenEnd) end = tokenEnd

        while (end - start > MAX_UNITS) {
            val leftContext = tokenStart - start
            val rightContext = end - tokenEnd
            if (leftContext >= rightContext) {
                val nextStart = ceilBoundary(sentence, start)
                if (nextStart <= start) return null
                start = nextStart
            } else {
                end = floorBoundary(sentence, end - 1)
            }
            if (start > tokenStart || end < tokenEnd) return null
        }
        return sentence.substring(start, end)
    }

    private fun floorBoundary(text: String, index: Int): Int {
        var value = index.coerceIn(0, text.length)
        if (value > 0 && value < text.length &&
            Character.isLowSurrogate(text[value]) && Character.isHighSurrogate(text[value - 1])
        ) {
            value -= 1
        }
        return value
    }

    private fun ceilBoundary(text: String, index: Int): Int {
        var value = index.coerceIn(0, text.length)
        if (value < text.length && Character.isLowSurrogate(text[value])) {
            value += 1
        } else if (value + 1 < text.length &&
            Character.isHighSurrogate(text[value]) && Character.isLowSurrogate(text[value + 1])
        ) {
            // A valid start can still be a high surrogate. Trimming left must skip the
            // whole code point, otherwise the reduction loop cannot make progress.
            value += 2
        } else if (value < text.length && Character.isHighSurrogate(text[value])) {
            value += 1
        }
        return value.coerceAtMost(text.length)
    }
}
