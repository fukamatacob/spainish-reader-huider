package net.awkay.spanishreader.integration

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Tracks the operations that actually use an experimental runtime.
 *
 * <p>Release is deferred until the last operation that started has finished. A
 * cancelled coroutine does not decrement [inFlight] until its `finally` runs, and
 * a cancellation that happened before the operation started never increments it,
 * so a live native call can never be torn down underneath itself. [close] runs
 * at most once.
 *
 * <p>This is the real lease used by [EngineAnchoredRuntime]; it is free of
 * Android types so the deferral rule can be executed on a plain JVM.
 */
class AnchoredRuntimeLease(
    private val close: () -> Unit,
) {
    private val mutex = Mutex()
    private var inFlight = 0
    private var released = false
    private var closed = false

    /** Number of operations that started and have not finished yet. */
    val busy: Boolean
        get() = inFlight > 0

    /**
     * Run one operation under the lease.
     *
     * <p>The operation is refused if the lease has already been released: a
     * request must never restart a closed runtime.
     */
    suspend fun <T> use(block: suspend () -> T): T? {
        val admitted = mutex.withLock {
            if (released) false else { inFlight++; true }
        }
        if (!admitted) return null
        try {
            return block()
        } finally {
            val closeNow = mutex.withLock {
                inFlight--
                if (released && inFlight == 0 && !closed) {
                    closed = true
                    true
                } else {
                    false
                }
            }
            if (closeNow) close()
        }
    }

    /**
     * Release once the operations that actually started have finished.
     *
     * <p>Safe to call repeatedly and while an operation is running.
     */
    suspend fun release() {
        val closeNow = mutex.withLock {
            released = true
            if (inFlight == 0 && !closed) {
                closed = true
                true
            } else {
                false
            }
        }
        if (closeNow) close()
    }
}
