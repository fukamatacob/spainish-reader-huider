package net.awkay.spanishreader.integration

/**
 * Test-only seam for the one-shot startup resume.
 *
 * The startup decision is made from the first settled Library snapshot, which is
 * otherwise hard to observe deterministically. Production leaves [beforeInitialLibraryRead]
 * null, so the startup path is unchanged outside instrumentation.
 *
 * Tests can hold the first snapshot or the subsequent Reader load independently.
 */
class StartupResumeTestSeams {
    /** Runs inside the first Library read, before the snapshot is produced. */
    var beforeInitialLibraryRead: (suspend () -> Unit)? = null

    /**
     * Runs inside every Library read. Throwing here produces a real read failure, which
     * is what the error presentation needs a deterministic source for.
     *
     * Production leaves it null, so the read path is unchanged outside instrumentation.
     */
    var beforeEveryLibraryRead: (suspend () -> Unit)? = null

    var beforeStartupReaderLoad: (suspend () -> Unit)? = null

    fun reset() {
        beforeStartupReaderLoad = null
        beforeInitialLibraryRead = null
        beforeEveryLibraryRead = null
    }
}
