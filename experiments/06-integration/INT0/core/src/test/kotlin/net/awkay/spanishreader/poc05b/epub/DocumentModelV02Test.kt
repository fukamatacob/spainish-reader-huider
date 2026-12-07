package net.awkay.spanishreader.poc05b.epub

import net.awkay.spanishreader.poc05a.document.BlockDraft
import net.awkay.spanishreader.poc05a.document.BlockType
import net.awkay.spanishreader.poc05a.document.ChapterDraft
import net.awkay.spanishreader.poc05a.document.DOCUMENT_MODEL_VERSION
import net.awkay.spanishreader.poc05a.document.DocumentAssembler
import net.awkay.spanishreader.poc05a.document.DocumentMetadata
import net.awkay.spanishreader.poc05a.document.DocumentSource
import net.awkay.spanishreader.poc05a.document.EncodingKind
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.MarkdownImporter
import net.awkay.spanishreader.poc05a.document.SourceKind
import net.awkay.spanishreader.poc05a.document.TocDraft
import net.awkay.spanishreader.poc05a.document.anchorAt
import net.awkay.spanishreader.poc05a.document.effectiveLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentModelV02Test {
    private val markdown = "# Una tarde\n\n" +
        "Texto con **fuerza**, *énfasis* y [enlace](https://example.com).\n\n" +
        "- uno\n- dos\n\n> Una cita.\n\n<script>no ejecutar</script>\n"

    @Test
    fun documentModelVersionIsV02() {
        assertEquals("0.2", DOCUMENT_MODEL_VERSION)
    }

    @Test
    fun txtAndMarkdownKeep05aIdsOffsetsAndAnchors() {
        val result = MarkdownImporter.importText(markdown, "fixture.md", "Una tarde")
        assertTrue(result is ImportResult.Success)
        val document = (result as ImportResult.Success).document
        assertEquals(134, document.sourceText.length)
        assertEquals(97, document.content.length)
        assertEquals(
            listOf(
                "block-3f62eec3531fd42b",
                "block-8cacf7bf35f6518a",
                "block-cb1d370994a41f1d",
                "block-a4659c1803ced13b",
                "block-c705890925c23a62",
                "block-42080b25aea5be73",
            ),
            document.chapters.flatMap { it.blocks }.map { it.id },
        )
        val paragraph = document.chapters[0].blocks[1]
        assertEquals(11, paragraph.documentStartUtf16)
        assertEquals(35, paragraph.text.length)
        assertEquals(13, paragraph.sourceStartUtf16)
        assertEquals(77, paragraph.sourceEndUtf16)
        assertEquals(listOf(10, 18, 28), paragraph.inlineSpans.map { it.blockStartUtf16 })
        assertEquals(listOf(16, 25, 34), paragraph.inlineSpans.map { it.blockEndUtf16 })
        assertEquals(listOf("STRONG", "EMPHASIS", "LINK"), paragraph.inlineSpans.map { it.type.name })
        val anchor = document.anchorAt(20)
        assertEquals("block-8cacf7bf35f6518a", anchor?.blockId)
        assertEquals(9, anchor?.offsetInBlockUtf16)
    }

    @Test
    fun newFieldsHaveDefaultsAndDoNotChangeOldSemantics() {
        val document = (MarkdownImporter.importText(markdown, "fixture.md") as ImportResult.Success).document
        assertEquals(DocumentMetadata(), document.metadata)
        assertNull(document.languageTag)
        assertTrue(document.toc.isEmpty())
        assertEquals(SourceKind.MARKDOWN, document.sourceKind)
        assertTrue(document.chapters.all { it.languageTag == null })
        assertTrue(document.chapters.flatMap { it.blocks }.all { it.languageTag == null })
        assertTrue(document.chapters.flatMap { it.blocks }.all { it.sourceRangeComplete })
        assertTrue(document.chapters.flatMap { it.blocks }.flatMap { it.inlineSpans }.all { it.sourceRangeComplete })
        assertTrue(document.chapters.flatMap { it.blocks }.flatMap { it.inlineSpans }.all { it.languageTag == null })
    }

    @Test
    fun languageResolutionWalksSpanBlockChapterDocument() {
        val document = DocumentAssembler.assemble(
            title = "Idiomas",
            source = DocumentSource("languages.txt", SourceKind.TEXT, "text/plain"),
            sourceText = "Hola",
            encoding = EncodingKind.UTF_8,
            hadBom = false,
            ambiguousEncoding = false,
            warnings = emptyList(),
            chapters = listOf(
                ChapterDraft(
                    title = "Capítulo",
                    languageTag = "es",
                    blocks = listOf(
                        BlockDraft(
                            type = BlockType.PARAGRAPH,
                            text = "Hello",
                            sourceStartUtf16 = 0,
                            sourceEndUtf16 = 4,
                            languageTag = "fr",
                            spans = listOf(
                                net.awkay.spanishreader.poc05a.document.InlineSpan(
                                    type = net.awkay.spanishreader.poc05a.document.InlineSpanType.LANGUAGE,
                                    blockStartUtf16 = 0,
                                    blockEndUtf16 = 5,
                                    documentStartUtf16 = 0,
                                    documentEndUtf16 = 0,
                                    sourceStartUtf16 = 0,
                                    sourceEndUtf16 = 5,
                                    languageTag = "en",
                                )
                            ),
                        )
                    ),
                )
            ),
            languageTag = "es-ES",
        )
        val block = document.chapters[0].blocks[0]
        assertEquals("en", document.effectiveLanguage(block, block.inlineSpans[0]))
        assertEquals("fr", document.effectiveLanguage(block))
        assertEquals("es", document.chapters[0].languageTag)
        assertEquals("es-ES", document.languageTag)
    }

    @Test
    fun tocResolvesChapterAndBlockReferencesWithoutChangingSpineOrder() {
        val document = DocumentAssembler.assemble(
            title = "TOC",
            source = DocumentSource("toc.epub", SourceKind.EPUB, "application/epub+zip"),
            sourceText = "<p>one</p><p>two</p>",
            encoding = EncodingKind.UTF_8,
            hadBom = false,
            ambiguousEncoding = false,
            warnings = emptyList(),
            chapters = listOf(
                ChapterDraft(
                    title = "Two",
                    blocks = listOf(
                        BlockDraft(BlockType.PARAGRAPH, "two", sourceStartUtf16 = 0, sourceEndUtf16 = 12)
                    ),
                ),
                ChapterDraft(
                    title = "One",
                    blocks = listOf(
                        BlockDraft(BlockType.PARAGRAPH, "one", sourceStartUtf16 = 12, sourceEndUtf16 = 24)
                    ),
                ),
            ),
            metadata = DocumentMetadata(
                authors = listOf("Ana Pérez"),
                publisher = "Editorial",
                publicationDate = "2024-03-15",
                description = "desc",
                identifiers = listOf("urn:isbn:1"),
            ),
            languageTag = "es",
            toc = listOf(
                TocDraft(
                    title = "Two",
                    chapterIndex = 0,
                    blockIndex = 0,
                    children = listOf(TocDraft("Two child", chapterIndex = 0, blockIndex = 0)),
                ),
                TocDraft("Missing", chapterIndex = 99),
            ),
        )
        assertEquals(listOf("Two", "One"), document.chapters.map { it.title })
        assertEquals(document.chapters[0].id, document.toc[0].chapterId)
        assertEquals(document.chapters[0].blocks[0].id, document.toc[0].blockId)
        assertEquals(document.chapters[0].blocks[0].id, document.toc[0].children[0].blockId)
        assertNull(document.toc[1].chapterId)
        assertEquals(SourceKind.EPUB, document.sourceKind)
        assertEquals(listOf("Ana Pérez"), document.metadata.authors)
        assertEquals("es", document.languageTag)
    }

    @Test
    fun unknownSourceRangesUseDistinctStableIds() {
        val drafts = listOf(
            BlockDraft(
                type = BlockType.PARAGRAPH,
                text = "repetido",
                sourceStartUtf16 = -1,
                sourceEndUtf16 = -1,
            ),
            BlockDraft(
                type = BlockType.PARAGRAPH,
                text = "repetido",
                sourceStartUtf16 = -1,
                sourceEndUtf16 = -1,
            ),
        )
        fun assemble() = DocumentAssembler.assemble(
            title = "Unknown ranges",
            source = DocumentSource("unknown.txt", SourceKind.TEXT, "text/plain"),
            sourceText = "repetido\n\nrepetido",
            encoding = EncodingKind.UTF_8,
            hadBom = false,
            ambiguousEncoding = false,
            warnings = emptyList(),
            chapters = listOf(ChapterDraft("Capítulo", drafts)),
        )
        val first = assemble()
        val second = assemble()
        val ids = first.chapters[0].blocks.map { it.id }
        assertEquals(2, ids.distinct().size)
        assertEquals(ids, second.chapters[0].blocks.map { it.id })
        assertTrue(first.chapters[0].blocks.all { !it.sourceRangeComplete })
    }

    @Test
    fun anchorAtPrefersTextOverAZeroLengthBlockAtTheSamePosition() {
        val base = DocumentAssembler.assemble(
            title = "Anchor",
            source = DocumentSource("anchor.txt", SourceKind.TEXT, "text/plain"),
            sourceText = "Hola",
            encoding = EncodingKind.UTF_8,
            hadBom = false,
            ambiguousEncoding = false,
            warnings = emptyList(),
            chapters = listOf(
                ChapterDraft(
                    "Capítulo",
                    listOf(
                        BlockDraft(BlockType.PARAGRAPH, "Hola", sourceStartUtf16 = 0, sourceEndUtf16 = 4)
                    ),
                )
            ),
        )
        val chapter = base.chapters[0]
        val original = chapter.blocks[0]
        val empty = original.copy(
            id = "empty",
            type = BlockType.THEMATIC_BREAK,
            text = "",
            documentStartUtf16 = 0,
            documentEndUtf16 = 0,
        )
        val text = original.copy(id = "text", documentStartUtf16 = 0, documentEndUtf16 = 4)
        val document = base.copy(
            content = "Hola",
            chapters = listOf(chapter.copy(blocks = listOf(empty, text))),
        )
        assertEquals("text", document.anchorAt(0)?.blockId)
        assertEquals("text", document.anchorAt(4)?.blockId)
        val emptyOnly = document.copy(
            content = "",
            chapters = listOf(chapter.copy(blocks = listOf(empty))),
        )
        assertEquals("empty", emptyOnly.anchorAt(0)?.blockId)
    }
}
