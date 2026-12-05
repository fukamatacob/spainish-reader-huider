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
import net.awkay.spanishreader.integration.core.language.contract.ReadOnlyLexicalLookup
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
 *
 * <p>Result locality. Every call returns a self-contained [Analysis]; the
 * adapter keeps no mutable "last result" that a Reader could read after another
 * request has already replaced it.
 */
class AnchoredLanguageCoreAdapter(
    private val runtime: AnchoredRuntime,
) : LexicalLookupPort {

    /** One immutable result and, when it ran, the engine observation behind it. */
    data class Analysis(
        val request: LexicalLookupRequest,
        val result: LexicalLookupResult,
        val observation: AnchoredRuntime.Observation.Ready?,
        /** True when validation rejected the request before inference. */
        val rejected: Boolean = false,
    )

    /**
     * The validated projection, or the rejection that prevented it.
     *
     * <p>[Rejected] carries an analysis only when the request was admitted and the
     * *result* was rejected; a request rejected before admission never ran.
     */
    sealed interface Validated {
        data class Projection(
            val analysis: Analysis,
            val projection: ReadOnlyLexicalLookup.Projection,
        ) : Validated

        data class Rejected(
            val request: LexicalLookupRequest,
            val issue: LexicalIssue,
            val analysis: Analysis? = null,
        ) : Validated
    }

    override suspend fun analyze(request: LexicalLookupRequest): LexicalLookupResult =
        evaluate(request).result

    /**
     * Evaluate one request and return its own immutable result.
     *
     * <p>This is the only entry point for the Reader: no shared mutable state is
     * read back afterwards.
     */
    suspend fun analyzeDetailed(request: LexicalLookupRequest): Analysis = evaluate(request)

    /**
     * Evaluate and validate through the accepted [ReadOnlyLexicalLookup] gate.
     *
     * <p>The Reader path always uses this; a projection returned here is the value
     * the card displays, never an unvalidated intermediate.
     */
    suspend fun analyzeValidated(
        request: LexicalLookupRequest,
        isStillWanted: () -> Boolean = { true },
    ): Validated {
        // The accepted validator owns the decision. Evaluation happens only when
        // ReadOnlyLexicalLookup calls this request-local port, i.e. after the
        // request passed its own validation; no result is pre-computed and handed
        // to the gate. The analysis is retained only for the request that produced
        // it, so the card can show the observation next to the same projection.
        var analysis: Analysis? = null
        val port = object : LexicalLookupPort {
            override suspend fun analyze(request: LexicalLookupRequest): LexicalLookupResult {
                val produced = evaluate(request, isStillWanted)
                analysis = produced
                return produced.result
            }
        }
        return when (val outcome = ReadOnlyLexicalLookup(port).lookup(request)) {
            is ReadOnlyLexicalLookup.Projection ->
                Validated.Projection(requireNotNull(analysis), outcome)
            is ReadOnlyLexicalLookup.Rejected ->
                Validated.Rejected(request, outcome.issue, analysis)
        }
    }

    private suspend fun evaluate(
        request: LexicalLookupRequest,
        isStillWanted: () -> Boolean = { true },
    ): Analysis {
        fun rejected(code: LexicalIssueCode, detail: String? = null): Analysis = Analysis(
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
            rejected = true,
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

        // The request itself is validated before inference. The Reader path also
        // runs the accepted ReadOnlyLexicalLookup gate; this keeps a direct call
        // to the port from skipping that validation.
        if (request.blockText.isEmpty() ||
            CanonicalHash.block(request.blockText) != request.blockTextHash
        ) {
            return rejected(LexicalIssueCode.INVALID_REQUEST, "Block text hash mismatch")
        }
        if (request.contextStartInBlock < 0 ||
            request.contextStartInBlock + request.contextText.length > request.blockText.length ||
            !request.blockText.regionMatches(
                request.contextStartInBlock, request.contextText, 0, request.contextText.length)
        ) {
            return rejected(LexicalIssueCode.INVALID_REQUEST, "Invalid block context")
        }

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

        val observation = runtime.analyze(request.contextText, start, end, isStillWanted)
        return when (observation) {
            is AnchoredRuntime.Observation.Dropped ->
                rejected(LexicalIssueCode.ANALYSIS_FAILED, "Superseded before inference")
            is AnchoredRuntime.Observation.Unavailable ->
                rejected(LexicalIssueCode.RESOURCE_UNAVAILABLE, observation.message)
            is AnchoredRuntime.Observation.Ready -> present(request, observation)
        }
    }

    private fun present(
        request: LexicalLookupRequest,
        observation: AnchoredRuntime.Observation.Ready,
    ): Analysis {
        val value = observation.outcome
        val generation = observation.generation
        val engine = engine(generation)

        // The detected unit is projected from the engine's *context-relative*
        // source span, converted back to block-local coordinates. Both the
        // surface and every segment must be exact slices of the source text; a
        // plausible-looking surface for inconsistent coordinates is not created.
        val projection = projectSource(request, value, generation)

        // The anchored engine has no dictionary identity of any kind, so these
        // parts are absent by contract rather than filled with a synthetic sense.
        val dictionary = absentLexical(LexicalRole.DICTIONARY)
        val morphology = absentLexical(LexicalRole.MORPHOLOGY)
        val multiword = absentLexical(LexicalRole.MULTIWORD)

        if (projection.error != null) {
            return Analysis(
                request,
                LexicalLookupResult(
                    request = request,
                    disposition = LexicalDisposition.Error(
                        LexicalIssue(LexicalIssueCode.INVALID_RESULT, projection.error)),
                    engine = engine,
                    detectedUnit = LexicalPart.Absent(
                        LexicalAbsence.ERROR, provenance(LexicalRole.DETECTION, generation)),
                    contextualTranslations = LexicalPart.Absent(
                        LexicalAbsence.ERROR,
                        provenance(LexicalRole.CONTEXTUAL_TRANSLATION, generation)),
                    dictionarySenses = dictionary,
                    morphology = morphology,
                    multiword = multiword,
                ),
                observation,
            )
        }

        val detected = projection.unit
            ?.let {
                LexicalPart.Available(it, provenance(LexicalRole.DETECTION, generation))
            }
            ?: LexicalPart.Absent(
                LexicalAbsence.NO_MATCH, provenance(LexicalRole.DETECTION, generation))

        if (value.status != "OK" || value.primary == null) {
            val abstained = value.status == "ABSTAIN"
            val absence = if (abstained) LexicalAbsence.ABSTAINED else LexicalAbsence.ERROR
            val code = if (abstained) LexicalIssueCode.ABSTAINED else LexicalIssueCode.ENGINE_ERROR
            val disposition = if (abstained) {
                LexicalDisposition.Abstain(LexicalIssue(code, value.reason))
            } else {
                LexicalDisposition.Error(LexicalIssue(code, value.reason))
            }
            return Analysis(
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
                    diagnostics = listOfNotNull(value.reason, "selection=${value.selectionStatus}"),
                ),
                observation,
            )
        }

        val target = projectTarget(value)
        if (target.error != null) {
            return Analysis(
                request,
                LexicalLookupResult(
                    request = request,
                    disposition = LexicalDisposition.Error(
                        LexicalIssue(LexicalIssueCode.INVALID_RESULT, target.error)),
                    engine = engine,
                    detectedUnit = detected,
                    contextualTranslations = LexicalPart.Absent(
                        LexicalAbsence.ERROR,
                        provenance(LexicalRole.CONTEXTUAL_TRANSLATION, generation)),
                    dictionarySenses = dictionary,
                    morphology = morphology,
                    multiword = multiword,
                ),
                observation,
            )
        }

        val primaryText = value.primary
        if (!value.targetText.isNullOrEmpty() &&
            !value.targetText.substring(target.start, target.end).equals(primaryText)
        ) {
            // The returned primary must be the exact target substring the
            // evidence points at, not a separately generated string.
            return Analysis(
                request,
                LexicalLookupResult(
                    request = request,
                    disposition = LexicalDisposition.Error(
                        LexicalIssue(LexicalIssueCode.INVALID_RESULT,
                            "Primary translation does not match the target span")),
                    engine = engine,
                    detectedUnit = detected,
                    contextualTranslations = LexicalPart.Absent(
                        LexicalAbsence.ERROR,
                        provenance(LexicalRole.CONTEXTUAL_TRANSLATION, generation)),
                    dictionarySenses = dictionary,
                    morphology = morphology,
                    multiword = multiword,
                ),
                observation,
            )
        }

        val evidence = TargetSpanEvidence(
            targetText = value.targetText ?: "",
            targetTextHash = CanonicalHash.block(value.targetText ?: ""),
            segments = listOf(LexicalSpan(target.start, target.end, primaryText)),
        )
        val translation = ContextualTranslation(
            text = primaryText,
            provenance = provenance(LexicalRole.CONTEXTUAL_TRANSLATION, generation),
            // No dictionary sense: this engine resolves context, not senses.
            dictionarySenseRef = null,
            targetEvidence = LexicalPart.Available(
                evidence, provenance(LexicalRole.ALIGNMENT, generation)),
        )
        return Analysis(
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
                    "selection=${value.selectionStatus}",
                ),
            ),
            observation,
        )
    }

    private class SourceProjection(
        val unit: DetectedLexicalUnit?,
        val error: String? = null,
    )

    /**
     * Convert the engine's context-relative detected span back to block-local
     * coordinates and prove it is an exact slice of the block text.
     */
    private fun projectSource(
        request: LexicalLookupRequest,
        value: AnchoredRuntime.Outcome,
        generation: String?,
    ): SourceProjection {
        val form = value.detectedForm ?: return SourceProjection(null)
        val spans = value.sourceSegments
        // A U-LONGEST expression is one continuous source unit. The engine reports
        // its single exact span; the individual token indices are used only for
        // alignment and never become a discontinuous unit here.
        if (spans.size != 1 || spans.single().size != 2) {
            return SourceProjection(null, "A continuous source unit needs exactly one span")
        }
        val relativeStart = spans.single()[0]
        val relativeEnd = spans.single()[1]
        if (relativeStart < 0 || relativeEnd <= relativeStart ||
            relativeEnd > request.contextText.length
        ) {
            return SourceProjection(null, "Source span is outside the context")
        }
        if (!request.contextText.isUtf16Boundary(relativeStart) ||
            !request.contextText.isUtf16Boundary(relativeEnd)
        ) {
            return SourceProjection(null, "Source span splits a UTF-16 surrogate pair")
        }
        val start = relativeStart + request.contextStartInBlock
        val end = relativeEnd + request.contextStartInBlock
        if (end > request.blockText.length) {
            return SourceProjection(null, "Source span is outside the block")
        }
        // The detected form must be the exact source substring, including the
        // original spaces and punctuation — never a token join.
        if (request.blockText.substring(start, end) != form) {
            return SourceProjection(null, "Detected form does not match the source span")
        }
        val kind = when (value.detectedKind) {
            "MULTIWORD" -> DetectedUnitKind.MULTIWORD
            "WORD" -> DetectedUnitKind.WORD
            else -> DetectedUnitKind.WORD
        }
        return SourceProjection(
            DetectedLexicalUnit(form, kind, listOf(LexicalSpan(start, end, form))))
    }

    private class TargetProjection(
        val start: Int,
        val end: Int,
        val error: String? = null,
    )

    /** Validate the target span against the target text it claims. */
    private fun projectTarget(value: AnchoredRuntime.Outcome): TargetProjection {
        val text = value.targetText ?: return TargetProjection(0, 0, "Target text is missing")
        val segments = value.targetSegments
        if (segments.size != 1 || segments.single().size != 2) {
            return TargetProjection(0, 0, "Target evidence must be one segment")
        }
        val start = segments.single()[0]
        val end = segments.single()[1]
        if (start < 0 || end <= start || end > text.length) {
            return TargetProjection(0, 0, "Target span is outside the translated text")
        }
        if (!text.isUtf16Boundary(start) || !text.isUtf16Boundary(end)) {
            return TargetProjection(0, 0, "Target span splits a UTF-16 surrogate pair")
        }
        return TargetProjection(start, end)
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

    private fun String.isUtf16Boundary(offset: Int): Boolean =
        offset == 0 || offset == length ||
            !(this[offset - 1].isHighSurrogate() && this[offset].isLowSurrogate())

    companion object {
        const val IMPLEMENTATION = "anchored-language-core-adapter"
        const val VERSION = "3"
        const val RESOURCE_ID = "anchored-simalign-int8-u-inventory"
    }
}
