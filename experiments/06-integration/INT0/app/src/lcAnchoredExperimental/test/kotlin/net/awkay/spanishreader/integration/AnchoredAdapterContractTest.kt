package net.awkay.spanishreader.integration

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.language.contract.ContextualTranslations
import net.awkay.spanishreader.integration.core.language.contract.DetectedLexicalUnit
import net.awkay.spanishreader.integration.core.language.contract.DetectedUnitKind
import net.awkay.spanishreader.integration.core.language.contract.DictionarySenses
import net.awkay.spanishreader.integration.core.language.contract.LexicalAbsence
import net.awkay.spanishreader.integration.core.language.contract.LexicalDisposition
import net.awkay.spanishreader.integration.core.language.contract.LexicalIssueCode
import net.awkay.spanishreader.integration.core.language.contract.LexicalPart
import net.awkay.spanishreader.integration.core.language.contract.LexicalRequestKind
import net.awkay.spanishreader.integration.core.language.contract.LexicalSpan
import net.awkay.spanishreader.integration.core.language.contract.ReadOnlyLexicalLookup
import net.awkay.spanishreader.integration.core.language.contract.TargetSpanEvidence
import net.awkay.spanishreader.integration.core.reader.ReaderTokenizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LC-READER-EXPERIMENTAL-01 contract tests for the experimental adapter.
 *
 * <p>A controlled [AnchoredRuntime] supplies the engine outcome, so the adapter's
 * own behaviour is what is measured: coordinate conversion, typed rejections,
 * absence handling and the read-only validation gate. No Android API, no ONNX
 * Runtime and no model.
 */
class AnchoredAdapterContractTest {

    // ------------------------------------------------------------ coordinates

    @Test
    fun blockLocalTokenIsConvertedToTheContextRange() {
        val block = "Primera frase. La ventana está abierta."
        val request = request(block, "ventana")
        val runtime = FakeRuntime(okOutcome())
        val evidence = requireNotNull(adapter(runtime).lastEvidenceAfter(request))
        val observation = evidence.observation as AnchoredRuntime.Observation.Ready

        val tokenStart = request.tokenHint!!.startUtf16
        val expectedStart = tokenStart - request.contextStartInBlock
        assertEquals("the token must be converted to the context window", expectedStart.toLong(),
            runtime.lastStart.toLong())
        assertEquals("ventana",
            request.contextText.substring(runtime.lastStart, runtime.lastEnd))
        assertEquals(expectedStart + "ventana".length, runtime.lastEnd)
        assertEquals("ventana", observation.outcome.detectedForm ?: "ventana")
    }

    @Test
    fun nonZeroContextStartIsHonoured() {
        val block = "Primera. Segunda. La ventana está abierta."
        val request = request(block, "ventana")
        assertTrue("the fixture must have a non-zero context start",
            request.contextStartInBlock > 0)
        val runtime = FakeRuntime(okOutcome())
        adapter(runtime).lastEvidenceAfter(request)
        assertEquals((request.tokenHint!!.startUtf16 - request.contextStartInBlock).toLong(),
            runtime.lastStart.toLong())
    }

    @Test
    fun tokenOnTheWrongContextRangeIsRejectedWithoutInference() = runBlocking {
        val block = "La ventana está abierta."
        val request = request(block, "ventana", shiftHint = 1)
        val runtime = FakeRuntime(okOutcome())
        val result = adapter(runtime).analyze(request)

        assertEquals(0, runtime.calls.get())
        assertTrue(result.disposition is LexicalDisposition.Error)
        assertEquals(LexicalIssueCode.INVALID_REQUEST,
            (result.disposition as LexicalDisposition.Error).issue.code)
    }

    // ------------------------------------------------------------- rejections

    @Test
    fun selectionKindIsUnsupportedBeforeInference() = runBlocking {
        val runtime = FakeRuntime(okOutcome())
        val request = request("La ventana está abierta.", "ventana").copy(
            kind = LexicalRequestKind.LEXICAL_SELECTION,
            selectedSpan = LexicalSpan(3, 10, "ventana"),
        )
        val result = AnchoredLanguageCoreAdapter(runtime).analyze(request)
        assertEquals(0, runtime.calls.get())
        assertEquals(LexicalIssueCode.UNSUPPORTED_KIND,
            (result.disposition as LexicalDisposition.Error).issue.code)
    }

    @Test
    fun foreignLanguageIsUnsupportedBeforeInference() = runBlocking {
        val runtime = FakeRuntime(okOutcome())
        val request = request("La ventana está abierta.", "ventana").copy(
            targetLanguageTag = "fr")
        val result = AnchoredLanguageCoreAdapter(runtime).analyze(request)
        assertEquals(0, runtime.calls.get())
        assertEquals(LexicalIssueCode.UNSUPPORTED_LANGUAGE,
            (result.disposition as LexicalDisposition.Error).issue.code)
    }

    @Test
    fun unavailableRuntimeIsReportedAsResourceUnavailable() = runBlocking {
        val runtime = FakeRuntime(okOutcome()).apply { unavailable = "assets missing" }
        val result = AnchoredLanguageCoreAdapter(runtime).analyze(
            request("La ventana está abierta.", "ventana"))
        assertEquals(0, runtime.calls.get())
        assertEquals(LexicalIssueCode.RESOURCE_UNAVAILABLE,
            (result.disposition as LexicalDisposition.Error).issue.code)
    }

    // ---------------------------------------------------------------- absence

    @Test
    fun abstainStaysDistinctFromError() = runBlocking {
        val runtime = FakeRuntime(okOutcome().copy(status = "ABSTAIN", primary = null,
            reason = "DISCONTIGUOUS_TARGET_ALIGNMENT"))
        val result = AnchoredLanguageCoreAdapter(runtime).analyze(
            request("La ventana está abierta.", "ventana"))

        val disposition = result.disposition as LexicalDisposition.Abstain
        assertEquals(LexicalIssueCode.ABSTAINED, disposition.issue.code)
        val contextual = result.contextualTranslations as LexicalPart.Absent
        assertEquals(LexicalAbsence.ABSTAINED, contextual.reason)
    }

    @Test
    fun engineFailureStaysAnError() = runBlocking {
        val runtime = FakeRuntime(okOutcome().copy(status = "ERROR", primary = null,
            reason = "ALIGNMENT_OR_EXTRACTION_ERROR"))
        val result = AnchoredLanguageCoreAdapter(runtime).analyze(
            request("La ventana está abierta.", "ventana"))
        val disposition = result.disposition as LexicalDisposition.Error
        assertEquals(LexicalIssueCode.ENGINE_ERROR, disposition.issue.code)
        assertEquals(LexicalAbsence.ERROR,
            (result.contextualTranslations as LexicalPart.Absent).reason)
    }

    @Test
    fun noDictionaryIdentityIsEverFabricated() = runBlocking {
        val result = AnchoredLanguageCoreAdapter(FakeRuntime(okOutcome())).analyze(
            request("La ventana está abierta.", "ventana"))

        assertEquals("no dictionary senses may be invented",
            LexicalAbsence.NOT_REQUESTED,
            (result.dictionarySenses as LexicalPart.Absent).reason)
        assertEquals("no morphology may be invented",
            LexicalAbsence.NOT_REQUESTED,
            (result.morphology as LexicalPart.Absent).reason)
        assertEquals("no multiword may be invented",
            LexicalAbsence.NOT_REQUESTED,
            (result.multiword as LexicalPart.Absent).reason)

        val translations = (result.contextualTranslations as LexicalPart.Available).value
        val primary = requireNotNull(translations.primary)
        assertNull("an anchored result must not claim a sense reference",
            primary.dictionarySenseRef)
    }

    @Test
    fun detectedFormIsTheObservedSurfaceNotACanonicalRewrite() = runBlocking {
        val runtime = FakeRuntime(okOutcome().copy(detectedForm = "ventanas"))
        val result = AnchoredLanguageCoreAdapter(runtime).analyze(
            request("La ventana está abierta.", "ventana"))
        val unit = (result.detectedUnit as LexicalPart.Available).value
        assertEquals("ventanas", unit.form)
    }

    // --------------------------------------------------------- target evidence

    @Test
    fun targetEvidenceCarriesExactOffsetsAndCanonicalHash() = runBlocking {
        val mt = "The window is open."
        val start = mt.indexOf("window")
        val runtime = FakeRuntime(okOutcome().copy(
            primary = "window",
            targetText = mt,
            targetSegments = listOf(intArrayOf(start, start + "window".length)),
        ))
        val evidence = requireNotNull(adapter(runtime).lastEvidenceAfter(
            request("La ventana está abierta.", "ventana")))

        val translations = (evidence.result.contextualTranslations as LexicalPart.Available).value
        val target = ((translations.primary!!.targetEvidence) as LexicalPart.Available).value
        assertEquals(mt, target.targetText)
        assertEquals(net.awkay.spanishreader.integration.core.model.CanonicalHash.block(mt),
            target.targetTextHash)
        assertEquals(1, target.segments.size)
        assertEquals("window", target.segments.single().surface)
        assertEquals(start, target.segments.single().startUtf16)
        assertEquals(start + "window".length, target.segments.single().endUtf16)
    }

    // ------------------------------------------------------------- validation

    @Test
    fun resultPassesTheReadOnlyLookupGate() = runBlocking {
        val request = request("La ventana está abierta.", "ventana")
        val validated = ReadOnlyLexicalLookup(AnchoredLanguageCoreAdapter(FakeRuntime(okOutcome())))
            .lookup(request)
        assertTrue("the experimental result must pass the accepted read-only gate, got $validated",
            validated is ReadOnlyLexicalLookup.Projection)
        val projection = validated as ReadOnlyLexicalLookup.Projection
        assertEquals(LexicalDisposition.Selected, projection.disposition)
    }

    @Test
    fun aDroppedRequestBecomesAnExplicitAnalysisFailure() = runBlocking {
        // A superseded request never runs, and says so instead of returning a result.
        val runtime = object : AnchoredRuntime {
            override fun unavailableReason(): String? = null
            override suspend fun analyze(
                contextText: String, relativeStart: Int, relativeEnd: Int, hintSurface: String,
            ) = AnchoredRuntime.Observation.Dropped
        }
        val result = AnchoredLanguageCoreAdapter(runtime)
            .analyze(request("La ventana está abierta.", "ventana"))
        val disposition = result.disposition as LexicalDisposition.Error
        assertEquals(LexicalIssueCode.ANALYSIS_FAILED, disposition.issue.code)
    }

    @Test
    fun anInvalidRequestIsRejectedByTheGateBeforeThePort() = runBlocking {
        val runtime = FakeRuntime(okOutcome())
        val invalid = request("La ventana está abierta.", "ventana").copy(blockTextHash = "other")
        val outcome = ReadOnlyLexicalLookup(AnchoredLanguageCoreAdapter(runtime)).lookup(invalid)
        assertTrue(outcome is ReadOnlyLexicalLookup.Rejected)
        assertEquals(0, runtime.calls.get())
    }

    // ---------------------------------------------------------------- unicode

    @Test
    fun nfdTextWithCombiningMarksKeepsExactSlices() {
        val raw = "CAFE\u0301"
        val block = "🙂 $raw."
        val runtime = FakeRuntime(okOutcome(intArrayOf(3, 8)))
        val request = request(block, raw)
        val evidence = adapter(runtime).lastEvidenceAfter(request)
        assertNotNull(evidence)
        assertEquals(raw, request.contextText.substring(runtime.lastStart, runtime.lastEnd))
    }

    @Test
    fun supplementaryCharactersKeepUtf16Bounds() {
        val block = "🙂 café abierto"
        val runtime = FakeRuntime(okOutcome(intArrayOf(3, 7)))
        val request = request(block, "café")
        assertNotNull(adapter(runtime).lastEvidenceAfter(request))
        assertEquals("café", request.contextText.substring(runtime.lastStart, runtime.lastEnd))
        assertEquals(3, request.tokenHint!!.startUtf16)
    }

    // ---------------------------------------------------------------- helpers

    private fun adapter(runtime: AnchoredRuntime) = AnchoredLanguageCoreAdapter(runtime)

    private fun AnchoredLanguageCoreAdapter.lastEvidenceAfter(
        request: net.awkay.spanishreader.integration.core.language.contract.LexicalLookupRequest,
    ): AnchoredLanguageCoreAdapter.Evidence? = runBlocking {
        analyze(request)
        lastEvidence
    }

    private fun request(block: String, text: String, shiftHint: Int = 0):
        net.awkay.spanishreader.integration.core.language.contract.LexicalLookupRequest {
        val factory = LexicalLookupRequestFactory(
            ReaderDocumentIdentity("doc", "hash", "0.2", 1))
        val token = ReaderTokenizer.tokenize(0, block).single { it.text == text }
        val base = requireNotNull(factory.tapRequest("block", block, token))
        if (shiftHint == 0) return base
        val hint = requireNotNull(base.tokenHint)
        return base.copy(tokenHint = LexicalSpan(
            hint.startUtf16 + shiftHint, hint.endUtf16 + shiftHint, hint.surface))
    }

    private fun okOutcome(segment: IntArray = intArrayOf(3, 10)) = AnchoredRuntime.Outcome(
        status = "OK",
        reason = null,
        detectedForm = "ventana",
        // The gate validates these against the block text, so a real result must
        // carry them; an empty list is not a valid detected unit.
        sourceSegments = listOf(segment),
        primary = "window",
        targetText = "The window is open.",
        targetSegments = listOf(intArrayOf(4, 10)),
        baselineStatus = "OK",
        baselinePrimary = "window",
        attempted = true,
        changedPrimary = false,
    )

    private class FakeRuntime(private val outcome: AnchoredRuntime.Outcome) : AnchoredRuntime {
        val calls = AtomicInteger()
        @Volatile var lastStart = -1
        @Volatile var lastEnd = -1
        @Volatile var unavailable: String? = null

        override fun unavailableReason(): String? = unavailable

        override suspend fun analyze(
            contextText: String, relativeStart: Int, relativeEnd: Int, hintSurface: String,
        ): AnchoredRuntime.Observation {
            calls.incrementAndGet()
            lastStart = relativeStart
            lastEnd = relativeEnd
            return AnchoredRuntime.Observation.Ready(outcome, "test-generation")
        }
    }
}
