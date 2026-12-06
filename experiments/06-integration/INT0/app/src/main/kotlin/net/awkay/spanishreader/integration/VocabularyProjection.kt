package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus
import net.awkay.spanishreader.integration.core.userdb.VocabularyEntry
import java.util.Locale

/** Collection filter of the single Vocabulary list. Difficult is not implemented yet. */
enum class VocabularyFilter { ALL, PINNED, KNOWN }

/** Sort order of the Vocabulary list. */
enum class VocabularySort { RECENT, ENCOUNTERS, ALPHABETICAL }

data class VocabularyQuery(
    val filter: VocabularyFilter = VocabularyFilter.ALL,
    val search: String = "",
    val sort: VocabularySort = VocabularySort.RECENT,
)

/**
 * One Vocabulary list row: the saved unit plus its derived display fields. It
 * exposes the whole collection counts, independent of the visible window.
 */
data class VocabularyRow(
    val entry: VocabularyEntry,
    val matchForm: String?,
)

data class VocabularyListState(
    val rows: List<VocabularyRow>,
    val totalCount: Int,
    val pinnedCount: Int,
    val knownCount: Int,
    val query: VocabularyQuery,
)

/**
 * Pure list projection used by the Vocabulary screen.
 *
 * Filtering, search and sorting operate on the already-read collection, so the
 * screen never issues per-row SQL and the counts always describe the whole saved
 * collection instead of the filtered or scrolled window.
 */
object VocabularyProjection {
    fun statusMatches(entry: VocabularyEntry, filter: VocabularyFilter): Boolean = when (filter) {
        VocabularyFilter.ALL -> true
        VocabularyFilter.PINNED -> entry.status == SavedWordStatus.PINNED
        VocabularyFilter.KNOWN -> entry.status == SavedWordStatus.KNOWN
    }

    /**
     * Search covers the saved lemma, the saved gloss and the encountered forms.
     * Matching is case-insensitive and NFC-normalized through the shared
     * `SpanishNormalizer` policy, which preserves diacritics. Accents are not
     * folded, so "cafe" does not match "café".
     */
    fun matchedForm(entry: VocabularyEntry, search: String): String? {
        val needle = normalizeQuery(search)
        if (needle.isEmpty()) return ""
        if (normalizeQuery(entry.heading).contains(needle)) return ""
        if (entry.gloss?.let { normalizeQuery(it).contains(needle) } == true) return ""
        return entry.forms.firstOrNull { normalizeQuery(it).contains(needle) }
    }

    fun list(entries: List<VocabularyEntry>, query: VocabularyQuery): VocabularyListState {
        val filtered = entries.filter { statusMatches(it, query.filter) }
        val searched = if (query.search.isBlank()) {
            filtered.map { VocabularyRow(it, null) }
        } else {
            filtered.mapNotNull { entry ->
                matchedForm(entry, query.search)?.let { VocabularyRow(entry, it) }
            }
        }
        val rows = when (query.sort) {
            VocabularySort.RECENT -> searched.sortedWith(
                compareByDescending<VocabularyRow> { it.entry.lastEncounterAt ?: 0L }
                    .thenBy { it.entry.heading.lowercase(Locale.ROOT) }
                    .thenBy { it.entry.lexicalUnitId },
            )
            VocabularySort.ENCOUNTERS -> searched.sortedWith(
                compareByDescending<VocabularyRow> { it.entry.encounterCount }
                    .thenByDescending { it.entry.lastEncounterAt ?: 0L }
                    .thenBy { it.entry.heading.lowercase(Locale.ROOT) }
                    .thenBy { it.entry.lexicalUnitId },
            )
            VocabularySort.ALPHABETICAL -> searched.sortedWith(
                compareBy<VocabularyRow> { it.entry.heading.lowercase(Locale.ROOT) }
                    .thenBy { it.entry.lexicalUnitId },
            )
        }
        return VocabularyListState(
            rows = rows,
            totalCount = entries.size,
            pinnedCount = entries.count { it.status == SavedWordStatus.PINNED },
            knownCount = entries.count { it.status == SavedWordStatus.KNOWN },
            query = query,
        )
    }

    private fun normalizeQuery(value: String): String =
        net.awkay.spanishreader.integration.core.model.SpanishNormalizer.normalize(value).trim()
}
