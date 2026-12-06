package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.learning.LearningIntensity
import net.awkay.spanishreader.integration.core.userdb.HighlightOccurrence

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

internal data class VisibleLearningMark(val start: Int, val end: Int, val level: LearningIntensity)

/** Draw each interval once at its strongest level, excluding just the active focus interval. */
internal fun visibleLearningMarks(
    marks: List<HighlightOccurrence>,
    focus: Pair<Int, Int>?,
    preferences: ReadingPreferences,
): List<VisibleLearningMark> {
    if (preferences.mode == ReadingMode.READING || preferences.intensity == MarkingIntensity.OFF) return emptyList()
    data class Edge(val level: LearningIntensity, val delta: Int)
    val edges = sortedMapOf<Int, MutableList<Edge>>()
    fun add(start: Int, end: Int, level: LearningIntensity) {
        if (start >= end) return
        edges.getOrPut(start) { mutableListOf() } += Edge(level, 1)
        edges.getOrPut(end) { mutableListOf() } += Edge(level, -1)
    }
    marks.forEach { mark ->
        val level = effectiveMarkingIntensity(preferences.mode, preferences.intensity, mark.intensity)
        if (level != LearningIntensity.NONE) {
            if (focus == null) add(mark.tokenStartUtf16, mark.tokenEndUtf16, level)
            else {
                add(mark.tokenStartUtf16, minOf(mark.tokenEndUtf16, focus.first), level)
                add(maxOf(mark.tokenStartUtf16, focus.second), mark.tokenEndUtf16, level)
            }
        }
    }
    val levels = listOf(LearningIntensity.HIGH, LearningIntensity.MID, LearningIntensity.LOW)
    val active = IntArray(LearningIntensity.entries.size)
    val result = mutableListOf<VisibleLearningMark>()
    var previous = edges.keys.firstOrNull()
    for ((position, changes) in edges) {
        val start = previous ?: position
        val level = levels.firstOrNull { active[it.ordinal] > 0 }
        if (start < position && level != null) {
            val last = result.lastOrNull()
            if (last != null && last.end == start && last.level == level) {
                result[result.lastIndex] = last.copy(end = position)
            } else {
                result += VisibleLearningMark(start, position, level)
            }
        }
        changes.forEach { active[it.level.ordinal] += it.delta }
        previous = position
    }
    return result
}
