package net.awkay.spanishreader.integration

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import net.awkay.spanishreader.integration.core.userdb.VocabularyDetail
import net.awkay.spanishreader.integration.core.userdb.VocabularyEntry

/** Read side of the Vocabulary data, satisfied by [VocabularySource]. */
internal interface VocabularySource {
    suspend fun entries(): List<VocabularyEntry>
    suspend fun detail(lexicalUnitId: String): VocabularyDetail?
}

/**
 * Loads the Vocabulary list and card with request identity.
 *
 * Each request cancels the previous one, increments its own generation and checks
 * that generation before publishing success, error or the end of loading. Cancelling
 * a Job is not used as the only guard: a job that already passed the cancellation
 * point still finds a stale generation and publishes nothing.
 *
 * This is a plain class so the ordering can be tested deterministically with
 * controlled barriers, without Android and without timing assumptions.
 */
internal class VocabularyLoader(
    private val scope: CoroutineScope,
    private val source: VocabularySource,
) {
    data class ListState(
        val entries: List<VocabularyEntry>? = null,
        val reading: Boolean = false,
        val error: String? = null,
    )

    data class DetailState(
        val requestedUnitId: String? = null,
        val detail: VocabularyDetail? = null,
        val reading: Boolean = false,
        val error: String? = null,
    )

    var list: ListState = ListState()
        private set
    var detail: DetailState = DetailState()
        private set

    /** Invoked after every published change so the owner can mirror the state. */
    var listener: (() -> Unit)? = null

    private var listGeneration = 0
    private var detailGeneration = 0
    private var listJob: Job? = null
    private var detailJob: Job? = null

    fun refreshList() {
        listJob?.cancel()
        val generation = ++listGeneration
        publishList(ListState(entries = list.entries, reading = true, error = null))
        listJob = scope.launch {
            val loaded = try {
                source.entries()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generation == listGeneration) {
                    publishList(
                        ListState(
                            entries = list.entries,
                            reading = false,
                            error = readError(error),
                        ),
                    )
                }
                return@launch
            }
            if (generation != listGeneration) return@launch
            publishList(ListState(entries = loaded, reading = false, error = null))
        }
    }

    fun openDetail(lexicalUnitId: String) {
        detailJob?.cancel()
        val generation = ++detailGeneration
        publishDetail(DetailState(requestedUnitId = lexicalUnitId, reading = true))
        detailJob = scope.launch {
            val loaded = try {
                source.detail(lexicalUnitId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generation == detailGeneration) {
                    publishDetail(
                        DetailState(
                            requestedUnitId = lexicalUnitId,
                            reading = false,
                            error = readError(error),
                        ),
                    )
                }
                return@launch
            }
            if (generation != detailGeneration) return@launch
            // A result for another unit is never shown as this card's success.
            if (loaded != null && loaded.entry.lexicalUnitId != lexicalUnitId) {
                publishDetail(
                    DetailState(
                        requestedUnitId = lexicalUnitId,
                        reading = false,
                        error = "Read returned a different word",
                    ),
                )
                return@launch
            }
            publishDetail(
                DetailState(requestedUnitId = lexicalUnitId, detail = loaded, reading = false),
            )
        }
    }

    /**
     * Re-reads the open card from the authoritative source after a status write.
     *
     * This is the controlled re-read the detail state needs: the loader stays the
     * single source of the card, the stale request is invalidated by a new
     * generation, and the same unit remains the requested one. If the card is not
     * the requested one, nothing is read.
     */
    fun reloadDetail(lexicalUnitId: String) {
        if (detail.requestedUnitId != lexicalUnitId) return
        openDetail(lexicalUnitId)
    }

    /** Invalidates the active card request; a late result can no longer publish. */
    fun cancelDetail() {
        detailJob?.cancel()
        detailJob = null
        detailGeneration += 1
        publishDetail(DetailState())
    }

    private fun publishList(next: ListState) {
        list = next
        listener?.invoke()
    }

    private fun publishDetail(next: DetailState) {
        detail = next
        listener?.invoke()
    }

    private fun readError(error: Exception): String = "Read failed: ${error.message}"
}
