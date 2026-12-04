package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.language.contract.ContextualTranslations
import net.awkay.spanishreader.integration.core.language.contract.DetectedLexicalUnit
import net.awkay.spanishreader.integration.core.language.contract.DetectedUnitKind
import net.awkay.spanishreader.integration.core.language.contract.LexicalAbsence
import net.awkay.spanishreader.integration.core.language.contract.LexicalDisposition
import net.awkay.spanishreader.integration.core.language.contract.LexicalIssueCode
import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupRequest
import net.awkay.spanishreader.integration.core.language.contract.LexicalPart
import net.awkay.spanishreader.integration.core.language.contract.LexicalRequestKind
import net.awkay.spanishreader.integration.core.language.contract.LexicalSpan
import net.awkay.spanishreader.integration.core.language.contract.ReadOnlyLexicalLookup
import net.awkay.spanishreader.integration.core.language.contract.TargetSpanEvidence
import net.awkay.spanishreader.integration.core.model.CanonicalHash
import net.awkay.spanishreader.integration.core.reader.ReaderTokenizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LC-READER-EXPERIMENTAL-01 R02/R03 contract tests for the experimental adapter.
 *
 * <p>A controlled [AnchoredRuntime] supplies the engine outcome, so the adapter's
 * own behaviour is what is measured: coordinate conversion in both directions,
 * typed rejections, absence handling and the read-only validation gate. No
 * Android API, no ONNX Runtime and no model.
 *
 * <p>Every coordinate assertion is made on the adapter's *output* — the
 * block-local spans and surfaces in the returned [LexicalLookupResult] — not
 * merely on what the runtime received.
 */
class AnchoredAdapterContractTest {

    // ------------------------------------------------------------ coordinates

    @Test
    fun blockLocalTokenIsConvertedToTheContextRange() {
        val block = "Primera frase. La ventana está abierta."
        val request = request(block, "ventana")
        val runtime = FakeRuntime(okOutcome())
        val analysis = runBlockingAnalysis(runtime, request)
        val observation = analysis.observation!!.outcome

        val tokenStart = request.tokenHint!!.startUtf16
        val expectedStart = tokenStart - request.contextStartInBlock
        assertEquals("the token must be converted to the context window",
            expectedStart, runtime.lastStart)
        assertEquals("ventana", request.contextText.substring(runtime.lastStart, runtime.lastEnd))
        assertEquals(expectedStart + "ventana".length, runtime.lastEnd)
        assertEquals("ventana", observation.detectedForm)
    }

    @Test
    fun nonZeroContextStartProducesBlockLocalOutputSpans() {
        val block = "Primera. Segunda. La ventana está abierta."
        val request = request(block, "ventana")
        assertTrue("the fixture must have a non-zero context start", request.contextStartInBlock > 0)
        val runtime = FakeRuntime(okOutcome())
        val result = runBlockingAnalysis(runtime, request).result
        val unit = (result.detectedUnit as LexicalPart.Available).value

        // The runtime reported context-relative spans; the result must be block-local.
        assertEquals(request.tokenHint!!.startUtf16, unit.sourceSegments.single().startUtf16)
        assertEquals(request.tokenHint!!.endUtf16, unit.sourceSegments.single().endUtf16)
        assertEquals("ventana", unit.sourceSegments.single().surface)
        assertEquals("ventana", unit.form)
        assertEquals(DetectedUnitKind.WORD, unit.kind)
        // And it must still be a real slice of the block.
        assertEquals(unit.form, block.substring(
            unit.sourceSegments.single().startUtf16, unit.sourceSegments.single().endUtf16))
    }

    @Test
    fun tokenOnTheWrongContextRangeIsRejectedWithoutInference() {
        val block = "La ventana está abierta."
        val request = request(block, "ventana", shiftHint = 1)
        val runtime = FakeRuntime(okOutcome())
        val result = runBlockingAnalysis(runtime, request).result

        assertEquals(0, runtime.calls.get())
        assertTrue(result.disposition is LexicalDisposition.Error)
        assertEquals(LexicalIssueCode.INVALID_REQUEST,
            (result.disposition as LexicalDisposition.Error).issue.code)
    }

    // ------------------------------------------------------------- rejections

    @Test
    fun selectionKindIsUnsupportedBeforeInference() {
        val runtime = FakeRuntime(okOutcome())
        val request = request("La ventana está abierta.", "ventana").copy(
            kind = LexicalRequestKind.LEXICAL_SELECTION,
            selectedSpan = LexicalSpan(3, 10, "ventana"),
        )
        val result = runBlocking { AnchoredLanguageCoreAdapter(runtime).analyze(request) }
        assertEquals(0, runtime.calls.get())
        assertEquals(LexicalIssueCode.UNSUPPORTED_KIND,
            (result.disposition as LexicalDisposition.Error).issue.code)
    }

    @Test
    fun foreignLanguageIsUnsupportedBeforeInference() {
        val runtime = FakeRuntime(okOutcome())
        val request = request("La ventana está abierta.", "ventana").copy(targetLanguageTag = "fr")
        val result = runBlocking { AnchoredLanguageCoreAdapter(runtime).analyze(request) }
        assertEquals(0, runtime.calls.get())
        assertEquals(LexicalIssueCode.UNSUPPORTED_LANGUAGE,
            (result.disposition as LexicalDisposition.Error).issue.code)
    }

    @Test
    fun unavailableRuntimeIsReportedAsResourceUnavailable() {
        val runtime = FakeRuntime(okOutcome()).apply { unavailable = "assets missing" }
        val result = runBlocking {
            AnchoredLanguageCoreAdapter(runtime).analyze(request("La ventana está abierta.", "ventana"))
        }
        assertEquals(0, runtime.calls.get())
        assertEquals(LexicalIssueCode.RESOURCE_UNAVAILABLE,
            (result.disposition as LexicalDisposition.Error).issue.code)
    }

    // ---------------------------------------------------------------- absence

    @Test
    fun abstainStaysDistinctFromError() {
        val runtime = FakeRuntime(okOutcome().copy(status = "ABSTAIN", primary = null,
            reason = "DISCONTIGUOUS_TARGET_ALIGNMENT"))
        val result = runBlocking {
            AnchoredLanguageCoreAdapter(runtime).analyze(request("La ventana está abierta.", "ventana"))
        }

        val disposition = result.disposition as LexicalDisposition.Abstain
        assertEquals(LexicalIssueCode.ABSTAINED, disposition.issue.code)
        assertEquals("DISCONTIGUOUS_TARGET_ALIGNMENT", disposition.issue.detail)
        val contextual = result.contextualTranslations as LexicalPart.Absent
        assertEquals(LexicalAbsence.ABSTAINED, contextual.reason)
        // A real detected unit is still reported for an abstention.
        val unit = (result.detectedUnit as LexicalPart.Available).value
        assertEquals("ventana", unit.form)
    }

    @Test
    fun engineFailureStaysAnError() {
        val runtime = FakeRuntime(okOutcome().copy(status = "ERROR", primary = null,
            reason = "ALIGNMENT_OR_EXTRACTION_ERROR"))
        val result = runBlocking {
            AnchoredLanguageCoreAdapter(runtime).analyze(request("La ventana está abierta.", "ventana"))
        }
        val disposition = result.disposition as LexicalDisposition.Error
        assertEquals(LexicalIssueCode.ENGINE_ERROR, disposition.issue.code)
        assertEquals(LexicalAbsence.ERROR,
            (result.contextualTranslations as LexicalPart.Absent).reason)
    }

    @Test
    fun noDictionaryIdentityIsEverFabricated() {
        val result = runBlocking {
            AnchoredLanguageCoreAdapter(FakeRuntime(okOutcome()))
                .analyze(request("La ventana está abierta.", "ventana"))
        }

        assertEquals(LexicalAbsence.NOT_REQUESTED,
            (result.dictionarySenses as LexicalPart.Absent).reason)
        assertEquals(LexicalAbsence.NOT_REQUESTED, (result.morphology as LexicalPart.Absent).reason)
        assertEquals(LexicalAbsence.NOT_REQUESTED, (result.multiword as LexicalPart.Absent).reason)

        val translations = (result.contextualTranslations as LexicalPart.Available).value
        assertNull(translations.primary!!.dictionarySenseRef)
    }

    @Test
    fun detectedFormIsTheObservedSurfaceNotACanonicalRewrite() {
        // The engine reports the exact source substring; the adapter must not
        // normalise, lowercase or lemmatise it.
        val runtime = FakeRuntime(okOutcome(detectedForm = "Ventana"))
        val result = runBlocking {
            AnchoredLanguageCoreAdapter(runtime).analyze(request("La Ventana está abierta.", "Ventana"))
        }
        val unit = (result.detectedUnit as LexicalPart.Available).value
        assertEquals("Ventana", unit.form)
    }

    // ---------------------------------------------------------- multiword (R01)

    @Test
    fun multiwordSourceUnitKeepsTheExactSubstringAndSpans() {
        // "a pesar de" is a real U inventory expression. The detected form must be
        // the exact source substring, not a join of normalised tokens.
        val block = "A pesar de todo, la ventana está abierta."
        val tap = block.indexOf("pesar")
        val request = tapRequest(block, "pesar")
        val runtime = FakeRuntime(okOutcome(
            detectedForm = "A pesar de",
            detectedKind = "MULTIWORD",
            selectionStatus = "EXPRESSION_SELECTED",
            sourceSegments = listOf(intArrayOf(0, 10)),
        ))
        val result = runBlockingAnalysis(runtime, request).result
        val unit = (result.detectedUnit as LexicalPart.Available).value

        assertEquals("A pesar de", unit.form)
        assertEquals(DetectedUnitKind.MULTIWORD, unit.kind)
        // One continuous unit: exactly one span covering the whole expression,
        // including the internal spaces.
        assertEquals(1, unit.sourceSegments.size)
        val span = unit.sourceSegments.single()
        assertEquals(0, span.startUtf16)
        assertEquals(10, span.endUtf16)
        assertEquals("A pesar de", span.surface)
        assertEquals(span.surface, block.substring(span.startUtf16, span.endUtf16))
        assertTrue("the tapped word lies inside the one span",
            tap >= span.startUtf16 && tap < span.endUtf16)
    }

    @Test
    fun aSegmentedExpressionIsNotAcceptedAsADiscontinuousUnit() {
        // Per-word segmentation of a continuous expression is not a valid
        // representation: the unit must be one exact span, never a discontinuous
        // list of word segments.
        val block = "A pesar de todo, la ventana está abierta."
        val request = tapRequest(block, "pesar")
        val runtime = FakeRuntime(okOutcome(
            detectedForm = "A pesar de",
            detectedKind = "MULTIWORD",
            sourceSegments = listOf(
                intArrayOf(0, 1),
                intArrayOf(2, 7),
                intArrayOf(8, 10),
            ),
        ))
        val result = runBlockingAnalysis(runtime, request).result
        val disposition = result.disposition as LexicalDisposition.Error
        assertEquals(LexicalIssueCode.INVALID_RESULT, disposition.issue.code)
    }

    @Test
    fun aContinuousSpanThatIsNotTheSourceSubstringIsRejected() {
        // A plausible surface must not be invented for wrong coordinates.
        val block = "A pesar de todo, la ventana está abierta."
        val request = tapRequest(block, "pesar")
        val runtime = FakeRuntime(okOutcome(
            detectedForm = "A pesar de",
            detectedKind = "MULTIWORD",
            sourceSegments = listOf(intArrayOf(0, 15)),
        ))
        val result = runBlockingAnalysis(runtime, request).result
        assertEquals(LexicalIssueCode.INVALID_RESULT,
            (result.disposition as LexicalDisposition.Error).issue.code)
    }

    @Test
    fun sourceSegmentOutsideTheBlockIsRejected() {
        val block = "La ventana está abierta."
        val request = request(block, "ventana")
        val runtime = FakeRuntime(okOutcome(sourceSegments = listOf(intArrayOf(3, 999))))
        val result = runBlockingAnalysis(runtime, request).result
        val disposition = result.disposition as LexicalDisposition.Error
        assertEquals(LexicalIssueCode.INVALID_RESULT, disposition.issue.code)
    }

    @Test
    fun sourceSegmentOutsideTheContextIsRejected() {
        val block = "Primera. Segunda. La ventana está abierta."
        val request = request(block, "ventana")
        // A context-relative segment that starts before the context window begins.
        val runtime = FakeRuntime(okOutcome(sourceSegments = listOf(intArrayOf(-3, 4))))
        val result = runBlockingAnalysis(runtime, request).result
        assertTrue(result.disposition is LexicalDisposition.Error)
    }

    // --------------------------------------------------------- target evidence

    @Test
    fun targetEvidenceCarriesExactOffsetsAndCanonicalHash() {
        val mt = "The window is open."
        val start = mt.indexOf("window")
        val runtime = FakeRuntime(okOutcome().copy(
            primary = "window",
            targetText = mt,
            targetSegments = listOf(intArrayOf(start, start + "window".length)),
        ))
        val analysis = runBlockingAnalysis(runtime,
            request("La ventana está abierta.", "ventana"))

        val translations = (analysis.result.contextualTranslations as LexicalPart.Available).value
        val target = (translations.primary!!.targetEvidence as LexicalPart.Available).value
        assertEquals(mt, target.targetText)
        assertEquals(CanonicalHash.block(mt), target.targetTextHash)
        assertEquals(1, target.segments.size)
        assertEquals("window", target.segments.single().surface)
        assertEquals(start, target.segments.single().startUtf16)
        assertEquals(start + "window".length, target.segments.single().endUtf16)
    }

    @Test
    fun targetSpanOutsideTheTranslatedTextIsRejected() {
        val runtime = FakeRuntime(okOutcome().copy(
            primary = "window",
            targetText = "The window is open.",
            targetSegments = listOf(intArrayOf(4, 999)),
        ))
        val result = runBlockingAnalysis(runtime,
            request("La ventana está abierta.", "ventana")).result
        assertTrue(result.disposition is LexicalDisposition.Error)
        assertEquals(LexicalIssueCode.INVALID_RESULT,
            (result.disposition as LexicalDisposition.Error).issue.code)
    }

    @Test
    fun primaryThatIsNotTheTargetSliceIsRejected() {
        val runtime = FakeRuntime(okOutcome().copy(
            primary = "casement",
            targetText = "The window is open.",
            targetSegments = listOf(intArrayOf(4, 10)),
        ))
        val result = runBlockingAnalysis(runtime,
            request("La ventana está abierta.", "ventana")).result
        assertEquals(LexicalIssueCode.INVALID_RESULT,
            (result.disposition as LexicalDisposition.Error).issue.code)
    }

    // ------------------------------------------------------------- validation

    @Test
    fun resultPassesTheReadOnlyLookupGate() {
        val request = request("La ventana está abierta.", "ventana")
        val validated = runBlocking {
            AnchoredLanguageCoreAdapter(FakeRuntime(okOutcome())).analyzeValidated(request)
        }
        assertTrue("the experimental result must pass the accepted read-only gate, got $validated",
            validated is AnchoredLanguageCoreAdapter.Validated.Projection)
        val projection = (validated as AnchoredLanguageCoreAdapter.Validated.Projection).projection
        assertEquals(LexicalDisposition.Selected, projection.disposition)
    }

    @Test
    fun theReaderPathReturnsTheValidatedProjection() {
        // The value the card renders must be the ReadOnlyLexicalLookup projection,
        // not the raw adapter result.
        val request = request("La ventana está abierta.", "ventana")
        val validated = runBlocking {
            AnchoredLanguageCoreAdapter(FakeRuntime(okOutcome())).analyzeValidated(request)
        }
        val projection = (validated as AnchoredLanguageCoreAdapter.Validated.Projection).projection
        val translation = (projection.contextualTranslations as LexicalPart.Available)
            .value.primary!!
        assertEquals("window", translation.text)
        val unit = (projection.detectedUnit as LexicalPart.Available).value
        assertEquals(3, unit.sourceSegments.single().startUtf16)
        assertEquals("ventana", unit.sourceSegments.single().surface)
    }

    @Test
    fun aDroppedRequestBecomesAnExplicitAnalysisFailure() {
        val runtime = object : AnchoredRuntime {
            override fun unavailableReason(): String? = null
            override suspend fun analyze(
                contextText: String, tapStart: Int, tapEnd: Int, isStillWanted: () -> Boolean,
            ) = AnchoredRuntime.Observation.Dropped
        }
        val result = runBlocking {
            AnchoredLanguageCoreAdapter(runtime).analyze(request("La ventana está abierta.", "ventana"))
        }
        assertEquals(LexicalIssueCode.ANALYSIS_FAILED,
            (result.disposition as LexicalDisposition.Error).issue.code)
    }

    @Test
    fun anInvalidRequestIsRejectedByTheGateBeforeThePort() {
        val runtime = FakeRuntime(okOutcome())
        val invalid = request("La ventana está abierta.", "ventana").copy(blockTextHash = "other")
        val outcome = runBlocking {
            ReadOnlyLexicalLookup(AnchoredLanguageCoreAdapter(runtime)).lookup(invalid)
        }
        assertTrue(outcome is ReadOnlyLexicalLookup.Rejected)
        assertEquals(0, runtime.calls.get())
    }

    // -------------------------------------------------- validation order (R2)

    @Test
    fun aGateRejectionNeverCallsTheRuntime() {
        // Each invalid request is rejected by ReadOnlyLexicalLookup before the
        // request-local port runs; the runtime must therefore see zero calls.
        val runtime = FakeRuntime(okOutcome())
        val adapter = AnchoredLanguageCoreAdapter(runtime)

        // 1. Invalid document identity (the accepted contract requires a
        // non-blank document identity, not a recomputation of the content hash).
        val wrongIdentity = request("La ventana está abierta.", "ventana")
            .copy(documentId = "")
        // 2. Wrong document revision.
        val wrongRevision = request("La ventana está abierta.", "ventana")
            .copy(blocksRevision = 0)
        // 3. Invalid UTF-16 in the hint (splits a surrogate pair).
        val invalidUtf16 = request("La ventana está abierta.", "ventana").let { base ->
            val hint = base.tokenHint!!
            base.copy(tokenHint = LexicalSpan(hint.startUtf16, hint.endUtf16 + 1, hint.surface))
        }
        // 4. Incompatible context.
        val badContext = request("La ventana está abierta.", "ventana")
            .copy(contextText = "otra cosa")
        // 5. Incompatible tap (outside the block).
        val badTap = request("La ventana está abierta.", "ventana").copy(originalTapUtf16 = 999)
        // 6. A selected span on a LEXICAL_TAP request.
        val selectionOnTap = request("La ventana está abierta.", "ventana")
            .copy(selectedSpan = LexicalSpan(3, 10, "ventana"))

        val invalid = listOf(
            "identity" to wrongIdentity,
            "revision" to wrongRevision,
            "utf16" to invalidUtf16,
            "context" to badContext,
            "tap" to badTap,
            "selectionOnTap" to selectionOnTap,
        )
        for ((label, candidate) in invalid) {
            val validated = runBlocking { adapter.analyzeValidated(candidate) }
            assertTrue("$label must be rejected before admission", validated is
                AnchoredLanguageCoreAdapter.Validated.Rejected)
            assertNull("$label must not have run", (validated as
                AnchoredLanguageCoreAdapter.Validated.Rejected).analysis)
        }
        assertEquals("no invalid request may reach the runtime", 0, runtime.calls.get())
    }

    @Test
    fun aValidRequestReachesTheRuntimeExactlyOnce() {
        val runtime = FakeRuntime(okOutcome())
        val validated = runBlocking {
            AnchoredLanguageCoreAdapter(runtime)
                .analyzeValidated(request("La ventana está abierta.", "ventana"))
        }
        assertTrue(validated is AnchoredLanguageCoreAdapter.Validated.Projection)
        assertEquals("a valid request runs exactly once", 1, runtime.calls.get())
    }

    @Test
    fun theProjectionIsBuiltFromTheValidatedResultNotFromASecondEvaluation() {
        // The runtime is consulted once; the displayed projection is the object
        // the accepted gate validated, and the observation belongs to it.
        val runtime = FakeRuntime(okOutcome())
        val validated = runBlocking {
            AnchoredLanguageCoreAdapter(runtime)
                .analyzeValidated(request("La ventana está abierta.", "ventana"))
        } as AnchoredLanguageCoreAdapter.Validated.Projection
        assertEquals(1, runtime.calls.get())
        assertEquals(validated.analysis.result.disposition, validated.projection.disposition)
        assertEquals("window", (validated.projection.contextualTranslations as
            LexicalPart.Available).value.primary!!.text)
        assertNotNull(validated.analysis.observation)
    }

    @Test
    fun invalidRequestIsAlsoRejectedBeforeInferenceByTheAdapter() {
        val runtime = FakeRuntime(okOutcome())
        val invalid = request("La ventana está abierta.", "ventana").copy(blockTextHash = "other")
        val validated = runBlocking {
            AnchoredLanguageCoreAdapter(runtime).analyzeValidated(invalid)
        }
        assertTrue(validated is AnchoredLanguageCoreAdapter.Validated.Rejected)
        assertEquals(0, runtime.calls.get())
    }

    // ---------------------------------------------------------------- unicode

    @Test
    fun nfdTextWithCombiningMarksKeepsExactSlices() {
        val raw = "CAFE\u0301"
        val block = "🙂 $raw."
        val runtime = FakeRuntime(okOutcome(
            detectedForm = raw,
            sourceSegments = listOf(intArrayOf(3, 8)),
        ))
        val request = request(block, raw)
        val analysis = runBlockingAnalysis(runtime, request)
        val unit = (analysis.result.detectedUnit as LexicalPart.Available).value

        assertEquals(raw, request.contextText.substring(runtime.lastStart, runtime.lastEnd))
        assertEquals("the output form must preserve the combining sequence", raw, unit.form)
        assertEquals(3, unit.sourceSegments.single().startUtf16)
        assertEquals(8, unit.sourceSegments.single().endUtf16)
        assertEquals(raw, block.substring(3, 8))
    }

    @Test
    fun supplementaryCharactersKeepUtf16Bounds() {
        val block = "🙂 café abierto"
        val runtime = FakeRuntime(okOutcome(
            detectedForm = "café",
            sourceSegments = listOf(intArrayOf(3, 7)),
        ))
        val request = request(block, "café")
        val analysis = runBlockingAnalysis(runtime, request)
        val unit = (analysis.result.detectedUnit as LexicalPart.Available).value

        assertEquals("café", request.contextText.substring(runtime.lastStart, runtime.lastEnd))
        assertEquals(3, request.tokenHint!!.startUtf16)
        assertEquals(3, unit.sourceSegments.single().startUtf16)
        assertEquals(7, unit.sourceSegments.single().endUtf16)
        assertEquals("café", unit.form)
    }

    @Test
    fun supplementaryCharacterInsideATokenDoesNotSplitASurrogatePair() {
        // The token itself carries a supplementary character (a Deseret letter,
        // which is a real word character); both ends must stay on code-point
        // boundaries in the output.
        val block = "El \uD801\uDC37 ladra."
        val token = "\uD801\uDC37"
        val request = tapRequest(block, token)
        val runtime = FakeRuntime(okOutcome(
            detectedForm = token,
            sourceSegments = listOf(intArrayOf(3, 5)),
        ).copy(
            primary = "he",
            targetText = "He barks.",
            targetSegments = listOf(intArrayOf(0, 2)),
        ))
        val result = runBlockingAnalysis(runtime, request).result
        val unit = (result.detectedUnit as LexicalPart.Available).value
        assertEquals(token, unit.form)
        assertEquals(3, unit.sourceSegments.single().startUtf16)
        assertEquals(5, unit.sourceSegments.single().endUtf16)
        assertEquals(token, block.substring(3, 5))
    }

    // ---------------------------------------------------------------- helpers

    private fun runBlockingAnalysis(
        runtime: AnchoredRuntime,
        request: LexicalLookupRequest,
    ): AnchoredLanguageCoreAdapter.Analysis = runBlocking {
        AnchoredLanguageCoreAdapter(runtime).analyzeDetailed(request)
    }

    private fun <T> runBlocking(block: suspend () -> T): T = kotlinx.coroutines.runBlocking { block() }

    private fun request(block: String, text: String, shiftHint: Int = 0): LexicalLookupRequest {
        val base = tapRequest(block, text)
        if (shiftHint == 0) return base
        val hint = requireNotNull(base.tokenHint)
        return base.copy(tokenHint = LexicalSpan(
            hint.startUtf16 + shiftHint, hint.endUtf16 + shiftHint, hint.surface))
    }

    private fun tapRequest(block: String, text: String): LexicalLookupRequest {
        val factory = LexicalLookupRequestFactory(ReaderDocumentIdentity("doc", "hash", "0.2", 1))
        val token = ReaderTokenizer.tokenize(0, block).single { it.text == text }
        return requireNotNull(factory.tapRequest("block", block, token))
    }

    private fun okOutcome(
        segment: IntArray = intArrayOf(3, 10),
        sourceSegments: List<IntArray> = listOf(segment),
        detectedForm: String = "ventana",
        detectedKind: String = "WORD",
        selectionStatus: String = "TAP_ONLY",
    ) = AnchoredRuntime.Outcome(
        status = "OK",
        reason = null,
        detectedForm = detectedForm,
        detectedKind = detectedKind,
        selectionStatus = selectionStatus,
        sourceSegments = sourceSegments,
        primary = "window",
        targetText = "The window is open.",
        targetSegments = listOf(intArrayOf(4, 10)),
        baselineStatus = "OK",
        baselinePrimary = "window",
        attempted = true,
        changedPrimary = false,
    )

    private class FakeRuntime(private val outcome: AnchoredRuntime.Outcome) : AnchoredRuntime {
        val calls = java.util.concurrent.atomic.AtomicInteger()
        @Volatile var lastStart = -1
        @Volatile var lastEnd = -1
        @Volatile var unavailable: String? = null

        override fun unavailableReason(): String? = unavailable

        override suspend fun analyze(
            contextText: String, tapStart: Int, tapEnd: Int, isStillWanted: () -> Boolean,
        ): AnchoredRuntime.Observation {
            calls.incrementAndGet()
            lastStart = tapStart
            lastEnd = tapEnd
            // Mimic the engine: a context-relative segment is reported as given.
            return AnchoredRuntime.Observation.Ready(outcome, "test-generation")
        }
    }
}
