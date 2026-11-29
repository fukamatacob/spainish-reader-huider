package net.awkay.spanishreader.poc05a.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TxtImporterTest {
    private fun success(result: ImportResult): Document {
        assertTrue("expected success, got $result", result is ImportResult.Success)
        return (result as ImportResult.Success).document
    }

    @Test
    fun txtPreservesParagraphsAccentsAndSourceOffsets() {
        val text = "El niño comió una manzana.\r\n\r\n¿Dónde está la biblioteca?\r\n\r\nLa guagua llegó tarde."
        val document = success(TxtImporter.importText(text, "lectura.txt", "Lectura"))
        assertEquals("Lectura", document.title)
        assertEquals(3, document.chapters.first().blocks.size)
        assertEquals("El niño comió una manzana.", document.chapters.first().blocks[0].text)
        assertTrue(document.content.contains("¿Dónde está la biblioteca?"))
        document.chapters.first().blocks.forEach { block ->
            assertEquals(block.text, text.substring(block.sourceStartUtf16, block.sourceEndUtf16))
        }
    }

    @Test
    fun emptyTxtIsDiagnosableNotCrash() {
        val document = success(TxtImporter.importText("   \n\n ", "empty.txt"))
        assertTrue(document.warnings.any { it.code == "EMPTY_DOCUMENT" })
    }

    @Test
    fun bomAndEncodingPoliciesAreExplicit() {
        val utf8 = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "niño".toByteArray()
        val utf8Doc = success(TxtImporter.importBytes(utf8, "utf8.txt"))
        assertTrue(utf8Doc.hadBom)
        assertEquals(EncodingKind.UTF_8, utf8Doc.encoding)

        val utf16 = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "niño".toByteArray(Charsets.UTF_16LE)
        val utf16Doc = success(TxtImporter.importBytes(utf16, "utf16.txt"))
        assertTrue(utf16Doc.hadBom)
        assertEquals(EncodingKind.UTF_16_LE, utf16Doc.encoding)

        val invalid = byteArrayOf(0xE9.toByte())
        assertTrue(TxtImporter.importBytes(invalid, "bad.txt", policy = EncodingPolicy.STRICT) is ImportResult.Failure)
        val cp1252 = success(TxtImporter.importBytes(invalid, "cp.txt", policy = EncodingPolicy.WINDOWS_1252_FALLBACK))
        assertTrue(cp1252.ambiguousEncoding)
        assertEquals(EncodingKind.WINDOWS_1252, cp1252.encoding)
    }

    @Test
    fun repeatedImportHasStableIdsAndPositions() {
        val text = "Primer párrafo con niño.\n\nSegundo párrafo con murciélago."
        val first = success(TxtImporter.importText(text, "repeat.txt"))
        val second = success(TxtImporter.importText(text, "repeat.txt"))
        assertEquals(first.chapters.first().blocks.map { it.id }, second.chapters.first().blocks.map { it.id })
        assertEquals(first.content, second.content)
        first.chapters.first().blocks.forEach { block ->
            assertEquals(block.text, first.content.substring(block.documentStartUtf16, block.documentEndUtf16))
        }
    }

    @Test
    fun anchorMapsBackToStableBlockAndOffset() {
        val document = success(TxtImporter.importText("Uno.\n\nDos con niño.", "anchor.txt"))
        val offset = document.content.indexOf("niño")
        val anchor = document.anchorAt(offset)!!
        val block = document.chapters.flatMap { it.blocks }.first { it.id == anchor.blockId }
        val start = block.documentStartUtf16 + anchor.offsetInBlockUtf16
        assertEquals("niño", document.content.substring(start, start + 4))
    }
}
