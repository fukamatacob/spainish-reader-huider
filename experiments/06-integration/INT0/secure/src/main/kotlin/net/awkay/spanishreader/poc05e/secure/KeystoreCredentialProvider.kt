package net.awkay.spanishreader.poc05e.secure

import java.util.concurrent.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.awkay.spanishreader.poc05d.llm.TeachingGrammarRequest
import net.awkay.spanishreader.poc05d.llm.TeachingGrammarResponse
import net.awkay.spanishreader.poc05d.llm.ClarifyWordRequest
import net.awkay.spanishreader.poc05d.llm.ClarifyWordResponse
import net.awkay.spanishreader.poc05d.llm.ExplainWordRequest
import net.awkay.spanishreader.poc05d.llm.ExplainWordResponse
import net.awkay.spanishreader.poc05d.llm.AdaptTextRequest
import net.awkay.spanishreader.poc05d.llm.GenerateTextRequest
import net.awkay.spanishreader.poc05d.llm.GeneratedLearningText
import net.awkay.spanishreader.poc05d.llm.LlmClient
import net.awkay.spanishreader.poc05d.llm.LlmConnection
import net.awkay.spanishreader.poc05d.llm.LlmCredentialProvider
import net.awkay.spanishreader.poc05d.llm.LlmInvocationOrigin
import net.awkay.spanishreader.poc05d.llm.LlmResult
import net.awkay.spanishreader.poc05d.llm.LlmService
import net.awkay.spanishreader.poc05d.llm.TranslateSentenceRequest
import net.awkay.spanishreader.poc05d.llm.TranslateSentenceResponse
import net.awkay.spanishreader.poc05d.llm.VisualGrammarRequest
import net.awkay.spanishreader.poc05d.llm.VisualGrammarResponse
import net.awkay.spanishreader.poc05e.core.SecretProfiles
import net.awkay.spanishreader.poc05e.core.SecretStore
import net.awkay.spanishreader.poc05e.core.SecretStoreException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Replicates the 05D OpenAI-compatible endpoint construction, then canonicalizes the final URL.
 * The scope therefore describes the actual HTTP route, not a different base URL.
 */
private fun operationUrl(baseUrl: String, trim: Boolean): String {
    val cleaned = if (trim) baseUrl.trim() else baseUrl
    val base = cleaned.trimEnd('/')
    val operation = if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
    val parsed = operation.toHttpUrlOrNull() ?: return operation
    return parsed.newBuilder().build().toString()
}

private fun canonicalOperationUrl(baseUrl: String): String = operationUrl(baseUrl, trim = false)

/** R4 checkpoint 9974a6b used trim() before the operation path. */
private fun legacyOperationUrl(baseUrl: String): String = operationUrl(baseUrl, trim = true)

/** R2's canonical base (without the operation suffix), retained only for legacy cleanup. */
private fun canonicalBaseUrl(baseUrl: String): String {
    val parsed = baseUrl.trim().toHttpUrlOrNull() ?: return baseUrl.trim()
    return parsed.newBuilder().build().toString().trimEnd('/')
}

/** Namespace for a connection's credential: raw connection ids are never used as file names. */
fun secretProfileId(connection: LlmConnection): String =
    SecretProfiles.profileId(connection.id, connection.provider.name, canonicalOperationUrl(connection.baseUrl))

/** Current profile plus explicit R1/R2/0e75c52 legacy profiles, used only for cleanup/deletion. */
private fun connectionProfileIds(connection: LlmConnection): Set<String> =
    SecretProfiles.legacyProfileIds(connection.id, connection.provider.name, connection.baseUrl) +
        SecretProfiles.profileId(
            connection.id,
            connection.provider.name,
            canonicalBaseUrl(connection.baseUrl),
        ) +
        SecretProfiles.profileId(
            connection.id,
            connection.provider.name,
            legacyOperationUrl(connection.baseUrl),
        ) +
        secretProfileId(connection)

/**
 * Cleanup ids for [connection], excluding every profile belonging to another configured connection.
 * This prevents an R1 raw id from deleting a current/legacy secret of a different connection.
 */
fun safeConnectionProfileIds(
    connection: LlmConnection,
    allConnections: Map<String, LlmConnection>,
): Set<String> {
    val own = connectionProfileIds(connection)
    val other = allConnections.values
        .filter { it.id != connection.id }
        .flatMap { connectionProfileIds(it) }
        .toSet()
    return own - other
}

/**
 * Adapter from the PoC 05D provider contract to Android Keystore.
 *
 * The provider is called by LlmClient once per logical request, after connection validation and
 * before HTTP. It resolves the secret through the immutable connection snapshot supplied by
 * [SecureLlmSession]. An unknown id returns null; a changed provider/origin cannot see the old
 * secret because the profile id contains provider and canonical endpoint.
 */
class KeystoreCredentialProvider(
    private val store: SecretStore,
    connectionMap: Map<String, LlmConnection> = emptyMap(),
) : LlmCredentialProvider {
    private val connections: Map<String, LlmConnection> = validateConnections(connectionMap)

    override suspend fun apiKey(connectionId: String): String? {
        val connection = connections[connectionId] ?: return null
        val profile = secretProfileId(connection)
        return store.getBound(profile, profile)
    }
}

/** Verifies the key/id invariant before any credential can be resolved. */
private fun validateConnections(connections: Map<String, LlmConnection>): Map<String, LlmConnection> {
    val snapshot = connections.toMap()
    snapshot.forEach { (id, connection) ->
        require(id == connection.id) { "connection map key does not match connection id" }
        require(id.isNotBlank()) { "connection id is blank" }
        SecretProfiles.requireConnectionId(id)
        SecretProfiles.requireWellFormed(connection.provider.name, "provider")
        SecretProfiles.requireWellFormed(connection.baseUrl, "base URL")
    }
    return snapshot
}

/**
 * Owns a 05D LlmService for one generation of (connections, credentials).
 *
 * A secret/profile/endpoint change drops the old service, clears its cache, cancels its request
 * generation and builds a new service from an immutable connection snapshot. Requests run as
 * children of both the caller coroutine and the generation, so either cancellation reaches the
 * underlying LlmService/HTTP call. Production callers use the five operation methods; the generic
 * callback is internal for cancellation tests.
 */
class SecureLlmSession(
    initialConnections: Map<String, LlmConnection>,
    private val secrets: SecretStore,
    private val clientFactory: (Map<String, LlmConnection>, LlmCredentialProvider) -> LlmClient =
        { connections, credentials -> LlmClient.create(connections, credentials) },
    private val serviceFactory: (LlmClient) -> LlmService = { LlmService(it) },
    private val requestDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val lock = Any()
    private val transitionMutex = Mutex()
    private var connections: Map<String, LlmConnection> = validateConnections(initialConnections)
    private var generation = 0L
    private var closed = false
    private var faulted: Throwable? = null
    private var transitioning = false
    private val pendingRevocations = mutableMapOf<String, MutableSet<String>>()
    private var generationJob = SupervisorJob()
    private var service: LlmService = buildService(connections)

    /** Test/internal access only; production callers use the operation methods. */
    internal fun currentService(): LlmService = synchronized(lock) { service }

    fun currentGeneration(): Long = synchronized(lock) { generation }

    fun isCurrentGeneration(expected: Long): Boolean = synchronized(lock) {
        expected == generation && !closed && !transitioning && faulted == null && pendingRevocations.isEmpty()
    }

    fun connections(): Map<String, LlmConnection> = synchronized(lock) { connections.toMap() }

    suspend fun setSecret(connectionId: String, secret: String) {
        transitionMutex.withLock {
            val connection = connectionLocked(connectionId)
            val snapshot = beginTransition()
            val profileId = secretProfileId(connection)
            try {
                secrets.putBound(profileId, secret, profileId)
            } catch (error: Throwable) {
                failTransition(error)
                throw error
            }
            val protected = protectedProfiles(connection.id)
            val pending = pendingFor(connection.id) - profileId
            val toDelete = ((cleanupProfiles(connection) - profileId) + pending) - protected
            try {
                toDelete.forEach { secrets.delete(it) }
            } catch (error: Throwable) {
                failTransition(error, connection.id, toDelete)
                throw error
            }
            removePending(connection.id, toDelete + profileId)
            publishTransition(snapshot)
        }
    }

    suspend fun deleteSecret(connectionId: String) {
        transitionMutex.withLock {
            val connection = connectionLocked(connectionId)
            val snapshot = beginTransition()
            val protected = protectedProfiles(connection.id)
            val profiles = (cleanupProfiles(connection) + pendingFor(connection.id)) - protected
            try {
                profiles.forEach { secrets.delete(it) }
            } catch (error: Throwable) {
                failTransition(error, connection.id, profiles)
                throw error
            }
            removePending(connection.id, profiles)
            publishTransition(snapshot)
        }
    }

    suspend fun updateConnection(connection: LlmConnection) {
        require(connection.id.isNotBlank()) { "connection id is blank" }
        SecretProfiles.requireConnectionId(connection.id)
        SecretProfiles.requireWellFormed(connection.provider.name, "provider")
        SecretProfiles.requireWellFormed(connection.baseUrl, "base URL")
        transitionMutex.withLock {
            val old = synchronized(lock) { connections[connection.id] }
            val snapshot = beginTransition()
            var toDelete: Set<String> = emptySet()
            try {
                if (old != null) {
                    val protected = protectedProfiles(old.id) + secretProfileId(connection)
                    val base = cleanupProfiles(old) + pendingFor(old.id)
                    toDelete = (if (sameScope(old, connection)) {
                        base - secretProfileId(old)
                    } else {
                        base
                    }) - protected
                    toDelete.forEach { secrets.delete(it) }
                    removePending(old.id, toDelete)
                }
            } catch (error: Throwable) {
                failTransition(error, old?.id, toDelete)
                throw error
            }
            publishTransition(snapshot + (connection.id to connection))
        }
    }

    suspend fun removeConnection(connectionId: String) {
        transitionMutex.withLock {
            val old = synchronized(lock) { connections[connectionId] } ?: return@withLock
            val protected = protectedProfiles(old.id)
            val pending = pendingFor(old.id)
            val oldProfiles = (cleanupProfiles(old) + pending) - protected
            if (!oldProfiles.containsAll(pending)) throw SecretStoreException.DeleteFailed()
            val snapshot = beginTransition()
            try {
                oldProfiles.forEach { secrets.delete(it) }
            } catch (error: Throwable) {
                failTransition(error, old.id, oldProfiles)
                throw error
            }
            removePending(old.id, oldProfiles)
            publishTransition(snapshot - connectionId)
        }
    }

    /** Explicitly drops cache/in-flight ownership and creates a new service generation. */
    suspend fun invalidate() {
        transitionMutex.withLock {
            val snapshot = beginTransition()
            publishTransition(snapshot)
        }
    }

    suspend fun clarifyWord(
        connectionId: String,
        request: ClarifyWordRequest,
        origin: LlmInvocationOrigin = LlmInvocationOrigin.USER_EXPLICIT,
    ): LlmResult<ClarifyWordResponse> =
        withCurrentService { it.clarifyWord(connectionId, request, origin) }

    suspend fun testConnection(connectionId: String): LlmResult<ClarifyWordResponse> =
        withCurrentService { it.testConnection(connectionId) }

    suspend fun explainWord(
        connectionId: String,
        request: ExplainWordRequest,
        origin: LlmInvocationOrigin = LlmInvocationOrigin.USER_EXPLICIT,
    ): LlmResult<ExplainWordResponse> =
        withCurrentService { it.explainWord(connectionId, request, origin) }

    suspend fun translateSentence(
        connectionId: String,
        request: TranslateSentenceRequest,
        origin: LlmInvocationOrigin = LlmInvocationOrigin.USER_EXPLICIT,
    ): LlmResult<TranslateSentenceResponse> =
        withCurrentService { it.translateSentence(connectionId, request, origin) }

    suspend fun teachingGrammar(
        connectionId: String, request: TeachingGrammarRequest,
    ): LlmResult<TeachingGrammarResponse> =
        withCurrentService { it.teachingGrammar(connectionId, request) }

    suspend fun visualGrammar(
        connectionId: String,
        request: VisualGrammarRequest,
        origin: LlmInvocationOrigin = LlmInvocationOrigin.USER_EXPLICIT,
    ): LlmResult<VisualGrammarResponse> =
        withCurrentService { it.visualGrammar(connectionId, request, origin) }

    suspend fun generateText(
        connectionId: String,
        request: GenerateTextRequest,
        origin: LlmInvocationOrigin = LlmInvocationOrigin.USER_EXPLICIT,
    ): LlmResult<GeneratedLearningText> =
        withCurrentService { it.generateText(connectionId, request, origin) }

    suspend fun adaptText(
        connectionId: String,
        request: AdaptTextRequest,
        origin: LlmInvocationOrigin = LlmInvocationOrigin.USER_EXPLICIT,
    ): LlmResult<GeneratedLearningText> =
        withCurrentService { it.adaptText(connectionId, request, origin) }

    /**
     * Runs [block] as a child of both the caller and the current generation. Caller cancellation
     * and [invalidate] both cancel the LlmService call and therefore its HTTP request.
     */
    internal suspend fun <T> withCurrentService(block: suspend (LlmService) -> T): T {
        val snapshot = synchronized(lock) {
            check(!closed) { "secure LLM session is closed" }
            check(faulted == null) { "secure LLM session is faulted" }
            check(pendingRevocations.isEmpty()) { "secure LLM credential revocation is pending" }
            check(!transitioning) { "secure LLM configuration transition is in progress" }
            service to generationJob
        }
        return coroutineScope {
            val requestJob = Job(currentCoroutineContext()[Job])
            val watcher = snapshot.second.invokeOnCompletion { cause ->
                val cancellation = CancellationException("secure LLM generation ended")
                cancellation.initCause(cause)
                requestJob.cancel(cancellation)
            }
            try {
                withContext(requestJob + requestDispatcher) {
                    block(snapshot.first)
                }
            } finally {
                watcher.dispose()
                requestJob.cancel()
            }
        }
    }

    fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            service.clearCache()
            generationJob.cancel(CancellationException("secure LLM session closed"))
        }
    }

    private fun buildService(snapshot: Map<String, LlmConnection>): LlmService =
        serviceFactory(clientFactory(snapshot, KeystoreCredentialProvider(secrets, snapshot)))

    /**
     * Revokes the old generation before any secret-store mutation. New calls see
     * [transitioning] and fail fast; existing calls are cancelled by the generation job.
     */
    private fun beginTransition(): Map<String, LlmConnection> = synchronized(lock) {
        check(!closed) { "secure LLM session is closed" }
        transitioning = true
        service.clearCache()
        generationJob.cancel(CancellationException("credential, profile or endpoint changed"))
        connections
    }

    private fun publishTransition(nextConnections: Map<String, LlmConnection>) {
        val nextService = try {
            buildService(nextConnections)
        } catch (error: Throwable) {
            failTransition(error)
            throw error
        }
        synchronized(lock) {
            if (closed) {
                nextService.clearCache()
                faulted = IllegalStateException("secure LLM session is closed")
                transitioning = false
                throw IllegalStateException("secure LLM session is closed")
            }
            connections = nextConnections
            generation += 1
            service = nextService
            generationJob = SupervisorJob()
            if (pendingRevocations.isEmpty()) faulted = null
            transitioning = false
        }
    }

    private fun failTransition(
        error: Throwable,
        connectionId: String? = null,
        profileIds: Set<String> = emptySet(),
    ) {
        synchronized(lock) {
            faulted = error
            if (connectionId != null && profileIds.isNotEmpty()) {
                pendingRevocations.getOrPut(connectionId) { mutableSetOf() } += profileIds
            }
            transitioning = false
        }
    }

    private fun pendingFor(connectionId: String): Set<String> =
        synchronized(lock) { pendingRevocations[connectionId]?.toSet() ?: emptySet() }

    private fun removePending(connectionId: String, profileIds: Set<String>) {
        synchronized(lock) {
            val pending = pendingRevocations[connectionId] ?: return@synchronized
            pending -= profileIds
            if (pending.isEmpty()) pendingRevocations.remove(connectionId)
        }
    }

    /** Profiles of all other connections; cleanup must never revoke another active credential. */
    private fun protectedProfiles(connectionId: String): Set<String> =
        synchronized(lock) {
            connections.values
                .filter { it.id != connectionId }
                .flatMap { connectionProfileIds(it) }
                .toSet()
        }

    private fun cleanupProfiles(connection: LlmConnection): Set<String> =
        safeConnectionProfileIds(connection, connections)

    private fun connectionLocked(connectionId: String): LlmConnection =
        synchronized(lock) { connections[connectionId] }
            ?: throw SecretStoreException.InvalidProfile(connectionId)

    private fun ensureOpenLocked() {
        synchronized(lock) { check(!closed) { "secure LLM session is closed" } }
    }

    private fun sameScope(a: LlmConnection, b: LlmConnection): Boolean =
        SecretProfiles.sameScope(
            a.provider.name,
            canonicalOperationUrl(a.baseUrl),
            b.provider.name,
            canonicalOperationUrl(b.baseUrl),
        )
}
