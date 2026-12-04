package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.learning.LearningIntensity

/**
 * Reader display mode. It affects only how the amber marking is drawn.
 *
 * Data, history, status, epochs and encounter qualification are untouched: SPEC §8.5
 * requires that switching modes never changes the story, statuses or the accumulation
 * policy.
 */
enum class ReadingMode {
    /** Reading: no persistent amber marking at all. Focus and history keep working. */
    READING,

    /** Learning: the persisted marking is shown, attenuated by [MarkingIntensity]. */
    LEARNING,
}

/**
 * How strongly the marking is drawn while in [ReadingMode.LEARNING].
 *
 * The stored learning level itself is never rewritten; this is a display-only
 * attenuation of the level the repository already computed.
 */
enum class MarkingIntensity {
    /** The persisted level, exactly as today. */
    NORMAL,

    /** One step fainter: HIGH becomes MID, MID becomes LOW, LOW disappears. */
    SUBTLE,

    /** No marking at all. */
    OFF,
}

/**
 * Pure, display-only projection from the stored learning level to the level that is
 * actually painted.
 *
 * Exhaustive by construction: every mode, intensity and level has exactly one outcome,
 * and the stored level is never mutated. There is no alpha blending — the result is one
 * of the existing approved tokens, or no paint at all.
 */
fun effectiveMarkingIntensity(
    mode: ReadingMode,
    intensity: MarkingIntensity,
    level: LearningIntensity,
): LearningIntensity = when (mode) {
    // Reading hides every persistent amber marking, including pins and ambiguity. The
    // blue focus and all lookup/history behaviour stay operational.
    ReadingMode.READING -> LearningIntensity.NONE
    ReadingMode.LEARNING -> when (intensity) {
        MarkingIntensity.NORMAL -> level
        MarkingIntensity.SUBTLE -> when (level) {
            LearningIntensity.HIGH -> LearningIntensity.MID
            LearningIntensity.MID -> LearningIntensity.LOW
            LearningIntensity.LOW -> LearningIntensity.NONE
            LearningIntensity.NONE -> LearningIntensity.NONE
        }
        MarkingIntensity.OFF -> LearningIntensity.NONE
    }
}

/** Compact user-facing names; the enum values themselves stay explicit and stable. */
val ReadingMode.label: String
    get() = when (this) {
        ReadingMode.READING -> "Reading"
        ReadingMode.LEARNING -> "Learning"
    }

val MarkingIntensity.label: String
    get() = when (this) {
        MarkingIntensity.NORMAL -> "Normal"
        MarkingIntensity.SUBTLE -> "Subtle"
        MarkingIntensity.OFF -> "Off"
    }
