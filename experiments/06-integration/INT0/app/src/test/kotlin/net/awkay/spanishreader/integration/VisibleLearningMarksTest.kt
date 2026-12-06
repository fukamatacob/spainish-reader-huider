package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.learning.LearningIntensity
import net.awkay.spanishreader.integration.core.userdb.HighlightOccurrence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VisibleLearningMarksTest {
    @Test fun combinesOverlapsWithoutFillingGapsAndMasksOnlyFocusIntersection() {
        val marks = listOf(
            HighlightOccurrence("b", 1, 5, "legacy", LearningIntensity.MID),
            HighlightOccurrence("b", 3, 10),
            HighlightOccurrence("b", 12, 14),
        )
        val learning = ReadingPreferences(mode = ReadingMode.LEARNING, intensity = MarkingIntensity.NORMAL)
        assertEquals(listOf(
            VisibleLearningMark(1, 3, LearningIntensity.MID),
            VisibleLearningMark(3, 10, LearningIntensity.HIGH),
            VisibleLearningMark(12, 14, LearningIntensity.HIGH),
        ), visibleLearningMarks(marks, null, learning))
        assertEquals(listOf(
            VisibleLearningMark(1, 3, LearningIntensity.MID),
            VisibleLearningMark(3, 4, LearningIntensity.HIGH),
            VisibleLearningMark(7, 10, LearningIntensity.HIGH),
            VisibleLearningMark(12, 14, LearningIntensity.HIGH),
        ), visibleLearningMarks(marks, 4 to 7, learning))
        assertTrue(visibleLearningMarks(marks, null, learning.copy(mode = ReadingMode.READING)).isEmpty())
        assertTrue(visibleLearningMarks(marks, null, learning.copy(intensity = MarkingIntensity.OFF)).isEmpty())
    }
}
