package net.awkay.spanishreader.poc05e.secure

import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.poc05d.llm.ClarifyWordRequest
import net.awkay.spanishreader.poc05d.llm.LlmClient
import net.awkay.spanishreader.poc05d.llm.LlmConnection
import net.awkay.spanishreader.poc05d.llm.LlmError
import net.awkay.spanishreader.poc05d.llm.LlmProviderId
import net.awkay.spanishreader.poc05d.llm.LlmResult
import net.awkay.spanishreader.poc05e.core.SecretStore
import net.awkay.spanishreader.poc05e.core.SecretStoreException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class KeystoreCredentialProviderTest {
    private class FakeStore : SecretStore {
        val values = mutableMapOf<String, String>()
        val reads = mutableListOf<String>()

        override suspend fun get(profileId: String): String? {
            reads += profileId
            return values[profileId]
        }

        override suspend fun put(profileId: String, secret: String) {
            values[profileId] = secret
        }

        override suspend fun isBound(profileId: String, owner: String): Boolean = true

        override suspend fun delete(profileId: String): Boolean = values.remove(profileId) != null

        override suspend fun exists(profileId: String): Boolean = values.containsKey(profileId)

        override suspend fun listIds(): List<String> = values.keys.sorted()
    }

    private fun connection(
        id: String = "profile-a",
        provider: LlmProviderId = LlmProviderId.DEEPSEEK,
        baseUrl: String = "https://api.deepseek.example/v1",
    ) = LlmConnection(
        id = id,
        provider = provider,
        baseUrl = baseUrl,
        model = "mock-model",
    )

    @Test
    fun missingSecretReturnsNullForNotConfiguredMapping() = runBlocking {
        val store = FakeStore()
        val connection = connection()
        val provider = KeystoreCredentialProvider(store, mapOf(connection.id to connection))
        assertNull(provider.apiKey(connection.id))
        assertEquals(listOf(secretProfileId(connection)), store.reads)
    }

    @Test
    fun connectionIdMapsToAProfileWithoutExposingTheSecret() = runBlocking {
        val store = FakeStore()
        val connection = connection()
        store.put(secretProfileId(connection), "synthetic-secret")
        val provider = KeystoreCredentialProvider(store, mapOf(connection.id to connection))
        assertEquals("synthetic-secret", provider.apiKey(connection.id))
        assertNull(provider.apiKey("profile-b"))
    }

    @Test
    fun missingKeystoreSecretBecomesNotConfiguredBeforeHttp() = runBlocking {
        val store = FakeStore()
        val connection = connection()
        val client = LlmClient.create(
            connections = mapOf(connection.id to connection),
            credentials = KeystoreCredentialProvider(store, mapOf(connection.id to connection)),
        )
        val result = client.clarifyWord(
            "profile-a",
            ClarifyWordRequest("banco", "Un banco."),
        )
        assertTrue(result is LlmResult.Failure)
        assertTrue((result as LlmResult.Failure).error is LlmError.NotConfigured)
    }

    @Test
    fun corruptedKeystoreReadFailsClosedWithoutUsingAnOldSecret() = runBlocking {
        val broken = object : SecretStore {
            override suspend fun get(profileId: String): String? {
                throw SecretStoreException.Corrupted(profileId)
            }

            override suspend fun put(profileId: String, secret: String) = Unit
            override suspend fun isBound(profileId: String, owner: String): Boolean = true
            override suspend fun delete(profileId: String): Boolean = false
            override suspend fun exists(profileId: String): Boolean = false
            override suspend fun listIds(): List<String> = emptyList()
        }
        val connection = connection()
        val client = LlmClient.create(
            connections = mapOf(connection.id to connection),
            credentials = KeystoreCredentialProvider(broken, mapOf(connection.id to connection)),
        )
        val result = client.clarifyWord(
            "profile-a",
            ClarifyWordRequest("banco", "Un banco."),
        )
        assertTrue(result is LlmResult.Failure)
        assertTrue((result as LlmResult.Failure).error is LlmError.Internal)
    }

    @Test
    fun unsafeConnectionIdUsesAStableHashedProfile() = runBlocking {
        val store = FakeStore()
        val unsafe = connection(id = "connection / with spaces")
        store.put(secretProfileId(unsafe), "synthetic-secret")
        val provider = KeystoreCredentialProvider(store, mapOf(unsafe.id to unsafe))
        assertEquals("synthetic-secret", provider.apiKey(unsafe.id))
        assertTrue(secretProfileId(unsafe).startsWith("c-"))
        assertTrue(secretProfileId(unsafe).length <= 64)
    }

    @Test
    fun endpointChangeDoesNotReuseTheOldProfileSecret() = runBlocking {
        val store = FakeStore()
        val old = connection()
        store.put(secretProfileId(old), "synthetic-secret")
        val changed = old.copy(baseUrl = "https://other.example/v1")
        val provider = KeystoreCredentialProvider(store, mapOf(changed.id to changed))
        assertNull(provider.apiKey(changed.id))
        assertEquals(listOf(secretProfileId(changed)), store.reads)
        assertEquals("synthetic-secret", store.values[secretProfileId(old)])
    }

    @Test
    fun baseAndExplicitCompletionEndpointShareTheActualRoute() {
        val base = connection(baseUrl = "https://api.example/v1")
        val explicit = base.copy(baseUrl = "https://api.example/v1/chat/completions")
        assertEquals(secretProfileId(base), secretProfileId(explicit))
        val otherPath = base.copy(baseUrl = "https://api.example/v2")
        assertTrue(secretProfileId(base) != secretProfileId(otherPath))
    }

    @Test
    fun trailingWhitespaceIsPartOfTheActualOperationPath() {
        val clean = connection(baseUrl = "https://api.example/v1")
        val spaced = clean.copy(baseUrl = "https://api.example/v1 ")
        assertTrue(secretProfileId(clean) != secretProfileId(spaced))
    }

    @Test
    fun reservedProfileIdIsRejectedAsAConnectionId() {
        val victim = connection(id = "victim", baseUrl = "https://victim.example/v1")
        val reserved = secretProfileId(victim)
        assertThrows(IllegalArgumentException::class.java) {
            KeystoreCredentialProvider(
                FakeStore(),
                mapOf(reserved to connection(id = reserved, baseUrl = "https://attacker.example/v1")),
            )
        }
    }

    @Test
    fun mismatchedConnectionMapIsRejectedBeforeReadingASecret() {
        assertThrows(IllegalArgumentException::class.java) {
            KeystoreCredentialProvider(FakeStore(), mapOf("wrong-id" to connection()))
        }
    }

    @Test
    fun unknownConnectionIdDoesNotFallBackToAProfile() = runBlocking {
        val store = FakeStore()
        val connection = connection()
        store.put(secretProfileId(connection), "synthetic-secret")
        val provider = KeystoreCredentialProvider(store, emptyMap())
        assertNull(provider.apiKey(connection.id))
        assertTrue(store.reads.isEmpty())
    }
}
