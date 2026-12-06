package net.awkay.spanishreader.integration

/**
 * Test-only seams for the import editor's three asynchronous boundaries.
 *
 * The import flow has to be proven at points that are otherwise timing-dependent:
 * a read that finishes late, a preview parse that finishes after a newer keystroke,
 * and a commit that is still in flight. Production leaves every hook null, and the
 * only code that sets them is instrumentation, which holds or fails one boundary and
 * then releases it. This is deliberately not a general injection framework and not
 * part of the import contract.
 *
 * A hook may suspend to hold the boundary, or throw to simulate a failure. Throwing
 * from [beforeWrite] is how a transient storage failure is produced without a broken
 * filesystem.
 */
internal class ImportTestSeams {
    /** Runs inside the IO read, before the file is decoded. */
    var beforeRead: (suspend () -> Unit)? = null

    /** Runs inside the IO prepare, before the draft is parsed. */
    var beforePrepare: (suspend () -> Unit)? = null

    /** Runs after a preview is computed, before its owner is checked for publication. */
    var beforePreviewPublish: (suspend () -> Unit)? = null

    /** Runs inside the IO commit, after admission and immediately before the write. */
    var beforeWrite: (suspend () -> Unit)? = null

    fun reset() {
        beforeRead = null
        beforePrepare = null
        beforePreviewPublish = null
        beforeWrite = null
    }
}
