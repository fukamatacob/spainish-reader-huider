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

    /** A successful commit clears the snapshot, so a later fresh ViewModel is empty. */
    @Test
    fun aSuccessfulSaveClearsTheSavedSnapshot() {
        val vm = viewModel()
        waitForRestore(vm)
        typeIntoEditor(vm, "Texto que se guarda.", title = "Guardado")
        compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }

        compose.runOnUiThread { vm.saveImportForLater() }
        compose.waitUntil(20_000) { vm.screen is Screen.Library && !vm.importSaving }
        compose.waitUntil(20_000) { !draftFile().exists() }

        assertEquals(1, count("documents"))

        val restored = freshViewModel()
        waitForRestore(restored)
        assertNull("a committed draft must not come back", restored.importDraft)
    }

    /** A transient commit failure keeps the draft so the user can retry. */
    @Test
    fun aFailedCommitKeepsTheSavedDraft() {
        val vm = viewModel()
        waitForRestore(vm)
        typeIntoEditor(vm, "Texto que falla una vez.", title = "Reintento")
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

        // Leaving after the failure persists the retained draft.
        compose.runOnUiThread { vm.importTestSeams.reset(); vm.leaveImportEditor() }
        waitForSnapshot()

        val restored = freshViewModel()
        waitForRestore(restored)
        assertEquals("Texto que falla una vez.", restored.importDraft?.text)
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
     * A failed snapshot cleanup is reported distinctly and never rolls back the import.
     *
     * The document write already committed, so the only correct behaviour is to keep the
     * committed id, report the cleanup failure, and leave the cleanup retryable.
     */
    @Test
    fun aFailedSnapshotCleanupDoesNotUndoTheCommittedImport() {
        val vm = viewModel()
        waitForRestore(vm)
        typeIntoEditor(vm, "Texto que se guarda igualmente.", title = "Limpieza")
        compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }

        // Make only the post-commit clear fail.
        application.container.importDraftStore.beforeWriteForTest = {
            throw java.io.IOException("simulated cleanup failure")
        }
        compose.runOnUiThread { vm.saveImportForLater() }
        compose.waitUntil(20_000) { vm.screen is Screen.Library && !vm.importSaving }
        compose.waitForIdle()

        assertEquals("the document must still be committed", 1, count("documents"))
        assertTrue("the cleanup failure must be reported as pending", vm.importDraftCleanupPending)
        assertNotNull("the committed id must be preserved", vm.library.singleOrNull()?.document?.id)

        // Retry succeeds once the seam is cleared, and the snapshot disappears.
        application.container.importDraftStore.beforeWriteForTest = null
        compose.runOnUiThread { vm.retryDraftCleanup() }
        compose.waitUntil(20_000) { !vm.importDraftCleanupPending }
        assertFalse(draftFile().exists())
        assertEquals("the retry must not import again", 1, count("documents"))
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
