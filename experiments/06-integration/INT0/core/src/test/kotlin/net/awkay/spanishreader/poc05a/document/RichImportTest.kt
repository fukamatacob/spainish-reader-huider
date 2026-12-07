package net.awkay.spanishreader.poc05a.document

import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.Test

class RichImportTest {
    @Test fun nestedMarkdownRetainsUtf16AndContinuesListNumbers() {
        val raw = "# Capítulo\n\nÉl ***comió*** café 🧉.\n\n4. Uno\n5. Dos"
        val doc = assertIs<ImportResult.Success>(MarkdownImporter.importText(raw)).document
        assertEquals(raw, doc.sourceText)
        val blocks = doc.chapters.flatMap { it.blocks }
        assertEquals(listOf("Capítulo", "Él comió café 🧉.", "Uno", "Dos"), blocks.map { it.text })
        assertEquals(listOf(4, 5), blocks.mapNotNull { it.list?.startNumber })
        val spans = blocks[1].inlineSpans
        assertEquals(setOf(InlineSpanType.STRONG, InlineSpanType.EMPHASIS), spans.map { it.type }.toSet())
        assertTrue(spans.all { it.blockStartUtf16 == 3 && it.blockEndUtf16 == 8 })
    }

    @Test fun emptyImageAndLinkKeepOnlyTheVisibleNestedText() {
        val raw = "Él ![](cover.png)[](page)***comió 🧉***."
        val block = assertIs<ImportResult.Success>(MarkdownImporter.importText(raw)).document.chapters.single().blocks.single()
        assertEquals("Él comió 🧉.", block.text)
        assertEquals(setOf(InlineSpanType.STRONG, InlineSpanType.EMPHASIS), block.inlineSpans.map { it.type }.toSet())
        assertTrue(block.inlineSpans.all { it.blockStartUtf16 == 3 && it.blockEndUtf16 == 11 })
        assertTrue(RichDocumentPayload.hasValidSpans(block))
    }

    @Test fun fb2IsBoundedAndDisallowsDocumentTypeDeclarations() {
        val samples = listOf(
            "<!DOCTYPE FictionBook><FictionBook/>",
            "<FictionBook><body><section>",
            "<FictionBook>" + "<section>".repeat(100) + "</section>".repeat(100) + "</FictionBook>",
        )
        samples.forEach { assertIs<ImportResult.Failure>(Fb2Importer.importText(it, "x.fb2")) }
        val good = "<FictionBook><body><section><title><p>Uno</p></title><p>Hola <emphasis>mundo 🧉</emphasis>.</p></section></body></FictionBook>"
        val document = assertIs<ImportResult.Success>(Fb2Importer.importText(good, "x.fb2")).document
        assertEquals("Hola mundo 🧉.", document.chapters.single().blocks.last().text)
        assertEquals(5 to 13, document.chapters.single().blocks.last().inlineSpans.single().let {
            it.blockStartUtf16 to it.blockEndUtf16
        })
        assertEquals("Uno", document.toc.single().title)
        assertIs<ImportResult.Failure>(Fb2Importer.importText(good, "x.fb2", ImportLimits(maxChars = 12)))
    }
}
