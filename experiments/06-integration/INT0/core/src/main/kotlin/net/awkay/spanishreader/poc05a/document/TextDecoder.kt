package net.awkay.spanishreader.poc05a.document

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

data class DecodedText(
    val text: String,
    val encoding: EncodingKind,
    val hadBom: Boolean,
    val ambiguous: Boolean,
    val warnings: List<ImportWarning>,
)

sealed interface DecodeResult {
    data class Success(val decoded: DecodedText) : DecodeResult
    data class Failure(val error: ImportError) : DecodeResult
}

/**
 * Encoding policy for PoC 05A.
 *
 * Windows-1252 is never inferred silently: it is used only when the caller
 * explicitly selects [EncodingPolicy.WINDOWS_1252_FALLBACK] and strict UTF-8
 * fails. The result is marked ambiguous and carries a warning.
 */
object TextDecoder {
    private val UTF8_BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    private val UTF16_LE_BOM = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
    private val UTF16_BE_BOM = byteArrayOf(0xFE.toByte(), 0xFF.toByte())
    private val UTF32_LE_BOM = byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x00, 0x00)
    private val UTF32_BE_BOM = byteArrayOf(0x00, 0x00, 0xFE.toByte(), 0xFF.toByte())
    private val WINDOWS_1252 = Charset.forName("windows-1252")

    fun decode(
        bytes: ByteArray,
        policy: EncodingPolicy = EncodingPolicy.STRICT,
        maxBytes: Int = ImportLimits().maxBytes,
    ): DecodeResult {
        if (bytes.size > maxBytes) {
            return DecodeResult.Failure(
                ImportError("TOO_LARGE", "Input is ${bytes.size} bytes; max is $maxBytes")
            )
        }
        if (startsWith(bytes, UTF32_LE_BOM) || startsWith(bytes, UTF32_BE_BOM)) {
            return DecodeResult.Failure(ImportError("UNSUPPORTED_BOM", "UTF-32 BOM is not supported"))
        }
        return when {
            startsWith(bytes, UTF8_BOM) -> decodeStrict(bytes, 3, Charsets.UTF_8, EncodingKind.UTF_8, hadBom = true)
                ?: DecodeResult.Failure(ImportError("INVALID_UTF8", "Malformed UTF-8 after UTF-8 BOM"))
            startsWith(bytes, UTF16_LE_BOM) -> decodeStrict(
                bytes, 2, Charsets.UTF_16LE, EncodingKind.UTF_16_LE, hadBom = true
            ) ?: DecodeResult.Failure(ImportError("INVALID_UTF16", "Malformed UTF-16LE after BOM"))
            startsWith(bytes, UTF16_BE_BOM) -> decodeStrict(
                bytes, 2, Charsets.UTF_16BE, EncodingKind.UTF_16_BE, hadBom = true
            ) ?: DecodeResult.Failure(ImportError("INVALID_UTF16", "Malformed UTF-16BE after BOM"))
            else -> {
                decodeStrict(bytes, 0, Charsets.UTF_8, EncodingKind.UTF_8, hadBom = false)
                    ?: if (policy == EncodingPolicy.WINDOWS_1252_FALLBACK) {
                        decodeWindows1252(bytes)
                    } else {
                        DecodeResult.Failure(
                            ImportError(
                                "INVALID_UTF8",
                                "Input is not valid UTF-8; Windows-1252 fallback is not enabled",
                            )
                        )
                    }
            }
        }
    }

    private fun decodeStrict(
        bytes: ByteArray,
        offset: Int,
        charset: Charset,
        encoding: EncodingKind,
        hadBom: Boolean,
    ): DecodeResult? {
        return try {
            val decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val text = decoder.decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString()
            DecodeResult.Success(DecodedText(text, encoding, hadBom, ambiguous = false, warnings = emptyList()))
        } catch (_: CharacterCodingException) {
            null
        }
    }

    private fun decodeWindows1252(bytes: ByteArray): DecodeResult {
        return try {
            val decoder = WINDOWS_1252.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val text = decoder.decode(ByteBuffer.wrap(bytes)).toString()
            DecodeResult.Success(
                DecodedText(
                    text = text,
                    encoding = EncodingKind.WINDOWS_1252,
                    hadBom = false,
                    ambiguous = true,
                    warnings = listOf(
                        ImportWarning(
                            "WINDOWS_1252_FALLBACK",
                            "Invalid UTF-8; decoded as Windows-1252 with explicit fallback policy. Encoding is ambiguous.",
                        )
                    ),
                )
            )
        } catch (_: CharacterCodingException) {
            DecodeResult.Failure(
                ImportError("UNDECODABLE", "Input is neither valid UTF-8 nor decodable Windows-1252")
            )
        }
    }

    private fun startsWith(bytes: ByteArray, prefix: ByteArray): Boolean =
        bytes.size >= prefix.size && prefix.indices.all { bytes[it] == prefix[it] }
}
