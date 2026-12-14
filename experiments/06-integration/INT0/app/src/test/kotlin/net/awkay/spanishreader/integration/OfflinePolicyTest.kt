package net.awkay.spanishreader.integration

import net.awkay.spanishreader.poc05d.llm.LlmError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflinePolicyTest {
    @Test
    fun unknownOrUnvalidatedNetworkIsNotTreatedAsOnline() {
        assertTrue(
            NetworkStatus.Snapshot(false, false, false, false, false, false, unknown = false)
                .hasValidatedInternet.not(),
        )
        assertTrue(
            NetworkStatus.Snapshot(true, true, false, false, false, false, unknown = true)
                .hasValidatedInternet.not(),
        )
        assertTrue(
            NetworkStatus.Snapshot(true, false, true, false, false, false, unknown = false)
                .hasValidatedInternet.not(),
        )
    }

    @Test
    fun validatedVpnIsOnlineButUnvalidatedVpnIsNot() {
        assertTrue(
            NetworkStatus.Snapshot(true, true, false, false, false, true, unknown = false)
                .hasValidatedInternet,
        )
        assertTrue(
            NetworkStatus.Snapshot(true, false, false, false, false, true, unknown = false)
                .hasValidatedInternet.not(),
        )
    }

    @Test
    fun unvalidatedOrUnknownRouteLetsTheExplicitRequestDetermineReachability() {
        val missing = NetworkStatus.Snapshot(false, false, false, false, false, false, unknown = false)
        val unvalidated = missing.copy(available = true, vpn = true)
        assertTrue(unvalidated.canAttemptInternet)
        assertTrue(missing.copy(unknown = true).canAttemptInternet)
        assertTrue(!missing.canAttemptInternet)
    }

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
            LlmError.Timeout,
            NetworkFailurePolicy.normalize(LlmError.Timeout, networkAvailable = false),
        )
    }

    @Test
    fun offlineDoesNotMaskArbitraryHttpErrors() {
        val http = LlmError.Http(503, "service unavailable", retryable = true)
        assertEquals(http, NetworkFailurePolicy.normalize(http, networkAvailable = false))
    }

    @Test
    fun reachableNetworkKeepsTheReachabilityClassification() {
        val dns = LlmError.Network("host resolution failed")
        assertEquals(dns, NetworkFailurePolicy.normalize(dns, networkAvailable = true))
    }
}
