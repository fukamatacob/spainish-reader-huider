package net.awkay.spanishreader.integration

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import net.awkay.spanishreader.integration.core.userdb.LibraryItem

/**
 * Read-only Library reader with the same cancellation and generation discipline as
 * the accepted [VocabularyLoader].
 *
 * The problem this solves: a slow older read must never publish over a newer one.
 * Concretely, if refresh A starts before an import and finishes after refresh B,
 * A would otherwise restore the pre-import list and the new document would vanish.
 * A stale request must also not clear the spinner or publish an error.
 *
 * This is deliberately not a general state framework: it has one list, one
 * loading flag, one error and one generation counter.
 */
internal class LibraryLoader(
    private val scope: CoroutineScope,
    private val source: suspend () -> List<LibraryItem>,
) {
    data class ListState(
        val items: List<LibraryItem> = emptyList(),
        val reading: Boolean = false,
        val error: String? = null,
    )

    var list: ListState = ListState()
        private set

    /** Invoked after every published change so the owner can mirror the state. */
    var listener: (() -> Unit)? = null

    private var generation = 0
    private var job: Job? = null

    fun refresh() {
        // Cancel the previous read so a superseded request cannot keep running and
        // cannot publish when it eventually returns.
        job?.cancel()
        val current = ++generation
        // Keep the previous collection visible while the new read is in flight; the
        // screen decides how to present "loading with content" vs "loading empty".
        publish(ListState(items = list.items, reading = true, error = null))
        job = scope.launch {
            val loaded = try {
                source()
            } catch (cancelled: CancellationException) {
                // Cancellation is control flow, never a read error.
                throw cancelled
            } catch (error: Exception) {
                if (current == generation) {
                    // Keep the previous collection: a failed refresh is an error, not
                    // an empty library.
                    publish(ListState(items = list.items, reading = false, error = readError(error)))
                }
                return@launch
            }
            if (current != generation) return@launch
            publish(ListState(items = loaded, reading = false, error = null))
        }
    }

    private fun publish(state: ListState) {
        list = state
        listener?.invoke()
    }

    private fun readError(error: Exception): String =
        error.message ?: "Library load failed"
}
