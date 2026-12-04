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
     * True while a programmatic restore owns the scroll position. The screen sets it
     * for the anchor scroll, so a restore can never be mistaken for reading.
     */
    private var programmaticScroll: Boolean = false

    val isReady: Boolean get() = tracker != null

    fun start(identity: ReaderIdentity, committed: Set<String>, knownUnits: Set<String>) {
        val next = EncounterTracker(identity)
        next.seedCommitted(committed)
        next.updateKnownUnits(knownUnits)
        tracker = next
        generation += 1
    }

    fun stop() {
        tracker?.invalidateLifecycle()
        tracker = null
        candidatesByParagraph = emptyMap()
        programmaticScroll = false
    }

    /**
     * Indexes confirmed occurrences by paragraph. Only occurrences whose sentence
     * bounds can be derived from the stored block text become candidates.
     *
     * A sentence that would carry two different confirmed units is a conflicting
     * identity and is dropped entirely: the policy must not attribute it to one unit.
     */
    fun rebindCandidates(
        paragraphs: List<ReaderParagraph>,
        occurrences: List<ConfirmedOccurrence>,
        identity: ReaderIdentity,
        knownUnits: Set<String>,
    ) {
        val byBlock = paragraphs.associateBy { it.blockId }
        val resolved = mutableListOf<ResolvedOccurrence>()
        occurrences.forEach { occurrence ->
            val paragraph = byBlock[occurrence.blockId] ?: return@forEach
            if (occurrence.tokenEndUtf16 > paragraph.text.length) return@forEach
            if (occurrence.tokenStartUtf16 < 0) return@forEach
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
            )
        }
        // One exact token range must never resolve to two different units. If it does,
        // the whole sentence is unqualified rather than attributed to a guessed unit.
        val unitsByRange = mutableMapOf<String, MutableSet<String>>()
        resolved.forEach { item ->
            unitsByRange.getOrPut(item.rangeId) { mutableSetOf() } += item.lexicalUnitId
        }
        val conflictingSentences = resolved
            .filter { unitsByRange[it.rangeId]?.size != 1 }
            .map { it.sentenceId }
            .toSet()
        // A sentence of one unit is one candidate, no matter how many occurrences of
        // that unit it contains.
        val bySentence = LinkedHashMap<String, Candidate>()
        resolved.forEach { item ->
            if (item.sentenceId in conflictingSentences) return@forEach
            if (item.lexicalUnitId in knownUnits) return@forEach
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

    private data class ResolvedOccurrence(
        val paragraph: ReaderParagraph,
        val sentenceStartUtf16: Int,
        val sentenceEndUtf16: Int,
        val occurrenceStartUtf16: Int,
        val occurrenceEndUtf16: Int,
        val lexicalUnitId: String,
    ) {
        val sentenceId: String get() = "${paragraph.blockId}|$sentenceStartUtf16|$sentenceEndUtf16"
        val rangeId: String get() = "$sentenceId|$occurrenceStartUtf16|$occurrenceEndUtf16"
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

    fun updateKnownUnits(units: Set<String>) {
        tracker?.updateKnownUnits(units)
    }

    /**
     * A real gesture started moving the list. It arms the commit permission for the
     * passes that follow the settle; a programmatic restore never calls this.
     */
    fun onUserScrollStarted() {
        programmaticScroll = false
        // The gesture begins here. Everything already read is armed, and the write
        // happens later, when the measurement shows the sentence out of the viewport.
        tracker?.armPrepared()
    }

    fun onProgrammaticScrollStarted() {
        programmaticScroll = true
    }

    /**
     * Consumes the "the user really scrolled" permission. A prepared sentence that left
     * the viewport is written once; the flag then has to be armed by another gesture, so
     * recomposition and repeated callbacks can never keep writing.
     */
    fun onUserScrollStopped() {
        tracker?.endUserGesture()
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
        userScroll: Boolean,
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
                measurements += SentenceMeasurement(sentence, inside)
            }
        }
        // The arming and the commit both come from real user gestures. A programmatic
        // restore passes `false`, so it can prepare nothing and can commit nothing.
        val updates = active.update(
            measurements = measurements,
            generation = generation,
            nowMs = clock.nowMs(),
            state = state,
            userScroll = userScroll && !programmaticScroll,
        )
        return updates
    }

    /** The key of a committed candidate, for the durable insert. */
    fun keyOf(paragraphIndex: Int, sentence: SentenceCandidate): SentenceKey? =
        candidatesByParagraph[paragraphIndex]
            ?.firstOrNull { it.candidate.stableId == sentence.stableId }
            ?.key()
}
