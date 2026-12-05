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

    fun reset() {
        beforeContextLoad = null
    }
}
