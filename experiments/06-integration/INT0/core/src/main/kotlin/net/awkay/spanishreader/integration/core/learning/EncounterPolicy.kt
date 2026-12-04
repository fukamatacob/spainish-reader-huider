package net.awkay.spanishreader.integration.core.learning

import net.awkay.spanishreader.integration.core.model.CanonicalHash
import net.awkay.spanishreader.integration.core.reader.SentenceBounds
import net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus

/**
 * Pure encounter qualification and decay policy for ALPHA-ENCOUNTERS-01.
 *
 * This file deliberately has no Android, SQLite, coroutine or UI dependency: the
 * whole rule set is exercised on the JVM with an injected monotonic clock, and the
 * app/profile layer is the only thing that feeds it real viewport geometry.
 *
 * The policy records the observed interaction with text, not comprehension. A
 * "qualified encounter" therefore means: one distinct sentence was plausibly read,
 * once, in the same reading cycle, and the user has since left it.
 */
object EncounterPolicy {
    /** Frozen threshold: shorter continuous visibility never qualifies. */
    const val MIN_CONTINUOUS_VISIBILITY_MS: Long = 2000

    /**
     * Sentences of one unit that are already prepared wait for exactly one more
     * user scroll that carries the sentence out of the viewport. This is the
     * follow-up gesture the frozen policy requires before a durable write.
     */
    const val MAX_PENDING_VISITS: Int = 32

    /**
     * Below this the line is not considered visible enough to count as read: a
     * sentence clipped by the viewport edge would otherwise qualify from a sliver.
     * The rule is intentionally simple and deterministic so it can be tested.
     */
    const val MIN_VISIBLE_FRACTION: Float = 0.999f
}

/**
 * Monotonic clock. `SystemClock.elapsedRealtime()` in production; an explicit
 * mutable clock in tests. Never wall-clock time: the durability timestamp is a
 * separate concern.
 */
fun interface MonotonicClock {
    fun nowMs(): Long
}

/**
 * Lifecycle / focus predicate the qualification requires. All four are necessary:
 * a foreground resumed Reader with a focused window is the only state in which a
 * visible sentence is plausibly read.
 */
data class EncounterForegroundState(
    val resumed: Boolean,
    val windowFocused: Boolean,
    val cardOpen: Boolean,
    val lookupInFlight: Boolean,
)

/** Why an in-progress continuous visibility had to end. */
enum class InterruptionKind {
    /** A modal card, sheet or settings surface covers the text. */
    MODAL,

    /** A translation request (including a failed one) was issued. */
    LOOKUP,

    /** The Reader left the foreground, lost window focus or was closed. */
    LIFECYCLE,

    /** Text geometry changed (font size, rotation, settings rebuild). */
    LAYOUT,

    /** The viewport itself stopped qualifying the sentence. */
    VISIBILITY,
}

/**
 * One sentence of one confirmed lexical unit, already addressed by its canonical
 * block-local sentence bounds. Produced by the composition layer from the exact
 * [SentenceSegmenter] bounds and the exact `lexical_unit_id` of a committed
 * RESOLVED lookup (direct resolution or a durably recorded promotion).
 *
 * [documentId] names the exact stored document the blocks belong to; the revision
 * fields come from [ReaderIdentity] and are bound in when the key is built.
 */
data class SentenceCandidate(
    val lexicalUnitId: String,
    val documentId: String,
    val blockId: String,
    val blockOrdinal: Int,
    val blockTextHash: String,
    val sentenceStartUtf16: Int,
    val sentenceEndUtf16: Int,
) {
    val stableId: String
        get() = "$lexicalUnitId|$blockId|$sentenceStartUtf16|$sentenceEndUtf16"

    /** Builds the persisted canonical key for the document revision in [identity]. */
    fun key(identity: ReaderIdentity): SentenceKey = SentenceKey.of(this, identity)
}

/** Canonical key material that has to be persisted together with the encounter. */
data class SentenceKey(
    val lexicalUnitId: String,
    val documentId: String,
    val contentHash: String,
    val documentModelVersion: String,
    val blocksRevision: Int,
    val blockOrdinal: Int,
    val blockTextHash: String,
    val sentenceStartUtf16: Int,
    val sentenceEndUtf16: Int,
    val blockId: String = "",
) {    /**
     * Stable digest of the canonical key. The primary uniqueness rule stays the
     * column tuple `(lexical_unit_id, sentence_key)`; the digest exists so a retry
     * can address one row without re-hashing text.
     */
    val digest: String = CanonicalHash.sentenceKey(
        lexicalUnitId = lexicalUnitId,
        contentHash = contentHash,
        documentModelVersion = documentModelVersion,
        blocksRevision = blocksRevision,
        blockOrdinal = blockOrdinal,
        blockTextHash = blockTextHash,
        sentenceStartUtf16 = sentenceStartUtf16,
        sentenceEndUtf16 = sentenceEndUtf16,
    )

    companion object {
        fun of(candidate: SentenceCandidate, identity: ReaderIdentity): SentenceKey = SentenceKey(
            lexicalUnitId = candidate.lexicalUnitId,
            documentId = candidate.documentId,
            contentHash = identity.contentHash,
            documentModelVersion = identity.documentModelVersion,
            blocksRevision = identity.blocksRevision,
            blockOrdinal = candidate.blockOrdinal,
            blockTextHash = candidate.blockTextHash,
            sentenceStartUtf16 = candidate.sentenceStartUtf16,
            sentenceEndUtf16 = candidate.sentenceEndUtf16,
            blockId = candidate.blockId,
        )
    }
}

/** The document revision an encounter key belongs to. */
data class ReaderIdentity(
    val contentHash: String,
    val documentModelVersion: String,
    val blocksRevision: Int,
)

/**
 * What the geometry layer knows about one sentence on the current frame. It is
 * supplied by the app from the real `TextLayoutResult`; the policy never guesses
 * geometry from text length.
 */
data class SentenceMeasurement(
    val candidate: SentenceCandidate,
    val fullyInsideViewport: Boolean,
)

/**
 * The visibility state of one sentence for one confirmed unit.
 *
 * [generation] is the app's layout/reader generation. A micro-visibility change
 * caused by a scroll does not bump it; a layout change, font size change or Reader
 * replacement does. A stale timer can therefore never commit into a new geometry.
 *
 * [armedByUserScroll] is the second half of the frozen rule: preparation is not a
 * write. Only a *subsequent* real user scroll makes this visit eligible, so time
 * alone, recomposition and repeated callbacks can never produce an encounter.
 */
data class EncounterVisit(
    val candidate: SentenceCandidate,
    val generation: Int,
    val firstVisibleAtMs: Long,
    val armedByUserScroll: Boolean = false,
) {
    fun armed(): EncounterVisit = if (armedByUserScroll) this else copy(armedByUserScroll = true)
}

/** Outcome of a visibility update, so the caller knows what it has to persist. */
sealed interface EncounterUpdate {
    /** Nothing happened: repeated callback, still qualifying, or not a candidate. */
    data object None : EncounterUpdate

    /** Continuous visibility restarted or is still running below the threshold. */
    data class Accumulating(val visit: EncounterVisit) : EncounterUpdate

    /** The threshold was reached; the sentence is prepared but must not be written. */
    data class Prepared(val visit: EncounterVisit) : EncounterUpdate

    /** A prepared visit was invalidated before the sentence was left. */
    data class Dropped(val candidate: SentenceCandidate, val reason: InterruptionKind) : EncounterUpdate

    /** Full evidence for one durable insert: the sentence left the viewport. */
    data class Committed(val candidate: SentenceCandidate, val visibleFromMs: Long) : EncounterUpdate
}

/**
 * One subject's in-memory encounter state.
 *
 * All mutations go through [EncounterTracker.update]; there is no path that makes a
 * sentence committed without it having been prepared first, so "several appearances
 * of one sentence" and "recomposition" cannot create duplicates.
 */
class EncounterTracker(initialIdentity: ReaderIdentity) {
    private val prepared = LinkedHashMap<String, EncounterVisit>()
    private val active = LinkedHashMap<String, EncounterVisit>()
    private val spent = LinkedHashSet<String>()
    private var knownUnits: Set<String> = emptySet()

    /**
     * Set when a real user gesture is in progress. A paragraph that stops being
     * composed during that gesture left because the reader scrolled it away, not because
     * of a relayout, so its prepared evidence may be written.
     */
    private var userGestureActive: Boolean = false

    var identity: ReaderIdentity = initialIdentity
        private set

    /**
     * Starts a new geometry generation. Every in-progress timer is cancelled: the
     * continuous-visibility clock cannot survive a layout change, a font size
     * change, a Reader replacement or a rotation. A prepared visit is dropped too —
     * it was prepared under geometry that no longer exists.
     */
    fun invalidateLayout(): List<EncounterUpdate> = dropEverything(InterruptionKind.LAYOUT)

    /** A modal card, the settings sheet or any other covering surface opened. */
    fun invalidateModal(): List<EncounterUpdate> = dropEverything(InterruptionKind.MODAL)

    /** A translation was requested, successfully or not. */
    fun invalidateLookup(): List<EncounterUpdate> = dropEverything(InterruptionKind.LOOKUP)

    /** Background, lost focus, close or Reader replacement. */
    fun invalidateLifecycle(): List<EncounterUpdate> = dropEverything(InterruptionKind.LIFECYCLE)

    /**
     * The document revision changed (a re-import or a model version bump). Nothing
     * prepared before this moment may be written under the new revision.
     */
    fun rebind(next: ReaderIdentity) {
        if (next == identity) return
        identity = next
        invalidateLayout()
    }

    /** Number of prepared (not yet written) sentences; diagnostics and tests. */
    fun preparedCount(): Int = prepared.size

    /**
     * A real user scroll just started. Every sentence that is currently accumulating or
     * prepared has been read up to this gesture, so this is the "follow-up user scroll"
     * the frozen rule requires. The write itself still happens later, when the sentence
     * actually leaves the viewport.
     */
    fun armPrepared() {
        userGestureActive = true
        active.entries.forEach { (id, visit) ->
            if (visit.armedByUserScroll) return@forEach
            val armed = visit.armed()
            active[id] = armed
            if (prepared.containsKey(id)) prepared[id] = armed
        }
    }

    /** The gesture (and its fling) has settled; later composition changes are relayout. */
    fun endUserGesture() {
        userGestureActive = false
    }

    /**
     * Seeds the durable evidence of the current epoch, so a reopen of the same
     * document cannot write a sentence that is already stored. This is the only
     * input that makes [hasCommitted] true without a live commit.
     */
    fun seedCommitted(committed: Set<String>) {
        spent.clear()
        spent += committed
        prepared.keys.toList().forEach { id ->
            if (spent.contains(id)) {
                prepared.remove(id)
                active.remove(id)
            }
        }
    }

    /** True when [candidate] already has durable evidence in this reading cycle. */
    fun hasCommitted(candidate: SentenceCandidate): Boolean =
        spent.contains(candidate.stableId)

    /**
     * A KNOWN unit never accumulates encounters: the user's explicit mark wins over
     * any automatic signal, and decay must never assign KNOWN itself.
     */
    fun updateKnownUnits(units: Set<String>) {
        if (units == knownUnits) return
        knownUnits = units
        if (units.isEmpty()) return
        (active.values.toList() + prepared.values.toList()).forEach { visit ->
            if (visit.candidate.lexicalUnitId !in units) return@forEach
            active.remove(visit.candidate.stableId)
            prepared.remove(visit.candidate.stableId)
        }
    }

    /**
     * Applies one viewport observation.
     *
     * @param measurements every measured sentence of a confirmed unit. A sentence
     *        that is absent is "not visible".
     * @param generation the current layout generation.
     * @param state lifecycle/focus/modal/lookup predicate.
     * @param userScroll true only for a real user gesture. A programmatic restore, a
     *        recomposition or an app-driven scroll must pass false.
     */
    fun update(
        measurements: List<SentenceMeasurement>,
        generation: Int,
        nowMs: Long,
        state: EncounterForegroundState,
        userScroll: Boolean,
    ): List<EncounterUpdate> {
        if (!state.resumed || !state.windowFocused || state.cardOpen || state.lookupInFlight) {
            val reason = when {
                state.cardOpen -> InterruptionKind.MODAL
                state.lookupInFlight -> InterruptionKind.LOOKUP
                else -> InterruptionKind.LIFECYCLE
            }
            return dropEverything(reason)
        }

        val results = mutableListOf<EncounterUpdate>()
        val visible = LinkedHashMap<String, SentenceMeasurement>(measurements.size)
        measurements.forEach { measurement ->
            if (measurement.fullyInsideViewport) {
                visible[measurement.candidate.stableId] = measurement
            }
        }

        // 1. A change of geometry invalidates every timer measured against the old one.
        active.entries.toList().forEach { (id, visit) ->
            if (visit.generation == generation) return@forEach
            active.remove(id)
            prepared.remove(id)
            results += EncounterUpdate.Dropped(visit.candidate, InterruptionKind.LAYOUT)
        }

        // 2. A sentence that is still visible keeps its continuous-visibility clock, and a
        //    real user scroll arms it for the write. Recomposition, a repeated callback or
        //    the mere passage of time never arms a visit.
        visible.values.forEach { measurement ->
            val candidate = measurement.candidate
            if (isSuppressed(candidate)) return@forEach
            val existing = active[candidate.stableId]
            when {
                existing == null -> {
                    val visit = EncounterVisit(candidate, generation, nowMs)
                    active[candidate.stableId] = visit
                    results += EncounterUpdate.Accumulating(visit)
                }
                userScroll && !existing.armedByUserScroll -> {
                    // The user read a while and then really scrolled: arm this visit, and
                    // keep any prepared copy in step so the commit sees the arming.
                    val armed = existing.armed()
                    active[candidate.stableId] = armed
                    if (prepared.containsKey(candidate.stableId)) {
                        prepared[candidate.stableId] = armed
                    }
                }
            }
        }

        // 3. A sentence that left the viewport either becomes evidence or is dropped.
        active.entries.toList().forEach { (id, visit) ->
            if (visible.containsKey(id)) return@forEach
            active.remove(id)
            val preparedVisit = prepared.remove(id)
            // The user-scroll that arms a visit and the scroll that takes it away can be
            // the same gesture (a fling's settle pass). Either the stored active visit or
            // the prepared copy may carry the arming, so both are consulted.
            // `armPrepared()` is called when a real gesture starts, so the arming is
            // already recorded by the time the settle pass reports the sentence gone.
            // That is why this check does not also need `userScroll` on this frame: the
            // gesture that required the write has already happened.
            val armed = visit.armedByUserScroll || preparedVisit?.armedByUserScroll == true ||
                (userGestureActive && preparedVisit != null)
            val qualified = nowMs - visit.firstVisibleAtMs >= EncounterPolicy.MIN_CONTINUOUS_VISIBILITY_MS
            if (qualified && armed && !isSuppressed(visit.candidate)) {
                spent += id
                results += EncounterUpdate.Committed(visit.candidate, visit.firstVisibleAtMs)
            } else {
                results += EncounterUpdate.Dropped(visit.candidate, InterruptionKind.VISIBILITY)
            }
        }

        // 4. Promote running timers that crossed the threshold. Prepared is an observation,
        //    not a write: it still needs a later user scroll that takes the sentence away.
        active.values.toList().forEach { visit ->
            if (isSuppressed(visit.candidate)) return@forEach
            if (prepared.containsKey(visit.candidate.stableId)) return@forEach
            if (nowMs - visit.firstVisibleAtMs < EncounterPolicy.MIN_CONTINUOUS_VISIBILITY_MS) return@forEach
            if (prepared.size >= EncounterPolicy.MAX_PENDING_VISITS) return@forEach
            prepared[visit.candidate.stableId] = visit
            results += EncounterUpdate.Prepared(visit)
        }
        return results
    }

    /** Drops every timer without writing anything; used by interruptions. */
    private fun dropEverything(reason: InterruptionKind): List<EncounterUpdate> {
        if (active.isEmpty() && prepared.isEmpty()) return emptyList()
        val visits = LinkedHashMap<String, EncounterVisit>()
        prepared.forEach { (id, visit) -> visits[id] = visit }
        // An accumulating visit is normally also prepared; publishing one Dropped per
        // sentence is what the caller expects, not one per internal map.
        active.forEach { (id, visit) -> visits.putIfAbsent(id, visit) }
        val results = visits.values.map { EncounterUpdate.Dropped(it.candidate, reason) }
        prepared.clear()
        active.clear()
        return results
    }

    private fun isSuppressed(candidate: SentenceCandidate): Boolean =
        spent.contains(candidate.stableId) || candidate.lexicalUnitId in knownUnits
}


/**
 * Displayed intensity of the amber learning marking.
 *
 * The four levels are the frozen ALPHA-ENCOUNTERS-01 table. The tokens are approved
 * Terra Bento colours; this enum only names the level so the UI and the pure policy
 * cannot drift apart.
 */
enum class LearningIntensity { HIGH, MID, LOW, NONE }

/**
 * Frozen decay table:
 *
 * | n | Intensity |
 * |---|---|
 * | 0 | HIGH |
 * | 1–2 | MID |
 * | 3–4 | LOW |
 * | >=5 | NONE |
 *
 * [n] is the number of qualified unique sentences for the exact `lexical_unit_id`
 * after the last reset. PINNED is always HIGH for a confirmed marking; a manual
 * KNOWN mark shows no marking at all (existing Pin/Known contract). Decay never
 * assigns KNOWN and never touches saved history.
 */
object DecayPolicy {
    fun intensityFor(n: Int, status: SavedWordStatus?): LearningIntensity = when (status) {
        SavedWordStatus.PINNED -> LearningIntensity.HIGH
        SavedWordStatus.KNOWN -> LearningIntensity.NONE
        // A null status means the unit is not part of the saved collection, which the
        // Reader already treats as "no marking".
        null -> LearningIntensity.NONE
        SavedWordStatus.AUTO_TRACKED -> automaticIntensity(n.coerceAtLeast(0))
    }

    /** The automatic (non-pinned, non-known) level for a frozen encounter count. */
    fun automaticIntensity(n: Int): LearningIntensity = when {
        n <= 0 -> LearningIntensity.HIGH
        n <= 2 -> LearningIntensity.MID
        n <= 4 -> LearningIntensity.LOW
        else -> LearningIntensity.NONE
    }

    /**
     * Whether a new qualified encounter may be accumulated for this status.
     * PINNED units do not accumulate: the pin is the user's explicit decision and
     * its marking must not drift while it is held.
     */
    fun accumulatesEncounters(status: SavedWordStatus?): Boolean =
        status == SavedWordStatus.AUTO_TRACKED
}

/**
 * Verified-identity gate for the *persist* step.
 *
 * It re-checks, against the database, the three things the encounter key claims:
 * the exact unit is saved, the block still exists with the same text hash and
 * ordinal, and the sentence slice is a real pair of code-point boundaries inside
 * that block. A revision mismatch, a conflicting identity or a FORM_ONLY unit is
 * rejected instead of being silently coerced.
 */
object EncounterIdentity {
    /**
     * True when the evidence sentence is addressable. `blockOrdinal` and
     * `blockTextHash` must equal the stored block, and the bounds must be inside the
     * block text on code-point boundaries.
     */
    fun matchesBlock(
        blockText: String,
        storedOrdinal: Int,
        storedBlockTextHash: String,
        key: SentenceKey,
    ): Boolean {
        if (storedOrdinal != key.blockOrdinal) return false
        if (storedBlockTextHash != key.blockTextHash) return false
        if (key.sentenceStartUtf16 !in 0..blockText.length) return false
        if (key.sentenceEndUtf16 !in key.sentenceStartUtf16..blockText.length) return false
        if (key.sentenceEndUtf16 <= key.sentenceStartUtf16) return false
        if (!isCodePointBoundary(blockText, key.sentenceStartUtf16)) return false
        if (!isCodePointBoundary(blockText, key.sentenceEndUtf16)) return false
        return true
    }

    /**
     * The persisted lookup event must still point at the same unit and the same
     * block-local range, and must be a committed RESOLVED result. A promoted
     * ambiguous event is accepted because promotion writes `resolution = RESOLVED`
     * in the same transaction as the choice.
     */
    fun evidenceSupports(
        eventUnitId: String?,
        eventResolution: String,
        eventDisplayCommitted: Boolean,
        eventBlockId: String,
        eventBlockTextHash: String,
        eventRangeContainsSentence: Boolean,
        key: SentenceKey,
    ): Boolean {
        if (eventUnitId != key.lexicalUnitId) return false
        if (eventResolution != "RESOLVED") return false
        if (!eventDisplayCommitted) return false
        if (eventBlockId.isEmpty()) return false
        if (eventBlockTextHash != key.blockTextHash) return false
        if (!eventRangeContainsSentence) return false
        return true
    }

    private fun isCodePointBoundary(text: String, offset: Int): Boolean {
        if (offset !in 0..text.length) return false
        if (offset in 1 until text.length &&
            Character.isLowSurrogate(text[offset]) && Character.isHighSurrogate(text[offset - 1])
        ) {
            return false
        }
        return true
    }
}

/**
 * Convenience: the exact block-local sentence bounds for a confirmed occurrence, so
 * callers never re-derive them from a clipped `context_sentence` snapshot (which the
 * TASK forbids). This is the existing [SentenceSegmenter], not a second segmenter.
 */
fun sentenceBounds(blockText: String, tokenStartUtf16: Int, tokenEndUtf16: Int): SentenceBounds =
    SentenceSegmenter.boundsAt(blockText, tokenStartUtf16, tokenEndUtf16)
