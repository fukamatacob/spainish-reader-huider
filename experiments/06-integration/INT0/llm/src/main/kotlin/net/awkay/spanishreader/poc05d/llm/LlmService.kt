package net.awkay.spanishreader.poc05d.llm

import kotlinx.coroutines.CompletableDeferred

/**
 * Policy and duplicate-suppression facade around [LlmClient].
 *
 * - Explicit user actions are the default; background calls are blocked unless the caller opts into
 *   [LlmInvocationMode.ALLOW_BACKGROUND].
 * - Identical in-flight requests share the first caller's coroutine. Cancelling the owner cancels the HTTP
 *   call, so no paid request continues after the user leaves the screen. A waiter may cancel without
 *   cancelling the owner.
 * - Successful results are kept in memory for a short TTL, so reopening a card does not issue a second paid request.
 * - The cache is not a learning history and never persists prompts or answers.
 * - This class has no LookupEvent/learning-event dependency. Background use cannot create one accidentally.
 */
class LlmService(
    private val client: LlmClient,
    private val policy: LlmInvocationMode = LlmInvocationMode.ON_DEMAND,
    private val cacheTtlMillis: Long = 5 * 60 * 1_000,
    private val maxCacheEntries: Int = 128,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private data class CacheKey(
        val connectionId: String,
        val connectionScope: String,
        val promptVersion: String,
        val operation: LlmOperation,
        val request: String,
    )

    private data class Entry(val result: LlmResult<*>, val expiresAtMillis: Long)

    private class InFlight {
        val deferred = CompletableDeferred<LlmResult<*>>()
    }

    private val lock = Any()
    private val completed = LinkedHashMap<CacheKey, Entry>()
    private val inFlight = HashMap<CacheKey, InFlight>()
    private var generation = 0L

    suspend fun clarifyWord(
        connectionId: String,
        request: ClarifyWordRequest,
        origin: LlmInvocationOrigin = LlmInvocationOrigin.USER_EXPLICIT,
    ): LlmResult<ClarifyWordResponse> = cached(connectionId, request, origin) { prepared ->
        client.clarifyWord(prepared, request)
    }

    suspend fun testConnection(connectionId: String): LlmResult<ClarifyWordResponse> =
        client.clarifyWord(
            connectionId,
            ClarifyWordRequest(form = "banco", sentence = "Me senté en un banco del parque.", explanationLanguage = "en"),
        )

    suspend fun explainWord(
        connectionId: String,
        request: ExplainWordRequest,
        origin: LlmInvocationOrigin = LlmInvocationOrigin.USER_EXPLICIT,
    ): LlmResult<ExplainWordResponse> = cached(connectionId, request, origin) { prepared ->
        client.explainWord(prepared, request)
    }

    suspend fun translateSentence(
        connectionId: String,
        request: TranslateSentenceRequest,
        origin: LlmInvocationOrigin = LlmInvocationOrigin.USER_EXPLICIT,
    ): LlmResult<TranslateSentenceResponse> = cached(connectionId, request, origin) { prepared ->
        client.translateSentence(prepared, request)
    }

    suspend fun teachingGrammar(
        connectionId: String,
        request: TeachingGrammarRequest,
        origin: LlmInvocationOrigin = LlmInvocationOrigin.USER_EXPLICIT,
    ): LlmResult<TeachingGrammarResponse> = cached(connectionId, request, origin) { prepared ->
        client.teachingGrammar(prepared, request)
    }

    suspend fun visualGrammar(
        connectionId: String,
        request: VisualGrammarRequest,
        origin: LlmInvocationOrigin = LlmInvocationOrigin.USER_EXPLICIT,
    ): LlmResult<VisualGrammarResponse> = cached(connectionId, request, origin) { prepared ->
        client.visualGrammar(prepared, request)
    }

    suspend fun generateText(
        connectionId: String,
        request: GenerateTextRequest,
        origin: LlmInvocationOrigin = LlmInvocationOrigin.USER_EXPLICIT,
    ): LlmResult<GeneratedLearningText> = cached(connectionId, request, origin) { prepared ->
        client.generateText(prepared, request)
    }

    suspend fun adaptText(
        connectionId: String,
        request: AdaptTextRequest,
        origin: LlmInvocationOrigin = LlmInvocationOrigin.USER_EXPLICIT,
    ): LlmResult<GeneratedLearningText> = cached(connectionId, request, origin) { prepared ->
        client.adaptText(prepared, request)
    }

    /** Clears completed results and prevents an older active request from restoring them. */
    fun clearCache() {
        synchronized(lock) {
            completed.clear()
            inFlight.clear()
            generation += 1
        }
    }

    private suspend fun <T> cached(
        connectionId: String,
        request: LlmRequest,
        origin: LlmInvocationOrigin,
        call: suspend (LlmPreparedConnection) -> LlmResult<T>,
    ): LlmResult<T> {
        if (origin == LlmInvocationOrigin.BACKGROUND && policy == LlmInvocationMode.ON_DEMAND) {
            return LlmResult.Failure(
                LlmError.PolicyBlocked("background LLM calls are disabled; use an explicit user action"),
                attempts = 0,
            )
        }
        val problems = request.problems()
        if (problems.isNotEmpty()) {
            return LlmResult.Failure(LlmError.InvalidRequest(problems.joinToString("; ")), attempts = 0)
        }
        val prepared = when (val snapshot = client.prepare(connectionId)) {
            is LlmPreparedResult.Failed -> return LlmResult.Failure(snapshot.error, attempts = 0)
            is LlmPreparedResult.Ready -> snapshot.value
        }
        val key = CacheKey(
            prepared.connection.id,
            prepared.scope,
            PROMPT_VERSION,
            request.operation,
            request.stableKey,
        )
        val flight: InFlight
        val owner: Boolean
        val ownerGeneration: Long
        synchronized(lock) {
            val entry = completed[key]
            if (entry != null && clock() <= entry.expiresAtMillis) {
                @Suppress("UNCHECKED_CAST")
                return entry.result as LlmResult<T>
            }
            if (entry != null) completed.remove(key)
            val existing = inFlight[key]
            if (existing != null) {
                flight = existing
                owner = false
                ownerGeneration = 0
            } else {
                flight = InFlight()
                inFlight[key] = flight
                owner = true
                ownerGeneration = generation
            }
        }
        if (!owner) {
            @Suppress("UNCHECKED_CAST")
            return flight.deferred.await() as LlmResult<T>
        }

        return try {
            val result = call(prepared)
            synchronized(lock) {
                if (result is LlmResult.Success && generation == ownerGeneration) {
                    completed[key] = Entry(result, clock() + cacheTtlMillis)
                    while (completed.size > maxCacheEntries) {
                        val oldest = completed.keys.firstOrNull() ?: break
                        completed.remove(oldest)
                    }
                }
                if (inFlight[key] === flight) inFlight.remove(key)
            }
            flight.deferred.complete(result)
            result
        } catch (error: Throwable) {
            synchronized(lock) {
                if (inFlight[key] === flight) inFlight.remove(key)
            }
            flight.deferred.completeExceptionally(error)
            throw error
        }
    }
}
