package net.awkay.spanishreader.integration

import net.awkay.spanishreader.poc05d.llm.LlmError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OfflinePolicyTest {
    @Test
    fun onlineRequestsPassThePreflight() {
        assertNull(OfflinePolicy.failure(networkAvailable = true, hasKey = true))
        assertNull(OfflinePolicy.failure(networkAvailable = true, hasKey = false))
    }

    @Test
    fun offlineWithoutKeyKeepsTheNotConfiguredDiagnostic() {
        assertEquals(LlmError.NotConfigured, OfflinePolicy.failure(networkAvailable = false, hasKey = false))
    }

    @Test
    fun offlineWithKeyFailsBeforeAnyRequest() {
        val error = OfflinePolicy.failure(networkAvailable = false, hasKey = true)
        assertEquals(LlmError.Network("no internet connection"), error)
    }

    @Test
    fun networkThatDisappearsDuringARequestBecomesNoInternet() {
        assertEquals(
            LlmError.Network("no internet connection"),
            NetworkFailurePolicy.normalize(LlmError.Network("host resolution failed"), networkAvailable = false),
        )
        assertEquals(
            LlmError.Network("no internet connection"),
            NetworkFailurePolicy.normalize(LlmError.Timeout, networkAvailable = false),
        )
    }

    @Test
    fun reachableNetworkKeepsTheReachabilityClassification() {
        val dns = LlmError.Network("host resolution failed")
        assertEquals(dns, NetworkFailurePolicy.normalize(dns, networkAvailable = true))
    }
}
