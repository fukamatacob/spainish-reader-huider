package net.awkay.spanishreader.integration.core.userdb

import net.awkay.spanishreader.integration.core.language.contract.ContextualTranslation
import net.awkay.spanishreader.integration.core.language.contract.DetectedUnitKind
import net.awkay.spanishreader.integration.core.language.contract.DictionarySenseRef
import net.awkay.spanishreader.integration.core.language.contract.LexicalDisposition
import net.awkay.spanishreader.integration.core.language.contract.LexicalEngineInfo
import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupRequest
import net.awkay.spanishreader.integration.core.language.contract.LexicalPart
import net.awkay.spanishreader.integration.core.language.contract.LexicalProvenance
import net.awkay.spanishreader.integration.core.language.contract.LexicalSpan
import net.awkay.spanishreader.integration.core.language.contract.MorphologicalAnalysis
import net.awkay.spanishreader.integration.core.language.contract.MultiwordInfo
import net.awkay.spanishreader.integration.core.language.contract.ReadOnlyLexicalLookup
import net.awkay.spanishreader.integration.core.language.contract.TargetSpanEvidence

enum class HistoryDisplayPart { DICTIONARY, CONTEXTUAL }
enum class HistoryCandidateRole { PRIMARY, ALTERNATIVE }
enum class HistoryPartSelection { PRIMARY_DESIGNATED, AMBIGUOUS, UNSELECTED }

data class HistoryDisplayRecord(
    val part: HistoryDisplayPart,
    val role: HistoryCandidateRole,
    val disposition: String,
    val gloss: String,
    val sourceSegments: List<LexicalSpan>,
) {
    val sourceForm: String get() = historySourceForm(sourceSegments)
}

internal fun historySourceForm(segments: List<LexicalSpan>): String = buildString {
    segments.forEachIndexed { index, segment ->
        if (index > 0 && segments[index - 1].endUtf16 < segment.startUtf16) append(" … ")
        append(segment.surface)
    }
}

/** One actually visible result row, with its original slot and verified source binding. */
data class HistoryDisplay(
    val part: HistoryDisplayPart,
    val slot: Int,
    val role: HistoryCandidateRole,
    val partSelection: HistoryPartSelection,
    val disposition: LexicalDisposition,
    val sourceSegments: List<LexicalSpan>,
    val gloss: String,
    val provenance: LexicalProvenance,
    val partProvenance: LexicalProvenance,
    val engine: LexicalEngineInfo?,
    val detectedKind: DetectedUnitKind? = null,
    val detectedForm: String? = null,
    val detectionProvenance: LexicalProvenance? = null,
    val dictionaryRef: DictionarySenseRef? = null,
    val targetEvidence: LexicalPart<TargetSpanEvidence>? = null,
    val morphology: LexicalPart<List<MorphologicalAnalysis>>? = null,
    val multiword: LexicalPart<MultiwordInfo>? = null,
) {
    val key: String get() = "${part.name}:$slot"

    companion object {
        /**
         * Reuses the #139 admission rules. Slots and part selection are captured
         * before filtering to the single row the surface actually displays.
         */
        fun contextual(
            projection: ReadOnlyLexicalLookup.Projection,
            slot: Int,
        ): HistoryDisplay? {
            val disposition = projection.disposition
            if (disposition is LexicalDisposition.Error || disposition is LexicalDisposition.Abstain) return null
            val part = projection.contextualTranslations as? LexicalPart.Available ?: return null
            val (primary, alternatives) = part.value
            val translation: ContextualTranslation = (listOfNotNull(primary) + alternatives).getOrNull(slot)
                ?: return null
            if (translation.dictionarySenseRef != null || translation.text.isBlank()) return null
            val request = projection.request
            val detection = projection.detectedUnit as? LexicalPart.Available
            val unit = detection?.value
            val segments = unit?.sourceSegments ?: listOf(request.selectedSpan ?: request.tokenHint ?: return null)
            if (!request.isContextualFocus(segments)) return null
            return HistoryDisplay(
                HistoryDisplayPart.CONTEXTUAL, slot, historyRole(slot, primary != null),
                historyPartSelection(primary, alternatives), disposition, segments.toList(),
                translation.text, translation.provenance, part.provenance, projection.engine,
                detectedKind = unit?.kind ?: DetectedUnitKind.WORD,
                detectedForm = unit?.form,
                detectionProvenance = detection?.provenance,
                targetEvidence = translation.targetEvidence,
                morphology = projection.morphology,
                multiword = projection.multiword,
            )
        }
    }
}

fun historyRole(slot: Int, hasPrimary: Boolean): HistoryCandidateRole =
    if (slot == 0 && hasPrimary) HistoryCandidateRole.PRIMARY else HistoryCandidateRole.ALTERNATIVE

fun <T> historyPartSelection(primary: T?, alternatives: List<T>): HistoryPartSelection = when {
    primary != null -> HistoryPartSelection.PRIMARY_DESIGNATED
    alternatives.size >= 2 && alternatives.any { it != alternatives.first() } -> HistoryPartSelection.AMBIGUOUS
    else -> HistoryPartSelection.UNSELECTED
}

internal fun LexicalLookupRequest.containsInContext(span: LexicalSpan): Boolean =
    span.startUtf16 >= contextStartInBlock && span.endUtf16.toLong() <= contextStartInBlock.toLong() + contextText.length

internal fun LexicalLookupRequest.isContextualFocus(segments: List<LexicalSpan>): Boolean {
    if (segments.isEmpty() || segments.any { !containsInContext(it) }) return false
    val selection = selectedSpan
    val hint = tokenHint
    val tap = originalTapUtf16
    return when {
        selection != null -> segments.any { it.overlaps(selection) }
        tap != null && segments.any { tap in it } -> true
        // Preserve the actual punctuation tap and the separate nearest token hint.
        hint != null && (tap == null || tap !in hint) -> segments.any { it.overlaps(hint) }
        else -> false
    }
}

private fun LexicalSpan.overlaps(other: LexicalSpan): Boolean =
    startUtf16 < other.endUtf16 && other.startUtf16 < endUtf16
