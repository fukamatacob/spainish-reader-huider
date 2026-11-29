package net.awkay.spanishreader.poc05a.document

/**
 * Plain-text import. Paragraphs are separated by one or more blank lines.
 * Content inside a paragraph (including original CR/LF endings and spaces) is
 * preserved in Block.text and in Document.content; blank separator lines are
 * structural and are not part of a block.
 */
object TxtImporter {
    fun importText(
        text: String,
        sourceName: String = "inline.txt",
        title: String? = null,
        limits: ImportLimits = ImportLimits(),
    ): ImportResult {
        if (text.length > limits.maxChars) {
            return ImportResult.Failure(
                ImportError("TOO_LARGE", "Text is ${text.length} UTF-16 units; max is ${limits.maxChars}")
            )
        }
        val source = DocumentSource(sourceName, SourceKind.TEXT, "text/plain")
        val drafts = mutableListOf<BlockDraft>()
        var blockCount = 0
        val lines = lines(text)
        var index = 0
        while (index < lines.size) {
            if (lines[index].isBlank) {
                index += 1
                continue
            }
            val first = index
            while (index < lines.size && !lines[index].isBlank) index += 1
            val last = index - 1
            val start = lines[first].start
            val end = lines[last].contentEnd
            if (end < start) continue
            val blockText = text.substring(start, end)
            drafts.add(
                BlockDraft(
                    type = BlockType.PARAGRAPH,
                    text = blockText,
                    sourceStartUtf16 = start,
                    sourceEndUtf16 = end,
                )
            )
            blockCount += 1
            if (blockCount > limits.maxBlocks) {
                return ImportResult.Failure(ImportError("TOO_MANY_BLOCKS", "More than ${limits.maxBlocks} blocks"))
            }
        }
        val warnings = if (drafts.isEmpty()) {
            listOf(ImportWarning("EMPTY_DOCUMENT", "Text contains no non-blank paragraph"))
        } else {
            emptyList()
        }
        val documentTitle = title?.takeIf { it.isNotBlank() } ?: sourceName.substringBeforeLast('.').ifBlank { "Untitled" }
        val chapterTitle = documentTitle
        return ImportResult.Success(
            DocumentAssembler.assemble(
                title = documentTitle,
                source = source,
                sourceText = text,
                encoding = EncodingKind.UTF_8,
                hadBom = false,
                ambiguousEncoding = false,
                warnings = warnings,
                chapters = listOf(ChapterDraft(chapterTitle, drafts)),
            )
        )
    }

    fun importBytes(
        bytes: ByteArray,
        sourceName: String = "import.txt",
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

    private data class Line(val start: Int, val contentEnd: Int, val isBlank: Boolean)

    private fun lines(text: String): List<Line> {
        val out = mutableListOf<Line>()
        var start = 0
        while (start <= text.length) {
            val newline = text.indexOf('\n', start)
            val end = if (newline >= 0) newline else text.length
            val contentEnd = if (end > start && text[end - 1] == '\r') end - 1 else end
            val value = text.substring(start, contentEnd)
            out.add(Line(start, contentEnd, value.isBlank()))
            if (newline < 0) break
            start = newline + 1
        }
        return out
    }
}
