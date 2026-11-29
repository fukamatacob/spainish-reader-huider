package net.awkay.spanishreader.linguistic

import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import net.awkay.spanishreader.integration.core.model.SpanishNormalizer

private data class ManifestCase(
    val id: String,
    val dataset: String,
    val target: String,
    val startUtf16: Int,
    val endUtf16: Int,
    val sentenceSha256: String?,
    val blockId: String,
)

private data class Manifest(
    val inputSha256: String,
    val engineVersion: String,
    val engineCommit: String,
    val engineCommitVerified: Boolean,
    val resources: Map<String, ResourceFingerprint>,
    val cases: Map<String, ManifestCase>,
)

private data class ResourceFingerprint(val bytes: Long, val sha256: String)

private data class EvidenceArtifact(
    val uri: String,
    val sha256: String,
    val reviewed: Boolean,
    val reviewers: List<String>,
)

private data class AdjudicationArtifact(
    val reviewer: String,
    val uri: String,
    val sha256: String,
)

private data class GoldManifest(
    val status: String,
    val reviewed: Boolean,
    val goldSha256: String,
    val caseCount: Int,
    val reviewers: List<String>,
    val senseMapping: EvidenceArtifact?,
    val disagreements: Boolean,
    val adjudication: AdjudicationArtifact?,
)

private data class GoldRow(
    val id: String,
    val category: String,
    val expectedLemma: String,
    val expectedPos: String,
    val expectedOutcome: String,
    val dataset: String?,
    val target: String?,
    val startUtf16: Int?,
    val endUtf16: Int?,
    val sentenceSha256: String?,
    val goldStatus: String,
    val goldSenseId: String?,
    val goldSenseSourceId: String?,
    val goldSenseSourceVersion: String?,
    val goldSenseLexemeUid: String?,
    val goldSenseIndex: Int?,
    val goldSenseLemma: String?,
    val goldSensePos: String?,
    val goldContextSense: List<String>,
    val goldDisplayGloss: List<String>,
    val goldLemmaGloss: List<String>,
    val goldFormTranslation: List<String>,
    val goldExpression: String?,
    val legacyContextEn: List<String>,
    val legacyAcceptableEn: List<String>,
    val hasExplicitSemanticGold: Boolean,
)

private fun GoldRow.hasGoldSense(): Boolean =
    goldSenseId != null || goldSenseSourceId != null && goldSenseLexemeUid != null &&
        goldSenseIndex != null

private fun GoldRow.goldSenseDescription(): String =
    goldSenseId ?: listOfNotNull(
        goldSenseSourceId,
        goldSenseSourceVersion,
        goldSenseLexemeUid,
        goldSenseIndex?.toString(),
        goldSenseLemma,
        goldSensePos,
    ).joinToString("|")

private data class Counters(
    var total: Int = 0,
    var expectedResolvable: Int = 0,
    var surfaceCards: Int = 0,
    var surfaceCandidateCovered: Int = 0,
    var surfaceCandidateDenominator: Int = 0,
    var lemmaCandidateCorrect: Int = 0,
    var lemmaCandidateDenominator: Int = 0,
    var lemmaPosCandidateCorrect: Int = 0,
    var lemmaPosCandidateDenominator: Int = 0,
    var goldSenseCandidateCorrect: Int = 0,
    var goldSenseCandidateDenominator: Int = 0,
    var lemmaRankingCorrect: Int = 0,
    var lemmaRankingDenominator: Int = 0,
    var lemmaPosRankingCorrect: Int = 0,
    var lemmaPosRankingDenominator: Int = 0,
    var goldSenseRankingCorrect: Int = 0,
    var goldSenseRankingDenominator: Int = 0,
    var resolved: Int = 0,
    var ambiguous: Int = 0,
    var missing: Int = 0,
    var errors: Int = 0,
    var posConditionalCorrect: Int = 0,
    var posConditionalDenominator: Int = 0,
    var posEndCorrect: Int = 0,
    var posEndDenominator: Int = 0,
    var lemmaConditionalCorrect: Int = 0,
    var lemmaConditionalDenominator: Int = 0,
    var lemmaEndCorrect: Int = 0,
    var lemmaEndDenominator: Int = 0,
    var displayCorrect: Int = 0,
    var displayDenominator: Int = 0,
    var resolvedDisplayWrong: Int = 0,
    var selectedSenseCorrect: Int = 0,
    var selectedSenseWrong: Int = 0,
    var selectedSenseNoSelection: Int = 0,
    var selectedSenseUnmappable: Int = 0,
    var selectedSenseDenominator: Int = 0,
    var resolvedApprovedDisplayWrong: Int = 0,
    var resolvedApprovedDisplayDenominator: Int = 0,
    var strictCorrect: Int = 0,
    var strictDenominator: Int = 0,
    var legacyContextMatch: Int = 0,
    var legacyContextDenominator: Int = 0,
    var expressionCases: Int = 0,
    var goldStatusCounts: MutableMap<String, Int> = linkedMapOf(),
)

private val EXPRESSION_CATEGORIES = setOf("expression", "mwe", "multiword")
private val APPROVED_GOLD_STATUSES = setOf("reviewed", "approved", "adjudicated", "verified")

fun main(args: Array<String>) {
    val code = runScore(args, System.out, System.err)
    if (code != 0) kotlin.system.exitProcess(code)
}

fun runScore(args: Array<String>, out: PrintStream, err: PrintStream): Int {
    return try {
        if (args.isEmpty() || args.contains("--help")) {
            out.println(
                "Usage: linguistic-score --predictions PATH --gold PATH " +
                    "--gold-manifest PATH --manifest PATH --mode development|independent " +
                    "[--sense-mapping PATH] [--adjudication PATH] --output PATH",
            )
            return 0
        }
        val values = mutableMapOf<String, String>()
        var index = 0
        while (index < args.size) {
            val key = args[index]
            if (!key.startsWith("--")) throw IllegalArgumentException("unexpected '$key'")
            val value = args.getOrNull(index + 1)
                ?: throw IllegalArgumentException("missing value for $key")
            values[key] = value
            index += 2
        }
        fun required(name: String): String =
            values[name] ?: throw IllegalArgumentException("missing $name")
        val predictionsPath = Path.of(required("--predictions"))
        val goldPath = Path.of(required("--gold"))
        val goldManifestPath = Path.of(required("--gold-manifest"))
        val manifestPath = Path.of(required("--manifest"))
        val senseMappingPath = values["--sense-mapping"]?.let(Path::of)
        val adjudicationPath = values["--adjudication"]?.let(Path::of)
        val mode = values["--mode"] ?: "development"
        require(mode == "development" || mode == "independent") {
            "--mode must be development or independent"
        }
        val output = Path.of(required("--output"))
        require(Files.isRegularFile(predictionsPath)) { "predictions missing: $predictionsPath" }
        require(Files.isRegularFile(goldPath)) { "gold missing: $goldPath" }
        require(Files.isRegularFile(goldManifestPath)) { "gold manifest missing: $goldManifestPath" }
        require(Files.isRegularFile(manifestPath)) { "manifest missing: $manifestPath" }

        val manifest = readManifest(manifestPath)
        val goldManifest = readGoldManifest(goldManifestPath)
        require(sha256File(goldPath) == goldManifest.goldSha256) {
            "gold file sha256 does not match gold manifest"
        }
        if (mode == "independent") {
            require(goldManifest.status == "verified" && goldManifest.reviewed) {
                "independent benchmark requires verified/reviewed gold"
            }
            val distinctReviewers = goldManifest.reviewers
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
            require(distinctReviewers.size >= 2) {
                "independent benchmark requires two distinct reviewers"
            }
        } else {
            require(goldManifest.status == "diagnostic_only") {
                "development mode requires diagnostic_only gold"
            }
        }
        val gold = readGold(goldPath)
        require(goldManifest.caseCount == gold.size) { "gold manifest case_count mismatch" }
        if (mode == "independent") {
            val unreviewed = gold.filter { it.goldStatus.lowercase() !in APPROVED_GOLD_STATUSES }
            require(unreviewed.isEmpty()) {
                "independent benchmark requires reviewed gold rows; " +
                    "unreviewed=${unreviewed.take(5).map { it.id }}"
            }
        }
        val predictions = readPredictions(predictionsPath, manifest)
        requireSetsMatch(gold, manifest, predictions)
        if (mode == "independent") {
            validateGoldIdentity(gold, manifest)
            validateIndependentEvidence(gold, goldManifest, senseMappingPath, adjudicationPath)
        }
        val approvedGold = mode == "independent" && goldManifest.status == "verified" &&
            goldManifest.reviewed

        val overall = Counters()
        val byCategory = linkedMapOf<String, Counters>()
        for (goldRow in gold) {
            val counters = byCategory.getOrPut(goldRow.category) { Counters() }
            val prediction = predictions[goldRow.id]!!
            scoreOne(goldRow, prediction, overall, approvedGold)
            scoreOne(goldRow, prediction, counters, approvedGold)
        }
        val explicitGold = gold.any { it.hasExplicitSemanticGold }
        val outputJson = buildJsonObject {
            put("schema_version", "linguistic-score-v5")
            put("benchmark_mode", mode)
            put("diagnostic_only", mode != "independent")
            put("gold_contract", if (explicitGold) "explicit-semantic-v1" else "legacy-corpus-en-v1")
            putJsonObject("gold_manifest") {
                put("status", goldManifest.status)
                put("reviewed", goldManifest.reviewed)
                put("sha256", goldManifest.goldSha256)
                put("case_count", goldManifest.caseCount)
                put("reviewers", JsonArray(goldManifest.reviewers.map(::JsonPrimitive)))
                put("disagreements", goldManifest.disagreements)
                put("sense_mapping_sha256", goldManifest.senseMapping?.sha256?.let(::JsonPrimitive) ?: JsonNull)
                put("adjudication_sha256", goldManifest.adjudication?.sha256?.let(::JsonPrimitive) ?: JsonNull)
            }
            put(
                "review_attestation",
                "metadata_only; independent human review is not proven by manifest fields",
            )
            put("normalization", "nfc-lower-token-sequence-v1")
            put("manifest", manifestPath.fileName.toString())
            putJsonObject("engine") {
                put("version", manifest.engineVersion)
                put("commit", manifest.engineCommit)
                put("commit_verified", manifest.engineCommitVerified)
                put("commit_source", "caller_supplied_unverified")
            }
            put("resources", fingerprintsJson(manifest.resources))
            put("overall", countersJson(overall))
            putJsonObject("by_category") {
                byCategory.forEach { (category, counters) ->
                    put(category, countersJson(counters))
                }
            }
            put("candidate_trace", "language-core-diagnostics")
            put("notes", "Resolved is not Correct. Legacy display fields are diagnostic, not semantic accuracy. Independent benchmark requires verified/reviewed gold.")
        }
        output.toAbsolutePath().parent?.let { Files.createDirectories(it) }
        Files.writeString(output, outputJson.toString())
        0
    } catch (error: IllegalArgumentException) {
        err.println("linguistic-score error: ${error.message}")
        2
    } catch (error: Exception) {
        err.println("linguistic-score failure: ${error::class.simpleName}: ${error.message}")
        2
    }
}

private fun readManifest(path: Path): Manifest {
    val root = Json.parseToJsonElement(Files.readString(path)).jsonObject
    require(root["format_version"]?.jsonPrimitive?.contentOrNull == "linguistic-harness-manifest-1") {
        "unsupported manifest format"
    }
    val input = root["input"]?.jsonObject ?: throw IllegalArgumentException("manifest input missing")
    val inputSha = input["sha256"]?.jsonPrimitive?.contentOrNull
        ?: throw IllegalArgumentException("manifest input sha256 missing")
    val engine = root["engine"]?.jsonObject ?: throw IllegalArgumentException("manifest engine missing")
    val engineVersion = engine["version"]?.jsonPrimitive?.contentOrNull
        ?: throw IllegalArgumentException("manifest engine version missing")
    val engineCommit = engine["commit"]?.jsonPrimitive?.contentOrNull
        ?: throw IllegalArgumentException("manifest engine commit missing")
    require(engineCommit != "unavailable") { "manifest engine commit is unavailable" }
    val commitVerified = engine["commit_verified"]?.jsonPrimitive?.contentOrNull?.toBoolean() ?: false
    val resources = readFingerprints(root["resources"]?.jsonObject)
    val cases = linkedMapOf<String, ManifestCase>()
    for (element in input["cases"]?.jsonArray ?: JsonArray(emptyList())) {
        val obj = element.jsonObject
        val id = obj["case_id"]?.jsonPrimitive?.contentOrNull
            ?: throw IllegalArgumentException("manifest case without case_id")
        require(!cases.containsKey(id)) { "duplicate manifest case_id '$id'" }
        cases[id] = ManifestCase(
            id = id,
            dataset = obj["dataset"]?.jsonPrimitive?.contentOrNull ?: "unspecified",
            target = obj["target"]?.jsonPrimitive?.contentOrNull
                ?: throw IllegalArgumentException("manifest case '$id' target missing"),
            startUtf16 = obj["token_start_utf16"]?.jsonPrimitive?.int
                ?: throw IllegalArgumentException("manifest case '$id' start missing"),
            endUtf16 = obj["token_end_utf16"]?.jsonPrimitive?.int
                ?: throw IllegalArgumentException("manifest case '$id' end missing"),
            sentenceSha256 = obj["sentence_sha256"]?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
                ?.let { requireSha256(it, "manifest case '$id' sentence_sha256") },
            blockId = obj["block_id"]?.jsonPrimitive?.contentOrNull ?: "batch",
        )
    }
    require(cases.isNotEmpty()) { "manifest has no cases" }
    return Manifest(inputSha, engineVersion, engineCommit, commitVerified, resources, cases)
}

private fun readGoldManifest(path: Path): GoldManifest {
    val root = Json.parseToJsonElement(Files.readString(path)).jsonObject
    require(root["schema_version"]?.jsonPrimitive?.contentOrNull == "gold-manifest-v1") {
        "unsupported gold manifest"
    }
    val status = root["status"]?.jsonPrimitive?.contentOrNull
        ?: throw IllegalArgumentException("gold manifest status missing")
    require(status == "diagnostic_only" || status == "verified") {
        "unsupported gold manifest status '$status'"
    }
    val caseCount = root["case_count"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
        ?: throw IllegalArgumentException("gold manifest case_count missing or invalid")
    require(caseCount >= 0) { "gold manifest case_count must be non-negative" }
    val senseMapping = root["sense_mapping"]?.let { element ->
        if (element is JsonNull) null else readEvidenceArtifact(element.jsonObject, "sense_mapping")
    }
    val adjudication = root["adjudication"]?.let { element ->
        if (element is JsonNull) null else {
            val obj = element.jsonObject
            AdjudicationArtifact(
                reviewer = obj["reviewer"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() }
                    ?: throw IllegalArgumentException("adjudication reviewer missing"),
                uri = obj["uri"]?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.isNotBlank() }
                    ?: throw IllegalArgumentException("adjudication uri missing"),
                sha256 = requireSha256(
                    obj["sha256"]?.jsonPrimitive?.contentOrNull
                        ?: throw IllegalArgumentException("adjudication sha256 missing"),
                    "adjudication sha256",
                ),
            )
        }
    }
    return GoldManifest(
        status = status,
        reviewed = root["reviewed"]?.jsonPrimitive?.contentOrNull?.toBoolean() ?: false,
        goldSha256 = requireSha256(
            root["gold_sha256"]?.jsonPrimitive?.contentOrNull
                ?: throw IllegalArgumentException("gold manifest sha256 missing"),
            "gold manifest sha256",
        ),
        caseCount = caseCount,
        reviewers = (root["reviewers"] as? JsonArray)
            ?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
        senseMapping = senseMapping,
        disagreements = root["disagreements"]?.jsonPrimitive?.contentOrNull?.toBoolean() ?: false,
        adjudication = adjudication,
    )
}

private fun readEvidenceArtifact(obj: JsonObject, name: String): EvidenceArtifact {
    val uri = obj["uri"]?.jsonPrimitive?.contentOrNull
        ?.takeIf { it.isNotBlank() }
        ?: throw IllegalArgumentException("$name uri missing")
    val sha256 = requireSha256(
        obj["sha256"]?.jsonPrimitive?.contentOrNull
            ?: throw IllegalArgumentException("$name sha256 missing"),
        "$name sha256",
    )
    val reviewed = obj["reviewed"]?.jsonPrimitive?.contentOrNull?.toBoolean() ?: false
    val reviewers = (obj["reviewers"] as? JsonArray)
        ?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
    return EvidenceArtifact(uri, sha256, reviewed, reviewers)
}

private fun requireSha256(value: String, label: String): String {
    require(value.matches(Regex("[0-9a-fA-F]{64}"))) { "$label must be 64 hex characters" }
    return value.lowercase()
}

private fun sha256File(path: Path): String {
    val digest = java.security.MessageDigest.getInstance("SHA-256")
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

private fun readFingerprints(value: JsonObject?): Map<String, ResourceFingerprint> {
    require(value != null) { "manifest resources missing" }
    val result = linkedMapOf<String, ResourceFingerprint>()
    for ((name, element) in value) {
        val obj = element.jsonObject
        result[name] = ResourceFingerprint(
            bytes = obj["bytes"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                ?: throw IllegalArgumentException("resource '$name' bytes missing"),
            sha256 = obj["sha256"]?.jsonPrimitive?.contentOrNull
                ?: throw IllegalArgumentException("resource '$name' sha256 missing"),
        )
    }
    for (name in listOf("pack", "expressions", "forms", "input")) {
        require(result.containsKey(name)) { "manifest resource '$name' missing" }
    }
    return result
}

private fun readGold(path: Path): List<GoldRow> {
    val lines = Files.readAllLines(path)
    if (lines.isEmpty()) throw IllegalArgumentException("gold is empty")
    val header = lines.first().split('\t')
    val index = header.withIndex().associate { (i, name) -> name to i }
    fun value(fields: List<String>, name: String): String =
        index[name]?.let { fields.getOrNull(it) }.orEmpty()
    fun firstValue(fields: List<String>, vararg names: String): String =
        names.firstNotNullOfOrNull { name ->
            index[name]?.let { fields.getOrNull(it) }?.takeIf { it.isNotBlank() }
        }.orEmpty()
    val hasExplicitColumns = listOf(
        "gold_sense_id", "gold_sense_source_id", "gold_sense_source_version",
        "gold_sense_lexeme_uid", "gold_sense_index", "gold_sense_lemma",
        "gold_sense_pos", "gold_context_sense", "gold_display_gloss",
        "gold_lemma_gloss", "gold_form_translation", "gold_expression",
    ).any { it in header }
    val result = mutableListOf<GoldRow>()
    val ids = mutableSetOf<String>()
    for (line in lines.drop(1)) {
        if (line.isBlank()) continue
        val fields = line.split('\t')
        val id = value(fields, "id")
        require(id.isNotBlank()) { "gold row without id" }
        require(ids.add(id)) { "duplicate gold case_id '$id'" }
        val sentenceHashes = firstValue(fields, "gold_sentence_sha256", "sentence_sha256")
            .takeIf { it.isNotBlank() }
            ?.let { requireSha256(it, "gold row '$id' sentence_sha256") }
        val sentenceHash = sentenceHashes ?: firstValue(fields, "gold_sentence", "sentence")
            .takeIf { it.isNotBlank() }
            ?.let { sha256Text(it) }
        result += GoldRow(
            id = id,
            dataset = firstValue(fields, "gold_dataset", "dataset").takeIf { it.isNotBlank() },
            target = firstValue(fields, "gold_target", "target").takeIf { it.isNotBlank() },
            startUtf16 = firstValue(fields, "gold_token_start_utf16", "token_start_utf16")
                .toIntOrNull(),
            endUtf16 = firstValue(fields, "gold_token_end_utf16", "token_end_utf16")
                .toIntOrNull(),
            sentenceSha256 = sentenceHash,
            category = value(fields, "category").ifBlank { "unspecified" },
            expectedLemma = value(fields, "expected_lemma"),
            expectedPos = value(fields, "expected_pos"),
            expectedOutcome = value(fields, "expected_outcome"),
            goldStatus = value(fields, "english_review_status")
                .ifBlank { value(fields, "gold_status").ifBlank { "unspecified" } },
            goldSenseId = value(fields, "gold_sense_id").ifBlank { null },
            goldSenseSourceId = value(fields, "gold_sense_source_id").ifBlank { null },
            goldSenseSourceVersion = value(fields, "gold_sense_source_version").ifBlank { null },
            goldSenseLexemeUid = value(fields, "gold_sense_lexeme_uid").ifBlank { null },
            goldSenseIndex = value(fields, "gold_sense_index").toIntOrNull(),
            goldSenseLemma = value(fields, "gold_sense_lemma").ifBlank { null },
            goldSensePos = value(fields, "gold_sense_pos").ifBlank { null },
            goldContextSense = split(value(fields, "gold_context_sense")),
            goldDisplayGloss = split(value(fields, "gold_display_gloss")),
            goldLemmaGloss = split(value(fields, "gold_lemma_gloss")),
            goldFormTranslation = split(value(fields, "gold_form_translation")),
            goldExpression = value(fields, "gold_expression").ifBlank { null },
            legacyContextEn = split(value(fields, "expected_context_en")),
            legacyAcceptableEn = split(value(fields, "acceptable_en")),
            hasExplicitSemanticGold = hasExplicitColumns ||
                value(fields, "gold_sense_id").isNotBlank() ||
                value(fields, "gold_sense_source_id").isNotBlank() ||
                value(fields, "gold_context_sense").isNotBlank() ||
                value(fields, "gold_display_gloss").isNotBlank(),
        )
    }
    require(result.isNotEmpty()) { "gold has no rows" }
    return result
}

private fun validateGoldIdentity(gold: List<GoldRow>, manifest: Manifest) {
    for (row in gold) {
        val case = manifest.cases[row.id]
            ?: throw IllegalArgumentException("gold case '${row.id}' is not in the input manifest")
        require(row.dataset != null) { "independent gold row '${row.id}' dataset missing" }
        require(row.target != null) { "independent gold row '${row.id}' target missing" }
        require(row.startUtf16 != null) { "independent gold row '${row.id}' token_start_utf16 missing" }
        require(row.endUtf16 != null) { "independent gold row '${row.id}' token_end_utf16 missing" }
        require(row.sentenceSha256 != null) {
            "independent gold row '${row.id}' sentence identity/hash missing"
        }
        require(case.sentenceSha256 != null) {
            "manifest case '${row.id}' sentence_sha256 missing"
        }
        require(row.dataset == case.dataset) {
            "gold row '${row.id}' dataset mismatch: '${row.dataset}' != '${case.dataset}'"
        }
        require(row.target == case.target) {
            "gold row '${row.id}' target mismatch: '${row.target}' != '${case.target}'"
        }
        require(row.startUtf16 == case.startUtf16 && row.endUtf16 == case.endUtf16) {
            "gold row '${row.id}' offset mismatch: ${row.startUtf16}..${row.endUtf16} " +
                "!= ${case.startUtf16}..${case.endUtf16}"
        }
        require(row.sentenceSha256 == case.sentenceSha256) {
            "gold row '${row.id}' sentence hash mismatch"
        }
    }
}

private fun validateIndependentEvidence(
    gold: List<GoldRow>,
    goldManifest: GoldManifest,
    senseMappingPath: Path?,
    adjudicationPath: Path?,
) {
    val mapping = goldManifest.senseMapping
    val usesMeaningIds = gold.any { it.goldSenseId != null }
    if (mapping != null) {
        require(mapping.reviewed) { "sense mapping is not marked reviewed" }
        require(mapping.uri.isNotBlank()) { "sense mapping uri missing" }
        require(senseMappingPath != null) {
            "sense mapping file is required to verify the declared mapping"
        }
        require(Files.isRegularFile(senseMappingPath)) {
            "sense mapping file missing: $senseMappingPath"
        }
        require(sha256File(senseMappingPath) == mapping.sha256) {
            "sense mapping sha256 does not match gold manifest"
        }
    } else if (senseMappingPath != null) {
        throw IllegalArgumentException("sense mapping file supplied without manifest reference")
    }
    if (usesMeaningIds) {
        require(mapping != null) {
            "gold_sense_id requires a reviewed sense_mapping in the gold manifest"
        }
    }
    if (mapping != null && senseMappingPath != null) {
        val mappingIds = readSenseMappingIds(senseMappingPath)
        val missing = gold.mapNotNull { it.goldSenseId }.filterNot { it in mappingIds }
        require(missing.isEmpty()) {
            "gold_sense_id not present in reviewed mapping: ${missing.take(5)}"
        }
    }

    val adjudication = goldManifest.adjudication
    if (goldManifest.disagreements) {
        require(adjudication != null) {
            "gold manifest declares disagreements but has no adjudication evidence"
        }
    }
    if (adjudication != null) {
        require(adjudicationPath != null) {
            "adjudication file is required to verify the declared adjudication"
        }
        require(Files.isRegularFile(adjudicationPath)) {
            "adjudication file missing: $adjudicationPath"
        }
        require(sha256File(adjudicationPath) == adjudication.sha256) {
            "adjudication sha256 does not match gold manifest"
        }
    } else if (adjudicationPath != null) {
        throw IllegalArgumentException("adjudication file supplied without manifest reference")
    }
}

private fun readSenseMappingIds(path: Path): Set<String> {
    val lines = Files.readAllLines(path).filter { it.isNotBlank() }
    require(lines.isNotEmpty()) { "sense mapping is empty" }
    val header = lines.first().split('\t')
    for (required in listOf("source_id", "lexeme_uid", "sense_index", "meaning_id")) {
        require(required in header) { "sense mapping header '$required' missing" }
    }
    val meaningIndex = header.indexOf("meaning_id")
    val ids = lines.drop(1).map { line ->
        line.split('\t').getOrNull(meaningIndex)?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("sense mapping row without meaning_id")
    }.toSet()
    require(ids.isNotEmpty()) { "sense mapping has no rows" }
    return ids
}

private fun sha256Text(value: String): String =
    java.security.MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

private fun readPredictions(path: Path, manifest: Manifest): Map<String, JsonObject> {
    val result = linkedMapOf<String, JsonObject>()
    Files.readAllLines(path).forEachIndexed { index, line ->
        if (line.isBlank()) return@forEachIndexed
        val prediction = try {
            Json.parseToJsonElement(line).jsonObject
        } catch (error: Exception) {
            throw IllegalArgumentException("prediction line ${index + 1}: invalid JSON: ${error.message}")
        }
        val id = prediction["case_id"]?.jsonPrimitive?.contentOrNull
            ?: throw IllegalArgumentException("prediction line ${index + 1}: case_id missing")
        require(!result.containsKey(id)) { "duplicate prediction case_id '$id'" }
        val manifestCase = manifest.cases[id]
            ?: throw IllegalArgumentException("prediction has extra case_id '$id' not in manifest")
        validatePrediction(prediction, manifestCase, manifest)
        result[id] = prediction
    }
    require(result.isNotEmpty()) { "predictions have no rows" }
    return result
}

private fun validatePrediction(
    prediction: JsonObject,
    manifestCase: ManifestCase,
    manifest: Manifest,
) {
    val target = prediction["target"]?.jsonObject
        ?: throw IllegalArgumentException("prediction '${manifestCase.id}' target missing")
    fun targetString(name: String): String =
        target[name]?.jsonPrimitive?.contentOrNull
            ?: throw IllegalArgumentException("prediction '${manifestCase.id}' target.$name missing")
    fun targetInt(name: String): Int =
        target[name]?.jsonPrimitive?.int
            ?: throw IllegalArgumentException("prediction '${manifestCase.id}' target.$name missing")
    require(targetString("surface_form") == manifestCase.target) {
        "prediction '${manifestCase.id}' target identity mismatch"
    }
    require(targetInt("token_start_utf16") == manifestCase.startUtf16 &&
        targetInt("token_end_utf16") == manifestCase.endUtf16
    ) { "prediction '${manifestCase.id}' offset mismatch" }
    require(targetString("dataset") == manifestCase.dataset) {
        "prediction '${manifestCase.id}' dataset mismatch"
    }
    val resources = prediction["resources"]?.jsonObject
        ?: throw IllegalArgumentException("prediction '${manifestCase.id}' resources missing")
    for (name in listOf("pack", "expressions", "forms", "input")) {
        val expected = manifest.resources.getValue(name)
        val value = resources[name]?.jsonObject
            ?: throw IllegalArgumentException("prediction '${manifestCase.id}' resource '$name' missing")
        require(value["sha256"]?.jsonPrimitive?.contentOrNull == expected.sha256 &&
            value["bytes"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() == expected.bytes
        ) { "prediction '${manifestCase.id}' resource '$name' mismatch" }
    }
    val engine = prediction["engine"]?.jsonObject
        ?: throw IllegalArgumentException("prediction '${manifestCase.id}' engine missing")
    require(engine["commit"]?.jsonPrimitive?.contentOrNull == manifest.engineCommit) {
        "prediction '${manifestCase.id}' engine commit mismatch"
    }
    val inputSha = prediction["resources"]?.jsonObject
        ?.get("input")?.jsonObject?.get("sha256")?.jsonPrimitive?.contentOrNull
    require(inputSha == manifest.inputSha256) {
        "prediction '${manifestCase.id}' input sha256 mismatch"
    }
}

private fun requireSetsMatch(
    gold: List<GoldRow>,
    manifest: Manifest,
    predictions: Map<String, JsonObject>,
) {
    val goldIds = gold.map { it.id }.toSet()
    val manifestIds = manifest.cases.keys
    if (goldIds != manifestIds) {
        throw IllegalArgumentException(
            "gold/manifest case_id mismatch; missing=${(goldIds - manifestIds).take(5)} " +
                "extra=${(manifestIds - goldIds).take(5)}",
        )
    }
    val predictionIds = predictions.keys
    if (predictionIds != goldIds) {
        throw IllegalArgumentException(
            "prediction/gold case_id mismatch; missing=${(goldIds - predictionIds).take(5)} " +
                "extra=${(predictionIds - goldIds).take(5)}",
        )
    }
}

private fun scoreOne(
    row: GoldRow,
    prediction: JsonObject,
    counters: Counters,
    approvedGold: Boolean,
) {
    counters.total++
    counters.goldStatusCounts[row.goldStatus] =
        (counters.goldStatusCounts[row.goldStatus] ?: 0) + 1
    val expectedResolvable = row.expectedOutcome.equals("resolved", ignoreCase = true)
    if (expectedResolvable) counters.expectedResolvable++
    val isExpression = row.goldExpression != null ||
        row.category.lowercase() in EXPRESSION_CATEGORIES
    if (isExpression) counters.expressionCases++

    val selected = prediction["selected"] as? JsonObject
    val displayGloss = selected?.let {
        it["contextual_gloss"]?.jsonPrimitive?.contentOrNull
            ?: it["gloss"]?.jsonPrimitive?.contentOrNull
    }.orEmpty()
    val selectedMeaningId = selected?.get("meaning_id")?.jsonPrimitive?.contentOrNull
    val selectedSourceId = selected?.get("source_id")?.jsonPrimitive?.contentOrNull
    val selectedSourceVersion = selected?.get("source_version")?.jsonPrimitive?.contentOrNull
    val selectedLexemeUid = selected?.get("lexeme_uid")?.jsonPrimitive?.contentOrNull
    val selectedSenseIndex = selected?.get("sense_index")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
    val selectedLemma = selected?.get("lemma")?.jsonPrimitive?.contentOrNull.orEmpty()
    val selectedPos = (selected?.get("upos")?.jsonPrimitive?.contentOrNull
        ?: selected?.get("pos")?.jsonPrimitive?.contentOrNull).orEmpty()
    val result = prediction["result"]?.jsonPrimitive?.contentOrNull
    if (result == "RESOLVED" || result == "AMBIGUOUS") counters.surfaceCards++

    val diagnostics = prediction["diagnostics"] as? JsonObject
    val retrieved = (diagnostics?.get("retrieved_candidates") as? JsonArray)
        ?.mapNotNull { it as? JsonObject }.orEmpty()
    val traceAvailable = diagnostics?.containsKey("retrieved_candidates") == true
    val rankingTraceAvailable = diagnostics?.containsKey("ranking_input_ids") == true
    val retrievedById = retrieved.mapNotNull { candidate ->
        candidate["meaning_id"]?.jsonPrimitive?.contentOrNull?.let { it to candidate }
    }.toMap()
    val rankingIds = (diagnostics?.get("ranking_input_ids") as? JsonArray)
        ?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
    if (rankingTraceAvailable) {
        val unknown = rankingIds.filterNot { it in retrievedById }
        require(unknown.isEmpty()) {
            "prediction '${row.id}' ranking_input_ids are not in retrieved_candidates: " +
                unknown.take(5)
        }
    }
    val rankingCandidates = rankingIds.mapNotNull { retrievedById[it] }
    if (traceAvailable) {
        counters.surfaceCandidateDenominator++
        if (retrieved.isNotEmpty()) counters.surfaceCandidateCovered++
    }
    if (expectedResolvable && !isExpression && traceAvailable && row.expectedLemma.isNotBlank()) {
        counters.lemmaCandidateDenominator++
        if (retrieved.any { it["lemma"]?.jsonPrimitive?.contentOrNull.equals(row.expectedLemma, true) }) {
            counters.lemmaCandidateCorrect++
        }
    }
    if (expectedResolvable && !isExpression && traceAvailable &&
        row.expectedLemma.isNotBlank() && row.expectedPos.isNotBlank()
    ) {
        counters.lemmaPosCandidateDenominator++
        if (retrieved.any { candidate ->
                candidate["lemma"]?.jsonPrimitive?.contentOrNull.equals(row.expectedLemma, true) &&
                    (candidate["upos"]?.jsonPrimitive?.contentOrNull
                        ?: candidate["pos"]?.jsonPrimitive?.contentOrNull)
                        .equals(row.expectedPos, ignoreCase = true)
            }
        ) {
            counters.lemmaPosCandidateCorrect++
        }
    }
    if (expectedResolvable && !isExpression && traceAvailable && row.hasGoldSense()) {
        counters.goldSenseCandidateDenominator++
        if (retrieved.any { candidate -> matchesGoldSense(row, candidate) }) {
            counters.goldSenseCandidateCorrect++
        }
    }
    if (expectedResolvable && !isExpression && rankingTraceAvailable && row.expectedLemma.isNotBlank()) {
        counters.lemmaRankingDenominator++
        if (rankingCandidates.any {
                it["lemma"]?.jsonPrimitive?.contentOrNull.equals(row.expectedLemma, true)
            }
        ) {
            counters.lemmaRankingCorrect++
        }
    }
    if (expectedResolvable && !isExpression && rankingTraceAvailable &&
        row.expectedLemma.isNotBlank() && row.expectedPos.isNotBlank()
    ) {
        counters.lemmaPosRankingDenominator++
        if (rankingCandidates.any { candidate ->
                candidate["lemma"]?.jsonPrimitive?.contentOrNull.equals(row.expectedLemma, true) &&
                    (candidate["upos"]?.jsonPrimitive?.contentOrNull
                        ?: candidate["pos"]?.jsonPrimitive?.contentOrNull)
                        .equals(row.expectedPos, ignoreCase = true)
            }
        ) {
            counters.lemmaPosRankingCorrect++
        }
    }
    if (expectedResolvable && !isExpression && rankingTraceAvailable && row.hasGoldSense()) {
        counters.goldSenseRankingDenominator++
        if (rankingCandidates.any { candidate -> matchesGoldSense(row, candidate) }) {
            counters.goldSenseRankingCorrect++
        }
    }

    val posCorrect = row.expectedPos.isNotBlank() &&
        selectedPos.equals(row.expectedPos, ignoreCase = true)
    val lemmaCorrect = row.expectedLemma.isNotBlank() &&
        selectedLemma.equals(row.expectedLemma, ignoreCase = true)
    val displayGold = row.goldDisplayGloss
    val displayCorrect = displayGold.isNotEmpty() && displayGloss.isNotBlank() &&
        displayGold.any { matchesGloss(displayGloss, it) }
    val senseCorrect = row.hasGoldSense() && selected != null && matchesGoldSense(
        row,
        selectedMeaningId,
        selectedSourceId,
        selectedSourceVersion,
        selectedLexemeUid,
        selectedSenseIndex,
        selectedLemma,
        selectedPos,
    )

    if (expectedResolvable) {
        if (result == "RESOLVED") {
            if (!isExpression && row.expectedPos.isNotBlank()) {
                counters.posConditionalDenominator++
                if (posCorrect) counters.posConditionalCorrect++
            }
            if (!isExpression && row.expectedLemma.isNotBlank()) {
                counters.lemmaConditionalDenominator++
                if (lemmaCorrect) counters.lemmaConditionalCorrect++
            }
        }
        if (!isExpression && row.expectedPos.isNotBlank()) {
            counters.posEndDenominator++
            if (result == "RESOLVED" && posCorrect) counters.posEndCorrect++
        }
        if (!isExpression && row.expectedLemma.isNotBlank()) {
            counters.lemmaEndDenominator++
            if (result == "RESOLVED" && lemmaCorrect) counters.lemmaEndCorrect++
        }
        if (!isExpression && displayGold.isNotEmpty()) {
            counters.displayDenominator++
            if (result == "RESOLVED") {
                if (displayCorrect) counters.displayCorrect++
                else counters.resolvedDisplayWrong++
            }
        }
        if (!isExpression && row.hasGoldSense()) {
            counters.selectedSenseDenominator++
            if (result == "RESOLVED") {
                if (selectedMeaningId.isNullOrBlank()) {
                    counters.selectedSenseUnmappable++
                } else if (senseCorrect) {
                    counters.selectedSenseCorrect++
                } else {
                    counters.selectedSenseWrong++
                }
            } else {
                counters.selectedSenseNoSelection++
            }
        }
        if (!isExpression && row.hasGoldSense() && displayGold.isNotEmpty() &&
            row.expectedLemma.isNotBlank() && row.expectedPos.isNotBlank()
        ) {
            counters.strictDenominator++
            if (result == "RESOLVED" && displayCorrect && senseCorrect &&
                lemmaCorrect && posCorrect
            ) {
                counters.strictCorrect++
            }
        }
        if (approvedGold && !isExpression && displayGold.isNotEmpty() && result == "RESOLVED") {
            counters.resolvedApprovedDisplayDenominator++
            if (!displayCorrect) counters.resolvedApprovedDisplayWrong++
        }
        if (!row.hasExplicitSemanticGold && !isExpression &&
            (row.legacyContextEn + row.legacyAcceptableEn).isNotEmpty()
        ) {
            counters.legacyContextDenominator++
            if (result == "RESOLVED" &&
                (row.legacyContextEn + row.legacyAcceptableEn).any {
                    matchesGloss(displayGloss, it)
                }
            ) {
                counters.legacyContextMatch++
            }
        }
    }

    when (result) {
        "RESOLVED" -> counters.resolved++
        "AMBIGUOUS" -> counters.ambiguous++
        "MISSING" -> counters.missing++
        "ERROR" -> counters.errors++
        else -> throw IllegalArgumentException("prediction '${row.id}' has unknown result '$result'")
    }
}

private fun matchesGoldSense(row: GoldRow, candidate: JsonObject): Boolean =
    matchesGoldSense(
        row,
        candidate["meaning_id"]?.jsonPrimitive?.contentOrNull,
        candidate["source_id"]?.jsonPrimitive?.contentOrNull,
        candidate["source_version"]?.jsonPrimitive?.contentOrNull,
        candidate["lexeme_uid"]?.jsonPrimitive?.contentOrNull,
        candidate["sense_index"]?.jsonPrimitive?.contentOrNull?.toIntOrNull(),
        candidate["lemma"]?.jsonPrimitive?.contentOrNull,
        candidate["upos"]?.jsonPrimitive?.contentOrNull
            ?: candidate["pos"]?.jsonPrimitive?.contentOrNull,
    )

private fun matchesGoldSense(
    row: GoldRow,
    meaningId: String?,
    sourceId: String?,
    sourceVersion: String?,
    lexemeUid: String?,
    senseIndex: Int?,
    lemma: String?,
    pos: String?,
): Boolean {
    row.goldSenseId?.let { return meaningId == it }
    if (row.goldSenseSourceId == null || row.goldSenseLexemeUid == null || row.goldSenseIndex == null) {
        return false
    }
    if (sourceId != row.goldSenseSourceId) return false
    if (lexemeUid != row.goldSenseLexemeUid) return false
    if (senseIndex != row.goldSenseIndex) return false
    row.goldSenseSourceVersion?.let { if (sourceVersion != it) return false }
    row.goldSenseLemma?.let { if (!lemma.equals(it, ignoreCase = true)) return false }
    row.goldSensePos?.let { if (!pos.equals(it, ignoreCase = true)) return false }
    return true
}

private fun countersJson(c: Counters) = buildJsonObject {
    put("total", c.total)
    put("expected_resolvable", c.expectedResolvable)
    putJsonObject("outcomes") {
        put("resolved", c.resolved)
        put("ambiguous", c.ambiguous)
        put("missing", c.missing)
        put("errors", c.errors)
    }
    put("surface_card_coverage", metric(c.surfaceCards, c.total))
    put("surface_candidate_coverage", metric(c.surfaceCandidateCovered, c.surfaceCandidateDenominator))
    put("lemma_candidate_availability", metric(c.lemmaCandidateCorrect, c.lemmaCandidateDenominator))
    put("lemma_candidate_ranking_input", metric(c.lemmaRankingCorrect, c.lemmaRankingDenominator))
    put("lemma_pos_candidate_availability", metric(c.lemmaPosCandidateCorrect, c.lemmaPosCandidateDenominator))
    put("lemma_pos_candidate_ranking_input", metric(c.lemmaPosRankingCorrect, c.lemmaPosRankingDenominator))
    put("gold_sense_candidate_availability", metric(c.goldSenseCandidateCorrect, c.goldSenseCandidateDenominator))
    put("gold_sense_candidate_ranking_input", metric(c.goldSenseRankingCorrect, c.goldSenseRankingDenominator))
    putJsonObject("pos") {
        put("conditional_among_resolved", metric(c.posConditionalCorrect, c.posConditionalDenominator))
        put("end_to_end", metric(c.posEndCorrect, c.posEndDenominator))
    }
    putJsonObject("lemma") {
        put("conditional_among_resolved", metric(c.lemmaConditionalCorrect, c.lemmaConditionalDenominator))
        put("end_to_end", metric(c.lemmaEndCorrect, c.lemmaEndDenominator))
    }
    putJsonObject("selected_sense") {
        put("available", c.selectedSenseDenominator > 0)
        put("status", if (c.selectedSenseDenominator > 0) "measured" else "not_assessable")
        if (c.selectedSenseDenominator > 0) {
            put("numerator", c.selectedSenseCorrect)
            put("denominator", c.selectedSenseDenominator)
            put("value", ratio(c.selectedSenseCorrect, c.selectedSenseDenominator))
            put("wrong", c.selectedSenseWrong)
            put("no_selection", c.selectedSenseNoSelection)
            put("unmappable", c.selectedSenseUnmappable)
        } else {
            put("numerator", JsonNull)
            put("denominator", JsonNull)
            put("value", JsonNull)
        }
    }
    putJsonObject("display_contract_conformity") {
        put("display_contract", "contextual_gloss ?: gloss")
        put("available", c.displayDenominator > 0)
        put("status", if (c.displayDenominator > 0) "measured" else "not_assessable")
        if (c.displayDenominator > 0) {
            put("numerator", c.displayCorrect)
            put("denominator", c.displayDenominator)
            put("value", ratio(c.displayCorrect, c.displayDenominator))
        } else {
            put("numerator", JsonNull)
            put("denominator", JsonNull)
            put("value", JsonNull)
        }
    }
    putJsonObject("semantic_adequacy") {
        put("available", false)
        put("status", "not_assessable")
        put(
            "reason",
            "display-contract conformity is not semantic adequacy; " +
                "requires separately reviewed English adequacy labels",
        )
    }
    putJsonObject("strict_top1") {
        put("available", c.strictDenominator > 0)
        put("status", if (c.strictDenominator > 0) "measured" else "not_assessable")
        if (c.strictDenominator > 0) {
            put("numerator", c.strictCorrect)
            put("denominator", c.strictDenominator)
            put("value", ratio(c.strictCorrect, c.strictDenominator))
        } else {
            put("numerator", JsonNull)
            put("denominator", JsonNull)
            put("value", JsonNull)
        }
    }
    putJsonObject("legacy_context_string_match") {
        put("diagnostic_only", true)
        put("not_semantic_accuracy", true)
        put("available", c.legacyContextDenominator > 0)
        put("status", if (c.legacyContextDenominator > 0) "diagnostic" else "not_assessable")
        put("numerator", if (c.legacyContextDenominator > 0) JsonPrimitive(c.legacyContextMatch) else JsonNull)
        put("denominator", if (c.legacyContextDenominator > 0) JsonPrimitive(c.legacyContextDenominator) else JsonNull)
    }
    putJsonObject("expression_pos") {
        put("available", false)
        put("status", "not_assessable")
        put("cases", c.expressionCases)
        put("reason", "MWE/expression POS and display contract required")
    }
    putJsonObject("resolved_but_wrong") {
        put("all_resolved", c.resolved)
        put("resolved_with_approved_display_gold", c.resolvedApprovedDisplayDenominator)
        put("available", c.resolvedApprovedDisplayDenominator > 0)
        put("status", if (c.resolvedApprovedDisplayDenominator > 0) "measured" else "not_assessable")
        if (c.resolvedApprovedDisplayDenominator > 0) {
            put("numerator", c.resolvedApprovedDisplayWrong)
            put("denominator", c.resolvedApprovedDisplayDenominator)
            put("value", ratio(c.resolvedApprovedDisplayWrong, c.resolvedApprovedDisplayDenominator))
            put("gold", "approved display gold")
        }
    }
    put("abstention", metric(c.ambiguous + c.missing + c.errors, c.total))
    putJsonObject("gold_status") {
        c.goldStatusCounts.forEach { (status, count) -> put(status, count) }
    }
}

private fun metric(numerator: Int, denominator: Int): JsonObject = buildJsonObject {
    put("available", denominator > 0)
    put("status", if (denominator > 0) "measured" else "not_assessable")
    put("numerator", if (denominator > 0) JsonPrimitive(numerator) else JsonNull)
    put("denominator", if (denominator > 0) JsonPrimitive(denominator) else JsonNull)
    put("value", if (denominator > 0) JsonPrimitive(ratio(numerator, denominator)) else JsonNull)
}

private fun fingerprintsJson(resources: Map<String, ResourceFingerprint>) = buildJsonObject {
    resources.forEach { (name, value) ->
        putJsonObject(name) {
            put("bytes", value.bytes)
            put("sha256", value.sha256)
        }
    }
}

private fun ratio(numerator: Int, denominator: Int): Double =
    numerator.toDouble() / denominator

private fun matchesGloss(actual: String, expected: String): Boolean {
    val a = normalizeGloss(actual)
    val e = normalizeGloss(expected)
    if (a.isEmpty() || e.isEmpty()) return false
    return a == e
}

private fun normalizeGloss(value: String): String =
    SpanishNormalizer.normalize(value)
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()

private fun split(value: String): List<String> =
    value.split('|').map { it.trim() }.filter { it.isNotEmpty() }
