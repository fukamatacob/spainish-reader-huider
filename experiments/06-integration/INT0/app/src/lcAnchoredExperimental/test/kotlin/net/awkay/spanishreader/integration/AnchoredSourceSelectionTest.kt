package net.awkay.spanishreader.integration

import java.io.File
import java.util.regex.Pattern
import net.awkay.spanishreader.integration.lcengine.SourceSelection
import net.awkay.spanishreader.integration.lcengine.UInventory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R01 tests for the accepted U-LONGEST sequence.
 *
 * <p>They run the real ported [UInventory] against the real accepted inventory
 * resource, so "a real multiword unit was selected" is proven against the
 * actual 92,365-sequence projection, not a hand-made set.
 *
 * <p>Tokenization here is the frozen Unicode word regex replicated in the test,
 * because the ported tokenizer normalizes through Android ICU, which a plain
 * JVM unit test does not provide. The production selection code itself is the
 * one under test.
 */
class AnchoredSourceSelectionTest {

    private val inventory: UInventory by lazy { loadInventory() }

    private fun loadInventory(): UInventory {
        val file = File(System.getProperty("readerBuildResources"), "app/src/lcAnchoredExperimental/assets/inventory/u_inventory.txt")
        assertTrue("the accepted inventory must be present for this test", file.isFile)
        val loaded = UInventory()
        file.inputStream().use { loaded.load(it) }
        return loaded
    }

    @Test
    fun theAcceptedInventoryLoadsWithTheAcceptedIdentity() {
        assertEquals(92_365, inventory.sequenceCount())
        assertEquals(16, inventory.maxTokens())
    }

    @Test
    fun aRealExpressionIsSelectedAsAMultiwordUnit() {
        // "a pesar de" is a real U inventory entry. Tapping "pesar" must select
        // the whole expression, not the tap span.
        val text = "A pesar de todo, la ventana está abierta."
        val selection = SourceSelection.select(inventory, text, tokens(text),
            text.indexOf("pesar"), text.indexOf("pesar") + "pesar".length)

        assertEquals("EXPRESSION_SELECTED", selection.selected.status)
        assertTrue(selection.lexical())
        assertTrue(selection.multiword())
        assertEquals("A pesar de", selection.selected.surface)
        assertEquals("the detected form must be the exact source substring",
            text.substring(selection.selected.start, selection.selected.end),
            selection.selected.surface)
        assertEquals(listOf("A", "pesar", "de"), selection.segments().map {
            text.substring(it[0], it[1])
        })
    }

    @Test
    fun aRealExpressionKeepsItsOriginalPunctuationAndSpacing() {
        // The selected surface is a substring of the source, so the comma and the
        // ordinary spaces survive exactly; it is not a normalised token join.
        val text = "En cuanto a la casa, llueve."
        val start = text.indexOf("cuanto")
        val selection = SourceSelection.select(inventory, text, tokens(text),
            start, start + "cuanto".length)

        assertEquals("EXPRESSION_SELECTED", selection.selected.status)
        assertEquals("En cuanto a", selection.selected.surface)
        assertEquals(text.substring(0, 11), selection.selected.surface)
    }

    @Test
    fun aPlainWordFallsBackToTheTapSpan() {
        val text = "La ventana está abierta."
        val start = text.indexOf("ventana")
        val selection = SourceSelection.select(inventory, text, tokens(text),
            start, start + "ventana".length)

        assertEquals("TAP_ONLY", selection.selected.status)
        assertTrue(selection.selected.selectedIsTap)
        assertEquals("ventana", selection.selected.surface)
        assertFalse(selection.multiword())
        assertEquals(listOf(3, 10), selection.segments().single().toList())
    }

    @Test
    fun theSelectedSpanIsNeverTheTapWhenAnExpressionCoversIt() {
        val text = "A pesar de todo."
        val start = text.indexOf("pesar")
        val selection = SourceSelection.select(inventory, text, tokens(text),
            start, start + "pesar".length)
        assertFalse(selection.selected.selectedIsTap)
        assertTrue(selection.selected.start < start)
        assertTrue(selection.selected.end >= start + "pesar".length)
    }

    @Test
    fun aTapOverNoSourceTokenIsThePreservedRejection() {
        // A tap entirely inside whitespace overlaps no token. The accepted
        // UInventory rejects it; it is not silently converted to TAP_ONLY.
        val text = "La    ventana."
        val error = runCatching {
            SourceSelection.select(inventory, text, tokens(text), 2, 3)
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertTrue(error!!.message!!.contains("overlaps no source token"))
    }

    @Test
    fun aPunctuationOnlyTapIsNoLexicalSourceToken() {
        val text = "Hola, mundo."
        val start = text.indexOf(",")
        val selection = SourceSelection.select(inventory, text, tokens(text), start, start + 1)
        assertEquals(SourceSelection.NO_LEXICAL_SOURCE_TOKEN, selection.gate)
        assertFalse(selection.lexical())
    }

    @Test
    fun anAmbiguousSelectionKeepsTheTapSpan() {
        // A hand-made inventory with two equally lexical candidates covering the
        // same tap must produce AMBIGUOUS and keep the tap span.
        // Two equally lexical sequences that both cover the tapped "la": with no
        // lexical winner the accepted rule keeps the tap span.
        val tiny = UInventory()
        java.io.ByteArrayInputStream(
            "de la\nla casa\n".toByteArray(Charsets.UTF_8)).use { tiny.load(it) }
        val text = "de la casa"
        val start = text.indexOf("la")
        val selection = SourceSelection.select(tiny, text, tokens(text), start, start + 2)

        assertEquals("AMBIGUOUS", selection.selected.status)
        assertTrue(selection.selected.selectedIsTap)
        assertEquals("la", selection.selected.surface)
        assertEquals("the detected form is still an exact substring", "la",
            text.substring(selection.selected.start, selection.selected.end))
    }

    @Test
    fun noCandidateKeepsTheTapSpan() {
        val tiny = UInventory()
        java.io.ByteArrayInputStream("una frase\n".toByteArray(Charsets.UTF_8)).use { tiny.load(it) }
        val text = "La ventana abierta"
        val start = text.indexOf("ventana")
        val selection = SourceSelection.select(tiny, text, tokens(text),
            start, start + "ventana".length)

        assertEquals("TAP_ONLY", selection.selected.status)
        assertEquals("NO_CANDIDATE", selection.selected.candidateStatus)
        assertEquals(0, selection.selected.candidateCount)
        assertEquals("ventana", selection.selected.surface)
    }

    @Test
    fun overlappingSourceIndicesAreOfTheSelectedSpan() {
        val text = "A pesar de todo, llueve."
        val start = text.indexOf("pesar")
        val selection = SourceSelection.select(inventory, text, tokens(text),
            start, start + "pesar".length)

        // Indices are the source words of the *selected* U-LONGEST span, in order.
        assertEquals(listOf(0, 1, 2), selection.sourceIndices.toList())
        assertEquals("A", selection.tokens[selection.sourceIndices[0]].surface)
        assertEquals("pesar", selection.tokens[selection.sourceIndices[1]].surface)
        assertEquals("de", selection.tokens[selection.sourceIndices[2]].surface)
    }

    // ---------------------------------------------------------------- helpers

    /**
     * The frozen word regex from the accepted tokenizer, replicated here so the
     * test can tokenize without Android's ICU normalizer. Normalized forms used
     * by U-LONGEST are lowercased NFC input, which is exact for these fixtures.
     */
    private fun tokens(text: String): List<net.awkay.spanishreader.integration.lcengine.Tokenizer.Token> {
        val pattern = Pattern.compile(
            "[\\p{L}\\p{M}\\p{N}]+(?:['\u2019][\\p{L}\\p{M}\\p{N}]+)*|[^\\u0009-\\u000D\\u0020\\u0085\\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000]")
        val matcher = pattern.matcher(text)
        val out = ArrayList<net.awkay.spanishreader.integration.lcengine.Tokenizer.Token>()
        var index = 0
        while (matcher.find()) {
            val surface = matcher.group()
            out += net.awkay.spanishreader.integration.lcengine.Tokenizer.Token(
                index++,
                surface,
                surface.lowercase(),
                matcher.start(),
                matcher.end(),
                surface.any { it.isLetterOrDigit() },
            )
        }
        return out
    }
}
