package net.awkay.spanishreader.linguistic

import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import net.awkay.spanishreader.integration.core.language.DelimitedExpressionIndex
import net.awkay.spanishreader.integration.core.language.DiagnosticAnalysis
import net.awkay.spanishreader.integration.core.language.DelimitedFormIndex
import net.awkay.spanishreader.integration.core.language.DelimitedLanguagePack
import net.awkay.spanishreader.integration.core.language.ExpressionIndex
import net.awkay.spanishreader.integration.core.language.FormIndex
import net.awkay.spanishreader.integration.core.language.FormLink
import net.awkay.spanishreader.integration.core.language.LanguageCore
import net.awkay.spanishreader.integration.core.language.LanguagePack
import net.awkay.spanishreader.integration.core.language.LexicalMeaning
import net.awkay.spanishreader.integration.core.language.LocalLanguageCore
import net.awkay.spanishreader.integration.core.language.WordAnalysis
import net.awkay.spanishreader.integration.core.language.WordTarget
import net.awkay.spanishreader.integration.core.model.SpanishNormalizer

/**
 * Batch runner for the same production Language Core used by the Android app.
 *
 * It intentionally does not contain gold labels and does not implement a second
 * selector. It loads DelimitedLanguagePack/ExpressionIndex/FormIndex and calls
 * LocalLanguageCore.analyze(WordTarget).
 */
data class EvalCase(
    val caseId: String,
    val dataset: String,
    val sentence: String,
    val target: String,
    val startUtf16: Int,
    val endUtf16: Int,
    val blockId: String,
    val normalizedTarget: String,
)

object InputReader {
    fun parse(lines: Sequence<String>): List<EvalCase> {
        val result = mutableListOf<EvalCase>()
        val ids = mutableSetOf<String>()
        lines.forEachIndexed { index, raw ->
            val line = raw.trim()
            if (line.isEmpty()) return@forEachIndexed
            val lineNumber = index + 1
            val objectValue = try {
                Json.parseToJsonElement(line).jsonObject
            } catch (error: Exception) {
                throw IllegalArgumentException("line $lineNumber: invalid JSON: ${error.message}")
            }
            val forbidden = objectValue.keys.filter { key ->
                key in GOLD_FIELDS || key.startsWith("expected_") ||
                    key.startsWith("acceptable_") || key.startsWith("gold_")
            }
            require(forbidden.isEmpty()) {
                "line $lineNumber: gold fields are not allowed in runner input: $forbidden"
            }
            val caseId = objectValue.requiredString("case_id", lineNumber)
            if (!ids.add(caseId)) {
                throw IllegalArgumentException("line $lineNumber: duplicate case_id '$caseId'")
            }
            val sentence = objectValue.requiredString("sentence", lineNumber)
            val target = objectValue.requiredString("target", lineNumber)
            val start = objectValue.requiredInt("token_start_utf16", lineNumber)
            val end = objectValue.requiredInt("token_end_utf16", lineNumber)
            val dataset = objectValue.optionalString("dataset") ?: "unspecified"
            val blockId = objectValue.optionalString("block_id") ?: "batch"
            require(sentence.isNotEmpty()) { "line $lineNumber: sentence is empty" }
            require(target.isNotEmpty()) { "line $lineNumber: target is empty" }
            require(SpanishNormalizer.isWellFormedUtf16(sentence)) {
                "line $lineNumber: sentence is not well-formed UTF-16"
            }
            require(start in 0..sentence.length && end in start..sentence.length) {
                "line $lineNumber: offsets $start..$end outside sentence length ${sentence.length}"
            }
            require(end > start) { "line $lineNumber: empty target span" }
            require(isCodePointBoundary(sentence, start) && isCodePointBoundary(sentence, end)) {
                "line $lineNumber: target span splits a surrogate pair"
            }
            require(sentence.substring(start, end) == target) {
                "line $lineNumber: target '$target' does not match sentence slice '${sentence.substring(start, end)}'"
            }
            result += EvalCase(
                caseId = caseId,
                dataset = dataset,
                sentence = sentence,
                target = target,
                startUtf16 = start,
                endUtf16 = end,
                blockId = blockId,
                normalizedTarget = SpanishNormalizer.normalize(target),
            )
        }
        require(result.isNotEmpty()) { "input contains no cases" }
        return result
    }

    private fun JsonObject.requiredString(name: String, line: Int): String {
        val value = this[name]?.jsonPrimitive?.contentOrNull
            ?: throw IllegalArgumentException("line $line: missing string '$name'")
        return value
    }

    private fun JsonObject.optionalString(name: String): String? =
        this[name]?.jsonPrimitive?.contentOrNull

    private fun JsonObject.requiredInt(name: String, line: Int): Int {
        val value = this[name]?.jsonPrimitive?.int
            ?: throw IllegalArgumentException("line $line: missing integer '$name'")
        return value
    }

    private fun isCodePointBoundary(value: String, index: Int): Boolean {
        if (index <= 0 || index >= value.length) return true
        return !(value[index - 1].isHighSurrogate() && value[index].isLowSurrogate())
    }

    private val GOLD_FIELDS = setOf(
        "expected_lemma", "expected_pos", "expected_context_en", "expected_lemma_en",
        "acceptable_en", "expected_outcome", "english_review_status",
    )
}

data class ResourceInfo(
    val name: String,
    val bytes: Long,
    val sha256: String,
)

private data class Args(
    val pack: Path,
    val expressions: Path,
    val forms: Path,
    val input: Path,
    val output: Path,
    val manifest: Path,
    val packVersion: String,
    val engineCommit: String?,
)

fun main(args: Array<String>) {
    val code = run(args, System.out, System.err)
    if (code != 0) kotlin.system.exitProcess(code)
}

/**
 * Testable entry point. Returns 0 on success, 2 on invalid input/resources.
 */
fun run(args: Array<String>, out: PrintStream, err: PrintStream): Int {
    return try {
        if (args.isEmpty() || args.contains("--help")) {
            out.println(usage())
            return 0
        }
        val parsed = parseArgs(args)
        requireReadable("pack", parsed.pack)
        requireReadable("expressions", parsed.expressions)
        requireReadable("forms", parsed.forms)
        requireReadable("input", parsed.input)
        validateResource(
            parsed.pack,
            listOf("form", "lemma", "pos", "translation", "source_id", "source_version", "license_id"),
            listOf("form", "lemma", "pos", "translation", "source_id", "source_version", "license_id"),
        )
        validateResource(
            parsed.expressions,
            listOf("expression", "meaning", "source_id", "source_version", "license_id"),
            listOf("expression", "meaning", "source_id", "source_version", "license_id"),
        )
        validateResource(
            parsed.forms,
            listOf("form", "lemma", "upos", "pos", "match", "source_key"),
            listOf("form", "lemma", "upos", "pos", "source_key"),
        )

        val cases = Files.newBufferedReader(parsed.input).useLines(InputReader::parse)
        val pack = Files.newBufferedReader(parsed.pack).useLines { lines ->
            DelimitedLanguagePack(parsed.packVersion, lines)
        }
        val expressions = Files.newBufferedReader(parsed.expressions).useLines { lines ->
            DelimitedExpressionIndex(lines)
        }
        val formIndex = Files.newBufferedReader(parsed.forms).useLines { lines ->
            DelimitedFormIndex(lines)
        }
        val core = LocalLanguageCore(pack, expressions = expressions, formIndex = formIndex)
        val resources = listOf(
            resource("pack", parsed.pack),
            resource("expressions", parsed.expressions),
            resource("forms", parsed.forms),
            resource("input", parsed.input),
        )
        val outputParent = parsed.output.toAbsolutePath().parent
            ?: throw IllegalArgumentException("output has no parent: ${parsed.output}")
        Files.createDirectories(outputParent)
        parsed.manifest.toAbsolutePath().parent?.let { Files.createDirectories(it) }
        writeAtomically(
            parsed.manifest,
            manifestJson(cases, resources, core.version, parsed.engineCommit).toString(),
        )
        var resolved = 0
        var ambiguous = 0
        var missing = 0
        var errors = 0
        val outputTemp = Files.createTempFile(outputParent, parsed.output.fileName.toString() + ".", ".tmp")
        try {
            runBlocking {
                Files.newBufferedWriter(outputTemp).use { writer ->
                    for (case in cases) {
                        val target = WordTarget(
                            surfaceForm = case.target,
                            normalizedForm = case.normalizedTarget,
                            blockId = case.blockId,
                            tokenStartUtf16 = case.startUtf16,
                            tokenEndUtf16 = case.endUtf16,
                            sentence = case.sentence,
                        )
                        val started = System.nanoTime()
                        val traced = core.analyzeWithTrace(target)
                        val analysis = traced.result
                        val elapsedMs = (System.nanoTime() - started) / 1_000_000
                        when (analysis) {
                            is WordAnalysis.Resolved -> resolved++
                            is WordAnalysis.Ambiguous -> ambiguous++
                            is WordAnalysis.Missing -> missing++
                            is WordAnalysis.Error -> errors++
                        }
                        writer.write(
                            caseJson(
                                case = case,
                                analysis = analysis,
                                trace = traced,
                                resources = resources,
                                engineVersion = core.version,
                                engineCommit = parsed.engineCommit,
                                analysisMs = elapsedMs,
                            ).toString(),
                        )
                        writer.newLine()
                    }
                }
            }
            moveAtomically(outputTemp, parsed.output)
        } finally {
            Files.deleteIfExists(outputTemp)
        }
        err.println(
            "linguistic-harness cases=${cases.size} resolved=$resolved ambiguous=$ambiguous " +
                "missing=$missing errors=$errors output=${parsed.output} manifest=${parsed.manifest}",
        )
        0
    } catch (error: IllegalArgumentException) {
        err.println("linguistic-harness error: ${error.message}")
        2
    } catch (error: Exception) {
        err.println("linguistic-harness failure: ${error::class.simpleName}: ${error.message}")
        2
    }
}

private fun writeAtomically(path: Path, content: String) {
    val parent = path.toAbsolutePath().parent
        ?: throw IllegalArgumentException("path has no parent: $path")
    Files.createDirectories(parent)
    val temp = Files.createTempFile(parent, path.fileName.toString() + ".", ".tmp")
    try {
        Files.writeString(temp, content)
        moveAtomically(temp, path)
    } finally {
        Files.deleteIfExists(temp)
    }
}

private fun moveAtomically(source: Path, target: Path) {
    try {
        Files.move(source, target, java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
        Files.move(source, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }
}

private fun manifestJson(
    cases: List<EvalCase>,
    resources: List<ResourceInfo>,
    engineVersion: String,
    engineCommit: String?,
): JsonObject = buildJsonObject {
    put("format_version", "linguistic-harness-manifest-1")
    putJsonObject("input") {
        val input = resources.single { it.name == "input" }
        put("bytes", input.bytes)
        put("sha256", input.sha256)
        putJsonArray("cases") {
            cases.forEach { case ->
                add(buildJsonObject {
                    put("case_id", case.caseId)
                    put("dataset", case.dataset)
                    put("target", case.target)
                    put("token_start_utf16", case.startUtf16)
                    put("token_end_utf16", case.endUtf16)
                    put("sentence_sha256", sha256(case.sentence))
                    put("block_id", case.blockId)
                })
            }
        }
    }
    putJsonObject("engine") {
        put("version", engineVersion)
        put("commit", engineCommit ?: "unavailable")
        put("commit_source", if (engineCommit == null) "unavailable" else "caller_supplied")
        put("commit_verified", false)
    }
    putJsonObject("resources") {
        resources.forEach { resource ->
            putJsonObject(resource.name) {
                put("bytes", resource.bytes)
                put("sha256", resource.sha256)
            }
        }
    }
}

private fun parseArgs(args: Array<String>): Args {
    val values = mutableMapOf<String, String>()
    var index = 0
    while (index < args.size) {
        val key = args[index]
        if (!key.startsWith("--")) throw IllegalArgumentException("unexpected argument '$key'")
        val value = args.getOrNull(index + 1)
            ?: throw IllegalArgumentException("missing value for $key")
        values[key] = value
        index += 2
    }
    fun required(name: String): String =
        values[name] ?: throw IllegalArgumentException("missing required argument $name")
    val input = Path.of(required("--input"))
    val output = Path.of(required("--output"))
    return Args(
        pack = Path.of(required("--pack")),
        expressions = Path.of(required("--expressions")),
        forms = Path.of(required("--forms")),
        input = input,
        output = output,
        manifest = Path.of(required("--manifest")),
        packVersion = values["--pack-version"] ?: "poc02-en-v0",
        engineCommit = values["--engine-commit"],
    )
}

private fun requireReadable(name: String, path: Path) {
    require(Files.isRegularFile(path)) { "$name is missing: $path" }
    require(Files.size(path) > 0) { "$name is empty: $path" }
}

private fun validateResource(path: Path, requiredColumns: List<String>, requiredFields: List<String>) {
    val lines = Files.readAllLines(path)
    val header = lines.firstOrNull()?.split('\t') ?: emptyList()
    val missing = requiredColumns.filter { it !in header }
    require(missing.isEmpty()) { "missing columns $missing in $path" }
    val index = header.withIndex().associate { (i, name) -> name to i }
    var dataRows = 0
    var validRows = 0
    for (line in lines.drop(1)) {
        if (line.isBlank()) continue
        dataRows++
        val fields = line.split('\t')
        if (requiredFields.all { name ->
                val at = index[name] ?: return@all false
                fields.getOrNull(at)?.isNotBlank() == true
            }
        ) {
            validRows++
        }
    }
    require(dataRows > 0) { "no data rows in $path" }
    require(validRows > 0) { "no usable data rows in $path" }
}

private fun resource(name: String, path: Path): ResourceInfo =
    ResourceInfo(name, Files.size(path), sha256(path))

private fun sha256(path: Path): String {
    val digest = MessageDigest.getInstance("SHA-256")
    Files.newInputStream(path).use { stream ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

private fun sha256(value: String): String =
    MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

private fun caseJson(
    case: EvalCase,
    analysis: WordAnalysis,
    trace: DiagnosticAnalysis,
    resources: List<ResourceInfo>,
    engineVersion: String,
    engineCommit: String?,
    analysisMs: Long,
): JsonObject {
    val selected = (analysis as? WordAnalysis.Resolved)?.meaning
    val alternatives = when (analysis) {
        is WordAnalysis.Resolved -> analysis.alternatives
        is WordAnalysis.Ambiguous -> analysis.alternatives
        else -> emptyList()
    }
    val result = when (analysis) {
        is WordAnalysis.Resolved -> "RESOLVED"
        is WordAnalysis.Ambiguous -> "AMBIGUOUS"
        is WordAnalysis.Missing -> "MISSING"
        is WordAnalysis.Error -> "ERROR"
    }
    return buildJsonObject {
        put("case_id", case.caseId)
        put("dataset", case.dataset)
        putJsonObject("target") {
            put("surface_form", case.target)
            put("normalized_form", case.normalizedTarget)
            put("dataset", case.dataset)
            put("block_id", case.blockId)
            put("token_start_utf16", case.startUtf16)
            put("token_end_utf16", case.endUtf16)
        }
        put("result", result)
        putJsonObject("engine") {
            put("version", engineVersion)
            put("commit", engineCommit ?: "unavailable")
            put("commit_source", if (engineCommit == null) "unavailable" else "caller_supplied")
            put("commit_verified", false)
        }
        putJsonObject("resources") {
            resources.forEach { resource ->
                putJsonObject(resource.name) {
                    put("bytes", resource.bytes)
                    put("sha256", resource.sha256)
                }
            }
        }
        put("selected", selected?.let(::meaningJson) ?: JsonNull)
        put("alternatives", JsonArray(alternatives.map(::meaningJson)))
        put("candidate_count", (if (selected == null) 0 else 1) + alternatives.size)
        put("analysis_ms", analysisMs)
        putJsonObject("diagnostics") {
            put("retrieval_path", trace.retrievalPath.name.lowercase())
            put("trace_status", trace.traceStatus.name.lowercase())
            put("selected_meaning_id", trace.selectedMeaningId?.let(::JsonPrimitive) ?: JsonNull)
            putJsonArray("retrieved_candidates") {
                trace.retrievedCandidates.forEach { candidate ->
                    add(buildJsonObject {
                        put("meaning_id", candidate.meaningId)
                        put("form", candidate.form)
                        put("lemma", candidate.lemma)
                        put("pos", candidate.pos)
                        put("upos", candidate.upos?.let(::JsonPrimitive) ?: JsonNull)
                        put("gloss", candidate.gloss?.let(::JsonPrimitive) ?: JsonNull)
                        put("source_id", candidate.sourceId)
                        put("source_version", candidate.sourceVersion)
                        put("license_id", candidate.licenseId)
                        put("lexeme_uid", candidate.lexemeUid?.let(::JsonPrimitive) ?: JsonNull)
                        put("sense_index", candidate.senseIndex?.let(::JsonPrimitive) ?: JsonNull)
                        put("stage", candidate.stage.name.lowercase())
                    })
                }
            }
            put("ranking_input_ids", JsonArray(trace.rankingInputIds.map(::JsonPrimitive)))
            put("ranking_evidence", JsonArray(
                when (analysis) {
                    is WordAnalysis.Resolved -> analysis.evidence
                    is WordAnalysis.Ambiguous -> listOfNotNull(analysis.reason)
                    else -> emptyList()
                }.map(::JsonPrimitive),
            ))
            put("missing_reason", (analysis as? WordAnalysis.Missing)?.reason?.name?.let(::JsonPrimitive) ?: JsonNull)
            put("error_message", (analysis as? WordAnalysis.Error)?.message?.let(::JsonPrimitive) ?: JsonNull)
            put("error_retryable", (analysis as? WordAnalysis.Error)?.retryable?.let(::JsonPrimitive) ?: JsonNull)
            put(
                "unavailable",
                JsonArray(
                    listOf("confidence", "morphology_features", "internal_selector_score")
                        .map(::JsonPrimitive),
                ),
            )
        }
    }
}

private fun meaningJson(meaning: LexicalMeaning): JsonObject = buildJsonObject {
    put("meaning_id", meaning.meaningId)
    put("form", meaning.form)
    put("lemma", meaning.lemma)
    put("pos", meaning.pos)
    put("upos", meaning.upos?.let(::JsonPrimitive) ?: JsonNull)
    put("gloss", meaning.translation?.let(::JsonPrimitive) ?: JsonNull)
    put("contextual_gloss", meaning.contextualTranslation?.let(::JsonPrimitive) ?: JsonNull)
    put("sense_label", meaning.senseLabel?.let(::JsonPrimitive) ?: JsonNull)
    put("grammar_label", meaning.grammarLabel?.let(::JsonPrimitive) ?: JsonNull)
    put("region", meaning.region?.let(::JsonPrimitive) ?: JsonNull)
    put("register", meaning.register?.let(::JsonPrimitive) ?: JsonNull)
    put("source_id", meaning.sourceId)
    put("source_version", meaning.sourceVersion)
    put("license_id", meaning.licenseId)
    put("sense_index", meaning.senseIndex?.let(::JsonPrimitive) ?: JsonNull)
    put("lexeme_uid", meaning.lexemeUid?.let(::JsonPrimitive) ?: JsonNull)
    put("tags", JsonArray(meaning.tags.sorted().map(::JsonPrimitive)))
}

private fun usage(): String = """
    Usage:
      linguistic-harness \
        --pack PATH --expressions PATH --forms PATH \
        --input INPUT.jsonl --output OUTPUT.jsonl --manifest MANIFEST.json \
        [--pack-version VERSION] [--engine-commit SHA]

    All three language resources and the input are required. Missing, empty or
    malformed resources fail the run; there is no fixture fallback.
""".trimIndent()
