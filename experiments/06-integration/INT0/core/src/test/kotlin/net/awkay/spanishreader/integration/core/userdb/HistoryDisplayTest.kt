package net.awkay.spanishreader.integration.core.userdb

import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.language.contract.ContextualTranslation
import net.awkay.spanishreader.integration.core.language.contract.ContextualTranslations
import net.awkay.spanishreader.integration.core.language.contract.DetectedLexicalUnit
import net.awkay.spanishreader.integration.core.language.contract.DetectedUnitKind
import net.awkay.spanishreader.integration.core.language.contract.LexicalDisposition
import net.awkay.spanishreader.integration.core.language.contract.LexicalIssue
import net.awkay.spanishreader.integration.core.language.contract.LexicalIssueCode
import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupPort
import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupRequest
import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupResult
import net.awkay.spanishreader.integration.core.language.contract.LexicalPart
import net.awkay.spanishreader.integration.core.language.contract.LexicalProvenance
import net.awkay.spanishreader.integration.core.language.contract.LexicalRequestKind
import net.awkay.spanishreader.integration.core.language.contract.LexicalRole
import net.awkay.spanishreader.integration.core.language.contract.LexicalSpan
import net.awkay.spanishreader.integration.core.language.contract.ReadOnlyLexicalLookup
import net.awkay.spanishreader.integration.core.model.CanonicalHash
import org.junit.Assert.*
import org.junit.Test

class HistoryDisplayTest {
    private val source = "😀 banco de madera y banco."
    private val hint = LexicalSpan(3, 8, "banco")
    private val mwe = LexicalSpan(3, 18, "banco de madera")
    private val request = LexicalLookupRequest("fixture", "doc-hash", "0.1", 1, "b", CanonicalHash.block(source),
        source, source, 0, "es", "en", LexicalRequestKind.LEXICAL_TAP, 4, hint)
    private val detection = LexicalProvenance(LexicalRole.DETECTION, "fixture", "1")
    private val prose = LexicalProvenance(LexicalRole.CONTEXTUAL_TRANSLATION, "fixture", "1")
    private val bench = ContextualTranslation("bench", prose)
    private val seat = ContextualTranslation("seat", prose)

    @Test fun keepsOriginalRoleAndAmbiguityAfterFilteringToOneVisibleSlot() = runBlocking {
        val selected = projection(request, ContextualTranslations(bench, listOf(seat)), LexicalDisposition.Selected)
        val selectedRow = requireNotNull(HistoryDisplay.contextual(selected, 1))
        assertEquals(HistoryCandidateRole.ALTERNATIVE, selectedRow.role)
        assertEquals(HistoryPartSelection.PRIMARY_DESIGNATED, selectedRow.partSelection)
        assertEquals(listOf(mwe), selectedRow.sourceSegments)
        val ambiguous = projection(request, ContextualTranslations(null, listOf(bench, seat)),
            LexicalDisposition.Ambiguous("fixture"))
        val row = requireNotNull(HistoryDisplay.contextual(ambiguous, 0))
        assertEquals(HistoryCandidateRole.ALTERNATIVE, row.role)
        assertEquals(HistoryPartSelection.AMBIGUOUS, row.partSelection)
        assertEquals("bench", row.gloss)
        assertEquals(LexicalDisposition.Ambiguous("fixture"), row.disposition)
        assertNull(HistoryDisplay.contextual(ambiguous, 3))
    }

    @Test fun rejectsContextOutsideFocusAndAbstentionWithoutUsableRow() = runBlocking {
        val last = source.lastIndexOf("banco")
        val selected = request.copy(originalTapUtf16 = last, tokenHint = LexicalSpan(last, last + 5, "banco"))
        val result = projection(selected, ContextualTranslations(bench), LexicalDisposition.Selected)
        assertNull(HistoryDisplay.contextual(result, 0))
        assertNull(HistoryDisplay.contextual(result.copy(disposition =
            LexicalDisposition.Abstain(LexicalIssue(LexicalIssueCode.NO_TRANSLATION))), 0))
    }

    private suspend fun projection(
        request: LexicalLookupRequest,
        translations: ContextualTranslations,
        disposition: LexicalDisposition,
    ): ReadOnlyLexicalLookup.Projection {
        val lookup = ReadOnlyLexicalLookup(object : LexicalLookupPort {
            override suspend fun analyze(request: LexicalLookupRequest) = LexicalLookupResult(
                request, disposition, detectedUnit = LexicalPart.Available(
                    DetectedLexicalUnit(mwe.surface, DetectedUnitKind.MULTIWORD, listOf(mwe)), detection),
                contextualTranslations = LexicalPart.Available(translations, prose),
            )
        })
        return lookup.lookup(request) as ReadOnlyLexicalLookup.Projection
    }
}
