package net.awkay.spanishreader.poc05a.document

import org.json.JSONArray
import org.json.JSONObject

/**
 * Versioned, structural payload for the existing repository. The database stores
 * block text in its existing rows. Drafts may embed that same text for reopening.
 */
object RichDocumentPayload {
    fun encode(document: Document, includeText: Boolean = false): String = JSONObject().apply {
        put("version", 1)
        put("kind", document.sourceKind.name)
        put("mime", document.source.mimeType)
        put("lang", document.languageTag)
        put("authors", JSONArray(document.metadata.authors))
        put("publisher", document.metadata.publisher)
        put("date", document.metadata.publicationDate)
        put("description", document.metadata.description)
        put("identifiers", JSONArray(document.metadata.identifiers))
        put("toc", entries(document.toc))
        put("chapters", JSONArray(document.chapters.map { chapter ->
            JSONObject().apply {
                put("id", chapter.id)
                put("title", chapter.title)
                put("start", chapter.contentStartUtf16)
                put("end", chapter.contentEndUtf16)
                put("lang", chapter.languageTag)
                put("locator", chapter.sourceLocator)
                put("blocks", JSONArray(chapter.blocks.map { block ->
                    JSONObject().apply {
                        put("id", block.id)
                        put("type", block.type.name)
                        put("start", block.documentStartUtf16)
                        put("end", block.documentEndUtf16)
                        put("sourceStart", block.sourceStartUtf16)
                        put("sourceEnd", block.sourceEndUtf16)
                        put("sourceComplete", block.sourceRangeComplete)
                        put("lang", block.languageTag)
                        put("html", block.rawHtml)
                        put("level", block.level)
                        put("quote", block.quoteDepth)
                        if (includeText) put("text", block.text)
                        block.list?.let { list ->
                            put("list", JSONObject().apply {
                                put("ordered", list.ordered)
                                put("marker", list.marker)
                                put("depth", list.depth)
                                put("number", list.startNumber)
                            })
                        }
                        put("spans", JSONArray(block.inlineSpans.map { span ->
                            validateSpan(block.text, span.blockStartUtf16, span.blockEndUtf16)
                            JSONObject().apply {
                                put("kind", span.type.name)
                                put("from", span.blockStartUtf16)
                                put("to", span.blockEndUtf16)
                                put("sourceStart", span.sourceStartUtf16)
                                put("sourceEnd", span.sourceEndUtf16)
                                put("complete", span.sourceRangeComplete)
                                put("lang", span.languageTag)
                                put("size", span.relativeSize?.toDouble())
                                put("href", span.destination)
                                put("safeHref", span.safeDestination)
                                put("title", span.title)
                                put("html", span.rawHtml)
                            }
                        }))
                    }
                }))
            }
        }))
    }.toString()

    fun decode(encoded: String, document: Document, textByBlock: Map<String, String>? = null): Document {
        val root = JSONObject(encoded)
        require(root.getInt("version") == 1)
        val content = StringBuilder()
        val seen = hashSetOf<String>()
        val chapters = root.getJSONArray("chapters").objects().mapIndexed { chapterIndex, chapter ->
            val blocks = chapter.getJSONArray("blocks").objects().mapIndexed { index, block ->
                val id = block.getString("id")
                require(seen.add(id))
                val text = if (textByBlock == null) block.getString("text") else textByBlock.getValue(id)
                val start = block.getInt("start")
                val end = block.getInt("end")
                require(start >= content.length && start - content.length <= 2 && end == start + text.length)
                repeat(start - content.length) { content.append('\n') }
                content.append(text)
                Block(
                    id, chapterIndex, index, BlockType.valueOf(block.getString("type")), text,
                    block.intOrNull("level"),
                    block.optJSONObject("list")?.let {
                        ListInfo(it.getBoolean("ordered"), it.stringOrNull("marker"), it.getInt("depth"), it.intOrNull("number"))
                    },
                    block.getInt("quote"), block.getInt("sourceStart"), block.getInt("sourceEnd"), start, end,
                    block.getJSONArray("spans").objects().map { span ->
                        val from = span.getInt("from")
                        val to = span.getInt("to")
                        validateSpan(text, from, to)
                        val size = span.takeIf { it.has("size") }?.getDouble("size")?.toFloat()
                        require(size == null || size in .6f..1.6f)
                        InlineSpan(
                            InlineSpanType.valueOf(span.getString("kind")), from, to, start + from, start + to,
                            span.getInt("sourceStart"), span.getInt("sourceEnd"),
                            span.stringOrNull("href"), span.stringOrNull("safeHref"), span.stringOrNull("title"),
                            span.optBoolean("html"), span.stringOrNull("lang"), span.getBoolean("complete"), size,
                        )
                    },
                    block.optBoolean("html"), block.stringOrNull("lang"), block.getBoolean("sourceComplete"),
                )
            }
            Chapter(chapter.getString("id"), chapterIndex, chapter.getString("title"), blocks,
                chapter.getInt("start"), chapter.getInt("end"), chapter.stringOrNull("lang"),
                chapter.stringOrNull("locator"))
        }
        require(textByBlock == null || seen == textByBlock.keys)
        val toc = readEntries(root.getJSONArray("toc"), 0)
        return document.copy(
            source = document.source.copy(kind = SourceKind.valueOf(root.getString("kind")), mimeType = root.stringOrNull("mime")),
            content = content.toString(),
            chapters = chapters,
            metadata = DocumentMetadata(
                root.getJSONArray("authors").strings(), root.stringOrNull("publisher"),
                root.stringOrNull("date"), root.stringOrNull("description"), root.getJSONArray("identifiers").strings(),
            ),
            languageTag = root.stringOrNull("lang"),
            toc = toc,
        )
    }

    private fun entries(list: List<TocEntry>): JSONArray = JSONArray(list.map {
        JSONObject().put("title", it.title).put("chapter", it.chapterId)
            .put("block", it.blockId).put("children", entries(it.children))
    })

    private fun readEntries(array: JSONArray, depth: Int): List<TocEntry> {
        require(depth <= 96)
        return array.objects().map {
            TocEntry(it.getString("title"), it.stringOrNull("chapter"), it.stringOrNull("block"),
                readEntries(it.getJSONArray("children"), depth + 1))
        }
    }

    fun hasValidSpans(block: Block): Boolean = block.inlineSpans.all { span ->
        validSpan(block.text, span.blockStartUtf16, span.blockEndUtf16)
    }

    private fun validSpan(text: String, start: Int, end: Int): Boolean =
        start in text.indices && end in (start + 1)..text.length &&
            !text[start].isLowSurrogate() && (end == text.length || !text[end].isLowSurrogate())

    private fun validateSpan(text: String, start: Int, end: Int) {
        require(validSpan(text, start, end)) { "Formatting span is not a valid UTF-16 range" }
    }

    private fun JSONArray.objects() = List(length(), ::getJSONObject)
    private fun JSONArray.strings() = List(length(), ::getString)
    private fun JSONObject.stringOrNull(key: String) = if (isNull(key)) null else getString(key)
    private fun JSONObject.intOrNull(key: String) = if (isNull(key)) null else getInt(key)
}
