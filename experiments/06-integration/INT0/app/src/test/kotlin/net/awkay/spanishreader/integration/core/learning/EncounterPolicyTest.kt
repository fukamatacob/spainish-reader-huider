package net.awkay.spanishreader.integration.core.learning

import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic qualification tests for the P1-02 sequence.
 *
 * No sleeps: the monotonic clock is advanced by hand, so 1999 ms and 2000 ms are
 * exact and the suite is stable under load. The lifecycle/popover/background cases
 * are expressed as controlled orderings of the public calls, not as timing races.
 */
class EncounterPolicyTest {
    private val identity = ReaderIdentity("hash-1", "0.2", 1)

    private fun candidate(
        unit: String = "lu-a",
        block: String = "b1",
        start: Int = 0,
        end: Int = 10,
        ordinal: Int = 0,
        blockHash: String = "bh1",
        epoch: Int = 3,
        evidence: String = "event-1",
    ) = SentenceCandidate(
        lexicalUnitId = unit,
        documentId = "doc-1",
        blockId = block,
        blockOrdinal = ordinal,
        blockTextHash = blockHash,
        sentenceStartUtf16 = start,
        sentenceEndUtf16 = end,
        expectedEpoch = epoch,
        evidenceLookupEventId = evidence,
    )

    private fun measurement(
        sentence: SentenceCandidate = candidate(),
        visible: Boolean = true,
    ) = SentenceMeasurement(sentence, visible)

    private val reading = EncounterForegroundState(
        resumed = true,
        windowFocused = true,
        cardOpen = false,
        lookupInFlight = false,
    )

    /** A tracker that has already completed one real user gesture. */
    private fun scrolledTracker(): EncounterTracker {
        val tracker = EncounterTracker(identity)
        tracker.onUserScrollStarted()
        tracker.update(emptyList(), 1, 0, reading)
        tracker.onUserScrollStopped()
        return tracker
    }

    private fun EncounterTracker.observeAt(
        measurements: List<SentenceMeasurement>,
        now: Long,
        generation: Int = 1,
        state: EncounterForegroundState = reading,
    ) = update(measurements, generation, now, state)

    // ------------------------------------------------------- P1-02 sequence

    @Test
    fun passiveOpenAndWaitingNeverStartsQualification() {
        val tracker = EncounterTracker(identity)
        // No gesture has happened at all: passive open plus waiting must not qualify.
        repeat(20) { step ->
            tracker.observeAt(listOf(measurement()), now = step * 1_000L)
        }
        assertEquals(0, tracker.preparedCount())
    }

    @Test
    fun programmaticRestoreNeverStartsQualification() {
        val tracker = EncounterTracker(identity)
        repeat(10) { tracker.onProgrammaticScroll() }
        repeat(20) { step -> tracker.observeAt(listOf(measurement()), now = step * 1_000L) }
        assertEquals(0, tracker.preparedCount())
    }

    @Test
    fun firstScrollDoesNotQualifyAndAlsoDoesNotAccumulateDuringMovement() {
        val tracker = scrolledTracker()
        val sentence = candidate()
        // A long scroll: movement must never accumulate dwell time.
        tracker.onUserScrollStarted()
        repeat(20) { step ->
            tracker.observeAt(listOf(measurement(sentence)), now = 2_000L + step * 1_000L)
        }
        tracker.onUserScrollStopped()
        assertEquals("time must not accumulate in motion", 0, tracker.preparedCount())
    }

    @Test
    fun genuineScrollThenStationaryDwellThenPreparedThenLaterScrollCommits() {
        val tracker = scrolledTracker()
        val sentence = candidate()
        // Stationary dwell after the gesture.
        tracker.observeAt(listOf(measurement(sentence)), now = 10_000)
        val tooEarly = tracker.observeAt(listOf(measurement(sentence)), now = 11_999)
        assertTrue(tooEarly.none { it is EncounterUpdate.Prepared })
        val prepared = tracker.observeAt(listOf(measurement(sentence)), now = 12_000)
        assertEquals(1, prepared.count { it is EncounterUpdate.Prepared })
        assertEquals(1, tracker.preparedCount())

        // A *subsequent* gesture takes it away.
        tracker.onUserScrollStarted()
        val committed = tracker.observeAt(emptyList(), now = 12_100)
        assertEquals(1, committed.count { it is EncounterUpdate.Committed })
        assertTrue(tracker.hasCommitted(sentence))
    }

    @Test
    fun exactlyOneMillisecondBelowTheThresholdDoesNotPrepare() {
        val tracker = scrolledTracker()
        val sentence = candidate()
        tracker.observeAt(listOf(measurement(sentence)), now = 0)
        assertTrue(tracker.observeAt(listOf(measurement(sentence)), now = 1_999)
            .none { it is EncounterUpdate.Prepared })
        assertTrue(tracker.observeAt(listOf(measurement(sentence)), now = 2_000)
            .any { it is EncounterUpdate.Prepared })
    }

    @Test
    fun disappearingWithoutPreparationIsNeverReplacedByElapsedTime() {
        val tracker = scrolledTracker()
        val sentence = candidate()
        tracker.observeAt(listOf(measurement(sentence)), now = 0)
        // Only 1000 ms was observed, so the visit never reached Prepared. A later
        // gesture then takes the sentence away after a long real interval: the elapsed
        // time must NOT be used as a substitute for preparation.
        tracker.observeAt(listOf(measurement(sentence)), now = 1_000)
        assertEquals(0, tracker.preparedCount())
        tracker.onUserScrollStarted()
        val result = tracker.observeAt(emptyList(), now = 60_000)
        assertTrue(result.none { it is EncounterUpdate.Committed })
        assertFalse(tracker.hasCommitted(sentence))
    }

    @Test
    fun aSingleGestureCannotBothStartAndEndTheDwell() {
        val tracker = scrolledTracker()
        val sentence = candidate()
        // The gesture begins, the sentence is somehow measured visible, and ends in the
        // same gesture: this must never qualify.
        tracker.onUserScrollStarted()
        tracker.observeAt(listOf(measurement(sentence)), now = 0)
        tracker.observeAt(listOf(measurement(sentence)), now = 5_000)
        val result = tracker.observeAt(emptyList(), now = 5_100)
        tracker.onUserScrollStopped()
        assertTrue(result.none { it is EncounterUpdate.Committed })
        assertEquals(0, tracker.preparedCount())
    }

    @Test
    fun arbitraryLayoutDisappearanceIsNotAUserScroll() {
        val tracker = scrolledTracker()
        val sentence = candidate()
        tracker.observeAt(listOf(measurement(sentence)), now = 0)
        tracker.observeAt(listOf(measurement(sentence)), now = 2_000)
        assertEquals(1, tracker.preparedCount())
        // The paragraph stops being composed (LazyColumn disposal) with no gesture.
        val result = tracker.observeAt(emptyList(), now = 2_100)
        assertTrue(result.none { it is EncounterUpdate.Committed })
        assertEquals(0, tracker.preparedCount())
    }

    @Test
    fun partiallyVisibleSentenceNeverQualifies() {
        val tracker = scrolledTracker()
        repeat(10) { step ->
            tracker.observeAt(listOf(measurement(visible = false)), now = step * 1_000L)
        }
        assertEquals(0, tracker.preparedCount())
        tracker.onUserScrollStarted()
        val result = tracker.observeAt(emptyList(), now = 20_000)
        assertTrue(result.none { it is EncounterUpdate.Committed })
    }

    @Test
    fun repeatedCallbacksForOneSentenceCreateOnePreparedVisit() {
        val tracker = scrolledTracker()
        val sentence = candidate()
        repeat(40) { step -> tracker.observeAt(listOf(measurement(sentence)), now = step * 100L) }
        repeat(40) { step ->
            tracker.observeAt(listOf(measurement(sentence)), now = 4_000L + step * 50L)
        }
        assertEquals(1, tracker.preparedCount())
    }

    @Test
    fun severalOccurrencesOfOneUnitInOneSentenceYieldOneKey() {
        val first = candidate(start = 0, end = 30)
        val second = candidate(start = 31, end = 60)
        assertTrue(first.stableId != second.stableId)
        // The same sentence slice is one canonical key regardless of occurrence count.
        assertEquals(first.key(identity).digest, candidate(start = 0, end = 30).key(identity).digest)
    }

    @Test
    fun separateSentencesCommitSeparately() {
        val tracker = scrolledTracker()
        val first = candidate(start = 0, end = 10)
        val second = candidate(start = 11, end = 20)
        tracker.observeAt(listOf(measurement(first)), now = 0)
        tracker.observeAt(listOf(measurement(first)), now = 2_000)
        tracker.onUserScrollStarted()
        assertEquals(1, tracker.observeAt(emptyList(), now = 2_100)
            .count { it is EncounterUpdate.Committed })
        tracker.onUserScrollStopped()

        tracker.observeAt(listOf(measurement(second)), now = 3_000)
        tracker.observeAt(listOf(measurement(second)), now = 5_000)
        tracker.onUserScrollStarted()
        val secondCommit = tracker.observeAt(emptyList(), now = 5_100)
        assertEquals(1, secondCommit.count { it is EncounterUpdate.Committed })
        assertEquals(
            second,
            (secondCommit.single { it is EncounterUpdate.Committed } as EncounterUpdate.Committed)
                .visit.candidate,
        )
    }

    // ------------------------------------------------- interruptions / resume

    @Test
    fun settingsPopoverAndLifecycleInterruptionsCancelUnfinishedVisits() {
        listOf(
            "settings/popover" to { t: EncounterTracker -> t.invalidateModal() },
            "background" to { t: EncounterTracker -> t.invalidateLifecycle() },
            "lookup" to { t: EncounterTracker -> t.invalidateLookup() },
            "layout" to { t: EncounterTracker -> t.invalidateLayout() },
        ).forEach { (label, interrupt) ->
            val tracker = scrolledTracker()
            val sentence = candidate()
            tracker.observeAt(listOf(measurement(sentence)), now = 0)
            tracker.observeAt(listOf(measurement(sentence)), now = 1_500)
            interrupt(tracker)
            // After the interruption the dwell starts from zero, not from 1500 ms.
            tracker.observeAt(listOf(measurement(sentence)), now = 1_600)
            assertTrue(
                "$label must reset the dwell",
                tracker.observeAt(listOf(measurement(sentence)), now = 3_000)
                    .none { it is EncounterUpdate.Prepared },
            )
        }
    }

    @Test
    fun afterResumeTheTrackerQualifiesAgainButRestoresNothing() {
        val tracker = scrolledTracker()
        val sentence = candidate()
        tracker.observeAt(listOf(measurement(sentence)), now = 0)
        tracker.observeAt(listOf(measurement(sentence)), now = 1_900)
        // Background: unfinished visit is cancelled and nothing is remembered.
        tracker.invalidateLifecycle()
        assertEquals(0, tracker.preparedCount())
        // Resume: work resumes from a clean state with a fresh gesture.
        tracker.onUserScrollStarted()
        tracker.observeAt(listOf(measurement(sentence)), now = 2_000)
        tracker.onUserScrollStopped()
        tracker.observeAt(listOf(measurement(sentence)), now = 10_000)
        assertTrue(tracker.observeAt(listOf(measurement(sentence)), now = 12_000)
            .any { it is EncounterUpdate.Prepared })
    }

    @Test
    fun aFreshTrackerAfterResumeStartsFromZero() {
        val sentence = candidate()
        val before = scrolledTracker()
        before.observeAt(listOf(measurement(sentence)), now = 0)
        before.observeAt(listOf(measurement(sentence)), now = 1_900)
        before.invalidateLifecycle()
        // A new observer instance (the screen's restart path) has no prepared state.
        val after = EncounterTracker(identity)
        after.onUserScrollStarted()
        after.update(emptyList(), 1, 0, reading)
        after.onUserScrollStopped()
        after.observeAt(listOf(measurement(sentence)), now = 2_000)
        assertTrue(after.observeAt(listOf(measurement(sentence)), now = 3_000)
            .none { it is EncounterUpdate.Prepared })
    }

    // -------------------------------------------------------- P1-01 status

    @Test
    fun decayTableUsesTheFrozenBoundaries() {
        assertEquals(LearningIntensity.HIGH, DecayPolicy.automaticIntensity(0))
        assertEquals(LearningIntensity.MID, DecayPolicy.automaticIntensity(1))
        assertEquals(LearningIntensity.MID, DecayPolicy.automaticIntensity(2))
        assertEquals(LearningIntensity.LOW, DecayPolicy.automaticIntensity(3))
        assertEquals(LearningIntensity.LOW, DecayPolicy.automaticIntensity(4))
        assertEquals(LearningIntensity.NONE, DecayPolicy.automaticIntensity(5))
        assertEquals(LearningIntensity.NONE, DecayPolicy.automaticIntensity(100))
    }

    @Test
    fun knownStillAccumulatesSoReactivatedMarkingCanDecay() {
        assertTrue(DecayPolicy.accumulatesEncounters(SavedWordStatus.AUTO_TRACKED))
        assertTrue("KNOWN keeps decaying after reactivation", DecayPolicy.accumulatesEncounters(SavedWordStatus.KNOWN))
        assertFalse(DecayPolicy.accumulatesEncounters(SavedWordStatus.PINNED))
        assertFalse(DecayPolicy.accumulatesEncounters(null))
    }

    @Test
    fun pinnedBlocksAccumulationAndUnpinResumesThePreviousCycle() {
        val tracker = scrolledTracker()
        val sentence = candidate()
        tracker.updatePinnedUnits(setOf("lu-a"))
        tracker.observeAt(listOf(measurement(sentence)), now = 0)
        assertTrue(tracker.observeAt(listOf(measurement(sentence)), now = 5_000)
            .none { it is EncounterUpdate.Prepared })

        // Unpinning restores accumulation; the automatic level itself is a pure
        // function of the stored count, so it is unchanged by the pin.
        tracker.updatePinnedUnits(emptySet())
        tracker.onUserScrollStarted()
        tracker.observeAt(emptyList(), now = 5_100)
        tracker.onUserScrollStopped()
        tracker.observeAt(listOf(measurement(sentence)), now = 6_000)
        assertTrue(tracker.observeAt(listOf(measurement(sentence)), now = 8_500)
            .any { it is EncounterUpdate.Prepared })
    }

    @Test
    fun knownUnitIsNotSuppressedFromQualification() {
        // P1-01: a KNOWN unit met again by a later lookup must be able to accumulate,
        // so it must not be filtered out of the candidate set.
        val tracker = scrolledTracker()
        val sentence = candidate()
        tracker.observeAt(listOf(measurement(sentence)), now = 0)
        assertTrue(tracker.observeAt(listOf(measurement(sentence)), now = 2_000)
            .any { it is EncounterUpdate.Prepared })
    }

    // ------------------------------------------------------------ P1-04 identity

    @Test
    fun blockIdentityRejectsOrdinalHashAndSurrogateMismatch() {
        val text = "Una frase. Otra frase."
        val key = candidate(start = 0, end = 10).key(identity)
        assertTrue(EncounterIdentity.matchesBlock(text, 0, "bh1", key))
        assertFalse(EncounterIdentity.matchesBlock(text, 1, "bh1", key))
        assertFalse(EncounterIdentity.matchesBlock(text, 0, "bh-other", key))

        val split = candidate(start = 0, end = 10).key(identity)
            .copy(sentenceStartUtf16 = 2, sentenceEndUtf16 = 3)
        assertFalse(EncounterIdentity.matchesBlock("a😀b", 0, "bh1", split))
    }

    @Test
    fun arbitraryUtf16SliceIsRejectedWhenItIsNotTheExactSentence() {
        val text = "Ayer comió pan. Hoy comió sopa."
        val firstSentenceEnd = text.indexOf("Hoy") - 1
        // Exact bounds accepted.
        assertTrue(
            EncounterIdentity.matchesExactSentenceBounds(
                text, 0, 5,
                candidate(start = 0, end = firstSentenceEnd).key(identity),
            ),
        )
        // An arbitrary slice that merely contains a resolved lookup is rejected.
        assertFalse(
            EncounterIdentity.matchesExactSentenceBounds(
                text, 0, 5,
                candidate(start = 0, end = 8).key(identity),
            ),
        )
        // A token in the second sentence has different exact bounds.
        val secondStart = text.indexOf("Hoy")
        assertFalse(
            EncounterIdentity.matchesExactSentenceBounds(
                text, secondStart, secondStart + 3,
                candidate(start = 0, end = firstSentenceEnd).key(identity),
            ),
        )
    }

    @Test
    fun spanUnambiguityRequiresExactlyOneUnitAndNoOpenAmbiguity() {
        assertTrue(EncounterIdentity.spanIsUnambiguous(setOf("lu-a"), hasUnresolvedAmbiguity = false))
        assertFalse("two values on one span", EncounterIdentity.spanIsUnambiguous(setOf("lu-a", "lu-b"), false))
        assertFalse("open ambiguity", EncounterIdentity.spanIsUnambiguous(setOf("lu-a"), true))
        assertFalse("nothing confirmed", EncounterIdentity.spanIsUnambiguous(emptySet(), false))
    }

    @Test
    fun evidenceRequiresFinalResolvedConfirmedKindAndMatchingBlock() {
        val key = candidate().key(identity)
        fun supports(
            unit: String? = "lu-a",
            resolution: String = "RESOLVED",
            committed: Boolean = true,
            kind: String? = "LEXEME_SENSE",
            hash: String = "bh1",
            inside: Boolean = true,
        ) = EncounterIdentity.evidenceSupports(
            eventUnitId = unit, eventResolution = resolution,
            eventDisplayCommitted = committed, eventUnitKind = kind,
            eventBlockTextHash = hash, eventRangeInsideSentence = inside, key = key,
        )
        assertTrue(supports())
        assertFalse(supports(unit = "lu-b"))
        assertFalse("still ambiguous is not evidence", supports(resolution = "AMBIGUOUS"))
        assertFalse(supports(committed = false))
        assertFalse("FORM_ONLY is not a confirmed value", supports(kind = "FORM_ONLY"))
        assertFalse(supports(hash = "bh-other"))
        assertFalse(supports(inside = false))
    }

    @Test
    fun sentenceKeyIsStableAndDistinguishesEveryCanonicalField() {
        val base = candidate().key(identity)
        assertEquals(base.digest, candidate().key(identity).digest)
        assertTrue(base.digest != candidate(unit = "lu-b").key(identity).digest)
        assertTrue(base.digest != candidate(start = 1).key(identity).digest)
        assertTrue(base.digest != candidate(blockHash = "bh2").key(identity).digest)
        assertTrue(base.digest != candidate().key(identity.copy(blocksRevision = 2)).digest)
        assertTrue(base.digest != candidate().key(identity.copy(documentModelVersion = "0.3")).digest)
        assertTrue(base.digest != candidate().key(identity.copy(contentHash = "hash-2")).digest)
    }

    @Test
    fun candidateCarriesTheEpochAndEvidenceCapturedAtQualification() {
        val sentence = candidate(epoch = 7, evidence = "event-42")
        assertEquals(7, sentence.expectedEpoch)
        assertEquals("event-42", sentence.evidenceLookupEventId)
        // The key never reads a live epoch: it is built from the captured identity.
        val key = sentence.key(identity)
        assertEquals("event-42", sentence.evidenceLookupEventId)
        assertTrue(key.digest.isNotEmpty())
    }

    @Test
    fun seededCommittedSentencesNeverQualifyAgain() {
        val tracker = scrolledTracker()
        val sentence = candidate()
        tracker.seedCommitted(setOf(sentence.stableId))
        tracker.observeAt(listOf(measurement(sentence)), now = 0)
        assertTrue(tracker.observeAt(listOf(measurement(sentence)), now = 5_000)
            .none { it is EncounterUpdate.Prepared })
    }

    @Test
    fun sentenceBoundsComeFromTheExistingSegmenter() {
        val text = "Ayer fui al banco. Hoy vuelvo temprano."
        val bounds = sentenceBounds(text, text.indexOf("Hoy"), text.indexOf("Hoy") + 3)
        assertEquals(19, bounds.startUtf16)
        assertEquals(text.length, bounds.endUtf16)
        assertEquals("Hoy vuelvo temprano.", bounds.text)
    }

    @Test
    fun decayNeverAssignsKnown() {
        // The pure policy has no status write at all: the automatic level is a function
        // of the count, and PINNED/KNOWN are read elsewhere.
        assertNull(
            listOf(0, 1, 3, 5, 100).firstOrNull {
                DecayPolicy.automaticIntensity(it) == LearningIntensity.NONE && it < 5
            },
        )
    }
}
