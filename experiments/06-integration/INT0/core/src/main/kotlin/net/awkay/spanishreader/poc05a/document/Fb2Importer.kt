package net.awkay.spanishreader.poc05a.document

import java.io.StringReader
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.ext.DefaultHandler2

/** FB2 text and structure via SAX. The XML source remains distinct from Reader blocks. */
object Fb2Importer {
    fun importBytes(bytes: ByteArray, name: String, limits: ImportLimits = ImportLimits()): ImportResult {
        if (bytes.size > limits.maxBytes) return failure("FB2_LIMIT", "FB2 exceeds its input limit")
        val decoded = when (val input = TextDecoder.decode(bytes, EncodingPolicy.STRICT)) {
            is DecodeResult.Success -> input.decoded
            is DecodeResult.Failure -> return ImportResult.Failure(input.error)
        }
        return importText(decoded.text, name, limits, decoded.encoding, decoded.hadBom)
    }

    fun importText(
        xml: String,
        name: String,
        limits: ImportLimits = ImportLimits(),
        encoding: EncodingKind = EncodingKind.UTF_8,
        hadBom: Boolean = false,
    ): ImportResult {
        if (xml.length > limits.maxChars || xml.contains('\u0000')) return failure("FB2_LIMIT", "Invalid FB2 size or text")
        // User input is already decoded and bounded here. Refuse declarations before any
        // parser/provider can expand them, including providers with limited SAX features.
        if ("<!DOCTYPE" in xml || "<!ENTITY" in xml) return failure("FB2_XML_DECLARATION", "FB2 DTD and entities are not supported")
        val handler = Collector(limits)
        try {
            val parser = SAXParserFactory.newInstance().apply { isNamespaceAware = true }.newSAXParser().xmlReader
            parser.contentHandler = handler
            parser.errorHandler = handler
            parser.entityResolver = handler
            parser.parse(InputSource(StringReader(xml)))
        } catch (_: Exception) {
            return failure("FB2_INVALID", "Malformed FB2 or XML limits exceeded")
        }
        if (!handler.isBook || handler.chapters.none { it.blocks.isNotEmpty() }) {
            return failure("FB2_EMPTY", "The FB2 document contains no readable text")
        }
        val fallback = name.substringBeforeLast('.').ifBlank { "Untitled" }
        val title = handler.title.ifBlank { fallback }
        return ImportResult.Success(DocumentAssembler.assemble(
            title, DocumentSource(name, SourceKind.FB2, "application/x-fictionbook+xml"),
            xml, encoding, hadBom, false, emptyList(),
            handler.chapters.map { ChapterDraft(it.title, it.blocks) },
            DocumentMetadata(authors = handler.authors.toList()),
            languageTag = handler.language,
            toc = handler.toc.map(Section::toc),
        ))
    }

    private fun failure(code: String, message: String) = ImportResult.Failure(ImportError(code, message))

    private class Draft(var title: String, val blocks: MutableList<BlockDraft> = mutableListOf())
    private class Section(val chapter: Int, val block: Int, val children: MutableList<Section> = mutableListOf()) {
        var title = "Section"
        fun toc(): TocDraft = TocDraft(title, chapter, block, children.map(Section::toc))
    }
    private data class Tag(val name: String, val opening: Int)
    private data class Cell(val tag: String, val type: BlockType, val level: Int?, val quote: Int) {
        val text = StringBuilder()
        val spans = mutableListOf<InlineSpan>()
        val inline = ArrayDeque<Tag>()
    }

    private class Collector(private val limits: ImportLimits) : DefaultHandler2() {
        var isBook = false
        var title = ""
        var language: String? = null
        val authors = mutableListOf<String>()
        val chapters = mutableListOf<Draft>()
        val toc = mutableListOf<Section>()
        private val path = ArrayDeque<String>()
        private val sections = ArrayDeque<Section>()
        private var chapter: Draft? = null
        private var cell: Cell? = null
        private var metadata = StringBuilder()
        private val author = mutableListOf<String>()
        private var elements = 0
        private var blocks = 0

        override fun resolveEntity(publicId: String?, systemId: String?): InputSource =
            throw SAXException("External resources are disabled")

        override fun fatalError(error: org.xml.sax.SAXParseException) { throw error }
        override fun error(error: org.xml.sax.SAXParseException) { throw error }

        override fun startElement(uri: String?, local: String, qName: String?, attributes: Attributes?) {
            if (++elements > 100_000 || path.size >= 96) throw SAXException("FB2 XML limits")
            if (path.isEmpty()) isBook = local == "FictionBook"
            path.addLast(local)
            if ("binary" in path) return
            if ("title-info" in path && local in MetaTags) metadata = StringBuilder()
            if ("body" !in path) return
            when (local) {
                "section" -> {
                    if (sections.isEmpty()) chapter = Draft("Chapter ${chapters.size + 1}").also(chapters::add)
                    val current = requireNotNull(chapter)
                    val parent = sections.lastOrNull()
                    val section = Section(chapters.lastIndex, current.blocks.size)
                    (parent?.children ?: toc).add(section)
                    sections.addLast(section)
                }
                "p", "v", "subtitle", "text-author" -> {
                    if (chapter == null) chapter = Draft("Chapter ${chapters.size + 1}").also(chapters::add)
                    val heading = "title" in path || local == "subtitle"
                    val quote = path.count { it == "cite" || it == "epigraph" }
                    cell = Cell(local, if (heading) BlockType.HEADING else if (quote > 0) BlockType.QUOTE else BlockType.PARAGRAPH,
                        if (heading) sections.size.coerceIn(1, 6) else null, quote)
                }
                "empty-line" -> chapter?.let { addBlock(it, BlockDraft(BlockType.THEMATIC_BREAK, "", sourceStartUtf16 = 0,
                    sourceEndUtf16 = 0, sourceRangeComplete = false)) }
                in Styles -> cell?.let { it.inline.addLast(Tag(local, it.text.length)) }
            }
        }

        override fun characters(chars: CharArray, start: Int, length: Int) {
            if ("binary" in path) return
            cell?.text?.append(chars, start, length)
            if (path.lastOrNull() in MetaTags && "title-info" in path) metadata.append(chars, start, length)
        }

        override fun endElement(uri: String?, local: String, qName: String?) {
            if ("binary" !in path) {
                if ("title-info" in path) {
                    val value = metadata.toString().trim()
                    when (local) {
                        "book-title" -> title = value
                        "lang" -> language = value.takeIf(String::isNotBlank)
                        "first-name", "middle-name", "last-name", "nickname" -> if (value.isNotBlank()) author.add(value)
                        "author" -> { if (author.isNotEmpty()) authors.add(author.joinToString(" ")); author.clear() }
                    }
                }
                val current = cell
                if (current != null) {
                    if (current.tag == local) finish(current)
                    else if (current.inline.lastOrNull()?.name == local) {
                        val tag = current.inline.removeLast()
                        if (tag.opening < current.text.length) current.spans.add(InlineSpan(
                            Styles.getValue(local), tag.opening, current.text.length, 0, 0, 0, 0,
                            sourceRangeComplete = false,
                            relativeSize = when (local) { "sub", "sup" -> .8f; else -> null },
                        ))
                    }
                }
                if (local == "section" && sections.isNotEmpty()) {
                    sections.removeLast()
                    if (sections.isEmpty()) chapter = null
                }
                if (local == "body") chapter = null
            }
            path.removeLast()
        }

        private fun finish(current: Cell) {
            cell = null
            val first = current.text.indexOfFirst { !it.isWhitespace() }
            if (first < 0) return
            val last = current.text.indexOfLast { !it.isWhitespace() } + 1
            val text = current.text.substring(first, last)
            val spans = current.spans.mapNotNull { span ->
                val from = span.blockStartUtf16.coerceIn(first, last) - first
                val to = span.blockEndUtf16.coerceIn(first, last) - first
                span.copy(blockStartUtf16 = from, blockEndUtf16 = to).takeIf { from < to }
            }
            val currentChapter = requireNotNull(chapter)
            if (current.type == BlockType.HEADING) {
                sections.lastOrNull()?.takeIf { it.title == "Section" }?.title = text
                if (currentChapter.title.startsWith("Chapter ") && current.level == 1) currentChapter.title = text
            }
            addBlock(currentChapter, BlockDraft(current.type, text, level = current.level, quoteDepth = current.quote,
                sourceStartUtf16 = 0, sourceEndUtf16 = 0, spans = spans, sourceRangeComplete = false))
        }

        private fun addBlock(draft: Draft, block: BlockDraft) {
            if (++blocks > limits.maxBlocks) throw SAXException("FB2 block limit")
            draft.blocks.add(block)
        }
    }

    private val MetaTags = setOf("book-title", "lang", "first-name", "middle-name", "last-name", "nickname", "author")
    private val Styles = mapOf(
        "emphasis" to InlineSpanType.EMPHASIS, "strong" to InlineSpanType.STRONG,
        "strikethrough" to InlineSpanType.STRIKE, "code" to InlineSpanType.CODE,
        "sub" to InlineSpanType.RELATIVE_SIZE, "sup" to InlineSpanType.RELATIVE_SIZE,
    )
}
