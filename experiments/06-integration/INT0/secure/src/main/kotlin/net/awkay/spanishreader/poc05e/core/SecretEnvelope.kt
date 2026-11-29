package net.awkay.spanishreader.poc05e.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

/** Versioned encrypted envelope stored outside Android Backup. */
data class SecretEnvelope(
    val version: Int,
    val iv: ByteArray,
    val ciphertext: ByteArray,
    val owner: String? = null,
) {
    init {
        require(version == VERSION || version == BOUND_VERSION) { "unsupported envelope version" }
        require(iv.isNotEmpty() && iv.size <= MAX_IV_BYTES) { "invalid IV length" }
        require(ciphertext.isNotEmpty() && ciphertext.size <= MAX_CIPHERTEXT_BYTES) { "invalid ciphertext length" }
        if (version == BOUND_VERSION) {
            require(!owner.isNullOrEmpty() && owner.toByteArray(Charsets.UTF_8).size <= MAX_OWNER_BYTES) {
                "invalid owner marker"
            }
        } else {
            require(owner == null) { "legacy envelope must not carry an owner" }
        }
    }

    fun encode(): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.write(MAGIC)
            out.writeByte(version)
            if (version == BOUND_VERSION) {
                val ownerBytes = owner!!.toByteArray(Charsets.UTF_8)
                out.writeByte(ownerBytes.size)
                out.write(ownerBytes)
            }
            out.writeByte(iv.size)
            out.write(iv)
            out.writeInt(ciphertext.size)
            out.write(ciphertext)
        }
        return bytes.toByteArray()
    }

    override fun equals(other: Any?): Boolean =
        other is SecretEnvelope && version == other.version && iv.contentEquals(other.iv) &&
            ciphertext.contentEquals(other.ciphertext) && owner == other.owner

    override fun hashCode(): Int =
        31 * (31 * (31 * version + iv.contentHashCode()) + ciphertext.contentHashCode()) +
            (owner?.hashCode() ?: 0)

    override fun toString(): String =
        "SecretEnvelope(version=$version, ivBytes=${iv.size}, ciphertextBytes=${ciphertext.size}, " +
            "owner=${owner != null})"

    companion object {
        const val VERSION = 1
        const val BOUND_VERSION = 2
        private val MAGIC = byteArrayOf('R'.code.toByte(), 'H'.code.toByte(), 'S'.code.toByte(), '1'.code.toByte())
        private const val MAX_IV_BYTES = 32
        private const val MAX_CIPHERTEXT_BYTES = 128 * 1024
        private const val MAX_OWNER_BYTES = 128
        const val MAX_ENCODED_BYTES = 4 + 1 + 1 + MAX_OWNER_BYTES + 1 + MAX_IV_BYTES + 4 + MAX_CIPHERTEXT_BYTES

        fun decode(bytes: ByteArray): SecretEnvelope {
            if (bytes.size < 12) throw SecretEnvelopeException("envelope is too short")
            if (bytes.size > MAX_ENCODED_BYTES) throw SecretEnvelopeException("envelope is too large")
            try {
                DataInputStream(ByteArrayInputStream(bytes)).use { input ->
                    val magic = ByteArray(MAGIC.size)
                    input.readFully(magic)
                    if (!magic.contentEquals(MAGIC)) throw SecretEnvelopeException("invalid envelope magic")
                    val version = input.readUnsignedByte()
                    if (version != VERSION && version != BOUND_VERSION) {
                        throw SecretEnvelopeException("unsupported envelope version")
                    }
                    val owner = if (version == BOUND_VERSION) {
                        val ownerLength = input.readUnsignedByte()
                        if (ownerLength !in 1..MAX_OWNER_BYTES) throw SecretEnvelopeException("invalid owner length")
                        val bytes = ByteArray(ownerLength)
                        input.readFully(bytes)
                        bytes.toString(Charsets.UTF_8)
                    } else {
                        null
                    }
                    val ivLength = input.readUnsignedByte()
                    if (ivLength !in 1..MAX_IV_BYTES) throw SecretEnvelopeException("invalid IV length")
                    val iv = ByteArray(ivLength)
                    input.readFully(iv)
                    val cipherLength = input.readInt()
                    if (cipherLength !in 1..MAX_CIPHERTEXT_BYTES) {
                        throw SecretEnvelopeException("invalid ciphertext length")
                    }
                    val ciphertext = ByteArray(cipherLength)
                    input.readFully(ciphertext)
                    if (input.available() != 0) throw SecretEnvelopeException("trailing envelope bytes")
                    return SecretEnvelope(version, iv, ciphertext, owner)
                }
            } catch (error: SecretEnvelopeException) {
                throw error
            } catch (_: IOException) {
                throw SecretEnvelopeException("truncated envelope")
            }
        }
    }
}

class SecretEnvelopeException(message: String) : Exception(message)

/** A profile id is an opaque, filesystem-safe identifier, never a secret. */
object SecretIds {
    private val PATTERN = Regex("[A-Za-z0-9._-]{1,64}")

    fun valid(id: String): Boolean = id.isNotEmpty() && id != "." && id != ".." && PATTERN.matches(id)

    fun requireValid(id: String): String {
        if (!valid(id)) throw SecretStoreException.InvalidProfile(id)
        return id
    }
}

/**
 * Derives a non-raw, collision-resistant profile id from a connection identity and its endpoint.
 *
 * The raw connection id is never used as a file name or Keystore alias. Including provider and
 * canonical endpoint means that changing the origin (or provider) cannot silently reuse a secret
 * that was saved for the previous endpoint.
 */
object SecretProfiles {
    private const val PREFIX = "c-"
    private val GENERATED_PROFILE = Regex("c-[0-9a-f]{62}|connection-[0-9a-f]{53}")

    /** A connection id that looks like a generated profile would make legacy/current ownership ambiguous. */
    fun isReservedProfileId(value: String): Boolean = GENERATED_PROFILE.matches(value)

    fun requireConnectionId(value: String): String {
        requireWellFormed(value, "connection id")
        if (isReservedProfileId(value)) throw IllegalArgumentException("connection id is a reserved profile id")
        return value
    }

    fun profileId(connectionId: String, provider: String, baseUrl: String): String {
        requireConnectionId(connectionId)
        requireWellFormed(provider, "provider")
        requireWellFormed(baseUrl, "base URL")
        val material = buildString {
            appendField("poc05e")
            appendField("v1")
            appendField(connectionId)
            appendField(provider.lowercase())
            appendField(normalizeBaseUrl(baseUrl))
        }
        val digest = sha256Hex(material)
        // SecretIds caps at 64 characters; 2 + 62 = 64 (248 bits of the digest).
        return PREFIX + digest.take(62)
    }

    /**
     * Profiles written by the experimental R1/R2 checkpoints. They are never used for lookup;
     * they exist only so an upgraded install can remove them explicitly and require re-entry.
     */
    fun legacyProfileIds(connectionId: String, provider: String, baseUrl: String): Set<String> {
        requireConnectionId(connectionId)
        requireWellFormed(provider, "provider")
        requireWellFormed(baseUrl, "base URL")
        val ids = linkedSetOf<String>()
        ids += if (SecretIds.valid(connectionId)) {
            connectionId
        } else {
            "connection-" + sha256Hex(connectionId).take(53)
        }
        ids += "c-" + sha256Hex(
            "poc05e|v1|$connectionId|${provider.lowercase()}|${normalizeBaseUrl(baseUrl)}",
        ).take(62)
        return ids
    }

    fun sameScope(providerA: String, baseUrlA: String, providerB: String, baseUrlB: String): Boolean {
        requireWellFormed(providerA, "provider")
        requireWellFormed(baseUrlA, "base URL")
        requireWellFormed(providerB, "provider")
        requireWellFormed(baseUrlB, "base URL")
        return providerA.equals(providerB, ignoreCase = true) &&
            normalizeBaseUrl(baseUrlA) == normalizeBaseUrl(baseUrlB)
    }

    /** Java strings can contain unpaired surrogates; UTF-8 encoding would replace them ambiguously. */
    fun isWellFormed(value: String): Boolean {
        var index = 0
        while (index < value.length) {
            val char = value[index]
            when {
                char.isHighSurrogate() -> {
                    if (index + 1 >= value.length || !value[index + 1].isLowSurrogate()) return false
                    index += 2
                }
                char.isLowSurrogate() -> return false
                else -> index += 1
            }
        }
        return true
    }

    fun requireWellFormed(value: String, field: String): String {
        if (!isWellFormed(value)) throw IllegalArgumentException("$field is not well-formed UTF-16")
        return value
    }

    private fun sha256Hex(value: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /** Length-prefixes a UTF-8 field so separators inside user-controlled values cannot collide. */
    private fun StringBuilder.appendField(value: String) {
        append(value.toByteArray(Charsets.UTF_8).size).append(':').append(value)
    }

    /**
     * Canonicalizes scheme/host case, default ports and a trailing slash. Path is retained because
     * `/v1` and `/v2` are different endpoints. Invalid URLs are hashed as-is; validation still
     * happens before any HTTP request.
     */
    fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim()
        return try {
            val uri = java.net.URI(trimmed)
            val scheme = uri.scheme?.lowercase() ?: return trimmed
            val host = uri.host?.lowercase() ?: return trimmed
            val explicitPort = uri.port
            val port = when {
                explicitPort >= 0 -> explicitPort
                scheme == "https" -> 443
                scheme == "http" -> 80
                else -> -1
            }
            val path = uri.rawPath.orEmpty().trimEnd('/')
            buildString {
                append(scheme).append("://").append(host)
                if (port >= 0 && !((scheme == "https" && port == 443) || (scheme == "http" && port == 80))) {
                    append(':').append(port)
                }
                append(path)
                uri.rawQuery?.let { append('?').append(it) }
            }
        } catch (_: Exception) {
            trimmed
        }
    }
}

interface SecretStore {
    suspend fun get(profileId: String): String?

    suspend fun put(profileId: String, secret: String)

    /** Writes a value together with a non-secret owner marker; old unbound values fail closed. */
    suspend fun putBound(profileId: String, secret: String, owner: String) {
        put(profileId, secret)
    }

    /** Fail-closed default: a store must explicitly confirm binding before a credential is used. */
    suspend fun isBound(profileId: String, owner: String): Boolean = false

    /** Default is two calls; production stores should override with one critical section. */
    suspend fun getBound(profileId: String, owner: String): String? =
        if (isBound(profileId, owner)) get(profileId) else null

    suspend fun delete(profileId: String): Boolean
    suspend fun exists(profileId: String): Boolean
    suspend fun listIds(): List<String>
}

sealed class SecretStoreException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** The profile id is syntactically invalid. The id is not a secret. */
    class InvalidProfile(val id: String) : SecretStoreException("invalid profile id")

    class InvalidSecret : SecretStoreException("secret is empty or too long")

    /** No file/key exists for this profile. */
    class Missing(val profileId: String) : SecretStoreException("secret is missing")

    /** Keystore key is gone, invalidated, or cannot decrypt this envelope. */
    class Invalidated(val profileId: String) : SecretStoreException("keystore key is unavailable or invalidated")

    /** Envelope is malformed, truncated, or fails authentication. */
    class Corrupted(val profileId: String) : SecretStoreException("encrypted secret is corrupted")

    /** Ciphertext and/or KeyStore entry could not be fully removed. */
    class DeleteFailed : SecretStoreException("secure credential could not be deleted")

    class Unavailable : SecretStoreException("secure storage is unavailable")
}
