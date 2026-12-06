package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.userdb.LearningUnitRef
import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus
import net.awkay.spanishreader.integration.core.userdb.VocabularyEntry
import net.awkay.spanishreader.poc05d.llm.CefrLevel
import net.awkay.spanishreader.poc05d.llm.LearningTextLength
import org.junit.Assert.*
import org.junit.Test

class TextStudioPinnedTest {
    @Test fun defaultsAndPinnedSelectionAreStableAndDoNotSendPrivateIdentity() {
        assertEquals(CefrLevel.A2, StudioSettings().level)
        assertEquals(StudioVariant.LATIN_AMERICAN, StudioSettings().variant)
        assertEquals(LearningTextLength.MEDIUM, StudioSettings().length)
        assertFalse(StudioSettings().shorter)
        val entries = listOf(
            entry("secret-id-1", "Café", "coffee", 10),
            entry("secret-id-2", "CAFE\u0301", "Coffee", 9),
            entry("secret-id-3", "guagua", "bus", 11, provisional = true),
            entry("secret-id-4", "café", "café bar", 8),
            entry("secret-id-5", "x".repeat(81), "too long", 12),
            entry("secret-id-6", "perro", "dog", 15, status = SavedWordStatus.KNOWN),
        )
        val selected = selectStudioPinned(entries)
        assertEquals(listOf("guagua — bus", "Café — coffee", "café — café bar"), selected.words)
        assertEquals(2, selected.excluded)
        assertEquals(selected, selectStudioPinned(entries.reversed()))
        assertEquals(20, selectStudioPinned((1..25).map { entry("id-$it", "palabra-$it", "", it.toLong()) }).words.size)
    }

    private fun entry(
        id: String,
        form: String,
        gloss: String,
        time: Long,
        provisional: Boolean = false,
        status: SavedWordStatus = SavedWordStatus.PINNED,
    ) = VocabularyEntry(
        lexicalUnitId = id,
        lemma = if (provisional) "wrong-lemma" else form,
        gloss = gloss,
        displayForm = form,
        pos = null,
        upos = null,
        status = status,
        encounterCount = 1,
        lastEncounterAt = time,
        forms = listOf(form),
        unit = if (provisional) LearningUnitRef.Provisional(id) else LearningUnitRef.Dictionary(id),
    )
}
