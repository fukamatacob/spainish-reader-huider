package net.awkay.spanishreader.poc05b.epub

import net.awkay.spanishreader.poc05a.document.BlockDraft
import net.awkay.spanishreader.poc05a.document.BlockType
import net.awkay.spanishreader.poc05a.document.ChapterDraft
import net.awkay.spanishreader.poc05a.document.ImportWarning
import net.awkay.spanishreader.poc05a.document.InlineSpan
import net.awkay.spanishreader.poc05a.document.InlineSpanType
import net.awkay.spanishreader.poc05a.document.ListInfo
import java.util.Collections
import java.util.IdentityHashMap
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser

internal data class ParsedChapter(
    val draft: ChapterDraft,
    val anchors: Map<String, Int>,
    val firstHeading: String?,
)

internal class EpubLimitException(val code: String, message: String) : RuntimeException(message)

/**
 * Document-wide budget. Block separators are charged as they will be inserted
 * by DocumentAssembler, so separate chapters cannot multiply the limit.
 */
internal class EpubBudget(
    private val maxBlocks: Int,
    private val maxContentChars: Int,
) {
    var blocks: Int = 0
        private set
    var contentChars: Int = 0
        private set
    private var hasContent: Boolean = false

    fun addBlock(textLength: Int) {
        blocks += 1
        if (blocks > maxBlocks) {
            throw EpubLimitException("TOO_MANY_BLOCKS", "More than $maxBlocks blocks in the document")
        }
        if (hasContent) contentChars += 2
        contentChars += textLength
        if (textLength > 0) hasContent = true
        if (contentChars > maxContentChars) {
            throw EpubLimitException(
                "TOO_LARGE",
                "Reader text exceeds $maxContentChars UTF-16 units in the document",
            )
        }
    }
}

/**
 * XHTML -> Document Model adapter. jsoup is used only as a tree parser: no
 * scripts, event handlers or external resources are executed or fetched.
 *
 * Source offsets are exact jsoup character positions inside the decoded XHTML
 * resource (plus the resource base in Document.sourceText). Block/document
 * offsets index normalized reader text, so they are deliberately not presented
 * as XHTML positions.
 */
internal class XhtmlChapterParser(
    private val xhtml: String,
    private val sourceBase: Int,
    private val resourcePath: String,
    private val entryNames: Set<String>,
    private val budget: EpubBudget,
    private val warnings: MutableList<ImportWarning>,
) {
    private val drafts = mutableListOf<BlockDraft>()
    private val anchors = mutableMapOf<String, Int>()
    private val pendingAnchors = linkedSetOf<String>()
    private val warned = mutableSetOf<String>()
    private val registeredElements: MutableSet<Element> =
        Collections.newSetFromMap(IdentityHashMap<Element, Boolean>())
    private val seenAnchorIds = mutableSetOf<String>()
    private var chapterLanguage: String? = null
    private var firstHeading: String? = null

    fun parse(): ParsedChapter {
        val document = Jsoup.parse(xhtml, "", Parser.htmlParser().setTrackPosition(true))
        requireBoundedMarkup(document)
        val body = document.body()
        chapterLanguage = languageOf(body) ?: languageOf(document.selectFirst("html"))
        processContainer(body, quoteDepth = 0, listInfo = null, contextLanguage = null)
        if (pendingAnchors.isNotEmpty()) {
            warnings += ImportWarning(
                "ANCHOR_WITHOUT_BLOCK",
                "Anchor targets have no following block: ${pendingAnchors.joinToString()}",
            )
        }
        if (drafts.isEmpty()) {
            warnings += ImportWarning("EMPTY_CHAPTER", "XHTML contains no readable blocks")
        }
        return ParsedChapter(
            draft = ChapterDraft(title = firstHeading ?: "", blocks = drafts, languageTag = chapterLanguage),
            anchors = anchors.toMap(),
            firstHeading = firstHeading,
        )
    }

    private fun processContainer(
        container: Element,
        quoteDepth: Int,
        listInfo: ListInfo?,
        contextLanguage: String?,
    ) {
        registerAnchor(container)
        val run = mutableListOf<Node>()
        fun flush() {
            if (run.isEmpty()) return
            val nodes = run.toList()
            run.clear()
            buildInlineRun(nodes, quoteDepth, listInfo, contextLanguage)
        }

        var child = container.firstChild()
        while (child != null) {
            val next = child.nextSibling()
            when (child) {
                is TextNode -> run.add(child)
                is Element -> {
                    val tag = child.normalName()
                    when {
                        tag in DROP_TAGS -> {
                            flush()
                            dropElement(child)
                        }
                        tag in BLOCK_TAGS || child.isBlock() && tag !in INLINE_ONLY_TAGS -> {
                            flush()
                            processBlock(child, quoteDepth, listInfo, contextLanguage)
                        }
                        else -> run.add(child)
                    }
                }
                else -> Unit
            }
            child = next
        }
        flush()
    }

    private fun processBlock(
        element: Element,
        quoteDepth: Int,
        listInfo: ListInfo?,
        contextLanguage: String?,
    ) {
        warnEventHandlers(element)
        registerAnchor(element)
        when (element.normalName()) {
            "p" -> buildInlineBlock(element, blockType(listInfo, quoteDepth), null, listInfo, quoteDepth)
            "h1", "h2", "h3", "h4", "h5", "h6" -> {
                val level = element.normalName().substring(1).toIntOrNull() ?: 1
                val added = buildInlineBlock(element, BlockType.HEADING, level, listInfo, quoteDepth)
                if (added && firstHeading == null) firstHeading = drafts.last().text
            }
            "pre" -> buildCodeBlock(element, listInfo, quoteDepth)
            "hr" -> addBlock(
                BlockDraft(
                    type = BlockType.THEMATIC_BREAK,
                    text = "",
                    quoteDepth = quoteDepth,
                    sourceStartUtf16 = startOf(element),
                    sourceEndUtf16 = endOf(element),
                    languageTag = blockLanguage(element),
                    sourceRangeComplete = isComplete(element),
                )
            )
            "ul", "ol" -> processList(element, listInfo?.depth?.plus(1) ?: 1, quoteDepth)
            "li" -> processListItem(element, listInfo ?: ListInfo(false, "•", 1), quoteDepth)
            "blockquote" -> processContainer(
                element,
                quoteDepth + 1,
                listInfo = null,
                contextLanguage = blockLanguage(element) ?: contextLanguage,
            )
            "table" -> processTable(element, quoteDepth, contextLanguage)
            "dl" -> processDefinitionList(element, quoteDepth, contextLanguage)
            "figure" -> processContainer(
                element,
                quoteDepth,
                listInfo,
                contextLanguage = blockLanguage(element) ?: contextLanguage,
            )
            "figcaption" -> buildInlineBlock(element, BlockType.PARAGRAPH, null, listInfo, quoteDepth)
            "div", "section", "article", "main", "header", "footer", "aside", "nav",
            "address", "fieldset" -> processContainer(
                element,
                quoteDepth,
                listInfo,
                contextLanguage = blockLanguage(element) ?: contextLanguage,
            )
            else -> {
                if (element.isBlock()) {
                    warnOnce("UNKNOWN_BLOCK", "Unsupported block <${element.normalName()}> preserved as text")
                    processContainer(
                        element,
                        quoteDepth,
                        listInfo,
                        contextLanguage = blockLanguage(element) ?: contextLanguage,
                    )
                } else {
                    val builder = newInlineBuilder(element)
                    appendInlineElement(element, builder)
                    val result = builder.finish()
                    if (result.text.isNotBlank()) {
                        addBlock(
                            BlockDraft(
                                type = blockType(listInfo, quoteDepth),
                                text = result.text,
                                list = listInfo,
                                quoteDepth = quoteDepth,
                                sourceStartUtf16 = startOf(element),
                                sourceEndUtf16 = endOf(element),
                                spans = result.spans,
                                languageTag = blockLanguage(element),
                                sourceRangeComplete = isComplete(element),
                            )
                        )
                    }
                }
            }
        }
    }

    private fun processList(element: Element, depth: Int, quoteDepth: Int) {
        registerAnchor(element)
        val ordered = element.normalName() == "ol"
        val start = element.attr("start").toIntOrNull() ?: 1
        var index = 0
        for (child in element.children()) {
            if (child.normalName() != "li") continue
            val number = start + index
            val info = ListInfo(
                ordered = ordered,
                marker = if (ordered) "$number." else "•",
                depth = depth,
                startNumber = if (ordered) number else null,
            )
            processListItem(child, info, quoteDepth)
            index += 1
        }
    }

    private fun processListItem(item: Element, listInfo: ListInfo, quoteDepth: Int) {
        registerAnchor(item)
        val run = mutableListOf<Node>()
        fun flush() {
            if (run.isEmpty()) return
            val nodes = run.toList()
            run.clear()
            buildInlineRun(
                nodes,
                quoteDepth,
                listInfo,
                blockLanguage(item),
                fallbackStart = startOf(item),
                fallbackEnd = endOf(item),
            )
        }

        var child = item.firstChild()
        while (child != null) {
            val next = child.nextSibling()
            when (child) {
                is TextNode -> run.add(child)
                is Element -> {
                    val tag = child.normalName()
                    when {
                        tag in DROP_TAGS -> {
                            flush()
                            dropElement(child)
                        }
                        tag == "ul" || tag == "ol" -> {
                            flush()
                            processList(child, listInfo.depth + 1, quoteDepth)
                        }
                        tag == "blockquote" -> {
                            flush()
                            processBlock(child, quoteDepth, listInfo = null, contextLanguage = blockLanguage(child))
                        }
                        tag == "p" -> {
                            flush()
                            buildInlineBlock(child, BlockType.LIST_ITEM, null, listInfo, quoteDepth)
                        }
                        child.isBlock() -> {
                            flush()
                            processContainer(
                                child,
                                quoteDepth,
                                listInfo,
                                contextLanguage = blockLanguage(child) ?: blockLanguage(item),
                            )
                        }
                        else -> run.add(child)
                    }
                }
                else -> Unit
            }
            child = next
        }
        flush()
    }

    private fun buildInlineBlock(
        element: Element,
        type: BlockType,
        level: Int?,
        listInfo: ListInfo?,
        quoteDepth: Int,
    ): Boolean {
        registerAnchor(element)
        val builder = newInlineBuilder(element)
        appendInlineChildren(element, builder)
        val result = builder.finish()
        if (result.text.isBlank()) return false
        addBlock(
            BlockDraft(
                type = type,
                text = result.text,
                level = level,
                list = listInfo,
                quoteDepth = quoteDepth,
                sourceStartUtf16 = startOf(element),
                sourceEndUtf16 = endOf(element),
                spans = result.spans,
                languageTag = blockLanguage(element),
                sourceRangeComplete = isComplete(element),
            )
        )
        return true
    }

    private fun buildCodeBlock(element: Element, listInfo: ListInfo?, quoteDepth: Int) {
        registerAnchorsIn(element)
        val text = element.wholeText().trim('\n', '\r')
        if (text.isEmpty()) return
        addBlock(
            BlockDraft(
                type = BlockType.CODE_BLOCK,
                text = text,
                list = listInfo,
                quoteDepth = quoteDepth,
                sourceStartUtf16 = startOf(element),
                sourceEndUtf16 = endOf(element),
                languageTag = blockLanguage(element),
                sourceRangeComplete = isComplete(element),
            )
        )
    }

    private fun processTable(element: Element, quoteDepth: Int, contextLanguage: String?) {
        warnOnce("TABLE_FLATTENED", "Table cells are flattened into one paragraph per row")
        registerAnchor(element)
        for (group in element.children()) {
            if (group.normalName() in setOf("thead", "tbody", "tfoot")) registerAnchor(group)
        }
        val caption = element.children().firstOrNull { it.normalName() == "caption" }
        if (caption != null) {
            buildInlineBlock(caption, BlockType.PARAGRAPH, null, null, quoteDepth)
        }
        val rows = element.select("tr")
        if (rows.isEmpty()) {
            buildInlineBlock(element, BlockType.PARAGRAPH, null, null, quoteDepth)
            return
        }
        for (row in rows) {
            registerAnchorsIn(row)
            val cells = row.children().filter { it.normalName() == "td" || it.normalName() == "th" }
            val text = cells.joinToString(" | ") { it.text().trim() }.trim()
            if (text.isEmpty()) continue
            addBlock(
                BlockDraft(
                    type = BlockType.PARAGRAPH,
                    text = text,
                    quoteDepth = quoteDepth,
                    sourceStartUtf16 = startOf(row),
                    sourceEndUtf16 = endOf(row),
                    languageTag = blockLanguage(row) ?: contextLanguage,
                    sourceRangeComplete = isComplete(row),
                )
            )
        }
    }

    private fun processDefinitionList(element: Element, quoteDepth: Int, contextLanguage: String?) {
        for (child in element.children()) {
            if (child.normalName() != "dt" && child.normalName() != "dd") continue
            buildInlineBlock(
                child,
                BlockType.PARAGRAPH,
                null,
                null,
                quoteDepth,
            )
        }
    }

    private fun buildInlineRun(
        nodes: List<Node>,
        quoteDepth: Int,
        listInfo: ListInfo?,
        contextLanguage: String?,
        fallbackStart: Int = -1,
        fallbackEnd: Int = -1,
    ) {
        if (nodes.isEmpty()) return
        val builder = newInlineBuilder(null)
        for (node in nodes) {
            when (node) {
                is TextNode -> builder.appendText(node.wholeText)
                is Element -> appendInlineElement(node, builder)
            }
        }
        val result = builder.finish()
        if (result.text.isBlank()) return
        val starts = nodes.mapNotNull { node ->
            node.sourceRange().takeIf { it.isTracked }?.startPos()
        }
        val ends = nodes.mapNotNull { node ->
            if (node is Element) {
                val range = node.endSourceRange()
                when {
                    range.isTracked && !range.isImplicit() -> range.endPos()
                    node.sourceRange().isTracked -> node.sourceRange().endPos()
                    else -> null
                }
            } else {
                node.sourceRange().takeIf { it.isTracked }?.endPos()
            }
        }
        val start = starts.minOrNull()?.let { sourceBase + it } ?: fallbackStart
        val end = ends.maxOrNull()?.let { sourceBase + it } ?: fallbackEnd
        addBlock(
            BlockDraft(
                type = blockType(listInfo, quoteDepth),
                text = result.text,
                list = listInfo,
                quoteDepth = quoteDepth,
                sourceStartUtf16 = start,
                sourceEndUtf16 = end,
                spans = result.spans,
                languageTag = contextLanguage,
                sourceRangeComplete = start >= 0 && end >= 0 && nodes.all { isComplete(it) },
            )
        )
    }

    private fun blockType(listInfo: ListInfo?, quoteDepth: Int): BlockType = when {
        listInfo != null -> BlockType.LIST_ITEM
        quoteDepth > 0 -> BlockType.QUOTE
        else -> BlockType.PARAGRAPH
    }

    private fun addBlock(draft: BlockDraft) {
        budget.addBlock(draft.text.length)
        drafts.add(draft)
        val ids = pendingAnchors.toList()
        pendingAnchors.clear()
        for (id in ids) {
            anchors.putIfAbsent(id, drafts.lastIndex)
        }
    }

    private fun newInlineBuilder(boundary: Element?): InlineBuilder =
        InlineBuilder(sourceBase, resourcePath, entryNames, boundary, ::warnOnce)

    private fun appendInlineChildren(parent: Element, builder: InlineBuilder) {
        var child = parent.firstChild()
        while (child != null) {
            when (child) {
                is TextNode -> builder.appendText(child.wholeText)
                is Element -> appendInlineElement(child, builder)
            }
            child = child.nextSibling()
        }
    }

    private fun appendInlineElement(element: Element, builder: InlineBuilder) {
        warnEventHandlers(element)
        registerAnchor(element)
        when (val tag = element.normalName()) {
            "br" -> builder.lineBreak()
            "img" -> appendImage(element, builder)
            "a" -> {
                registerAnchor(element)
                val href = element.attr("href").trim()
                val destination = href.takeIf { it.isNotEmpty() }
                val safe = safeDestination(href, forImage = false)
                val frame = builder.openSpan(
                    type = InlineSpanType.LINK,
                    element = element,
                    destination = destination,
                    safeDestination = safe,
                    title = element.attr("title").trim().ifBlank { null },
                    languageTag = languageOf(element),
                )
                appendInlineChildren(element, builder)
                builder.closeSpan(frame)
            }
            "em", "i" -> appendFormatted(element, builder, InlineSpanType.EMPHASIS)
            "strong", "b" -> appendFormatted(element, builder, InlineSpanType.STRONG)
            "u", "ins" -> appendFormatted(element, builder, InlineSpanType.UNDERLINE)
            "s", "del" -> appendFormatted(element, builder, InlineSpanType.STRIKE)
            "small", "big", "sup", "sub" -> appendFormatted(element, builder, InlineSpanType.RELATIVE_SIZE)
            "code", "kbd", "samp" -> appendFormatted(element, builder, InlineSpanType.CODE)
            "span" -> {
                registerAnchor(element)
                val language = languageOf(element)
                if (language == null) {
                    appendInlineChildren(element, builder)
                } else {
                    val frame = builder.openSpan(
                        type = InlineSpanType.LANGUAGE,
                        element = element,
                        languageTag = language,
                    )
                    appendInlineChildren(element, builder)
                    builder.closeSpan(frame)
                }
            }
            in DROP_TAGS -> dropElement(element)
            "mark", "q", "cite",
            "abbr", "dfn", "bdi", "bdo", "ruby", "rt", "rp", "wbr", "time",
            "data", "var" -> {
                val language = languageOf(element)
                if (language == null) {
                    appendInlineChildren(element, builder)
                } else {
                    val frame = builder.openSpan(
                        type = InlineSpanType.LANGUAGE,
                        element = element,
                        languageTag = language,
                    )
                    appendInlineChildren(element, builder)
                    builder.closeSpan(frame)
                }
            }
            "script", "style", "noscript", "template", "iframe", "object", "embed",
            "form", "input", "button", "select", "textarea", "video", "audio",
            "source", "track", "canvas" -> dropElement(element)
            else -> {
                if (element.isBlock()) {
                    // A block nested inside an inline context: preserve its text
                    // rather than silently dropping it.
                    warnOnce("INLINE_BLOCK", "Block <$tag> inside inline content preserved as text")
                    appendInlineChildren(element, builder)
                } else {
                    warnOnce("UNKNOWN_INLINE", "Unsupported inline <$tag> preserved as text")
                    appendInlineChildren(element, builder)
                }
            }
        }
    }

    private fun appendFormatted(element: Element, builder: InlineBuilder, type: InlineSpanType) {
        registerAnchor(element)
        val frame = builder.openSpan(
            type = type,
            element = element,
            languageTag = languageOf(element),
        )
        appendInlineChildren(element, builder)
        builder.closeSpan(frame, relativeSize = when (element.normalName()) {
            "big" -> 1.2f
            "small", "sup", "sub" -> .8f
            else -> null
        })
    }

    private fun appendImage(element: Element, builder: InlineBuilder) {
        registerAnchor(element)
        val src = element.attr("src").trim()
        val alt = element.attr("alt").trim()
        val destination = src.takeIf { it.isNotEmpty() }
        val safe = safeDestination(src, forImage = true)
        if (alt.isEmpty()) {
            warnOnce("IMAGE_WITHOUT_ALT", "Image has no alt text; image span omitted")
            return
        }
        val start = builder.textLength()
        builder.appendText(alt)
        val end = builder.textLength()
        if (end <= start) return
        builder.addSpan(
            InlineSpan(
                type = InlineSpanType.IMAGE,
                blockStartUtf16 = start,
                blockEndUtf16 = end,
                documentStartUtf16 = 0,
                documentEndUtf16 = 0,
                sourceStartUtf16 = startOf(element),
                sourceEndUtf16 = endOf(element),
                destination = destination,
                safeDestination = safe,
                title = element.attr("title").trim().ifBlank { null },
                languageTag = languageOf(element) ?: builder.currentLanguage(),
                sourceRangeComplete = isComplete(element, builder.boundary()),
            )
        )
    }

    private fun safeDestination(href: String, forImage: Boolean): String? {
        if (href.isBlank()) return null
        return when (EpubHref.kind(href)) {
            EpubHref.Kind.UNSAFE -> {
                warnOnce(
                    if (forImage) "UNSAFE_IMAGE" else "UNSAFE_LINK",
                    "Active-content destination blocked: $href",
                )
                null
            }
            EpubHref.Kind.EXTERNAL -> {
                if (forImage) {
                    warnOnce("EXTERNAL_IMAGE_BLOCKED", "External image is not fetched: $href")
                    null
                } else {
                    href
                }
            }
            EpubHref.Kind.INTERNAL -> {
                val resolved = EpubHref.resolve(resourcePath, href)
                if (resolved == null) {
                    warnOnce("UNSAFE_LINK", "Path traversal link blocked: $href")
                    null
                } else if (!entryNames.contains(resolved.path)) {
                    warnOnce("LINK_TARGET_MISSING", "Linked resource is missing: ${resolved.path}")
                    null
                } else {
                    resolved.path + (resolved.fragment?.let { "#$it" } ?: "")
                }
            }
        }
    }

    private fun registerAnchorsIn(element: Element) {
        for (candidate in element.getAllElements()) {
            registerAnchor(candidate)
        }
    }

    private fun registerAnchor(element: Element) {
        if (!registeredElements.add(element)) return
        val id = element.id().trim().ifBlank { element.attr("name").trim() }
        if (id.isEmpty()) return
        if (!seenAnchorIds.add(id)) {
            warnOnce("DUPLICATE_ANCHOR", "Duplicate DOM anchor id is ambiguous: $id")
        }
        pendingAnchors.add(id)
    }

    private fun dropElement(element: Element) {
        val tag = element.normalName()
        val code = when (tag) {
            "script" -> "SCRIPT_DROPPED"
            "style" -> "STYLE_DROPPED"
            else -> "UNSAFE_ELEMENT_DROPPED"
        }
        warnOnce(code, "Unsafe or unsupported <$tag> element was dropped and not executed")
    }

    private fun warnEventHandlers(element: Element) {
        if (element.attributes().any { it.key.startsWith("on", ignoreCase = true) }) {
            warnOnce(
                "EVENT_HANDLER_DROPPED",
                "Event handler attributes on <${element.normalName()}> are ignored",
            )
        }
    }

    private fun languageOf(element: Element?): String? {
        if (element == null) return null
        val xmlLang = element.attr("xml:lang").trim()
        if (xmlLang.isNotEmpty()) return xmlLang
        return element.attr("lang").trim().ifBlank { null }
    }

    private fun blockLanguage(element: Element): String? {
        languageOf(element)?.let { return it }
        var parent = element.parent()
        while (parent != null && parent.normalName() != "body" && parent.normalName() != "html") {
            val language = languageOf(parent)
            if (language != null) {
                // Stop at the nearest explicit declaration. If it repeats the
                // chapter language, child blocks inherit that chapter value
                // instead of continuing outward to a different language.
                return language.takeIf { it != chapterLanguage }
            }
            parent = parent.parent()
        }
        return null
    }

    private fun startOf(node: Node): Int {
        val range = node.sourceRange()
        return if (range.isTracked) sourceBase + range.startPos() else -1
    }

    private fun endOf(node: Element): Int {
        val end = node.endSourceRange()
        if (end.isTracked && !end.isImplicit()) return sourceBase + end.endPos()
        val start = node.sourceRange()
        return if (start.isTracked) sourceBase + start.endPos() else -1
    }

    private fun isComplete(node: Node, boundary: Element? = null): Boolean {
        if (!node.sourceRange().isTracked) return false
        if (node !is Element) return true
        val end = node.endSourceRange()
        if (!end.isTracked || end.isImplicit()) return false
        val parent = node.parent()
        if (parent is Element) {
            val parentStart = startOf(parent)
            val parentEnd = endOf(parent)
            if (parentStart >= 0 && parentEnd >= 0 &&
                (startOf(node) < parentStart || endOf(node) > parentEnd)
            ) {
                // jsoup can restore a malformed element across sibling/block
                // boundaries; both ranges look tracked but the span is not a
                // single exact source element.
                return false
            }
        }
        if (boundary != null) {
            val boundaryStart = startOf(boundary)
            val boundaryEnd = endOf(boundary)
            if (boundaryStart >= 0 && boundaryEnd >= 0 &&
                (startOf(node) < boundaryStart || endOf(node) > boundaryEnd)
            ) {
                return false
            }
        }
        return true
    }

    private fun warnOnce(code: String, message: String) {
        if (warned.add("$code|$message")) {
            warnings += ImportWarning(code, message)
        }
    }

    private data class InlineResult(val text: String, val spans: List<InlineSpan>)

    private data class SpanFrame(
        val type: InlineSpanType,
        val start: Int,
        val element: Element,
        val destination: String?,
        val safeDestination: String?,
        val title: String?,
        val languageTag: String?,
        val previousLanguage: String?,
    )

    private inner class InlineBuilder(
        private val base: Int,
        private val path: String,
        private val entries: Set<String>,
        private val boundary: Element?,
        private val warn: (String, String) -> Unit,
    ) {
        private val out = StringBuilder()
        private val spans = mutableListOf<InlineSpan>()
        private var pendingSpace = false
        private var activeLanguage: String? = null

        fun textLength(): Int = out.length

        fun currentLanguage(): String? = activeLanguage

        fun boundary(): Element? = boundary

        fun appendText(text: String) {
            for (char in text) {
                if (char == ' ' || char == '\t' || char == '\n' || char == '\r' || char == '\u000C') {
                    if (out.isNotEmpty()) pendingSpace = true
                } else {
                    flushSpace()
                    out.append(char)
                }
            }
        }

        fun lineBreak() {
            trimTrailingSpaces()
            pendingSpace = false
            if (out.isNotEmpty()) out.append('\n')
        }

        fun openSpan(
            type: InlineSpanType,
            element: Element,
            destination: String? = null,
            safeDestination: String? = null,
            title: String? = null,
            languageTag: String? = null,
        ): SpanFrame {
            flushSpace()
            val previousLanguage = activeLanguage
            val effectiveLanguage = languageTag ?: previousLanguage
            activeLanguage = effectiveLanguage
            return SpanFrame(
                type = type,
                start = out.length,
                element = element,
                destination = destination,
                safeDestination = safeDestination,
                title = title,
                languageTag = effectiveLanguage,
                previousLanguage = previousLanguage,
            )
        }

        fun closeSpan(frame: SpanFrame, relativeSize: Float? = null) {
            activeLanguage = frame.previousLanguage
            val end = out.length
            if (end <= frame.start) return
            addSpan(
                InlineSpan(
                    type = frame.type,
                    blockStartUtf16 = frame.start,
                    blockEndUtf16 = end,
                    documentStartUtf16 = 0,
                    documentEndUtf16 = 0,
                    sourceStartUtf16 = startOf(frame.element),
                    sourceEndUtf16 = endOf(frame.element),
                    destination = frame.destination,
                    safeDestination = frame.safeDestination,
                    title = frame.title,
                    languageTag = frame.languageTag,
                    sourceRangeComplete = isComplete(frame.element, boundary),
                    relativeSize = relativeSize,
                )
            )
        }

        fun addSpan(span: InlineSpan) {
            if (span.blockEndUtf16 > span.blockStartUtf16) spans.add(span)
        }

        fun finish(): InlineResult {
            trimTrailingSpaces()
            val text = out.toString()
            val clamped = spans.mapNotNull { span ->
                val start = span.blockStartUtf16.coerceAtMost(text.length)
                val end = span.blockEndUtf16.coerceAtMost(text.length)
                if (end <= start) null else span.copy(blockStartUtf16 = start, blockEndUtf16 = end)
            }
            return InlineResult(text, clamped)
        }

        private fun flushSpace() {
            if (!pendingSpace) return
            pendingSpace = false
            if (out.isNotEmpty() && out.last() != '\n') out.append(' ')
        }

        private fun trimTrailingSpaces() {
            while (out.isNotEmpty() && (out.last() == ' ' || out.last() == '\n')) {
                out.deleteCharAt(out.lastIndex)
            }
        }
    }

    private companion object {
        val DROP_TAGS = setOf(
            "script", "style", "noscript", "template", "iframe", "object", "embed",
            "form", "input", "button", "select", "textarea", "video", "audio",
            "source", "track", "canvas", "svg", "math",
        )
        val BLOCK_TAGS = setOf(
            "p", "h1", "h2", "h3", "h4", "h5", "h6", "ul", "ol", "li", "blockquote",
            "pre", "hr", "table", "thead", "tbody", "tfoot", "tr", "td", "th",
            "div", "section", "article", "main", "header", "footer", "aside", "nav",
            "figure", "figcaption", "dl", "dt", "dd", "address", "fieldset",
        )
        val INLINE_ONLY_TAGS = setOf(
            "a", "em", "i", "strong", "b", "code", "kbd", "samp", "span", "img", "br",
            "mark", "q", "cite",
            "abbr", "dfn", "bdi", "bdo", "ruby", "rt", "rp", "wbr", "time", "data", "var",
        )
    }
}
