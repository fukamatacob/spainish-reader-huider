package net.awkay.spanishreader.poc05e.secure

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.security.KeyStore
import java.util.Collections
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.poc05d.llm.LlmConnection
import net.awkay.spanishreader.poc05d.llm.LlmProviderId
import net.awkay.spanishreader.poc05e.core.SecretProfiles
import net.awkay.spanishreader.poc05e.core.SecretStoreException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class AndroidKeystoreSecretStoreTest {
    private lateinit var context: Context
    private lateinit var directory: File
    private lateinit var store: AndroidKeystoreSecretStore
    private lateinit var restartStore: AndroidKeystoreSecretStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        directory = File(context.noBackupFilesDir, "poc05e-test-secrets-${System.nanoTime()}")
        store = AndroidKeystoreSecretStore(context, directory)
        restartStore = AndroidKeystoreSecretStore(
            context,
            File(context.noBackupFilesDir, "poc05e-restart-secrets"),
        )
    }

    @After
    fun tearDown(): Unit = runBlocking {
        store.listIds().forEach { store.delete(it) }
        directory.deleteRecursively()
    }

    @Test
    fun encryptsAndDecryptsWithoutPlaintextInTheEnvelope() = runBlocking {
        val secret = "poc05e-synthetic-secret-not-real"
        val profile = "roundtrip-${System.nanoTime()}"
        store.put(profile, secret)
        val file = File(directory, "$profile.bin")
        assertTrue(file.isFile)
        assertFalse(file.readBytes().toString(Charsets.UTF_8).contains(secret))
        assertTrue(AndroidKeystoreSecretStore.isBackupExcludedPath(file, context.noBackupFilesDir))

        val reopened = AndroidKeystoreSecretStore(context, directory)
        assertEquals(secret, reopened.get(profile))
        assertTrue(reopened.exists(profile))
        assertTrue(reopened.listIds().contains(profile))
    }

    @Test
    fun profilesUseDifferentKeysAndCannotDecryptEachOthersCiphertext(): Unit = runBlocking {
        val profileA = "profile-a-${System.nanoTime()}"
        val profileB = "profile-b-${System.nanoTime()}"
        store.put(profileA, "synthetic-secret-a")
        store.put(profileB, "synthetic-secret-b")
        val fileA = File(directory, "$profileA.bin")
        val fileB = File(directory, "$profileB.bin")
        assertNotEquals(fileA.readBytes().toList(), fileB.readBytes().toList())

        fileA.copyTo(fileB, overwrite = true)
        assertThrows(SecretStoreException.Corrupted::class.java) {
            runBlocking { store.get(profileB) }
        }
    }

    @Test
    fun missingKeyIsInvalidatedAndANewSecretCanBeStored() = runBlocking {
        val profile = "invalidated-${System.nanoTime()}"
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val before = Collections.list(keyStore.aliases()).toSet()
        store.put(profile, "synthetic-old-secret")
        val aliasFile = File(directory, "$profile.bin")
        val alias = (Collections.list(keyStore.aliases()).toSet() - before).singleOrNull()
            ?: error("new keystore alias was not found: ${aliasFile.name}")
        keyStore.deleteEntry(alias)

        assertThrows(SecretStoreException.Invalidated::class.java) {
            runBlocking { store.get(profile) }
        }
        store.put(profile, "synthetic-new-secret")
        assertEquals("synthetic-new-secret", store.get(profile))
    }

    @Test
    fun corruptedCiphertextIsRejectedAndDoesNotReturnOldSecret(): Unit = runBlocking {
        val profile = "corrupt-${System.nanoTime()}"
        store.put(profile, "synthetic-secret")
        val file = File(directory, "$profile.bin")
        val bytes = file.readBytes()
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        file.writeBytes(bytes)

        assertThrows(SecretStoreException.Corrupted::class.java) {
            runBlocking { store.get(profile) }
        }
    }

    @Test
    fun deleteRemovesCiphertextAndKeyAndMissingReadIsNotConfigured() = runBlocking {
        val profile = "delete-${System.nanoTime()}"
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val before = Collections.list(keyStore.aliases()).toSet()
        store.put(profile, "synthetic-secret")
        val alias = (Collections.list(keyStore.aliases()).toSet() - before).singleOrNull()
        assertNotNull(alias)
        assertTrue(store.delete(profile))
        assertNull(store.get(profile))
        assertFalse(store.exists(profile))
        assertFalse(File(directory, "$profile.bin").exists())
        assertFalse(keyStore.containsAlias(alias!!))
        assertFalse(store.delete(profile))
    }

    @Test
    fun boundSecretIsReadableButLegacyUnboundSecretIsNotConfigured() = runBlocking {
        val connection = LlmConnection(
            id = "binding-${System.nanoTime()}",
            provider = LlmProviderId.DEEPSEEK,
            baseUrl = "https://binding.example/v1",
            model = "mock-model",
        )
        val profile = secretProfileId(connection)
        store.put(profile, "synthetic-unbound")
        assertFalse(store.isBound(profile, profile))
        val provider = KeystoreCredentialProvider(store, mapOf(connection.id to connection))
        assertNull(provider.apiKey(connection.id))
        store.putBound(profile, "synthetic-bound", profile)
        assertTrue(store.isBound(profile, profile))
        assertEquals("synthetic-bound", provider.apiKey(connection.id))
    }

    @Test
    fun deletingAConnectionRemovesA0e75LegacyAlias() = runBlocking {
        val connection = LlmConnection(
            id = "legacy-delete-${System.nanoTime()}",
            provider = LlmProviderId.DEEPSEEK,
            baseUrl = "https://legacy.example/v1",
            model = "mock-model",
        )
        val legacyProfile = SecretProfiles.profileId(
            connection.id,
            connection.provider.name,
            connection.baseUrl,
        )
        store.put(legacyProfile, "synthetic-legacy")
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val before = Collections.list(keyStore.aliases()).toSet()
        val session = SecureLlmSession(mapOf(connection.id to connection), store)
        session.deleteSecret(connection.id)
        assertNull(store.get(legacyProfile))
        assertTrue((before - Collections.list(keyStore.aliases()).toSet()).isNotEmpty())
        session.close()
    }

    @Test
    fun blankOrOversizedSecretIsRejectedBeforeKeyGeneration() = runBlocking {
        val profile = "invalid-secret-${System.nanoTime()}"
        assertThrows(SecretStoreException.InvalidSecret::class.java) {
            runBlocking { store.put(profile, "   ") }
        }
        assertThrows(SecretStoreException.InvalidSecret::class.java) {
            runBlocking { store.put(profile, "x".repeat(4_097)) }
        }
        assertFalse(store.exists(profile))
    }

    @Test
    fun invalidProfileIsRejectedBeforeTouchingFiles() {
        assertThrows(SecretStoreException.InvalidProfile::class.java) {
            runBlocking { store.get("../escape") }
        }
    }

    @Test
    fun a_storeSecretForRestart() = runBlocking {
        restartStore.put(RESTART_PROFILE, RESTART_SECRET)
        assertEquals(RESTART_SECRET, restartStore.get(RESTART_PROFILE))
    }

    @Test
    fun b_readSecretAfterRestartThenDelete() = runBlocking {
        assertEquals(RESTART_SECRET, restartStore.get(RESTART_PROFILE))
        assertTrue(restartStore.delete(RESTART_PROFILE))
        assertNull(restartStore.get(RESTART_PROFILE))
    }

    companion object {
        private const val RESTART_PROFILE = "poc05e-process-restart"
        private const val RESTART_SECRET = "poc05e-synthetic-restart-secret-not-real"
    }
}
