package net.awkay.spanishreader.integration

/**
 * Test-only ordering seams for the Vocabulary → Reader context route.
 *
 * Production never assigns a hook, so the route is unchanged outside instrumentation.
 * They let a test hold the asynchronous admission open and prove that Back or another
 * route cannot be overwritten by the late completion.
 */
internal class ReaderNavigationTestSeams {
    /** Called inside the admitted context-load coroutine, before the Reader reads. */
    var beforeContextLoad: (suspend () -> Unit)? = null

    /** Optional fixture binding for a UI test that needs a real admitted lookup. */
    var lookupBindingOverride: LexicalLookupBinding? = null

    /** Optional ordering seams for accepted status and progress/recency writes. */
    var statusGate: StatusGate = StatusGate.None
    var progressGate: ProgressWriteGate = ProgressWriteGate.None

    fun reset() {
        beforeContextLoad = null
        lookupBindingOverride = null
        statusGate = StatusGate.None
        progressGate = ProgressWriteGate.None
    }
}
