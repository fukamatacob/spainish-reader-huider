package net.awkay.spanishreader.poc05d.llm

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

internal class LlmParseException(val error: LlmError) : Exception(error.message)

internal data class ChatEnvelope(
    val content: String,
    val responseModel: String?,
    val responseId: String?,
    val usage: LlmUsage,
    val finishReason: String?,
)

/** Strict-enough parsing: transport JSON, then operation-specific semantic validation. */
internal object LlmResponseParser {
    private val json = Json { ignoreUnknownKeys = true }
    private val JSON_INTEGER = Regex("-?(?:0|[1-9][0-9]*)")
    private val JSON_NUMBER = Regex("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?")
    private const val MAX_NUMERIC_TOKEN_CHARS = 64
    private const val MAX_STRUCTURED_CHARS = 256 * 1024

    fun envelope(body: String): ChatEnvelope {
        if (body.isBlank()) throw LlmParseException(LlmError.EmptyResponse("response body is blank"))
        val root = try {
            json.parseToJsonElement(body) as? JsonObject
                ?: throw LlmParseException(LlmError.MalformedResponse("top-level JSON is not an object"))
        } catch (error: LlmParseException) {
            throw error
        } catch (_: Exception) {
            throw LlmParseException(LlmError.MalformedResponse("response is not valid JSON"))
        }
        val choices = root["choices"] as? JsonArray
        if (choices == null || choices.isEmpty()) {
            throw LlmParseException(LlmError.MalformedResponse("missing non-empty choices array"))
        }
        val choice = choices.firstOrNull() as? JsonObject
            ?: throw LlmParseException(LlmError.MalformedResponse("choices[0] is not an object"))
        val finish = (choice["finish_reason"] as? JsonPrimitive)?.content
        if (finish == "length") throw LlmParseException(LlmError.Truncated)
        val message = choice["message"] as? JsonObject
            ?: throw LlmParseException(LlmError.MalformedResponse("missing choices[0].message"))
        val content = (message["content"] as? JsonPrimitive)
            ?.takeIf { it.isString }
            ?.content
            ?: throw LlmParseException(LlmError.MalformedResponse("missing string choices[0].message.content"))
        if (content.isBlank()) throw LlmParseException(LlmError.EmptyResponse("message content is blank"))
        val usageElement = root["usage"]
        if (usageElement != null && usageElement !is JsonObject) {
            throw LlmParseException(LlmError.SchemaViolation("usage must be an object"))
        }
        val usage = parseUsage(usageElement)
        return ChatEnvelope(
            content = content,
            responseModel = optionalString(root, "model", 200),
            responseId = optionalString(root, "id", 200),
            usage = usage,
            finishReason = finish,
        )
    }

    fun clarify(content: String): ClarifyWordResponse {
        val obj = objectFrom(content)
        return ClarifyWordResponse(
            meaning = requiredString(obj, "meaning", 600),
            lemma = optionalString(obj, "lemma", 100),
            partOfSpeech = optionalString(obj, "partOfSpeech", 80),
            alternatives = requiredStringList(obj, "alternatives", maxItems = 8, maxLength = 200),
            uncertainty = uncertainty(obj),
        )
    }

    fun explain(content: String): ExplainWordResponse {
        val obj = objectFrom(content)
        val examplesArray = obj["examples"] as? JsonArray
            ?: throw LlmParseException(LlmError.SchemaViolation("examples is required"))
        val examples = examplesArray.mapIndexed { index, element ->
            val item = element as? JsonObject
                ?: throw LlmParseException(LlmError.SchemaViolation("examples[$index] is not an object"))
            GrammarExample(
                spanish = requiredString(item, "spanish", 300),
                english = requiredString(item, "english", 300),
            )
        }
        if (examples.size > 6) throw LlmParseException(LlmError.SchemaViolation("too many examples"))
        return ExplainWordResponse(
            explanation = requiredString(obj, "explanation", 2_000),
            grammarNotes = requiredStringList(obj, "grammarNotes", maxItems = 10, maxLength = 300),
            examples = examples,
            uncertainty = uncertainty(obj),
        )
    }

    fun visualGrammar(content: String, request: VisualGrammarRequest): VisualGrammarResponse {
        val obj = objectFrom(content)
        val version = requiredString(obj, "schemaVersion", 20)
        if (version != "1.0") throw LlmParseException(LlmError.SchemaViolation("unsupported schemaVersion"))
        val sentence = requiredString(obj, "sentence", 4_000)
        if (sentence != request.sentence) {
            throw LlmParseException(LlmError.SchemaViolation("sentence does not match the request"))
        }
        val array = obj["components"] as? JsonArray
            ?: throw LlmParseException(LlmError.SchemaViolation("components must be an array"))
        if (array.isEmpty() || array.size > 12) {
            throw LlmParseException(LlmError.SchemaViolation("components count must be 1..12"))
        }
        val seen = mutableSetOf<String>()
        val components = array.mapIndexed { index, element ->
            val item = element as? JsonObject
                ?: throw LlmParseException(LlmError.SchemaViolation("components[$index] is not an object"))
            val id = requiredString(item, "id", 40)
            if (!id.matches(Regex("[A-Za-z0-9_-]{1,40}"))) {
                throw LlmParseException(LlmError.SchemaViolation("components[$index].id has invalid characters"))
            }
            if (!seen.add(id)) throw LlmParseException(LlmError.SchemaViolation("duplicate component id"))
            val typeName = requiredString(item, "type", 40)
            val type = GrammarComponentType.entries.firstOrNull { it.name == typeName }
                ?: throw LlmParseException(LlmError.SchemaViolation("components[$index].type is unsupported"))
            val start = requiredInt(item, "startUtf16", "components[$index].startUtf16")
            val end = requiredInt(item, "endUtf16", "components[$index].endUtf16")
            if (start < 0 || end > sentence.length || start >= end) {
                throw LlmParseException(LlmError.SchemaViolation("components[$index] span is outside the sentence"))
            }
            if (start > 0 && sentence[start - 1].isHighSurrogate() && sentence[start].isLowSurrogate()) {
                throw LlmParseException(LlmError.SchemaViolation("components[$index] splits a surrogate pair"))
            }
            if (end < sentence.length && sentence[end - 1].isHighSurrogate() && sentence[end].isLowSurrogate()) {
                throw LlmParseException(LlmError.SchemaViolation("components[$index] splits a surrogate pair"))
            }
            val label = requiredString(item, "label", 80)
            val explanation = requiredString(item, "explanation", 500)
            rejectUnsafeMarkup(label, "components[$index].label")
            rejectUnsafeMarkup(explanation, "components[$index].explanation")
            GrammarComponent(id, type, start, end, label, explanation)
        }
        val diagnostic = { code: String ->
            VisualGrammarDiagnosticSnapshot(
                sentenceUtf16Length = sentence.length,
                components = components.map { component ->
                    VisualGrammarDiagnosticComponent(
                        type = component.type.name,
                        startUtf16 = component.startUtf16,
                        endUtf16 = component.endUtf16,
                    )
                },
                errorCode = code,
            )
        }
        components.forEach { component ->
            val span = sentence.substring(component.startUtf16, component.endUtf16)
            val cutsWordStart = component.startUtf16 > 0 &&
                sentence[component.startUtf16 - 1].isLetterOrDigit()
            val cutsWordEnd = component.endUtf16 < sentence.length &&
                sentence[component.endUtf16].isLetterOrDigit()
            if (span.isEmpty() ||
                span.first().isWhitespace() ||
                span.last().isWhitespace() ||
                span.none { it.isLetterOrDigit() } ||
                cutsWordStart ||
                cutsWordEnd
            ) {
                throw LlmParseException(
                    LlmError.SchemaViolation(
                        "component span is not lexically word-aligned",
                        diagnostic("grammar_component_not_word_aligned"),
                    )
                )
            }
        }
        components.zipWithNext().forEach { (a, b) ->
            if (b.startUtf16 < a.startUtf16) {
                throw LlmParseException(
                    LlmError.SchemaViolation(
                        "grammar components are not sorted by span",
                        diagnostic("grammar_components_unsorted"),
                    )
                )
            }
            if (b.startUtf16 < a.endUtf16) {
                throw LlmParseException(
                    LlmError.SchemaViolation(
                        "grammar components overlap",
                        diagnostic("grammar_components_overlap"),
                    )
                )
            }
        }
        return VisualGrammarResponse(version, sentence, components, uncertainty(obj))
    }

    fun generatedText(content: String, requestedLevel: CefrLevel, maxTextLength: Int = 20_000): GeneratedLearningText {
        val obj = objectFrom(content)
        val title = requiredString(obj, "title", 120)
        val text = requiredString(obj, "text", maxTextLength)
        val levelName = requiredString(obj, "level", 10)
        val level = CefrLevel.entries.firstOrNull { it.name == levelName }
            ?: throw LlmParseException(LlmError.SchemaViolation("unsupported level"))
        if (level != requestedLevel) throw LlmParseException(LlmError.SchemaViolation("level does not match the request"))
        val used = requiredStringList(obj, "usedTargetWords", maxItems = 30, maxLength = 80)
        rejectUnsafeMarkup(title, "title")
        rejectUnsafeMarkup(text, "text")
        return GeneratedLearningText(title, text, level, used, uncertainty(obj))
    }

    fun translation(content: String): TranslateSentenceResponse {
        val translation = content.trim()
        if (translation.isEmpty()) throw LlmParseException(LlmError.EmptyResponse("translation is blank"))
        if (translation.length > 4_000) {
            throw LlmParseException(LlmError.SchemaViolation("translation is too long"))
        }
        if (translation.startsWith("{") || translation.startsWith("[")) {
            throw LlmParseException(LlmError.SchemaViolation("translation must be plain text, not JSON"))
        }
        rejectUnsafeMarkup(translation, "translation")
        return TranslateSentenceResponse(translation)
    }

    private fun objectFrom(content: String): JsonObject {
        if (content.length > MAX_STRUCTURED_CHARS) {
            throw LlmParseException(LlmError.ResponseTooLarge(MAX_STRUCTURED_CHARS))
        }
        val trimmed = content.trim()
        val body = if (trimmed.startsWith("```")) {
            val firstLineEnd = trimmed.indexOf('\n')
            if (firstLineEnd < 0) throw LlmParseException(LlmError.MalformedResponse("unterminated code fence"))
            val opening = trimmed.substring(0, firstLineEnd).trim()
            if (!opening.equals("```", ignoreCase = true) && !opening.equals("```json", ignoreCase = true)) {
                throw LlmParseException(LlmError.MalformedResponse("invalid code fence opener"))
            }
            val closing = Regex("(?m)^```\\s*$").find(trimmed, firstLineEnd + 1)
                ?: throw LlmParseException(LlmError.MalformedResponse("unterminated code fence"))
            if (trimmed.substring(closing.range.last + 1).isNotBlank()) {
                throw LlmParseException(LlmError.MalformedResponse("text after closing code fence"))
            }
            trimmed.substring(firstLineEnd + 1, closing.range.first).trim()
        } else {
            trimmed
        }
        if (!body.startsWith("{") || !body.endsWith("}")) {
            throw LlmParseException(LlmError.MalformedResponse("response must be exactly one JSON object"))
        }
        if (matchingEnd(body, 0) != body.length - 1) {
            throw LlmParseException(LlmError.MalformedResponse("response contains trailing text outside JSON"))
        }
        return try {
            json.parseToJsonElement(body) as? JsonObject
                ?: throw LlmParseException(LlmError.MalformedResponse("top-level JSON is not an object"))
        } catch (error: LlmParseException) {
            throw error
        } catch (_: Exception) {
            throw LlmParseException(LlmError.MalformedResponse("response is not valid JSON"))
        }
    }

    private fun matchingEnd(text: String, start: Int): Int {
        var depth = 0
        var inString = false
        var escaped = false
        for (index in start until text.length) {
            val char = text[index]
            if (inString) {
                when {
                    escaped -> escaped = false
                    char == '\\' -> escaped = true
                    char == '"' -> inString = false
                }
                continue
            }
            when (char) {
                '"' -> inString = true
                '{' -> depth += 1
                '}' -> {
                    depth -= 1
                    if (depth == 0) return index
                    if (depth < 0) return -1
                }
            }
        }
        return -1
    }

    private fun parseUsage(obj: JsonObject?): LlmUsage {
        if (obj == null) return LlmUsage()
        return LlmUsage(
            inputTokens = optionalInt(obj, "prompt_tokens"),
            outputTokens = optionalInt(obj, "completion_tokens"),
            totalTokens = optionalInt(obj, "total_tokens"),
            costUsd = optionalDouble(obj, "cost"),
        )
    }

    private fun requiredString(obj: JsonObject, name: String, max: Int): String {
        val value = string(obj, name, max, required = true)
            ?: throw LlmParseException(LlmError.SchemaViolation("$name is required"))
        if (value.isBlank()) throw LlmParseException(LlmError.SchemaViolation("$name is blank"))
        return value
    }

    private fun optionalString(obj: JsonObject, name: String, max: Int): String? =
        string(obj, name, max, required = false)?.trim()?.takeIf { it.isNotEmpty() }

    private fun string(obj: JsonObject, name: String, max: Int, required: Boolean): String? {
        val element = obj[name]
        if (element == null) {
            if (required) throw LlmParseException(LlmError.SchemaViolation("$name is required"))
            return null
        }
        val primitive = element as? JsonPrimitive
        if (primitive == null || !primitive.isString) {
            throw LlmParseException(LlmError.SchemaViolation("$name must be a string"))
        }
        val value = primitive.content
        if (value.length > max) throw LlmParseException(LlmError.SchemaViolation("$name is too long"))
        return value
    }

    private fun stringList(
        obj: JsonObject,
        name: String,
        maxItems: Int,
        maxLength: Int,
        required: Boolean = false,
    ): List<String> {
        val element = obj[name]
        if (element == null) {
            if (required) throw LlmParseException(LlmError.SchemaViolation("$name is required"))
            return emptyList()
        }
        val array = element as? JsonArray
            ?: throw LlmParseException(LlmError.SchemaViolation("$name must be an array"))
        if (array.size > maxItems) throw LlmParseException(LlmError.SchemaViolation("$name has too many items"))
        return array.mapIndexed { index, item ->
            val primitive = item as? JsonPrimitive
            if (primitive == null || !primitive.isString) {
                throw LlmParseException(LlmError.SchemaViolation("$name[$index] is not a string"))
            }
            val value = primitive.content
            if (value.length > maxLength) {
                throw LlmParseException(LlmError.SchemaViolation("$name[$index] is too long"))
            }
            value
        }
    }

    private fun requiredStringList(obj: JsonObject, name: String, maxItems: Int, maxLength: Int): List<String> =
        stringList(obj, name, maxItems, maxLength, required = true)

    private fun optionalInt(obj: JsonObject, name: String): Int? {
        val element = obj[name] ?: return null
        val primitive = element as? JsonPrimitive
        if (primitive == null || primitive.isString ||
            primitive.content.length > MAX_NUMERIC_TOKEN_CHARS ||
            !JSON_INTEGER.matches(primitive.content)
        ) {
            throw LlmParseException(LlmError.SchemaViolation("$name must be a JSON integer"))
        }
        val value = primitive.intOrNull
            ?: throw LlmParseException(LlmError.SchemaViolation("$name must be a JSON integer"))
        if (value < 0) throw LlmParseException(LlmError.SchemaViolation("$name must be non-negative"))
        return value
    }

    private fun optionalDouble(obj: JsonObject, name: String): Double? {
        val element = obj[name] ?: return null
        val primitive = element as? JsonPrimitive
        val token = primitive?.content
        if (primitive == null || primitive.isString || token == null ||
            token.length > MAX_NUMERIC_TOKEN_CHARS || !JSON_NUMBER.matches(token)
        ) {
            throw LlmParseException(LlmError.SchemaViolation("$name must be a JSON number"))
        }
        // Reject a negative non-zero value before Double rounding can turn -1e-400 into -0.0.
        if (token.startsWith("-") && token.drop(1).takeWhile { it != 'e' && it != 'E' }.any { it in '1'..'9' }) {
            throw LlmParseException(LlmError.SchemaViolation("$name must be non-negative"))
        }
        val value = primitive.doubleOrNull
            ?: throw LlmParseException(LlmError.SchemaViolation("$name must be a JSON number"))
        if (!value.isFinite() || value < 0) {
            throw LlmParseException(LlmError.SchemaViolation("$name must be a finite non-negative number"))
        }
        return value
    }

    private fun requiredInt(obj: JsonObject, name: String, field: String): Int {
        val primitive = obj[name] as? JsonPrimitive
            ?: throw LlmParseException(LlmError.SchemaViolation("$field is required"))
        if (primitive.isString || !JSON_INTEGER.matches(primitive.content)) {
            throw LlmParseException(LlmError.SchemaViolation("$field must be a JSON integer"))
        }
        return primitive.intOrNull
            ?: throw LlmParseException(LlmError.SchemaViolation("$field must be a JSON integer"))
    }

    private fun uncertainty(obj: JsonObject): LlmUncertainty {
        val element = obj["uncertainty"] ?: return LlmUncertainty.UNKNOWN
        val primitive = element as? JsonPrimitive
        if (primitive == null || !primitive.isString) {
            throw LlmParseException(LlmError.SchemaViolation("uncertainty must be a string"))
        }
        val value = primitive.content.trim().uppercase()
        return LlmUncertainty.entries.firstOrNull { it.name == value }
            ?: throw LlmParseException(LlmError.SchemaViolation("uncertainty has an unsupported value"))
    }

    private fun rejectUnsafeMarkup(value: String, field: String) {
        val lower = value.lowercase()
        if ("<script" in lower || "<html" in lower || "<iframe" in lower || "javascript:" in lower ||
            Regex("</?[A-Za-z][^>]*>").containsMatchIn(value)
        ) {
            throw LlmParseException(LlmError.SchemaViolation("$field contains active markup"))
        }
        if (value.any { it.code < 0x20 && it != '\n' && it != '\r' && it != '\t' }) {
            throw LlmParseException(LlmError.SchemaViolation("$field contains control characters"))
        }
    }
}
