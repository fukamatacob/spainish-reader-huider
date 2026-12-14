package net.awkay.spanishreader.integration

import net.awkay.spanishreader.poc05d.llm.LlmError

/** User-facing wording for an explicit DeepSeek failure. */
object LlmErrorPresenter {
    const val NO_INTERNET = "No internet connection. Connect and retry."
    const val CANNOT_REACH = "Cannot reach DeepSeek. Check your internet connection and retry."

    fun userMessage(error: LlmError): String = when (error) {
        LlmError.NotConfigured -> "DeepSeek key is not configured. Open Settings to add it."
        is LlmError.Http, is LlmError.RateLimited, LlmError.Timeout, is LlmError.Network,
        is LlmError.Internal, is LlmError.InvalidConfig ->
            connectionTestError(error)
        is LlmError.MalformedResponse, is LlmError.EmptyResponse, is LlmError.ResponseTooLarge ->
            "DeepSeek returned an invalid response. Retry."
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

internal fun connectionTestError(error: LlmError): String = when (error) {
    LlmError.NotConfigured -> "Save a DeepSeek key before testing."
    LlmError.Timeout -> "DeepSeek request timed out. Retry."
    is LlmError.Network -> when (error.detail) {
        "no internet connection" -> LlmErrorPresenter.NO_INTERNET
        "TLS failure" -> "Secure connection failed. Check your network and device clock."
        else -> LlmErrorPresenter.CANNOT_REACH
    }
    is LlmError.Http -> when (error.status) {
        401, 403 -> "DeepSeek rejected the saved key. Replace it or check its permissions."
        402 -> "DeepSeek rejected the request. Check your account balance."
        in 500..599 -> "DeepSeek is having a server error. Retry later."
        else -> "DeepSeek returned HTTP ${error.status}. Retry later."
    }
    is LlmError.RateLimited -> "DeepSeek rate limit reached. Wait before retrying."
    is LlmError.Internal, is LlmError.InvalidConfig ->
        "Could not use the saved DeepSeek key. Enter it again and retry."
    else -> "DeepSeek returned an invalid response. Retry."
}
