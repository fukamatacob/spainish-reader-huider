package net.awkay.spanishreader.integration

import android.content.Context
import android.util.Log
import net.awkay.spanishreader.poc05e.secure.AndroidKeystoreSecretStore
import net.awkay.spanishreader.poc05d.llm.ClarifyWordRequest
import net.awkay.spanishreader.poc05d.llm.ClarifyWordResponse
import net.awkay.spanishreader.poc05d.llm.LlmConnection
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
class LlmCoordinator(
    context: Context,
    private val networkAvailable: () -> Boolean = {
        NetworkStatus.hasValidatedInternet(context.applicationContext)
    },
) : Closeable {
    private val appContext = context.applicationContext
    private val store = AndroidKeystoreSecretStore(context)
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
    private val session = SecureLlmSession(connections, store)
    private val profile = secretProfileId(connection)

    suspend fun hasKey(): Boolean = runCatching { store.exists(profile) }.getOrDefault(false)

    suspend fun saveKey(key: String) {
        session.setSecret(connection.id, key)
    }

    suspend fun deleteKey() {
        session.deleteSecret(connection.id)
    }

    /** Pure preflight used by the card before it shows a loading state. */
    suspend fun preflightError(): LlmError? {
        logNetworkSnapshot()
        if (networkAvailable()) return null
        return OfflinePolicy.failure(networkAvailable = false, hasKey = hasKey())
    }

    suspend fun clarify(form: String, sentence: String, previousMeaning: String? = null): LlmResult<ClarifyWordResponse> {
        logNetworkSnapshot()
        offlineFailure()?.let { return it }
        logHttpAttempt("clarify")
        val started = System.nanoTime()
        val result = normalizeNetworkFailure(
            session.clarifyWord(
                connection.id,
                ClarifyWordRequest(
                    form = form,
                    sentence = sentence,
                    previousMeaning = previousMeaning,
                    targetLanguage = "en",
                    explanationLanguage = "en",
                ),
                LlmInvocationOrigin.USER_EXPLICIT,
            )
        )
        logHttpResult("clarify", result, started)
        return result
    }

    suspend fun translate(sentence: String): LlmResult<TranslateSentenceResponse> {
        logNetworkSnapshot()
        offlineFailure()?.let { return it }
        logHttpAttempt("translate")
        val started = System.nanoTime()
        val result = normalizeNetworkFailure(
            session.translateSentence(
                connection.id,
                TranslateSentenceRequest(sentence = sentence, targetLanguage = "en"),
                LlmInvocationOrigin.USER_EXPLICIT,
            )
        )
        logHttpResult("translate", result, started)
        return result
    }

    private suspend fun <T> normalizeNetworkFailure(result: LlmResult<T>): LlmResult<T> {
        if (result is LlmResult.Failure) {
            val normalized = NetworkFailurePolicy.normalize(result.error, networkAvailable())
            if (normalized !== result.error) {
                return LlmResult.Failure(normalized, result.attempts, result.meta)
            }
        }
        return result
    }

    private fun logNetworkSnapshot() {
        if (!BuildConfig.DEBUG) return
        val snapshot = NetworkStatus.snapshot(appContext)
        Log.i(TAG, "explicit AI preflight ${snapshot.forLog()}")
    }

    private fun logHttpAttempt(action: String) {
        if (BuildConfig.DEBUG) Log.i(TAG, "HTTP attempt action=$action")
    }

    private fun <T> logHttpResult(action: String, result: LlmResult<T>, started: Long) {
        if (!BuildConfig.DEBUG) return
        val elapsed = (System.nanoTime() - started) / 1_000_000
        when (result) {
            is LlmResult.Success -> Log.i(TAG, "HTTP result action=$action success ms=$elapsed")
            is LlmResult.Failure -> Log.i(
                TAG,
                "HTTP result action=$action failure=${result.error::class.simpleName} ms=$elapsed",
            )
        }
    }

    /**
     * Explicit AI actions fail immediately when there is no validated network.
     * If no key is configured, preserve the existing NOT_CONFIGURED diagnostic.
     */
    private suspend fun offlineFailure(): LlmResult<Nothing>? {
        if (networkAvailable()) return null
        val error = OfflinePolicy.failure(networkAvailable = false, hasKey = hasKey()) ?: return null
        return LlmResult.Failure(error, attempts = 0)
    }

    override fun close() = session.close()

    private companion object {
        const val TAG = "ReaderHuiderDeepSeek"
    }
}
