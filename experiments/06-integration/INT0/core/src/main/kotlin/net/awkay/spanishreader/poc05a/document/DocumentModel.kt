package net.awkay.spanishreader.poc05a.document

import java.security.MessageDigest

/** Version of the experimental Document Model contract. */
const val DOCUMENT_MODEL_VERSION: String = "0.2"

/**
 * Experimental Document Model for PoC 05A/05B. This is deliberately a proposal,
 * not the final Alpha contract.
 *
 * Version 0.2 adds optional metadata, language tags and a table of contents.
 * All additions have defaults, so 0.1 adapters keep their previous behaviour.
 *
 * Offset conventions:
 * - source* offsets index [Document.sourceText] in UTF-16 code units, after a
 *   BOM has been removed; original line endings are preserved.
 * - document* / block* offsets index [Document.content] in UTF-16 code units.
 *   Text blocks are joined with two LF characters; Markdown syntax is not part
 *   of the content.
 * - inline span block* offsets index [Block.text]; document* offsets index
 *   [Document.content]. All are UTF-16, matching Android String indices.
 */
data class DocumentAnchor(
    val blockId: String,
    val offsetInBlockUtf16: Int,
)

data class Document(
    val title: String,
    val source: DocumentSource,
    val sourceText: String,
    val content: String,
    val chapters: List<Chapter>,
    val encoding: EncodingKind,
    val hadBom: Boolean,
    val ambiguousEncoding: Boolean,
    val warnings: List<ImportWarning>,
    val metadata: DocumentMetadata = DocumentMetadata(),
    val languageTag: String? = null,
    val toc: List<TocEntry> = emptyList(),
) {
    /**
     * Source kind is a view over [source] so the two values cannot diverge.
     * Kept as a member for adapters that consume the document generically.
     */
    val sourceKind: SourceKind get() = source.kind
}

/**
 * Universal bibliographic metadata. Strings are intentionally unformatted
 * source values; [publicationDate] is ISO-8601 when the adapter can parse it.
 */
data class DocumentMetadata(
    val authors: List<String> = emptyList(),
    val publisher: String? = null,
    val publicationDate: String? = null,
    val description: String? = null,
    val identifiers: List<String> = emptyList(),
)

/**
 * A table-of-contents entry. [chapterId] and [blockId] are resolved against
 * [Document.chapters] and [Document.chapters]' blocks. A null reference is a
 * diagnostic state, not permission to fall back to TOC order: reading order is
 * always the chapter/spine order.
 */
data class TocEntry(
    val title: String,
    val chapterId: String? = null,
    val blockId: String? = null,
    val children: List<TocEntry> = emptyList(),
)

data class DocumentSource(
    val name: String,
    val kind: SourceKind,
    val mimeType: String? = null,
)

/** Source formats known to the experimental model. */
enum class SourceKind { TEXT, MARKDOWN, EPUB, UNKNOWN, FB2 }

enum class EncodingKind { UTF_8, UTF_16_LE, UTF_16_BE, WINDOWS_1252 }

data class Chapter(
    val id: String,
    val index: Int,
    val title: String,
    val blocks: List<Block>,
    val contentStartUtf16: Int,
    val contentEndUtf16: Int,
    val languageTag: String? = null,
    val sourceLocator: String? = null,
)

data class Block(
    val id: String,
    val chapterIndex: Int,
    val index: Int,
    val type: BlockType,
    val text: String,
    val level: Int? = null,
    val list: ListInfo? = null,
    val quoteDepth: Int = 0,
    val sourceStartUtf16: Int,
    val sourceEndUtf16: Int,
    val documentStartUtf16: Int,
    val documentEndUtf16: Int,
    val inlineSpans: List<InlineSpan> = emptyList(),
    val rawHtml: Boolean = false,
    val languageTag: String? = null,
    /**
     * False when the adapter could not determine the full source range, e.g.
     * an implicitly closed XHTML element. A false value means the range is a
     * best-effort diagnostic location, not an exact source span.
     */
    val sourceRangeComplete: Boolean = true,
)

enum class BlockType {
    PARAGRAPH,
    HEADING,
    LIST_ITEM,
    QUOTE,
    CODE_BLOCK,
    THEMATIC_BREAK,
    HTML_BLOCK,
}

data class ListInfo(
    val ordered: Boolean,
    val marker: String?,
    val depth: Int,
    val startNumber: Int? = null,
)

data class InlineSpan(
    val type: InlineSpanType,
    val blockStartUtf16: Int,
    val blockEndUtf16: Int,
    val documentStartUtf16: Int,
    val documentEndUtf16: Int,
    val sourceStartUtf16: Int,
    val sourceEndUtf16: Int,
    val destination: String? = null,
    val safeDestination: String? = null,
    val title: String? = null,
    val rawHtml: Boolean = false,
    val languageTag: String? = null,
    val sourceRangeComplete: Boolean = true,
    val relativeSize: Float? = null,
)

enum class InlineSpanType {
    EMPHASIS,
    STRONG,
    LINK,
    IMAGE,
    CODE,
    HTML,

    /** Language-only span, e.g. an XHTML span carrying lang/xml:lang. */
    LANGUAGE,
    UNDERLINE,
    STRIKE,
    RELATIVE_SIZE,
}

fun Document.anchorAt(documentOffset: Int): DocumentAnchor? {
    if (documentOffset !in content.indices && documentOffset != content.length) return null
    val candidates = chapters.asSequence().flatMap { it.blocks.asSequence() }
        .filter { documentOffset in it.documentStartUtf16..it.documentEndUtf16 }
        .toList()
    // A zero-length structural block (e.g. thematic break) shares its position
    // with the first character of the following block. Prefer real text so an
    // anchor at position 0 cannot silently point at a separator block.
    val block = candidates.firstOrNull { it.text.isNotEmpty() }
        ?: candidates.firstOrNull()
        ?: return null
    return DocumentAnchor(block.id, (documentOffset - block.documentStartUtf16).coerceIn(0, block.text.length))
}

fun Block.documentOffsetFor(localOffsetUtf16: Int): Int =
    documentStartUtf16 + localOffsetUtf16.coerceIn(0, text.length)

/**
 * Resolves the effective BCP 47 language without copying inherited tags into
 * every child: span -> block -> chapter -> document.
 */
fun Document.effectiveLanguage(block: Block, span: InlineSpan? = null): String? =
    span?.languageTag
        ?: block.languageTag
        ?: chapters.getOrNull(block.chapterIndex)?.languageTag
        ?: languageTag

data class ImportWarning(
    val code: String,
    val message: String,
    val sourceStartUtf16: Int? = null,
)

data class ImportError(
    val code: String,
    val message: String,
    val sourceStartUtf16: Int? = null,
)

sealed interface ImportResult {
    data class Success(val document: Document) : ImportResult
    data class Failure(val error: ImportError) : ImportResult
}

enum class EncodingPolicy {
    /** BOM, then strict UTF-8. Invalid bytes fail; no guessing. */
    STRICT,

    /** Same, but invalid UTF-8 may be decoded as Windows-1252 with an explicit warning. */
    WINDOWS_1252_FALLBACK,
}

data class ImportLimits(
    val maxBytes: Int = 5 * 1024 * 1024,
    val maxChars: Int = 2_000_000,
    val maxBlocks: Int = 10_000,
)

internal object StableIds {
    fun id(prefix: String, vararg parts: Any?): String {
        val digest = MessageDigest.getInstance("SHA-256")
        parts.forEach { part ->
            digest.update(part?.toString()?.toByteArray(Charsets.UTF_8) ?: byteArrayOf(0))
            digest.update(0)
        }
        return prefix + "-" + digest.digest().toHex().take(16)
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
