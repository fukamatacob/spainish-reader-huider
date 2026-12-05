package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.userdb.LibraryItem

/**
 * Read-only presentation projection of the user's library.
 *
 * This file contains no persistence logic and never touches the User DB. It takes
 * the rows that [net.awkay.spanishreader.integration.core.userdb.UserRepository.listLibrary]
 * already returns and decides which section each document belongs to.
 *
 * The invariant that matters: every document appears exactly once, in exactly one
 * section. The previous screen truncated "Reading now" with `take(3)` and had no
 * section for finished texts, so documents could become unreachable.
 */
data class LibraryProjection(
    /** Last opened, unfinished document; null when there is none. */
    val continueReading: LibraryItem?,
    /** Other started, unfinished documents, most recently opened first. */
    val readingNow: List<LibraryItem>,
    /** Documents that were never opened. */
    val wantToRead: List<LibraryItem>,
    /** Documents at 100%. */
    val finished: List<LibraryItem>,
    /** Everything above, in the same order, for a cheap completeness assertion. */
    val all: List<LibraryItem>,
    val archived: List<LibraryItem> = emptyList(),
) {
    val isEmpty: Boolean get() = all.isEmpty() && archived.isEmpty()

    companion object {
        /**
         * Pure projection. Order of [items] is preserved within each section, except
         * where an explicit rule below says otherwise.
         *
         * Rules, exactly as specified:
         *  - finished means progressPermille == 1000.
         *  - opened means the document has a progress row or a non-null lastOpenedAt.
         *    A document opened but not scrolled has progress == 0 and is still
         *    eligible for Continue reading.
         *  - Continue reading is the opened, unfinished document with the greatest
         *    lastOpenedAt. Ties fall back to the incoming order, which the repository
         *    already sorts by COALESCE(last_opened_at, created_at) DESC.
         *  - Reading now is every other opened, unfinished document.
         *  - Want to read is every never-opened document.
         *  - Finished is every completed document.
         */
        fun from(items: List<LibraryItem>): LibraryProjection {
            val finished = mutableListOf<LibraryItem>()
            val openedUnfinished = mutableListOf<LibraryItem>()
            val neverOpened = mutableListOf<LibraryItem>()

            val (archived, active) = items.partition { it.document.archivedAt != null }
            active.forEach { item ->
                val permille = item.progress?.progressPermille
                val opened = item.progress != null || item.document.lastOpenedAt != null
                when {
                    permille != null && permille >= FINISHED_PERMILLE -> finished += item
                    opened -> openedUnfinished += item
                    else -> neverOpened += item
                }
            }

            // Explicit lastOpenedAt ordering: the repository order is a COALESCE with
            // created_at, which is not the same thing. A document that was opened
            // earlier but created later must not outrank a more recently opened one.
            val byRecency = openedUnfinished.sortedWith(
                compareByDescending<LibraryItem> { it.document.lastOpenedAt ?: Long.MIN_VALUE }
                    .thenByDescending { it.progress?.updatedAt ?: Long.MIN_VALUE },
            )

            val continueReading = byRecency.firstOrNull()
            val readingNow = if (continueReading == null) emptyList() else byRecency.drop(1)

            return LibraryProjection(
                continueReading = continueReading,
                readingNow = readingNow,
                wantToRead = neverOpened,
                finished = finished,
                all = listOfNotNull(continueReading) + readingNow + neverOpened + finished,
                archived = archived.sortedWith(
                    compareByDescending<LibraryItem> { it.document.archivedAt }.thenBy { it.document.id },
                ),
            )
        }

        const val FINISHED_PERMILLE = 1000
    }
}

/** Percent shown in the UI; 640 permille becomes "64%". */
fun LibraryItem.progressPercent(): Int? =
    progress?.progressPermille?.let { (it / 10).coerceIn(0, 100) }

/** Fraction for the progress bar, 0f..1f. */
fun LibraryItem.progressFraction(): Float =
    ((progress?.progressPermille ?: 0).coerceIn(0, 1000)) / 1000f
