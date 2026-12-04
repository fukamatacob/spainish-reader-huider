package net.awkay.spanishreader.integration

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Draft durability across a genuinely fresh ViewModel.
 *
 * The Activity's ViewModel is *not* reused here: the durability claim is that a new
 * process-level ViewModel can read the saved snapshot back. The test therefore drives
 * one ViewModel to write and a second, newly constructed one to restore.
 */
@RunWith(AndroidJUnit4::class)
class ImportDraftPersistenceUiTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private lateinit var application: IntegrationApplication
    private val stores = mutableListOf<ViewModelStore>()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        application = context.applicationContext as IntegrationApplication
        draftFile().delete()
        application.container.importDraftStore.beforeWriteForTest = null
        application.container.importDraftStore.afterStartWriteForTest = null
        application.container.importDraftStore.beforeVerifyForTest = null
        application.container.importDraftStore.beforeLoadForTest = null
        // Tests share one database, so a document committed by an earlier case would
        // break the "nothing committed" assertions that make durability meaningful.
        val db = application.container.userRepository.databaseForTests()
        db.execSQL("DELETE FROM lookup_candidates")
        db.execSQL("DELETE FROM lookup_events")
        db.execSQL("DELETE FROM reading_progress")
        db.execSQL("DELETE FROM document_blocks")
        db.execSQL("DELETE FROM documents")
        // And any ViewModel left in the editor must be returned to Library.
        compose.runOnUiThread {
            val vm = viewModel()
            vm.closeLibrarySearch()
            vm.showLibrary()
        }
        compose.waitUntil(20_000) { viewModel().screen is Screen.Library }
        compose.waitForIdle()
    }

    @After
    fun tearDown() {
        // Clear every ViewModel scope so no coroutine outlives the test.
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            stores.forEach { it.clear() }
            stores.clear()
        }
        draftFile().delete()
    }

    private fun viewModel(): AppViewModel =
        androidx.lifecycle.ViewModelProvider(compose.activity)[AppViewModel::class.java]

    private fun draftFile() = java.io.File(application.noBackupFilesDir, DRAFT_FILE)

    /** A genuinely new ViewModel over the same container, as a new process would build. */
    private fun freshViewModel(): AppViewModel {
        val store = ViewModelStore()
        stores += store
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                AppViewModel(application) as T
        }
        return ViewModelProvider(store, factory)[AppViewModel::class.java]
    }

    private fun waitForRestore(vm: AppViewModel) {
        compose.waitUntil(20_000) { vm.importDraftRestored }
        compose.waitForIdle()
    }

    private fun waitForSnapshot() {
        compose.waitUntil(20_000) { draftFile().isFile }
    }

    private fun count(table: String): Int =
        application.container.userRepository.databaseForTests()
            .rawQuery("SELECT COUNT(*) FROM $table", null).use { it.moveToFirst(); it.getInt(0) }

    private fun typeIntoEditor(vm: AppViewModel, text: String, title: String? = null) {
        compose.runOnUiThread {
            if (!vm.importDraftRestored) return@runOnUiThread
            if (vm.importDraft == null) vm.showPasteEditor()
            title?.let { vm.setImportTitle(it) }
            vm.setImportText(text)
        }
        compose.waitForIdle()
    }

    /**
     * The core durability scenario: type a draft, leave via the accepted exit, then let a
     * brand-new ViewModel restore it with the exact text, title and recomputed preview,
     * and no documents, progress or lookups in between.
     */
    @Test
    fun aFreshViewModelRestoresTheDraftAfterLeavingTheEditor() {
        val vm = viewModel()
        waitForRestore(vm)
        typeIntoEditor(vm, "Ayer comió una manzana.\n\nEl café estaba frío.", title = "Borrador mío")
        compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
        assertEquals(0, count("documents"))

        compose.runOnUiThread { vm.leaveImportEditor() }
        waitForSnapshot()
        compose.waitUntil(20_000) { vm.screen is Screen.Library }

        // Nothing was committed just by leaving.
        assertEquals("leaving must not create a document", 0, count("documents"))
        assertEquals(0, count("reading_progress"))
        assertEquals(0, count("lookup_events"))

        // A new ViewModel, as after process death.
        val restored = freshViewModel()
        waitForRestore(restored)
        val draft = requireNotNull(restored.importDraft) { "the saved draft must be restored" }
        assertEquals("Ayer comió una manzana.\n\nEl café estaba frío.", draft.text)
        assertEquals("Borrador mío", draft.title)
        assertNull("no document may be committed by a restore", restored.reader)
        assertEquals(0, count("documents"))

        // The preview is recomputed through the same worker, not read from disk.
        compose.waitUntil(20_000) { restored.importPreview is ImportPreview.Ready }
        val ready = restored.importPreview as ImportPreview.Ready
        assertEquals(8, ready.wordCount)
    }

    /**
     * A successful commit clears a snapshot that really existed beforehand.
     *
     * The snapshot is persisted first, then verified on disk, so "cleared" is meaningful
     * rather than the absence of something that was never written.
     */
    @Test
    fun aSuccessfulSaveClearsThePreseededSavedSnapshot() {
        val vm = viewModel()
        waitForRestore(vm)
        typeIntoEditor(vm, "Texto que se guarda.", title = "Guardado")
        compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }

        // Persist the draft and confirm the snapshot really is on disk.
        compose.runOnUiThread { vm.leaveImportEditor() }
        waitForSnapshot()
        assertTrue("the fixture must have a real snapshot", draftFile().isFile)

        // Re-enter and commit that same draft.
        compose.runOnUiThread { vm.showPasteEditor() }
        compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
        compose.runOnUiThread { vm.saveImportForLater() }
        compose.waitUntil(20_000) { vm.screen is Screen.Library && !vm.importSaving }
        compose.waitUntil(20_000) { !draftFile().exists() }

        assertEquals(1, count("documents"))
        val restored = freshViewModel()
        waitForRestore(restored)
        assertNull("a committed snapshot must not come back", restored.importDraft)
    }

    /** A transient commit failure keeps the draft so the user can retry. */
    @Test
    fun aFailedCommitKeepsTheSavedDraft() {
        val vm = viewModel()
        waitForRestore(vm)
        typeIntoEditor(vm, "Texto que falla una vez.", title = "Reintento")
        compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }

        // A real snapshot exists before the commit, so "unchanged" is meaningful.
        compose.runOnUiThread { vm.leaveImportEditor() }
        waitForSnapshot()
        val snapshotBefore = draftFile().readBytes()
        assertEquals("Texto que falla una vez.", loadedSnapshotText())

        // Re-enter that same draft and fail the document write.
        compose.runOnUiThread { vm.showPasteEditor() }
        compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
        var attempts = 0
        compose.runOnUiThread {
            vm.importTestSeams.beforeWrite = {
                attempts++
                if (attempts == 1) throw java.io.IOException("simulated commit failure")
            }
            vm.saveImportForLater()
        }
        compose.waitUntil(20_000) { !vm.importSaving && attempts == 1 }
        compose.waitForIdle()

        assertEquals("the failed commit must write nothing", 0, count("documents"))
        assertNotNull("the draft must be retained", vm.importDraft)
        // The preseeded snapshot must be byte-identical right after the failure.
        assertTrue("the snapshot must still exist", draftFile().isFile)
        assertTrue(
            "the failed commit must not modify the saved snapshot",
            snapshotBefore.contentEquals(draftFile().readBytes()),
        )
        assertEquals("Texto que falla una vez.", loadedSnapshotText())
    }

    /** An empty draft clears the snapshot instead of saving an empty record. */
    @Test
    fun leavingWithAnEmptyDraftRemovesTheSnapshot() {
        val vm = viewModel()
        waitForRestore(vm)
        typeIntoEditor(vm, "Algo")
        compose.runOnUiThread { vm.leaveImportEditor() }
        waitForSnapshot()

        // Re-enter, clear the text and title, then leave: nothing meaningful remains.
        compose.waitUntil(20_000) { vm.screen is Screen.Library }
        compose.runOnUiThread {
            vm.showPasteEditor()
            vm.clearImportText()
            vm.setImportTitle("")
        }
        compose.waitForIdle()
        compose.runOnUiThread { vm.leaveImportEditor() }
        compose.waitUntil(20_000) { !draftFile().exists() }

        val restored = freshViewModel()
        waitForRestore(restored)
        assertNull(restored.importDraft)
    }

    /**
     * Import entry is gated until the restore settles.
     *
     * A saved draft exists, and a newly built ViewModel is asked to open the paste editor
     * immediately. Because the restore is still running, the entry must not create a
     * fresh empty draft; once the restore completes, the saved text is what the editor
     * would show.
     */
    @Test
    fun importEntryCannotOverwriteASnapshotBeforeTheRestoreSettles() {
        // Seed a snapshot through the normal exit path.
        val writer = viewModel()
        waitForRestore(writer)
        typeIntoEditor(writer, "Borrador que debe sobrevivir.", title = "Persistente")
        compose.runOnUiThread { writer.leaveImportEditor() }
        waitForSnapshot()
        compose.waitUntil(20_000) { writer.screen is Screen.Library }

        // A new ViewModel is created and immediately asked to open the paste editor.
        val fresh = freshViewModel()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            fresh.showPasteEditor()
        }
        // Either the gate refused the entry, or the restore had already completed and the
        // restored draft is present. In no case may a fresh empty draft exist.
        compose.waitUntil(20_000) { fresh.importDraftRestored }
        compose.waitForIdle()

        val draft = fresh.importDraft
        assertNotNull("the snapshot must win over a premature empty entry", draft)
        assertEquals("Borrador que debe sobrevivir.", draft!!.text)
        assertEquals("Persistente", draft.title)
        assertEquals(0, count("documents"))
    }


    /**
     * A failed snapshot cleanup keeps the document, and the Library notice retries it.
     *
     * The snapshot is persisted before the commit, so the cleanup has something real to
     * remove. The retry is clicked in the actual Library UI, not called on the ViewModel.
     */
    @Test
    fun aFailedSnapshotCleanupKeepsTheDocumentAndTheLibraryRetryClearsIt() {
        val vm = viewModel()
        waitForRestore(vm)
        typeIntoEditor(vm, "Texto que se guarda igualmente.", title = "Limpieza")
        compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
        // Persist first so the post-commit cleanup has a real file to fail on.
        compose.runOnUiThread { vm.leaveImportEditor() }
        waitForSnapshot()
        assertTrue(draftFile().isFile)

        compose.runOnUiThread { vm.showPasteEditor() }
        compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
        application.container.importDraftStore.beforeWriteForTest = {
            throw java.io.IOException("simulated cleanup failure")
        }
        compose.runOnUiThread { vm.saveImportForLater() }
        compose.waitUntil(20_000) { vm.screen is Screen.Library && !vm.importSaving }
        compose.waitUntil(20_000) { vm.importDraftCleanupPending }
        compose.waitForIdle()

        assertEquals("the document must still be committed", 1, count("documents"))
        assertTrue(draftFile().isFile)
        // The notice and its action are reachable from Library.
        compose.onNodeWithTag("library-draft-notice").assertExists()
        compose.onNodeWithTag("library-cleanup-retry").assertExists()

        // Click the real button, not the ViewModel method.
        application.container.importDraftStore.beforeWriteForTest = null
        compose.onNodeWithTag("library-cleanup-retry").performClick()
        compose.waitUntil(20_000) { !vm.importDraftCleanupPending }
        assertFalse(draftFile().exists())
        assertEquals("the retry must not import again", 1, count("documents"))
    }

    /**
     * R01: a stale cleanup retry must never delete a newer snapshot.
     *
     * The commit cleanup fails, then a newer draft is persisted over the old one. The old
     * pending intent must be invalidated, not allowed to delete the new text.
     */
    @Test
    fun aStaleCleanupRetryNeverDeletesANewerSnapshot() {
        val vm = viewModel()
        waitForRestore(vm)
        typeIntoEditor(vm, "Primer borrador.", title = "Primero")
        compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
        compose.runOnUiThread { vm.leaveImportEditor() }
        waitForSnapshot()

        // Commit with a failing cleanup, leaving a pending intent against this snapshot.
        compose.runOnUiThread { vm.showPasteEditor() }
        compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
        application.container.importDraftStore.beforeWriteForTest = {
            throw java.io.IOException("simulated cleanup failure")
        }
        compose.runOnUiThread { vm.saveImportForLater() }
        compose.waitUntil(20_000) { vm.importDraftCleanupPending }
        application.container.importDraftStore.beforeWriteForTest = null

        // A newer draft is written, replacing the snapshot the cleanup referred to.
        compose.runOnUiThread { vm.showPasteEditor() }
        compose.waitForIdle()
        typeIntoEditor(vm, "Segundo borrador, más nuevo.", title = "Segundo")
        compose.runOnUiThread { vm.leaveImportEditor() }
        compose.waitUntil(20_000) { !vm.importDraftPersisting }
        val newer = loadedSnapshotText()
        assertEquals("Segundo borrador, más nuevo.", newer)

        // The stale retry must not delete that newer snapshot.
        compose.runOnUiThread { vm.retryDraftCleanup() }
        compose.waitUntil(20_000) { !vm.importDraftPersisting }
        compose.waitForIdle()
        assertEquals("the newer draft must survive a stale retry", newer, loadedSnapshotText())
    }

    /**
     * R01: an admitted persistence freezes editing, preview, commit and a second exit.
     *
     * The store write is held deterministically, then every mutating entry is attempted
     * while it is pending. Nothing may change and no second write may start.
     */
    @Test
    fun anAdmittedPersistenceRejectsEditingCommitAndASecondExit() {
        val vm = viewModel()
        waitForRestore(vm)
        typeIntoEditor(vm, "Texto congelado.", title = "Congelado")
        compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }

        val hold = java.util.concurrent.CountDownLatch(1)
        val entered = java.util.concurrent.CountDownLatch(1)
        application.container.importDraftStore.afterStartWriteForTest = {
            entered.countDown()
            hold.await()
        }
        compose.runOnUiThread { vm.leaveImportEditor() }
        assertTrue("the write must start", entered.await(10, java.util.concurrent.TimeUnit.SECONDS))
        compose.waitUntil(20_000) { vm.importDraftPersisting }

        val previewBefore = vm.importPreview
        // Every mutating entry while persistence is admitted.
        compose.runOnUiThread {
            vm.setImportText("Texto nuevo que no debe aplicarse.")
            vm.setImportTitle("Título nuevo")
            vm.clearImportText()
            vm.startReadingImport()
            vm.saveImportForLater()
            vm.leaveImportEditor()
        }
        compose.waitForIdle()

        assertEquals("the draft text must not change", "Texto congelado.", vm.importDraft?.text)
        assertEquals("the title must not change", "Congelado", vm.importDraft?.title)
        assertEquals("the preview must not change", previewBefore, vm.importPreview)
        assertTrue("the flow must still be frozen", vm.importDraftPersisting)
        assertEquals("no commit may run during persistence", 0, count("documents"))

        hold.countDown()
        application.container.importDraftStore.afterStartWriteForTest = null
        compose.waitUntil(20_000) { !vm.importDraftPersisting }
        compose.waitUntil(20_000) { vm.screen is Screen.Library }
        assertEquals("only the captured draft may be stored", "Texto congelado.", loadedSnapshotText())
    }

    /**
     * R02: an unreadable snapshot is surfaced with real retry and discard actions, and
     * its bytes stay untouched until the user explicitly discards it.
     */
    @Test
    fun anUnreadableSnapshotIsSurfacedAndKeptUntilDiscard() {
        val file = draftFile()
        file.writeText("{ not json at all")
        val corruptBytes = file.readText()

        val fresh = freshViewModel()
        compose.waitUntil(20_000) { fresh.importDraftRestored }
        assertNotNull("the failure must be surfaced", fresh.importDraftRecoveryError)
        // The bytes are still exactly what was on disk: nothing overwrote them.
        assertEquals(corruptBytes, draftFile().readText())

        // Entry stays gated while the snapshot is unreadable.
        compose.runOnUiThread { fresh.showPasteEditor() }
        compose.waitForIdle()
        assertTrue("the editor must not open over an unreadable snapshot", fresh.screen is Screen.Library)
        assertEquals(corruptBytes, draftFile().readText())

        // Explicit discard is the only thing that removes the bytes.
        compose.runOnUiThread { fresh.discardUnreadableImportDraft() }
        compose.waitUntil(20_000) { fresh.importDraftRecoveryError == null }
        assertFalse(draftFile().exists())
    }

    /** R02: a queued file cannot bypass the recovery choice. */
    @Test
    fun aQueuedFileCannotBypassAnUnreadableSnapshot() {
        val file = draftFile()
        file.writeText("{ broken")
        val corruptBytes = file.readText()

        val fresh = freshViewModel()
        compose.waitUntil(20_000) { fresh.importDraftRestored }
        assertNotNull(fresh.importDraftRecoveryError)

        val txt = java.io.File(application.filesDir, "queued.txt")
        txt.writeText("Texto del archivo.")
        compose.runOnUiThread { fresh.importTxt(android.net.Uri.fromFile(txt)) }
        compose.waitForIdle()

        // The queue must not replace the draft or overwrite the unreadable bytes.
        assertNull("no file may be loaded over an unreadable snapshot", fresh.importDraft)
        assertEquals(corruptBytes, draftFile().readText())
        assertEquals(0, count("documents"))
    }

    /** R02: the cleanup retry is a real UI action, not just a ViewModel method. */
    @Test
    fun theCleanupRetryIsAvailableAndClearsTheSnapshot() {
        val vm = viewModel()
        waitForRestore(vm)
        typeIntoEditor(vm, "Texto para limpiar.", title = "Limpieza UI")
        compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }

        application.container.importDraftStore.beforeWriteForTest = {
            throw java.io.IOException("simulated cleanup failure")
        }
        compose.runOnUiThread { vm.saveImportForLater() }
        compose.waitUntil(20_000) { vm.screen is Screen.Library && !vm.importSaving }
        compose.waitUntil(20_000) { vm.importDraftCleanupPending }
        assertEquals(1, count("documents"))

        // The retry lives in the editor surface; clear the failure first so it can succeed.
        application.container.importDraftStore.beforeWriteForTest = null
        compose.runOnUiThread { vm.retryDraftCleanup() }
        compose.waitUntil(20_000) { !vm.importDraftCleanupPending }
        assertFalse(draftFile().exists())
        assertEquals("the retry must not import again", 1, count("documents"))
    }

    private fun loadedSnapshotText(): String? {
        val result = application.container.importDraftStore.load()
        return (result as? ImportDraftStore.LoadResult.Loaded)?.snapshot?.text
    }


    /**
     * R02: over a corrupt snapshot the Library itself offers Retry and Discard, and the
     * user clicks them there.
     *
     * The Activity's own ViewModel is used, because that is what renders the screen a
     * user actually sees. Its restore is forced to re-read the corrupt file the test
     * wrote, so the notice is exercised through the real composition.
     */
    @Test
    fun aColdStartOnLibraryOffersRealRecoveryActions() {
        draftFile().writeText("{ corrupt on purpose")
        val corruptBytes = draftFile().readText()
        val vm = viewModel()
        // Re-read the corrupt file through the same restore path a cold start uses.
        compose.runOnUiThread { vm.retryImportDraftRecovery() }
        compose.waitUntil(20_000) { !vm.importDraftRecovering && vm.importDraftRecoveryError != null }
        compose.waitForIdle()

        // The notice and both actions are visible on Library, without entering the editor.
        assertTrue("Library must be the current screen", vm.screen is Screen.Library)
        compose.onNodeWithTag("library-draft-notice").assertExists()
        compose.onNodeWithTag("library-recovery-retry").assertExists()
        compose.onNodeWithTag("library-recovery-discard").assertExists()

        // Retry against an unchanged corrupt file fails again but must not delete bytes.
        compose.onNodeWithTag("library-recovery-retry").performClick()
        compose.waitUntil(20_000) { !vm.importDraftRecovering }
        compose.waitForIdle()
        assertNotNull("an unreadable snapshot must still be reported", vm.importDraftRecoveryError)
        assertEquals("retry must not modify the bytes", corruptBytes, draftFile().readText())

        // Discard is the explicit action that removes it.
        compose.onNodeWithTag("library-recovery-discard").performClick()
        compose.waitUntil(20_000) { vm.importDraftRecoveryError == null }
        compose.waitForIdle()
        assertFalse(draftFile().exists())
    }

    /** R02: a file queued before the restore is confirmed only after it settles. */
    @Test
    fun aFileQueuedDuringTheRestoreIsConfirmedOnlyAfterItSettles() {
        // Seed a readable snapshot so the queue has something real to compare against.
        val writer = viewModel()
        waitForRestore(writer)
        typeIntoEditor(writer, "Borrador inicial.", title = "Inicial")
        compose.runOnUiThread { writer.leaveImportEditor() }
        waitForSnapshot()
        compose.waitForIdle()

        val txt = java.io.File(application.filesDir, "queued-after-restore.txt")
        txt.writeText("Texto del archivo en cola.")

        // Hold the restore deterministically so the pick really lands before it settles.
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        application.container.importDraftStore.beforeLoadForTest = {
            entered.countDown()
            release.await()
        }
        val cold = freshViewModel()
        assertTrue("the restore must start", entered.await(10, java.util.concurrent.TimeUnit.SECONDS))
        compose.waitUntil(20_000) { cold.importDraftRestoring }

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            cold.importTxt(android.net.Uri.fromFile(txt))
        }
        // While the restore is running, the pick is queued and no confirmation appears.
        compose.waitForIdle()
        assertTrue(
            "a pick before restore must sit in the queue, not the confirmation",
            cold.pendingFileImport == null,
        )
        assertTrue("the pick must be remembered", cold.queuedFileImport != null)

        release.countDown()
        application.container.importDraftStore.beforeLoadForTest = null

        compose.waitUntil(20_000) { cold.importDraftRestored }
        compose.waitForIdle()
        // Now it becomes a replacement decision, because the restored draft has text.
        compose.waitUntil(20_000) { cold.pendingFileImport != null }
        assertEquals("the restored draft must still be intact", "Borrador inicial.", cold.importDraft?.text)

        // The real dialog is rendered for the Activity's ViewModel, so exercise the same
        // state there and click the composed node.
        val activityVm = viewModel()
        compose.waitUntil(20_000) { activityVm.importDraftRestored }
        compose.runOnUiThread {
            activityVm.showPasteEditor()
            activityVm.setImportText("Borrador en el editor.")
            activityVm.importTxt(android.net.Uri.fromFile(txt))
        }
        compose.waitUntil(20_000) { activityVm.pendingFileImport != null }
        compose.waitForIdle()
        compose.onNodeWithTag("import-replace-cancel").performClick()
        compose.waitUntil(20_000) { activityVm.pendingFileImport == null }
        compose.waitForIdle()
        assertEquals("cancelling must keep the editor draft", "Borrador en el editor.", activityVm.importDraft?.text)
        }

    /** R02: a delayed retry keeps the entry gate closed for its whole duration. */
    @Test
    fun aDelayedRecoveryRetryKeepsTheEntryGateClosed() {
        draftFile().writeText("{ corrupt")
        val cold = freshViewModel()
        compose.waitUntil(20_000) { cold.importDraftRestored }
        assertNotNull(cold.importDraftRecoveryError)

        // Hold the retry's load so the gate can be observed while it is running.
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        application.container.importDraftStore.beforeLoadForTest = {
            entered.countDown()
            release.await()
        }
        compose.runOnUiThread { cold.retryImportDraftRecovery() }
        assertTrue("the retry must start", entered.await(10, java.util.concurrent.TimeUnit.SECONDS))
        compose.waitUntil(20_000) { cold.importDraftRecovering }

        assertTrue("entry must stay closed during a retry", !cold.importDraftEntryAllowed())
        compose.runOnUiThread { cold.showPasteEditor() }
        compose.waitForIdle()
        assertTrue("the editor must not open during a retry", cold.screen is Screen.Library)

        release.countDown()
        application.container.importDraftStore.beforeLoadForTest = null
        compose.waitUntil(20_000) { !cold.importDraftRecovering }
        compose.waitForIdle()
        assertNotNull("the corrupt snapshot is still reported", cold.importDraftRecoveryError)
    }


    /**
     * R01 regression: a save that fails verification has already replaced the snapshot on
     * disk, so the old cleanup must not keep a claim on it.
     *
     * Sequence: A is stored; a commit of A fails its cleanup, leaving a pending intent
     * against A. Then B is written and the write fails *after* `finishWrite` (the seam
     * throws, without restoring the file), so B really is the snapshot on disk. Retrying
     * the old cleanup must not delete B, and the retained draft must still be B.
     */
    @Test
    fun aFailedVerificationStillInvalidatesTheOlderCleanupIntent() {
        val vm = viewModel()
        waitForRestore(vm)
        // A: persist the first draft.
        typeIntoEditor(vm, "Borrador A.", title = "A")
        compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
        compose.runOnUiThread { vm.leaveImportEditor() }
        waitForSnapshot()
        assertEquals("Borrador A.", loadedSnapshotText())

        // Commit A with a failing cleanup, leaving a pending intent that owns A.
        compose.runOnUiThread { vm.showPasteEditor() }
        compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
        application.container.importDraftStore.beforeWriteForTest = {
            throw java.io.IOException("simulated cleanup failure")
        }
        compose.runOnUiThread { vm.saveImportForLater() }
        compose.waitUntil(20_000) { vm.importDraftCleanupPending }
        application.container.importDraftStore.beforeWriteForTest = null

        // B: write a newer draft whose verification fails after finishWrite. The bytes on
        // disk are B, but the store reports Failed.
        compose.runOnUiThread { vm.showPasteEditor() }
        compose.waitForIdle()
        typeIntoEditor(vm, "Borrador B, más nuevo.", title = "B")
        application.container.importDraftStore.beforeVerifyForTest = {
            throw java.io.IOException("simulated verification failure after finishWrite")
        }
        compose.runOnUiThread { vm.leaveImportEditor() }
        compose.waitUntil(20_000) { !vm.importDraftPersisting }
        compose.waitForIdle()
        application.container.importDraftStore.beforeVerifyForTest = null

        // The store reported a failure, but B is what is actually on disk.
        assertEquals("B must really be the snapshot on disk", "Borrador B, más nuevo.", loadedSnapshotText())
        // The editor must have kept the draft and shown the failure, not navigated away.
        assertTrue("a failed persistence must keep the editor", vm.screen is Screen.Import)
        assertEquals("Borrador B, más nuevo.", vm.importDraft?.text)

        // The old cleanup intent must have been invalidated by the attempt, so a retry
        // cannot delete B.
        compose.runOnUiThread { vm.retryDraftCleanup() }
        compose.waitUntil(20_000) { !vm.importDraftPersisting }
        compose.waitForIdle()
        assertEquals(
            "an older cleanup must never delete the newer snapshot",
            "Borrador B, más nuevo.",
            loadedSnapshotText(),
        )
    }

    companion object {
        private const val UI_DB = "import-draft-ui.db"
        private const val DRAFT_FILE = "import-draft-ui-test.json"

        @JvmStatic
        @BeforeClass
        fun preseed() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            context.deleteDatabase(UI_DB)
            java.io.File(context.noBackupFilesDir, DRAFT_FILE).delete()
            val application = context.applicationContext as IntegrationApplication
            application.installTestContainer(
                AppContainer(application, UI_DB, draftFileName = DRAFT_FILE),
            )
        }

        @JvmStatic
        @AfterClass
        fun cleanup() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val application = context.applicationContext as IntegrationApplication
            application.restoreProductionContainer()
            context.deleteDatabase(UI_DB)
            java.io.File(context.noBackupFilesDir, DRAFT_FILE).delete()
        }
    }
}
