package net.awkay.spanishreader.poc05b.epub

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

internal object EpubHref {
    data class Resolved(val path: String, val fragment: String? = null)

    enum class Kind { INTERNAL, EXTERNAL, UNSAFE }

    private val SCHEME = Regex("^([A-Za-z][A-Za-z0-9+.-]*):")
    private val UNSAFE_SCHEMES = setOf(
        "javascript", "data", "vbscript", "file", "intent", "content", "android", "jar",
    )
    private val EXTERNAL_SCHEMES = setOf("http", "https", "mailto", "tel")

    fun kind(href: String): Kind {
        val scheme = SCHEME.find(href.trim())?.groupValues?.get(1)?.lowercase()
            ?: return Kind.INTERNAL
        return when (scheme) {
            in UNSAFE_SCHEMES -> Kind.UNSAFE
            in EXTERNAL_SCHEMES -> Kind.EXTERNAL
            else -> Kind.UNSAFE
        }
    }

    /**
     * Resolves an intra-container href against [basePath]. Returns null for
     * absolute paths, path traversal, malformed percent escapes or external
     * schemes. Fragments are percent-decoded for anchor lookup.
     */
    fun resolve(basePath: String, href: String): Resolved? {
        val value = href.trim()
        if (value.isEmpty()) return Resolved(basePath)
        if (kind(value) != Kind.INTERNAL) return null

        val withoutFragment = value.substringBefore('#')
        val fragmentRaw = value.substringAfter('#', missingDelimiterValue = "")
        val pathPart = withoutFragment.substringBefore('?')
        val decodedPath = percentDecode(pathPart) ?: return null
        val decodedFragment = if (fragmentRaw.isEmpty()) null else percentDecode(fragmentRaw) ?: return null

        if (decodedPath.isEmpty()) {
            return Resolved(basePath, decodedFragment)
        }
        if (decodedPath.startsWith("/") || decodedPath.startsWith("\\") || decodedPath.contains('\\')) {
            return null
        }

        val baseDir = basePath.substringBeforeLast('/', missingDelimiterValue = "")
        val segments = mutableListOf<String>()
        (if (baseDir.isEmpty()) emptyList() else baseDir.split('/')).forEach { segment ->
            if (segment.isNotEmpty()) segments.add(segment)
        }
        decodedPath.split('/').forEach { segment ->
            when (segment) {
                "", "." -> return null
                ".." -> if (segments.isEmpty()) return null else segments.removeAt(segments.lastIndex)
                else -> segments.add(segment)
            }
        }
        if (segments.isEmpty()) return null
        return Resolved(segments.joinToString("/"), decodedFragment)
    }

    fun percentDecode(value: String): String? {
        if (value.indexOf('%') < 0) return value
        val bytes = ByteArrayOutputStream(value.length)
        var index = 0
        while (index < value.length) {
            val char = value[index]
            if (char == '%') {
                if (index + 2 >= value.length) return null
                val high = value[index + 1].digitToIntOrNull(16) ?: return null
                val low = value[index + 2].digitToIntOrNull(16) ?: return null
                bytes.write((high shl 4) or low)
                index += 3
            } else {
                val encoded = char.toString().toByteArray(Charsets.UTF_8)
                bytes.write(encoded, 0, encoded.size)
                index += 1
            }
        }
        return try {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes.toByteArray())).toString()
        } catch (_: Exception) {
            null
        }
    }
}
