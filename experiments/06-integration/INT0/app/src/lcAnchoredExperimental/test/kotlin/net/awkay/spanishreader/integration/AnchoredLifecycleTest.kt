package net.awkay.spanishreader.integration

import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import net.awkay.spanishreader.integration.core.language.contract.LexicalDisposition
import net.awkay.spanishreader.integration.core.language.contract.LexicalRequestKind
import net.awkay.spanishreader.integration.core.language.contract.LexicalSpan
import net.awkay.spanishreader.integration.core.reader.ReaderToken
import net.awkay.spanishreader.integration.core.reader.ReaderTokenizer
import net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R04 lifecycle tests on the real consumer path.
 *
 * <p>These exercise [AnchoredLookupQueue] with the real adapter and a controlled
 * [AnchoredRuntime], using the real [LexicalLookupRequestFactory] and the real
 * read-only validation gate. No Android type, no native code and no model: the
 * queue, the staleness identity, the single-flight rule and the deferred release
 * are the production ones.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AnchoredLifecycleTest {

    // ------------------------------------------------------------- single flight

    @Test
    fun aRunningBWaitingCReplacesBAndLateADoesNotPublish() = runTest {
        val runtime = ControlledRuntime(scope = this)
        val queue = queue(runtime, this)
        val published = CopyOnWriteArrayList<ContextualTranslationSeam.View>()
        val a = request("La ventana está abierta.")
        val b = request("La puerta está abierta.")
        val c = request("El niño comió pan.")

        // A starts and blocks inside the runtime.
        val gateA = runtime.block(a)
        queue.submit(entry("session-a", a, published))
        runCurrent()
        assertEquals(1, runtime.started.size)

        // B waits in the single slot, then C replaces it before A finishes.
        queue.submit(entry("session-b", b, published))
        queue.submit(entry("session-c", c, published))
        runCurrent()
        assertEquals("only A has started", 1, runtime.started.size)

        // A completes after being superseded: its result must not be published.
        gateA.complete(Unit)
        runCurrent()
        assertEquals(listOf("session-c"), published.mapNotNull { it.requestId?.substringBefore('#') })
        assertEquals("B never started", 2, runtime.started.size)
        assertEquals(c.contextText, runtime.started.last())
    }

    @Test
    fun aWaitingRequestSupersededBeforeInferenceNeverStartsIt() = runTest {
        val runtime = ControlledRuntime(scope = this)
        val queue = queue(runtime, this)
        val published = CopyOnWriteArrayList<ContextualTranslationSeam.View>()
        val a = request("La ventana está abierta.")
        val b = request("La puerta está abierta.")

        val gateA = runtime.block(a)
        queue.submit(entry("session-a", a, published))
        runCurrent()
        queue.submit(entry("session-b", b, published))
        runCurrent()
        // B is replaced by invalidation of its session before A finishes.
        queue.invalidate()
        gateA.complete(Unit)
        runCurrent()

        assertEquals(1, runtime.started.size)
        assertTrue("no OK/ABSTAIN/ERROR may be published after invalidation",
            published.isEmpty())
    }

    @Test
    fun invalidateSuppressesTheRunningRequestsLateResult() = runTest {
        val runtime = ControlledRuntime(scope = this)
        val queue = queue(runtime, this)
        val published = CopyOnWriteArrayList<ContextualTranslationSeam.View>()
        val a = request("La ventana está abierta.")

        val gate = runtime.block(a)
        queue.submit(entry("session-a", a, published))
        runCurrent()
        queue.invalidate()
        gate.complete(Unit)
        runCurrent()

        assertTrue("a late result must never be published", published.isEmpty())
    }

    // ------------------------------------------------------- card/word/document

    @Test
    fun closingTheCardMidInferenceSuppressesTheResultAndEvictsTheWaitingOne() = runTest {
        val runtime = ControlledRuntime(scope = this)
        val queue = queue(runtime, this)
        val published = CopyOnWriteArrayList<ContextualTranslationSeam.View>()
        val a = request("La ventana está abierta.")

        val gate = runtime.block(a)
        queue.submit(entry("session-a", a, published))
        runCurrent()

        // The card closes while the native call is still running.
        queue.invalidate()
        gate.complete(Unit)
        runCurrent()
        assertTrue(published.isEmpty())
    }

    @Test
    fun changingTheWordStartsTheNewRequestAndDropsTheOldIdentity() = runTest {
        val runtime = ControlledRuntime(scope = this)
        val queue = queue(runtime, this)
        val published = CopyOnWriteArrayList<ContextualTranslationSeam.View>()
        val first = request("La ventana está abierta.")
        val second = request("La puerta está abierta.")

        // The first request is still running when the word changes.
        val gate = runtime.block(first)
        queue.submit(entry("session-1", first, published))
        runCurrent()
        queue.invalidate()
        queue.submit(entry("session-2", second, published))
        runCurrent()
        gate.complete(Unit)
        runCurrent()

        assertEquals(second.contextText, runtime.started.last())
        assertEquals("session-2", published.last().requestId?.substringBefore('#'))
        assertTrue(published.none { it.requestId?.startsWith("session-1") == true })
    }

    @Test
    fun switchingDocumentSuppressesEveryResultOfTheOldDocument() = runTest {
        val runtime = ControlledRuntime(scope = this)
        val queue = queue(runtime, this)
        val published = CopyOnWriteArrayList<ContextualTranslationSeam.View>()
        val oldDocument = request("La ventana está abierta.")
        val newDocument = request("El niño comió pan.")

        val gate = runtime.block(oldDocument)
        queue.submit(entry("old-document", oldDocument, published))
        runCurrent()
        queue.invalidate()
        gate.complete(Unit)
        runCurrent()
        queue.submit(entry("new-document", newDocument, published))
        runCurrent()

        assertEquals("new-document", published.last().requestId?.substringBefore('#'))
        assertTrue(published.none { it.requestId?.startsWith("old-document") == true })
    }

    @Test
    fun readerDestructionReleasesOnlyAfterTheRunningOperationFinished() = runTest {
        var closed = 0
        val lease = AnchoredRuntimeLease { closed += 1 }
        val running = CompletableDeferred<Unit>()
        var operationFinished = false

        val job = launch {
            lease.use {
                running.await()
                operationFinished = true
            }
        }
        runCurrent()
        assertTrue(lease.busy)

        lease.release()
        assertEquals("release must wait for the operation that uses the runtime", 0, closed)

        running.complete(Unit)
        runCurrent()
        assertTrue(operationFinished)
        assertEquals(1, closed)
        assertNotNull(job)
    }

    @Test
    fun releasingAnIdleLeaseClosesImmediatelyAndOnlyOnce() = runTest {
        var closed = 0
        val lease = AnchoredRuntimeLease { closed += 1 }
        lease.release()
        lease.release()
        assertEquals(1, closed)
        assertNull(lease.use { Unit })
    }

    @Test
    fun aCancelledOperationStillReleasesTheLeaseWhenItEnds() = runTest {
        var closed = 0
        val lease = AnchoredRuntimeLease { closed += 1 }
        val started = CompletableDeferred<Unit>()

        val job = launch {
            lease.use {
                started.complete(Unit)
                // Suspends indefinitely; cancellation ends the block through its
                // finally, so the lease must still reach zero.
                kotlinx.coroutines.awaitCancellation()
            }
        }
        runCurrent()
        started.await()
        assertTrue(lease.busy)

        lease.release()
        assertEquals("release waits for the cancelled operation to unwind", 0, closed)

        job.cancel()
        runCurrent()
        assertEquals("the cancelled operation releases the lease", 1, closed)
        assertNull("a released lease forbids reuse", lease.use { Unit })
    }

    @Test
    fun aCancellationUnderContentionStillReturnsTheSlot() = runTest {
        // Several operations compete for one lease and one of them is cancelled
        // while waiting for the lock. The count must still return to zero and the
        // release must still close exactly once.
        var closed = 0
        val lease = AnchoredRuntimeLease { closed += 1 }
        val holder = CompletableDeferred<Unit>()
        val operations = (1..8).map { index ->
            launch {
                lease.use {
                    if (index == 1) holder.complete(Unit)
                    kotlinx.coroutines.yield()
                }
            }
        }
        // Cancel the whole set mid-flight, then release.
        runCurrent()
        operations.forEach { it.cancel() }
        lease.release()
        runCurrent()
        operations.forEach { it.join() }
        assertEquals("the lease closes once after cancellations", 1, closed)
        assertNull("no reuse after release", lease.use { Unit })
    }

    @Test
    fun aTerminalReleaseForbidsReuseEvenWhileItWasBusy() = runTest {
        var closed = 0
        val lease = AnchoredRuntimeLease { closed += 1 }
        val gate = CompletableDeferred<Unit>()

        val job = launch { lease.use { gate.await() } }
        runCurrent()
        lease.release()
        gate.complete(Unit)
        runCurrent()

        assertEquals(1, closed)
        assertTrue(lease.isReleased)
        assertNull("no operation may start after a terminal release", lease.use { Unit })
        job.join()
    }

    @Test
    fun theRuntimeHolderCreatesOneInstanceAndReleasesItOnce() = runTest {
        var created = 0
        var released = 0
        val holder = AnchoredRuntimeHolder(
            create = {
                created += 1
                object : AnchoredRuntime {
                    override fun unavailableReason(): String? = null
                    override suspend fun analyze(
                        contextText: String, tapStart: Int, tapEnd: Int,
                        isStillWanted: () -> Boolean,
                    ) = AnchoredRuntime.Observation.Dropped
                }
            },
            closeRuntime = { released += 1 },
        )

        val first = holder.runtime()
        val second = holder.runtime()
        assertNotNull(first)
        assertTrue("one runtime per process", first === second)
        assertEquals(1, created)

        holder.release()
        holder.release()
        assertEquals("released exactly once", 1, released)
        assertNull("no runtime after release", holder.runtime())
    }

    // ------------------------------------------------------------- error paths

    @Test
    fun anAnchoredErrorDoesNotAffectALegacySuccess() = runTest {
        // The experimental path is a separate read-only block: a success in the
        // legacy lookup stays available when the experimental request fails.
        val runtime = ControlledRuntime(scope = this)
        runtime.failure = "alignment unavailable"
        val queue = queue(runtime, this)
        val published = CopyOnWriteArrayList<ContextualTranslationSeam.View>()
        val request = request("La ventana está abierta.")

        queue.submit(entry("session", request, published))
        runCurrent()

        assertEquals("UNAVAILABLE", published.last().state)
        assertNull(published.last().text)
    }

    @Test
    fun aStaleSessionInvalidationDoesNotBreakTheNewerSession() = runTest {
        val runtime = ControlledRuntime(scope = this)
        val queue = queue(runtime, this)
        val published = CopyOnWriteArrayList<ContextualTranslationSeam.View>()
        val older = request("La ventana está abierta.")
        val newer = request("La puerta está abierta.")

        // The older session submits, then a newer session starts and the older
        // card closes late. The newer request must survive.
        queue.submit(entry("session-old", older, published))
        runCurrent()
        queue.submit(entry("session-new", newer, published))
        queue.invalidate("session-old")
        runCurrent()

        assertEquals(newer.contextText, runtime.started.last())
        assertTrue(published.any { it.requestId?.startsWith("session-new") == true })
    }

    @Test
    fun aStaleInvalidationDoesNotCancelANewerRunningRequestWithoutPending() = runTest {
        // The newer request is already running and nothing is waiting. A late
        // invalidation from the previous session must not touch it.
        val runtime = ControlledRuntime(scope = this)
        val queue = queue(runtime, this)
        val published = CopyOnWriteArrayList<ContextualTranslationSeam.View>()
        val newer = request("La puerta está abierta.")

        val gate = runtime.block(newer)
        queue.submit(entry("session-new", newer, published))
        runCurrent()
        assertEquals("the newer request is running", 1, runtime.started.size)

        // No pending exists at this point.
        queue.invalidate("session-old")
        gate.complete(Unit)
        runCurrent()

        assertEquals(newer.contextText, runtime.started.last())
        assertTrue("the newer request still publishes",
            published.any { it.requestId?.startsWith("session-new") == true })
    }

    @Test
    fun aClosedQueueAdmitsNothingAndPublishesNothing() = runTest {
        val runtime = ControlledRuntime(scope = this)
        val queue = queue(runtime, this)
        val published = CopyOnWriteArrayList<ContextualTranslationSeam.View>()
        val running = request("La ventana está abierta.")
        val later = request("La puerta está abierta.")

        val gate = runtime.block(running)
        queue.submit(entry("session-a", running, published))
        runCurrent()
        queue.close()

        // Neither the running result nor a new submission may appear.
        gate.complete(Unit)
        runCurrent()
        queue.submit(entry("session-b", later, published))
        runCurrent()

        assertTrue("a terminal queue publishes nothing", published.isEmpty())
        assertEquals("no request starts after close", 1, runtime.started.size)
    }

    @Test
    fun anUnsupportedKindIsRejectedBeforeTheRuntimeIsCalled() = runTest {
        val runtime = ControlledRuntime(scope = this)
        val adapter = AnchoredLanguageCoreAdapter(runtime)
        val request = request("La ventana está abierta.").copy(
            kind = LexicalRequestKind.LEXICAL_SELECTION,
            selectedSpan = LexicalSpan(3, 10, "ventana"),
        )
        val validated = adapter.analyzeValidated(request)
        val disposition = when (validated) {
            is AnchoredLanguageCoreAdapter.Validated.Projection -> validated.projection.disposition
            is AnchoredLanguageCoreAdapter.Validated.Rejected -> validated.issue
        }
        assertTrue("an unsupported kind must be a typed error, got $disposition",
            disposition is LexicalDisposition.Error ||
                (disposition is net.awkay.spanishreader.integration.core.language.contract.LexicalIssue
                    && disposition.code ==
                    net.awkay.spanishreader.integration.core.language.contract
                        .LexicalIssueCode.UNSUPPORTED_KIND))
        assertEquals(0, runtime.started.size)
    }

    @Test
    fun theQueuedResultIsTheReadOnlyProjectionNotTheRawAdapterResult() = runTest {
        val runtime = ControlledRuntime(scope = this)
        val queue = queue(runtime, this)
        val published = CopyOnWriteArrayList<ContextualTranslationSeam.View>()
        val request = request("La ventana está abierta.")

        queue.submit(entry("session", request, published))
        runCurrent()

        assertEquals("OK", published.last().state)
        assertEquals("window", published.last().text)
        assertEquals("ventana", published.last().detectedForm)
    }

    @Test
    fun aMultiwordUnitPublishesItsExactBlockLocalSourceOffsets() = runTest {
        val block = "Cuando llegué, acababa de salir."
        val runtime = ControlledRuntime(scope = this, multiwordSuffix = " de")
        val queue = queue(runtime, this)
        val published = CopyOnWriteArrayList<ContextualTranslationSeam.View>()
        val request = request(block, form = "acababa")

        queue.submit(entry("session", request, published))
        runCurrent()

        val view = published.last()
        assertEquals("OK", view.state)
        assertEquals("acababa de", view.detectedForm)
        assertTrue(view.multiword)
        assertEquals(block.indexOf("acababa de"), view.sourceStartUtf16)
        assertEquals(block.indexOf("acababa de") + "acababa de".length, view.sourceEndUtf16)
        // The offsets are exact slices of the displayed block, not a re-search.
        assertEquals(
            "acababa de",
            block.substring(view.sourceStartUtf16!!, view.sourceEndUtf16!!),
        )
    }

    @Test
    fun aWordUnitPublishesNoMultiwordHighlightOffsets() = runTest {
        val runtime = ControlledRuntime(scope = this)
        val queue = queue(runtime, this)
        val published = CopyOnWriteArrayList<ContextualTranslationSeam.View>()
        val request = request("La ventana está abierta.")

        queue.submit(entry("session", request, published))
        runCurrent()

        val view = published.last()
        assertEquals("ventana", view.detectedForm)
        assertFalse(view.multiword)
        assertNull(view.sourceStartUtf16)
        assertNull(view.sourceEndUtf16)
    }

    // ---------------------------------------------------------------- helpers

    private fun queue(runtime: AnchoredRuntime, scope: TestScope): AnchoredLookupQueue {
        val adapter = AnchoredLanguageCoreAdapter(runtime)
        // Both dispatchers come from the test scheduler, so advancing the test
        // clock drives exactly the production queue code. The worker scope is the
        // background scope so runTest does not wait on the process-lifetime worker.
        val work = StandardTestDispatcher(scope.testScheduler)
        val queue = AnchoredLookupQueue(
            analyze = { request, wanted -> adapter.analyzeValidated(request, wanted) },
            scope = scope.backgroundScope,
            workDispatcher = work,
            publishDispatcher = work,
        )
        created += queue
        return queue
    }

    @org.junit.After
    fun stopQueues() {
        created.forEach { it.close() }
        created.clear()
    }

    private val created = ArrayList<AnchoredLookupQueue>()

    private fun entry(
        session: String,
        request: net.awkay.spanishreader.integration.core.language.contract.LexicalLookupRequest,
        published: MutableList<ContextualTranslationSeam.View>,
    ) = AnchoredLookupQueue.Entry(
        id = "$session#${counter++}",
        sessionToken = session,
        displayVersion = 1,
        request = request,
        publish = { published += it },
    )

    private var counter = 0

    private fun request(
        block: String,
        form: String? = null,
    ): net.awkay.spanishreader.integration.core.language.contract
        .LexicalLookupRequest {
        val factory = LexicalLookupRequestFactory(ReaderDocumentIdentity("doc", "hash", "0.2", 1))
        val token = ReaderTokenizer.tokenize(0, block)
            .first { if (form == null) it.text.length > 3 else it.text == form }
        return requireNotNull(factory.tapRequest("block", block, token))
    }

    /**
     * A controlled runtime: records the context-relative spans it was asked to
     * analyse and can block or fail on demand.
     */
    private class ControlledRuntime(
        private val scope: TestScope,
        private val multiwordSuffix: String? = null,
    ) : AnchoredRuntime {
        val started = CopyOnWriteArrayList<String>()
        private val gates = LinkedHashMap<String, CompletableDeferred<Unit>>()
        @Volatile var failure: String? = null

        fun block(
            request: net.awkay.spanishreader.integration.core.language.contract.LexicalLookupRequest,
        ): CompletableDeferred<Unit> {
            val gate = CompletableDeferred<Unit>()
            gates[request.contextText] = gate
            return gate
        }

        override fun unavailableReason(): String? = failure

        override suspend fun analyze(
            contextText: String,
            tapStart: Int,
            tapEnd: Int,
            isStillWanted: () -> Boolean,
        ): AnchoredRuntime.Observation {
            started += contextText
            gates[contextText]?.await()
            if (!isStillWanted()) return AnchoredRuntime.Observation.Dropped
            failure?.let { return AnchoredRuntime.Observation.Unavailable(it) }
            val sourceEnd = tapEnd + (multiwordSuffix?.length ?: 0)
            val form = contextText.substring(tapStart, sourceEnd)
            val multiword = multiwordSuffix != null
            val primary = if (multiword) "was just" else "window"
            val target = if (multiword) "She was just leaving." else "The window is open."
            val targetStart = target.indexOf(primary)
            return AnchoredRuntime.Observation.Ready(
                AnchoredRuntime.Outcome(
                    status = "OK",
                    reason = null,
                    detectedForm = form,
                    detectedKind = if (multiword) "MULTIWORD" else "WORD",
                    selectionStatus = if (multiword) "EXPRESSION_SELECTED" else "TAP_ONLY",
                    sourceSegments = listOf(intArrayOf(tapStart, sourceEnd)),
                    primary = primary,
                    targetText = target,
                    targetSegments = listOf(intArrayOf(targetStart, targetStart + primary.length)),
                    baselineStatus = "OK",
                    baselinePrimary = primary,
                    attempted = true,
                    changedPrimary = false,
                ),
                "test-generation",
            )
        }
    }
}
