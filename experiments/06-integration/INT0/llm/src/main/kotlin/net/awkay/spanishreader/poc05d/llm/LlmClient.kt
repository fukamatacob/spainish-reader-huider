package net.awkay.spanishreader.poc05d.llm

import java.security.MessageDigest
import java.util.concurrent.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class LlmPreparedConnection(
    val connection: LlmConnection,
    val apiKey: String,
    val scope: String,
) {
    override fun toString(): String =
        "LlmPreparedConnection(connection=$connection, scopeChars=${scope.length})"
}

internal sealed interface LlmPreparedResult {
    data class Ready(val value: LlmPreparedConnection) : LlmPreparedResult {
        override fun toString(): String = "Ready($value)"
    }

    data class Failed(val error: LlmError) : LlmPreparedResult
}

/**
 * Provider-neutral gateway: one configured connection per request, one transport, one parsed operation.
 * There is deliberately no fallback route: a failure never quietly contacts another provider.
 */
class LlmClient internal constructor(
    private val connections: Map<String, LlmConnection>,
    private val credentials: LlmCredentialProvider,
    private val transport: LlmTransport = OkHttpLlmTransport(),
    private val sleep: suspend (Long) -> Unit = { delay(it) },
    private val clock: () -> Long = System::currentTimeMillis,
    private val beforeTransport: () -> LlmError? = { null },
) {
    /**
     * One immutable snapshot of connection + credential for a single logical request.
     * The same snapshot selects the cache/in-flight scope and is used for Authorization,
     * so a credential rotation cannot split one answer across two keys.
     */
    internal suspend fun prepare(connectionId: String): LlmPreparedResult {
        val connection = connections[connectionId]
            ?: return LlmPreparedResult.Failed(LlmError.InvalidConfig("unknown connection id"))
        val problems = connection.problems() + LlmEndpointPolicy.problems(connection)
        if (problems.isNotEmpty()) {
            return LlmPreparedResult.Failed(LlmError.InvalidConfig(problems.joinToString("; ")))
        }
        val key = try {
            credentials.apiKey(connection.id)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            return LlmPreparedResult.Failed(LlmError.Internal("credential lookup failed"))
        }
        if (key.isNullOrBlank()) return LlmPreparedResult.Failed(LlmError.NotConfigured)
        if (!isValidApiKey(key)) {
            return LlmPreparedResult.Failed(LlmError.InvalidConfig("API key contains invalid header characters"))
        }
        val scope = buildString {
            listOf(
                connection.id,
                connection.provider.name,
                connection.baseUrl.trimEnd('/'),
                connection.model,
                connection.thinkingMode.name,
                sha256Prefix(key),
            ).forEach { part -> append(part.length).append(':').append(part) }
        }
        return LlmPreparedResult.Ready(LlmPreparedConnection(connection, key, scope))
    }

    suspend fun clarifyWord(connectionId: String, request: ClarifyWordRequest): LlmResult<ClarifyWordResponse> =
        withPrepared(connectionId) { clarifyWord(it, request) }

    internal suspend fun clarifyWord(
        prepared: LlmPreparedConnection,
        request: ClarifyWordRequest,
    ): LlmResult<ClarifyWordResponse> =
        execute(prepared, request) { LlmResponseParser.clarify(it.content) }

    suspend fun explainWord(connectionId: String, request: ExplainWordRequest): LlmResult<ExplainWordResponse> =
        withPrepared(connectionId) { explainWord(it, request) }

    internal suspend fun explainWord(
        prepared: LlmPreparedConnection,
        request: ExplainWordRequest,
    ): LlmResult<ExplainWordResponse> =
        execute(prepared, request) { LlmResponseParser.explain(it.content) }

    suspend fun translateSentence(
        connectionId: String,
        request: TranslateSentenceRequest,
    ): LlmResult<TranslateSentenceResponse> =
        withPrepared(connectionId) { translateSentence(it, request) }

    internal suspend fun translateSentence(
        prepared: LlmPreparedConnection,
        request: TranslateSentenceRequest,
    ): LlmResult<TranslateSentenceResponse> =
        execute(prepared, request) { LlmResponseParser.translation(it.content) }

    internal suspend fun teachingGrammar(
        prepared: LlmPreparedConnection,
        request: TeachingGrammarRequest,
    ): LlmResult<TeachingGrammarResponse> =
        execute(prepared, request) {
            if (it.finishReason == "length") throw LlmParseException(LlmError.Truncated)
            TeachingGrammarContract.parse(it.content, request)
        }

    suspend fun visualGrammar(
        connectionId: String,
        request: VisualGrammarRequest,
    ): LlmResult<VisualGrammarResponse> =
        withPrepared(connectionId) { visualGrammar(it, request) }

    internal suspend fun visualGrammar(
        prepared: LlmPreparedConnection,
        request: VisualGrammarRequest,
    ): LlmResult<VisualGrammarResponse> =
        execute(prepared, request) { LlmResponseParser.visualGrammar(it.content, request) }

    suspend fun generateText(
        connectionId: String,
        request: GenerateTextRequest,
    ): LlmResult<GeneratedLearningText> =
        withPrepared(connectionId) { generateText(it, request) }

    internal suspend fun generateText(
        prepared: LlmPreparedConnection,
        request: GenerateTextRequest,
    ): LlmResult<GeneratedLearningText> =
        execute(prepared, request) { LlmResponseParser.generatedText(it.content, request.level) }

    suspend fun adaptText(connectionId: String, request: AdaptTextRequest): LlmResult<GeneratedLearningText> =
        withPrepared(connectionId) { adaptText(it, request) }

    internal suspend fun adaptText(
        prepared: LlmPreparedConnection,
        request: AdaptTextRequest,
    ): LlmResult<GeneratedLearningText> =
        execute(prepared, request) { LlmResponseParser.generatedText(it.content, request.level, maxTextLength = 64_000) }

    private suspend fun <T> withPrepared(
        connectionId: String,
        block: suspend (LlmPreparedConnection) -> LlmResult<T>,
    ): LlmResult<T> = when (val prepared = prepare(connectionId)) {
        is LlmPreparedResult.Failed -> LlmResult.Failure(prepared.error, attempts = 0)
        is LlmPreparedResult.Ready -> block(prepared.value)
    }

    private suspend fun <T> execute(
        prepared: LlmPreparedConnection,
        request: LlmRequest,
        parse: (ChatEnvelope) -> T,
    ): LlmResult<T> {
        val studio = request is GenerateTextRequest || request is AdaptTextRequest
        val connection = if (studio) {
            val outputBudget = if (request is AdaptTextRequest &&
                request.source.length > AdaptTextRequest.SHORT_REQUEST_LENGTH) 16_384 else 4_096
            prepared.connection.copy(timeoutMillis = 120_000, maxRetries = 0, maxOutputTokens = outputBudget)
        } else prepared.connection
        val requestProblems = request.problems()
        if (requestProblems.isNotEmpty()) {
            return failure(LlmError.InvalidRequest(requestProblems.joinToString("; ")), 0, connection)
        }
        val adapter = LlmProviders.of(connection.provider)
        val prompt = LlmPromptBuilder.prompt(request)
        val body = LlmPromptBuilder.chatBody(connection, prompt)
        val requestLimit = if (request is AdaptTextRequest) 256 * 1024 else MAX_REQUEST_BYTES
        if (body.toByteArray(Charsets.UTF_8).size > requestLimit) {
            return failure(LlmError.InvalidRequest("request body is too large"), 0, connection)
        }
        val httpRequest = LlmHttpRequest(
            url = adapter.endpoint(connection),
            headers = adapter.headers(connection, prepared.apiKey),
            body = body,
            timeoutMillis = connection.timeoutMillis,
            maxResponseBytes = connection.maxResponseBytes,
            readTimeoutMillis = connection.timeoutMillis.takeIf { studio },
        )

        val started = clock()
        var attempt = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            beforeTransport()?.let { return failure(it, attempt, connection, started) }
            attempt += 1
            val response = try {
                transport.execute(httpRequest)
            } catch (error: LlmTransportException) {
                if (error.error is LlmError.Timeout || error.error is LlmError.Network) {
                    if (attempt <= connection.maxRetries) {
                        sleep(backoff(attempt))
                        continue
                    }
                }
                return failure(error.error, attempt, connection, started)
            }

            val mediaType = response.contentType?.substringBefore(';')?.trim()?.lowercase()
            if (response.status !in 200..299) {
                when {
                    response.status == 429 -> {
                        val retryAfter = parseRetryAfterMillis(response.retryAfter)?.coerceAtMost(MAX_RETRY_AFTER_MILLIS)
                        if (attempt <= connection.maxRetries) {
                            sleep(retryAfter ?: backoff(attempt))
                            continue
                        }
                        return failure(LlmError.RateLimited(retryAfter, "rate limited"), attempt, connection, started)
                    }
                    response.status in 500..599 -> {
                        if (attempt <= connection.maxRetries) {
                            sleep(backoff(attempt))
                            continue
                        }
                        return failure(
                            LlmError.Http(response.status, statusDetail(response.status), retryable = true),
                            attempt,
                            connection,
                            started,
                        )
                    }
                    else -> return failure(
                        LlmError.Http(response.status, statusDetail(response.status), retryable = false),
                        attempt,
                        connection,
                        started,
                    )
                }
            }

            if (response.body.isBlank()) {
                return failure(LlmError.EmptyResponse("HTTP ${response.status} with empty body"), attempt, connection, started)
            }
            if (mediaType != null && mediaType !in ALLOWED_MEDIA_TYPES) {
                return failure(LlmError.UnsupportedContentType, attempt, connection, started)
            }
            val envelope = try {
                LlmResponseParser.envelope(response.body)
            } catch (error: LlmParseException) {
                return failure(error.error, attempt, connection, started)
            }
            if (studio && envelope.finishReason != "stop") {
                return failure(LlmError.Truncated, attempt, connection, started)
            }
            val parsed = try {
                withContext(Dispatchers.Default) {
                    currentCoroutineContext().ensureActive()
                    val value = parse(envelope)
                    currentCoroutineContext().ensureActive()
                    envelope to value
                }
            } catch (error: LlmParseException) {
                return failure(
                    error.error,
                    attempt,
                    connection,
                    started,
                    usage = envelope.usage,
                    responseModel = envelope.responseModel,
                    responseId = envelope.responseId,
                )
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                return failure(
                    LlmError.Internal("response parsing failed"),
                    attempt,
                    connection,
                    started,
                    usage = envelope.usage,
                    responseModel = envelope.responseModel,
                    responseId = envelope.responseId,
                )
            }
            return LlmResult.Success(
                value = parsed.second,
                meta = LlmCallMetadata(
                    provider = connection.provider,
                    requestedModel = connection.model,
                    responseModel = parsed.first.responseModel,
                    responseId = parsed.first.responseId,
                    usage = parsed.first.usage,
                    latencyMillis = clock() - started,
                    attempts = attempt,
                ),
            )
        }
    }

    private fun failure(
        error: LlmError,
        attempts: Int,
        connection: LlmConnection? = null,
        started: Long? = null,
        usage: LlmUsage = LlmUsage(),
        responseModel: String? = null,
        responseId: String? = null,
    ): LlmResult.Failure = LlmResult.Failure(
        error = error,
        attempts = attempts,
        meta = connection?.let {
            LlmCallMetadata(
                provider = it.provider,
                requestedModel = it.model,
                responseModel = responseModel,
                responseId = responseId,
                usage = usage,
                latencyMillis = started?.let { start -> clock() - start } ?: 0,
                attempts = attempts,
            )
        },
    )

    private fun backoff(attempt: Int): Long =
        (INITIAL_BACKOFF_MILLIS shl (attempt - 1).coerceIn(0, 5)).coerceAtMost(MAX_BACKOFF_MILLIS)

    private fun statusDetail(status: Int): String = when (status) {
        401, 403 -> "authentication or permission failed"
        404 -> "endpoint not found"
        429 -> "rate limited"
        in 500..599 -> "provider unavailable"
        else -> "request rejected"
    }

    private fun sha256Prefix(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .take(8)
            .joinToString("") { "%02x".format(it) }

    companion object {
        fun isValidApiKey(value: String): Boolean = value.isNotBlank() && isHeaderSafe(value, 4_096)

        /** Production factory: the secure transport is fixed and cannot be replaced by the caller. */
        fun create(
            connections: Map<String, LlmConnection>,
            credentials: LlmCredentialProvider,
            beforeTransport: () -> LlmError? = { null },
        ): LlmClient = LlmClient(connections, credentials, beforeTransport = beforeTransport)

        /** Uses the same request and parsing path with a controlled transport. */
        fun createForTesting(
            connections: Map<String, LlmConnection>,
            credentials: LlmCredentialProvider,
            transport: LlmTransport,
            beforeTransport: () -> LlmError? = { null },
        ): LlmClient = LlmClient(connections, credentials, transport, beforeTransport = beforeTransport)

        private const val MAX_REQUEST_BYTES = 64 * 1024
        private const val MAX_RETRY_AFTER_MILLIS = 30_000L
        private const val INITIAL_BACKOFF_MILLIS = 250L
        private const val MAX_BACKOFF_MILLIS = 2_000L
        private val ALLOWED_MEDIA_TYPES = setOf("application/json", "text/json", "text/plain")
    }
}
