package net.awkay.spanishreader.poc05a.document

import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.ListBlock
import org.commonmark.node.ListItem
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.IncludeSourceSpans
import org.commonmark.parser.Parser

/**
 * CommonMark -> experimental Document Model adapter.
 *
 * Raw HTML is preserved as literal text with rawHtml=true and a warning; it is
 * never parsed as HTML or executed. Links with active-content schemes are kept
 * as original destinations but have safeDestination=null and a warning.
 */
object MarkdownImporter {
    fun importText(
        text: String,
        sourceName: String = "inline.md",
        title: String? = null,
        limits: ImportLimits = ImportLimits(),
    ): ImportResult {
        if (text.length > limits.maxChars) {
            return ImportResult.Failure(
                ImportError("TOO_LARGE", "Markdown is ${text.length} UTF-16 units; max is ${limits.maxChars}")
            )
        }
        val root = try {
            Parser.builder()
                .includeSourceSpans(IncludeSourceSpans.BLOCKS_AND_INLINES)
                .build()
                .parse(text)
        } catch (error: RuntimeException) {
            return ImportResult.Failure(ImportError("MARKDOWN_PARSE_FAILED", error.message ?: "Parser failed"))
        }
        val builder = Builder(text, limits)
        try {
            checkTree(root)
            if (text.contains('\u0000')) return ImportResult.Failure(ImportError("MARKDOWN_NUL", "NUL is not supported"))
            builder.renderRoot(root)
        } catch (error: LimitExceeded) {
            return ImportResult.Failure(ImportError("TOO_MANY_BLOCKS", error.message ?: "Too many blocks"))
        }
        return ImportResult.Success(
            DocumentAssembler.assemble(
                title = title?.takeIf { it.isNotBlank() } ?: builder.firstH1 ?: sourceName.substringBeforeLast('.')
                    .ifBlank { "Untitled" },
                source = DocumentSource(sourceName, SourceKind.MARKDOWN, "text/markdown"),
                sourceText = text,
                encoding = EncodingKind.UTF_8,
                hadBom = false,
                ambiguousEncoding = false,
                warnings = builder.warnings,
                chapters = builder.chapters(),
            )
        )
    }

    fun importBytes(
        bytes: ByteArray,
        sourceName: String = "import.md",
        title: String? = null,
        policy: EncodingPolicy = EncodingPolicy.STRICT,
        limits: ImportLimits = ImportLimits(),
    ): ImportResult {
        return when (val decoded = TextDecoder.decode(bytes, policy, limits.maxBytes)) {
            is DecodeResult.Failure -> ImportResult.Failure(decoded.error)
            is DecodeResult.Success -> {
                val value = decoded.decoded
                when (val result = importText(value.text, sourceName, title, limits)) {
                    is ImportResult.Failure -> result
                    is ImportResult.Success -> {
                        val doc = result.document
                        ImportResult.Success(
                            doc.copy(
                                encoding = value.encoding,
                                hadBom = value.hadBom,
                                ambiguousEncoding = value.ambiguous,
                                warnings = value.warnings + doc.warnings,
                            )
                        )
                    }
                }
            }
        }
    }

    private fun checkTree(root: Node) {
        var node = root.firstChild
        var depth = 1
        var count = 0
        while (node != null && node !== root) {
            if (++count > 100_000 || depth > 96) throw LimitExceeded("Markdown exceeds its structural limit")
            val child = node.firstChild
            if (child != null) {
                node = child
                depth++
            } else {
                while (node != null && node !== root && node.next == null) {
                    node = node.parent
                    depth--
                }
                node = node?.takeUnless { it === root }?.next
            }
        }
    }

    private class LimitExceeded(message: String) : RuntimeException(message)

    private class Builder(
        private val sourceText: String,
        private val limits: ImportLimits,
    ) {
        val warnings = mutableListOf<ImportWarning>()
        var firstH1: String? = null
            private set
        private val chapterDrafts = mutableListOf<ChapterDraft>()
        private var currentTitle = "Document"
        private var currentBlocks = mutableListOf<BlockDraft>()
        private var chapterStarted = false
        private var blockCount = 0

        fun chapters(): List<ChapterDraft> {
            flush()
            if (chapterDrafts.isEmpty()) {
                warnings += ImportWarning("EMPTY_DOCUMENT", "Markdown contains no blocks")
                chapterDrafts += ChapterDraft("Document", emptyList())
            }
            return chapterDrafts
        }

        fun renderRoot(root: Node) {
            var child = root.firstChild
            while (child != null) {
                renderBlock(child, list = null, quoteDepth = 0)
                child = child.next
            }
        }

        private fun renderBlock(node: Node, list: ListInfo?, quoteDepth: Int) {
            when (node) {
                is Heading -> renderHeading(node, list, quoteDepth)
                is Paragraph -> {
                    val inline = inline(node)
                    add(
                        type = when {
                            list != null -> BlockType.LIST_ITEM
                            quoteDepth > 0 -> BlockType.QUOTE
                            else -> BlockType.PARAGRAPH
                        },
                        text = inline.text,
                        source = sourceRange(node),
                        list = list,
                        quoteDepth = quoteDepth,
                        spans = inline.spans,
                    )
                }
                is BlockQuote -> {
                    var child = node.firstChild
                    while (child != null) {
                        renderBlock(child, list, quoteDepth + 1)
                        child = child.next
                    }
                }
                is BulletList -> renderList(node, list?.depth?.plus(1) ?: 1, quoteDepth)
                is OrderedList -> renderList(node, list?.depth?.plus(1) ?: 1, quoteDepth)
                is ListItem -> {
                    var child = node.firstChild
                    while (child != null) {
                        renderBlock(child, list, quoteDepth)
                        child = child.next
                    }
                }
                is FencedCodeBlock -> add(
                    BlockType.CODE_BLOCK, node.literal, sourceRange(node), list, quoteDepth
                )
                is IndentedCodeBlock -> add(
                    BlockType.CODE_BLOCK, node.literal, sourceRange(node), list, quoteDepth
                )
                is ThematicBreak -> add(
                    BlockType.THEMATIC_BREAK, "", sourceRange(node), list, quoteDepth
                )
                is HtmlBlock -> {
                    warnings += ImportWarning(
                        "RAW_HTML_PRESERVED",
                        "Raw HTML block is preserved as text and is not executed",
                        sourceRange(node)?.first,
                    )
                    add(BlockType.HTML_BLOCK, node.literal, sourceRange(node), list, quoteDepth, rawHtml = true)
                }
                else -> {
                    // Unknown block: preserve its inline/child text rather than
                    // dropping content silently.
                    warnings += ImportWarning(
                        "UNKNOWN_BLOCK",
                        "Unsupported block ${node.javaClass.simpleName} preserved as text",
                        sourceRange(node)?.first,
                    )
                    val inline = inline(node)
                    add(BlockType.PARAGRAPH, inline.text, sourceRange(node), list, quoteDepth, spans = inline.spans)
                }
            }
        }

        private fun renderHeading(node: Heading, list: ListInfo?, quoteDepth: Int) {
            val inline = inline(node)
            if (node.level == 1) {
                flush()
                currentTitle = inline.text.ifBlank { "Untitled" }
                currentBlocks = mutableListOf()
                chapterStarted = true
                if (firstH1 == null) firstH1 = currentTitle
            } else {
                ensureChapter()
            }
            add(
                type = BlockType.HEADING,
                text = inline.text,
                source = sourceRange(node),
                list = list,
                quoteDepth = quoteDepth,
                level = node.level,
                spans = inline.spans,
            )
        }

        private fun renderList(node: ListBlock, depth: Int, quoteDepth: Int) {
            ensureChapter()
            val ordered = node is OrderedList
            val marker = when (node) {
                is BulletList -> node.marker
                is OrderedList -> node.markerStartNumber?.toString() ?: node.markerDelimiter
                else -> null
            }
            var item = node.firstChild
            var number = (node as? OrderedList)?.markerStartNumber ?: 1
            while (item != null) {
                if (item is ListItem) {
                    var child = item.firstChild
                    while (child != null) {
                        if (child is ListBlock) {
                            renderList(child, depth + 1, quoteDepth)
                        } else {
                            renderBlock(
                                child,
                                ListInfo(ordered, marker, depth, number.takeIf { ordered }),
                                quoteDepth,
                            )
                        }
                        child = child.next
                    }
                }
                if (item is ListItem) number = (number + 1L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                item = item.next
            }
        }

        private fun inline(parent: Node): InlineResult {
            val out = StringBuilder()
            val spans = mutableListOf<InlineSpan>()
            appendInline(parent, out, spans)
            return InlineResult(out.toString(), spans)
        }

        private fun appendInline(parent: Node, out: StringBuilder, spans: MutableList<InlineSpan>) {
            var child = parent.firstChild
            while (child != null) {
                when (child) {
                    is Text -> out.append(child.literal)
                    is Code -> {
                        val start = out.length
                        out.append(child.literal)
                        addSpan(InlineSpanType.CODE, start, out.length, sourceRange(child), spans)
                    }
                    is Emphasis -> {
                        val start = out.length
                        appendInline(child, out, spans)
                        addSpan(InlineSpanType.EMPHASIS, start, out.length, sourceRange(child), spans)
                    }
                    is StrongEmphasis -> {
                        val start = out.length
                        appendInline(child, out, spans)
                        addSpan(InlineSpanType.STRONG, start, out.length, sourceRange(child), spans)
                    }
                    is Link -> {
                        val start = out.length
                        appendInline(child, out, spans)
                        val range = sourceRange(child)
                        val (safe, destination) = sanitizeLink(child.destination)
                        if (!safe) {
                            warnings += ImportWarning(
                                "UNSAFE_LINK",
                                "Active-content link blocked: ${child.destination}",
                                range?.first,
                            )
                        }
                        if (start < out.length) spans += InlineSpan(
                            type = InlineSpanType.LINK,
                            blockStartUtf16 = start,
                            blockEndUtf16 = out.length,
                            documentStartUtf16 = 0,
                            documentEndUtf16 = 0,
                            sourceStartUtf16 = range?.first ?: -1,
                            sourceEndUtf16 = range?.last?.plus(1) ?: -1,
                            destination = child.destination,
                            safeDestination = destination,
                            title = child.title,
                        )
                    }
                    is Image -> {
                        val start = out.length
                        appendInline(child, out, spans)
                        val range = sourceRange(child)
                        val (safe, destination) = sanitizeLink(child.destination)
                        if (!safe) {
                            warnings += ImportWarning(
                                "UNSAFE_LINK",
                                "Active-content image link blocked: ${child.destination}",
                                range?.first,
                            )
                        }
                        if (start < out.length) spans += InlineSpan(
                            type = InlineSpanType.IMAGE,
                            blockStartUtf16 = start,
                            blockEndUtf16 = out.length,
                            documentStartUtf16 = 0,
                            documentEndUtf16 = 0,
                            sourceStartUtf16 = range?.first ?: -1,
                            sourceEndUtf16 = range?.last?.plus(1) ?: -1,
                            destination = child.destination,
                            safeDestination = destination,
                            title = child.title,
                        )
                    }
                    is SoftLineBreak, is HardLineBreak -> out.append('\n')
                    is HtmlInline -> {
                        val start = out.length
                        out.append(child.literal)
                        val range = sourceRange(child)
                        warnings += ImportWarning(
                            "RAW_HTML_PRESERVED",
                            "Inline HTML is preserved as text and is not executed",
                            range?.first,
                        )
                        if (start < out.length) spans += InlineSpan(
                            type = InlineSpanType.HTML,
                            blockStartUtf16 = start,
                            blockEndUtf16 = out.length,
                            documentStartUtf16 = 0,
                            documentEndUtf16 = 0,
                            sourceStartUtf16 = range?.first ?: -1,
                            sourceEndUtf16 = range?.last?.plus(1) ?: -1,
                            rawHtml = true,
                        )
                    }
                    else -> {
                        // Inline node we don't know: preserve child text.
                        appendInline(child, out, spans)
                    }
                }
                child = child.next
            }
        }

        private fun addSpan(
            type: InlineSpanType,
            start: Int,
            end: Int,
            source: IntRange?,
            spans: MutableList<InlineSpan>,
        ) {
            if (start >= end) return
            spans += InlineSpan(
                type = type,
                blockStartUtf16 = start,
                blockEndUtf16 = end,
                documentStartUtf16 = 0,
                documentEndUtf16 = 0,
                sourceStartUtf16 = source?.first ?: -1,
                sourceEndUtf16 = source?.last?.plus(1) ?: -1,
            )
        }

        private fun add(
            type: BlockType,
            text: String,
            source: IntRange?,
            list: ListInfo?,
            quoteDepth: Int,
            level: Int? = null,
            spans: List<InlineSpan> = emptyList(),
            rawHtml: Boolean = false,
        ) {
            ensureChapter()
            blockCount += 1
            if (blockCount > limits.maxBlocks) throw LimitExceeded("More than ${limits.maxBlocks} blocks")
            currentBlocks += BlockDraft(
                type = type,
                text = text,
                level = level,
                list = list,
                quoteDepth = quoteDepth,
                sourceStartUtf16 = source?.first ?: -1,
                sourceEndUtf16 = source?.last?.plus(1) ?: -1,
                spans = spans,
                rawHtml = rawHtml,
            )
        }

        private fun ensureChapter() {
            if (!chapterStarted) {
                chapterStarted = true
                currentTitle = "Document"
            }
        }

        private fun flush() {
            if (!chapterStarted || currentBlocks.isEmpty()) return
            chapterDrafts += ChapterDraft(currentTitle, currentBlocks)
            currentBlocks = mutableListOf()
            chapterStarted = false
        }

        private fun sourceRange(node: Node): IntRange? {
            if (node.sourceSpans.isEmpty()) return null
            val start = node.sourceSpans.minOf { it.inputIndex }
            val end = node.sourceSpans.maxOf { it.inputIndex + it.length }
            return start until end
        }

        private fun sanitizeLink(destination: String?): Pair<Boolean, String?> {
            val value = destination?.trim()
            if (value.isNullOrEmpty()) return true to value
            val lower = value.lowercase()
            if (lower.startsWith("javascript:") ||
                lower.startsWith("data:") ||
                lower.startsWith("vbscript:") ||
                lower.startsWith("file:") ||
                lower.startsWith("intent:") ||
                lower.startsWith("content:") ||
                lower.startsWith("android:") ||
                lower.any { it.code < 0x20 && it != '\t' }
            ) {
                return false to null
            }
            return true to value
        }
    }

    private data class InlineResult(val text: String, val spans: List<InlineSpan>)
}
