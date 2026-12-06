package net.awkay.spanishreader.poc05c.web

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import net.awkay.spanishreader.poc05a.document.DecodeResult
import net.awkay.spanishreader.poc05a.document.EncodingKind
import net.awkay.spanishreader.poc05a.document.EncodingPolicy
import net.awkay.spanishreader.poc05a.document.ImportWarning
import net.awkay.spanishreader.poc05a.document.TextDecoder

internal object WebHtmlDecoder {
    sealed interface Result {
        data class Success(val value: DecodedHtml) : Result
        data class Failure(val code: String, val message: String) : Result
    }

    data class DecodedHtml(
        val html: String,
        val encoding: EncodingKind,
        val hadBom: Boolean,
        val ambiguous: Boolean,
        val warnings: List<ImportWarning>,
    )

    private val attributePattern = Regex(
        "([A-Za-z_:][-A-Za-z0-9_:.]*)\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)",
    )
    private val contentCharsetPattern = Regex(
        "(?<![\\w-])charset\\s*=\\s*[\"']?([A-Za-z0-9._:-]+)",
        RegexOption.IGNORE_CASE,
    )
    private val commentPattern = Regex("(?s)<!--.*?-->")
    private val scriptStylePattern = Regex("(?is)<(script|style)\\b[^>]*>.*?</\\1\\s*>")
    private val utf8Bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    private val utf16LeBom = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
    private val utf16BeBom = byteArrayOf(0xFE.toByte(), 0xFF.toByte())
    private val utf32LeBom = byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x00, 0x00)
    private val utf32BeBom = byteArrayOf(0x00, 0x00, 0xFE.toByte(), 0xFF.toByte())

    fun decode(bytes: ByteArray, contentType: String): Result {
        if (startsWith(bytes, utf32LeBom) || startsWith(bytes, utf32BeBom)) {
            return Result.Failure("UNSUPPORTED_BOM", "UTF-32 BOM is not supported")
        }
        val declared = httpCharset(contentType)
            ?: sniffMetaCharset(bytes)
        val bom = when {
            startsWith(bytes, utf8Bom) -> EncodingKind.UTF_8
            startsWith(bytes, utf16LeBom) -> EncodingKind.UTF_16_LE
            startsWith(bytes, utf16BeBom) -> EncodingKind.UTF_16_BE
            else -> null
        }
        if (bom != null) {
            val decoded = when (val result = TextDecoder.decode(bytes, EncodingPolicy.STRICT)) {
                is DecodeResult.Success -> result.decoded
                is DecodeResult.Failure -> return Result.Failure(result.error.code, result.error.message)
            }
            val warnings = if (declared != null && normalizeCharset(declared) != bom) {
                listOf(
                    ImportWarning(
                        "CHARSET_HEADER_IGNORED",
                        "Declared charset $declared conflicts with BOM; BOM is used",
                    )
                )
            } else {
                emptyList()
            }
            return Result.Success(
                DecodedHtml(
                    html = decoded.text,
                    encoding = decoded.encoding,
                    hadBom = true,
                    ambiguous = false,
                    warnings = warnings,
                )
            )
        }

        val encoding = declared?.let(::normalizeCharset)
            ?: EncodingKind.UTF_8
        if (declared != null && normalizeCharset(declared) == null) {
            return Result.Failure("UNSUPPORTED_CHARSET", "Unsupported charset: $declared")
        }
        if (declared == null) {
            return when (val result = TextDecoder.decode(bytes, EncodingPolicy.WINDOWS_1252_FALLBACK)) {
                is DecodeResult.Success -> Result.Success(
                    DecodedHtml(
                        html = result.decoded.text,
                        encoding = result.decoded.encoding,
                        hadBom = false,
                        ambiguous = result.decoded.ambiguous,
                        warnings = result.decoded.warnings,
                    )
                )
                is DecodeResult.Failure -> Result.Failure(result.error.code, result.error.message)
            }
        }

        return when (encoding) {
            EncodingKind.UTF_8 -> when (val result = TextDecoder.decode(bytes, EncodingPolicy.STRICT)) {
                is DecodeResult.Success -> Result.Success(
                    DecodedHtml(
                        html = result.decoded.text,
                        encoding = EncodingKind.UTF_8,
                        hadBom = false,
                        ambiguous = false,
                        warnings = emptyList(),
                    )
                )
                is DecodeResult.Failure -> Result.Failure(result.error.code, result.error.message)
            }
            EncodingKind.UTF_16_LE -> decodeWithCharset(bytes, Charsets.UTF_16LE, EncodingKind.UTF_16_LE)
            EncodingKind.UTF_16_BE -> decodeWithCharset(bytes, Charsets.UTF_16BE, EncodingKind.UTF_16_BE)
            EncodingKind.WINDOWS_1252 -> decodeWithCharset(
                bytes,
                Charset.forName("windows-1252"),
                EncodingKind.WINDOWS_1252,
            )
        }
    }

    private fun decodeWithCharset(
        bytes: ByteArray,
        charset: Charset,
        encoding: EncodingKind,
    ): Result = try {
        val decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        Result.Success(
            DecodedHtml(
                html = decoder.decode(ByteBuffer.wrap(bytes)).toString(),
                encoding = encoding,
                hadBom = false,
                ambiguous = false,
                warnings = emptyList(),
            )
        )
    } catch (_: CharacterCodingException) {
        Result.Failure("UNDECODABLE", "Body is not valid $encoding")
    }

    private fun httpCharset(contentType: String): String? {
        val parameters = mutableListOf<String>()
        var start = 0
        var quoted = false
        var escaped = false
        contentType.forEachIndexed { index, char ->
            when {
                escaped -> escaped = false
                quoted && char == '\\' -> escaped = true
                char == '"' -> quoted = !quoted
                char == ';' && !quoted -> {
                    parameters += contentType.substring(start, index)
                    start = index + 1
                }
            }
        }
        parameters += contentType.substring(start)
        return parameters.drop(1).firstNotNullOfOrNull { parameter ->
            val equals = parameter.indexOf('=')
            if (equals < 0) return@firstNotNullOfOrNull null
            val name = parameter.substring(0, equals).trim()
            if (!name.equals("charset", ignoreCase = true)) return@firstNotNullOfOrNull null
            unquote(parameter.substring(equals + 1).trim()).takeIf { it.isNotEmpty() }
        }
    }

    private fun sniffMetaCharset(bytes: ByteArray): String? {
        val prefix = String(bytes, 0, minOf(bytes.size, 4096), Charset.forName("ISO-8859-1"))
            .replace(commentPattern, " ")
            .replace(scriptStylePattern, " ")
        for (tag in metaTags(prefix)) {
            val attributes = attributePattern.findAll(tag).associate { match ->
                match.groupValues[1].lowercase() to unquote(match.groupValues[2].trim())
            }
            val charset = attributes["charset"]?.takeIf { it.isNotEmpty() }
            if (charset != null) return charset
            val httpEquiv = attributes["http-equiv"]?.trim()
            val content = attributes["content"]
            if (httpEquiv != null &&
                httpEquiv.equals("content-type", ignoreCase = true) &&
                content != null
            ) {
                contentCharsetPattern.find(content)?.groupValues?.get(1)?.let { return it }
            }
        }
        return null
    }

    private fun metaTags(html: String): Sequence<String> = sequence {
        var index = 0
        var inTag = false
        var quote: Char? = null
        var metaStart = -1
        while (index < html.length) {
            val char = html[index]
            if (!inTag) {
                if (char == '<') {
                    val next = html.getOrNull(index + 1)
                    if (next != null && (next.isLetter() || next == '/' || next == '!' || next == '?')) {
                        inTag = true
                        metaStart = if (isMetaStart(html, index)) index else -1
                        quote = null
                    }
                }
                index += 1
                continue
            }
            if (quote != null) {
                if (char == quote) quote = null
                index += 1
                continue
            }
            when (char) {
                '"', '\'' -> quote = char
                '>' -> {
                    if (metaStart >= 0) yield(html.substring(metaStart, index + 1))
                    inTag = false
                    metaStart = -1
                }
            }
            index += 1
        }
    }

    private fun isMetaStart(html: String, start: Int): Boolean {
        if (!html.regionMatches(start, "<meta", 0, 5, ignoreCase = true)) return false
        val after = start + 5
        if (after >= html.length) return true
        val next = html[after]
        return isHtmlSpace(next) || next == '/' || next == '>'
    }

    private fun isHtmlSpace(char: Char): Boolean =
        char == ' ' || char == '\t' || char == '\n' || char == '\r' || char == '\u000C'


    private fun unquote(value: String): String {
        if (value.length >= 2 &&
            ((value.first() == '"' && value.last() == '"') ||
                (value.first() == '\'' && value.last() == '\''))
        ) {
            return value.substring(1, value.length - 1)
        }
        return value
    }

    private fun normalizeCharset(value: String): EncodingKind? = when (value.trim().lowercase()) {
        "utf-8", "utf8", "us-ascii", "ascii" -> EncodingKind.UTF_8
        "utf-16", "utf-16le", "utf16", "utf16le" -> EncodingKind.UTF_16_LE
        "utf-16be", "utf16be" -> EncodingKind.UTF_16_BE
        "windows-1252", "cp1252", "iso-8859-1", "latin1", "latin-1" -> EncodingKind.WINDOWS_1252
        else -> null
    }

    private fun startsWith(bytes: ByteArray, prefix: ByteArray): Boolean =
        bytes.size >= prefix.size && prefix.indices.all { bytes[it] == prefix[it] }
}
