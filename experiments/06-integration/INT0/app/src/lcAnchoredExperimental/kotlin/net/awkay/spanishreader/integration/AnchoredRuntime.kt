package net.awkay.spanishreader.integration

/**
 * The experimental runtime the adapter talks to.
 *
 * <p>It exists so the adapter's contract can be exercised on the JVM with a
 * controlled double while the real implementation ([EngineAnchoredRuntime])
 * remains the only one used by the Reader. It carries no Reader state.
 */
interface AnchoredRuntime {

    /** The single contextual result shape the adapter consumes. */
    data class Outcome(
        val status: String,
        val reason: String?,
        val detectedForm: String?,
        val sourceSegments: List<IntArray>,
        val primary: String?,
        val targetText: String?,
        val targetSegments: List<IntArray>,
        val baselineStatus: String,
        val baselinePrimary: String?,
        val attempted: Boolean,
        val changedPrimary: Boolean,
    )

    sealed interface Observation {
        /** The request was superseded before any inference started. */
        data object Dropped : Observation

        /** The runtime could not run the request. */
        data class Unavailable(val message: String) : Observation

        data class Ready(val outcome: Outcome, val generation: String?) : Observation
    }

    /** Null when the runtime can serve requests; otherwise the exact reason. */
    fun unavailableReason(): String?

    /**
     * Translate and analyze the sentence context around a token.
     *
     * @param contextText   the exact context text, already validated
     * @param relativeStart token start relative to [contextText]
     * @param relativeEnd   token end relative to [contextText]
     * @param hintSurface   the exact source surface at that range
     */
    suspend fun analyze(
        contextText: String,
        relativeStart: Int,
        relativeEnd: Int,
        hintSurface: String,
    ): Observation
}
