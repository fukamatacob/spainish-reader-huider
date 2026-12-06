package net.awkay.spanishreader.poc05c.web

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Safe URL representation for logs and audit exports. */
internal object WebUrlRedactor {
    private const val MAX_DIAGNOSTIC_CHARS = 500

    fun redact(raw: String): String {
        val parsed = raw.toHttpUrlOrNull()
        if (parsed != null) {
            return parsed.newBuilder()
                .username("")
                .password("")
                .query(null)
                .fragment(null)
                .build()
                .toString()
        }
        return raw.substringBefore('?')
            .substringBefore('#')
            .replace(Regex("//[^/@]+@"), "//")
    }

    /** Removes URL-like substrings from diagnostic text and caps its size. */
    fun redactText(text: String, maxChars: Int = MAX_DIAGNOSTIC_CHARS): String =
        Regex("https?://[^\\s]+", RegexOption.IGNORE_CASE).replace(text) { match ->
            redact(match.value)
        }.take(maxChars)
}
