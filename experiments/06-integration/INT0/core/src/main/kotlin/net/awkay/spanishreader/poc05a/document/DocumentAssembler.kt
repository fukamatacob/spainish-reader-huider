package net.awkay.spanishreader.poc05a.document

/**
 * Adapter-facing draft of a block. Source offsets are UTF-16 indices into the
 * adapter's source text; document offsets are assigned by [DocumentAssembler].
 */
data class BlockDraft(
    val type: BlockType,
    val text: String,
    val level: Int? = null,
    val list: ListInfo? = null,
    val quoteDepth: Int = 0,
    val sourceStartUtf16: Int,
    val sourceEndUtf16: Int,
    val spans: List<InlineSpan> = emptyList(),
    val rawHtml: Boolean = false,
    val languageTag: String? = null,
    val sourceRangeComplete: Boolean = true,
)

/** Adapter-facing draft of a chapter. */
data class ChapterDraft(
    val title: String,
    val blocks: List<BlockDraft>,
    val languageTag: String? = null,
    val sourceLocator: String? = null,
)

/**
 * Adapter-facing draft of a TOC entry. Indices are resolved to stable chapter
 * and block IDs by [DocumentAssembler]; null means the link could not be
 * resolved and remains a diagnostic state.
 */
data class TocDraft(
    val title: String,
    val chapterIndex: Int? = null,
    val blockIndex: Int? = null,
    val children: List<TocDraft> = emptyList(),
)

/**
 * Shared assembler for TXT, Markdown and EPUB adapters. It owns content
 * offsets, block/chapter IDs and TOC reference resolution, so adapters cannot
 * drift from the Document Model contract.
 */
object DocumentAssembler {
    private const val BLOCK_SEPARATOR = "\n\n"

    fun assemble(
        title: String,
        source: DocumentSource,
        sourceText: String,
        encoding: EncodingKind,
        hadBom: Boolean,
        ambiguousEncoding: Boolean,
        warnings: List<ImportWarning>,
        chapters: List<ChapterDraft>,
        metadata: DocumentMetadata = DocumentMetadata(),
        languageTag: String? = null,
        toc: List<TocDraft> = emptyList(),
    ): Document {
        val content = StringBuilder()
        val finalChapters = mutableListOf<Chapter>()
        val usedBlockIds = mutableSetOf<String>()
        val usedChapterIds = mutableSetOf<String>()
        chapters.forEachIndexed { chapterIndex, draft ->
            val blocks = mutableListOf<Block>()
            val chapterStart = if (draft.blocks.isEmpty()) {
                content.length
            } else {
                content.length + if (content.isNotEmpty()) BLOCK_SEPARATOR.length else 0
            }
            draft.blocks.forEachIndexed { blockIndex, blockDraft ->
                if (content.isNotEmpty()) content.append(BLOCK_SEPARATOR)
                val documentStart = content.length
                content.append(blockDraft.text)
                val documentEnd = content.length
                val shiftedSpans = blockDraft.spans.map { span ->
                    span.copy(
                        documentStartUtf16 = documentStart + span.blockStartUtf16,
                        documentEndUtf16 = documentStart + span.blockEndUtf16,
                        sourceRangeComplete = span.sourceRangeComplete &&
                            span.sourceStartUtf16 >= 0 && span.sourceEndUtf16 >= 0,
                    )
                }
                val sourceRangeComplete = blockDraft.sourceRangeComplete &&
                    blockDraft.sourceStartUtf16 >= 0 && blockDraft.sourceEndUtf16 >= 0
                val baseId = if (sourceRangeComplete) {
                    StableIds.id(
                        "block",
                        blockDraft.type,
                        blockDraft.sourceStartUtf16,
                        blockDraft.sourceEndUtf16,
                        blockDraft.text,
                    )
                } else {
                    // No usable source range: use document structure so equal
                    // text blocks cannot collapse to one identity.
                    StableIds.id(
                        "block",
                        blockDraft.type,
                        blockDraft.sourceStartUtf16,
                        blockDraft.sourceEndUtf16,
                        blockDraft.text,
                        chapterIndex,
                        blockIndex,
                    )
                }
                blocks.add(
                    Block(
                        id = uniqueId(baseId, usedBlockIds),
                        chapterIndex = chapterIndex,
                        index = blockIndex,
                        type = blockDraft.type,
                        text = blockDraft.text,
                        level = blockDraft.level,
                        list = blockDraft.list,
                        quoteDepth = blockDraft.quoteDepth,
                        sourceStartUtf16 = blockDraft.sourceStartUtf16,
                        sourceEndUtf16 = blockDraft.sourceEndUtf16,
                        documentStartUtf16 = documentStart,
                        documentEndUtf16 = documentEnd,
                        inlineSpans = shiftedSpans,
                        rawHtml = blockDraft.rawHtml,
                        languageTag = blockDraft.languageTag,
                        sourceRangeComplete = sourceRangeComplete,
                    )
                )
            }
            val chapterEnd = content.length
            finalChapters.add(
                Chapter(
                    id = uniqueId(
                        StableIds.id(
                            "chapter",
                            chapterIndex,
                            draft.title,
                            draft.blocks.firstOrNull()?.sourceStartUtf16 ?: -1,
                            draft.blocks.lastOrNull()?.sourceEndUtf16 ?: -1,
                        ),
                        usedChapterIds,
                    ),
                    index = chapterIndex,
                    title = draft.title,
                    blocks = blocks,
                    contentStartUtf16 = chapterStart,
                    contentEndUtf16 = chapterEnd,
                    languageTag = draft.languageTag,
                    sourceLocator = draft.sourceLocator,
                )
            )
        }
        return Document(
            title = title,
            source = source,
            sourceText = sourceText,
            content = content.toString(),
            chapters = finalChapters,
            encoding = encoding,
            hadBom = hadBom,
            ambiguousEncoding = ambiguousEncoding,
            warnings = warnings,
            metadata = metadata,
            languageTag = languageTag,
            toc = resolveToc(toc, finalChapters),
        )
    }

    private fun uniqueId(base: String, used: MutableSet<String>): String {
        if (used.add(base)) return base
        var suffix = 2
        while (true) {
            val candidate = "$base-$suffix"
            if (used.add(candidate)) return candidate
            suffix += 1
        }
    }

    private fun resolveToc(drafts: List<TocDraft>, chapters: List<Chapter>): List<TocEntry> =
        drafts.map { draft ->
            val chapter = draft.chapterIndex?.let { chapters.getOrNull(it) }
            val block = chapter?.let { it.blocks.getOrNull(draft.blockIndex ?: -1) }
            TocEntry(
                title = draft.title,
                chapterId = chapter?.id,
                blockId = block?.id,
                children = resolveToc(draft.children, chapters),
            )
        }
}
