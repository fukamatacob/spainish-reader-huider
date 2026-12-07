package net.awkay.spanishreader.poc05b.epub

import net.awkay.spanishreader.poc05a.document.Chapter
import net.awkay.spanishreader.poc05a.document.Document
import net.awkay.spanishreader.poc05a.document.DocumentMetadata
import net.awkay.spanishreader.poc05a.document.EncodingKind
import net.awkay.spanishreader.poc05a.document.EncodingPolicy
import net.awkay.spanishreader.poc05a.document.ImportError

/**
 * Resource limits for EPUB import. These are experiment limits, not measured
 * production limits. They are intentionally separate from the TXT/Markdown
 * [net.awkay.spanishreader.poc05a.document.ImportLimits], because a book has
 * a ZIP container, many XHTML resources and a larger reader text.
 */
data class EpubLimits(
    val maxContainerBytes: Long = 50L * 1024 * 1024,
    val maxEntryUncompressedBytes: Long = 16L * 1024 * 1024,
    val maxTotalUncompressedBytes: Long = 256L * 1024 * 1024,
    val maxEntries: Int = 5_000,
    val maxCompressionRatio: Int = 200,
    val maxChapters: Int = 500,
    val maxBlocks: Int = 50_000,
    val maxContentChars: Int = 4_000_000,
    val maxSourceChars: Int = 8_000_000,
    val maxTocEntries: Int = 5_000,
    /** Actual bytes read through Readium, across all resources and re-reads. */
    val maxReadBytes: Long = 64L * 1024 * 1024,
    /** Lower limit for OPF nav/NCX resources before Readium parses them. */
    val maxNavigationBytes: Long = 2L * 1024 * 1024,
    val maxTocDepth: Int = 64,
) {
    init {
        require(maxContainerBytes > 0)
        require(maxEntryUncompressedBytes > 0)
        require(maxTotalUncompressedBytes > 0)
        require(maxEntries > 0)
        require(maxCompressionRatio > 0)
        require(maxChapters > 0)
        require(maxBlocks > 0)
        require(maxContentChars > 0)
        require(maxSourceChars > 0)
        require(maxTocEntries > 0)
        require(maxReadBytes > 0)
        require(maxNavigationBytes > 0)
        require(maxTocDepth > 0)
    }
}

data class EpubOptions(
    val limits: EpubLimits = EpubLimits(),
    /** EPUB 2 XHTML should be UTF-8/UTF-16; the fallback is opt-in and diagnosed. */
    val encodingPolicy: EncodingPolicy = EncodingPolicy.STRICT,
)

/** One decoded XHTML resource and its exact range in [Document.sourceText]. */
data class EpubResourceSource(
    val href: String,
    val mediaType: String?,
    val encoding: EncodingKind,
    val hadBom: Boolean,
    val ambiguousEncoding: Boolean,
    val sourceStartUtf16: Int,
    val sourceEndUtf16: Int,
)

data class EpubSpineItem(
    val index: Int,
    val href: String,
    val title: String?,
    /** Stable chapter ID once the spine item produced a chapter; null if it was missing. */
    val chapterId: String? = null,
)

data class EpubSourceInfo(
    val containerName: String,
    val epubVersion: String?,
    val resources: List<EpubResourceSource>,
    val spine: List<EpubSpineItem>,
    val readiumWarnings: List<String>,
    val networkRequests: Int,
)

data class EpubStats(
    val openMillis: Long = 0,
    val firstChapterMillis: Long = 0,
    val fullMillis: Long = 0,
    val chapters: Int = 0,
    val blocks: Int = 0,
    val contentChars: Int = 0,
    val sourceChars: Int = 0,
    val totalUncompressedBytes: Long = 0,
    val entries: Int = 0,
    val resourceBytesRead: Long = 0,
    val readLimitHits: Int = 0,
)

sealed interface EpubImportResult {
    data class Success(
        val document: Document,
        val sourceInfo: EpubSourceInfo,
        val stats: EpubStats,
    ) : EpubImportResult

    data class Failure(val error: ImportError) : EpubImportResult
}

/** Raw TOC link as reported by Readium, before chapter/block resolution. */
data class EpubTocLink(
    val title: String,
    val href: String,
    val children: List<EpubTocLink> = emptyList(),
)

/**
 * First-chapter preview. [firstChapter] is already a complete model chapter
 * with final IDs and offsets; the rest of the spine is still in [EpubSession].
 */
data class EpubPreview(
    val title: String,
    val metadata: DocumentMetadata,
    val languageTag: String?,
    val toc: List<EpubTocLink>,
    val spine: List<EpubSpineItem>,
    val firstChapter: Chapter,
    val stats: EpubStats,
)

sealed interface EpubOpenResult {
    data class Success(
        val preview: EpubPreview,
        val session: EpubSession,
    ) : EpubOpenResult

    data class Failure(val error: ImportError) : EpubOpenResult
}
