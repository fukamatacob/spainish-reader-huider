package net.awkay.spanishreader.integration

import android.content.Context
import kotlinx.coroutines.CancellationException
import net.awkay.spanishreader.poc05e.secure.AndroidKeystoreSecretStore
import net.awkay.spanishreader.poc05d.llm.TeachingGrammarRequest
import net.awkay.spanishreader.poc05d.llm.TeachingGrammarResponse
import net.awkay.spanishreader.poc05d.llm.AdaptTextRequest
import net.awkay.spanishreader.poc05d.llm.GenerateTextRequest
import net.awkay.spanishreader.poc05d.llm.GeneratedLearningText
import net.awkay.spanishreader.poc05d.llm.ClarifyWordRequest
import net.awkay.spanishreader.poc05d.llm.ClarifyWordResponse
import net.awkay.spanishreader.poc05d.llm.LlmClient
import net.awkay.spanishreader.poc05d.llm.LlmCredentialProvider
import net.awkay.spanishreader.poc05d.llm.LlmConnection
import net.awkay.spanishreader.poc05d.llm.LlmService
import net.awkay.spanishreader.poc05e.core.SecretStore
import net.awkay.spanishreader.poc05d.llm.LlmError
import net.awkay.spanishreader.poc05d.llm.LlmInvocationOrigin
import net.awkay.spanishreader.poc05d.llm.LlmProviderId
import net.awkay.spanishreader.poc05d.llm.LlmResult
import net.awkay.spanishreader.poc05d.llm.LlmThinkingMode
import net.awkay.spanishreader.poc05d.llm.TranslateSentenceRequest
import net.awkay.spanishreader.poc05d.llm.TranslateSentenceResponse
import net.awkay.spanishreader.poc05e.secure.SecureLlmSession
import net.awkay.spanishreader.poc05e.secure.secretProfileId
import java.io.Closeable

/** One fixed DeepSeek profile; the key is only ever read through Android Keystore. */
class LlmCoordinator internal constructor(
    private val store: SecretStore,
    private val networkAvailable: () -> Boolean,
    clientFactory: (Map<String, LlmConnection>, LlmCredentialProvider, () -> LlmError?) -> LlmClient,
    clock: () -> Long = System::currentTimeMillis,
) : Closeable {
    constructor(
        context: Context,
        networkAvailable: () -> Boolean = { NetworkStatus.hasValidatedInternet(context.applicationContext) },
    ) : this(AndroidKeystoreSecretStore(context), networkAvailable, LlmClient::create)

    val connection = LlmConnection(
        id = "deepseek",
        provider = LlmProviderId.DEEPSEEK,
        baseUrl = "https://api.deepseek.com",
        model = "deepseek-flash",
        timeoutMillis = 30_000,
        maxRetries = 0,
        maxOutputTokens = 4096,
        thinkingMode = LlmThinkingMode.DISABLED,
    )
    private val connections = mapOf(connection.id to connection)
    private val session = SecureLlmSession(
        connections,
        store,
        clientFactory = { snapshot, credentials ->
            clientFactory(snapshot, credentials) {
                // Client calls this only after credentials, cache and in-flight admission.
                OfflinePolicy.failure(networkAvailable(), hasKey = true)
            }
        },
        serviceFactory = { LlmService(it, clock = clock) },
    )
    private val profile = secretProfileId(connection)

    suspend fun hasKey(): Boolean = try {
        store.exists(profile)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }

    suspend fun saveKey(key: String) {
        session.setSecret(connection.id, key)
    }

    suspend fun deleteKey() {
        session.deleteSecret(connection.id)
    }

    internal fun credentialGeneration(): Long = session.currentGeneration()

    internal fun isCurrentCredentialGeneration(generation: Long): Boolean =
        session.isCurrentGeneration(generation)

    suspend fun testConnection(): LlmResult<ClarifyWordResponse> =
        normalizeNetworkFailure(session.testConnection(connection.id))

    suspend fun clarify(form: String, sentence: String, previousMeaning: String? = null, language: String = "en"): LlmResult<ClarifyWordResponse> =
        normalizeNetworkFailure(
            session.clarifyWord(
                connection.id,
                ClarifyWordRequest(
                    form = form,
                    sentence = sentence,
                    previousMeaning = previousMeaning,
                    targetLanguage = language,
                    explanationLanguage = language,
                ),
                LlmInvocationOrigin.USER_EXPLICIT,
            ),
        )

    suspend fun translate(sentence: String, language: String = "en"): LlmResult<TranslateSentenceResponse> =
        normalizeNetworkFailure(
            session.translateSentence(
                connection.id,
                TranslateSentenceRequest(sentence = sentence, targetLanguage = language),
                LlmInvocationOrigin.USER_EXPLICIT,
            ),
        )

    suspend fun grammar(request: TeachingGrammarRequest): LlmResult<TeachingGrammarResponse> =
        normalizeNetworkFailure(session.teachingGrammar(connection.id, request))

    suspend fun generate(request: GenerateTextRequest): LlmResult<GeneratedLearningText> =
        normalizeNetworkFailure(session.generateText(connection.id, request))

    suspend fun adapt(request: AdaptTextRequest): LlmResult<GeneratedLearningText> =
        normalizeNetworkFailure(session.adaptText(connection.id, request))

    private fun <T> normalizeNetworkFailure(result: LlmResult<T>): LlmResult<T> {
        if (result is LlmResult.Failure && result.attempts > 0 &&
            (result.error is LlmError.Network || result.error is LlmError.Timeout)
        ) {
            val normalized = NetworkFailurePolicy.normalize(result.error, networkAvailable())
            if (normalized !== result.error) {
                return LlmResult.Failure(normalized, result.attempts, result.meta)
            }
        }
        return result
    }

    override fun close() = session.close()
}
