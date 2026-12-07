package net.awkay.spanishreader.poc05b.epub

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import org.readium.r2.shared.util.AbsoluteUrl
import org.readium.r2.shared.util.Try
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.data.Container
import org.readium.r2.shared.util.data.ReadError
import org.readium.r2.shared.util.resource.Resource

/**
 * Enforces an actual-byte budget around every Readium resource read, including
 * the OPF navigation/NCX reads that Readium performs before our TOC handling.
 * Declared ZIP sizes are not trusted: the returned byte array is measured.
 */
internal class BoundedContainer(
    private val delegate: Container<Resource>,
    private val limits: EpubLimits,
    navigationPaths: Set<String>,
) : Container<Resource> {
    private val navigationPaths = navigationPaths.map { it.removePrefix("/") }.toSet()
    private val remaining = AtomicLong(limits.maxReadBytes)
    private val bytesRead = AtomicLong(0)
    private val reads = AtomicInteger(0)
    private val limitHits = AtomicInteger(0)

    val stats: BoundedContainerStats
        get() = BoundedContainerStats(
            bytesRead = bytesRead.get(),
            reads = reads.get(),
            limitHits = limitHits.get(),
            remainingBytes = remaining.get(),
        )

    override val sourceUrl: AbsoluteUrl? get() = delegate.sourceUrl
    override val entries: Set<Url> get() = delegate.entries

    override fun get(url: Url): Resource? {
        val resource = delegate[url] ?: return null
        val path = EpubHref.resolve("", url.toString())?.path
            ?: url.toString().substringBefore('#').substringBefore('?').removePrefix("/")
        val maxForResource = if (path in navigationPaths) {
            limits.maxNavigationBytes
        } else {
            limits.maxEntryUncompressedBytes
        }
        return BoundedResource(resource, path, maxForResource)
    }

    override fun close() {
        delegate.close()
    }

    private fun fail(message: String): Try<ByteArray, ReadError> {
        limitHits.incrementAndGet()
        return Try.failure(ReadError.Decoding(message))
    }

    private inner class BoundedResource(
        private val resource: Resource,
        private val path: String,
        private val maxForResource: Long,
    ) : Resource {
        override val sourceUrl: AbsoluteUrl? get() = resource.sourceUrl

        override suspend fun properties(): Try<Resource.Properties, ReadError> =
            resource.properties()

        override suspend fun length(): Try<Long, ReadError> = resource.length()

        override suspend fun read(range: LongRange?): Try<ByteArray, ReadError> {
            reads.incrementAndGet()
            val knownLength = resource.length().getOrNull()
            val requested = when {
                range != null -> {
                    if (range.last < range.first) 0L else range.last - range.first + 1
                }
                knownLength != null -> knownLength
                else -> maxForResource
            }
            if (requested > maxForResource) {
                return fail("Resource is too large for $path: $requested bytes")
            }
            val available = remaining.get()
            if (available <= 0 || requested > available) {
                return fail("Global read budget is exhausted for $path")
            }
            if (remaining.addAndGet(-requested) < 0) {
                remaining.addAndGet(requested)
                return fail("Global read budget was reserved concurrently for $path")
            }

            val delegatedRange = when {
                range != null -> range
                knownLength != null && knownLength <= 0 -> 0L..0L
                knownLength != null -> 0L..(knownLength - 1)
                else -> 0L..(requested - 1)
            }
            val result = try {
                resource.read(delegatedRange)
            } catch (error: Throwable) {
                remaining.addAndGet(requested)
                throw error
            }
            val bytes = when (result) {
                is Try.Success -> result.value
                is Try.Failure -> {
                    remaining.addAndGet(requested)
                    return result
                }
            }
            if (bytes.size > requested || bytes.size > maxForResource) {
                remaining.addAndGet(requested)
                return fail("Resource read exceeded its reserved range for $path")
            }
            if (knownLength == null && bytes.size.toLong() == requested) {
                // The resource did not expose a length and filled the whole
                // reservation. We cannot prove the read was complete.
                remaining.addAndGet(requested)
                return fail("Resource length cannot be verified within budget for $path")
            }
            remaining.addAndGet(requested - bytes.size.toLong())
            bytesRead.addAndGet(bytes.size.toLong())
            return Try.success(bytes)
        }

        override fun close() {
            resource.close()
        }
    }
}

internal data class BoundedContainerStats(
    val bytesRead: Long,
    val reads: Int,
    val limitHits: Int,
    val remainingBytes: Long,
)
