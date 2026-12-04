package net.awkay.spanishreader.integration.core.model

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.MessageDigest

/**
 * The one INT0 hash encoding. Fields are UTF-8, prefixed by their 4-byte big-endian
 * byte length. A null field is encoded as a single 0x00; a present field as 0x01 followed
 * by its length and bytes. Integers are passed as canonical decimal strings.
 */
object CanonicalHash {
    fun hash(domain: String, fields: List<String?>): String {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.write(domain.toByteArray(Charsets.UTF_8))
            out.writeByte(0)
            fields.forEach { field ->
                if (field == null) {
                    out.writeByte(0)
                } else {
                    val encoded = field.toByteArray(Charsets.UTF_8)
                    out.writeByte(1)
                    out.writeInt(encoded.size)
                    out.write(encoded)
                }
            }
        }
        return MessageDigest.getInstance("SHA-256")
            .digest(bytes.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    fun document(modelVersion: String, blocksRevision: Int, sourceText: String): String =
        hash("int0-doc-v1", listOf(modelVersion, blocksRevision.toString(), sourceText))

    fun block(text: String): String =
        hash("int0-block-v1", listOf(text))

    fun occurrence(
        documentId: String,
        blockId: String,
        startUtf16: Int,
        endUtf16: Int,
        normalizedSurface: String,
        blockTextHash: String,
    ): String = hash(
        "int0-occ-v1",
        listOf(
            documentId, blockId, startUtf16.toString(), endUtf16.toString(),
            normalizedSurface, blockTextHash,
        ),
    )

    fun displayPayload(fields: List<String?>): String = hash("int0-display-v1", fields)

    /**
     * Canonical identity of one qualified encounter sentence. The domain is separate
     * from the lookup occurrence domain so an encounter digest can never collide with
     * a lookup digest, even for the same text range.
     */
    fun sentenceKey(
        lexicalUnitId: String,
        contentHash: String,
        documentModelVersion: String,
        blocksRevision: Int,
        blockOrdinal: Int,
        blockTextHash: String,
        sentenceStartUtf16: Int,
        sentenceEndUtf16: Int,
    ): String = hash(
        "int0-sentence-v1",
        listOf(
            lexicalUnitId,
            contentHash,
            documentModelVersion,
            blocksRevision.toString(),
            blockOrdinal.toString(),
            blockTextHash,
            sentenceStartUtf16.toString(),
            sentenceEndUtf16.toString(),
        ),
    )
}
