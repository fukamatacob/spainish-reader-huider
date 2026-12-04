package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.userdb.LibraryItem
import java.text.Normalizer

/**
 * Compact Library search over document titles.
 *
 * This is a pure presentation filter over the rows the Library already has, so a
 * keystroke never touches the User DB, Language Core or document source text. It is
 * deliberately narrow, matching the agreed scope:
 *
 *  - case-insensitive substring match on the document title;
 *  - both sides normalized to Unicode NFC, so canonically equivalent input matches;
 *  - accents are significant ("cafe" does not match "café");
 *  - no transliteration, fuzzy matching, stemming or full-text indexing;
 *  - outer whitespace of the query is trimmed.
 *
 * Order is the incoming order, which is [LibraryProjection.all]: the same authoritative
 * ordering the home screen uses, so a result list can never reorder or duplicate rows.
 */
object LibrarySearch {

    /**
     * The library in search mode.
     *
     * [query] is the trimmed, NFC-normalized query actually used. [results] is empty when
     * nothing matches; callers must distinguish that from the query being blank, which is
     * why [isSearching] exists rather than testing `results.isEmpty()`.
     */
    data class State(
        val query: String,
        val isSearching: Boolean,
        val results: List<LibraryItem>,
    )

    /**
     * The production search path: filter the authoritative projection, not the raw rows.
     *
     * [net.awkay.spanishreader.integration.core.userdb.UserRepository.listLibrary] sorts
     * by `COALESCE(last_opened_at, created_at)`, while the authoritative library order is
     * continue-reading, reading-now, want-to-read, finished. Calling this function keeps
     * the UI and its tests on exactly one composition.
     */
    fun searchLibrary(library: List<LibraryItem>, rawQuery: String): State =
        filter(LibraryProjection.from(library).all, rawQuery)

    /**
     * Filters [all] by [rawQuery].
     *
     * A blank query is not a search: it returns the unchanged library and
     * `isSearching = false`, so the caller can render the exact existing home sections.
     */
    fun filter(all: List<LibraryItem>, rawQuery: String): State {
        val query = normalizeForMatch(rawQuery.trim())
        if (query.isEmpty()) {
            return State(query = "", isSearching = false, results = all)
        }
        val results = all.filter { item ->
            normalizeForMatch(item.document.title).contains(query)
        }
        return State(query = query, isSearching = true, results = results)
    }

    /**
     * The one normalization both sides go through.
     *
     * NFC makes canonically equivalent strings compare equal while accents stay
     * significant. Lowercasing is locale-independent so a Turkish locale cannot change
     * which titles match.
     */
    fun normalizeForMatch(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFC).lowercase()
}
