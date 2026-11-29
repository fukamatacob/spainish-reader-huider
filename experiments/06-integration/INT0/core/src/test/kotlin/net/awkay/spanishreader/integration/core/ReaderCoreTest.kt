package net.awkay.spanishreader.integration.core

import net.awkay.spanishreader.integration.core.model.CanonicalHash
import net.awkay.spanishreader.integration.core.reader.ContextClipper
import net.awkay.spanishreader.integration.core.reader.ReaderTokenizer
import net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderCoreTest {
    @Test
    fun tokenizerPreservesUnicodeUtf16Offsets() {
        val text = "El niño comió una manzana; ¿O’Neill?"
        val tokens = ReaderTokenizer.tokenize(0, text)
        assertEquals(listOf("El", "niño", "comió", "una", "manzana", "O’Neill"), tokens.map { it.text })
        tokens.forEach { token ->
            assertEquals(token.text, text.substring(token.startUtf16, token.endUtf16))
        }
    }

    @Test
    fun sentenceSegmenterIncludesSpanishOpeningAndTerminalPunctuation() {
        val text = "Ayer fui al banco. ¿Dónde está la biblioteca? La guagua llegó tarde."
        assertEquals("Ayer fui al banco.", SentenceSegmenter.sentenceAt(text, text.indexOf("fui"), text.indexOf("fui") + 3))
        assertEquals("¿Dónde está la biblioteca?", SentenceSegmenter.sentenceAt(text, text.indexOf("Dónde"), text.indexOf("Dónde") + 5))
    }

    @Test
    fun clippingPreservesFrozenRightEdgeVector() {
        val sentence = "a".repeat(2500) + "vino" + "b".repeat(1497)
        val clipped = ContextClipper.clip(sentence, 2500, 2504)
        assertEquals(sentence.substring(1, 4001), clipped)
        assertEquals(4000, clipped!!.length)
    }

    @Test
    fun clippingPreservesSupplementaryCharacterBoundary() {
        val sentence = "a".repeat(4000) + "😀" + "z"
        val clipped = ContextClipper.clip(sentence, 1001, 1005)
        assertEquals(sentence.substring(1, 4000), clipped)
        assertEquals(3999, clipped!!.length)
    }

    @Test
    fun clippingPreservesLongTokensAndRejectsOversizedToken() {
        val token3500 = "a".repeat(1000) + "x".repeat(3500) + "b".repeat(1000)
        assertEquals(token3500.substring(500, 4500), ContextClipper.clip(token3500, 1000, 4500))
        val token4000 = "a".repeat(1000) + "x".repeat(4000) + "b".repeat(500)
        assertEquals(token4000.substring(1000, 5000), ContextClipper.clip(token4000, 1000, 5000))
        val token4001 = "x".repeat(4001)
        assertNull(ContextClipper.clip(token4001, 0, 4001))
    }

    @Test
    fun clippingTerminatesWhenTheLeftEdgeIsAHighSurrogate() {
        val text = "😀" + "a".repeat(999) + "x".repeat(3000)
        val clipped = ContextClipper.clip(text, 1001, 4001)
        assertTrue(clipped != null)
        assertTrue(clipped!!.contains("x".repeat(100)))
        assertEquals(3999, clipped.length)
    }

    @Test
    fun sentenceRelativeClippingKeepsTheTokenInLongSecondSentence() {
        val sentence = "x".repeat(2500) + " vino " + "y".repeat(2000) + "."
        val text = "Ayer. " + sentence
        val tokenStart = text.indexOf("vino")
        val bounds = SentenceSegmenter.boundsAt(text, tokenStart, tokenStart + 4)
        assertEquals(6, bounds.startUtf16)
        assertEquals(text.length, bounds.endUtf16)
        val relativeStart = tokenStart - bounds.startUtf16
        val relativeEnd = tokenStart + 4 - bounds.startUtf16
        val clipped = ContextClipper.clip(bounds.text, relativeStart, relativeEnd)
        assertTrue(clipped != null)
        assertTrue(clipped!!.contains("vino"))
    }

    @Test
    fun canonicalHashIsStableAndVersioned() {
        val first = CanonicalHash.document("0.2", 1, "vino😀")
        val second = CanonicalHash.document("0.2", 1, "vino😀")
        assertEquals(first, second)
        assertTrue(first != CanonicalHash.document("0.2", 2, "vino😀"))
        assertTrue(CanonicalHash.block("vino😀") != CanonicalHash.block("vino"))
    }
}
