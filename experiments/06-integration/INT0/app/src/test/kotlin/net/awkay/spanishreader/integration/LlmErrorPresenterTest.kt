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
        listOf("host resolution failed", "connection failed", "TLS failure", "response read failed")
            .forEach { detail ->
                assertEquals(
                    LlmErrorPresenter.CANNOT_REACH,
                    LlmErrorPresenter.userMessage(LlmError.Network(detail)),
                )
            }
    }

    @Test
    fun timeoutAndMissingKeyRemainDistinct() {
        assertEquals("DeepSeek request timed out. Retry.", LlmErrorPresenter.userMessage(LlmError.Timeout))
        assertTrue(LlmErrorPresenter.userMessage(LlmError.NotConfigured).contains("not configured"))
    }
}
