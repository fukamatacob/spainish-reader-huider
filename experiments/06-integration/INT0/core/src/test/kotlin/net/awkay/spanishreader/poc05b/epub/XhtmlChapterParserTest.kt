package net.awkay.spanishreader.poc05b.epub

import net.awkay.spanishreader.poc05a.document.BlockType
import net.awkay.spanishreader.poc05a.document.DocumentAssembler
import net.awkay.spanishreader.poc05a.document.DocumentSource
import net.awkay.spanishreader.poc05a.document.EncodingKind
import net.awkay.spanishreader.poc05a.document.ImportWarning
import net.awkay.spanishreader.poc05a.document.InlineSpanType
import net.awkay.spanishreader.poc05a.document.SourceKind
import net.awkay.spanishreader.poc05a.document.effectiveLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class XhtmlChapterParserTest {
    private fun parse(xhtml: String, warnings: MutableList<ImportWarning> = mutableListOf()): ParsedChapter {
        val limits = EpubLimits()
        return XhtmlChapterParser(
            xhtml = xhtml,
            sourceBase = 0,
            resourcePath = "OEBPS/ch1.xhtml",
            entryNames = setOf("OEBPS/ch1.xhtml", "OEBPS/ch2.xhtml"),
            budget = EpubBudget(limits.maxBlocks, limits.maxContentChars),
            warnings = warnings,
        ).parse()
    }

    @Test
    fun whitespaceAcrossInlineBoundariesIsNotLost() {
        val parsed = parse(
            "<html xml:lang=\"es\"><body><p>Hola <strong>mundo </strong>y <em>todos</em>.</p></body></html>"
        )
        val block = parsed.draft.blocks.single()
        assertEquals("Hola mundo y todos.", block.text)
        val strong = block.spans.first { it.type == InlineSpanType.STRONG }
        assertEquals("mundo", block.text.substring(strong.blockStartUtf16, strong.blockEndUtf16))
        assertEquals("es", parsed.draft.languageTag)
        assertEquals(BlockType.PARAGRAPH, block.type)
        assertTrue(block.sourceRangeComplete)
    }

    @Test
    fun sourceOffsetsPointToExactXhtmlMarkup() {
        val xhtml = "<html xml:lang=\"es\"><body><p>Hola <a href=\"ch2.xhtml#dos\">dos</a>.</p></body></html>"
        val parsed = parse(xhtml)
        val block = parsed.draft.blocks.single()
        assertEquals("<p>Hola <a href=\"ch2.xhtml#dos\">dos</a>.</p>", xhtml.substring(block.sourceStartUtf16, block.sourceEndUtf16))
        val link = block.spans.single { it.type == InlineSpanType.LINK }
        assertEquals("<a href=\"ch2.xhtml#dos\">dos</a>", xhtml.substring(link.sourceStartUtf16, link.sourceEndUtf16))
        assertEquals("OEBPS/ch2.xhtml#dos", link.safeDestination)
        assertTrue(block.sourceRangeComplete)
        assertTrue(link.sourceRangeComplete)
    }

    @Test
    fun scriptStyleAndEventHandlersAreDroppedAndDiagnosed() {
        val warnings = mutableListOf<ImportWarning>()
        val parsed = parse(
            "<html><body><p onclick=\"alert(1)\">Texto</p><script>alert(2)</script><style>p{color:red}</style></body></html>",
            warnings,
        )
        assertEquals(listOf("Texto"), parsed.draft.blocks.map { it.text })
        val codes = warnings.map { it.code }.toSet()
        assertTrue(codes.containsAll(listOf("EVENT_HANDLER_DROPPED", "SCRIPT_DROPPED", "STYLE_DROPPED")))
    }

    @Test
    fun whitespaceBetweenStandaloneInlineElementsIsKept() {
        val parsed = parse("<html><body><p><em>uno</em> <strong>dos</strong> <span>tres</span></p></body></html>")
        assertEquals("uno dos tres", parsed.draft.blocks.single().text)
    }

    @Test
    fun implicitEndTagsAreMarkedIncomplete() {
        val parsed = parse("<html><body><p>Primero<p>Segundo</body></html>")
        assertEquals(listOf("Primero", "Segundo"), parsed.draft.blocks.map { it.text })
        assertTrue(parsed.draft.blocks.all { !it.sourceRangeComplete })
        assertTrue(parsed.draft.blocks.all { it.sourceEndUtf16 == it.sourceStartUtf16 + 3 })
    }

    @Test
    fun nearestExplicitSectionLanguageStopsInheritance() {
        val parsed = parse(
            "<html xml:lang=\"es\"><body><section lang=\"en\"><p>English</p>" +
                "<section lang=\"es\"><p>Español</p></section></section></body></html>"
        )
        val english = parsed.draft.blocks.first { it.text == "English" }
        val spanish = parsed.draft.blocks.first { it.text == "Español" }
        assertEquals("en", english.languageTag)
        assertEquals(null, spanish.languageTag)
        val document = DocumentAssembler.assemble(
            title = "Lang",
            source = DocumentSource("lang.xhtml", SourceKind.EPUB, "application/xhtml+xml"),
            sourceText = "<html/>",
            encoding = EncodingKind.UTF_8,
            hadBom = false,
            ambiguousEncoding = false,
            warnings = emptyList(),
            chapters = listOf(parsed.draft),
            languageTag = "es",
        )
        assertEquals("en", document.effectiveLanguage(document.chapters[0].blocks.first { it.text == "English" }))
        assertEquals("es", document.effectiveLanguage(document.chapters[0].blocks.first { it.text == "Español" }))
    }

    @Test
    fun nestedInlineLanguageIsInheritedByFormattedChildren() {
        val parsed = parse(
            "<html xml:lang=\"es\"><body><p>Hola <span xml:lang=\"en\">Hello <em>world</em></span> fin</p></body></html>"
        )
        val block = parsed.draft.blocks.single()
        val emphasis = block.spans.first { it.type == InlineSpanType.EMPHASIS }
        assertEquals("en", emphasis.languageTag)
        val document = DocumentAssembler.assemble(
            title = "Lang",
            source = DocumentSource("lang.xhtml", SourceKind.EPUB, "application/xhtml+xml"),
            sourceText = "<html/>",
            encoding = EncodingKind.UTF_8,
            hadBom = false,
            ambiguousEncoding = false,
            warnings = emptyList(),
            chapters = listOf(parsed.draft),
            languageTag = "es",
        )
        assertEquals("en", document.effectiveLanguage(document.chapters[0].blocks[0], document.chapters[0].blocks[0].inlineSpans.first { it.type == InlineSpanType.EMPHASIS }))
    }

    @Test
    fun leadingEmptyStructuralBlockDoesNotConsumeASeparatorBudget() {
        val parsed = XhtmlChapterParser(
            xhtml = "<html><body><hr/><p>x</p></body></html>",
            sourceBase = 0,
            resourcePath = "OEBPS/ch1.xhtml",
            entryNames = emptySet(),
            budget = EpubBudget(10, 1),
            warnings = mutableListOf(),
        ).parse()
        assertEquals(listOf("", "x"), parsed.draft.blocks.map { it.text })
    }

    @Test
    fun restoredInlineElementRangeIsMarkedIncomplete() {
        val parsed = parse("<html><body><p><em>uno</p><p>dos</em></p></body></html>")
        val second = parsed.draft.blocks[1]
        val emphasis = second.spans.first { it.type == InlineSpanType.EMPHASIS }
        assertTrue(!emphasis.sourceRangeComplete)
    }

    @Test
    fun anchorsOnNestedListAndTableGroupsAreRegistered() {
        val parsed = parse(
            "<html><body><ul><li>outer<ul id=\"inner\"><li>inner</li></ul></li></ul>" +
                "<table><tbody id=\"group\"><tr id=\"row\"><td>x</td></tr></tbody></table></body></html>"
        )
        assertTrue(parsed.anchors.containsKey("inner"))
        assertTrue(parsed.anchors.containsKey("group"))
        assertTrue(parsed.anchors.containsKey("row"))
    }

    @Test
    fun nestedRestoredInlineRangeIsIncomplete() {
        val parsed = parse(
            "<html><body><p><em><strong>uno</p><p>dos</strong></em></p></body></html>"
        )
        val strong = parsed.draft.blocks[1].spans.first { it.type == InlineSpanType.STRONG }
        assertTrue(!strong.sourceRangeComplete)
    }

    @Test
    fun imageOwnLanguageOverridesInlineWrapperLanguage() {
        val parsed = parse(
            "<html xml:lang=\"es\"><body><p><span xml:lang=\"en\">A" +
                "<img xml:lang=\"fr\" alt=\"bonjour\"/></span></p></body></html>"
        )
        val image = parsed.draft.blocks.single().spans.first { it.type == InlineSpanType.IMAGE }
        assertEquals("fr", image.languageTag)
    }

    @Test
    fun anchorsInListTableAndCodeBlocksAreRegistered() {
        val parsed = parse(
            "<html><body><ul><li id=\"li\"><p id=\"p\">item</p></li></ul>" +
                "<pre><code id=\"code\">x</code></pre>" +
                "<table><tr id=\"row\"><td><sup id=\"note\">1</sup></td></tr></table></body></html>"
        )
        assertEquals(0, parsed.anchors["p"])
        assertEquals(1, parsed.anchors["code"])
        assertEquals(2, parsed.anchors["note"])
    }

    @Test
    fun anchorsOnNestedInlineElementsAndDuplicatesAreDiagnosed() {
        val warnings = mutableListOf<ImportWarning>()
        val parsed = parse(
            "<html><body><p>Texto<sup id=\"nota\">1</sup></p><p id=\"dup\">a</p><p id=\"dup\">b</p></body></html>",
            warnings,
        )
        assertEquals(0, parsed.anchors["nota"])
        assertTrue(warnings.any { it.code == "DUPLICATE_ANCHOR" })
    }
}
