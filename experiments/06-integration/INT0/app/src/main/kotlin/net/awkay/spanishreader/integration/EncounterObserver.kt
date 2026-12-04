package net.awkay.spanishreader.integration

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextLayoutResult
import net.awkay.spanishreader.integration.core.learning.EncounterForegroundState
import net.awkay.spanishreader.integration.core.learning.EncounterTracker
import net.awkay.spanishreader.integration.core.learning.EncounterUpdate
import net.awkay.spanishreader.integration.core.learning.MonotonicClock
import net.awkay.spanishreader.integration.core.learning.ReaderIdentity
import net.awkay.spanishreader.integration.core.learning.SentenceCandidate
import net.awkay.spanishreader.integration.core.learning.SentenceKey
import net.awkay.spanishreader.integration.core.learning.SentenceMeasurement
import net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
import net.awkay.spanishreader.integration.core.userdb.ConfirmedOccurrence

/**
 * Turns real Reader geometry into encounter observations.
 *
 * All policy lives in the pure [EncounterTracker]; this layer only answers "which
 * sentences of confirmed units are fully inside the viewport right now" from the
 * actual [TextLayoutResult] and the actual viewport [Rect]. No text-length heuristics
 * and no guessed geometry are involved.
 *
 * It also batches: one pass collects every measured candidate on the page and hands a
 * single list to the policy, so a frame never produces a query per glyph or callback.
 */
class EncounterObserver(private val clock: MonotonicClock) {
    /** One confirmed sentence of one unit, with everything the key needs. */
    data class Candidate(
        val candidate: SentenceCandidate,
        val contentHash: String,
        val documentModelVersion: String,
        val blocksRevision: Int,
    ) {
        fun key(): SentenceKey = candidate.key(
            ReaderIdentity(contentHash, documentModelVersion, blocksRevision),
        )
    }

    private var candidatesByParagraph: Map<Int, List<Candidate>> = emptyMap()
    private var tracker: EncounterTracker? = null
    private var generation: Int = 0

    /**
     * True while a programmatic restore owns the scroll position. A restore is not
     * reading activity and cancels unfinished visits instead of qualifying them.
     */
    private var programmaticScroll: Boolean = false

    /** True while a covering surface (quick popover or card) is shown. */
    private var overlayVisible: Boolean = false

    /**
     * Provenance of the movement currently in progress, supplied by the screen from the
     * actual pointer input. `isScrollInProgress` alone cannot tell a user drag from an
     * app-driven move, so the screen reports the origin explicitly.
     */
    private var userGestureProvenance: Boolean = false

    /**
     * Declares that the movement now in progress came from real pointer input. Any other
     * movement is programmatic and must never arm or qualify.
     */
    fun setMovementProvenance(userDriven: Boolean) {
        userGestureProvenance = userDriven
        programmaticScroll = !userDriven
    }

    val isReady: Boolean get() = tracker != null

    fun start(identity: ReaderIdentity, committed: Set<String>, pinnedUnits: Set<String>) {
        val next = EncounterTracker(identity)
        next.seedCommitted(committed)
        next.updatePinnedUnits(pinnedUnits)
        tracker = next
        generation += 1
    }

    /**
     * Stops qualification for this Reader lifetime. A later resume starts a fresh
     * tracker, so unfinished visits are never restored across background/foreground.
     */
    fun stop() {
        tracker?.invalidateLifecycle()
        tracker = null
        candidatesByParagraph = emptyMap()
        programmaticScroll = false
        overlayVisible = false
    }

    /**
     * Indexes confirmed occurrences by paragraph. Each occurrence already carries the
     * epoch and single evidence event that were valid when it was read, so nothing is
     * re-derived at commit time.
     *
     * A span that the store could not resolve to exactly one confirmed value is not
     * present in [occurrences] at all; this method additionally refuses a sentence that
     * would mix two units, because such a sentence must never be attributed.
     */
    fun rebindCandidates(
        paragraphs: List<ReaderParagraph>,
        occurrences: List<ConfirmedOccurrence>,
        identity: ReaderIdentity,
    ) {
        val byBlock = paragraphs.associateBy { it.blockId }
        val resolved = mutableListOf<ResolvedOccurrence>()
        occurrences.forEach { occurrence ->
            val paragraph = byBlock[occurrence.blockId] ?: return@forEach
            if (occurrence.tokenEndUtf16 > paragraph.text.length) return@forEach
            if (occurrence.tokenStartUtf16 < 0) return@forEach
            if (occurrence.evidenceLookupEventId.isEmpty()) return@forEach
            val bounds = SentenceSegmenter.boundsAt(
                paragraph.text, occurrence.tokenStartUtf16, occurrence.tokenEndUtf16,
            )
            if (bounds.endUtf16 <= bounds.startUtf16) return@forEach
            resolved += ResolvedOccurrence(
                paragraph = paragraph,
                sentenceStartUtf16 = bounds.startUtf16,
                sentenceEndUtf16 = bounds.endUtf16,
                occurrenceStartUtf16 = occurrence.tokenStartUtf16,
                occurrenceEndUtf16 = occurrence.tokenEndUtf16,
                lexicalUnitId = occurrence.lexicalUnitId,
                expectedEpoch = occurrence.expectedEpoch,
                evidenceLookupEventId = occurrence.evidenceLookupEventId,
            )
        }
        // Conflict is a property of one exact UTF-16 span, never of the whole sentence:
        // two different confirmed words in one sentence are two independent candidates.
        // The store already refuses a span that carries two values; this second check
        // keeps the observer safe if it is ever fed such a set directly.
        val unitsBySpan = mutableMapOf<String, MutableSet<String>>()
        resolved.forEach { item ->
            unitsBySpan.getOrPut(item.spanId) { mutableSetOf() } += item.lexicalUnitId
        }
        val conflictingSpans = unitsBySpan.filterValues { it.size != 1 }.keys

        // Deduplication is unit + sentence: one sentence of one unit is one candidate,
        // however many occurrences of that unit it contains.
        val bySentence = LinkedHashMap<String, Candidate>()
        resolved.forEach { item ->
            if (item.spanId in conflictingSpans) return@forEach
            val key = "${item.sentenceId}|${item.lexicalUnitId}"
            if (bySentence.containsKey(key)) return@forEach
            bySentence[key] = Candidate(
                candidate = SentenceCandidate(
                    lexicalUnitId = item.lexicalUnitId,
                    documentId = item.paragraph.documentId,
                    blockId = item.paragraph.blockId,
                    blockOrdinal = item.paragraph.blockOrdinal,
                    blockTextHash = item.paragraph.blockTextHash,
                    sentenceStartUtf16 = item.sentenceStartUtf16,
                    sentenceEndUtf16 = item.sentenceEndUtf16,
                    expectedEpoch = item.expectedEpoch,
                    evidenceLookupEventId = item.evidenceLookupEventId,
                ),
                contentHash = identity.contentHash,
                documentModelVersion = identity.documentModelVersion,
                blocksRevision = identity.blocksRevision,
            )
        }
        val result = LinkedHashMap<Int, MutableList<Candidate>>()
        bySentence.values.forEach { candidate ->
            result.getOrPut(candidate.candidate.blockOrdinal) { mutableListOf() } += candidate
        }
        candidatesByParagraph = result
    }

    fun invalidateLayout() {
        generation += 1
        tracker?.invalidateLayout()
    }

    fun invalidateModal() {
        tracker?.invalidateModal()
    }

    fun invalidateLookup() {
        tracker?.invalidateLookup()
    }

    fun invalidateLifecycle() {
        tracker?.invalidateLifecycle()
    }

    /** The persistent covering-surface predicate, fed by the screen each pass. */
    fun setOverlayVisible(visible: Boolean) {
        overlayVisible = visible
        if (visible) tracker?.invalidateModal()
    }

    fun updatePinnedUnits(units: Set<String>) {
        tracker?.updatePinnedUnits(units)
    }

    /** The durable write succeeded: the sentence is now permanently spent. */
    fun confirmCommitted(candidate: SentenceCandidate) {
        tracker?.confirmCommitted(candidate)
    }

    /** The write was rejected or failed: release the pending marker, with no retry. */
    fun releasePending(candidate: SentenceCandidate) {
        tracker?.releasePending(candidate)
    }

    /** A real gesture began: movement cancels every unprepared dwell. */
    fun onUserScrollStarted() {
        if (!userGestureProvenance) {
            // No proof this movement came from the reader: treat it as app-driven.
            programmaticScroll = true
            tracker?.onProgrammaticScroll()
            return
        }
        programmaticScroll = false
        tracker?.onUserScrollStarted()
    }

    /** The gesture and its fling stopped, so the Reader is stationary again. */
    fun onUserScrollStopped() {
        tracker?.onUserScrollStopped()
        userGestureProvenance = false
    }

    /** A programmatic restore: not reading activity, and it cancels unfinished visits. */
    fun onProgrammaticScrollStarted() {
        programmaticScroll = true
        userGestureProvenance = false
        tracker?.onProgrammaticScroll()
    }

    /**
     * Measures the current viewport and advances the policy.
     *
     * @param layouts real text layouts by paragraph index.
     * @param origins paragraph origins inside the scrolling window.
     * @param viewport the text viewport rect in the same window coordinates.
     */
    fun observe(
        layouts: Map<Int, TextLayoutResult>,
        origins: Map<Int, Offset>,
        viewport: Rect,
        state: EncounterForegroundState,
        scrollOffsetPx: Float? = null,
    ): List<EncounterUpdate> {
        val active = tracker ?: return emptyList()
        if (viewport.height <= 0f) return emptyList()
        val measurements = mutableListOf<SentenceMeasurement>()
        candidatesByParagraph.forEach { (paragraphIndex, candidates) ->
            if (candidates.isEmpty()) return@forEach
            val layout = layouts[paragraphIndex] ?: return@forEach
            val origin = origins[paragraphIndex] ?: return@forEach
            val textLength = layout.layoutInput.text.length
            candidates.forEach { entry ->
                val sentence = entry.candidate
                val firstLine = layout.getLineForOffset(
                    sentence.sentenceStartUtf16.coerceIn(0, textLength),
                )
                val lastLine = layout.getLineForOffset(
                    (sentence.sentenceEndUtf16 - 1).coerceIn(0, (textLength - 1).coerceAtLeast(0)),
                )
                val top = origin.y + layout.getLineTop(firstLine)
                val bottom = origin.y + layout.getLineBottom(lastLine)
                // Both edges must be inside the actual viewport; the half-pixel
                // tolerance only absorbs float rounding, not a clipped line.
                val inside = top >= viewport.top - 0.5f && bottom <= viewport.bottom + 0.5f
                // Real geometry travels with the measurement so the policy can prove an
                // exit instead of inferring it from a missing paragraph.
                measurements += SentenceMeasurement(
                    candidate = sentence,
                    fullyInsideViewport = inside,
                    measured = true,
                    topPx = top,
                    bottomPx = bottom,
                )
            }
        }
        if (programmaticScroll) {
            // Measured while a restore owns the position: never accumulate or commit.
            active.onProgrammaticScroll()
            return emptyList()
        }
        if (overlayVisible) {
            // A persistent cover (the quick popover or a card) is modal for as long as it
            // is shown, not just at the moment it opens.
            active.invalidateModal()
            return emptyList()
        }
        return active.update(
            measurements = measurements,
            generation = generation,
            nowMs = clock.nowMs(),
            state = state,
            scrollOffsetPx = scrollOffsetPx,
        )
    }

    /** The key of a candidate, for the durable insert. */
    fun keyOf(paragraphIndex: Int, sentence: SentenceCandidate): SentenceKey? =
        candidatesByParagraph[paragraphIndex]
            ?.firstOrNull { it.candidate.stableId == sentence.stableId }
            ?.key()

    private data class ResolvedOccurrence(
        val paragraph: ReaderParagraph,
        val sentenceStartUtf16: Int,
        val sentenceEndUtf16: Int,
        val occurrenceStartUtf16: Int,
        val occurrenceEndUtf16: Int,
        val lexicalUnitId: String,
        val expectedEpoch: Int,
        val evidenceLookupEventId: String,
    ) {
        val sentenceId: String get() = "${paragraph.blockId}|$sentenceStartUtf16|$sentenceEndUtf16"

        /** One exact UTF-16 range inside one block: the only unit of identity conflict. */
        val spanId: String
            get() = "${paragraph.blockId}|$occurrenceStartUtf16|$occurrenceEndUtf16"
    }
}
