package net.awkay.spanishreader.integration

import net.awkay.spanishreader.poc05a.document.ImportLimits

/** Source name recorded for text received through Android Share. */
const val SHARED_SOURCE_NAME: String = "shared.txt"

private const val SHARE_ACTION = "android.intent.action.SEND"
private const val SHARE_MIME = "text/plain"

/** A single absolute http/https link and nothing else around it. */
private val URL_ONLY = Regex("^https?://\\S+$", RegexOption.IGNORE_CASE)

/**
 * Result of reading one external share intent.
 *
 * The parser is pure and takes only the values the Task allows: action, MIME type and
 * the plain `EXTRA_TEXT` CharSequence. Streams, ClipData and other extras are never
 * read here, so an untrusted sender cannot make the app open a URI or reach the network.
 */
sealed interface ShareTextParse {
    /** Not an Android Share intent: the ordinary launcher/back path must be untouched. */
    data object Ignored : ShareTextParse

    /** A Share intent the app refuses, with a message the user can act on. */
    data class Rejected(val message: String) : ShareTextParse

    /** Accepted plain text, exactly as the sender provided it. */
    data class Accepted(val text: String, val title: String) : ShareTextParse
}

/**
 * Validates one incoming Share.
 *
 * Content is converted with `toString()` and never trimmed, normalized, re-wrapped or
 * truncated: line endings, accents and non-BMP characters are preserved. The existing
 * import character limit is the only size bound; a too-long share is refused rather
 * than shortened. A lone URL is refused with an instruction, because a link is not the
 * article text SPEC §10.2.2 describes. Text that merely contains a URL is original text
 * and is accepted unchanged.
 */
fun parseSharedText(
    action: String?,
    type: String?,
    extraText: CharSequence?,
): ShareTextParse {
    if (action != SHARE_ACTION) return ShareTextParse.Ignored
    val mime = type?.substringBefore(';')?.trim()
    if (!mime.equals(SHARE_MIME, ignoreCase = true)) {
        return ShareTextParse.Rejected(
            "Only plain text can be shared with Reader Huider.",
        )
    }
    if (extraText == null) {
        return ShareTextParse.Rejected("The shared item contains no text.")
    }
    val text = extraText.toString()
    if (text.isBlank()) {
        return ShareTextParse.Rejected("The shared text is empty.")
    }
    if (text.length > ImportLimits().maxChars) {
        return ShareTextParse.Rejected(
            "The shared text is ${text.length} characters; the import limit is " +
                "${ImportLimits().maxChars}. Share a shorter passage.",
        )
    }
    // Surrounding whitespace is ignored only for deciding that the content is a link;
    // the original text is never modified.
    if (URL_ONLY.matches(text.trim())) {
        return ShareTextParse.Rejected(
            "This is a web link. Open the article, copy its text, and share the text instead.",
        )
    }
    return ShareTextParse.Accepted(text = text, title = suggestedPasteTitle(text))
}
