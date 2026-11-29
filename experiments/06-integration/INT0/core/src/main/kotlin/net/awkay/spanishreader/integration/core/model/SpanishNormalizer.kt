package net.awkay.spanishreader.integration.core.model

import java.text.Normalizer
import java.util.Locale

/**
 * One normalization policy shared by the Reader, dictionary fixture generation and tests.
 * Accents and ñ are preserved; only canonical composition and locale-stable lowercasing happen.
 */
object SpanishNormalizer {
    const val VERSION = "nfc-lower-v1"

    fun normalize(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFC).lowercase(Locale.ROOT)

    fun isWellFormedUtf16(value: String): Boolean {
        var index = 0
        while (index < value.length) {
            val char = value[index]
            if (Character.isHighSurrogate(char)) {
                if (index + 1 >= value.length || !Character.isLowSurrogate(value[index + 1])) return false
                index += 2
            } else if (Character.isLowSurrogate(char)) {
                return false
            } else {
                index += 1
            }
        }
        return true
    }
}
