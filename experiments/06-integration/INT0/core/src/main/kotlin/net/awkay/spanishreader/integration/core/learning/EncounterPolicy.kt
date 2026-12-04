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

    /** Upper bound of sentences that may hold prepared evidence at once. */
    const val MAX_PENDING_VISITS: Int = 32

    /**
     * Minimum real scroll displacement that can carry a whole line out of the viewport.
     * A smaller movement cannot hide a sentence that was fully visible.
     */
    const val MIN_LIST_DISPLACEMENT_PX: Float = 24f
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
    /** A modal card, sheet, popover or settings surface covers the text. */
    MODAL,

    /** A translation request (including a failed one) was issued. */
    LOOKUP,

    /** The Reader left the foreground, lost window focus or was closed. */
    LIFECYCLE,

    /** Text geometry changed (font size, rotation, settings rebuild). */
    LAYOUT,

    /** The viewport itself stopped qualifying the sentence. */
    VISIBILITY,

    /** The text moved: time must never accumulate while scrolling. */
    MOVEMENT,

    /** A programmatic move (anchor restore, app-driven jump) is not reading activity. */
    PROGRAMMATIC,
}

/**
 * One sentence of one confirmed lexical unit, addressed by its canonical block-local
 * bounds.
 *
 * [expectedEpoch] and [evidenceLookupEventId] are captured when the candidate is
 * created from durable state, never re-read at write time: a decay reset that happens
 * after qualification must reject the write transactionally instead of silently
 * contributing the sentence to the new cycle.
 */
data class SentenceCandidate(
    val lexicalUnitId: String,
    val documentId: String,
    val blockId: String,
    val blockOrdinal: Int,
    val blockTextHash: String,
    val sentenceStartUtf16: Int,
    val sentenceEndUtf16: Int,
    val expectedEpoch: Int,
    val evidenceLookupEventId: String,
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
) {
    /**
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
 *
 * [measured] is the important distinction: when the paragraph is not composed (a
 * LazyColumn disposes off-screen items) there is **no** geometry at all, and an
 * absent measurement must never be read as "the sentence left the viewport".
 *
 * [topPx]/[bottomPx] are window coordinates, used to prove displacement out of the
 * viewport when the paragraph is disposed before the settle pass.
 */
data class SentenceMeasurement(
    val candidate: SentenceCandidate,
    val fullyInsideViewport: Boolean,
    val measured: Boolean = true,
    val topPx: Float = Float.NaN,
    val bottomPx: Float = Float.NaN,
) {
    val hasGeometry: Boolean get() = measured && !topPx.isNaN() && !bottomPx.isNaN()
}

/** Last known vertical geometry of one sentence, in window coordinates. */
data class SentenceGeometry(val topPx: Float, val bottomPx: Float)

/**
 * The continuous-visibility state of one sentence for one confirmed unit.
 *
 * [dwellStartedAtMs] only ever advances while the Reader is stationary: movement
 * cancels the dwell, so time never accumulates in motion.
 *
 * [dwellGesture] is the number of completed user gestures at the moment this dwell
 * began. A commit requires a *strictly later* gesture, which is what stops a single
 * gesture from both establishing the dwell and resolving the write.
 */
data class EncounterVisit(
    val candidate: SentenceCandidate,
    val generation: Int,
    val dwellStartedAtMs: Long,
    val dwellGesture: Int,
    /**
     * The one gesture that currently owns the permission to write this visit, or null.
     * It is set only when a real gesture starts and is cleared when that gesture
     * settles without proving the sentence left the viewport.
     */
    val armedGesture: Int? = null,
) {
    val lexicalUnitId: String get() = candidate.lexicalUnitId
}

/** Outcome of a visibility update, so the caller knows what it has to persist. */
sealed interface EncounterUpdate {
    /** Continuous visibility started or is still running below the threshold. */
    data class Accumulating(val visit: EncounterVisit) : EncounterUpdate

    /** The threshold was reached while stationary; the sentence is prepared. */
    data class Prepared(val visit: EncounterVisit) : EncounterUpdate

    /** An unfinished visit was invalidated; nothing may be written. */
    data class Dropped(val candidate: SentenceCandidate, val reason: InterruptionKind) : EncounterUpdate

    /** Full evidence for one durable insert: a later user scroll took it away. */
    data class Committed(val visit: EncounterVisit) : EncounterUpdate
}

/**
 * One subject's in-memory encounter state.
 *
 * The required sequence is enforced here and nowhere else:
 *
 * 1. a real user scroll starts and stops;
 * 2. while stationary, the sentence stays fully inside the viewport;
 * 3. that continuous dwell reaches 2000 ms;
 * 4. the visit becomes prepared;
 * 5. a *later* user scroll carries the sentence out of the viewport;
 * 6. only then is a durable write announced.
 *
 * There is no path that commits from elapsed time alone, from a single gesture, or
 * from a layout measurement that merely vanished.
 */
class EncounterTracker(initialIdentity: ReaderIdentity) {
    /** Visits that reached the threshold while stationary. */
    private val prepared = LinkedHashMap<String, EncounterVisit>()

    /** Visits that are accumulating continuous visibility right now. */
    private val active = LinkedHashMap<String, EncounterVisit>()

    /** Sentences already written in this reading cycle, confirmed by the database. */
    private val spent = LinkedHashSet<String>()

    /**
     * Sentences announced as committed but not yet confirmed durable. A pending entry
     * blocks a duplicate announcement, but it is released again when the write is
     * rejected or fails, so a failed write never becomes a permanent suppression.
     */
    private val pending = LinkedHashSet<String>()

    /** PINNED units never accumulate: the pin is the user's own decision. */
    private var pinnedUnits: Set<String> = emptySet()

    /**
     * User gestures started so far. The counter advances at gesture *start*, because
     * the gesture that takes a prepared sentence away is itself the "subsequent user
     * scroll" the frozen rule requires; its settle pass may only arrive after the
     * movement has already stopped.
     */
    private var gestureIndex: Int = 0

    /** True between `onUserScrollStarted` and `onUserScrollStopped`. */
    private var gestureInProgress: Boolean = false

    /** True once at least one real user gesture has completed. */
    private var hasScrolled: Boolean = false

    /** Candidate ids that had real geometry during the current gesture. */
    private val gestureMeasured = LinkedHashSet<String>()

    /** Of those, the ids that were fully visible on their last observation. */
    private val lastMeasurementVisible = LinkedHashMap<String, Boolean>()

    /** Whether each measured id was present in the most recent observation. */
    private val lastMeasurementPresent = LinkedHashMap<String, Boolean>()

    /**
     * Scroll offset of the list at the start of the current gesture and at the latest
     * observation. A real displacement proves that the content actually moved, which is
     * the only acceptable substitute when a paragraph is disposed before it can be
     * measured outside the viewport.
     */
    private var gestureStartScrollOffset: Float? = null
    private var lastScrollOffset: Float? = null

    /**
     * The one gesture whose settle observation may still decide a commit, or null.
     * Exactly one observation after the gesture stops is allowed; every later
     * observation is unrelated to that gesture and must not write.
     */
    private var settlePendingGesture: Int? = null

    var identity: ReaderIdentity = initialIdentity
        private set

    /** Geometry changed: no timer measured against the old layout may survive. */
    fun invalidateLayout(): List<EncounterUpdate> = dropEverything(InterruptionKind.LAYOUT)

    /** A covering surface opened: quick popover, FullCard, settings. */
    fun invalidateModal(): List<EncounterUpdate> = dropEverything(InterruptionKind.MODAL)

    /** A translation was requested, successfully or not. */
    fun invalidateLookup(): List<EncounterUpdate> = dropEverything(InterruptionKind.LOOKUP)

    /** Background, lost focus, close or Reader replacement. */
    fun invalidateLifecycle(): List<EncounterUpdate> = dropEverything(InterruptionKind.LIFECYCLE)

    /** The document revision changed; nothing prepared before it may be written. */
    fun rebind(next: ReaderIdentity) {
        if (next == identity) return
        identity = next
        invalidateLayout()
    }

    /** Number of prepared (not yet written) sentences; diagnostics and tests. */
    fun preparedCount(): Int = prepared.size

    /** True when [candidate] already has durable evidence in this reading cycle. */
    fun hasCommitted(candidate: SentenceCandidate): Boolean =
        spent.contains(candidate.stableId)

    /** True while a commit for [candidate] is announced but not yet confirmed. */
    fun isPending(candidate: SentenceCandidate): Boolean =
        pending.contains(candidate.stableId)

    /**
     * The durable write for [candidate] succeeded (inserted or a confirmed duplicate).
     * Only now does the sentence become permanently spent.
     */
    fun confirmCommitted(candidate: SentenceCandidate) {
        pending.remove(candidate.stableId)
        spent += candidate.stableId
    }

    /**
     * The durable write for [candidate] was rejected or failed. The pending marker is
     * released without any retry; a later, separately qualified visit of the same
     * sentence is allowed again.
     */
    fun releasePending(candidate: SentenceCandidate) {
        pending.remove(candidate.stableId)
    }

    /**
     * Only PINNED blocks accumulation. A KNOWN unit still accumulates, because a
     * later confirmed lookup reactivates its automatic marking and that reactivated
     * marking takes part in decay.
     */
    fun updatePinnedUnits(units: Set<String>) {
        if (units == pinnedUnits) return
        pinnedUnits = units
        if (units.isEmpty()) return
        (active.values.toList() + prepared.values.toList()).forEach { visit ->
            if (visit.lexicalUnitId !in units) return@forEach
            active.remove(visit.candidate.stableId)
            prepared.remove(visit.candidate.stableId)
        }
    }

    /**
     * Seeds the durable evidence of the current cycle so a reopen cannot write a
     * sentence that is already stored. This is the only input that makes
     * [hasCommitted] true without a live commit.
     */
    fun seedCommitted(committed: Set<String>) {
        spent.clear()
        pending.clear()
        spent += committed
        prepared.keys.toList().forEach { id ->
            if (spent.contains(id)) {
                active.remove(id)
                prepared.remove(id)
            }
        }
    }

    /**
     * A real user gesture began. Movement cancels every *unprepared* dwell: time must
     * not accumulate while the text is moving, and a gesture may never be the one that
     * both starts and ends a dwell.
     */
    /**
     * A real user gesture began. Movement cancels every *unprepared* dwell and arms the
     * already prepared ones for this specific gesture only.
     *
     * Arming is deliberately per gesture: the permission to write a prepared sentence
     * belongs to the gesture that is in flight now, and expires when that gesture settles
     * without carrying the sentence out of the viewport.
     */
    fun onUserScrollStarted(): List<EncounterUpdate> {
        gestureInProgress = true
        gestureIndex += 1
        hasScrolled = true
        settlePendingGesture = null
        gestureMeasured.clear()
        lastMeasurementVisible.clear()
        gestureStartScrollOffset = null
        val results = mutableListOf<EncounterUpdate>()
        active.entries.toList().forEach { (id, visit) ->
            if (prepared.containsKey(id)) {
                // This gesture now owns the decision for the prepared visit.
                val armed = visit.copy(armedGesture = gestureIndex)
                active[id] = armed
                prepared[id] = armed
                return@forEach
            }
            active.remove(id)
            results += EncounterUpdate.Dropped(visit.candidate, InterruptionKind.MOVEMENT)
        }
        prepared.keys.toList().forEach { id ->
            val visit = prepared[id] ?: return@forEach
            if (visit.armedGesture == gestureIndex) return@forEach
            prepared[id] = visit.copy(armedGesture = gestureIndex)
        }
        return results
    }

    /**
     * The gesture and its fling stopped. Any arming from this gesture that did not prove
     * an exit is revoked: a prepared sentence that is still visible after the settle must
     * not be written by a later unrelated event.
     */
    fun onUserScrollStopped(): List<EncounterUpdate> {
        gestureInProgress = false
        // The very next observation is the gesture's settle snapshot and may decide a
        // commit from the geometry seen during this gesture. Anything after it is
        // unrelated and expires the permission.
        settlePendingGesture = gestureIndex
        return emptyList()
    }

    /**
     * Drops any arming or geometry that belonged to a gesture which is no longer current.
     * Called at the start of an observation that is not that gesture's settle pass.
     */
    private fun expireFinishedGesture() {
        // While a gesture is in flight its ownership is current, not finished.
        if (gestureInProgress) return
        // The single observation after the gesture stops is that gesture's settle pass.
        if (settlePendingGesture != null && settlePendingGesture == gestureIndex) return
        if (gestureMeasured.isEmpty() && prepared.none { it.value.armedGesture != null }) return
        gestureMeasured.clear()
        lastMeasurementVisible.clear()
        prepared.entries.toList().forEach { (id, visit) ->
            if (visit.armedGesture != null) prepared[id] = visit.copy(armedGesture = null)
        }
        active.entries.toList().forEach { (id, visit) ->
            if (visit.armedGesture != null) active[id] = visit.copy(armedGesture = null)
        }
    }

    /** A programmatic move (anchor restore, app-driven jump) is not reading activity. */
    fun onProgrammaticScroll(): List<EncounterUpdate> {
        gestureInProgress = false
        return dropEverything(InterruptionKind.PROGRAMMATIC)
    }

    /**
     * Applies one viewport observation.
     *
     * @param measurements every candidate the caller could measure. A candidate missing
     *        from this list has no geometry at all; that is never evidence of exit.
     * @param state lifecycle/focus/modal/lookup predicate.
     */
    fun update(
        measurements: List<SentenceMeasurement>,
        generation: Int,
        nowMs: Long,
        state: EncounterForegroundState,
        scrollOffsetPx: Float? = null,
    ): List<EncounterUpdate> {
        if (scrollOffsetPx != null) {
            if (gestureInProgress && gestureStartScrollOffset == null) {
                gestureStartScrollOffset = scrollOffsetPx
            }
            lastScrollOffset = scrollOffsetPx
        }
        if (!state.resumed || !state.windowFocused || state.cardOpen || state.lookupInFlight) {
            val reason = when {
                state.cardOpen -> InterruptionKind.MODAL
                state.lookupInFlight -> InterruptionKind.LOOKUP
                else -> InterruptionKind.LIFECYCLE
            }
            return dropEverything(reason)
        }

        expireFinishedGesture()
        val isSettlePass = settlePendingGesture == gestureIndex
        val results = mutableListOf<EncounterUpdate>()
        val visible = LinkedHashMap<String, SentenceMeasurement>(measurements.size)
        measurements.forEach { measurement ->
            if (measurement.fullyInsideViewport) {
                visible[measurement.candidate.stableId] = measurement
            }
        }
        lastMeasurementPresent.keys.toList().forEach { lastMeasurementPresent[it] = false }
        measurements.forEach { measurement ->
            if (!measurement.hasGeometry) return@forEach
            val id = measurement.candidate.stableId
            gestureMeasured += id
            lastMeasurementVisible[id] = measurement.fullyInsideViewport
            lastMeasurementPresent[id] = true
        }

        // 1. A change of geometry invalidates every timer measured against the old one.
        active.entries.toList().forEach { (id, visit) ->
            if (visit.generation == generation) return@forEach
            active.remove(id)
            prepared.remove(id)
            results += EncounterUpdate.Dropped(visit.candidate, InterruptionKind.LAYOUT)
        }

        // 2. A prepared visit is decided by the settle snapshot of the gesture that owns
        //    it, never by an arbitrary later observation. While the owning gesture is
        //    still in flight the visit is simply held: movement has already revoked the
        //    dwell for unprepared visits, but a prepared one keeps its claim until the
        //    gesture can be evaluated.
        val owningGesture = prepared.values.mapNotNull { it.armedGesture }.toSet()
        val deciding = isSettlePass && owningGesture.contains(gestureIndex)
        prepared.entries.toList().forEach { (id, visit) ->
            if (visible.containsKey(id)) return@forEach
            val ownsThisGesture = visit.armedGesture == gestureIndex
            when {
                // A prepared sentence seen outside the viewport during its own gesture is
                // already proven; the settle snapshot confirms it.
                ownsThisGesture && exitProven(id) && !isSuppressed(visit.candidate) -> {
                    prepared.remove(id)
                    active.remove(id)
                    pending += id
                    results += EncounterUpdate.Committed(visit)
                }
                // Without a proving gesture, a prepared sentence that stops being composed
                // is dropped. That includes the LazyColumn disposal case, which is not
                // evidence of a user scroll.
                !gestureInProgress || (deciding && ownsThisGesture) -> {
                    prepared.remove(id)
                    active.remove(id)
                    results += EncounterUpdate.Dropped(visit.candidate, InterruptionKind.VISIBILITY)
                }
                // Otherwise: gesture still running, leave the claim untouched.
                else -> Unit
            }
        }
        active.entries.toList().forEach { (id, visit) ->
            if (visible.containsKey(id)) return@forEach
            if (prepared.containsKey(id)) return@forEach
            active.remove(id)
            results += EncounterUpdate.Dropped(visit.candidate, InterruptionKind.VISIBILITY)
        }

        if (isSettlePass) {
            // The settle snapshot has now been consumed; a later observation can never
            // retroactively write this gesture.
            settlePendingGesture = null
            prepared.entries.toList().forEach { (id, visit) ->
                if (visit.armedGesture != null) prepared[id] = visit.copy(armedGesture = null)
            }
            active.entries.toList().forEach { (id, visit) ->
                if (visit.armedGesture != null) active[id] = visit.copy(armedGesture = null)
            }
        }

        // 3. Continuous visibility is only measurable while the text is stationary and
        //    only after at least one real user gesture has completed.
        if (gestureInProgress || !hasScrolled) return results

        visible.values.forEach { measurement ->
            val candidate = measurement.candidate
            if (isSuppressed(candidate)) return@forEach
            if (active.containsKey(candidate.stableId)) return@forEach
            val visit = EncounterVisit(
                candidate = candidate,
                generation = generation,
                dwellStartedAtMs = nowMs,
                dwellGesture = gestureIndex,
            )
            active[candidate.stableId] = visit
            results += EncounterUpdate.Accumulating(visit)
        }

        // 4. Promote dwells that reached the threshold. Prepared is an observation, not
        //    a write: it still needs a later user gesture that takes the sentence away.
        active.values.toList().forEach { visit ->
            if (prepared.containsKey(visit.candidate.stableId)) return@forEach
            if (isSuppressed(visit.candidate)) return@forEach
            if (nowMs - visit.dwellStartedAtMs < EncounterPolicy.MIN_CONTINUOUS_VISIBILITY_MS) return@forEach
            if (prepared.size >= EncounterPolicy.MAX_PENDING_VISITS) return@forEach
            prepared[visit.candidate.stableId] = visit
            results += EncounterUpdate.Prepared(visit)
        }
        return results
    }

    /**
     * Positive evidence that the sentence really left the viewport during the owning
     * gesture.
     *
     * Two acceptable proofs:
     *  - it was measured during this gesture and its final geometry is outside the
     *    viewport, or
     *  - it was measured during this gesture while visible and is now absent from the
     *    composed measurements, which can only happen when the gesture carried it out.
     *
     * A sentence that was only ever absent — the LazyColumn disposal case — proves
     * nothing, so an unrelated layout change can never turn into a write.
     */
    /**
     * Positive proof that the owning gesture carried the sentence out.
     *
     * Either it was measured during this gesture and the last geometry was *outside*
     * the viewport, or it was measured during this gesture while visible and has since
     * left the composed set. A candidate first seen only in this gesture's settle pass
     * (no earlier geometry) is not proof; that is the LazyColumn disposal case.
     */
    private fun exitProven(id: String): Boolean {
        if (id !in gestureMeasured) return false
        val lastVisible = lastMeasurementVisible[id]
        return when (lastVisible) {
            // Measured outside the viewport by real geometry during this gesture.
            false -> true
            // Was visible, is now absent: only acceptable when the list itself really
            // moved by at least a line, which is what carried it out.
            true -> !lastMeasurementPresent[id].orFalse() && listReallyMoved()
            null -> false
        }
    }

    /**
     * True when the scroll offset advanced during this gesture by at least the amount
     * that can hide a line. A missing measurement plus a stationary list is a relayout,
     * not an exit.
     */
    private fun listReallyMoved(): Boolean {
        val start = gestureStartScrollOffset ?: return false
        val now = lastScrollOffset ?: return false
        return kotlin.math.abs(now - start) >= EncounterPolicy.MIN_LIST_DISPLACEMENT_PX
    }

    private fun Boolean?.orFalse(): Boolean = this == true

    /** Drops every timer without writing anything; used by interruptions. */
    private fun dropEverything(reason: InterruptionKind): List<EncounterUpdate> {
        if (active.isEmpty() && prepared.isEmpty()) return emptyList()
        val visits = LinkedHashMap<String, EncounterVisit>()
        prepared.forEach { (id, visit) -> visits[id] = visit }
        active.forEach { (id, visit) -> visits.putIfAbsent(id, visit) }
        val results = visits.values.map { EncounterUpdate.Dropped(it.candidate, reason) }
        prepared.clear()
        active.clear()
        return results
    }

    private fun isSuppressed(candidate: SentenceCandidate): Boolean =
        spent.contains(candidate.stableId) ||
            pending.contains(candidate.stableId) ||
            candidate.lexicalUnitId in pinnedUnits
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
 * after the last reset. PINNED is always HIGH for a confirmed marking. Decay never
 * assigns KNOWN and never touches saved history.
 */
object DecayPolicy {
    /** The automatic (non-pinned) level for a frozen encounter count. */
    fun automaticIntensity(n: Int): LearningIntensity = when {
        n <= 0 -> LearningIntensity.HIGH
        n <= 2 -> LearningIntensity.MID
        n <= 4 -> LearningIntensity.LOW
        else -> LearningIntensity.NONE
    }

    /**
     * Whether a new qualified encounter may be accumulated for this status.
     *
     * PINNED units do not accumulate: the pin is the user's explicit decision and its
     * marking must not drift while it is held. KNOWN still accumulates, because a
     * strictly later confirmed lookup reactivates the automatic marking without
     * clearing KNOWN, and that reactivated marking takes part in decay.
     */
    fun accumulatesEncounters(status: SavedWordStatus?): Boolean = when (status) {
        SavedWordStatus.AUTO_TRACKED, SavedWordStatus.KNOWN -> true
        SavedWordStatus.PINNED, null -> false
    }
}

/**
 * Verified-identity gate for qualification and for the durable insert.
 *
 * Every rule here is re-applied inside the insert transaction: a candidate that was
 * valid when it was indexed may be stale by the time it would be written.
 */
object EncounterIdentity {
    /** The only unit kind that carries a confirmed value. */
    const val CONFIRMED_UNIT_KIND: String = "LEXEME_SENSE"

    /** A committed event that may stand as encounter evidence. */
    const val CONFIRMED_RESOLUTION: String = "RESOLVED"

    /**
     * True when the sentence slice is addressable in the stored block: the ordinal and
     * the block text hash must match, and both bounds must be real code-point
     * boundaries inside the text.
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
     * The stored sentence bounds must be exactly the existing segmenter's bounds for the
     * evidence occurrence. An arbitrary UTF-16 slice is not accepted merely because a
     * resolved lookup happens to sit inside it.
     */
    fun matchesExactSentenceBounds(
        blockText: String,
        evidenceStartUtf16: Int,
        evidenceEndUtf16: Int,
        key: SentenceKey,
    ): Boolean {
        if (evidenceStartUtf16 < 0) return false
        if (evidenceEndUtf16 > blockText.length) return false
        if (evidenceEndUtf16 <= evidenceStartUtf16) return false
        val bounds = SentenceSegmenter.boundsAt(blockText, evidenceStartUtf16, evidenceEndUtf16)
        return bounds.startUtf16 == key.sentenceStartUtf16 &&
            bounds.endUtf16 == key.sentenceEndUtf16
    }

    /**
     * The persisted event must still prove the claimed unit and range. A promoted
     * ambiguous event qualifies because promotion writes the final `resolution` as
     * RESOLVED in the same transaction as the choice.
     */
    fun evidenceSupports(
        eventUnitId: String?,
        eventResolution: String,
        eventDisplayCommitted: Boolean,
        eventUnitKind: String?,
        eventBlockTextHash: String,
        eventRangeInsideSentence: Boolean,
        key: SentenceKey,
    ): Boolean {
        if (eventUnitId != key.lexicalUnitId) return false
        if (eventResolution != CONFIRMED_RESOLUTION) return false
        if (!eventDisplayCommitted) return false
        if (eventUnitKind != CONFIRMED_UNIT_KIND) return false
        if (eventBlockTextHash != key.blockTextHash) return false
        if (!eventRangeInsideSentence) return false
        return true
    }

    /**
     * One exact span may only ever carry one confirmed value. Any second unit, or any
     * unresolved ambiguous event on the same span, makes the span unqualifiable.
     */
    fun spanIsUnambiguous(unitIds: Set<String>, hasUnresolvedAmbiguity: Boolean): Boolean =
        unitIds.size == 1 && !hasUnresolvedAmbiguity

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
