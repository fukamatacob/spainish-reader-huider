package net.awkay.spanishreader.integration.core.userdb

/**
 * The one title-validation contract for document titles.
 *
 * The repository writer and the rename dialog both call this, so the dialog cannot
 * offer Save for a value the writer would reject, and the writer cannot accept a value
 * the dialog blocks.
 *
 * Rules:
 *  - forbidden characters are checked on the **raw** input, before trimming, so an
 *    outer newline or tab is rejected rather than silently removed;
 *  - a title that is empty after trimming is "empty";
 *  - U+2028 LINE SEPARATOR and U+2029 PARAGRAPH SEPARATOR are rejected as well: they are
 *    not [Char.isISOControl] but still break a single-line title;
 *  - ordinary surrounding spaces are allowed and trimmed; accents, interior spacing and
 *    length are preserved exactly.
 */
object DocumentTitleRules {
    const val EMPTY_MESSAGE: String = "Title cannot be empty"
    const val NUL_MESSAGE: String = "Title cannot contain NUL"
    const val CONTROL_MESSAGE: String = "Title cannot contain line breaks or control characters"

    /** The value actually stored: outer whitespace removed, nothing else changed. */
    fun effectiveTitle(raw: String): String = raw.trim()

    /**
     * Returns an actionable message when [raw] cannot be stored, or null when it can.
     *
     * The blank check runs on the trimmed value so a spaces-only title reads as empty
     * rather than as a control-character problem.
     */
    fun problem(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return EMPTY_MESSAGE
        if (raw.contains('\u0000')) return NUL_MESSAGE
        if (raw.any { it.isForbiddenInTitle() }) return CONTROL_MESSAGE
        return null
    }

    /**
     * Control characters plus the two Unicode line/paragraph separators that
     * [Char.isISOControl] does not cover.
     */
    private fun Char.isForbiddenInTitle(): Boolean =
        isISOControl() || this == '\u2028' || this == '\u2029'
}
