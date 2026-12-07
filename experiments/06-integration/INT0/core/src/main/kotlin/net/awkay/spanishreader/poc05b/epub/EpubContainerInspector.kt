package net.awkay.spanishreader.poc05b.epub

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipException
import java.util.zip.ZipFile
import net.awkay.spanishreader.poc05a.document.DecodeResult
import net.awkay.spanishreader.poc05a.document.EncodingPolicy
import net.awkay.spanishreader.poc05a.document.ImportError
import net.awkay.spanishreader.poc05a.document.ImportWarning
import net.awkay.spanishreader.poc05a.document.TextDecoder
import org.jsoup.Jsoup
import org.jsoup.nodes.Document as XmlDocument
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

internal data class EpubPreflight(
    val containerName: String,
    val opfPath: String,
    val epubVersion: String?,
    val entryNames: Set<String>,
    val spinePaths: List<String>,
    val navigationPaths: Set<String>,
    val entryCount: Int,
    val totalUncompressedBytes: Long,
    val warnings: List<ImportWarning>,
)

internal sealed interface PreflightResult {
    data class Success(val value: EpubPreflight) : PreflightResult
    data class Failure(val error: ImportError) : PreflightResult
}

/**
 * Validates the OCF ZIP before Readium opens it. This is deliberately a
 * separate, bounded pass: it detects traversal, duplicate names, ZIP bombs,
 * missing container/OPF/spine resources and DRM without extracting the book.
 */
internal object EpubContainerInspector {
    private const val CONTAINER_XML = "META-INF/container.xml"
    private const val ENCRYPTION_XML = "META-INF/encryption.xml"
    private const val MAX_CONTAINER_XML_BYTES = 1L * 1024 * 1024
    private const val MAX_OPF_BYTES = 4L * 1024 * 1024
    private const val MAX_ENCRYPTION_XML_BYTES = 1L * 1024 * 1024
    private val FONT_OBFUSCATION = setOf(
        "http://www.idpf.org/2008/embedding",
        "http://ns.adobe.com/pdf/enc#RC",
    )
    private val FONT_EXTENSIONS = setOf("otf", "ttf", "woff", "woff2")

    fun inspect(file: File, limits: EpubLimits): PreflightResult {
        if (!file.isFile) {
            return failure("FILE_NOT_FOUND", "EPUB file does not exist: ${file.path}")
        }
        if (file.length() > limits.maxContainerBytes) {
            return failure(
                "TOO_LARGE",
                "EPUB container is ${file.length()} bytes; max is ${limits.maxContainerBytes}",
            )
        }

        val warnings = mutableListOf<ImportWarning>()
        try {
            ZipFile(file).use { zip ->
                val names = linkedSetOf<String>()
                var totalUncompressed = 0L
                var entryCount = 0
                var firstEntryName: String? = null
                for (entry in zip.entries().asSequence()) {
                    if (firstEntryName == null) firstEntryName = entry.name
                    entryCount += 1
                    if (entryCount > limits.maxEntries) {
                        return failure(
                            "TOO_MANY_ENTRIES",
                            "ZIP contains more than ${limits.maxEntries} entries",
                        )
                    }
                    val name = entry.name
                    if (!isSafeEntryName(name)) {
                        return failure("PATH_TRAVERSAL", "Unsafe ZIP entry name: $name")
                    }
                    if (!names.add(name)) {
                        return failure("DUPLICATE_ENTRY", "Duplicate ZIP entry name: $name")
                    }
                    if (entry.isDirectory) continue

                    val size = entry.size
                    val compressed = entry.compressedSize
                    if (size < 0 || compressed < 0) {
                        return failure("INVALID_ZIP_ENTRY", "ZIP entry has unknown size: $name")
                    }
                    if (size > limits.maxEntryUncompressedBytes) {
                        return failure(
                            "RESOURCE_TOO_LARGE",
                            "ZIP entry $name is $size bytes; max is ${limits.maxEntryUncompressedBytes}",
                        )
                    }
                    val ratio = if (compressed == 0L) {
                        if (size == 0L) 1.0 else Double.POSITIVE_INFINITY
                    } else {
                        size.toDouble() / compressed.toDouble()
                    }
                    if (size > 1L * 1024 * 1024 && ratio > limits.maxCompressionRatio) {
                        return failure(
                            "ZIP_BOMB",
                            "ZIP entry $name has suspicious compression ratio: $size/$compressed",
                        )
                    }
                    totalUncompressed += size
                    if (totalUncompressed > limits.maxTotalUncompressedBytes) {
                        return failure(
                            "ZIP_BOMB",
                            "Uncompressed ZIP total exceeds ${limits.maxTotalUncompressedBytes} bytes",
                        )
                    }
                }
                if (entryCount == 0) {
                    return failure("BROKEN_ZIP", "ZIP contains no entries")
                }

                val mimetype = (readNamedEntry(zip, "mimetype", 100, "mimetype") as? EntryRead.Success)
                    ?.bytes
                    ?.toString(Charsets.UTF_8)
                    ?.trim()
                if (mimetype == null) {
                    warnings += ImportWarning("MIMETYPE_MISSING", "EPUB mimetype entry is missing")
                } else if (mimetype != "application/epub+zip") {
                    warnings += ImportWarning("MIMETYPE_INVALID", "Unexpected EPUB mimetype: $mimetype")
                }
                if (firstEntryName != "mimetype") {
                    warnings += ImportWarning("MIMETYPE_NOT_FIRST", "mimetype is not the first ZIP entry")
                }

                if (zip.getEntry("META-INF/license.lcpl") != null || zip.getEntry("META-INF/rights.xml") != null) {
                    return failure("DRM_UNSUPPORTED", "LCP/DRM metadata is present; DRM is not supported")
                }

                val containerRead = readNamedEntry(zip, CONTAINER_XML, MAX_CONTAINER_XML_BYTES, "container.xml")
                    ?: return failure("CONTAINER_XML_MISSING", "META-INF/container.xml is missing")
                val containerBytes = when (containerRead) {
                    is EntryRead.Success -> containerRead.bytes
                    is EntryRead.Failure -> return failure(containerRead.error.code, containerRead.error.message)
                }
                val containerXml = decodeXml(containerBytes, warnings)
                    ?: return failure("CONTAINER_XML_INVALID", "container.xml cannot be decoded")

                val rootfile = parseXml(containerXml)
                    ?.getElementsByTag("rootfile")
                    ?.firstOrNull()
                    ?: return failure("CONTAINER_XML_INVALID", "container.xml has no rootfile")
                val fullPath = rootfile.attr("full-path").trim()
                if (fullPath.isEmpty()) {
                    return failure("CONTAINER_XML_INVALID", "container.xml rootfile has no full-path")
                }
                val opfPath = EpubHref.resolve("", fullPath)?.path
                    ?: return failure("PATH_TRAVERSAL", "Unsafe OPF path: $fullPath")
                if (!names.contains(opfPath)) {
                    return failure("OPF_MISSING", "OPF is missing: $opfPath")
                }

                val opfRead = readNamedEntry(zip, opfPath, MAX_OPF_BYTES, "OPF")
                    ?: return failure("OPF_MISSING", "OPF is missing: $opfPath")
                val opfBytes = when (opfRead) {
                    is EntryRead.Success -> opfRead.bytes
                    is EntryRead.Failure -> return failure(opfRead.error.code, opfRead.error.message)
                }
                val opfXml = decodeXml(opfBytes, warnings)
                    ?: return failure("OPF_INVALID", "OPF cannot be decoded")
                val opf = parseXml(opfXml)
                    ?: return failure("OPF_INVALID", "OPF is not valid XML")
                val packageElement = opf.getElementsByTag("package").firstOrNull()
                    ?: return failure("OPF_INVALID", "OPF has no package element")
                val version = packageElement.attr("version").trim().ifBlank { null }

                val manifest = mutableMapOf<String, String>()
                val manifestMediaTypes = mutableMapOf<String, String>()
                val navigationPaths = linkedSetOf<String>()
                for (item in opf.select("manifest item")) {
                    val id = item.attr("id").trim()
                    val href = item.attr("href").trim()
                    if (id.isEmpty() || href.isEmpty()) continue
                    if (manifest.put(id, href) != null) {
                        return failure("DUPLICATE_MANIFEST_ID", "Duplicate OPF manifest id: $id")
                    }
                    val mediaType = item.attr("media-type").trim().lowercase()
                    EpubHref.resolve(opfPath, href)?.path?.let { path ->
                        if (mediaType.isNotEmpty()) manifestMediaTypes[path] = mediaType
                    }
                    val properties = item.attr("properties").split(Regex("\\s+"))
                    val isNavigation = mediaType == "application/x-dtbncx+xml" ||
                        properties.any { it == "nav" }
                    if (isNavigation) {
                        val resolved = EpubHref.resolve(opfPath, href)
                        if (resolved == null) {
                            return failure("PATH_TRAVERSAL", "Unsafe navigation path: $href")
                        }
                        navigationPaths += resolved.path
                    }
                }
                val spineTocId = opf.selectFirst("spine")?.attr("toc")?.trim().orEmpty()
                manifest[spineTocId]?.let { tocHref ->
                    if (EpubHref.kind(tocHref) != EpubHref.Kind.INTERNAL) {
                        return failure("EXTERNAL_RESOURCE_BLOCKED", "External NCX navigation: $tocHref")
                    }
                    val resolved = EpubHref.resolve(opfPath, tocHref)
                        ?: return failure("PATH_TRAVERSAL", "Unsafe NCX path: $tocHref")
                    navigationPaths += resolved.path
                }

                val itemRefs = opf.select("spine itemref")
                if (itemRefs.isEmpty()) {
                    return failure("SPINE_EMPTY", "OPF spine has no itemref")
                }
                if (itemRefs.size > limits.maxChapters) {
                    return failure("TOO_MANY_CHAPTERS", "${itemRefs.size} spine items; max is ${limits.maxChapters}")
                }

                val spinePaths = mutableListOf<String>()
                for (itemRef in itemRefs) {
                    val idref = itemRef.attr("idref").trim()
                    val href = manifest[idref]
                    if (href == null) {
                        warnings += ImportWarning("SPINE_ITEM_MISSING", "Spine itemref points to unknown manifest id: $idref")
                        continue
                    }
                    if (EpubHref.kind(href) != EpubHref.Kind.INTERNAL) {
                        return failure("EXTERNAL_RESOURCE_BLOCKED", "Spine resource is not inside the EPUB: $href")
                    }
                    val resolved = EpubHref.resolve(opfPath, href)
                        ?: return failure("PATH_TRAVERSAL", "Unsafe spine path: $href")
                    spinePaths += resolved.path
                    if (!names.contains(resolved.path)) {
                        warnings += ImportWarning(
                            "SPINE_RESOURCE_MISSING",
                            "Spine resource is missing from the container: ${resolved.path}",
                        )
                    }
                }
                if (spinePaths.isEmpty()) {
                    return failure("SPINE_EMPTY", "OPF spine has no resolvable resources")
                }

                inspectNavigation(zip, names, navigationPaths, limits, warnings)
                    ?.let { return it }
                inspectEncryption(zip, names, spinePaths, manifestMediaTypes, warnings)
                    ?.let { return it }

                return PreflightResult.Success(
                    EpubPreflight(
                        containerName = file.name,
                        opfPath = opfPath,
                        epubVersion = version,
                        entryNames = names,
                        spinePaths = spinePaths,
                        navigationPaths = navigationPaths,
                        entryCount = entryCount,
                        totalUncompressedBytes = totalUncompressed,
                        warnings = warnings,
                    )
                )
            }
        } catch (error: ZipException) {
            return zipFailure(error)
        } catch (error: IOException) {
            return failure("BROKEN_ZIP", "ZIP cannot be read: ${error.message}")
        } catch (error: SecurityException) {
            return failure("BROKEN_ZIP", "ZIP cannot be read: ${error.message}")
        }
    }

    private fun zipFailure(error: ZipException): PreflightResult.Failure {
        val message = error.message.orEmpty()
        val lower = message.lowercase()
        val code = when {
            "invalid zip entry path" in lower || "invalid entry path" in lower || ".." in lower -> "PATH_TRAVERSAL"
            "duplicate entry" in lower -> "DUPLICATE_ENTRY"
            "encrypted" in lower -> "DRM_UNSUPPORTED"
            else -> "BROKEN_ZIP"
        }
        return failure(code, "ZIP is damaged: $message")
    }

    private fun inspectNavigation(
        zip: ZipFile,
        names: Set<String>,
        navigationPaths: Set<String>,
        limits: EpubLimits,
        warnings: MutableList<ImportWarning>,
    ): PreflightResult.Failure? {
        for (path in navigationPaths) {
            if (path !in names) {
                warnings += ImportWarning("TOC_RESOURCE_MISSING", "Navigation resource is missing: $path")
                continue
            }
            val read = readNamedEntry(zip, path, limits.maxNavigationBytes, "navigation")
                ?: continue
            val bytes = when (read) {
                is EntryRead.Success -> read.bytes
                is EntryRead.Failure -> {
                    val code = if (read.error.code == "RESOURCE_TOO_LARGE") "TOC_TOO_LARGE" else read.error.code
                    return failure(code, "Navigation cannot be read safely: ${read.error.message}")
                }
            }
            val xml = decodeXml(bytes, warnings) ?: run {
                warnings += ImportWarning("TOC_DECODE_FAILED", "Navigation resource cannot be decoded: $path")
                continue
            }
            val document = parseXml(xml) ?: run {
                warnings += ImportWarning("TOC_INVALID", "Navigation resource is not valid XML: $path")
                continue
            }
            val targetTags = setOf("li", "navpoint")
            val parentTags = setOf("ol", "ul", "navpoint")
            var count = 0
            for (element in document.getAllElements()) {
                if (localName(element) !in targetTags) continue
                count += 1
                if (count > limits.maxTocEntries) {
                    return failure(
                        "TOC_TOO_LARGE",
                        "Navigation has more than ${limits.maxTocEntries} nodes: $path",
                    )
                }
                var depth = 0
                var parent = element.parent()
                while (parent != null) {
                    if (localName(parent) in parentTags) depth += 1
                    parent = parent.parent()
                }
                if (depth > limits.maxTocDepth) {
                    return failure(
                        "TOC_TOO_DEEP",
                        "Navigation depth $depth exceeds ${limits.maxTocDepth}: $path",
                    )
                }
            }
        }
        return null
    }

    private fun localName(element: Element): String =
        element.tagName().substringAfterLast(':').lowercase()

    private val XMLENC_NS = "http://www.w3.org/2001/04/xmlenc#"

    private fun inspectEncryption(
        zip: ZipFile,
        names: Set<String>,
        spinePaths: List<String>,
        manifestMediaTypes: Map<String, String>,
        warnings: MutableList<ImportWarning>,
    ): PreflightResult.Failure? {
        if (!names.contains(ENCRYPTION_XML)) return null
        val read = readNamedEntry(zip, ENCRYPTION_XML, MAX_ENCRYPTION_XML_BYTES, "encryption.xml")
            ?: return failure("DRM_UNSUPPORTED", "META-INF/encryption.xml exists but cannot be read")
        val bytes = when (read) {
            is EntryRead.Success -> read.bytes
            is EntryRead.Failure -> return failure("DRM_UNSUPPORTED", "encryption.xml cannot be read")
        }
        val xml = decodeXml(bytes, warnings)
            ?: return failure("DRM_UNSUPPORTED", "encryption.xml cannot be decoded")
        val document = parseXml(xml)
            ?: return failure("DRM_UNSUPPORTED", "encryption.xml is not valid XML")
        val encrypted = document.getAllElements()
            .filter { localName(it) == "encrypteddata" }
        if (encrypted.isEmpty()) {
            warnings += ImportWarning("ENCRYPTION_XML_EMPTY", "encryption.xml has no EncryptedData")
            return null
        }
        for (element in encrypted) {
            if (namespaceOf(element) != XMLENC_NS) {
                return failure("DRM_UNSUPPORTED", "EncryptedData is not in the XML Encryption namespace")
            }
            val method = element.getAllElements()
                .firstOrNull { localName(it) == "encryptionmethod" }
                ?: return failure("DRM_UNSUPPORTED", "EncryptedData has no EncryptionMethod")
            val cipherData = element.getAllElements()
                .firstOrNull { localName(it) == "cipherdata" }
                ?: return failure("DRM_UNSUPPORTED", "EncryptedData has no CipherData")
            val cipherReferenceElement = cipherData.getAllElements()
                .firstOrNull { localName(it) == "cipherreference" }
                ?: return failure("DRM_UNSUPPORTED", "EncryptedData has no CipherReference")
            if (namespaceOf(method) != XMLENC_NS ||
                namespaceOf(cipherData) != XMLENC_NS ||
                namespaceOf(cipherReferenceElement) != XMLENC_NS
            ) {
                return failure("DRM_UNSUPPORTED", "Encryption metadata has a foreign namespace")
            }
            val algorithm = method.attr("Algorithm").trim()
            val cipherReference = cipherReferenceElement.attr("URI").trim()
            if (algorithm.isEmpty() || algorithm !in FONT_OBFUSCATION) {
                return failure(
                    "DRM_UNSUPPORTED",
                    "Unsupported EPUB encryption algorithm: $algorithm",
                )
            }
            // CipherReference is relative to the OCF root, not to the OPF.
            val target = EpubHref.resolve("", cipherReference)?.path
                ?: return failure("DRM_UNSUPPORTED", "Encryption has no valid CipherReference")
            if (target in spinePaths) {
                return failure("DRM_UNSUPPORTED", "Spine resource is encrypted: $target")
            }
            if (target !in names) {
                return failure("DRM_UNSUPPORTED", "Encrypted font target is missing: $target")
            }
            val mediaType = manifestMediaTypes[target].orEmpty()
            val extension = target.substringAfterLast('.', "").lowercase()
            val fontMediaType = mediaType.startsWith("font/") ||
                mediaType in setOf(
                    "application/vnd.ms-opentype",
                    "application/font-sfnt",
                    "application/font-woff",
                )
            if (extension !in FONT_EXTENSIONS || !fontMediaType) {
                return failure(
                    "DRM_UNSUPPORTED",
                    "Encrypted resource is not a declared font resource: $target",
                )
            }
            warnings += ImportWarning(
                "FONT_OBFUSCATION_IGNORED",
                "Font obfuscation is present; fonts are not imported",
            )
        }
        return null
    }

    private fun namespaceOf(element: Element): String? {
        val tag = element.tagName()
        val prefix = tag.substringBefore(':', missingDelimiterValue = "")
        val attrName = if (prefix.isEmpty()) "xmlns" else "xmlns:$prefix"
        var current: Element? = element
        while (current != null) {
            current.attributes().firstOrNull { it.key == attrName }?.let { return it.value }
            current = current.parent()
        }
        return null
    }

    private fun isSafeEntryName(name: String): Boolean {
        if (name.isEmpty() || name.length > 512) return false
        if (name.contains('\u0000') || name.contains('\\')) return false
        if (name.startsWith("/") || Regex("^[A-Za-z]:").containsMatchIn(name)) return false
        val withoutTrailing = name.removeSuffix("/")
        if (withoutTrailing.isEmpty()) return false
        return withoutTrailing.split('/').none { it.isEmpty() || it == "." || it == ".." }
    }

    private sealed interface EntryRead {
        data class Success(val bytes: ByteArray) : EntryRead
        data class Failure(val error: ImportError) : EntryRead
    }

    private fun readNamedEntry(
        zip: ZipFile,
        name: String,
        maxBytes: Long,
        label: String,
    ): EntryRead? {
        val entry = zip.getEntry(name) ?: return null
        if (entry.size > maxBytes) {
            return EntryRead.Failure(
                ImportError("RESOURCE_TOO_LARGE", "$label is ${entry.size} bytes; max is $maxBytes")
            )
        }
        return try {
            zip.getInputStream(entry).use { input ->
                EntryRead.Success(readBounded(input, maxBytes, label))
            }
        } catch (error: IOException) {
            EntryRead.Failure(ImportError("BROKEN_ZIP", "$label cannot be read: ${error.message}"))
        }
    }

    private fun readBounded(input: InputStream, maxBytes: Long, label: String): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) {
                throw IOException("$label exceeds $maxBytes bytes")
            }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun decodeXml(bytes: ByteArray, warnings: MutableList<ImportWarning>): String? {
        when (val strict = TextDecoder.decode(bytes, EncodingPolicy.STRICT, bytes.size)) {
            is DecodeResult.Success -> return strict.decoded.text
            is DecodeResult.Failure -> {
                when (val fallback = TextDecoder.decode(bytes, EncodingPolicy.WINDOWS_1252_FALLBACK, bytes.size)) {
                    is DecodeResult.Success -> {
                        warnings += fallback.decoded.warnings
                        warnings += ImportWarning(
                            "XML_ENCODING_FALLBACK",
                            "XML was not valid UTF-8/UTF-16; decoded as Windows-1252",
                        )
                        return fallback.decoded.text
                    }
                    is DecodeResult.Failure -> return null
                }
            }
        }
    }

    private fun parseXml(xml: String): XmlDocument? = try {
        Jsoup.parse(xml, "", Parser.xmlParser()).also(::requireBoundedMarkup)
    } catch (_: RuntimeException) {
        null
    }

    private fun failure(code: String, message: String): PreflightResult.Failure =
        PreflightResult.Failure(ImportError(code, message))
}


/** Bound the tree before Readium or the semantic adapter recursively consumes it. */
internal fun requireBoundedMarkup(root: org.jsoup.nodes.Node) {
    var node: org.jsoup.nodes.Node? = root.firstChild()
    var depth = 1
    var count = 0
    while (node != null && node !== root) {
        require(++count <= 100_000 && depth <= 96) { "EPUB markup exceeds its structural limit" }
        val child: org.jsoup.nodes.Node? = node.firstChild()
        if (child != null) {
            node = child
            depth++
        } else {
            while (node != null && node !== root && node.nextSibling() == null) {
                node = node.parent()
                depth--
            }
            node = node?.takeUnless { it === root }?.nextSibling()
        }
    }
}
