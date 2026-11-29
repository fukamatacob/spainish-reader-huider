package net.awkay.spanishreader.integration

import net.awkay.spanishreader.poc05d.llm.LlmError

/** User-facing wording for an explicit DeepSeek failure. */
object LlmErrorPresenter {
    const val NO_INTERNET = "No internet connection. Connect and retry."
    const val CANNOT_REACH = "Cannot reach DeepSeek. Check your internet connection and retry."

    fun userMessage(error: LlmError): String = when (error) {
        LlmError.NotConfigured -> "DeepSeek key is not configured. Open Settings to add it."
        is LlmError.Http -> "DeepSeek HTTP ${error.status}"
        LlmError.Timeout -> "DeepSeek request timed out. Retry."
        is LlmError.Network -> if (error.detail == "no internet connection") {
            NO_INTERNET
        } else {
            CANNOT_REACH
        }
        else -> error.message
    }

    /**
     * Technical detail for logcat only. Transport details such as
     * "host resolution failed" must not become the main user-facing text.
     */
    fun diagnostic(error: LlmError): String? = when (error) {
        is LlmError.Network -> "DeepSeek network diagnostic: ${error.detail}"
        else -> null
    }
}
