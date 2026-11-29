package net.awkay.spanishreader.poc05e.secure

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.poc05d.llm.LlmConnection
import net.awkay.spanishreader.poc05d.llm.LlmProviderId
import net.awkay.spanishreader.poc05d.llm.LlmService
import net.awkay.spanishreader.poc05e.core.SecretProfiles
import net.awkay.spanishreader.poc05e.core.SecretStore
import net.awkay.spanishreader.poc05e.core.SecretStoreException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SecureLlmSessionTest {
    private class FakeStore : SecretStore {
        val values = mutableMapOf<String, String>()

        override suspend fun get(profileId: String): String? = values[profileId]

        override suspend fun put(profileId: String, secret: String) {
            values[profileId] = secret
        }

        override suspend fun delete(profileId: String): Boolean = values.remove(profileId) != null

        override suspend fun exists(profileId: String): Boolean = values.containsKey(profileId)

        override suspend fun listIds(): List<String> = values.keys.sorted()
    }

    private fun connection(
        id: String = "profile-a",
        baseUrl: String = "https://api.deepseek.example/v1",
    ) = LlmConnection(
        id = id,
        provider = LlmProviderId.DEEPSEEK,
        baseUrl = baseUrl,
        model = "mock-model",
    )

    @Test
    fun secretChangeBuildsANewServiceGenerationAndKeepsTheProfileSeparate() = runBlocking {
        val store = FakeStore()
        val connection = connection()
        val session = SecureLlmSession(mapOf(connection.id to connection), store)
        val first = session.currentService()
        val firstGeneration = session.currentGeneration()

        session.setSecret(connection.id, "poc05e-synthetic-a")

        assertEquals(firstGeneration + 1, session.currentGeneration())
        assertNotSame(first, session.currentService())
        assertEquals("poc05e-synthetic-a", store.values[secretProfileId(connection)])
        session.close()
    }

    @Test
    fun sameScopeMetadataUpdateKeepsSecretButEndpointChangeDeletesIt() = runBlocking {
        val store = FakeStore()
        val connection = connection()
        val session = SecureLlmSession(mapOf(connection.id to connection), store)
        session.setSecret(connection.id, "poc05e-synthetic-a")
        val oldProfile = secretProfileId(connection)
        val before = session.currentGeneration()

        session.updateConnection(connection.copy(model = "mock-model-2"))
        assertEquals(before + 1, session.currentGeneration())
        assertEquals("poc05e-synthetic-a", store.values[oldProfile])

        val changed = connection.copy(baseUrl = "https://other.example/v1")
        session.updateConnection(changed)
        assertEquals(before + 2, session.currentGeneration())
        assertFalse(store.values.containsKey(oldProfile))
        assertEquals(changed, session.connections().getValue(changed.id))
        session.close()
    }

    @Test
    fun removeConnectionDeletesItsSecret() = runBlocking {
        val store = FakeStore()
        val connection = connection()
        val session = SecureLlmSession(mapOf(connection.id to connection), store)
        session.setSecret(connection.id, "poc05e-synthetic-a")
        val profile = secretProfileId(connection)

        session.removeConnection(connection.id)

        assertFalse(store.values.containsKey(profile))
        assertTrue(session.connections().isEmpty())
        session.close()
    }

    @Test
    fun invalidationCancelsAnInFlightSessionCall() = runBlocking {
        val session = SecureLlmSession(mapOf("profile-a" to connection()), FakeStore())
        val job = launch {
            session.withCurrentService {
                delay(60_000)
            }
        }
        delay(100)
        assertTrue(job.isActive)
        session.invalidate()
        job.join()
        assertTrue(job.isCancelled)
        session.close()
    }

    @Test
    fun callerCancellationReachesTheRequestJob() = runBlocking {
        val session = SecureLlmSession(mapOf("profile-a" to connection()), FakeStore())
        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val job = launch {
            session.withCurrentService {
                started.complete(Unit)
                try {
                    delay(60_000)
                } finally {
                    stopped.complete(Unit)
                }
            }
        }
        started.await()
        job.cancelAndJoin()
        assertTrue("request was not cancelled with its caller", stopped.isCompleted)
        session.close()
    }

    @Test
    fun cancelledSecretWriteFaultsAndDoesNotPublishOldGeneration() = runBlocking {
        val store = object : SecretStore {
            override suspend fun get(profileId: String): String? = null
            override suspend fun put(profileId: String, secret: String) {
                throw java.util.concurrent.CancellationException("write committed then cancelled")
            }
            override suspend fun delete(profileId: String): Boolean = false
            override suspend fun exists(profileId: String): Boolean = false
            override suspend fun listIds(): List<String> = emptyList()
        }
        val connection = connection()
        val session = SecureLlmSession(mapOf(connection.id to connection), store)
        val before = session.currentGeneration()
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            runBlocking { session.setSecret(connection.id, "poc05e-synthetic-a") }
        }
        assertEquals(before, session.currentGeneration())
        assertThrows(IllegalStateException::class.java) {
            runBlocking { session.withCurrentService<Unit> { error("faulted") } }
        }
        session.close()
    }

    @Test
    fun failedServiceFactoryLeavesTheSessionFaultedAndClosedForCalls() = runBlocking {
        val store = FakeStore()
        val connection = connection()
        var fail = false
        val session = SecureLlmSession(
            initialConnections = mapOf(connection.id to connection),
            secrets = store,
            serviceFactory = { client ->
                if (fail) throw IllegalStateException("factory failed")
                LlmService(client)
            },
        )
        fail = true
        assertThrows(IllegalStateException::class.java) {
            runBlocking { session.invalidate() }
        }
        assertThrows(IllegalStateException::class.java) {
            runBlocking { session.withCurrentService<Unit> { error("must not run") } }
        }
        session.close()
    }

    @Test
    fun failedSecretDeleteKeepsTheSessionBlockedUntilThatSecretIsRevoked() = runBlocking {
        var fail = true
        val values = mutableMapOf<String, String>()
        val store = object : SecretStore {
            override suspend fun get(profileId: String): String? = values[profileId]
            override suspend fun put(profileId: String, secret: String) {
                values[profileId] = secret
            }
            override suspend fun delete(profileId: String): Boolean {
                if (fail) throw SecretStoreException.DeleteFailed()
                return values.remove(profileId) != null
            }
            override suspend fun exists(profileId: String): Boolean = values.containsKey(profileId)
            override suspend fun listIds(): List<String> = values.keys.sorted()
        }
        val connection = connection()
        val other = connection(id = "profile-b", baseUrl = "https://other.example/v1")
        val session = SecureLlmSession(
            mapOf(connection.id to connection, other.id to other),
            store,
        )
        val oldProfile = secretProfileId(connection)
        values[oldProfile] = "synthetic-old-secret"
        val before = session.currentGeneration()
        assertThrows(SecretStoreException.DeleteFailed::class.java) {
            runBlocking { session.deleteSecret(connection.id) }
        }
        assertEquals(before, session.currentGeneration())
        assertThrows(IllegalStateException::class.java) {
            runBlocking { session.withCurrentService<Unit> { error("pending revocation") } }
        }
        session.invalidate()
        assertThrows(IllegalStateException::class.java) {
            runBlocking { session.withCurrentService<Unit> { error("still pending") } }
        }
        assertEquals("synthetic-old-secret", store.get(oldProfile))
        fail = false
        session.deleteSecret(connection.id)
        assertEquals("ok", session.withCurrentService { "ok" })
        session.close()
    }

    @Test
    fun requestsAreBlockedWhileAConfigurationTransitionIsInProgress() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val store = object : SecretStore {
            override suspend fun get(profileId: String): String? = null
            override suspend fun put(profileId: String, secret: String) {
                started.complete(Unit)
                release.await()
            }
            override suspend fun delete(profileId: String): Boolean = true
            override suspend fun exists(profileId: String): Boolean = false
            override suspend fun listIds(): List<String> = emptyList()
        }
        val connection = connection()
        val session = SecureLlmSession(mapOf(connection.id to connection), store)
        val job = launch { session.setSecret(connection.id, "poc05e-synthetic-a") }
        started.await()
        assertThrows(IllegalStateException::class.java) {
            runBlocking { session.withCurrentService<Unit> { error("transition") } }
        }
        release.complete(Unit)
        job.join()
        assertEquals("ok", session.withCurrentService { "ok" })
        session.close()
    }

    @Test
    fun mismatchedInitialConnectionMapIsRejectedBeforeAnyServiceIsBuilt() {
        assertThrows(IllegalArgumentException::class.java) {
            SecureLlmSession(mapOf("wrong-id" to connection()), FakeStore())
        }
    }

    @Test
    fun deletingAConnectionAlsoRemovesLegacyR1AndR2Profiles() = runBlocking {
        val values = mutableMapOf<String, String>()
        val store = object : SecretStore {
            override suspend fun get(profileId: String): String? = values[profileId]
            override suspend fun put(profileId: String, secret: String) {
                values[profileId] = secret
            }
            override suspend fun delete(profileId: String): Boolean = values.remove(profileId) != null
            override suspend fun exists(profileId: String): Boolean = values.containsKey(profileId)
            override suspend fun listIds(): List<String> = values.keys.sorted()
        }
        val connection = connection()
        val legacy = net.awkay.spanishreader.poc05e.core.SecretProfiles.legacyProfileIds(
            connection.id,
            connection.provider.name,
            connection.baseUrl,
        )
        values[secretProfileId(connection)] = "synthetic-current"
        legacy.forEach { values[it] = "synthetic-legacy" }
        assertTrue(values.size >= 2)
        val session = SecureLlmSession(mapOf(connection.id to connection), store)
        session.deleteSecret(connection.id)
        assertTrue("legacy profiles remain: ${values.keys}", values.isEmpty())
        session.close()
    }

    @Test
    fun aReservedProfileIdCannotBeUsedAsAConnectionId() {
        val victim = connection(id = "victim", baseUrl = "https://victim.example/v1")
        val victimProfile = secretProfileId(victim)
        val attacker = connection(id = victimProfile, baseUrl = "https://attacker.example/v1")
        assertThrows(IllegalArgumentException::class.java) {
            SecureLlmSession(
                mapOf(victim.id to victim, attacker.id to attacker),
                FakeStore(),
            )
        }
    }

    @Test
    fun deletingAConnectionAlsoRemovesThe0e75LegacyProfile() = runBlocking {
        val values = mutableMapOf<String, String>()
        val store = object : SecretStore {
            override suspend fun get(profileId: String): String? = values[profileId]
            override suspend fun put(profileId: String, secret: String) {
                values[profileId] = secret
            }
            override suspend fun delete(profileId: String): Boolean = values.remove(profileId) != null
            override suspend fun exists(profileId: String): Boolean = values.containsKey(profileId)
            override suspend fun listIds(): List<String> = values.keys.sorted()
        }
        val connection = connection()
        val legacy = SecretProfiles.profileId(
            connection.id,
            connection.provider.name,
            connection.baseUrl,
        )
        val legacy9974 = SecretProfiles.profileId(
            connection.id,
            connection.provider.name,
            connection.baseUrl.trimEnd('/') + "/chat/completions",
        )
        values[secretProfileId(connection)] = "synthetic-current"
        values[legacy] = "synthetic-0e75"
        values[legacy9974] = "synthetic-9974"
        val session = SecureLlmSession(mapOf(connection.id to connection), store)
        session.deleteSecret(connection.id)
        assertTrue(values.isEmpty())
        session.close()
    }

    @Test
    fun deletingASpacedBaseAlsoRemovesThe9974OperationProfile() = runBlocking {
        val values = mutableMapOf<String, String>()
        val store = object : SecretStore {
            override suspend fun get(profileId: String): String? = values[profileId]
            override suspend fun put(profileId: String, secret: String) {
                values[profileId] = secret
            }
            override suspend fun delete(profileId: String): Boolean = values.remove(profileId) != null
            override suspend fun exists(profileId: String): Boolean = values.containsKey(profileId)
            override suspend fun listIds(): List<String> = values.keys.sorted()
        }
        val spaced = connection(baseUrl = "https://api.deepseek.example/v1 ")
        val legacy9974 = SecretProfiles.profileId(
            spaced.id,
            spaced.provider.name,
            "https://api.deepseek.example/v1/chat/completions",
        )
        values[legacy9974] = "synthetic-9974-spaced"
        val session = SecureLlmSession(mapOf(spaced.id to spaced), store)
        session.deleteSecret(spaced.id)
        assertTrue(values.isEmpty())
        session.close()
    }

    @Test
    fun pendingRevocationSurvivesEquivalentUrlFormAndRetry() = runBlocking {
        var fail = true
        val values = mutableMapOf<String, String>()
        val store = object : SecretStore {
            override suspend fun get(profileId: String): String? = values[profileId]
            override suspend fun put(profileId: String, secret: String) {
                values[profileId] = secret
            }
            override suspend fun delete(profileId: String): Boolean {
                if (fail) throw SecretStoreException.DeleteFailed()
                return values.remove(profileId) != null
            }
            override suspend fun exists(profileId: String): Boolean = values.containsKey(profileId)
            override suspend fun listIds(): List<String> = values.keys.sorted()
        }
        val connection = connection(baseUrl = "https://api.deepseek.example/v1")
        values[secretProfileId(connection)] = "synthetic-current"
        val session = SecureLlmSession(mapOf(connection.id to connection), store)
        assertThrows(SecretStoreException.DeleteFailed::class.java) {
            runBlocking { session.deleteSecret(connection.id) }
        }
        fail = false
        session.updateConnection(connection.copy(baseUrl = "https://api.deepseek.example/v1/chat/completions"))
        assertThrows(IllegalStateException::class.java) {
            runBlocking { session.withCurrentService<Unit> { error("pending current profile") } }
        }
        session.deleteSecret(connection.id)
        assertEquals("ok", session.withCurrentService { "ok" })
        session.close()
    }

    @Test
    fun replacingASecretAfterFailedDeleteKeepsTheNewSecretAndUnblocks() = runBlocking {
        var fail = true
        val values = mutableMapOf<String, String>()
        val store = object : SecretStore {
            override suspend fun get(profileId: String): String? = values[profileId]
            override suspend fun put(profileId: String, secret: String) {
                values[profileId] = secret
            }
            override suspend fun delete(profileId: String): Boolean {
                if (fail) throw SecretStoreException.DeleteFailed()
                return values.remove(profileId) != null
            }
            override suspend fun exists(profileId: String): Boolean = values.containsKey(profileId)
            override suspend fun listIds(): List<String> = values.keys.sorted()
        }
        val connection = connection()
        val profile = secretProfileId(connection)
        values[profile] = "synthetic-old"
        val session = SecureLlmSession(mapOf(connection.id to connection), store)
        assertThrows(SecretStoreException.DeleteFailed::class.java) {
            runBlocking { session.deleteSecret(connection.id) }
        }
        fail = false
        session.setSecret(connection.id, "synthetic-new")
        assertEquals("synthetic-new", values[profile])
        assertEquals("ok", session.withCurrentService { "ok" })
        session.close()
    }

    @Test
    fun malformedUpdateIsRejectedBeforeTheSessionChanges() = runBlocking {
        val session = SecureLlmSession(mapOf("profile-a" to connection()), FakeStore())
        val before = session.currentGeneration()
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                session.updateConnection(
                    connection(id = "\uD800", baseUrl = "https://api.example/v1"),
                )
            }
        }
        assertEquals(before, session.currentGeneration())
        assertEquals("ok", session.withCurrentService { "ok" })
        session.close()
    }

    @Test
    fun closeDropsTheSessionAndRejectsNewSecretChanges() = runBlocking {
        val session = SecureLlmSession(mapOf("profile-a" to connection()), FakeStore())
        session.close()
        var failed = false
        try {
            session.setSecret("profile-a", "poc05e-synthetic-a")
        } catch (_: IllegalStateException) {
            failed = true
        }
        assertTrue(failed)
        assertFalse(session.currentGeneration() < 0)
    }
}
