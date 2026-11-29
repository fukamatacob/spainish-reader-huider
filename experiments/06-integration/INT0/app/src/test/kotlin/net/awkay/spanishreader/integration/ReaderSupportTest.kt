package net.awkay.spanishreader.integration

import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderSupportTest {
    private fun document(text: String) =
        (TxtImporter.importText(text, "probe.txt") as ImportResult.Success).document

    @Test
    fun normalParagraphsFitTheReaderEnvelope() {
        assertNull(ReaderSupport.problem(document("Primer párrafo.\n\nSegundo párrafo.")))
    }

    @Test
    fun oversizedSingleParagraphIsRejectedWithAnImportMessage() {
        val problem = ReaderSupport.problem(document("x".repeat(ReaderSupport.MAX_BLOCK_UTF16 + 1)))
        assertNotNull(problem)
        assertTrue(problem!!.contains("paragraph that is too large"))
        assertTrue(problem.contains("not saved"))
    }

    @Test
    fun totalCharacterCapIsRejectedBeforeReaderLayout() {
        val base = document("Párrafo normal.")
        val legacy = base.copy(sourceText = "a".repeat(ReaderSupport.MAX_TOTAL_UTF16 + 1))
        val problem = ReaderSupport.problem(legacy)
        assertNotNull(problem)
        assertTrue(problem!!.contains("too large for the current Reader"))
    }
}
