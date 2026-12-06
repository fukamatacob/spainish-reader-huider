package net.awkay.spanishreader.integration

import net.awkay.spanishreader.poc05a.document.ImportLimits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure contract of the external Share parser.
 *
 * It takes only the three values the TASK allows (action, MIME and plain text), so an
 * untrusted sender cannot smuggle a URI, ClipData or extra content into the editor.
 */
class ShareTextTest {

    private fun parse(
        action: String? = "android.intent.action.SEND",
        type: String? = "text/plain",
        text: CharSequence? = "Hola mundo.",
    ) = parseSharedText(action, type, text)

    @Test
    fun aLauncherIntentIsIgnoredRatherThanTreatedAsShare() {
        assertEquals(
            ShareTextParse.Ignored,
            parse(action = "android.intent.action.MAIN"),
        )
        assertEquals(ShareTextParse.Ignored, parse(action = "android.intent.action.VIEW"))
        assertEquals(ShareTextParse.Ignored, parse(action = null))
    }

    @Test
    fun onlyPlainTextMimeIsAccepted() {
        val rejected = parse(type = "text/html")
        assertTrue(rejected is ShareTextParse.Rejected)
        // A MIME parameter is not a second type: the base type is still text/plain.
        assertTrue(parse(type = "text/plain; charset=utf-8") is ShareTextParse.Accepted)
    }

    @Test
    fun missingAndBlankTextAreRejected() {
        assertTrue(parse(text = null) is ShareTextParse.Rejected)
        assertTrue(parse(text = "   \n\t ") is ShareTextParse.Rejected)
        assertTrue(parse(text = "") is ShareTextParse.Rejected)
    }

    @Test
    fun acceptedTextIsPreservedCharacterForCharacter() {
        val exact = "  Línea uno\r\nLínea dos\nAcentós: café, niño. 𝔘𝔫𝔦𝔠𝔬𝔡𝔢 🚀  "
        val accepted = parse(text = exact) as ShareTextParse.Accepted
        assertEquals(exact, accepted.text)
        assertEquals("Línea uno", accepted.title)
    }

    @Test
    fun aTitleIsSuggestedFromTheFirstNonBlankLineBoundedLikePaste() {
        val accepted = parse(text = "\n\n  Primera línea del artículo  \nresto") as ShareTextParse.Accepted
        assertEquals("Primera línea del artículo", accepted.title)
    }

    @Test
    fun aLoneHttpOrHttpsLinkIsActionableButNotText() {
        for (url in listOf(
            "https://example.com/articulo",
            "  http://example.com/articulo  ",
            "HTTPS://Example.com/A",
        )) {
            val offered = parse(text = url) as ShareTextParse.Accepted
            assertEquals(url.trim(), offered.articleUrl)
            assertEquals(url, offered.text)
        }
    }

    @Test
    fun textContainingOrAppendingAUrlStaysOriginal() {
        val embedded = "Lee este artículo https://example.com/a antes de la cena."
        assertEquals(
            embedded,
            (parse(text = embedded) as ShareTextParse.Accepted).text,
        )
        val appended = "Texto del artículo.\n\nhttps://example.com/a"
        assertEquals(
            appended,
            (parse(text = appended) as ShareTextParse.Accepted).text,
        )
    }

    @Test
    fun shortTwoLineProseStaysExactAndOffersLinkSeparately() {
        val text = "Hola familia\r\nhttps://example.com/a"
        val accepted = parse(text = text) as ShareTextParse.Accepted
        assertEquals(text, accepted.text)
        assertEquals(null, accepted.articleUrl)
        assertEquals("https://example.com/a", optionalArticleLink(accepted.text))
    }

    @Test
    fun theExistingImportLimitIsTheOnlySizeBoundAndOverflowIsRefusedNotTruncated() {
        val max = ImportLimits().maxChars
        val atLimit = "a".repeat(max)
        assertEquals(
            atLimit,
            (parse(text = atLimit) as ShareTextParse.Accepted).text,
        )
        val overLimit = "a".repeat(max + 1)
        val rejected = parse(text = overLimit)
        assertTrue(rejected is ShareTextParse.Rejected)
        assertTrue((rejected as ShareTextParse.Rejected).message.contains("$max"))
    }
}
