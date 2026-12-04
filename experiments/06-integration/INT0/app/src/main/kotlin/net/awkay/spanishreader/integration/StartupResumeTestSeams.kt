package net.awkay.spanishreader.integration

/**
 * Test-only seam for the one-shot startup resume.
 *
 * The startup decision is made from the first settled Library snapshot, which is
 * otherwise hard to observe deterministically. Production leaves [beforeInitialLibraryRead]
 * null, so the startup path is unchanged outside instrumentation.
 *
 * This is deliberately one hook, not an injection framework: a test can hold the very
 * first read, perform an explicit user action, and then release it to prove that the
 * late snapshot cannot override the user's choice.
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

    fun reset() {
        beforeInitialLibraryRead = null
        beforeEveryLibraryRead = null
    }
}
