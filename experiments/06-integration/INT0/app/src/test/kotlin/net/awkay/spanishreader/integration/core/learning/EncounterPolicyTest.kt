package net.awkay.spanishreader.integration.core.learning

import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic qualification tests. No sleeps: the monotonic clock is advanced by
 * hand, so 1999 ms and 2000 ms are exact and the suite is stable under load.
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
    ) = SentenceCandidate(
        lexicalUnitId = unit,
        documentId = "doc-1",
        blockId = block,
        blockOrdinal = ordinal,
        blockTextHash = blockHash,
        sentenceStartUtf16 = start,
        sentenceEndUtf16 = end,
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

    private fun EncounterTracker.observe(
        measurements: List<SentenceMeasurement>,
        now: Long,
        userScroll: Boolean = false,
        state: EncounterForegroundState = reading,
        generation: Int = 1,
    ) = update(measurements, generation, now, state, userScroll)

    @Test
    fun exactlyTwoThousandMillisecondsQualifiesAndOneMillisecondLessDoesNot() {
        val tracker = EncounterTracker(identity)
        val sentence = candidate()
        tracker.observe(listOf(measurement(sentence)), now = 0)

        val tooEarly = tracker.observe(listOf(measurement(sentence)), now = 1999)
        assertTrue(tooEarly.none { it is EncounterUpdate.Prepared })

        val qualified = tracker.observe(listOf(measurement(sentence)), now = 2000)
        assertEquals(1, qualified.count { it is EncounterUpdate.Prepared })
        assertEquals(1, tracker.preparedCount())
    }

    @Test
    fun preparedSentenceIsNotWrittenUntilTheUserScrollsItAway() {
        val tracker = EncounterTracker(identity)
        val sentence = candidate()
        tracker.observe(listOf(measurement(sentence)), now = 0)
        tracker.observe(listOf(measurement(sentence)), now = 2000)
        assertEquals(1, tracker.preparedCount())

        // Time alone never writes it.
        val stillVisible = tracker.observe(listOf(measurement(sentence)), now = 60_000)
        assertTrue(stillVisible.none { it is EncounterUpdate.Committed })
        assertTrue(stillVisible.none { it is EncounterUpdate.Dropped })

        // A disappearance with no user scroll invalidates it instead of writing.
        val programmatic = tracker.observe(emptyList(), now = 60_100, userScroll = false)
        assertTrue(programmatic.none { it is EncounterUpdate.Committed })
        assertTrue(tracker.preparedCount() == 0)
    }

    @Test
    fun userScrollAwayAfterTheThresholdCommitsExactlyOneEncounter() {
        val tracker = EncounterTracker(identity)
        val sentence = candidate()
        tracker.observe(listOf(measurement(sentence)), now = 0)
        tracker.observe(listOf(measurement(sentence)), now = 2000)
        // The frozen rule requires a *subsequent* user scroll: a scroll while the
        // sentence is still visible arms the prepared visit.
        tracker.observe(listOf(measurement(sentence)), now = 2050, userScroll = true)

        val committed = tracker.observe(emptyList(), now = 2100, userScroll = true)
        assertEquals(1, committed.count { it is EncounterUpdate.Committed })
        assertEquals(sentence, (committed.single { it is EncounterUpdate.Committed } as EncounterUpdate.Committed).candidate)
        assertTrue(tracker.hasCommitted(sentence))

        // Repeated callbacks and a reappearance of the same sentence never duplicate it.
        tracker.observe(listOf(measurement(sentence)), now = 2200, userScroll = true)
        tracker.observe(listOf(measurement(sentence)), now = 5000, userScroll = true)
        val again = tracker.observe(emptyList(), now = 9000, userScroll = true)
        assertTrue(again.none { it is EncounterUpdate.Committed })
    }

    @Test
    fun interruptionBeforeTheThresholdResetsTheTimer() {
        val tracker = EncounterTracker(identity)
        val sentence = candidate()
        tracker.observe(listOf(measurement(sentence)), now = 0)
        tracker.observe(listOf(measurement(sentence)), now = 1500)

        // Visibility is lost briefly: the continuous clock restarts.
        tracker.observe(emptyList(), now = 1600)
        tracker.observe(listOf(measurement(sentence)), now = 1700)
        val atOrigin = tracker.observe(listOf(measurement(sentence)), now = 3600)
        assertTrue(atOrigin.none { it is EncounterUpdate.Prepared })

        val afterFullWindow = tracker.observe(listOf(measurement(sentence)), now = 3700)
        assertEquals(1, afterFullWindow.count { it is EncounterUpdate.Prepared })
    }

    @Test
    fun passiveOpenAndProgrammaticRestoreDoNotQualify() {
        val tracker = EncounterTracker(identity)
        val sentence = candidate()
        // A restore scroll presents the sentence for longer than the threshold, but
        // there was no user gesture and no scroll-away, so nothing is written.
        repeat(5) { step ->
            tracker.observe(
                listOf(measurement(sentence)),
                now = step * 1000L,
                userScroll = false,
            )
        }
        val committed = tracker.observe(emptyList(), now = 6000, userScroll = false)
        assertTrue(committed.none { it is EncounterUpdate.Committed })
    }

    @Test
    fun fastScrollThroughASentenceDoesNotQualify() {
        val tracker = EncounterTracker(identity)
        val first = candidate(start = 0, end = 10)
        val second = candidate(start = 11, end = 20)
        tracker.observe(listOf(measurement(first)), now = 0)
        // 300 ms later the first is gone and the second arrives.
        val moved = tracker.observe(listOf(measurement(second)), now = 300, userScroll = true)
        assertTrue(moved.none { it is EncounterUpdate.Committed })
        assertTrue(moved.none { it is EncounterUpdate.Prepared })
    }

    @Test
    fun lookupRequestCancelsTheUnfinishedVisitConservatively() {
        val tracker = EncounterTracker(identity)
        val sentence = candidate()
        tracker.observe(listOf(measurement(sentence)), now = 0)
        tracker.observe(listOf(measurement(sentence)), now = 1500)

        val lookupOpen = reading.copy(lookupInFlight = true)
        val cancelled = tracker.observe(
            listOf(measurement(sentence)), now = 1600, state = lookupOpen,
        )
        assertEquals(1, cancelled.count { it is EncounterUpdate.Dropped })
        assertTrue(tracker.hasCommitted(sentence).not())

        // Even after the lookup closes, the timer starts from zero again.
        tracker.observe(listOf(measurement(sentence)), now = 1700)
        val resumed = tracker.observe(listOf(measurement(sentence)), now = 3600)
        assertTrue(resumed.none { it is EncounterUpdate.Prepared })
    }

    @Test
    fun modalCardAndLifecycleLossCancelActiveVisits() {
        val tracker = EncounterTracker(identity)
        val sentence = candidate()
        tracker.observe(listOf(measurement(sentence)), now = 0)
        val modal = tracker.observe(
            listOf(measurement(sentence)), now = 1000,
            state = reading.copy(cardOpen = true),
        )
        assertEquals(1, modal.count { it is EncounterUpdate.Dropped })
        assertEquals(0, tracker.preparedCount())

        tracker.observe(listOf(measurement(sentence)), now = 1100)
        val background = tracker.observe(
            listOf(measurement(sentence)), now = 1500,
            state = reading.copy(resumed = false),
        )
        assertEquals(1, background.count { it is EncounterUpdate.Dropped })

        tracker.observe(listOf(measurement(sentence)), now = 1600)
        val unfocused = tracker.observe(
            listOf(measurement(sentence)), now = 2000,
            state = reading.copy(windowFocused = false),
        )
        assertEquals(1, unfocused.count { it is EncounterUpdate.Dropped })
    }

    @Test
    fun repeatedCallbacksForOneSentenceCreateOnePreparedVisit() {
        val tracker = EncounterTracker(identity)
        val sentence = candidate()
        val prepared = mutableListOf<EncounterUpdate.Prepared>()
        repeat(40) { step ->
            tracker.observe(listOf(measurement(sentence)), now = step * 100L)
        }
        repeat(40) { step ->
            prepared += tracker.observe(listOf(measurement(sentence)), now = 4000L + step * 50L)
                .filterIsInstance<EncounterUpdate.Prepared>()
        }
        assertEquals(1, tracker.preparedCount())
        assertTrue(prepared.size <= 1)
    }

    @Test
    fun severalOccurrencesOfOneUnitInTheSameSentenceProduceOneSentenceKey() {
        val first = candidate(start = 0, end = 30)
        val second = candidate(start = 31, end = 60)
        // Two distinct sentences of the same unit are two keys.
        assertTrue(first.stableId != second.stableId)
        // The same sentence slice yields one canonical digest regardless of the
        // number of token occurrences inside it.
        assertEquals(first.key(identity).digest, first.copy().key(identity).digest)
    }

    @Test
    fun separateSentencesAccumulateSeparately() {
        val tracker = EncounterTracker(identity)
        val first = candidate(start = 0, end = 10)
        val second = candidate(start = 11, end = 20)
        tracker.observe(listOf(measurement(first)), now = 0)
        tracker.observe(listOf(measurement(first)), now = 2500)
        tracker.observe(listOf(measurement(first)), now = 2550, userScroll = true)
        val committedFirst = tracker.observe(emptyList(), now = 2600, userScroll = true)
        assertEquals(1, committedFirst.count { it is EncounterUpdate.Committed })

        tracker.observe(listOf(measurement(second)), now = 3000)
        tracker.observe(listOf(measurement(second)), now = 5500)
        tracker.observe(listOf(measurement(second)), now = 5550, userScroll = true)
        val committedSecond = tracker.observe(emptyList(), now = 5600, userScroll = true)
        assertEquals(1, committedSecond.count { it is EncounterUpdate.Committed })
        assertEquals(second, (committedSecond.single { it is EncounterUpdate.Committed } as EncounterUpdate.Committed).candidate)
    }

    @Test
    fun partiallyVisibleSentenceNeverQualifies() {
        val tracker = EncounterTracker(identity)
        val sentence = candidate()
        repeat(10) { step ->
            tracker.observe(
                listOf(measurement(sentence, visible = false)),
                now = step * 500L,
            )
        }
        assertEquals(0, tracker.preparedCount())
        val result = tracker.observe(emptyList(), now = 6000, userScroll = true)
        assertTrue(result.none { it is EncounterUpdate.Committed })
    }

    @Test
    fun layoutOrFontChangeDropsPreparedEvidence() {
        val tracker = EncounterTracker(identity)
        val sentence = candidate()
        tracker.observe(listOf(measurement(sentence)), now = 0)
        tracker.observe(listOf(measurement(sentence)), now = 2000)
        assertEquals(1, tracker.preparedCount())

        val dropped = tracker.invalidateLayout()
        assertEquals(1, dropped.count { it is EncounterUpdate.Dropped })
        assertTrue((dropped.single() as EncounterUpdate.Dropped).reason == InterruptionKind.LAYOUT)
        assertEquals(0, tracker.preparedCount())

        val result = tracker.observe(emptyList(), now = 2100, userScroll = true)
        assertTrue(result.none { it is EncounterUpdate.Committed })
    }

    @Test
    fun staleGenerationTimerCannotPrepareAcrossALayoutChange() {
        val tracker = EncounterTracker(identity)
        val sentence = candidate()
        tracker.observe(listOf(measurement(sentence)), now = 0, generation = 1)
        // A new generation without an explicit invalidate call: the callback still
        // carries a timer measured against geometry 1.
        val result = tracker.update(
            listOf(measurement(sentence)), generation = 2, nowMs = 5000,
            state = reading, userScroll = false,
        )
        assertTrue(result.none { it is EncounterUpdate.Prepared })
        val later = tracker.update(
            listOf(measurement(sentence)), generation = 2, nowMs = 7000,
            state = reading, userScroll = false,
        )
        assertEquals(1, later.count { it is EncounterUpdate.Prepared })
    }

    @Test
    fun seededCommittedSentencesNeverQualifyAgainAfterAReopen() {
        val tracker = EncounterTracker(identity)
        val sentence = candidate()
        tracker.seedCommitted(setOf(sentence.stableId))
        tracker.observe(listOf(measurement(sentence)), now = 0)
        val result = tracker.observe(listOf(measurement(sentence)), now = 5000)
        assertTrue(result.none { it is EncounterUpdate.Prepared })
        assertEquals(0, tracker.preparedCount())
    }

    @Test
    fun knownUnitNeverAccumulatesAndDecayNeverAssignsIt() {
        val tracker = EncounterTracker(identity)
        val sentence = candidate(unit = "lu-known")
        tracker.updateKnownUnits(setOf("lu-known"))
        tracker.observe(listOf(measurement(sentence)), now = 0)
        val result = tracker.observe(listOf(measurement(sentence)), now = 5000)
        assertTrue(result.none { it is EncounterUpdate.Prepared })
        assertEquals(0, tracker.preparedCount())
    }

    // ------------------------------------------------------------ decay table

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
    fun pinnedIsAlwaysHighAndKnownHasNoMarking() {
        assertEquals(
            LearningIntensity.HIGH,
            DecayPolicy.intensityFor(7, SavedWordStatus.PINNED),
        )
        assertEquals(
            LearningIntensity.NONE,
            DecayPolicy.intensityFor(0, SavedWordStatus.KNOWN),
        )
        assertEquals(
            LearningIntensity.NONE,
            DecayPolicy.intensityFor(0, null),
        )
    }

    @Test
    fun onlyAutoTrackedUnitsAccumulateEncounters() {
        assertTrue(DecayPolicy.accumulatesEncounters(SavedWordStatus.AUTO_TRACKED))
        assertFalse(DecayPolicy.accumulatesEncounters(SavedWordStatus.PINNED))
        assertFalse(DecayPolicy.accumulatesEncounters(SavedWordStatus.KNOWN))
        assertFalse(DecayPolicy.accumulatesEncounters(null))
    }

    @Test
    fun unpinningResumesThePreviousAutomaticCycle() {
        // Pinning does not delete encounters, so the automatic level that was stored
        // before the pin is still what an unpin shows.
        val beforePin = DecayPolicy.intensityFor(3, SavedWordStatus.AUTO_TRACKED)
        val pinned = DecayPolicy.intensityFor(3, SavedWordStatus.PINNED)
        val afterUnpin = DecayPolicy.intensityFor(3, SavedWordStatus.AUTO_TRACKED)
        assertEquals(LearningIntensity.LOW, beforePin)
        assertEquals(LearningIntensity.HIGH, pinned)
        assertEquals(beforePin, afterUnpin)
    }

    // -------------------------------------------------------------- identity

    @Test
    fun blockIdentityRejectsRevisionAndHashMismatch() {
        val text = "Una frase. Otra frase."
        val key = candidate(start = 0, end = 10).key(identity)
        assertTrue(EncounterIdentity.matchesBlock(text, 0, "bh1", key))
        assertFalse(EncounterIdentity.matchesBlock(text, 1, "bh1", key))
        assertFalse(EncounterIdentity.matchesBlock(text, 0, "bh-other", key))
    }

    @Test
    fun splitSurrogateRangeIsRejected() {
        val text = "a😀b"
        val key = candidate(start = 0, end = 10).key(identity).copy(
            sentenceStartUtf16 = 2, sentenceEndUtf16 = 3,
        )
        // Offset 2 is the low surrogate of the pair at 1..2.
        assertFalse(EncounterIdentity.matchesBlock(text, 0, "bh1", key))
    }

    @Test
    fun evidenceMustBeCommittedResolvedForTheExactUnit() {
        val key = candidate().key(identity)
        assertTrue(
            EncounterIdentity.evidenceSupports(
                eventUnitId = "lu-a", eventResolution = "RESOLVED",
                eventDisplayCommitted = true, eventBlockId = "b1",
                eventBlockTextHash = "bh1", eventRangeContainsSentence = true, key = key,
            ),
        )
        assertFalse(
            EncounterIdentity.evidenceSupports(
                eventUnitId = "lu-b", eventResolution = "RESOLVED",
                eventDisplayCommitted = true, eventBlockId = "b1",
                eventBlockTextHash = "bh1", eventRangeContainsSentence = true, key = key,
            ),
        )
        assertFalse(
            EncounterIdentity.evidenceSupports(
                eventUnitId = "lu-a", eventResolution = "AMBIGUOUS",
                eventDisplayCommitted = true, eventBlockId = "b1",
                eventBlockTextHash = "bh1", eventRangeContainsSentence = true, key = key,
            ),
        )
        assertFalse(
            EncounterIdentity.evidenceSupports(
                eventUnitId = "lu-a", eventResolution = "RESOLVED",
                eventDisplayCommitted = false, eventBlockId = "b1",
                eventBlockTextHash = "bh1", eventRangeContainsSentence = true, key = key,
            ),
        )
    }

    @Test
    fun sentenceKeyIsStableAndDistinguishesEveryCanonicalField() {
        val base = candidate().key(identity)
        assertEquals(base.digest, candidate().key(identity).digest)
        assertTrue(base.digest != candidate(unit = "lu-b").key(identity).digest)
        assertTrue(base.digest != candidate(start = 1).key(identity).digest)
        assertTrue(base.digest != candidate(blockHash = "bh2").key(identity).digest)
        assertTrue(
            base.digest != candidate().key(identity.copy(blocksRevision = 2)).digest,
        )
        assertTrue(
            base.digest != candidate().key(identity.copy(documentModelVersion = "0.3")).digest,
        )
        assertTrue(base.digest != candidate().key(identity.copy(contentHash = "hash-2")).digest)
    }

    @Test
    fun sentenceBoundsComeFromTheExistingSegmenter() {
        val text = "Ayer fui al banco. Hoy vuelvo temprano."
        val bounds = sentenceBounds(text, text.indexOf("Hoy"), text.indexOf("Hoy") + 3)
        assertEquals(19, bounds.startUtf16)
        assertEquals(text.length, bounds.endUtf16)
        assertEquals("Hoy vuelvo temprano.", bounds.text)
    }
}
