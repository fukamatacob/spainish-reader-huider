package net.awkay.spanishreader.integration

import androidx.test.ext.junit.runners.AndroidJUnit4
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ImportValidationTest {
    @Test
    fun zeroBlockDocumentIsRejectedBeforeCommit() {
        val document = (TxtImporter.importText(" \n\n ", "blank.txt") as ImportResult.Success).document
        assertTrue(document.chapters.flatMap { it.blocks }.isEmpty())
        assertThrows(IllegalArgumentException::class.java) {
            requireImportableDocument(document)
        }
    }

    @Test
    fun nulDocumentIsRejectedBeforeCommit() {
        val document = (TxtImporter.importText("vino\u0000comió", "nul.txt") as ImportResult.Success).document
        assertThrows(IllegalArgumentException::class.java) {
            requireImportableDocument(document)
        }
    }
}
