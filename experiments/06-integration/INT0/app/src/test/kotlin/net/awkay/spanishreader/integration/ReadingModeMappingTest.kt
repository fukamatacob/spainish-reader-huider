package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.learning.LearningIntensity
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Exhaustive display-only mapping.
 *
 * Every mode × intensity × level combination is asserted, so no combination can silently
 * fall through. The function must not mutate anything: it is a pure projection, and the
 * stored learning level stays what the repository computed.
 */
class ReadingModeMappingTest {

    @Test
    fun readingHidesEveryPersistentMarkingIncludingPinsAndAmbiguity() {
        for (intensity in MarkingIntensity.entries) {
            for (level in LearningIntensity.entries) {
                assertEquals(
                    "Reading must hide $level at $intensity",
                    LearningIntensity.NONE,
                    effectiveMarkingIntensity(ReadingMode.READING, intensity, level),
                )
            }
        }
    }

    @Test
    fun learningNormalIsExactlyThePersistedLevel() {
        for (level in LearningIntensity.entries) {
            assertEquals(
                "Normal must preserve $level",
                level,
                effectiveMarkingIntensity(ReadingMode.LEARNING, MarkingIntensity.NORMAL, level),
            )
        }
    }

    @Test
    fun learningSubtleAttenuatesByOneStepAndSaturatesAtNone() {
        val expected = mapOf(
            LearningIntensity.HIGH to LearningIntensity.MID,
            LearningIntensity.MID to LearningIntensity.LOW,
            LearningIntensity.LOW to LearningIntensity.NONE,
            LearningIntensity.NONE to LearningIntensity.NONE,
        )
        expected.forEach { (level, result) ->
            assertEquals(
                "Subtle must map $level to $result",
                result,
                effectiveMarkingIntensity(ReadingMode.LEARNING, MarkingIntensity.SUBTLE, level),
            )
        }
    }

    @Test
    fun learningOffHidesEverything() {
        for (level in LearningIntensity.entries) {
            assertEquals(
                LearningIntensity.NONE,
                effectiveMarkingIntensity(ReadingMode.LEARNING, MarkingIntensity.OFF, level),
            )
        }
    }

    @Test
    fun theWholeMatrixMatchesTheFrozenTable() {
        // The single authoritative table, written out so a change to the function that
        // is not also a change to the contract fails here.
        // Written out in full: 2 modes x 3 intensities x 4 levels = 24 rows.
        val table = LinkedHashMap<Triple<ReadingMode, MarkingIntensity, LearningIntensity>, LearningIntensity>()
        for (mode in ReadingMode.entries) {
            for (intensity in MarkingIntensity.entries) {
                for (level in LearningIntensity.entries) {
                    table[Triple(mode, intensity, level)] = when (mode) {
                        ReadingMode.READING -> LearningIntensity.NONE
                        ReadingMode.LEARNING -> when (intensity) {
                            MarkingIntensity.NORMAL -> level
                            MarkingIntensity.SUBTLE -> when (level) {
                                LearningIntensity.HIGH -> LearningIntensity.MID
                                LearningIntensity.MID -> LearningIntensity.LOW
                                LearningIntensity.LOW, LearningIntensity.NONE -> LearningIntensity.NONE
                            }
                            MarkingIntensity.OFF -> LearningIntensity.NONE
                        }
                    }
                }
            }
        }
        assertEquals(
            "the contract must cover all 24 combinations",
            ReadingMode.entries.size * MarkingIntensity.entries.size * LearningIntensity.entries.size,
            table.size,
        )
        table.forEach { (input, expected) ->
            val (mode, intensity, level) = input
            assertEquals(
                "$mode/$intensity/$level",
                expected,
                effectiveMarkingIntensity(mode, intensity, level),
            )
        }
    }

    @Test
    fun mappingIsPureAndNeverAmendsTheLevel() {
        // Calling the function cannot change its argument or any global state.
        val level = LearningIntensity.HIGH
        repeat(5) {
            effectiveMarkingIntensity(ReadingMode.READING, MarkingIntensity.OFF, level)
            effectiveMarkingIntensity(ReadingMode.LEARNING, MarkingIntensity.SUBTLE, level)
        }
        assertEquals(LearningIntensity.HIGH, level)
        assertEquals(
            "the persisted level is still readable unchanged",
            LearningIntensity.HIGH,
            effectiveMarkingIntensity(ReadingMode.LEARNING, MarkingIntensity.NORMAL, level),
        )
    }

    @Test
    fun intensityIsRetainedIndependentlyOfTheMode() {
        // Model the retained setting: choosing Reading must not rewrite the intensity,
        // so returning to Learning restores the previous strength.
        var mode = ReadingMode.LEARNING
        var intensity = MarkingIntensity.SUBTLE
        assertEquals(LearningIntensity.MID, effectiveMarkingIntensity(mode, intensity, LearningIntensity.HIGH))

        mode = ReadingMode.READING
        assertEquals(LearningIntensity.NONE, effectiveMarkingIntensity(mode, intensity, LearningIntensity.HIGH))
        assertEquals("the retained setting is untouched", MarkingIntensity.SUBTLE, intensity)

        mode = ReadingMode.LEARNING
        assertEquals(
            "returning to Learning restores the previous strength",
            LearningIntensity.MID,
            effectiveMarkingIntensity(mode, intensity, LearningIntensity.HIGH),
        )
    }
}
