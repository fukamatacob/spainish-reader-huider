package net.awkay.spanishreader.integration

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Tracks every operation that actually uses an experimental runtime.
 *
 * <p>An operation is admitted only while the lease is open. [release] is terminal:
 * it admits nothing afterwards, and the runtime is closed exactly once, after the
 * last admitted operation (including its load phase) has finished. A cancelled
 * operation still decrements in its `finally`, so cancellation cannot leak the
 * count; a cancellation before admission never increments it.
 *
 * <p>Android delivers no reliable termination callback, so the lease — not
 * `Application.onTerminate` — is the release trigger.
 */
class AnchoredRuntimeLease(
    private val close: () -> Unit,
) {
    private val mutex = Mutex()
    private var inFlight = 0
    private var released = false
    private var closed = false

    /** True while at least one admitted operation has not finished. */
    val busy: Boolean
        get() = inFlight > 0

    /** True once [release] has run; the runtime can no longer be used. */
    val isReleased: Boolean
        get() = released

    /**
     * Run one operation under the lease.
     *
     * <p>Returns null when the lease is already released: a terminal release
     * forbids reuse rather than restarting a closed runtime.
     */
    suspend fun <T> use(block: suspend () -> T): T? {
        val admitted = mutex.withLock {
            if (released) false else { inFlight++; true }
        }
        if (!admitted) return null
        try {
            return block()
        } finally {
            // The decrement must survive cancellation. A cancelled coroutine
            // resumes its finally inside a cancelled context, where a suspending
            // mutex acquisition would throw immediately and leak the count; the
            // non-cancellable section guarantees the slot is returned.
            val closeNow = kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                mutex.withLock {
                    inFlight--
                    if (released && inFlight == 0 && !closed) {
                        closed = true
                        true
                    } else {
                        false
                    }
                }
            }
            if (closeNow) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { close() }
            }
        }
    }

    /**
     * Terminally release the runtime once every admitted operation finished.
     *
     * <p>Idempotent and safe while an operation is running.
     */
    suspend fun release() {
        val closeNow = kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
            mutex.withLock {
                released = true
                if (inFlight == 0 && !closed) {
                    closed = true
                    true
                } else {
                    false
                }
            }
        }
        if (closeNow) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { close() }
        }
    }
}

/**
 * The single owner of the resident experimental runtime for this process.
 *
 * <p>It creates the runtime at most once, hands out that same instance to every
 * request, and releases it exactly once. Closing a card never releases it: only
 * [release], called by the process-level owner, does. The dependencies are
 * injected so the ownership rule can be verified without Android.
 */
class AnchoredRuntimeHolder(
    private val create: () -> AnchoredRuntime,
    private val closeRuntime: suspend (AnchoredRuntime) -> Unit = { it.release() },
) {
    private val lock = Any()
    private var runtime: AnchoredRuntime? = null
    @Volatile
    private var released = false

    /** The one runtime, created lazily on first use; null after release. */
    fun runtime(): AnchoredRuntime? {
        synchronized(lock) {
            if (released) return null
            runtime?.let { return it }
            return create().also { runtime = it }
        }
    }

    /** Terminal release; safe to call repeatedly. */
    suspend fun release() {
        val target = synchronized(lock) {
            released = true
            runtime.also { runtime = null }
        }
        if (target != null) closeRuntime(target)
    }

    val isReleased: Boolean
        get() = released
}

/**
 * One process-wide owner of the experimental runtime.
 *
 * <p>The provider asks this object for the runtime instead of constructing one per
 * card, so a process has exactly one resident engine. Nothing here relies on
 * `Application.onTerminate`, which Android does not guarantee.
 */
object AnchoredProcessRuntime {
    private val lock = Any()
    private var holder: AnchoredRuntimeHolder? = null

    fun holder(create: () -> AnchoredRuntime): AnchoredRuntimeHolder {
        synchronized(lock) {
            holder?.let { return it }
            return AnchoredRuntimeHolder(create).also { holder = it }
        }
    }

    /** The runtime for one request, or null once the process released it. */
    fun runtime(create: () -> AnchoredRuntime): AnchoredRuntime? = holder(create).runtime()

    /** Terminal release; used by the owner's teardown, not by card dismissal. */
    suspend fun release() {
        val current = synchronized(lock) { holder }
        current?.release()
    }

    /**
     * Test-only: install a controlled runtime as the process owner's instance.
     * Production never calls this; it exists so failure and blocking paths can be
     * exercised through the real provider rather than a reconstruction.
     */
    fun installForTest(runtime: AnchoredRuntime) {
        synchronized(lock) {
            holder = AnchoredRuntimeHolder(create = { runtime })
        }
    }

    /** Test-only reset so a managed test starts from a clean process state. */
    fun resetForTest() {
        synchronized(lock) { holder = null }
    }
}
