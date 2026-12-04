package net.awkay.spanishreader.integration

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Provenance of one scroll episode, tested as the real adapter uses it.
 *
 * `ReaderScreen` delegates every provenance decision to this class: the nested-scroll
 * callback reports consumed user deltas, and the scroll-in-progress transition reports
 * episode start/end. These cases are therefore the screen's actual logic, not a manual
 * re-statement of the policy.
 */
class ScrollEpisodeProvenanceTest {

    @Test
    fun onlyANonZeroConsumedUserDeltaAuthorizesTheEpisode() {
        val provenance = ScrollEpisodeProvenance()

        // A user-origin delta that the list did not actually consume proves nothing.
        assertFalse(provenance.onConsumedUserDelta(0f))
        assertFalse(provenance.isUserAuthorized)

        // Only a real consumed delta authorizes it. Before the episode starts there is
        // nothing to announce yet, so the announcement is deferred to the transition.
        assertFalse(provenance.onConsumedUserDelta(-24f))
        assertTrue(provenance.isUserAuthorized)
        assertTrue("the episode now starts with real user evidence", provenance.onScrollStarted())
        assertFalse("the episode is already authorized", provenance.onConsumedUserDelta(-24f))
    }

    @Test
    fun scrollStartBeforeTheFirstConsumedDeltaStillResolvesToUserOrigin() {
        val provenance = ScrollEpisodeProvenance()

        // Compose reports the scroll-in-progress transition before the first delta.
        assertFalse("no proof yet, so nothing may be announced", provenance.onScrollStarted())
        assertFalse(provenance.isUserAuthorized)

        // The delta arrives: this is where the user gesture must be announced.
        assertTrue(provenance.onConsumedUserDelta(-12f))
        assertTrue(provenance.isUserAuthorized)
    }

    @Test
    fun scrollStartAfterTheFirstConsumedDeltaAnnouncesImmediately() {
        val provenance = ScrollEpisodeProvenance()
        provenance.onConsumedUserDelta(-8f)
        assertTrue(provenance.onScrollStarted())
        assertTrue(provenance.isUserAuthorized)
    }

    @Test
    fun aUserEpisodeThenIdleThenAProgrammaticEpisodeIsNotQualified() {
        val provenance = ScrollEpisodeProvenance()

        // Episode 1: a genuine user scroll.
        assertFalse(provenance.onScrollStarted())
        assertTrue(provenance.onConsumedUserDelta(-30f))
        assertFalse("the user episode must not be reported as programmatic", provenance.onScrollSettled())
        assertFalse("authorization dies with the episode", provenance.isUserAuthorized)

        // Episode 2 starts with no user delta at all, then ends.
        assertFalse(provenance.onScrollStarted())
        assertTrue("an episode with no user delta is programmatic", provenance.onScrollSettled())
        assertFalse(provenance.isUserAuthorized)
    }

    @Test
    fun aProgrammaticEpisodeNeverInheritsThePreviousAuthorization() {
        val provenance = ScrollEpisodeProvenance()
        provenance.onScrollStarted()
        provenance.onConsumedUserDelta(-10f)
        provenance.onScrollSettled()

        // A second episode receives only zero-valued user deltas, which are not proof.
        provenance.onScrollStarted()
        assertFalse(provenance.onConsumedUserDelta(0f))
        assertTrue("never authorized, so it is programmatic", provenance.onScrollSettled())
    }

    @Test
    fun restoreAndDisposalResetTheEpisode() {
        val provenance = ScrollEpisodeProvenance()
        provenance.onScrollStarted()
        provenance.onConsumedUserDelta(-10f)
        assertTrue(provenance.isUserAuthorized)

        // An anchor restore clears the authorization.
        provenance.reset()
        assertFalse(provenance.isUserAuthorized)
        // The next episode has to earn it again.
        assertFalse(provenance.onScrollStarted())
        assertTrue(provenance.onScrollSettled())
    }

    @Test
    fun aSettledUserEpisodeIsNotReportedAsProgrammatic() {
        val provenance = ScrollEpisodeProvenance()
        provenance.onScrollStarted()
        provenance.onConsumedUserDelta(-5f)
        assertFalse(provenance.onScrollSettled())
    }

    @Test
    fun anEpisodeThatEndsWithoutAnyTransitionIsStillResolvedOnceOnly() {
        val provenance = ScrollEpisodeProvenance()
        provenance.onConsumedUserDelta(-5f)
        // The delta arrived but the start transition never did, so no gesture was
        // announced. Settling reports it as programmatic rather than silently qualifying.
        assertTrue(provenance.onScrollSettled())
        assertFalse(provenance.isUserAuthorized)
    }
}
