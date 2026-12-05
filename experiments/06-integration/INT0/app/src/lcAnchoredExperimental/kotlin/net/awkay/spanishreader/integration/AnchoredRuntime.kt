package net.awkay.spanishreader.integration

/**
 * The experimental runtime the adapter talks to.
 *
 * <p>It exists so the adapter's contract can be exercised on the JVM with a
 * controlled double while the real implementation ([EngineAnchoredRuntime])
 * remains the only one used by the Reader. It carries no Reader state.
 *
 * <p>Offsets are context-relative UTF-16 half-open ranges in every field. The
 * adapter is responsible for converting them to block-local coordinates.
 */
interface AnchoredRuntime {

    /** The single contextual result shape the adapter consumes. */
    data class Outcome(
        val status: String,
        val reason: String?,
        val detectedForm: String?,
        /** WORD or MULTIWORD, as classified by the U-LONGEST selection. */
        val detectedKind: String,
        /** TAP_ONLY, EXPRESSION_SELECTED or AMBIGUOUS. */
        val selectionStatus: String,
        /**
         * Exactly one continuous span of the selected source unit. For an
         * expression it covers the whole expression, including its internal
         * spaces and punctuation, and never splits into per-word segments.
         */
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
     * Translate the sentence context and run one anchored lookup.
     *
     * @param contextText the exact context text, already validated
     * @param tapStart    context-relative start of the token that was tapped
     * @param tapEnd      context-relative end of the token that was tapped
     */
    suspend fun analyze(
        contextText: String,
        tapStart: Int,
        tapEnd: Int,
        /**
         * Consulted immediately before the native call. A request superseded
         * while waiting must never start an inference.
         */
        isStillWanted: () -> Boolean = { true },
    ): Observation

    /**
     * Release resources after the operation that uses the runtime has actually
     * finished. A safe no-op for test doubles.
     */
    suspend fun release() = Unit
}
