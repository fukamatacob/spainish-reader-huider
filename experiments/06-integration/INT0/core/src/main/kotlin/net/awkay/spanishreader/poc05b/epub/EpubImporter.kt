package net.awkay.spanishreader.poc05b.epub

import android.content.Context
import java.io.Closeable
import java.util.Locale
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import net.awkay.spanishreader.poc05a.document.ChapterDraft
import net.awkay.spanishreader.poc05a.document.DecodeResult
import net.awkay.spanishreader.poc05a.document.Document
import net.awkay.spanishreader.poc05a.document.DocumentAssembler
import net.awkay.spanishreader.poc05a.document.DocumentMetadata
import net.awkay.spanishreader.poc05a.document.DocumentSource
import net.awkay.spanishreader.poc05a.document.EncodingKind
import net.awkay.spanishreader.poc05a.document.ImportError
import net.awkay.spanishreader.poc05a.document.ImportWarning
import net.awkay.spanishreader.poc05a.document.SourceKind
import net.awkay.spanishreader.poc05a.document.TextDecoder
import net.awkay.spanishreader.poc05a.document.TocDraft
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.util.FileExtension
import org.readium.r2.shared.util.Try
import org.readium.r2.shared.util.asset.Asset
import org.readium.r2.shared.util.asset.ContainerAsset
import org.readium.r2.shared.util.data.ReadError
import org.readium.r2.shared.util.format.Format
import org.readium.r2.shared.util.format.FormatSpecification
import org.readium.r2.shared.util.format.Specification
import org.readium.r2.shared.util.logging.ListWarningLogger
import org.readium.r2.shared.util.mediatype.MediaType
import org.readium.r2.shared.util.resource.Resource
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.epub.EpubParser

/**
 * EPUB 2/3 importer built on Readium shared + streamer. Readium owns container,
 * OPF/spine/TOC and metadata parsing; XHTML is converted by a bounded jsoup
 * adapter into the same Document Model used by TXT and Markdown.
 */
class EpubImporter(@Suppress("UNUSED_PARAMETER") context: Context) {
    suspend fun openPreview(file: File, options: EpubOptions = EpubOptions()): EpubOpenResult {
        val started = System.nanoTime()
        val preflight = when (
            val result = withContext(Dispatchers.IO) {
                EpubContainerInspector.inspect(file, options.limits)
            }
        ) {
            is PreflightResult.Failure -> return EpubOpenResult.Failure(result.error)
            is PreflightResult.Success -> result.value
        }
        val blockingHttp = BlockingHttpClient()
        val container = try {
            // ZipFile construction is short and synchronous; creating it inside
            // withContext could leave an open descriptor if cancellation lands
            // before the result is delivered.
            SafeZipContainer(file)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            return EpubOpenResult.Failure(
                ImportError("BROKEN_ZIP", "Validated ZIP cannot be opened: ${error.message}")
            )
        }
        val bounded = BoundedContainer(container, options.limits, preflight.navigationPaths)
        val format = Format(
            specification = FormatSpecification(Specification.Zip, Specification.Epub),
            mediaType = MediaType.EPUB,
            fileExtension = FileExtension("epub"),
        )
        val boundedAsset = ContainerAsset(format, bounded)
        val logger = ListWarningLogger()
        val opener = PublicationOpener(EpubParser(blockingHttp))
        val publication = try {
            when (
                val result = opener.open(
                    asset = boundedAsset,
                    allowUserInteraction = false,
                    warnings = logger,
                )
            ) {
                is Try.Success -> result.value
                is Try.Failure -> {
                    boundedAsset.close()
                    return EpubOpenResult.Failure(
                        ImportError("EPUB_PARSE_FAILED", result.value.message)
                    )
                }
            }
        } catch (error: CancellationException) {
            boundedAsset.close()
            throw error
        }
        if (bounded.stats.limitHits > 0) {
            publication.close()
            boundedAsset.close()
            return EpubOpenResult.Failure(
                ImportError(
                    "READ_BUDGET_EXCEEDED",
                    "Readium exceeded an EPUB navigation/read budget before import",
                )
            )
        }

        if (publication.readingOrder.isEmpty()) {
            publication.close()
            boundedAsset.close()
            return EpubOpenResult.Failure(ImportError("SPINE_EMPTY", "Readium returned an empty reading order"))
        }

        val warnings = preflight.warnings.toMutableList()
        val metadata = try {
            extractMetadata(publication)
        } catch (error: Throwable) {
            publication.close()
            boundedAsset.close()
            throw error
        }
        val title = publication.metadata.title?.trim()?.takeIf { it.isNotEmpty() }
            ?: file.nameWithoutExtension.ifBlank { "Untitled" }
        val languageTag = publication.metadata.languages.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        if (publication.metadata.title.isNullOrBlank()) {
            warnings += ImportWarning("METADATA_TITLE_MISSING", "EPUB has no dc:title; file name is used")
        }
        if (publication.metadata.authors.isEmpty()) {
            warnings += ImportWarning("METADATA_AUTHOR_MISSING", "EPUB has no dc:creator")
        }
        if (languageTag == null) {
            warnings += ImportWarning("METADATA_LANGUAGE_MISSING", "EPUB has no dc:language")
        }
        val readiumWarnings = logger.warnings.map { "[${it.tag}] ${it.message}" }
        readiumWarnings.mapTo(warnings) {
            ImportWarning("READIUM_WARNING", it)
        }

        val spineLinks = publication.readingOrder
        if (spineLinks.map(::resourcePath) != preflight.spinePaths) {
            publication.close()
            return EpubOpenResult.Failure(ImportError("SPINE_INCOMPLETE", "EPUB reading order is incomplete"))
        }
        val spinePathToIndex = mutableMapOf<String, Int>()
        spineLinks.forEachIndexed { index, link ->
            val path = resourcePath(link) ?: return@forEachIndexed
            if (spinePathToIndex.put(path, index) != null) {
                warnings += ImportWarning(
                    "DUPLICATE_SPINE_HREF",
                    "Multiple spine items point to the same resource: $path",
                )
            }
        }
        val spineItems = spineLinks.mapIndexed { index, link ->
            EpubSpineItem(index = index, href = resourcePath(link) ?: link.url().toString(), title = link.title)
        }.toMutableList()
        val tocLinks = try {
            flattenToc(publication.tableOfContents, spinePathToIndex, options.limits, warnings, depth = 0)
        } catch (error: CancellationException) {
            publication.close()
            boundedAsset.close()
            throw error
        } catch (error: EpubLimitException) {
            publication.close()
            boundedAsset.close()
            return EpubOpenResult.Failure(ImportError(error.code, error.message ?: "TOC limit exceeded"))
        } catch (error: Throwable) {
            publication.close()
            boundedAsset.close()
            throw error
        }
        if (tocLinks.isEmpty()) {
            warnings += ImportWarning("TOC_MISSING", "EPUB has no NCX/nav table of contents")
        }

        val session = EpubSession(
            publication = publication,
            asset = boundedAsset,
            bounded = bounded,
            blockingHttp = blockingHttp,
            preflight = preflight,
            options = options,
            file = file,
            title = title,
            metadata = metadata,
            languageTag = languageTag,
            spineLinks = spineLinks,
            spineItems = spineItems,
            tocLinks = tocLinks,
            readiumWarnings = readiumWarnings,
            warnings = warnings,
            openMillis = millisSince(started),
        )
        val firstChapterReady = try {
            session.readNextChapter()
        } catch (error: CancellationException) {
            session.close()
            throw error
        } catch (error: Throwable) {
            session.close()
            throw error
        }
        if (!firstChapterReady) {
            val error = session.failureError()
                ?: ImportError("NO_READABLE_CHAPTERS", "EPUB spine contains no readable chapter")
            session.close()
            return EpubOpenResult.Failure(error)
        }
        val preview = try {
            session.buildPreview()
        } catch (error: CancellationException) {
            session.close()
            throw error
        } catch (error: RuntimeException) {
            session.close()
            return EpubOpenResult.Failure(
                ImportError("PREVIEW_FAILED", error.message ?: "First chapter preview failed")
            )
        } catch (error: Throwable) {
            session.close()
            throw error
        }
        return EpubOpenResult.Success(preview, session)
    }

    suspend fun import(file: File, options: EpubOptions = EpubOptions()): EpubImportResult {
        return when (val opened = openPreview(file, options)) {
            is EpubOpenResult.Failure -> EpubImportResult.Failure(opened.error)
            is EpubOpenResult.Success -> try {
                opened.session.importRemaining()
            } finally {
                opened.session.close()
            }
        }
    }

    private fun extractMetadata(publication: Publication): DocumentMetadata {
        val metadata = publication.metadata
        val authors = metadata.authors.mapNotNull { it.name.trim().takeIf(String::isNotEmpty) }.distinct()
        val publisher = metadata.publishers.firstOrNull()?.name?.trim()?.takeIf { it.isNotEmpty() }
        val identifiers = buildList {
            metadata.identifier?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
            // Readium exposes extra identifiers in otherMetadata when present.
            val extra = metadata.otherMetadata["identifier"]
            if (extra is String && extra.isNotBlank()) add(extra)
        }.distinct()
        return DocumentMetadata(
            authors = authors,
            publisher = publisher,
            publicationDate = metadata.published?.toString(),
            description = metadata.description?.trim()?.takeIf { it.isNotEmpty() },
            identifiers = identifiers,
        )
    }

    private fun flattenToc(
        links: List<Link>,
        spinePathToIndex: Map<String, Int>,
        limits: EpubLimits,
        warnings: MutableList<ImportWarning>,
        depth: Int,
    ): List<TocLinkInternal> {
        if (depth > limits.maxTocDepth) {
            throw EpubLimitException(
                "TOC_TOO_DEEP",
                "TOC depth $depth exceeds ${limits.maxTocDepth}",
            )
        }
        var count = 0
        fun flatten(level: List<Link>, levelDepth: Int): List<TocLinkInternal> {
            if (levelDepth > limits.maxTocDepth) {
                throw EpubLimitException(
                    "TOC_TOO_DEEP",
                    "TOC depth $levelDepth exceeds ${limits.maxTocDepth}",
                )
            }
            return level.map { link ->
                count += 1
                if (count > limits.maxTocEntries) {
                    throw EpubLimitException("TOO_MANY_TOC_ENTRIES", "More than ${limits.maxTocEntries} TOC entries")
                }
                val href = runCatching { link.url().toString() }.getOrDefault("")
                val resolved = if (href.isEmpty()) null else EpubHref.resolve("", href)
                val chapterSpineIndex = resolved?.path?.let { spinePathToIndex[it] }
                if (resolved == null && href.isNotEmpty()) {
                    warnings += ImportWarning("TOC_LINK_UNRESOLVED", "TOC link cannot be resolved: $href")
                }
                TocLinkInternal(
                    title = link.title?.trim()?.takeIf { it.isNotEmpty() } ?: "Sin título",
                    href = href,
                    chapterSpineIndex = chapterSpineIndex,
                    fragment = resolved?.fragment,
                    children = flatten(link.children, levelDepth + 1),
                )
            }
        }
        return flatten(links, depth)
    }

    private fun millisSince(startedNanos: Long): Long = (System.nanoTime() - startedNanos) / 1_000_000
}

private fun resourcePath(link: Link): String? {
    val url = runCatching { link.url().toString() }.getOrNull() ?: return null
    return EpubHref.resolve("", url)?.path
}

internal data class TocLinkInternal(
    val title: String,
    val href: String,
    val chapterSpineIndex: Int?,
    val fragment: String?,
    val children: List<TocLinkInternal>,
)

/**
 * An open EPUB import. The first chapter is already parsed for immediate
 * preview; [importRemaining] streams the rest and returns the final Document.
 * Always [close] the session, even if only the preview was used.
 */
class EpubSession internal constructor(
    private val publication: Publication,
    private val asset: Asset,
    private val bounded: BoundedContainer,
    private val blockingHttp: BlockingHttpClient,
    private val preflight: EpubPreflight,
    private val options: EpubOptions,
    private val file: File,
    private val title: String,
    private val metadata: DocumentMetadata,
    private val languageTag: String?,
    private val spineLinks: List<Link>,
    private val spineItems: MutableList<EpubSpineItem>,
    private val tocLinks: List<TocLinkInternal>,
    private val readiumWarnings: List<String>,
    private val warnings: MutableList<ImportWarning>,
    private val openMillis: Long,
) : Closeable {
    private val sourceBuilder = StringBuilder()
    private val resourceSources = mutableListOf<EpubResourceSource>()
    private val chapterDrafts = mutableListOf<ChapterDraft>()
    private val chapterAnchors = mutableListOf<Map<String, Int>>()
    private val chapterSpineIndices = mutableListOf<Int>()
    private var nextSpineIndex = 0
    private var failure: ImportError? = null
    private var finished = false
    private var lastResult: EpubImportResult? = null
    private var firstChapterMillis: Long = 0
    @Volatile private var closed = false
    private val closeLock = Any()
    private val importing = AtomicBoolean(false)
    private val budget = EpubBudget(options.limits.maxBlocks, options.limits.maxContentChars)

    internal fun failureError(): ImportError? = failure

    internal suspend fun readNextChapter(): Boolean {
        if (failure != null || finished) return false
        if (closed) {
            failure = ImportError("SESSION_CLOSED", "EPUB session is closed")
            return false
        }
        currentCoroutineContext().ensureActive()
        while (nextSpineIndex < spineLinks.size) {
            currentCoroutineContext().ensureActive()
            if (closed) {
                failure = ImportError("SESSION_CLOSED", "EPUB session was closed during import")
                return false
            }
            val spineIndex = nextSpineIndex
            if (chapterDrafts.size >= options.limits.maxChapters) {
                failure = ImportError(
                    "TOO_MANY_CHAPTERS",
                    "More than ${options.limits.maxChapters} readable chapters",
                )
                return false
            }
            val link = spineLinks[spineIndex]
            val mediaType = link.mediaType?.toString()?.substringBefore(';')?.lowercase(Locale.ROOT)
            if (mediaType != "application/xhtml+xml" && mediaType != "text/html") {
                if (mediaType?.substringBefore('/') in setOf("image", "audio", "video")) {
                    warnings += ImportWarning(
                        "SPINE_RESOURCE_UNSUPPORTED",
                        "Nontext spine resource was skipped: ${resourcePath(link) ?: link.url()} ($mediaType)",
                    )
                    nextSpineIndex = spineIndex + 1
                    continue
                }
                failure = ImportError("SPINE_MEDIA_UNSUPPORTED", "Unsupported spine resource type: $mediaType")
                return false
            }
            val resource = publication.get(link)
            if (resource == null) {
                failure = ImportError("SPINE_RESOURCE_MISSING", "Readium cannot open ${resourcePath(link) ?: link.url()}")
                return false
            }
            val bytes = try {
                readResource(resource, options.limits.maxEntryUncompressedBytes)
            } catch (error: CancellationException) {
                throw error
            } catch (error: EpubLimitException) {
                failure = ImportError(error.code, error.message ?: "Resource limit exceeded")
                return false
            } catch (error: Exception) {
                if (bounded.stats.limitHits > 0) {
                    failure = ImportError(
                        "READ_BUDGET_EXCEEDED",
                        "EPUB read budget was exceeded while reading ${resourcePath(link) ?: link.url()}",
                    )
                    return false
                }
                failure = ImportError("SPINE_RESOURCE_UNREADABLE", "Spine resource cannot be read: ${error.message}")
                return false
            } finally {
                runCatching { resource.close() }
            }
            if (bounded.stats.limitHits > 0) {
                failure = ImportError("READ_BUDGET_EXCEEDED", "EPUB read budget was exceeded")
                return false
            }

            val decoded = when (
                val result = TextDecoder.decode(bytes, options.encodingPolicy, bytes.size)
            ) {
                is DecodeResult.Success -> result.decoded
                is DecodeResult.Failure -> {
                    failure = ImportError(
                        "EPUB_RESOURCE_ENCODING",
                        "Spine resource encoding is invalid: ${result.error.message}",
                    )
                    return false
                }
            }
            if (decoded.text.contains('\u0000')) {
                failure = ImportError("INVALID_XHTML", "XHTML contains a NUL character")
                return false
            }
            val separatorLength = if (sourceBuilder.isNotEmpty()) SOURCE_SEPARATOR.length else 0
            if (sourceBuilder.length + separatorLength + decoded.text.length > options.limits.maxSourceChars) {
                failure = ImportError(
                    "TOO_LARGE",
                    "Source text exceeds ${options.limits.maxSourceChars} UTF-16 units",
                )
                return false
            }

            val path = resourcePath(link)
            val sourceStart = appendSource(decoded, path ?: link.url().toString(), link.mediaType?.toString())
            val parsed = try {
                withContext(Dispatchers.Default) {
                    XhtmlChapterParser(
                        xhtml = decoded.text,
                        sourceBase = sourceStart,
                        resourcePath = path ?: link.url().toString(),
                        entryNames = preflight.entryNames,
                        budget = budget,
                        warnings = warnings,
                    ).parse()
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: EpubLimitException) {
                failure = ImportError(error.code, error.message ?: "Chapter limit exceeded")
                return false
            } catch (error: RuntimeException) {
                failure = ImportError("XHTML_PARSE_FAILED", "XHTML cannot be parsed: ${error.message}")
                return false
            }
            currentCoroutineContext().ensureActive()
            if (closed) {
                failure = ImportError("SESSION_CLOSED", "EPUB session was closed during import")
                return false
            }

            val chapterTitle = findTocTitle(tocLinks, spineIndex)
                ?: parsed.firstHeading
                ?: link.title?.trim()?.takeIf { it.isNotEmpty() }
                ?: "Capítulo ${chapterDrafts.size + 1}"
            val draft = parsed.draft.copy(title = chapterTitle, sourceLocator = path)
            chapterDrafts += draft
            chapterAnchors += parsed.anchors
            chapterSpineIndices += spineIndex
            nextSpineIndex = spineIndex + 1
            spineItems[spineIndex] = spineItems[spineIndex].copy(title = chapterTitle)
            if (chapterDrafts.size == 1) {
                firstChapterMillis = millisSinceSessionStart()
            }
            return true
        }
        return false
    }

    internal fun buildPreview(): EpubPreview {
        val first = chapterDrafts.first()
        val document = assemble(listOf(first), emptyList())
        return EpubPreview(
            title = title,
            metadata = metadata,
            languageTag = languageTag,
            toc = tocLinks.map { it.toPublic() },
            spine = spineItems.toList(),
            firstChapter = document.chapters.first(),
            stats = EpubStats(
                openMillis = openMillis,
                firstChapterMillis = firstChapterMillis,
                chapters = 1,
                blocks = first.blocks.size,
                contentChars = document.content.length,
                sourceChars = document.sourceText.length,
                totalUncompressedBytes = preflight.totalUncompressedBytes,
                entries = preflight.entryCount,
                resourceBytesRead = bounded.stats.bytesRead,
                readLimitHits = bounded.stats.limitHits,
            ),
        )
    }

    /**
     * Parses the remaining spine, resolves TOC references and returns the
     * complete Document. Safe to call once; later calls return the same result.
     */
    suspend fun importRemaining(): EpubImportResult {
        if (!importing.compareAndSet(false, true)) {
            return EpubImportResult.Failure(
                ImportError("IMPORT_IN_PROGRESS", "Another importRemaining call is already running")
            )
        }
        return try {
            importRemainingInternal()
        } catch (error: CancellationException) {
            // A cancelled import must not be resumable: partial source/budget
            // state may already be committed. Make the session terminal.
            failure = ImportError("IMPORT_CANCELLED", "EPUB import was cancelled")
            finished = true
            throw error
        } finally {
            importing.set(false)
        }
    }

    private suspend fun importRemainingInternal(): EpubImportResult {
        lastResult?.let { return it }
        if (closed) {
            return EpubImportResult.Failure(ImportError("SESSION_CLOSED", "EPUB session is closed"))
        }
        if (failure != null) {
            return EpubImportResult.Failure(failure!!).also { lastResult = it; finished = true }
        }
        while (readNextChapter()) {
            currentCoroutineContext().ensureActive()
            if (closed) {
                return EpubImportResult.Failure(
                    ImportError("SESSION_CLOSED", "EPUB session was closed during import")
                ).also { lastResult = it; finished = true }
            }
        }
        currentCoroutineContext().ensureActive()
        if (closed) {
            return EpubImportResult.Failure(
                ImportError("SESSION_CLOSED", "EPUB session was closed during import")
            ).also { lastResult = it; finished = true }
        }
        if (failure != null) {
            return EpubImportResult.Failure(failure!!).also { lastResult = it; finished = true }
        }
        if (chapterDrafts.isEmpty()) {
            return EpubImportResult.Failure(
                ImportError("NO_READABLE_CHAPTERS", "EPUB spine contains no readable chapter")
            ).also { lastResult = it; finished = true }
        }

        val spineToChapter = chapterSpineIndices.withIndex().associate { (index, spine) -> spine to index }
        val tocDrafts = tocLinks.map { toTocDraft(it, spineToChapter) }
        if (resourceSources.map { it.encoding }.distinct().size > 1) {
            warnings += ImportWarning("MIXED_ENCODINGS", "Spine resources use different encodings")
        }
        val document = try {
            assemble(chapterDrafts.toList(), tocDrafts)
        } catch (error: CancellationException) {
            throw error
        } catch (error: RuntimeException) {
            return EpubImportResult.Failure(
                ImportError("ASSEMBLY_FAILED", error.message ?: "Document assembly failed")
            ).also { lastResult = it; finished = true }
        }
        if (closed) {
            return EpubImportResult.Failure(
                ImportError("SESSION_CLOSED", "EPUB session was closed during assembly")
            ).also { lastResult = it; finished = true }
        }

        val sourceInfo = EpubSourceInfo(
            containerName = file.name,
            epubVersion = preflight.epubVersion,
            resources = resourceSources.toList(),
            spine = spineItems.mapIndexed { index, item ->
                item.copy(chapterId = spineToChapter[index]?.let { document.chapters[it].id })
            },
            readiumWarnings = readiumWarnings,
            networkRequests = blockingHttp.attempts,
        )
        val result = EpubImportResult.Success(
            document = document,
            sourceInfo = sourceInfo,
            stats = EpubStats(
                openMillis = openMillis,
                firstChapterMillis = firstChapterMillis,
                fullMillis = millisSinceSessionStart(),
                chapters = document.chapters.size,
                blocks = document.chapters.sumOf { it.blocks.size },
                contentChars = document.content.length,
                sourceChars = document.sourceText.length,
                totalUncompressedBytes = preflight.totalUncompressedBytes,
                entries = preflight.entryCount,
                resourceBytesRead = bounded.stats.bytesRead,
                readLimitHits = bounded.stats.limitHits,
            ),
        )
        lastResult = result
        finished = true
        return result
    }

    override fun close() {
        synchronized(closeLock) {
            if (closed) return
            closed = true
        }
        runCatching { publication.close() }
        runCatching { asset.close() }
    }

    private fun findTocTitle(links: List<TocLinkInternal>, spineIndex: Int): String? {
        for (link in links) {
            if (link.chapterSpineIndex == spineIndex &&
                link.title.isNotBlank() && link.title != "Sin título"
            ) {
                return link.title
            }
            findTocTitle(link.children, spineIndex)?.let { return it }
        }
        return null
    }

    private fun toTocDraft(link: TocLinkInternal, spineToChapter: Map<Int, Int>): TocDraft {
        val chapterIndex = link.chapterSpineIndex?.let { spineToChapter[it] }
        val blockIndex = if (chapterIndex != null && link.fragment != null) {
            chapterAnchors.getOrNull(chapterIndex)?.get(link.fragment)
        } else {
            null
        }
        if (chapterIndex == null) {
            warnings += ImportWarning(
                "TOC_CHAPTER_UNRESOLVED",
                "TOC entry does not point to a readable spine chapter: ${link.href}",
            )
        } else if (link.fragment != null && blockIndex == null) {
            warnings += ImportWarning(
                "TOC_FRAGMENT_UNRESOLVED",
                "TOC fragment has no block target: ${link.href}",
            )
        }
        return TocDraft(
            title = link.title,
            chapterIndex = chapterIndex,
            blockIndex = blockIndex,
            children = link.children.map { toTocDraft(it, spineToChapter) },
        )
    }

    private fun assemble(chapters: List<ChapterDraft>, toc: List<TocDraft>): Document {
        val firstEncoding = resourceSources.firstOrNull()?.encoding ?: EncodingKind.UTF_8
        val mixedEncoding = resourceSources.map { it.encoding }.distinct().size > 1
        return DocumentAssembler.assemble(
            title = title,
            source = DocumentSource(file.name, SourceKind.EPUB, "application/epub+zip"),
            sourceText = sourceBuilder.toString(),
            encoding = firstEncoding,
            hadBom = resourceSources.firstOrNull()?.hadBom ?: false,
            ambiguousEncoding = mixedEncoding || resourceSources.any { it.ambiguousEncoding },
            warnings = warnings.distinctBy { it.code to it.message },
            chapters = chapters,
            metadata = metadata,
            languageTag = languageTag,
            toc = toc,
        )
    }

    private fun appendSource(
        decoded: net.awkay.spanishreader.poc05a.document.DecodedText,
        path: String,
        mediaType: String?,
    ): Int {
        if (sourceBuilder.isNotEmpty()) sourceBuilder.append(SOURCE_SEPARATOR)
        val start = sourceBuilder.length
        sourceBuilder.append(decoded.text)
        resourceSources += EpubResourceSource(
            href = path,
            mediaType = mediaType,
            encoding = decoded.encoding,
            hadBom = decoded.hadBom,
            ambiguousEncoding = decoded.ambiguous,
            sourceStartUtf16 = start,
            sourceEndUtf16 = sourceBuilder.length,
        )
        return start
    }

    private suspend fun readResource(resource: Resource, maxBytes: Long): ByteArray {
        val length = resource.length().getOrNull()
        if (length != null && length > maxBytes) {
            throw EpubLimitException(
                "RESOURCE_TOO_LARGE",
                "Spine resource is $length bytes; max is $maxBytes",
            )
        }
        val range = if (length != null) {
            if (length <= 0) 0L..0L else 0L..(length - 1)
        } else {
            null
        }
        return when (val result = resource.read(range)) {
            is Try.Success -> {
                if (result.value.size > maxBytes) {
                    throw EpubLimitException(
                        "RESOURCE_TOO_LARGE",
                        "Spine resource exceeds $maxBytes bytes",
                    )
                }
                result.value
            }
            is Try.Failure -> throw EpubResourceReadException(result.value)
        }
    }

    private fun millisSinceSessionStart(): Long = millisSince(openStartNanos)

    private val openStartNanos: Long = System.nanoTime() - openMillis * 1_000_000

    private fun millisSince(started: Long): Long = (System.nanoTime() - started) / 1_000_000

    private companion object {
        const val SOURCE_SEPARATOR = "\n\n"
    }
}

private class EpubResourceReadException(val error: ReadError) : RuntimeException(error.message)

private fun TocLinkInternal.toPublic(): EpubTocLink = EpubTocLink(
    title = title,
    href = href,
    children = children.map { it.toPublic() },
)
