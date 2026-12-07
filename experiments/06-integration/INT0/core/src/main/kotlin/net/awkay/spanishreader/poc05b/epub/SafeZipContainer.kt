package net.awkay.spanishreader.poc05b.epub

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import org.readium.r2.shared.util.AbsoluteUrl
import org.readium.r2.shared.util.Try
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.data.Container
import org.readium.r2.shared.util.data.ReadError
import org.readium.r2.shared.util.resource.Resource

/**
 * Read-only ZIP container used instead of Readium's AssetRetriever. The EPUB
 * package has already been preflighted, so we can open the validated archive
 * directly and avoid format/DRM sniffing reads outside BoundedContainer.
 */
internal class SafeZipContainer(file: File) : Container<Resource> {
    private val zip = ZipFile(file)
    private val entriesByName: Map<String, ZipEntry> = zip.entries().asSequence()
        .filterNot { it.isDirectory }
        .associateBy { it.name }
    private val urls: Map<Url, ZipEntry> = entriesByName.mapNotNull { (name, entry) ->
        Url(name)?.let { it to entry }
    }.toMap()

    override val entries: Set<Url> get() = urls.keys

    override fun get(url: Url): Resource? {
        val entry = urls[url] ?: return null
        return EntryResource(url, entry)
    }

    override fun close() {
        runCatching { zip.close() }
    }

    private inner class EntryResource(
        private val url: Url,
        private val entry: ZipEntry,
    ) : Resource {
        override val sourceUrl: AbsoluteUrl? = null

        override suspend fun properties(): Try<Resource.Properties, ReadError> =
            Try.success(Resource.Properties())

        override suspend fun length(): Try<Long, ReadError> =
            entry.size.takeIf { it >= 0 }
                ?.let { Try.success(it) }
                ?: Try.failure(ReadError.Decoding("ZIP entry has no length: $url"))

        override suspend fun read(range: LongRange?): Try<ByteArray, ReadError> {
            return try {
                zip.getInputStream(entry).use { input ->
                    if (range == null) {
                        Try.success(input.readBytes())
                    } else {
                        if (range.first < 0 || range.last < range.first) {
                            return Try.success(ByteArray(0))
                        }
                        skipFully(input, range.first)
                        val wanted = range.last - range.first + 1
                        Try.success(readAtMost(input, wanted))
                    }
                }
            } catch (error: ZipException) {
                Try.failure(ReadError.Decoding(error))
            } catch (error: IOException) {
                Try.failure(ReadError.Decoding("ZIP entry cannot be read: ${error.message}"))
            }
        }

        override fun close() = Unit
    }

    private fun skipFully(input: InputStream, count: Long) {
        var remaining = count
        while (remaining > 0) {
            val skipped = input.skip(remaining)
            if (skipped > 0) {
                remaining -= skipped
            } else if (input.read() < 0) {
                return
            } else {
                remaining -= 1
            }
        }
    }

    private fun readAtMost(input: InputStream, count: Long): ByteArray {
        val max = count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val buffer = ByteArray(max)
        var offset = 0
        while (offset < max) {
            val read = input.read(buffer, offset, max - offset)
            if (read < 0) break
            offset += read
        }
        return if (offset == buffer.size) buffer else buffer.copyOf(offset)
    }
}
