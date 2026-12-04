package net.awkay.spanishreader.integration

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import net.awkay.spanishreader.integration.lcengine.AnchoredEngine
import net.awkay.spanishreader.integration.lcengine.Tokenizer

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
 */
class EngineAnchoredRuntime(
    context: Context,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : AnchoredRuntime {

    private val engine = AnchoredEngine.obtain(context)
    private val lifecycle = Mutex()
    private var inFlight = 0
    private var closed = false

    override fun unavailableReason(): String? = engine.unavailableReason

    /** The verified runtime generation once loaded; diagnostics only. */
    val generation: String?
        get() = engine.generation

    override suspend fun analyze(
        contextText: String,
        relativeStart: Int,
        relativeEnd: Int,
        hintSurface: String,
    ): AnchoredRuntime.Observation {
        val loadProblem = engine.ensureLoaded()
        if (loadProblem != null) return AnchoredRuntime.Observation.Unavailable(loadProblem)

        val sourceTokens = Tokenizer.tokenize(contextText)
        // The target side is tokenized by the engine from its own translation,
        // so the runtime passes only the source context and the selected span.
        val selected = sourceTokens
            .filter { it.start < relativeEnd && it.end > relativeStart }
            .map { it.index }
            .toIntArray()
        lifecycle.withLock { inFlight++ }
        try {
            val analyzed = engine.analyze(
                isStillWanted = { !closed },
                contextText = contextText,
                selected = selected,
                sourceTokens = sourceTokens,
            )
            return when (analyzed) {
                is AnchoredEngine.Analyzed.Dropped -> AnchoredRuntime.Observation.Dropped
                is AnchoredEngine.Analyzed.Unavailable ->
                    AnchoredRuntime.Observation.Unavailable(analyzed.message)
                is AnchoredEngine.Analyzed.Ready -> AnchoredRuntime.Observation.Ready(
                    analyzed.outcome.toRuntimeOutcome(), engine.generation)
            }
        } finally {
            lifecycle.withLock {
                inFlight--
                if (closed && inFlight == 0) {
                    engine.close()
                }
            }
        }
    }

    private fun AnchoredEngine.Outcome.toRuntimeOutcome() = AnchoredRuntime.Outcome(
        status = status,
        reason = reason,
        detectedForm = detectedForm,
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
    suspend fun release() {
        lifecycle.withLock {
            closed = true
            if (inFlight == 0) engine.close()
        }
    }
}
