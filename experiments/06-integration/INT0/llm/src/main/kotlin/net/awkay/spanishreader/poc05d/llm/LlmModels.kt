package net.awkay.spanishreader.poc05d.llm

/** Cloud providers exercised by PoC 05D. Both speak the OpenAI Chat Completions shape. */
enum class LlmProviderId { DEEPSEEK, OPENROUTER }

/** The five user-visible operations from SPEC 12.3. */
enum class LlmOperation {
    CLARIFY_WORD,
    EXPLAIN_WORD,
    TRANSLATE_SENTENCE,
    VISUAL_GRAMMAR,
    GENERATE_TEXT,
    ADAPT_TEXT,
}

/** Explicit user action is the default; background work is opt-in and blocked by default. */
enum class LlmInvocationOrigin { USER_EXPLICIT, BACKGROUND }

enum class LlmInvocationMode { ON_DEMAND, ALLOW_BACKGROUND }

/** Optional provider thinking control; the live DeepSeek probe disables it explicitly. */
enum class LlmThinkingMode { PROVIDER_DEFAULT, DISABLED }

enum class LlmUncertainty { CONFIDENT, UNCERTAIN, UNKNOWN }

enum class CefrLevel { A1, A2, B1, B2, C1 }

enum class LearningTextLength { SHORT, MEDIUM, LONG }

/**
 * Non-secret connection settings. The API key is deliberately absent: it is read through
 * [LlmCredentialProvider], which PoC 05E will back with Android Keystore.
 */
data class LlmConnection(
    val id: String,
    val provider: LlmProviderId,
    val baseUrl: String,
    val model: String,
    val timeoutMillis: Long = 30_000,
    val maxResponseBytes: Int = 512 * 1024,
    val maxRetries: Int = 1,
    val temperature: Double? = null,
    val maxOutputTokens: Int? = null,
    val appTitle: String? = "Reader Huider",
    val appReferer: String? = null,
    val thinkingMode: LlmThinkingMode = LlmThinkingMode.PROVIDER_DEFAULT,
) {
    fun problems(): List<String> = buildList {
        if (id.isBlank()) add("connection id is required")
        if (baseUrl.isBlank()) add("base URL is required")
        else if (!baseUrl.startsWith("https://", ignoreCase = true)) add("base URL must use HTTPS")
        if (model.isBlank()) add("model id is required")
        if (timeoutMillis !in 1_000..120_000) add("timeoutMillis must be in 1000..120000")
        if (maxResponseBytes !in 1_024..4 * 1024 * 1024) add("maxResponseBytes must be in 1024..4194304")
        if (maxRetries !in 0..3) add("maxRetries must be in 0..3")
        if (temperature != null && temperature !in 0.0..2.0) add("temperature must be in 0..2")
        if (maxOutputTokens != null && maxOutputTokens !in 1..100_000) add("maxOutputTokens must be in 1..100000")
        if (appTitle != null && !isHeaderSafe(appTitle, 120)) add("appTitle contains invalid header characters")
        if (appReferer != null && !isHeaderSafe(appReferer, 300)) add("appReferer contains invalid header characters")
    }

    override fun toString(): String =
        "LlmConnection(id=$id, provider=$provider, baseUrl=${redactBaseUrl(baseUrl)}, model=$model, " +
            "timeoutMillis=$timeoutMillis, maxRetries=$maxRetries, thinkingMode=$thinkingMode)"
}

/** Secrets are read per request and never stored in [LlmConnection], results or metadata. */
fun interface LlmCredentialProvider {
    suspend fun apiKey(connectionId: String): String?
}

sealed interface LlmRequest {
    val operation: LlmOperation
    val stableKey: String
    fun problems(): List<String>
}

data class ClarifyWordRequest(
    val form: String,
    val sentence: String,
    val context: String? = null,
    val targetLanguage: String = "en",
    val explanationLanguage: String = "en",
    val previousMeaning: String? = null,
) : LlmRequest {
    override val operation = LlmOperation.CLARIFY_WORD
    override val stableKey: String =
        keyOf(operation, form, sentence, context, targetLanguage, explanationLanguage, previousMeaning)
    override fun problems(): List<String> = commonProblems(form, 200) + sentenceProblems(sentence) +
        optionalProblems(context, 2_000) + languageProblems(targetLanguage, explanationLanguage) +
        optionalProblems(previousMeaning, 500)
}

data class ExplainWordRequest(
    val form: String,
    val sentence: String,
    val context: String? = null,
    val explanationLanguage: String = "en",
) : LlmRequest {
    override val operation = LlmOperation.EXPLAIN_WORD
    override val stableKey: String = keyOf(operation, form, sentence, context, explanationLanguage)
    override fun problems(): List<String> = commonProblems(form, 200) + sentenceProblems(sentence) +
        optionalProblems(context, 2_000) + languageProblems(explanationLanguage)
}

data class TranslateSentenceRequest(
    val sentence: String,
    val context: String? = null,
    val targetLanguage: String = "en",
) : LlmRequest {
    override val operation = LlmOperation.TRANSLATE_SENTENCE
    override val stableKey: String = keyOf(operation, sentence, context, targetLanguage)
    override fun problems(): List<String> = sentenceProblems(sentence) +
        optionalProblems(context, 2_000) + languageProblems(targetLanguage)
}

data class VisualGrammarRequest(
    val sentence: String,
    val focusForm: String? = null,
    val explanationLanguage: String = "en",
) : LlmRequest {
    override val operation = LlmOperation.VISUAL_GRAMMAR
    override val stableKey: String = keyOf(operation, sentence, focusForm, explanationLanguage)
    override fun problems(): List<String> = sentenceProblems(sentence) +
        optionalProblems(focusForm, 200) + languageProblems(explanationLanguage)
}

data class GenerateTextRequest(
    val topic: String,
    val level: CefrLevel,
    val targetWords: List<String> = emptyList(),
    val length: LearningTextLength = LearningTextLength.MEDIUM,
    val variant: String? = null,
) : LlmRequest {
    override val operation = LlmOperation.GENERATE_TEXT
    override val stableKey: String = keyOf(operation, topic, level, *targetWords.toTypedArray(), length, variant)
    override fun problems(): List<String> = buildList {
        if (topic.isBlank()) add("topic is required")
        if (topic.length > 300) add("topic is too long")
        if (targetWords.size > 30) add("at most 30 target words are supported")
        if (targetWords.any { it.isBlank() || it.length > 80 }) add("target words must be non-blank and at most 80 chars")
        addAll(optionalProblems(variant, 300))
    }
}

data class AdaptTextRequest(
    val source: String,
    val level: CefrLevel,
    val targetWords: List<String> = emptyList(),
    val shorter: Boolean = false,
    val variant: String? = null,
) : LlmRequest {
    override val operation = LlmOperation.ADAPT_TEXT
    override val stableKey: String = keyOf(operation, source, level, shorter, variant, *targetWords.toTypedArray())
    override fun problems(): List<String> = buildList {
        if (source.isBlank()) add("source text is required")
        sourceSizeProblem(source)?.let { add(it) }
        if (targetWords.size > 20 || targetWords.any { it.isBlank() || it.length > 80 }) {
            add("Use up to 20 non-blank target words of at most 80 characters each.")
        }
        addAll(optionalProblems(variant, 300))
    }

    override fun toString(): String = "AdaptTextRequest(sourceChars=${source.length}, level=$level)"

    companion object {
        const val MAX_SOURCE_LENGTH = 32_000
        internal const val SHORT_REQUEST_LENGTH = 8_000

        fun sourceSizeProblem(source: String): String? {
            val characters = source.codePointCount(0, source.length)
            return if (characters <= MAX_SOURCE_LENGTH) null
            else "Text has $characters characters. The limit is $MAX_SOURCE_LENGTH characters."
        }
    }
}

data class LlmUsage(
    val inputTokens: Int? = null,
    val outputTokens: Int? = null,
    val totalTokens: Int? = null,
    val costUsd: Double? = null,
)

data class LlmCallMetadata(
    val provider: LlmProviderId,
    val requestedModel: String,
    val responseModel: String?,
    val responseId: String?,
    val usage: LlmUsage,
    val latencyMillis: Long,
    val attempts: Int,
) {
    override fun toString(): String =
        "LlmCallMetadata(provider=$provider, requestedModel=$requestedModel, " +
            "usage=$usage, latencyMillis=$latencyMillis, attempts=$attempts)"
}

data class ClarifyWordResponse(
    val meaning: String,
    val lemma: String?,
    val partOfSpeech: String?,
    val alternatives: List<String>,
    val uncertainty: LlmUncertainty,
)

data class GrammarExample(val spanish: String, val english: String)

data class ExplainWordResponse(
    val explanation: String,
    val grammarNotes: List<String>,
    val examples: List<GrammarExample>,
    val uncertainty: LlmUncertainty,
)

data class TranslateSentenceResponse(
    val translation: String,
    val uncertainty: LlmUncertainty = LlmUncertainty.UNKNOWN,
)

enum class GrammarComponentType {
    SUBJECT,
    VERB,
    OBJECT,
    CLAUSE,
    MODIFIER,
    PREPOSITIONAL_PHRASE,
    REFLEXIVE,
    CLITIC,
    TENSE_MOOD,
    OTHER,
}

data class GrammarComponent(
    val id: String,
    val type: GrammarComponentType,
    val startUtf16: Int,
    val endUtf16: Int,
    val label: String,
    val explanation: String,
)

/** Validated, renderer-safe visual grammar. No HTML or arbitrary component types cross this boundary. */
data class VisualGrammarResponse(
    val schemaVersion: String,
    val sentence: String,
    val components: List<GrammarComponent>,
    val uncertainty: LlmUncertainty,
)

/** Minimal, text-free diagnostic captured when visual-grammar validation fails. */
data class VisualGrammarDiagnosticComponent(
    val type: String,
    val startUtf16: Int,
    val endUtf16: Int,
)

data class VisualGrammarDiagnosticSnapshot(
    val sentenceUtf16Length: Int,
    val components: List<VisualGrammarDiagnosticComponent>,
    val errorCode: String,
    val errorCategory: String = "SCHEMA_VIOLATION",
)

data class GeneratedLearningText(
    val title: String,
    val text: String,
    val level: CefrLevel,
    val usedTargetWords: List<String>,
    val uncertainty: LlmUncertainty,
)

sealed interface LlmError {
    val message: String

    data object NotConfigured : LlmError {
        override val message = "LLM connection is not configured: no API key"
    }

    data class InvalidConfig(val reason: String) : LlmError {
        override val message = "Invalid LLM configuration: $reason"
    }

    data class InvalidRequest(val reason: String) : LlmError {
        override val message = "Invalid LLM request: $reason"
    }

    data class PolicyBlocked(val reason: String) : LlmError {
        override val message = "LLM request blocked by policy: $reason"
    }

    data class Http(val status: Int, val detail: String, val retryable: Boolean) : LlmError {
        override val message = "HTTP $status: $detail"
    }

    data class RateLimited(val retryAfterMillis: Long?, val detail: String) : LlmError {
        override val message = "Rate limited" + (retryAfterMillis?.let { "; retry after $it ms" } ?: "") +
            (detail.takeIf { it.isNotBlank() }?.let { ": $it" } ?: "")
    }

    data object Timeout : LlmError {
        override val message = "LLM request timed out"
    }

    data class Network(val detail: String) : LlmError {
        override val message = "LLM network error: $detail"
    }

    data class MalformedResponse(val reason: String) : LlmError {
        override val message = "Malformed LLM response: $reason"
    }

    data class SchemaViolation(
        val reason: String,
        val diagnostics: VisualGrammarDiagnosticSnapshot? = null,
    ) : LlmError {
        override val message = "Invalid structured LLM response: $reason"
    }

    data class ResponseTooLarge(val maxBytes: Int) : LlmError {
        override val message = "LLM response exceeds $maxBytes bytes"
    }

    data object UnsupportedContentType : LlmError {
        override val message = "Unsupported LLM response content type"
    }

    data class EmptyResponse(val reason: String) : LlmError {
        override val message = "Empty LLM response: $reason"
    }

    data object Truncated : LlmError {
        override val message = "LLM response was truncated at the output limit"
    }

    data class Internal(val reason: String) : LlmError {
        override val message = "LLM client error: $reason"
    }
}

sealed interface LlmResult<out T> {
    data class Success<T>(val value: T, val meta: LlmCallMetadata) : LlmResult<T> {
        override fun toString(): String =
            "Success(provider=${meta.provider}, requestedModel=${meta.requestedModel}, " +
                "attempts=${meta.attempts}, latencyMillis=${meta.latencyMillis})"
    }

    data class Failure(val error: LlmError, val attempts: Int, val meta: LlmCallMetadata? = null) :
        LlmResult<Nothing> {
        override fun toString(): String = "Failure(error=${error.message}, attempts=$attempts)"
    }
}

fun <T> LlmResult<T>.valueOrNull(): T? = (this as? LlmResult.Success<T>)?.value

private fun redactBaseUrl(raw: String): String =
    raw.substringBefore('?').substringBefore('#').replace(Regex("//[^/@]+@"), "//")

private fun keyOf(vararg parts: Any?): String = buildString {
    parts.forEach { part ->
        val text = part?.toString().orEmpty()
        append(text.length).append(':').append(text)
    }
}

internal fun isHeaderSafe(value: String, maxLength: Int): Boolean =
    value.length <= maxLength && value.all { it.code in 0x20..0x7e }

private fun commonProblems(form: String, max: Int): List<String> =
    buildList {
        if (form.isBlank()) add("form is required")
        if (form.length > max) add("form is too long")
    }

private fun sentenceProblems(sentence: String): List<String> = buildList {
    if (sentence.isBlank()) add("sentence is required")
    if (sentence.length > 4_000) add("sentence is too long")
}

private fun optionalProblems(value: String?, max: Int): List<String> =
    if (value != null && value.length > max) listOf("optional text is too long") else emptyList()

private fun languageProblems(vararg languages: String): List<String> =
    languages.mapNotNull { language ->
        if (language.isBlank() || language.length > 20) "language tag is invalid" else null
    }
