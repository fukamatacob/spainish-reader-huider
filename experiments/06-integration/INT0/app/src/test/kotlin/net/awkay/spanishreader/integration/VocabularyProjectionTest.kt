package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus
import net.awkay.spanishreader.integration.core.userdb.VocabularyEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic JVM checks for the pure Vocabulary list projection: counts,
 * filtering, search across lemma/gloss/forms, sorting and the identity boundary.
 */
class VocabularyProjectionTest {
    private fun entry(
        id: String,
        lemma: String,
        gloss: String? = "meaning",
        status: SavedWordStatus = SavedWordStatus.AUTO_TRACKED,
        encounters: Int = 1,
        last: Long? = 1000L,
        forms: List<String> = listOf(lemma),
    ) = VocabularyEntry(
        lexicalUnitId = id,
        lemma = lemma,
        gloss = gloss,
        displayForm = lemma,
        pos = "verb",
        upos = "VERB",
        status = status,
        encounterCount = encounters,
        lastEncounterAt = last,
        forms = forms,
    )

    @Test
    fun emptyCollectionHasZeroCountsAndNoRows() {
        val state = VocabularyProjection.list(emptyList(), VocabularyQuery())
        assertEquals(0, state.totalCount)
        assertEquals(0, state.pinnedCount)
        assertEquals(0, state.knownCount)
        assertTrue(state.rows.isEmpty())
    }

    @Test
    fun twoSensesOfOneFormStaySeparateRows() {
        val wine = entry("unit-wine", "vino", gloss = "wine")
        val come = entry("unit-come", "venir", gloss = "came")
        val state = VocabularyProjection.list(listOf(wine, come), VocabularyQuery())
        assertEquals(2, state.rows.size)
        assertEquals(listOf("unit-come", "unit-wine"), state.rows.map { it.entry.lexicalUnitId }.sorted())
    }

    @Test
    fun filterCountsDescribeTheWholeCollectionNotTheVisibleRows() {
        val entries = listOf(
            entry("a", "uno", status = SavedWordStatus.PINNED),
            entry("b", "dos", status = SavedWordStatus.PINNED),
            entry("c", "tres", status = SavedWordStatus.KNOWN),
            entry("d", "cuatro", status = SavedWordStatus.AUTO_TRACKED),
        )
        val state = VocabularyProjection.list(entries, VocabularyQuery(filter = VocabularyFilter.PINNED))
        assertEquals(2, state.rows.size)
        assertEquals(4, state.totalCount)
        assertEquals(2, state.pinnedCount)
        assertEquals(1, state.knownCount)
    }

    @Test
    fun pinnedAndKnownFiltersReadExistingStatuses() {
        val entries = listOf(
            entry("a", "uno", status = SavedWordStatus.PINNED),
            entry("b", "dos", status = SavedWordStatus.KNOWN),
            entry("c", "tres", status = SavedWordStatus.AUTO_TRACKED),
        )
        assertEquals(
            listOf("a"),
            VocabularyProjection.list(entries, VocabularyQuery(filter = VocabularyFilter.PINNED))
                .rows.map { it.entry.lexicalUnitId },
        )
        assertEquals(
            listOf("b"),
            VocabularyProjection.list(entries, VocabularyQuery(filter = VocabularyFilter.KNOWN))
                .rows.map { it.entry.lexicalUnitId },
        )
        assertEquals(3, VocabularyProjection.list(entries, VocabularyQuery()).rows.size)
    }

    @Test
    fun searchMatchesLemma() {
        val entries = listOf(entry("a", "ventana", gloss = "window"), entry("b", "casa", gloss = "house"))
        val state = VocabularyProjection.list(entries, VocabularyQuery(search = "vent"))
        assertEquals(listOf("a"), state.rows.map { it.entry.lexicalUnitId })
        assertEquals(2, state.totalCount)
    }

    @Test
    fun searchMatchesGloss() {
        val entries = listOf(entry("a", "ventana", gloss = "window"), entry("b", "casa", gloss = "house"))
        val state = VocabularyProjection.list(entries, VocabularyQuery(search = "HOUSE"))
        assertEquals(listOf("b"), state.rows.map { it.entry.lexicalUnitId })
    }

    @Test
    fun searchMatchesEncounteredFormAndReportsTheForm() {
        val entries = listOf(
            entry("a", "venir", gloss = "to come", forms = listOf("vine", "vino")),
            entry("b", "vino", gloss = "wine", forms = listOf("vino")),
        )
        val state = VocabularyProjection.list(entries, VocabularyQuery(search = "vine"))
        assertEquals(listOf("a"), state.rows.map { it.entry.lexicalUnitId })
        assertEquals("vine", state.rows.single().matchForm)
    }

    @Test
    fun searchUsesTheProjectNormalizationPolicy() {
        val entries = listOf(entry("a", "café", gloss = "coffee"))
        // Case-insensitive and NFC-normalized, like SpanishNormalizer and the
        // dictionary. Accents are part of the saved form and are not folded.
        assertEquals(1, VocabularyProjection.list(entries, VocabularyQuery(search = "CAFÉ")).rows.size)
        assertEquals(1, VocabularyProjection.list(entries, VocabularyQuery(search = "café")).rows.size)
        assertTrue(VocabularyProjection.list(entries, VocabularyQuery(search = "cafe")).rows.isEmpty())
    }

    @Test
    fun searchDoesNotLeakUnrelatedEntries() {
        val entries = listOf(entry("a", "vino", gloss = "wine"), entry("b", "venir", gloss = "come"))
        assertTrue(VocabularyProjection.list(entries, VocabularyQuery(search = "zzz")).rows.isEmpty())
    }

    @Test
    fun sortingRecentEncountersAndAlphabetical() {
        val entries = listOf(
            entry("a", "zeta", encounters = 1, last = 300L),
            entry("b", "alfa", encounters = 5, last = 100L),
            entry("c", "media", encounters = 3, last = 200L),
        )
        assertEquals(
            listOf("a", "c", "b"),
            VocabularyProjection.list(entries, VocabularyQuery(sort = VocabularySort.RECENT))
                .rows.map { it.entry.lexicalUnitId },
        )
        assertEquals(
            listOf("b", "c", "a"),
            VocabularyProjection.list(entries, VocabularyQuery(sort = VocabularySort.ENCOUNTERS))
                .rows.map { it.entry.lexicalUnitId },
        )
        assertEquals(
            listOf("b", "c", "a"),
            VocabularyProjection.list(entries, VocabularyQuery(sort = VocabularySort.ALPHABETICAL))
                .rows.map { it.entry.lexicalUnitId },
        )
    }

    @Test
    fun filterSearchAndSortCombine() {
        val entries = listOf(
            entry("a", "ventana", gloss = "window", status = SavedWordStatus.PINNED, encounters = 2, last = 10L),
            entry("b", "ventilador", gloss = "fan", status = SavedWordStatus.PINNED, encounters = 7, last = 20L),
            entry("c", "venta", gloss = "sale", status = SavedWordStatus.KNOWN, encounters = 9, last = 30L),
        )
        val state = VocabularyProjection.list(
            entries,
            VocabularyQuery(VocabularyFilter.PINNED, "vent", VocabularySort.ENCOUNTERS),
        )
        assertEquals(listOf("b", "a"), state.rows.map { it.entry.lexicalUnitId })
        assertEquals(3, state.totalCount)
        assertEquals(2, state.pinnedCount)
    }

    @Test
    fun entriesWithoutEncountersSortLastAndKeepZeroCount() {
        val entries = listOf(
            entry("a", "nuevo", encounters = 0, last = null, forms = emptyList()),
            entry("b", "viejo", encounters = 4, last = 500L),
        )
        val state = VocabularyProjection.list(entries, VocabularyQuery())
        assertEquals(listOf("b", "a"), state.rows.map { it.entry.lexicalUnitId })
        assertEquals(0, state.rows.last().entry.encounterCount)
        assertNull(state.rows.last().entry.lastEncounterAt)
    }

    @Test
    fun blankSearchReturnsEverythingWithNoMatchForm() {
        val entries = listOf(entry("a", "uno"), entry("b", "dos"))
        val state = VocabularyProjection.list(entries, VocabularyQuery(search = "   "))
        assertEquals(2, state.rows.size)
        assertTrue(state.rows.all { it.matchForm == null })
    }
}
