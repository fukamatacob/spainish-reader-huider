package net.awkay.spanishreader.integration

import net.awkay.spanishreader.poc05d.llm.LlmError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LlmErrorPresenterTest {
    @Test
    fun noInternetHasTheExplicitOfflineMessage() {
        assertEquals(
            LlmErrorPresenter.NO_INTERNET,
            LlmErrorPresenter.userMessage(LlmError.Network("no internet connection")),
        )
    }

    @Test
    fun dnsFailureIsAReachabilityErrorWithoutTheTechnicalString() {
        val message = LlmErrorPresenter.userMessage(LlmError.Network("host resolution failed"))
        assertEquals(LlmErrorPresenter.CANNOT_REACH, message)
        assertFalse(message.contains("host resolution", ignoreCase = true))
    }

    @Test
    fun technicalNetworkDetailStaysInDiagnostics() {
        assertTrue(
            LlmErrorPresenter.diagnostic(LlmError.Network("host resolution failed"))
                .orEmpty().contains("host resolution failed"),
        )
    }

    @Test
    fun allTransportDetailsUseTheSameUserMessage() {
        listOf("host resolution failed", "connection failed", "response read failed")
            .forEach { detail ->
                assertEquals(
                    LlmErrorPresenter.CANNOT_REACH,
                    LlmErrorPresenter.userMessage(LlmError.Network(detail)),
                )
            }
    }

    @Test
    fun settingsFailuresProvideSpecificActionsWithoutRawDetails() {
        val detail = "synthetic-detail-that-must-not-be-shown"
        val cases = listOf(
            LlmError.NotConfigured to "Save a DeepSeek key",
            LlmError.Internal(detail) to "Enter it again",
            LlmError.Http(401, detail, false) to "rejected the saved key",
            LlmError.Http(402, detail, false) to "account balance",
            LlmError.Http(503, detail, true) to "server error",
            LlmError.RateLimited(null, detail) to "Wait before retrying",
            LlmError.Timeout to "timed out",
            LlmError.Network("TLS failure") to "Secure connection failed",
            LlmError.EmptyResponse(detail) to "invalid response",
        )
        cases.forEach { (error, expected) ->
            val message = connectionTestError(error)
            assertTrue(message.contains(expected))
            assertFalse(message.contains(detail))
        }
    }

    @Test
    fun timeoutAndMissingKeyRemainDistinct() {
        assertEquals("DeepSeek request timed out. Retry.", LlmErrorPresenter.userMessage(LlmError.Timeout))
        assertTrue(LlmErrorPresenter.userMessage(LlmError.NotConfigured).contains("not configured"))
    }
}
