package net.awkay.spanishreader.integration

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
 * Deterministic lifecycle regression tests for ALPHA-IMPORT-EDITOR-01-CLOSEOUT.
 *
 * Each test holds one asynchronous boundary open with a [CompletableDeferred] and then
 * releases it in a chosen order. There are no sleeps: every wait is on a real signal,
 * either the deferred itself or a Compose condition.
 *
 * These cover the three confirmed defects: an unowned delayed read, system Back, and a
 * commit that is admitted while editing continues.
 */
@RunWith(AndroidJUnit4::class)
class ImportLifecycleTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private lateinit var context: Context
    private lateinit var repository: UserRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        repository = (context.applicationContext as IntegrationApplication).container.userRepository
        val db = repository.databaseForTests()
        db.execSQL("DELETE FROM reading_progress")
        db.execSQL("DELETE FROM document_blocks")
        db.execSQL("DELETE FROM documents")
    }

    @After
    fun tearDown() {
        // Never leave a hook installed for the next test.
        compose.runOnUiThread { viewModel().importTestSeams.reset() }
    }

    private fun viewModel(): AppViewModel =
        androidx.lifecycle.ViewModelProvider(compose.activity)[AppViewModel::class.java]

    private fun count(table: String): Int =
        repository.databaseForTests().rawQuery("SELECT COUNT(*) FROM $table", null).use {
            it.moveToFirst(); it.getInt(0)
        }

    private fun openPasteEditor() {
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("bento-paste").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("bento-paste").performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("import-editor").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun typeText(text: String) {
        compose.onNodeWithTag("import-text").performTextReplacement(text)
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("import-word-count").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
    }

    /**
     * R01: a read that is discarded must never overwrite a newer draft or navigate.
     *
     * The provider is held open, the user leaves and starts a paste draft, and only
     * then does the read complete. The late result must be ignored entirely.
     */
    @Test
    fun aLateFileReadCannotOverwriteANewerPasteDraftOrNavigate() {
        val file = java.io.File(context.filesDir, "late.txt")
        file.writeText("Texto del archivo que llega tarde.")

        val hold = CompletableDeferred<Unit>()
        val entered = CompletableDeferred<Unit>()
        compose.runOnUiThread {
            val seams = viewModel().importTestSeams
            seams.beforeRead = {
                entered.complete(Unit)
                hold.await()
            }
            viewModel().importTxt(android.net.Uri.fromFile(file))
        }

        // The editor owns the screen immediately, so the user is never stranded on Library.
        runBlocking { withTimeout(10_000) { entered.await() } }
        compose.waitUntil(10_000) { viewModel().importPreparing }
        compose.waitUntil(10_000) { viewModel().screen is Screen.Import }

        // The user leaves and starts a fresh paste draft while the read is still held.
        compose.runOnUiThread { viewModel().leaveImportEditor() }
        compose.waitUntil(10_000) { viewModel().screen is Screen.Library }
        compose.runOnUiThread {
            viewModel().showPasteEditor()
            viewModel().setImportText("Borrador nuevo escrito después.")
        }
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("import-word-count").fetchSemanticsNodes().isNotEmpty()
        }

        // Now the obsolete read completes.
        hold.complete(Unit)
        compose.waitForIdle()

        assertEquals(
            "the late read must not overwrite the newer draft",
            "Borrador nuevo escrito después.",
            viewModel().importDraft?.text,
        )
        assertTrue("the user must stay in the editor", viewModel().screen is Screen.Import)
        assertFalse("the stale read must not leave a loading flag", viewModel().importPreparing)
        assertEquals("nothing may be written", 0, count("documents"))
    }

    /**
     * R01: system Back must take the editor's exit path, which keeps the draft.
     *
     * If App.kt routes system Back to `showLibrary` instead, the draft is abandoned
     * and this test fails on the reopen assertion.
     */
    @Test
    fun systemBackLeavesTheEditorThroughItsOwnExitAndKeepsTheDraft() {
        openPasteEditor()
        typeText("Texto que debe sobrevivir al Back del sistema.")

        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.waitUntil(10_000) { viewModel().screen is Screen.Library }

        assertEquals(0, count("documents"))
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("bento-paste").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("bento-paste").performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("import-word-count").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        assertEquals(
            "system Back must keep the draft",
            "Texto que debe sobrevivir al Back del sistema.",
            viewModel().importDraft?.text,
        )
    }

    /**
     * R01: an admitted save is single-flight and freezes the flow.
     *
     * The write is held. During that window a second submit and system Back must both
     * be refused, and after the release exactly one document must exist, the Reader
     * must not have been reopened behind the user's back, and no busy flag may stick.
     */
    @Test
    fun anAdmittedSaveIsSingleFlightAndDoesNotReopenOrStickBusy() {
        openPasteEditor()
        typeText("Texto guardado una sola vez.")

        val hold = CompletableDeferred<Unit>()
        val admitted = CompletableDeferred<Unit>()
        compose.runOnUiThread {
            viewModel().importTestSeams.beforeWrite = {
                admitted.complete(Unit)
                hold.await()
            }
            viewModel().saveImportForLater()
        }
        runBlocking { withTimeout(10_000) { admitted.await() } }
        compose.waitUntil(10_000) { viewModel().importSaving }

        // Competing entries while the commit is admitted must all be rejected.
        compose.runOnUiThread {
            val vm = viewModel()
            vm.saveImportForLater()
            vm.startReadingImport()
            vm.showPasteEditor()
            vm.leaveImportEditor()
        }
        compose.waitForIdle()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()

        assertTrue("the editor must stay put during an admitted save", viewModel().screen is Screen.Import)
        assertTrue("the save must still be in flight", viewModel().importSaving)

        hold.complete(Unit)
        compose.waitUntil(15_000) { !viewModel().importSaving }
        compose.waitUntil(15_000) { viewModel().screen is Screen.Library }
        compose.waitForIdle()

        assertEquals("exactly one document must be written", 1, count("documents"))
        assertEquals("Save for later must not create progress", 0, count("reading_progress"))
        assertFalse("the busy flag must be released", viewModel().importSaving)
        assertFalse("Save for later must not reopen the Reader", viewModel().screen is Screen.Reader)
        assertNull("the committed draft must be cleared", viewModel().importDraft)

        val stored = repository.listLibrary().single().document
        assertNull("Save for later must not mark the document opened", stored.lastOpenedAt)
        assertNotNull("the document must be readable", repository.loadDocument(stored.id))
    }


    /**
     * R01: editing while a read is in flight must not leave the loading state stuck.
     *
     * The edit supersedes the read, so "Reading file…" must end even though the read
     * never publishes its result.
     */
    @Test
    fun editingDuringAFileReadDoesNotLeaveTheLoadingStateStuck() {
        // A draft must exist for an edit to supersede the read; open Paste first.
        openPasteEditor()
        val file = java.io.File(context.filesDir, "stuck.txt")
        file.writeText("Contenido del archivo.")

        val hold = CompletableDeferred<Unit>()
        val entered = CompletableDeferred<Unit>()
        compose.runOnUiThread {
            viewModel().importTestSeams.beforeRead = {
                entered.complete(Unit)
                hold.await()
            }
            viewModel().importTxt(android.net.Uri.fromFile(file))
        }
        runBlocking { withTimeout(10_000) { entered.await() } }
        compose.waitUntil(10_000) { viewModel().importPreparing }

        // Type while the provider is still held: the edit owns the preview now.
        compose.runOnUiThread { viewModel().setImportText("Texto escrito durante la lectura.") }
        compose.waitForIdle()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("import-word-count").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        assertFalse("the superseded read must not leave the loading flag set", viewModel().importPreparing)
        assertEquals("Texto escrito durante la lectura.", viewModel().importDraft?.text)

        hold.complete(Unit)
        compose.waitForIdle()
        assertEquals(
            "the late read must not replace the typed text",
            "Texto escrito durante la lectura.",
            viewModel().importDraft?.text,
        )
    }


    /**
     * Residual R01: a failed replacement read must leave the retained draft saveable.
     *
     * The retained draft is a valid one, the confirmed file read fails, and the draft
     * must come back with a ready preview so it can be saved again without editing.
     */
    @Test
    fun aFailedFileReadRestoresTheRetainedDraftPreviewAndAllowsSaving() {
        // Build a valid draft that will be retained across the failed read.
        openPasteEditor()
        typeText("Borrador válido que debe seguir guardable.")
        val retained = requireNotNull(viewModel().importDraft)

        val file = java.io.File(context.filesDir, "failing.txt")
        file.writeText("Contenido que nunca se usa.")
        compose.runOnUiThread {
            viewModel().importTestSeams.beforeRead = {
                throw java.io.IOException("simulated provider failure")
            }
            // A nonempty draft asks for confirmation, then the confirmed read fails.
            viewModel().importTxt(android.net.Uri.fromFile(file))
        }
        compose.waitUntil(10_000) { viewModel().pendingFileImport != null }
        compose.runOnUiThread { viewModel().confirmReplaceWithPendingFile() }

        compose.waitUntil(15_000) { !viewModel().importPreparing }
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("import-word-count").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        // The retained draft is intact and its preview is ready again, without an edit.
        assertEquals(retained.text, viewModel().importDraft?.text)
        assertEquals(retained.title, viewModel().importDraft?.title)
        assertEquals(retained.sourceKind, viewModel().importDraft?.sourceKind)
        assertTrue(
            "the retained draft must get its ready preview back",
            viewModel().importPreview is ImportPreview.Ready,
        )
        assertEquals(0, count("documents"))

        // Saving must now succeed without touching the text.
        compose.onNodeWithTag("import-save-later").performClick()
        compose.waitUntil(15_000) { !viewModel().importSaving && viewModel().screen is Screen.Library }
        compose.waitForIdle()

        assertEquals("the retained draft must save exactly once", 1, count("documents"))
        val stored = repository.listLibrary().single().document
        // The retained draft was a paste whose suggested title is its first line.
        assertEquals("Borrador válido que debe seguir guardable.", stored.title)
        assertFalse(viewModel().importSaving)
    }

    companion object {
        private const val UI_DB = "import-lifecycle-ui.db"

        @JvmStatic
        @BeforeClass
        fun setUpClass() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            context.deleteDatabase(UI_DB)
            val application = context.applicationContext as IntegrationApplication
            application.installTestContainer(AppContainer(application, UI_DB))
        }

        @JvmStatic
        @AfterClass
        fun tearDownClass() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val application = context.applicationContext as IntegrationApplication
            application.restoreProductionContainer()
            context.deleteDatabase(UI_DB)
        }
    }
}
