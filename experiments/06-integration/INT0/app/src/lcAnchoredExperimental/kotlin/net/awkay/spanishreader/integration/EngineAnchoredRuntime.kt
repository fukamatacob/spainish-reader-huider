package net.awkay.spanishreader.integration

import android.content.Context
import net.awkay.spanishreader.integration.lcengine.AnchoredEngine

/**
 * The production [AnchoredRuntime]: a thin Android binding over the resident
 * [AnchoredEngine].
 *
 * <p>Responsibilities that belong to the Reader rather than to the engine:
 *
 * * lazy load off the main thread, on the first explicit request;
 * * one serialized execution — the engine already serialises, and the holder
 *   additionally tracks whether a native call is actually in flight;
 * * release after the **factual** completion of the operation using the runtime,
 *   never merely because a coroutine was cancelled;
 * * bounded: a request that is not wanted is dropped, and no unbounded queue is
 *   ever built.
 *
 * <p>The model stays resident for the process. Closing a card never unloads it;
 * only the owner's teardown does, and only once the running operation finished.
 */
class EngineAnchoredRuntime(
    context: Context,
) : AnchoredRuntime {

    private val engine = AnchoredEngine.obtain(context)
    private val lease = AnchoredRuntimeLease { engine.close() }

    override fun unavailableReason(): String? = engine.unavailableReason

    /** The verified runtime generation once loaded; diagnostics only. */
    val generation: String?
        get() = engine.generation

    /** Descriptive measurements of the resident runtime. */
    fun measurements(): AnchoredEngine.Measurements = engine.measurements()

    /** Warm the runtime without running inference; used by managed tests. */
    suspend fun prepare(): String? = engine.ensureLoaded()

    override suspend fun analyze(
        contextText: String,
        tapStart: Int,
        tapEnd: Int,
        isStillWanted: () -> Boolean,
    ): AnchoredRuntime.Observation {
        if (!isStillWanted()) return AnchoredRuntime.Observation.Dropped
        val loadProblem = engine.ensureLoaded()
        if (loadProblem != null) return AnchoredRuntime.Observation.Unavailable(loadProblem)

        val observation = lease.use {
            engine.analyze(
                isStillWanted = isStillWanted,
                contextText = contextText,
                tapStart = tapStart,
                tapEnd = tapEnd,
            )
        } ?: return AnchoredRuntime.Observation.Dropped
        return when (observation) {
            is AnchoredEngine.Analyzed.Dropped -> AnchoredRuntime.Observation.Dropped
            is AnchoredEngine.Analyzed.Unavailable ->
                AnchoredRuntime.Observation.Unavailable(observation.message)
            is AnchoredEngine.Analyzed.Ready -> AnchoredRuntime.Observation.Ready(
                observation.outcome.toRuntimeOutcome(), engine.generation)
        }
    }

    private fun AnchoredEngine.Outcome.toRuntimeOutcome() = AnchoredRuntime.Outcome(
        status = status,
        reason = reason,
        detectedForm = detectedForm,
        detectedKind = detectedKind,
        selectionStatus = selectionStatus,
        sourceSegments = sourceSegments,
        primary = primary,
        targetText = targetText,
        targetSegments = targetSegments,
        baselineStatus = baselineStatus,
        baselinePrimary = baselinePrimary,
        attempted = attempted,
        changedPrimary = changedPrimary,
    )

    /**
     * Release the runtime after the operation that uses it has actually finished.
     *
     * <p>If a native call is still running, closing is deferred to that call's
     * completion; a cancelled coroutine therefore cannot tear down a live native
     * engine.
     */
    override suspend fun release() = lease.release()

    /** True while an operation that actually started still holds the lease. */
    val busy: Boolean
        get() = lease.busy
}
