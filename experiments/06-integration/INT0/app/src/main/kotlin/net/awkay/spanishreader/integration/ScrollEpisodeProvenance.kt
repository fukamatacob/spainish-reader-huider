package net.awkay.spanishreader.integration

/**
 * Provenance of ONE scroll episode.
 *
 * Compose reports the origin of a scroll on the nested-scroll path, and it reports the
 * scroll-in-progress transition separately. The two can arrive in either order, so this
 * small state machine keeps the decision for the episode that is currently running:
 *
 *  - only a non-zero consumed delta with user origin authorizes the episode;
 *  - an episode that never received such a delta is a programmatic move;
 *  - the authorization never survives the episode, so a later programmatic move cannot
 *    inherit it.
 *
 * It holds no geometry and no policy: the encounter rules stay where they are.
 */
internal class ScrollEpisodeProvenance {
    private var authorized = false
    private var active = false
    private var announced = false

    /** True while the current episode has real user evidence. */
    val isUserAuthorized: Boolean get() = authorized

    /**
     * A consumed delta of the current scroll pass.
     *
     * @param consumedY the part of the delta the list actually consumed. Zero is not
     *        movement; a merely *available* delta is never passed here at all.
     * @return true when this is the episode's first user proof and the caller must now
     *         start a user-owned gesture, i.e. the episode had already started.
     */
    fun onConsumedUserDelta(consumedY: Float): Boolean {
        if (consumedY == 0f) return false
        authorized = true
        // The episode already started without proof: this delta is the moment the user
        // gesture becomes known, so it has to be announced here.
        if (active && !announced) {
            announced = true
            return true
        }
        return false
    }

    /**
     * The scroll-in-progress transition became true.
     *
     * @return true when the episode is already authorized, so the caller must announce a
     *         user-owned gesture now. When it is not yet authorized the decision is
     *         deferred to [onConsumedUserDelta].
     */
    fun onScrollStarted(): Boolean {
        active = true
        if (!authorized || announced) return false
        announced = true
        return true
    }

    /**
     * The scroll episode ended.
     *
     * @return true when it must be treated as a programmatic move because no user delta
     *         ever authorized it. The state is reset either way.
     */
    fun onScrollSettled(): Boolean {
        val programmatic = !announced
        reset()
        return programmatic
    }

    /** Clears the episode: restore, cancellation and disposal all use this. */
    fun reset() {
        authorized = false
        active = false
        announced = false
    }
}
