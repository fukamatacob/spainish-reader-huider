package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.userdb.HistoryDisplay
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.awkay.spanishreader.integration.core.language.contract.LexicalDisposition
import net.awkay.spanishreader.integration.core.language.contract.LexicalIssueCode
import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupRequest

/**
 * The bounded experimental request queue.
 *
 * <p>Lifecycle contract (R04):
 *
 * * exactly one request is being analysed at a time;
 * * at most one further request waits — a newer request replaces the waiting one,
 *   so the queue can never grow without bound;
 * * currency is a request identity tied to the Reader session, not a counter
 *   shared with the legacy lookup;
 * * [invalidate] drops the waiting request and suppresses any late publication of
 *   the running one; the native call already running is never torn down;
 * * publication always happens on the reader dispatcher (Main in production).
 *
 * <p>The queue is deliberately free of Android types so the same state machine
 * the Reader uses can be exercised by managed tests with a controlled runtime.
 */
class AnchoredLookupQueue(
    private val analyze: suspend (
        LexicalLookupRequest,
        () -> Boolean,
    ) -> AnchoredLanguageCoreAdapter.Validated,
    private val scope: CoroutineScope,
    private val workDispatcher: CoroutineDispatcher,
    private val publishDispatcher: CoroutineDispatcher,
) {
    /** One explicit request, with its own identity and display binding. */
    data class Entry(
        val id: String,
        /** Reader session that owns the request; an older session never publishes. */
        val sessionToken: String,
        val displayVersion: Int,
        val request: LexicalLookupRequest,
        val publish: (ContextualTranslationSeam.View) -> Unit,
    )

    private val lock = Any()

    /** The single waiting slot. */
    private var pending: Entry? = null

    /** The request the reader still wants; null after invalidation. */
    @Volatile
    private var current: Entry? = null

    private var worker: Job? = null
    private val execution = Mutex()
    private val sequence = AtomicInteger()

    /** Set by [close]: no new request may be admitted and nothing is published. */
    @Volatile
    private var closed = false

    fun nextId(prefix: String = "anchored"): String = "$prefix-${sequence.incrementAndGet()}"

    /**
     * Submit one request. Must be called on the reader thread so the identity
     * switch is ordered against publication.
     */
    fun submit(entry: Entry) {
        synchronized(lock) {
            // A terminal queue never admits another request.
            if (closed) return
            current = entry
            pending = entry
            // A live worker will pick the slot up on its next loop iteration.
            if (worker == null) pump()
        }
    }

    /**
     * Drop the waiting request of [sessionToken] and suppress its running one.
     * Must be called on the reader thread.
     *
     * <p>A native call that already started is allowed to finish; its result is
     * simply not published. A request belonging to a different, newer session is
     * never dropped by a stale invalidation.
     */
    fun invalidate(sessionToken: String? = null) {
        synchronized(lock) {
            // A stale session must not touch a newer request, whether it is
            // running or waiting. The check is on the current identity alone, so
            // it holds even when there is no pending entry at all.
            val wanted = current
            if (sessionToken != null && wanted != null && wanted.sessionToken != sessionToken) {
                return
            }
            if (sessionToken != null && wanted == null) {
                // Nothing is current; a stale invalidation has nothing to drop.
                return
            }
            current = null
            pending = null
        }
    }

    /**
     * Terminal close: no further request is admitted, the waiting request is
     * dropped, and no result may be published afterwards. The provider owns this
     * queue for the process lifetime.
     */
    fun close() {
        synchronized(lock) {
            closed = true
            current = null
            pending = null
            worker?.cancel()
            worker = null
        }
    }

    /** True while [entry] is still the request the reader wants. */
    private fun isCurrent(entry: Entry): Boolean = current?.id == entry.id

    /**
     * Start the single worker if it is not running.
     *
     * <p>Must be called under [lock]: the worker clears itself under the same
     * lock before exiting, so a submit can never race a finishing worker and
     * leave a waiting request stranded.
     */
    private fun pump() {
        if (worker != null) return
        worker = scope.launch(workDispatcher) { runLoop() }
    }

    private suspend fun runLoop() {
        while (true) {
            val next = synchronized(lock) {
                val entry = pending
                pending = null
                if (entry == null) worker = null
                entry
            } ?: return
            if (!isCurrent(next)) continue
            val validated = try {
                execution.withLock {
                    // The predicate is consulted again inside the runtime, right
                    // before the native call, so a superseded waiting request
                    // never starts an inference.
                    analyze(next.request) { isCurrent(next) }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                publish(next, ContextualTranslationSeam.View(
                    state = "ERROR",
                    detail = error.message ?: "Experimental analysis failed",
                    requestId = next.id,
                    displayVersion = next.displayVersion,
                ))
                continue
            }
            publish(next, validated.toView(next.id, next.displayVersion))
        }
    }

    private suspend fun publish(entry: Entry, view: ContextualTranslationSeam.View) {
        withContext(publishDispatcher) {
            // Checked on the reader thread: a request submitted after this point
            // replaces the identity before any later publication can pass, and a
            // terminal close suppresses every remaining result.
            if (closed || !isCurrent(entry)) return@withContext
            entry.publish(view)
        }
    }

    private fun AnchoredLanguageCoreAdapter.Validated.toView(
        requestId: String,
        displayVersion: Int,
    ): ContextualTranslationSeam.View = when (this) {
        is AnchoredLanguageCoreAdapter.Validated.Rejected ->
            ContextualTranslationSeam.View(
                state = if (issue.code == LexicalIssueCode.RESOURCE_UNAVAILABLE) "UNAVAILABLE" else "ERROR",
                detail = issue.detail ?: issue.code.name,
                requestId = requestId,
                displayVersion = displayVersion,
            )
        is AnchoredLanguageCoreAdapter.Validated.Projection -> {
            val analysis = analysis
            when (val disposition = projection.disposition) {
                is LexicalDisposition.Error -> ContextualTranslationSeam.View(
                    state = if (disposition.issue.code == LexicalIssueCode.RESOURCE_UNAVAILABLE) {
                        "UNAVAILABLE"
                    } else {
                        "ERROR"
                    },
                    detail = disposition.issue.detail ?: disposition.issue.code.name,
                    requestId = requestId,
                    displayVersion = displayVersion,
                )
                is LexicalDisposition.Abstain -> ContextualTranslationSeam.View(
                    state = "ABSTAIN",
                    detail = disposition.issue.detail ?: disposition.issue.code.name,
                    requestId = requestId,
                    displayVersion = displayVersion,
                )
                LexicalDisposition.Selected, is LexicalDisposition.Ambiguous -> {
                    val presentation = AnchoredPresentationMapper.map(
                        projection, analysis.observation as? AnchoredRuntime.Observation.Ready)
                    when (presentation) {
                        is AnchoredPresentationMapper.Presentation.Representable ->
                            ContextualTranslationSeam.View(
                                state = "OK",
                                text = presentation.translation,
                                detectedForm = presentation.detectedForm,
                                multiword = presentation.multiword,
                                sourceStartUtf16 = presentation.sourceStartUtf16,
                                sourceEndUtf16 = presentation.sourceEndUtf16,
                                detail = buildString {
                                    append(presentation.engineLabel)
                                    append(" · baseline ")
                                    append(analysis.observation?.outcome?.baselineStatus ?: "unknown")
                                    if (presentation.spanExtended) append(" · span extended")
                                },
                                spanExtended = presentation.spanExtended,
                                requestId = requestId,
                                displayVersion = displayVersion,
                                history = HistoryDisplay.contextual(projection, slot = 0)?.let {
                                    ContextualTranslationSeam.Evidence(projection.request, it)
                                },
                            )
                        is AnchoredPresentationMapper.Presentation.Abstained ->
                            ContextualTranslationSeam.View("ABSTAIN", detail = presentation.reason,
                                requestId = requestId, displayVersion = displayVersion)
                        is AnchoredPresentationMapper.Presentation.Unavailable ->
                            ContextualTranslationSeam.View("UNAVAILABLE", detail = presentation.message,
                                requestId = requestId, displayVersion = displayVersion)
                        is AnchoredPresentationMapper.Presentation.Failed ->
                            ContextualTranslationSeam.View("ERROR", detail = presentation.message,
                                requestId = requestId, displayVersion = displayVersion)
                        is AnchoredPresentationMapper.Presentation.Unrepresentable ->
                            ContextualTranslationSeam.View("ERROR", detail = presentation.reason,
                                requestId = requestId, displayVersion = displayVersion)
                    }
                }
            }
        }
    }
}
