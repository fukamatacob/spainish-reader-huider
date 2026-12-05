package net.awkay.spanishreader.integration.core.learning.admission

import java.util.Collections
import net.awkay.spanishreader.integration.core.language.contract.ContextualTranslation
import net.awkay.spanishreader.integration.core.language.contract.DetectedLexicalUnit
import net.awkay.spanishreader.integration.core.language.contract.DictionarySense
import net.awkay.spanishreader.integration.core.language.contract.LexicalDisposition
import net.awkay.spanishreader.integration.core.language.contract.LexicalEngineInfo
import net.awkay.spanishreader.integration.core.language.contract.LexicalIssue
import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupPort
import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupRequest
import net.awkay.spanishreader.integration.core.language.contract.LexicalPart
import net.awkay.spanishreader.integration.core.language.contract.LexicalProvenance
import net.awkay.spanishreader.integration.core.language.contract.LexicalSpan
import net.awkay.spanishreader.integration.core.language.contract.MorphologicalAnalysis
import net.awkay.spanishreader.integration.core.language.contract.ReadOnlyLexicalLookup
import net.awkay.spanishreader.integration.core.model.SpanishNormalizer

@JvmInline
internal value class LookupEventId(val value: String)

@JvmInline
internal value class ProvisionalUnitId(val value: String)

/** UI and resource epochs are captured by the caller when it starts a real interaction. */
internal data class DisplayGeneration(val display: Long, val resources: String)

internal class LookupFocus(
    val eventId: LookupEventId,
    val request: LexicalLookupRequest,
    val generation: DisplayGeneration,
)

/** Sent by the UI visibility gate, independently of layout or inference readiness. */
internal enum class Visibility { VISIBLE, OFFSCREEN, CLIPPED_OUT, INELIGIBLE }

internal enum class CandidateRole { PRIMARY, ALTERNATIVE }
internal enum class PartSelection { PRIMARY_DESIGNATED, AMBIGUOUS, UNSELECTED }

internal sealed interface DisplayContent {
    val sourceSegments: List<LexicalSpan>

    data class Contextual(
        override val sourceSegments: List<LexicalSpan>,
        val detectedUnit: LexicalPart<DetectedLexicalUnit>,
        val translations: LexicalPart.Available<List<VisibleContextualTranslation>>,
        val partSelection: PartSelection,
        val disposition: LexicalDisposition,
        val engine: LexicalEngineInfo?,
        val sourceMorphology: LexicalPart<List<MorphologicalAnalysis>>,
    ) : DisplayContent

    /** Dictionary fallback is scoped to the gesture, independently of any detected MWE. */
    data class Dictionary(
        override val sourceSegments: List<LexicalSpan>,
        val candidates: List<VisibleDictionaryCandidate>,
        val provenance: LexicalProvenance,
        val partSelection: PartSelection,
        val disposition: LexicalDisposition,
    ) : DisplayContent
}

/** Slots address the original primary-then-alternatives list. They are local to the result. */
internal data class VisibleContextualTranslation(
    val slot: Int,
    val role: CandidateRole,
    val translation: ContextualTranslation,
)

internal data class VisibleDictionaryCandidate(val slot: Int, val role: CandidateRole, val sense: DictionarySense)

internal data class DisplaySnapshot(
    val presentationId: String,
    val content: DisplayContent,
    val provisionalUnitId: ProvisionalUnitId?,
    val admittedAt: Long,
)

internal data class DictionaryChoice(val presentationId: String, val candidateSlot: Int, val chosenAt: Long)

internal data class LookupEvent(
    val id: LookupEventId,
    val request: LexicalLookupRequest,
    val generation: DisplayGeneration,
    val snapshots: List<DisplaySnapshot>,
    val choice: DictionaryChoice? = null,
) {
    val firstDisplay: DisplaySnapshot get() = snapshots.first()
}

internal sealed interface LookupAnalysis {
    sealed interface Ready : LookupAnalysis
    data class Rejected(val issue: LexicalIssue) : LookupAnalysis
    data object Stale : LookupAnalysis
}

internal sealed interface PreparedDisplay
internal sealed interface AdmittedWrite
internal enum class WriteKind { CREATE_EVENT, APPEND_DISPLAY, RECORD_CHOICE }
internal enum class CommitResult { COMMITTED, ALREADY_COMMITTED, FAILED, WAITING_FOR_EARLIER_WRITE, FOREIGN_WRITE }

internal sealed interface Admission {
    data class Accepted(val write: AdmittedWrite) : Admission
    data class Replay(val write: AdmittedWrite) : Admission
    data class Rejected(val reason: Reason) : Admission

    enum class Reason { STALE, NOT_VISIBLE, INVALID_PRESENTATION, CONFLICT, CANDIDATE_NOT_VISIBLE }
}

/**
 * Test-only coordinator and in-memory store. A single monitor orders lifecycle changes,
 * admission and commits. Analysis may suspend outside the monitor. Closing the focus
 * blocks new admissions but does not revoke a write already admitted for that focus.
 */
internal class LookupAdmission(
    private val nextId: () -> String,
    private val now: () -> Long,
    private val failBeforeCommit: (WriteKind) -> Boolean = { false },
) {
    private class FocusState(val focus: LookupFocus) {
        val presentations = mutableMapOf<String, Write>()
        var choice: Write? = null
        var admitted = 0
        var committed = 0
    }

    private class Validated(val focus: LookupFocus, val projection: ReadOnlyLexicalLookup.Projection) :
        LookupAnalysis.Ready

    private class Presentation(val focus: LookupFocus, val id: String, val content: DisplayContent) :
        PreparedDisplay

    private sealed interface Change {
        data class Show(val presentation: Presentation, val admittedAt: Long) : Change
        data class Choose(val evidence: DictionaryChoice) : Change
    }

    private class Write(
        val owner: LookupAdmission,
        val focus: FocusState,
        val sequence: Int,
        val change: Change,
    ) : AdmittedWrite

    private data class Occurrence(
        val documentId: String,
        val contentHash: String,
        val documentModelVersion: String,
        val blocksRevision: Int,
        val blockId: String,
        val blockTextHash: String,
        val segments: List<LexicalSpan>,
        val sourceLanguageTag: String,
        val targetLanguageTag: String,
    )

    private var active: FocusState? = null
    private val issuedIds = mutableSetOf<String>()
    private val provisionalUnits = mutableMapOf<Occurrence, ProvisionalUnitId>()
    private val events = linkedMapOf<LookupEventId, LookupEvent>()

    /** Only an independent gesture starts a focus. Expand and recomposition reuse its handle. */
    @Synchronized
    fun begin(request: LexicalLookupRequest, generation: DisplayGeneration): LookupFocus {
        val focus = LookupFocus(LookupEventId(allocateId()), request, generation)
        active = FocusState(focus)
        return focus
    }

    /** Also used on document, revision or resource changes that do not start a new gesture. */
    @Synchronized
    fun close(focus: LookupFocus) {
        if (active?.focus === focus) active = null
    }

    suspend fun analyze(focus: LookupFocus, port: LexicalLookupPort): LookupAnalysis {
        if (synchronized(this) { active?.focus !== focus }) return LookupAnalysis.Stale
        val result = ReadOnlyLexicalLookup(port).lookup(focus.request)
        return synchronized(this) {
            if (active?.focus !== focus) return@synchronized LookupAnalysis.Stale
            when (result) {
                is ReadOnlyLexicalLookup.Rejected -> LookupAnalysis.Rejected(result.issue)
                is ReadOnlyLexicalLookup.Projection -> Validated(focus, result)
            }
        }
    }

    /**
     * Slots index the validated primary (if present) then alternatives. Supply exactly
     * those the surface presents, in presentation order. Use the same ID across surfaces
     * for the same presentation. Neither preparation method admits a write.
     */
    @Synchronized
    fun prepareContextual(analysis: LookupAnalysis, id: String, displayedSlots: List<Int>): PreparedDisplay? {
        val current = currentAnalysis(analysis, id) ?: return null
        val projection = current.projection
        if (projection.disposition is LexicalDisposition.Abstain ||
            projection.disposition is LexicalDisposition.Error
        ) return null
        val part = projection.contextualTranslations as? LexicalPart.Available ?: return null
        val (primary, alternatives) = part.value
        val entries = (listOfNotNull(primary) + alternatives).mapIndexed { slot, translation ->
            VisibleContextualTranslation(slot, roleAt(slot, primary != null), translation)
        }
        val selected = displayedSlots.selectFrom(entries) ?: return null
        val segments = contextualSegments(projection) ?: return null
        val content = DisplayContent.Contextual(
            sourceSegments = immutableList(segments),
            detectedUnit = projection.detectedUnit.freeze { it.copy(sourceSegments = immutableList(it.sourceSegments)) },
            translations = LexicalPart.Available(immutableList(selected.map { candidate ->
                val translation = candidate.translation
                val evidence = translation.targetEvidence.freeze { it.copy(segments = immutableList(it.segments)) }
                candidate.copy(translation = translation.copy(targetEvidence = evidence))
            }), part.provenance),
            partSelection = partSelection(primary, alternatives),
            disposition = projection.disposition,
            engine = projection.engine?.let { it.copy(supportedKinds = immutableSet(it.supportedKinds)) },
            sourceMorphology = projection.morphology.freeze { analyses ->
                immutableList(analyses.map { it.copy(features = Collections.unmodifiableMap(LinkedHashMap(it.features))) })
            },
        )
        return Presentation(current.focus, id, content)
    }

    @Synchronized
    fun prepareDictionary(analysis: LookupAnalysis, id: String, displayedSlots: List<Int>): PreparedDisplay? {
        val current = currentAnalysis(analysis, id) ?: return null
        val request = current.focus.request
        // The gate already validates the exact, nonempty block-local gesture span.
        // A dictionary snapshot also needs that anchor to lie inside this context.
        val anchor = request.gestureSpan?.takeIf { request.containsInContext(it) } ?: return null
        val part = current.projection.dictionarySenses as? LexicalPart.Available ?: return null
        val (primary, alternatives) = part.value
        val entries = (listOfNotNull(primary) + alternatives).mapIndexed { slot, sense ->
            VisibleDictionaryCandidate(slot, roleAt(slot, primary != null), sense)
        }
        val selected = displayedSlots.selectFrom(entries) ?: return null
        if (selected.any { !it.sense.gloss.hasUsableText() }) return null
        val content = DisplayContent.Dictionary(
            sourceSegments = immutableList(listOf(anchor)),
            candidates = immutableList(selected.map { it.copy(sense = it.sense.copy(tags = immutableSet(it.sense.tags))) }),
            provenance = part.provenance,
            partSelection = partSelection(primary, alternatives),
            disposition = current.projection.disposition,
        )
        return Presentation(current.focus, id, content)
    }

    @Synchronized
    fun admitDisplay(
        focus: LookupFocus,
        generation: DisplayGeneration,
        prepared: PreparedDisplay?,
        visibility: Visibility,
    ): Admission {
        val state = currentFocus(focus, generation) ?: return reject(Admission.Reason.STALE)
        if (visibility != Visibility.VISIBLE) return reject(Admission.Reason.NOT_VISIBLE)
        val presentation = prepared as? Presentation ?: return reject(Admission.Reason.INVALID_PRESENTATION)
        if (presentation.focus !== focus) return reject(Admission.Reason.STALE)

        val prior = state.presentations[presentation.id]
        if (prior != null) {
            return if (prior.display.content == presentation.content) Admission.Replay(prior)
            else reject(Admission.Reason.CONFLICT)
        }
        // A second surface, even if it supplies a different ID for the identical
        // evidence, cannot add a snapshot. Reserve its alias to detect conflicting retries.
        val equivalent = state.presentations.values.firstOrNull { it.display.content == presentation.content }
        if (equivalent != null) {
            state.presentations[presentation.id] = equivalent
            return Admission.Replay(equivalent)
        }
        val write = admit(state, Change.Show(presentation, now()))
        state.presentations[presentation.id] = write
        return Admission.Accepted(write)
    }

    @Synchronized
    fun admitChoice(
        focus: LookupFocus,
        generation: DisplayGeneration,
        presentationId: String,
        candidateSlot: Int,
    ): Admission {
        val state = currentFocus(focus, generation) ?: return reject(Admission.Reason.STALE)
        val actualId = state.presentations[presentationId]?.display?.id
        val snapshot = events[focus.eventId]?.snapshots?.firstOrNull { it.presentationId == actualId }
        val dictionary = snapshot?.content as? DisplayContent.Dictionary
        if (dictionary == null || dictionary.candidates.none { it.slot == candidateSlot }) {
            return reject(Admission.Reason.CANDIDATE_NOT_VISIBLE)
        }
        state.choice?.let { prior ->
            val evidence = (prior.change as Change.Choose).evidence
            return if (evidence.presentationId == actualId && evidence.candidateSlot == candidateSlot) {
                Admission.Replay(prior)
            } else reject(Admission.Reason.CONFLICT)
        }
        val write = admit(state, Change.Choose(DictionaryChoice(checkNotNull(actualId), candidateSlot, now())))
        state.choice = write
        return Admission.Accepted(write)
    }

    /**
     * Commits only an original admission ticket. A transient failure leaves the ticket
     * retriable. Later tickets wait so a failed first display cannot lose its primacy.
     */
    @Synchronized
    fun commit(ticket: AdmittedWrite): CommitResult {
        val write = ticket as? Write ?: return CommitResult.FOREIGN_WRITE
        if (write.owner !== this) return CommitResult.FOREIGN_WRITE
        val state = write.focus
        if (write.sequence < state.committed) return CommitResult.ALREADY_COMMITTED
        if (write.sequence > state.committed) return CommitResult.WAITING_FOR_EARLIER_WRITE
        val focus = state.focus
        val before = events[focus.eventId]
        val kind = when (write.change) {
            is Change.Show -> if (before == null) WriteKind.CREATE_EVENT else WriteKind.APPEND_DISPLAY
            is Change.Choose -> WriteKind.RECORD_CHOICE
        }
        if (failBeforeCommit(kind)) return CommitResult.FAILED

        val after = when (val change = write.change) {
            is Change.Show -> {
                val content = change.presentation.content
                val unit = (content as? DisplayContent.Contextual)?.let {
                    val occurrence = focus.request.occurrence(it.sourceSegments)
                    provisionalUnits.getOrPut(occurrence) { ProvisionalUnitId(allocateId()) }
                }
                val snapshot = DisplaySnapshot(change.presentation.id, content, unit, change.admittedAt)
                val ordered = immutableList(before?.snapshots.orEmpty() + snapshot)
                before?.copy(snapshots = ordered)
                    ?: LookupEvent(focus.eventId, focus.request, focus.generation, ordered)
            }
            is Change.Choose -> checkNotNull(before).copy(choice = change.evidence)
        }
        events[focus.eventId] = after
        state.committed += 1
        return CommitResult.COMMITTED
    }

    @Synchronized
    fun history(): List<LookupEvent> = immutableList(events.values)

    private fun allocateId(): String = nextId().also {
        check(it.isNotBlank() && issuedIds.add(it)) { "ID provider must return non-blank, unique IDs" }
    }

    private fun currentFocus(focus: LookupFocus, generation: DisplayGeneration): FocusState? =
        active?.takeIf { it.focus === focus && focus.generation == generation }

    private fun currentAnalysis(analysis: LookupAnalysis, id: String): Validated? =
        (analysis as? Validated)?.takeIf { id.isNotBlank() && active?.focus === it.focus }

    private fun admit(state: FocusState, change: Change): Write = Write(this, state, state.admitted++, change)

    private val Write.display: Presentation get() = (change as Change.Show).presentation

    private val LexicalLookupRequest.gestureSpan: LexicalSpan? get() = selectedSpan ?: tokenHint

    private fun contextualSegments(projection: ReadOnlyLexicalLookup.Projection): List<LexicalSpan>? {
        val request = projection.request
        val detected = (projection.detectedUnit as? LexicalPart.Available)?.value
        val segments = detected?.sourceSegments ?: listOf(request.gestureSpan ?: return null)
        if (segments.any { !request.containsInContext(it) }) return null
        if (detected == null) return segments

        val selection = request.selectedSpan
        val tap = request.originalTapUtf16
        val hint = request.tokenHint
        val sameFocus = when {
            selection != null -> segments.any { it.overlaps(selection) }
            tap != null && segments.any { tap in it } -> true
            // A tap on punctuation may legitimately sit outside the nearest Reader
            // hint. Keep both coordinates and allow a detected unit at that hint.
            hint != null && (tap == null || tap !in hint) -> segments.any { it.overlaps(hint) }
            else -> false
        }
        return segments.takeIf { sameFocus }
    }

    private fun LexicalLookupRequest.containsInContext(span: LexicalSpan): Boolean =
        span.startUtf16 >= contextStartInBlock && span.endUtf16 <= contextStartInBlock + contextText.length

    private fun LexicalSpan.overlaps(other: LexicalSpan): Boolean =
        startUtf16 < other.endUtf16 && other.startUtf16 < endUtf16

    private fun LexicalLookupRequest.occurrence(segments: List<LexicalSpan>) = Occurrence(
        documentId, contentHash, documentModelVersion, blocksRevision, blockId, blockTextHash,
        segments, sourceLanguageTag, targetLanguageTag,
    )

    private fun reject(reason: Admission.Reason) = Admission.Rejected(reason)
}

private fun <T> immutableList(values: Collection<T>): List<T> = Collections.unmodifiableList(ArrayList(values))
private fun <T> immutableSet(values: Set<T>): Set<T> = Collections.unmodifiableSet(LinkedHashSet(values))

private fun <T, R> LexicalPart<T>.freeze(copy: (T) -> R): LexicalPart<R> = when (this) {
    is LexicalPart.Available -> LexicalPart.Available(copy(value), provenance)
    is LexicalPart.Absent -> this
}

private fun roleAt(slot: Int, hasPrimary: Boolean): CandidateRole =
    if (slot == 0 && hasPrimary) CandidateRole.PRIMARY else CandidateRole.ALTERNATIVE

/** The contract describes a part by its designated primary and distinct alternatives. */
private fun <T> partSelection(primary: T?, alternatives: List<T>): PartSelection = when {
    primary != null -> PartSelection.PRIMARY_DESIGNATED
    alternatives.size >= 2 && alternatives.any { it != alternatives.first() } -> PartSelection.AMBIGUOUS
    else -> PartSelection.UNSELECTED
}

private fun <T> List<Int>.selectFrom(entries: List<T>): List<T>? {
    if (isEmpty() || toSet().size != size || any { it !in entries.indices }) return null
    return map(entries::get)
}

private fun String?.hasUsableText(): Boolean = !isNullOrBlank() && SpanishNormalizer.isWellFormedUtf16(this)
