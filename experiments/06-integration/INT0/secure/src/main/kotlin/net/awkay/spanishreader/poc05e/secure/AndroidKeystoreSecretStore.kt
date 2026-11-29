package net.awkay.spanishreader.poc05e.secure

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.awkay.spanishreader.poc05e.core.SecretEnvelope
import net.awkay.spanishreader.poc05e.core.SecretEnvelopeException
import net.awkay.spanishreader.poc05e.core.SecretIds
import net.awkay.spanishreader.poc05e.core.SecretStore
import net.awkay.spanishreader.poc05e.core.SecretStoreException

/**
 * AES-GCM secret store:
 * - one AndroidKeyStore AES key per profile;
 * - ciphertext in the app's noBackupFilesDir, never in DataStore/Preferences;
 * - profile id is bound as GCM AAD;
 * - no plaintext fallback and no KeyStore key export.
 */
class AndroidKeystoreSecretStore(
    context: Context,
    private val directory: File = File(context.noBackupFilesDir, "poc05e-secrets"),
    private val keyStore: KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) },
) : SecretStore {
    private val mutex = Mutex()

    override suspend fun get(profileId: String): String? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val id = SecretIds.requireValid(profileId)
            val file = fileFor(id)
            if (!file.isFile) return@withLock null
            if (file.length() > SecretEnvelope.MAX_ENCODED_BYTES) {
                throw SecretStoreException.Corrupted(id)
            }
            val envelope = try {
                SecretEnvelope.decode(file.readBytes())
            } catch (_: SecretEnvelopeException) {
                throw SecretStoreException.Corrupted(id)
            } catch (_: IOException) {
                throw SecretStoreException.Unavailable()
            }
            val key = loadKey(id) ?: throw SecretStoreException.Invalidated(id)
            try {
                decrypt(key, id, envelope)
            } catch (_: AEADBadTagException) {
                throw SecretStoreException.Corrupted(id)
            } catch (_: KeyPermanentlyInvalidatedException) {
                throw SecretStoreException.Invalidated(id)
            } catch (_: UnrecoverableKeyException) {
                throw SecretStoreException.Invalidated(id)
            } catch (_: GeneralSecurityException) {
                throw SecretStoreException.Invalidated(id)
            }
        }
    }

    override suspend fun put(profileId: String, secret: String) = putInternal(profileId, secret, owner = null)

    override suspend fun putBound(profileId: String, secret: String, owner: String) {
        require(owner.isNotEmpty() && SecretIds.valid(owner)) { "invalid owner marker" }
        putInternal(profileId, secret, owner)
    }

    private suspend fun putInternal(profileId: String, secret: String, owner: String?): Unit =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val id = SecretIds.requireValid(profileId)
                if (secret.isBlank() || secret.length > MAX_SECRET_CHARS) throw SecretStoreException.InvalidSecret()
                val key = ensureKey(id)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.ENCRYPT_MODE, key)
                cipher.updateAAD(aad(id, owner))
                val ciphertext = cipher.doFinal(secret.toByteArray(Charsets.UTF_8))
                val version = if (owner == null) SecretEnvelope.VERSION else SecretEnvelope.BOUND_VERSION
                val envelope = SecretEnvelope(version, cipher.iv, ciphertext, owner)
                writeAtomically(fileFor(id), envelope.encode())
                // Remove the prior sidecar format; ownership now travels atomically inside the envelope.
                ownerFileFor(id).delete()
                Unit
            }
        }

    override suspend fun getBound(profileId: String, owner: String): String? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val id = SecretIds.requireValid(profileId)
            val file = fileFor(id)
            if (!file.isFile || file.length() > SecretEnvelope.MAX_ENCODED_BYTES) return@withLock null
            val envelope = try {
                SecretEnvelope.decode(file.readBytes())
            } catch (_: Exception) {
                throw SecretStoreException.Corrupted(id)
            }
            if (envelope.version != SecretEnvelope.BOUND_VERSION || envelope.owner != owner) return@withLock null
            val key = loadKey(id) ?: throw SecretStoreException.Invalidated(id)
            try {
                decrypt(key, id, envelope)
            } catch (_: AEADBadTagException) {
                throw SecretStoreException.Corrupted(id)
            } catch (_: KeyPermanentlyInvalidatedException) {
                throw SecretStoreException.Invalidated(id)
            } catch (_: UnrecoverableKeyException) {
                throw SecretStoreException.Invalidated(id)
            } catch (_: GeneralSecurityException) {
                throw SecretStoreException.Invalidated(id)
            }
        }
    }

    override suspend fun isBound(profileId: String, owner: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val id = SecretIds.requireValid(profileId)
            val file = fileFor(id)
            if (!file.isFile || file.length() > SecretEnvelope.MAX_ENCODED_BYTES) return@withLock false
            val envelope = try {
                SecretEnvelope.decode(file.readBytes())
            } catch (_: Exception) {
                return@withLock false
            }
            envelope.version == SecretEnvelope.BOUND_VERSION && envelope.owner == owner
        }
    }

    override suspend fun delete(profileId: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val id = SecretIds.requireValid(profileId)
            val file = fileFor(id)
            val fileExisted = file.exists()
            val fileDeleted = !fileExisted || file.delete()
            val ownerFile = ownerFileFor(id)
            val ownerDeleted = !ownerFile.exists() || ownerFile.delete()
            var keyExisted = false
            var keyDeleted = false
            try {
                keyExisted = keyStore.containsAlias(alias(id))
                if (keyExisted) keyStore.deleteEntry(alias(id))
                keyDeleted = true
            } catch (_: GeneralSecurityException) {
                keyDeleted = false
            }
            if (!fileDeleted || !ownerDeleted || !keyDeleted) throw SecretStoreException.DeleteFailed()
            fileExisted || keyExisted
        }
    }

    override suspend fun exists(profileId: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val id = SecretIds.requireValid(profileId)
            fileFor(id).isFile && try {
                keyStore.containsAlias(alias(id))
            } catch (_: GeneralSecurityException) {
                false
            }
        }
    }

    override suspend fun listIds(): List<String> = withContext(Dispatchers.IO) {
        mutex.withLock {
            directory.listFiles().orEmpty()
                .filter { it.isFile && it.name.endsWith(FILE_SUFFIX) }
                .map { it.name.removeSuffix(FILE_SUFFIX) }
                .filter(SecretIds::valid)
                .sorted()
        }
    }

    /** Test/diagnostic helper: deletes only the Keystore key, leaving ciphertext to exercise invalidation. */
    internal fun deleteKeyForTest(profileId: String) {
        SecretIds.requireValid(profileId)
        if (keyStore.containsAlias(alias(profileId))) keyStore.deleteEntry(alias(profileId))
    }

    internal fun keyAliasForTest(profileId: String): String = alias(SecretIds.requireValid(profileId))

    private fun ensureKey(profileId: String): SecretKey {
        loadKey(profileId)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            alias(profileId),
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun loadKey(profileId: String): SecretKey? = try {
        keyStore.getKey(alias(profileId), null) as? SecretKey
    } catch (_: UnrecoverableKeyException) {
        keyStore.deleteEntry(alias(profileId))
        null
    } catch (_: GeneralSecurityException) {
        null
    }

    private fun decrypt(key: SecretKey, profileId: String, envelope: SecretEnvelope): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, envelope.iv))
        cipher.updateAAD(aad(profileId, envelope.owner))
        return cipher.doFinal(envelope.ciphertext).toString(Charsets.UTF_8)
    }

    private fun fileFor(profileId: String): File = File(directory, profileId + FILE_SUFFIX)

    private fun ownerFileFor(profileId: String): File = File(directory, profileId + OWNER_SUFFIX)

    private fun alias(profileId: String): String =
        KEY_ALIAS_PREFIX + MessageDigest.getInstance("SHA-256")
            .digest(profileId.toByteArray(Charsets.UTF_8))
            .take(16)
            .joinToString("") { "%02x".format(it) }

    private fun aad(profileId: String, owner: String?): ByteArray =
        if (owner == null) {
            "poc05e|v1|$profileId".toByteArray(Charsets.UTF_8)
        } else {
            "poc05e|v2|$profileId|$owner".toByteArray(Charsets.UTF_8)
        }

    private fun writeAtomically(target: File, bytes: ByteArray) {
        directory.mkdirs()
        val temp = try {
            File.createTempFile("secret-", ".tmp", directory)
        } catch (_: IOException) {
            throw SecretStoreException.Unavailable()
        }
        try {
            FileOutputStream(temp).use { output ->
                output.write(bytes)
                output.fd.sync()
            }
            if (!temp.renameTo(target)) {
                // Never overwrite the old envelope with a non-atomic copy. The caller must see a
                // failure and retry; the previous key/ciphertext remains untouched.
                temp.delete()
                throw SecretStoreException.Unavailable()
            }
        } catch (error: IOException) {
            temp.delete()
            throw SecretStoreException.Unavailable()
        }
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_ALIAS_PREFIX = "poc05e.secret.v1."
        private const val FILE_SUFFIX = ".bin"
        private const val OWNER_SUFFIX = ".owner"
        private const val MAX_OWNER_BYTES = 128
        private const val MAX_SECRET_CHARS = 4_096

        /** Explicitly documents that the directory is excluded from Android Auto Backup. */
        fun isBackupExcludedPath(file: File, noBackupDir: File): Boolean =
            file.canonicalFile.toPath().startsWith(noBackupDir.canonicalFile.toPath())
    }
}
