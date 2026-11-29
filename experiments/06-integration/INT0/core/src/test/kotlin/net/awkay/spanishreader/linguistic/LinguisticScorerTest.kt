package net.awkay.spanishreader.linguistic

import java.nio.file.Files
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class LinguisticScorerTest {
    private val inputSha = "b".repeat(64)
    private val resourceSha = "a".repeat(64)
    private val engineCommit = "test-commit"
    private val defaultSentence = "Ayer vino mi amigo."
    private val defaultSentenceSha = sha256(defaultSentence.toByteArray())
    private val defaultMapping = """
        source_id	source_version	lexeme_uid	sense_index	meaning_id
        test-pack	1	lex:vino	0	vino:1
        test-pack	1	lex:venir	0	venir:1
        test-pack	1	lex:comer	0	comer:1
        test-pack	1	lex:expr	0	expr:1
    """.trimIndent()

    @Test
    fun separatesPosLemmaSenseAndDisplayCorrectness() {
        val gold = contractGold(
            contractRow("C001", senseId = "vino:1"),
            contractRow("C002", lemma = "venir", pos = "VERB", senseId = "venir:1"),
        )
        val predictions = listOf(
            prediction(
                "C001", meaningId = "vino:1",
                lemma = "vino", pos = "NOUN", gloss = "wine", contextual = "wine",
            ),
            prediction(
                "C002", meaningId = "venir:1",
                lemma = "venir", pos = "VERB", gloss = "wine", contextual = "to come",
            ),
        ).joinToString("\n")
        val (code, score) = score(gold, predictions, manifest("C001", "C002"))
        assertEquals(0, code)
        val overall = score.overall()
        assertEquals(2, overall.outcomes("resolved"))
        assertEquals(2, overall.path("pos", "conditional_among_resolved", "numerator"))
        assertEquals(2, overall.path("pos", "conditional_among_resolved", "denominator"))
        assertEquals(2, overall.path("lemma", "end_to_end", "numerator"))
        assertEquals(2, overall.path("lemma", "end_to_end", "denominator"))
        assertEquals(1, overall.metric("display_contract_conformity", "numerator"))
        assertEquals(2, overall.metric("display_contract_conformity", "denominator"))
        assertEquals(2, overall.metric("selected_sense", "numerator"))
        assertEquals(2, overall.metric("selected_sense", "denominator"))
        assertEquals(1, overall.metric("strict_top1", "numerator"))
        assertEquals(2, overall.metric("strict_top1", "denominator"))
        assertEquals(
            "contextual_gloss ?: gloss",
            overall["display_contract_conformity"]!!.jsonObject["display_contract"]!!
                .jsonPrimitive.contentOrNull,
        )
        assertEquals(false, overall.flag("semantic_adequacy", "available"))
        assertEquals("not_assessable", overall.overall("semantic_adequacy")["status"]!!
            .jsonPrimitive.contentOrNull)
    }

    @Test
    fun correctDisplayWithWrongLemmaIsNotStrict() {
        val gold = contractGold(contractRow("C001", senseId = "vino:1"))
        val predictions = prediction(
            "C001", meaningId = "venir:1",
            lemma = "venir", pos = "NOUN", gloss = "wine", contextual = "wine",
        )
        val (code, score) = score(gold, predictions, manifest("C001"))
        assertEquals(0, code)
        val overall = score.overall()
        assertEquals(1, overall.metric("display_contract_conformity", "numerator"))
        assertEquals(0, overall.path("lemma", "end_to_end", "numerator"))
        assertEquals(0, overall.metric("strict_top1", "numerator"))
    }

    @Test
    fun correctDisplayWithWrongPosIsNotStrict() {
        val gold = contractGold(contractRow("C001", senseId = "vino:1"))
        val predictions = prediction(
            "C001", meaningId = "vino:1",
            lemma = "vino", pos = "VERB", gloss = "wine", contextual = "wine",
        )
        val (code, score) = score(gold, predictions, manifest("C001"))
        assertEquals(0, code)
        val overall = score.overall()
        assertEquals(1, overall.metric("display_contract_conformity", "numerator"))
        assertEquals(0, overall.path("pos", "end_to_end", "numerator"))
        assertEquals(0, overall.metric("strict_top1", "numerator"))
    }

    @Test
    fun formTranslationAndContextSenseAreScoredSeparately() {
        val gold = contractGold(
            contractRow(
                "C001", lemma = "comer", pos = "VERB", senseId = "comer:1",
                context = "eat, consume food", display = "ate",
                lemmaGloss = "to eat", form = "ate",
            ),
        )
        val predictions = prediction(
            "C001", target = "comió", start = 0, meaningId = "comer:1",
            lemma = "comer", pos = "VERB", gloss = "to eat", contextual = "ate",
        )
        val (code, score) = score(
            gold,
            predictions,
            manifest("C001", target = "comió", start = 0, end = "comió".length),
        )
        assertEquals(0, code)
        val overall = score.overall()
        assertEquals(1, overall.metric("display_contract_conformity", "numerator"))
        assertEquals(1, overall.metric("selected_sense", "numerator"))
        assertEquals(1, overall.metric("strict_top1", "numerator"))
    }

    @Test
    fun senseAnchorsIdentifyMeaningIndependentlyOfGlossWording() {
        val gold = contractGold(
            contractRow(
                "C001", senseId = "", senseSourceId = "test-pack", senseSourceVersion = "1",
                senseLexemeUid = "lex:vino", senseIndex = "0", senseLemma = "vino",
                sensePos = "NOUN", context = "dictionary sense wording A", display = "wine",
            ),
        )
        val predictions = prediction(
            "C001", meaningId = "engine-opaque-17", sourceId = "test-pack",
            sourceVersion = "1", lexemeUid = "lex:vino", senseIndex = 0,
            lemma = "vino", pos = "NOUN", gloss = "alcoholic grape drink",
            contextual = "wine",
        )
        val (code, score) = score(gold, predictions, manifest("C001"))
        assertEquals(0, code)
        val overall = score.overall()
        assertEquals(1, overall.metric("selected_sense", "numerator"))
        assertEquals(1, overall.metric("selected_sense", "denominator"))
        assertEquals(1, overall.metric("strict_top1", "numerator"))
    }

    @Test
    fun senseAnchorMismatchIsWrongEvenWithMatchingGloss() {
        val gold = contractGold(
            contractRow(
                "C001", senseId = "", senseSourceId = "test-pack",
                senseLexemeUid = "lex:vino", senseIndex = "0", senseLemma = "vino",
                sensePos = "NOUN", context = "wine", display = "wine",
            ),
        )
        val predictions = prediction(
            "C001", meaningId = "engine-opaque-17", sourceId = "test-pack",
            lexemeUid = "lex:vino", senseIndex = 1,
            lemma = "vino", pos = "NOUN", gloss = "wine", contextual = "wine",
        )
        val (code, score) = score(gold, predictions, manifest("C001"))
        assertEquals(0, code)
        val overall = score.overall()
        assertEquals(0, overall.metric("selected_sense", "numerator"))
        assertEquals(1, overall.metric("selected_sense", "wrong"))
    }

    @Test
    fun contextualGlossWithoutMatchingMeaningIdIsNotSenseEvidence() {
        val gold = contractGold(contractRow("C001", senseId = "vino:1", display = "wine"))
        val predictions = prediction(
            "C001", meaningId = "venir:2",
            lemma = "venir", pos = "VERB", gloss = "to come", contextual = "wine",
        )
        val (code, score) = score(gold, predictions, manifest("C001"))
        assertEquals(0, code)
        val overall = score.overall()
        assertEquals(1, overall.metric("display_contract_conformity", "numerator"))
        assertEquals(0, overall.metric("selected_sense", "numerator"))
        assertEquals(1, overall.metric("selected_sense", "wrong"))
        assertEquals(0, overall.metric("strict_top1", "numerator"))
    }

    @Test
    fun dictionaryGlossDoesNotRescueWrongContextualDisplay() {
        val gold = contractGold(contractRow("C001", senseId = "vino:1"))
        val predictions = prediction(
            "C001", meaningId = "vino:1",
            lemma = "vino", pos = "NOUN", gloss = "wine", contextual = "to come",
        )
        val (code, score) = score(gold, predictions, manifest("C001"))
        assertEquals(0, code)
        val overall = score.overall()
        assertEquals(0, overall.metric("display_contract_conformity", "numerator"))
        assertEquals(1, overall.metric("selected_sense", "numerator"))
        assertEquals(0, overall.metric("strict_top1", "numerator"))
    }

    @Test
    fun selectedSenseDoesNotDependOnPredictionExposingContextualGloss() {
        val gold = contractGold(contractRow("C001", senseId = "vino:1"))
        val predictions = prediction(
            "C001", meaningId = "vino:1",
            lemma = "vino", pos = "NOUN", gloss = "wine", contextual = null,
        )
        val (code, score) = score(gold, predictions, manifest("C001"))
        assertEquals(0, code)
        val overall = score.overall()
        assertEquals(1, overall.metric("selected_sense", "numerator"))
        assertEquals(1, overall.metric("selected_sense", "denominator"))
        assertEquals(0, overall.metric("selected_sense", "no_selection"))
        assertEquals(1, overall.metric("display_contract_conformity", "numerator"))
    }

    @Test
    fun selectedSenseSeparatesNoSelectionWrongAndUnmappable() {
        val gold = contractGold(
            contractRow("C001", senseId = "vino:1"),
            contractRow("C002", senseId = "vino:1"),
            contractRow("C003", senseId = "vino:1"),
        )
        val predictions = listOf(
            prediction("C001", result = "AMBIGUOUS", meaningId = null),
            prediction("C002", meaningId = "venir:2", lemma = "venir", pos = "VERB"),
            prediction("C003", result = "RESOLVED", meaningId = null, gloss = "wine"),
        ).joinToString("\n")
        val (code, score) = score(gold, predictions, manifest("C001", "C002", "C003"))
        assertEquals(0, code)
        val sense = score.overall()["selected_sense"]!!.jsonObject
        assertEquals(0, sense.value("numerator"))
        assertEquals(3, sense.value("denominator"))
        assertEquals(1, sense.value("no_selection"))
        assertEquals(1, sense.value("wrong"))
        assertEquals(1, sense.value("unmappable"))
    }

    @Test
    fun missingGoldSenseIsNotAssessable() {
        val gold = contractGold(contractRow("C001", senseId = "", context = "", display = ""))
        val predictions = prediction("C001", meaningId = "vino:1", lemma = "vino", pos = "NOUN")
        val (code, score) = score(gold, predictions, manifest("C001"))
        assertEquals(0, code)
        val overall = score.overall()
        assertEquals(false, overall.flag("selected_sense", "available"))
        assertEquals(false, overall.flag("strict_top1", "available"))
        assertEquals(JsonNull, overall.overall("selected_sense")["value"])
    }

    @Test
    fun missingPredictionSeparatesEndToEndFromConditional() {
        val gold = contractGold(
            contractRow("C001", senseId = "vino:1"),
            contractRow("C002", senseId = "vino:1"),
        )
        val predictions = listOf(
            prediction("C001", meaningId = "vino:1", lemma = "vino", pos = "NOUN", gloss = "wine"),
            prediction("C002", result = "MISSING"),
        ).joinToString("\n")
        val (code, score) = score(gold, predictions, manifest("C001", "C002"))
        assertEquals(0, code)
        val overall = score.overall()
        assertEquals(1, overall.path("pos", "conditional_among_resolved", "numerator"))
        assertEquals(1, overall.path("pos", "conditional_among_resolved", "denominator"))
        assertEquals(1, overall.path("pos", "end_to_end", "numerator"))
        assertEquals(2, overall.path("pos", "end_to_end", "denominator"))
        assertEquals(1, overall.outcomes("missing"))
        assertEquals(1, overall.metric("selected_sense", "no_selection"))
    }

    @Test
    fun expressionPosIsNotAssessed() {
        val gold = contractGold(
            contractRow(
                "C001", category = "expression", lemma = "comer", pos = "EXPR",
                senseId = "expr:1", context = "to eat", display = "to eat",
                lemmaGloss = "to eat", form = "ate", expression = "darse cuenta",
            ),
        )
        val predictions = prediction(
            "C001", meaningId = "expr:1", lemma = "comer", pos = "VERB", gloss = "to eat",
        )
        val (code, score) = score(gold, predictions, manifest("C001"))
        assertEquals(0, code)
        val overall = score.overall()
        assertEquals(false, overall.flag("expression_pos", "available"))
        assertEquals(1, overall.metric("expression_pos", "cases"))
        assertEquals(false, overall.pathFlag("pos", "end_to_end", "available"))
    }

    @Test
    fun traceCandidatesProvidePreRankingAvailabilityMetrics() {
        val gold = contractGold(contractRow("C001", senseId = "vino:1"))
        val predictions = prediction(
            "C001", meaningId = "vino:1", lemma = "vino", pos = "NOUN",
            gloss = "wine", contextual = "wine",
            trace = listOf(
                Triple("vino:1", "vino", "NOUN"),
                Triple("venir:2", "venir", "VERB"),
            ),
        )
        val (code, score) = score(gold, predictions, manifest("C001"))
        assertEquals(0, code)
        val overall = score.overall()
        assertEquals(1, overall.metric("surface_candidate_coverage", "numerator"))
        assertEquals(1, overall.metric("surface_candidate_coverage", "denominator"))
        assertEquals(1, overall.metric("lemma_candidate_availability", "numerator"))
        assertEquals(1, overall.metric("lemma_pos_candidate_availability", "numerator"))
        assertEquals(1, overall.metric("gold_sense_candidate_availability", "numerator"))
    }

    @Test
    fun rankingInputMetricsSeparateFilteringFromRetrieval() {
        val gold = contractGold(contractRow("C001", senseId = "vino:1"))
        val predictions = prediction(
            "C001", meaningId = "venir:2", lemma = "venir", pos = "VERB",
            gloss = "to come",
            trace = listOf(
                Triple("vino:1", "vino", "NOUN"),
                Triple("venir:2", "venir", "VERB"),
            ),
            rankingIds = listOf("venir:2"),
        )
        val (code, score) = score(gold, predictions, manifest("C001"))
        assertEquals(0, code)
        val overall = score.overall()
        assertEquals(1, overall.metric("lemma_candidate_availability", "numerator"))
        assertEquals(0, overall.metric("lemma_candidate_ranking_input", "numerator"))
        assertEquals(1, overall.metric("lemma_candidate_ranking_input", "denominator"))
        assertEquals(1, overall.metric("lemma_pos_candidate_availability", "numerator"))
        assertEquals(0, overall.metric("lemma_pos_candidate_ranking_input", "numerator"))
        assertEquals(1, overall.metric("gold_sense_candidate_availability", "numerator"))
        assertEquals(0, overall.metric("gold_sense_candidate_ranking_input", "numerator"))
    }

    @Test
    fun legacyFieldsAreDiagnosticAndNotSemanticDisplayAccuracy() {
        val gold = legacyGold("C001\tgeneral\tno\tPART\tresolved\tno\tno\t\n")
        val predictions = prediction("C001", meaningId = "no:1", lemma = "no", pos = "PART", gloss = "not")
        val (code, score) = score(gold, predictions, manifest("C001"))
        assertEquals(0, code)
        val overall = score.overall()
        val display = overall["display_contract_conformity"]!!.jsonObject
        assertEquals(false, display["available"]!!.jsonPrimitive.contentOrNull!!.toBoolean())
        assertEquals(JsonNull, display["value"])
        val legacy = overall["legacy_context_string_match"]!!.jsonObject
        assertEquals(true, legacy["diagnostic_only"]!!.jsonPrimitive.contentOrNull!!.toBoolean())
        assertEquals(true, legacy["not_semantic_accuracy"]!!.jsonPrimitive.contentOrNull!!.toBoolean())
        assertEquals(0, legacy["numerator"]!!.jsonPrimitive.contentOrNull!!.toInt())
        val semantic = overall["semantic_adequacy"]!!.jsonObject
        assertEquals(false, semantic["available"]!!.jsonPrimitive.contentOrNull!!.toBoolean())
        assertEquals("not_assessable", semantic["status"]!!.jsonPrimitive.contentOrNull)
        assertEquals(true, score.jsonObject["diagnostic_only"]!!.jsonPrimitive.contentOrNull!!.toBoolean())
        assertEquals("development", score.jsonObject["benchmark_mode"]!!.jsonPrimitive.contentOrNull)
        assertEquals(
            "diagnostic_only",
            score.jsonObject["gold_manifest"]!!.jsonObject["status"]!!.jsonPrimitive.contentOrNull,
        )
    }

    @Test
    fun independentModeRejectsDiagnosticOnlyGold() {
        val gold = contractGold(contractRow("C001", senseId = "vino:1", review = "reviewed"))
        val predictions = prediction("C001", meaningId = "vino:1", lemma = "vino", pos = "NOUN")
        val (code, _) = score(
            gold, predictions, manifest("C001"),
            mode = "independent",
            goldStatus = "diagnostic_only",
            reviewed = false,
            reviewers = listOf("reviewer-1", "reviewer-2"),
        )
        assertEquals(2, code)
    }

    @Test
    fun developmentModeRejectsVerifiedGold() {
        val gold = contractGold(contractRow("C001", senseId = "vino:1", review = "reviewed"))
        val predictions = prediction("C001", meaningId = "vino:1", lemma = "vino", pos = "NOUN")
        val (code, _) = score(
            gold, predictions, manifest("C001"),
            mode = "development",
            goldStatus = "verified",
            reviewed = true,
            reviewers = listOf("reviewer-1", "reviewer-2"),
        )
        assertEquals(2, code)
    }

    @Test
    fun independentModeRequiresTwoNamedReviewers() {
        val gold = contractGold(contractRow("C001", senseId = "vino:1", review = "reviewed"))
        val predictions = prediction("C001", meaningId = "vino:1", lemma = "vino", pos = "NOUN")
        val (code, _) = score(
            gold, predictions, manifest("C001"),
            mode = "independent",
            goldStatus = "verified",
            reviewed = true,
            reviewers = emptyList(),
        )
        assertEquals(2, code)
    }

    @Test
    fun independentModeRejectsSingleReviewer() {
        val gold = contractGold(contractRow("C001", senseId = "vino:1", review = "reviewed"))
        val predictions = prediction("C001", meaningId = "vino:1", lemma = "vino", pos = "NOUN")
        val (code, _) = score(
            gold, predictions, manifest("C001"),
            mode = "independent",
            goldStatus = "verified",
            reviewed = true,
            reviewers = listOf("reviewer-1"),
        )
        assertEquals(2, code)
    }

    @Test
    fun independentModeRequiresReviewedGoldRows() {
        val gold = contractGold(
            contractRow("C001", senseId = "vino:1", review = "agent_draft_needs_english_review"),
        )
        val predictions = prediction("C001", meaningId = "vino:1", lemma = "vino", pos = "NOUN")
        val (code, _) = score(
            gold, predictions, manifest("C001"),
            mode = "independent",
            goldStatus = "verified",
            reviewed = true,
            reviewers = listOf("reviewer-1", "reviewer-2"),
        )
        assertEquals(2, code)
    }

    @Test
    fun resolvedButWrongUsesOnlyApprovedDisplayGoldAndSeparatesAllResolved() {
        val gold = contractGold(
            contractRow("C001", senseId = "vino:1", review = "reviewed"),
            contractRow("C002", senseId = "vino:1", review = "reviewed"),
            contractRow("C003", senseId = "", context = "", display = "", review = "reviewed"),
            contractRow("C004", senseId = "vino:1", review = "reviewed"),
        )
        val predictions = listOf(
            prediction("C001", meaningId = "vino:1", lemma = "vino", pos = "NOUN", gloss = "wine"),
            prediction(
                "C002", meaningId = "vino:1", lemma = "vino", pos = "NOUN",
                gloss = "wine", contextual = "to come",
            ),
            prediction("C003", meaningId = "vino:1", lemma = "vino", pos = "NOUN", gloss = "wine"),
            prediction("C004", result = "MISSING"),
        ).joinToString("\n")
        val (code, score) = score(
            gold, predictions, manifest("C001", "C002", "C003", "C004"),
            mode = "independent",
            goldStatus = "verified",
            reviewed = true,
            reviewers = listOf("reviewer-1", "reviewer-2"),
        )
        assertEquals(0, code)
        val resolvedWrong = score.overall()["resolved_but_wrong"]!!.jsonObject
        assertEquals(3, resolvedWrong.value("all_resolved"))
        assertEquals(2, resolvedWrong.value("resolved_with_approved_display_gold"))
        assertEquals(1, resolvedWrong.value("numerator"))
        assertEquals(2, resolvedWrong.value("denominator"))
        assertEquals(3, score.jsonObject["overall"]!!.jsonObject.outcomes("resolved"))
    }

    @Test
    fun developmentModeNeverPublishesResolvedButWrong() {
        val gold = contractGold(contractRow("C001", senseId = "vino:1"))
        val predictions = prediction(
            "C001", meaningId = "vino:1", lemma = "vino", pos = "NOUN",
            gloss = "wine", contextual = "to come",
        )
        val (code, score) = score(gold, predictions, manifest("C001"))
        assertEquals(0, code)
        val resolvedWrong = score.overall()["resolved_but_wrong"]!!.jsonObject
        assertEquals(1, resolvedWrong.value("all_resolved"))
        assertEquals(0, resolvedWrong.value("resolved_with_approved_display_gold"))
        assertEquals(false, resolvedWrong["available"]!!.jsonPrimitive.contentOrNull!!.toBoolean())
    }

    @Test
    fun rejectsGoldManifestCaseCountMismatch() {
        val gold = contractGold(contractRow("C001", senseId = "vino:1"))
        val predictions = prediction("C001", meaningId = "vino:1", lemma = "vino", pos = "NOUN")
        val (code, _) = score(
            gold, predictions, manifest("C001"),
            caseCountOverride = 2,
        )
        assertEquals(2, code)
    }

    @Test
    fun rejectsUnknownGoldManifestStatus() {
        val gold = contractGold(contractRow("C001", senseId = "vino:1"))
        val predictions = prediction("C001", meaningId = "vino:1", lemma = "vino", pos = "NOUN")
        val (code, _) = score(
            gold, predictions, manifest("C001"),
            goldStatus = "draft",
        )
        assertEquals(2, code)
    }

    @Test
    fun rejectsGoldManifestShaMismatch() {
        val gold = contractGold(contractRow("C001", senseId = "vino:1"))
        val predictions = prediction("C001", meaningId = "vino:1", lemma = "vino", pos = "NOUN")
        val (code, _) = score(
            gold, predictions, manifest("C001"),
            goldShaOverride = "c".repeat(64),
        )
        assertEquals(2, code)
    }

    @Test
    fun rejectsGoldIdentitySwappedBetweenCases() {
        val otherSentence = "Ayer comió algo."
        val cases = manifestOf(
            CaseIdentity("C001", target = "vino", start = 3, end = 7, sentence = defaultSentence),
            CaseIdentity("C002", target = "comió", start = 0, end = 5, sentence = otherSentence),
        )
        val gold = contractGold(
            contractRow(
                "C001", target = "comió", startUtf16 = "0", endUtf16 = "5",
                sentenceHash = sha256(otherSentence.toByteArray()),
                senseId = "vino:1", review = "reviewed",
            ),
            contractRow(
                "C002", target = "vino", startUtf16 = "3", endUtf16 = "7",
                sentenceHash = defaultSentenceSha,
                senseId = "vino:1", review = "reviewed",
            ),
        )
        val predictions = listOf(
            prediction("C001", meaningId = "vino:1", lemma = "vino", pos = "NOUN"),
            prediction("C002", target = "comió", start = 0, meaningId = "vino:1"),
        ).joinToString("\n")
        val (code, _) = score(
            gold, predictions, cases,
            mode = "independent", goldStatus = "verified", reviewed = true,
            reviewers = listOf("reviewer-1", "reviewer-2"),
        )
        assertEquals(2, code)
    }

    @Test
    fun rejectsGoldIdentityMismatchForSameCaseId() {
        val gold = contractGold(
            contractRow("C001", startUtf16 = "4", endUtf16 = "8", review = "reviewed"),
        )
        val predictions = prediction("C001", meaningId = "vino:1")
        val (code, _) = score(
            gold, predictions, manifest("C001"),
            mode = "independent", goldStatus = "verified", reviewed = true,
            reviewers = listOf("reviewer-1", "reviewer-2"),
        )
        assertEquals(2, code)
    }

    @Test
    fun rejectsMissingRequiredGoldIdentity() {
        val gold = contractGold(contractRow("C001", dataset = "", review = "reviewed"))
        val predictions = prediction("C001", meaningId = "vino:1")
        val (code, _) = score(
            gold, predictions, manifest("C001"),
            mode = "independent", goldStatus = "verified", reviewed = true,
            reviewers = listOf("reviewer-1", "reviewer-2"),
        )
        assertEquals(2, code)
    }

    @Test
    fun rejectsMissingCaseCount() {
        val gold = contractGold(contractRow("C001", senseId = "vino:1", review = "reviewed"))
        val predictions = prediction("C001", meaningId = "vino:1")
        val (code, _) = score(
            gold, predictions, manifest("C001"),
            mode = "independent", goldStatus = "verified", reviewed = true,
            reviewers = listOf("reviewer-1", "reviewer-2"),
            includeCaseCount = false,
        )
        assertEquals(2, code)
    }

    @Test
    fun rejectsSenseMappingHashMismatch() {
        val gold = contractGold(contractRow("C001", senseId = "vino:1", review = "reviewed"))
        val predictions = prediction("C001", meaningId = "vino:1")
        val (code, _) = score(
            gold, predictions, manifest("C001"),
            mode = "independent", goldStatus = "verified", reviewed = true,
            reviewers = listOf("reviewer-1", "reviewer-2"),
            mappingShaOverride = "c".repeat(64),
        )
        assertEquals(2, code)
    }

    @Test
    fun rejectsGoldSenseIdWithoutMapping() {
        val gold = contractGold(contractRow("C001", senseId = "vino:1", review = "reviewed"))
        val predictions = prediction("C001", meaningId = "vino:1")
        val (code, _) = score(
            gold, predictions, manifest("C001"),
            mode = "independent", goldStatus = "verified", reviewed = true,
            reviewers = listOf("reviewer-1", "reviewer-2"),
            mapping = null,
            mappingDeclared = false,
        )
        assertEquals(2, code)
    }

    @Test
    fun rejectsDisagreementsWithoutAdjudication() {
        val gold = contractGold(contractRow("C001", senseId = "vino:1", review = "reviewed"))
        val predictions = prediction("C001", meaningId = "vino:1")
        val (code, _) = score(
            gold, predictions, manifest("C001"),
            mode = "independent", goldStatus = "verified", reviewed = true,
            reviewers = listOf("reviewer-1", "reviewer-2"),
            disagreements = true,
        )
        assertEquals(2, code)
    }

    @Test
    fun acceptsAdjudicationEvidenceWhenDisagreementsDeclared() {
        val gold = contractGold(contractRow("C001", senseId = "vino:1", review = "reviewed"))
        val predictions = prediction("C001", meaningId = "vino:1")
        val (code, _) = score(
            gold, predictions, manifest("C001"),
            mode = "independent", goldStatus = "verified", reviewed = true,
            reviewers = listOf("reviewer-1", "reviewer-2"),
            adjudication = "case_id\tresolution\nC001\tupheld\n",
            adjudicationDeclared = true,
            disagreements = true,
        )
        assertEquals(0, code)
    }

    @Test
    fun rejectsDuplicatePredictionIds() {
        val gold = legacyGold("C001\tgeneral\tvino\tNOUN\tresolved\twine\twine\t\n")
        val predictions = listOf(
            prediction("C001", gloss = "wine"),
            prediction("C001", gloss = "wine"),
        ).joinToString("\n")
        assertEquals(2, score(gold, predictions, manifest("C001")).first)
    }

    @Test
    fun rejectsMissingAndExtraPredictionIds() {
        val gold = legacyGold(
            "C001\tgeneral\tvino\tNOUN\tresolved\twine\twine\t\n",
            "C002\tgeneral\tvino\tNOUN\tresolved\twine\twine\t\n",
        )
        assertEquals(2, score(gold, prediction("C001"), manifest("C001", "C002")).first)
        assertEquals(
            2,
            score(
                gold,
                listOf(prediction("C001"), prediction("C002"), prediction("C003")).joinToString("\n"),
                manifest("C001", "C002"),
            ).first,
        )
    }

    @Test
    fun rejectsOffsetInputAndManifestIdentityMismatch() {
        val gold = legacyGold("C001\tgeneral\tvino\tNOUN\tresolved\twine\twine\t\n")
        assertEquals(2, score(gold, prediction("C001", start = 4), manifest("C001")).first)
        assertEquals(2, score(gold, prediction("C001", inputHash = "d".repeat(64)), manifest("C001")).first)
        assertEquals(2, score(gold, prediction("C001", commit = "other-commit"), manifest("C001")).first)
    }

    private fun score(
        gold: String,
        predictions: String,
        manifest: String,
        goldStatus: String = "diagnostic_only",
        reviewed: Boolean = false,
        reviewers: List<String> = listOf("reviewer-1", "reviewer-2"),
        mode: String = "development",
        goldShaOverride: String? = null,
        caseCountOverride: Int? = null,
        includeCaseCount: Boolean = true,
        mapping: String? = if (mode == "independent") defaultMapping else null,
        mappingDeclared: Boolean = mapping != null,
        mappingReviewed: Boolean = true,
        mappingShaOverride: String? = null,
        adjudication: String? = null,
        adjudicationDeclared: Boolean = adjudication != null,
        disagreements: Boolean = adjudicationDeclared,
    ): Pair<Int, JsonObject> {
        val dir = Files.createTempDirectory("linguistic-score-test")
        try {
            val goldPath = dir.resolve("gold.tsv")
            val predictionsPath = dir.resolve("predictions.jsonl")
            val manifestPath = dir.resolve("manifest.json")
            val goldManifestPath = dir.resolve("gold-manifest.json")
            val mappingPath = dir.resolve("sense-mapping.tsv")
            val adjudicationPath = dir.resolve("adjudication.tsv")
            val outputPath = dir.resolve("score.json")
            Files.writeString(goldPath, gold)
            Files.writeString(predictionsPath, predictions + "\n")
            Files.writeString(manifestPath, manifest)
            val mappingSha = mapping?.let {
                Files.writeString(mappingPath, it)
                sha256(mappingPath.toFile().readBytes())
            }
            val adjudicationSha = adjudication?.let {
                Files.writeString(adjudicationPath, it)
                sha256(adjudicationPath.toFile().readBytes())
            }
            Files.writeString(
                goldManifestPath,
                buildJsonObject {
                    put("schema_version", "gold-manifest-v1")
                    put("status", goldStatus)
                    put("reviewed", reviewed)
                    put("gold_sha256", goldShaOverride ?: sha256(goldPath.toFile().readBytes()))
                    if (includeCaseCount) {
                        put(
                            "case_count",
                            caseCountOverride ?: gold.trim().lines().drop(1).count { it.isNotBlank() },
                        )
                    }
                    putJsonArray("reviewers") { reviewers.forEach { add(JsonPrimitive(it)) } }
                    if (mappingDeclared) {
                        putJsonObject("sense_mapping") {
                            put("uri", "fixture:/sense-mapping.tsv")
                            put(
                                "sha256",
                                mappingShaOverride ?: mappingSha
                                    ?: "c".repeat(64),
                            )
                            put("reviewed", mappingReviewed)
                            putJsonArray("reviewers") {
                                add(JsonPrimitive("reviewer-1"))
                                add(JsonPrimitive("reviewer-2"))
                            }
                        }
                    }
                    put("disagreements", disagreements)
                    if (adjudicationDeclared) {
                        putJsonObject("adjudication") {
                            put("reviewer", "adjudicator-1")
                            put("uri", "fixture:/adjudication.tsv")
                            put("sha256", adjudicationSha ?: "d".repeat(64))
                        }
                    }
                }.toString(),
            )
            val args = mutableListOf(
                "--predictions", predictionsPath.toString(),
                "--gold", goldPath.toString(),
                "--gold-manifest", goldManifestPath.toString(),
                "--manifest", manifestPath.toString(),
                "--mode", mode,
                "--output", outputPath.toString(),
            )
            if (mapping != null) args += listOf("--sense-mapping", mappingPath.toString())
            if (adjudication != null) {
                args += listOf("--adjudication", adjudicationPath.toString())
            }
            val code = runScore(
                args.toTypedArray(),
                java.io.PrintStream(java.io.ByteArrayOutputStream()),
                java.io.PrintStream(java.io.ByteArrayOutputStream()),
            )
            val output = if (Files.exists(outputPath)) {
                Json.parseToJsonElement(Files.readString(outputPath)).jsonObject
            } else {
                JsonObject(emptyMap())
            }
            return code to output
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    private fun legacyGold(vararg rows: String): String =
        "id\tcategory\texpected_lemma\texpected_pos\texpected_outcome\t" +
            "expected_lemma_en\texpected_context_en\tacceptable_en\tenglish_review_status\n" +
            rows.joinToString("\n", postfix = "\n")

    private fun contractRow(
        id: String,
        dataset: String = "test",
        target: String = "vino",
        startUtf16: String = "3",
        endUtf16: String = "7",
        sentenceHash: String = defaultSentenceSha,
        category: String = "general",
        lemma: String = "vino",
        pos: String = "NOUN",
        outcome: String = "resolved",
        review: String = "agent_draft_needs_english_review",
        senseId: String = "vino:1",
        senseSourceId: String = "",
        senseSourceVersion: String = "",
        senseLexemeUid: String = "",
        senseIndex: String = "",
        senseLemma: String = "",
        sensePos: String = "",
        context: String = "wine",
        display: String = "wine",
        lemmaGloss: String = "wine",
        form: String = "",
        expression: String = "",
    ): String = listOf(
        id, category, dataset, target, startUtf16, endUtf16, sentenceHash,
        lemma, pos, outcome, review, senseId,
        senseSourceId, senseSourceVersion, senseLexemeUid, senseIndex,
        senseLemma, sensePos, context, display,
        lemmaGloss, form, expression,
    ).joinToString("\t")

    private fun contractGold(vararg rows: String): String =
        "id\tcategory\tdataset\ttarget\ttoken_start_utf16\ttoken_end_utf16\t" +
            "sentence_sha256\texpected_lemma\texpected_pos\texpected_outcome\t" +
            "english_review_status\tgold_sense_id\tgold_sense_source_id\t" +
            "gold_sense_source_version\tgold_sense_lexeme_uid\tgold_sense_index\t" +
            "gold_sense_lemma\tgold_sense_pos\tgold_context_sense\t" +
            "gold_display_gloss\tgold_lemma_gloss\tgold_form_translation\tgold_expression\n" +
            rows.joinToString("\n", postfix = "\n")

    private fun prediction(
        id: String,
        result: String = "RESOLVED",
        target: String = "vino",
        meaningId: String? = null,
        lemma: String = "vino",
        pos: String = "NOUN",
        gloss: String = "wine",
        contextual: String? = null,
        start: Int = 3,
        resourceHash: String = resourceSha,
        inputHash: String = inputSha,
        commit: String = engineCommit,
        sourceId: String = "test",
        sourceVersion: String = "1",
        lexemeUid: String? = null,
        senseIndex: Int? = null,
        trace: List<Triple<String, String, String>>? = null,
        rankingIds: List<String>? = null,
    ): String = buildJsonObject {
        put("case_id", id)
        putJsonObject("target") {
            put("surface_form", target)
            put("normalized_form", target)
            put("dataset", "test")
            put("block_id", "b")
            put("token_start_utf16", start)
            put("token_end_utf16", start + target.length)
        }
        put("result", result)
        putJsonObject("engine") {
            put("version", "test-pack")
            put("commit", commit)
        }
        putJsonObject("resources") {
            listOf("pack", "expressions", "forms", "input").forEach { name ->
                putJsonObject(name) {
                    put("bytes", 1)
                    put("sha256", if (name == "input") inputHash else resourceHash)
                }
            }
        }
        put("selected", if (result == "RESOLVED") buildJsonObject {
            put("meaning_id", meaningId?.let(::JsonPrimitive) ?: JsonNull)
            put("lemma", lemma)
            put("pos", pos.lowercase())
            put("upos", pos)
            put("gloss", gloss)
            put("contextual_gloss", contextual?.let(::JsonPrimitive) ?: JsonNull)
            put("source_id", sourceId)
            put("source_version", sourceVersion)
            put("license_id", "test-only")
            put("lexeme_uid", lexemeUid?.let(::JsonPrimitive) ?: JsonNull)
            put("sense_index", senseIndex?.let(::JsonPrimitive) ?: JsonNull)
        } else JsonNull)
        putJsonArray("alternatives") {}
        if (trace != null) {
            putJsonObject("diagnostics") {
                putJsonArray("retrieved_candidates") {
                    trace.forEach { (meaningId, lemma, pos) ->
                        add(buildJsonObject {
                            put("meaning_id", meaningId)
                            put("form", target)
                            put("lemma", lemma)
                            put("pos", pos)
                            put("upos", pos)
                            put("gloss", gloss)
                            put("source_id", "test")
                            put("source_version", "1")
                            put("license_id", "test-only")
                            put("lexeme_uid", JsonNull)
                            put("sense_index", JsonNull)
                            put("stage", "exact_form")
                        })
                    }
                }
                putJsonArray("ranking_input_ids") {
                    (rankingIds ?: trace.map { it.first }).forEach { add(JsonPrimitive(it)) }
                }
                putJsonArray("ranking_evidence") {}
                put("missing_reason", JsonNull)
                put("error_message", JsonNull)
                put("error_retryable", JsonNull)
            }
        }
    }.toString()

    private data class CaseIdentity(
        val id: String,
        val dataset: String = "test",
        val target: String = "vino",
        val start: Int = 3,
        val end: Int = 7,
        val sentence: String,
    )

    private fun manifest(
        vararg ids: String,
        target: String = "vino",
        start: Int = 3,
        end: Int = 7,
        sentence: String = defaultSentence,
    ): String = manifestOf(
        *ids.map { CaseIdentity(it, target = target, start = start, end = end, sentence = sentence) }
            .toTypedArray(),
    )

    private fun manifestOf(vararg cases: CaseIdentity): String = buildJsonObject {
        put("format_version", "linguistic-harness-manifest-1")
        putJsonObject("input") {
            put("bytes", 1)
            put("sha256", inputSha)
            putJsonArray("cases") {
                cases.forEach { case ->
                    add(buildJsonObject {
                        put("case_id", case.id)
                        put("dataset", case.dataset)
                        put("target", case.target)
                        put("token_start_utf16", case.start)
                        put("token_end_utf16", case.end)
                        put("sentence_sha256", sha256(case.sentence.toByteArray()))
                        put("block_id", "b")
                    })
                }
            }
        }
        putJsonObject("engine") {
            put("version", "test-pack")
            put("commit", engineCommit)
            put("commit_source", "caller_supplied")
            put("commit_verified", false)
        }
        putJsonObject("resources") {
            listOf("pack", "expressions", "forms", "input").forEach { name ->
                putJsonObject(name) {
                    put("bytes", 1)
                    put("sha256", if (name == "input") inputSha else resourceSha)
                }
            }
        }
    }.toString()

    private fun JsonObject.overall(): JsonObject = this["overall"]!!.jsonObject

    private fun JsonObject.overall(name: String): JsonObject = this[name]!!.jsonObject

    private fun JsonObject.metric(name: String, field: String): Int =
        overall(name).value(field)

    private fun JsonObject.outcomes(name: String): Int = overall("outcomes").value(name)

    private fun JsonObject.path(first: String, second: String, field: String): Int =
        overall(first)[second]!!.jsonObject.value(field)

    private fun JsonObject.value(field: String): Int =
        this[field]!!.jsonPrimitive.contentOrNull!!.toInt()

    private fun JsonObject.flag(first: String, second: String): Boolean =
        overall(first)[second]!!.jsonPrimitive.contentOrNull!!.toBoolean()

    private fun JsonObject.pathFlag(first: String, second: String, field: String): Boolean =
        overall(first)[second]!!.jsonObject[field]!!.jsonPrimitive.contentOrNull!!.toBoolean()
}
