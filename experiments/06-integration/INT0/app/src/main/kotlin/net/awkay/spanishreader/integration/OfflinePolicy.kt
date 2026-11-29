package net.awkay.spanishreader.integration

import net.awkay.spanishreader.poc05d.llm.LlmError

/**
 * Preflight decision for an explicit AI action. Keeping it pure makes the
 * no-network behavior testable without Android networking or a real key.
 */
object OfflinePolicy {
    fun failure(networkAvailable: Boolean, hasKey: Boolean): LlmError? = when {
        networkAvailable -> null
        !hasKey -> LlmError.NotConfigured
        else -> LlmError.Network("no internet connection")
    }
}

/**
 * A connection may disappear after preflight while the request is in flight.
 * Collapse network/timeout failures to the explicit no-internet state only when
 * the network is actually unavailable at failure time. A validated network with
 * an unreachable host keeps its transport classification for the separate
 * "cannot reach DeepSeek" message.
 */
object NetworkFailurePolicy {
    fun normalize(error: LlmError, networkAvailable: Boolean): LlmError = when {
        !networkAvailable && (error is LlmError.Network || error is LlmError.Timeout) ->
            LlmError.Network("no internet connection")
        else -> error
    }
}
