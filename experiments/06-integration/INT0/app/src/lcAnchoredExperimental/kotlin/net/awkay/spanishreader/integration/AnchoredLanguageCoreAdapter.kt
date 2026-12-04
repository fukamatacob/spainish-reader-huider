package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.language.contract.ContextualTranslation
import net.awkay.spanishreader.integration.core.language.contract.ContextualTranslations
import net.awkay.spanishreader.integration.core.language.contract.DetectedLexicalUnit
import net.awkay.spanishreader.integration.core.language.contract.DetectedUnitKind
import net.awkay.spanishreader.integration.core.language.contract.LexicalAbsence
import net.awkay.spanishreader.integration.core.language.contract.LexicalDisposition
import net.awkay.spanishreader.integration.core.language.contract.LexicalEngineInfo
import net.awkay.spanishreader.integration.core.language.contract.LexicalIssue
import net.awkay.spanishreader.integration.core.language.contract.LexicalIssueCode
import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupPort
import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupRequest
import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupResult
import net.awkay.spanishreader.integration.core.language.contract.LexicalPart
import net.awkay.spanishreader.integration.core.language.contract.LexicalProvenance
import net.awkay.spanishreader.integration.core.language.contract.LexicalRequestKind
import net.awkay.spanishreader.integration.core.language.contract.LexicalResource
import net.awkay.spanishreader.integration.core.language.contract.LexicalRole
import net.awkay.spanishreader.integration.core.language.contract.LexicalSpan
import net.awkay.spanishreader.integration.core.language.contract.TargetSpanEvidence
import net.awkay.spanishreader.integration.core.model.CanonicalHash

/**
 * LC-READER-EXPERIMENTAL-01 binding of the accepted Anchored Language Core to
 * the existing [LexicalLookupPort].
 *
 * <p>This adapter is a client of the experimental runtime. The public domain
 * contract is unchanged and no legacy dictionary identity is ever fabricated:
 * the result carries only what the anchored engine actually produced.
 *
 * <p>Coordinates. A request carries block-local UTF-16 offsets. The engine works
 * on the sentence-relative context, so the token span is converted by
 * subtracting [LexicalLookupRequest.contextStartInBlock], then validated against
 * the exact context substring before any inference. A missing real tap position
 * is never replaced by an invented coordinate.
 */
class AnchoredLanguageCoreAdapter(
    private val runtime: AnchoredRuntime,
) : LexicalLookupPort {

    /** The result together with the engine observation behind it. */
    data class Evidence(
        val request: LexicalLookupRequest,
        val result: LexicalLookupResult,
        val observation: AnchoredRuntime.Observation?,
    )

    /** The most recent evidence; the experimental Reader block reads this. */
    @Volatile
    var lastEvidence: Evidence? = null
        private set

    override suspend fun analyze(request: LexicalLookupRequest): LexicalLookupResult {
        val evidence = evaluate(request)
        lastEvidence = evidence
        return evidence.result
    }

    private suspend fun evaluate(request: LexicalLookupRequest): Evidence {
        fun rejected(code: LexicalIssueCode, detail: String? = null) = Evidence(
            request,
            LexicalLookupResult(
                request = request,
                disposition = LexicalDisposition.Error(LexicalIssue(code, detail)),
                engine = engine(null),
                detectedUnit = absent(LexicalRole.DETECTION, LexicalAbsence.NOT_REQUESTED),
                contextualTranslations =
                    absent(LexicalRole.CONTEXTUAL_TRANSLATION, LexicalAbsence.NOT_REQUESTED),
                dictionarySenses = absentLexical(LexicalRole.DICTIONARY),
                morphology = absentLexical(LexicalRole.MORPHOLOGY),
                multiword = absentLexical(LexicalRole.MULTIWORD),
            ),
            null,
        )

        // Typed rejections, before any inference.
        if (request.kind != LexicalRequestKind.LEXICAL_TAP) {
            return rejected(LexicalIssueCode.UNSUPPORTED_KIND)
        }
        if (!request.sourceLanguageTag.equals("es", ignoreCase = true) ||
            !request.targetLanguageTag.equals("en", ignoreCase = true)
        ) {
            return rejected(LexicalIssueCode.UNSUPPORTED_LANGUAGE)
        }
        val hint = request.tokenHint ?: return rejected(LexicalIssueCode.TOKEN_HINT_REQUIRED)

        // Block-local -> sentence-relative, validated against the exact substring.
        val start = hint.startUtf16 - request.contextStartInBlock
        val end = hint.endUtf16 - request.contextStartInBlock
        if (start < 0 || end <= start || end > request.contextText.length) {
            return rejected(LexicalIssueCode.INVALID_REQUEST, "Token is outside the context window")
        }
        if (!request.contextText.isUtf16Boundary(start) ||
            !request.contextText.isUtf16Boundary(end)
        ) {
            return rejected(LexicalIssueCode.INVALID_REQUEST, "Token splits a UTF-16 surrogate pair")
        }
        if (request.contextText.substring(start, end) != hint.surface) {
            return rejected(LexicalIssueCode.INVALID_REQUEST, "Token does not match the context text")
        }

        runtime.unavailableReason()?.let {
            return rejected(LexicalIssueCode.RESOURCE_UNAVAILABLE, it)
        }

        val observation = runtime.analyze(request.contextText, start, end, hint.surface)
        return when (observation) {
            is AnchoredRuntime.Observation.Dropped ->
                rejected(LexicalIssueCode.ANALYSIS_FAILED, "Superseded before inference")
            is AnchoredRuntime.Observation.Unavailable ->
                rejected(LexicalIssueCode.RESOURCE_UNAVAILABLE, observation.message).copy(
                    observation = observation)
            is AnchoredRuntime.Observation.Ready -> present(request, observation)
        }
    }

    private fun present(
        request: LexicalLookupRequest,
        observation: AnchoredRuntime.Observation.Ready,
    ): Evidence {
        val value = observation.outcome
        val generation = observation.generation
        val engine = engine(generation)

        val detected = value.detectedForm?.let { form ->
            LexicalPart.Available(
                DetectedLexicalUnit(
                    form = form,
                    kind = DetectedUnitKind.WORD,
                    sourceSegments = spans(value.sourceSegments, request.blockText),
                ),
                provenance(LexicalRole.DETECTION, generation),
            )
        } ?: LexicalPart.Absent(LexicalAbsence.NO_MATCH, provenance(LexicalRole.DETECTION, generation))

        // The anchored engine has no dictionary identity of any kind, so these
        // parts are absent by contract rather than filled with a synthetic sense.
        val dictionary = absentLexical(LexicalRole.DICTIONARY)
        val morphology = absentLexical(LexicalRole.MORPHOLOGY)
        val multiword = absentLexical(LexicalRole.MULTIWORD)

        if (value.status != "OK" || value.primary == null) {
            val abstained = value.status == "ABSTAIN"
            val absence = if (abstained) LexicalAbsence.ABSTAINED else LexicalAbsence.ERROR
            val code = if (abstained) LexicalIssueCode.ABSTAINED else LexicalIssueCode.ENGINE_ERROR
            val disposition = if (abstained) {
                LexicalDisposition.Abstain(LexicalIssue(code, value.reason))
            } else {
                LexicalDisposition.Error(LexicalIssue(code, value.reason))
            }
            return Evidence(
                request,
                LexicalLookupResult(
                    request = request,
                    disposition = disposition,
                    engine = engine,
                    detectedUnit = detected,
                    contextualTranslations = LexicalPart.Absent(
                        absence, provenance(LexicalRole.CONTEXTUAL_TRANSLATION, generation)),
                    dictionarySenses = dictionary,
                    morphology = morphology,
                    multiword = multiword,
                    diagnostics = listOfNotNull(value.reason),
                ),
                observation,
            )
        }

        val targetText = value.targetText ?: ""
        val evidence = TargetSpanEvidence(
            targetText = targetText,
            targetTextHash = CanonicalHash.block(targetText),
            segments = spans(value.targetSegments, targetText),
        )
        val translation = ContextualTranslation(
            text = value.primary,
            provenance = provenance(LexicalRole.CONTEXTUAL_TRANSLATION, generation),
            // No dictionary sense: this engine resolves context, not senses.
            dictionarySenseRef = null,
            targetEvidence = LexicalPart.Available(
                evidence, provenance(LexicalRole.ALIGNMENT, generation)),
        )
        return Evidence(
            request,
            LexicalLookupResult(
                request = request,
                disposition = LexicalDisposition.Selected,
                engine = engine,
                detectedUnit = detected,
                contextualTranslations = LexicalPart.Available(
                    ContextualTranslations(translation, emptyList()),
                    provenance(LexicalRole.CONTEXTUAL_TRANSLATION, generation),
                ),
                dictionarySenses = dictionary,
                morphology = morphology,
                multiword = multiword,
                diagnostics = listOfNotNull(
                    "baseline=${value.baselineStatus}",
                    "attempted=${value.attempted}",
                ),
            ),
            observation,
        )
    }

    private fun engine(generation: String?) = LexicalEngineInfo(
        implementation = IMPLEMENTATION,
        implementationVersion = VERSION,
        supportedKinds = setOf(LexicalRequestKind.LEXICAL_TAP),
        resourceGeneration = generation,
        legacyVersion = null,
    )

    private fun provenance(role: LexicalRole, generation: String? = null) = LexicalProvenance(
        role,
        IMPLEMENTATION,
        VERSION,
        generation?.let { LexicalResource(RESOURCE_ID, it) },
    )

    private fun absent(role: LexicalRole, reason: LexicalAbsence) =
        LexicalPart.Absent(reason, provenance(role))

    private fun absentLexical(role: LexicalRole) =
        absent(role, LexicalAbsence.NOT_REQUESTED)

    private fun spans(raw: List<IntArray>, text: String): List<LexicalSpan> =
        raw.map { LexicalSpan(it[0], it[1], text.substring(it[0], it[1])) }

    private fun String.isUtf16Boundary(offset: Int): Boolean =
        offset == 0 || offset == length ||
            !(this[offset - 1].isHighSurrogate() && this[offset].isLowSurrogate())

    companion object {
        const val IMPLEMENTATION = "anchored-language-core-adapter"
        const val VERSION = "1"
        const val RESOURCE_ID = "simalign-int8"
    }
}
