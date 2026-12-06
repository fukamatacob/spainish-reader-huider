package net.awkay.spanishreader.integration

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertArrayEquals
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
 * Real UI over the actual AppViewModel and User DB for the import editor.
 *
 * Covers the two actions the TASK distinguishes: Start reading must commit and open the
 * Reader, while Save for later must commit and return to Library without opening the
 * document, creating progress or marking it read.
 */
@RunWith(AndroidJUnit4::class)
class ImportEditorTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private lateinit var context: Context
    private lateinit var repository: UserRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        repository = (context.applicationContext as IntegrationApplication).container.userRepository
        clearRows()
        // The ViewModel and Activity are shared across tests, so a previous case can leave
        // the editor open or a draft populated. Reset to a clean Library before each case.
        compose.runOnUiThread {
            val vm = viewModel()
            vm.dismissRename()
            vm.closeLibrarySearch()
            vm.leaveImportEditor()
        }
        compose.waitUntil(20_000) { viewModel().screen is Screen.Library }
        compose.waitForIdle()
    }

    @After
    fun clearTestSnapshot() {
        compose.runOnUiThread { viewModel().importTestSeams.reset() }
        java.io.File(context.noBackupFilesDir, DRAFT_FILE).delete()
    }

    private fun clearRows() {
        val db = repository.databaseForTests()
        db.execSQL("DELETE FROM reading_progress")
        db.execSQL("DELETE FROM document_blocks")
        db.execSQL("DELETE FROM documents")
    }

    private fun viewModel(): AppViewModel =
        androidx.lifecycle.ViewModelProvider(compose.activity)[AppViewModel::class.java]

    private fun count(table: String): Int =
        repository.databaseForTests().rawQuery("SELECT COUNT(*) FROM $table", null).use {
            it.moveToFirst(); it.getInt(0)
        }

    /**
     * Opens the paste editor and waits for its asynchronous preview.
     *
     * Import entry is gated on the one-time draft restore, so the click is only made once
     * the ViewModel reports the restore settled. These tests exercise the editor itself,
     * not the gate, which ImportDraftPersistenceUiTest covers.
     */
    private fun openPasteEditor() {
        compose.waitUntil(15_000) { viewModel().importDraftRestored }
        compose.waitUntil(15_000) {
            compose.onAllNodesWithText("Paste text").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Paste text").performClick()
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

    @Test
    fun cancellingDeletedDuplicateLeavesExactPreviewSnapshotAndTombstone() {
        val text = "Este texto eliminado conserva el historial."
        val id = seedDuplicate(text)
        assertEquals(UserRepository.DeleteResult.Deleted, repository.deleteDocument(id, 10))
        val snapshot = openPersistedDuplicateDraft(text)
        val before = snapshot.readBytes()
        val draft = viewModel().importDraft
        val preview = viewModel().importPreview
        openDuplicateChoice("import-save-later")
        compose.onNodeWithText("Stored title").assertIsDisplayed()
        compose.onNodeWithText("Deleted · Unread").assertIsDisplayed()
        compose.onNodeWithText("Restore and keep saved position").assertIsDisplayed()
        assertNull(repository.loadDocument(id))

        compose.onNodeWithTag("import-duplicate-cancel").performClick()
        assertDraftRetained(snapshot, before, draft)
        assertTrue(preview === viewModel().importPreview)
        assertEquals(1, count("documents"))
        assertTrue(repository.listLibrary(includeArchived = true).isEmpty())
    }

    @Test
    fun deletedSaveForLaterKeepsDraftOnFailureThenRestoresAndResetsWithoutOpening() {
        val text = "El borrador conserva este texto para recuperar el documento."
        val id = seedDuplicate(text)
        val block = repository.loadDocument(id)!!.second.first()
        repository.saveProgress(id, block.blockId, 6, repository.beginReaderLifetime(id), 1)
        repository.touchDocument(id, 17)
        repository.deleteDocument(id, 20)
        val snapshot = openPersistedDuplicateDraft(text)
        val before = snapshot.readBytes()
        val draft = viewModel().importDraft
        val preview = viewModel().importPreview
        openDuplicateChoice("import-save-later")
        compose.onNodeWithText("Deleted · Reading").assertIsDisplayed()
        compose.runOnUiThread {
            viewModel().importTestSeams.beforeWrite = { error("Injected restore write failure") }
        }
        compose.onNodeWithTag("import-duplicate-reset").performClick()
        compose.waitUntil(15_000) { viewModel().message == "Injected restore write failure" }
        assertDraftRetained(snapshot, before, draft)
        assertTrue(preview === viewModel().importPreview)
        assertNull(repository.loadDocument(id))
        compose.runOnUiThread {
            viewModel().importTestSeams.reset()
            viewModel().clearMessage()
        }

        openDuplicateChoice("import-save-later")
        compose.onNodeWithText("Restore and reset position").performClick()
        compose.waitUntil(15_000) { viewModel().screen is Screen.Library && !snapshot.exists() }
        val restored = repository.listLibrary().single()
        assertEquals(id, restored.document.id)
        assertEquals("Stored title", restored.document.title)
        assertEquals(17L, restored.document.lastOpenedAt)
        assertEquals(block.blockId, restored.progress?.anchorBlockId)
        assertEquals(0, restored.progress?.anchorOffsetUtf16)
        assertEquals(0, restored.progress?.progressPermille)
        assertEquals(text, repository.loadDocument(id)?.first?.sourceText)
        assertNull(viewModel().reader)
        assertNull(viewModel().importDraft)
    }

    @Test
    fun archivedSaveForLaterRestoresAndResetsWithoutOpening() {
        val text = "Este texto archivado conserva su identidad."
        val id = seedDuplicate(text)
        val block = repository.loadDocument(id)!!.second.first()
        repository.saveProgress(id, block.blockId, 5, repository.beginReaderLifetime(id), 1)
        repository.touchDocument(id, 17)
        assertEquals(UserRepository.ArchiveResult.Changed, repository.setDocumentArchived(id, true, 20))

        openPasteEditor()
        typeText(text)
        openDuplicateChoice("import-save-later")
        compose.onNodeWithText("Archived · Reading").assertIsDisplayed()
        compose.onNodeWithText("Restore and reset position").performClick()
        compose.waitUntil(15_000) { viewModel().screen is Screen.Library }
        val stored = repository.listLibrary().single()
        assertEquals(id, stored.document.id)
        assertEquals(17L, stored.document.lastOpenedAt)
        assertEquals(0, stored.progress?.anchorOffsetUtf16)
        assertEquals(0, stored.progress?.progressPermille)
        assertNull(viewModel().reader)
        assertNull(viewModel().importDraft)
    }

    @Test
    fun cancelAndBackKeepExactSnapshotAndBlockCompetingSharePickerAndStaleConfirmation() {
        val text = "Texto que se conserva cuando se cancela."
        val id = seedDuplicate(text)
        repository.setDocumentArchived(id, true, 20)
        val snapshot = openPersistedDuplicateDraft(text)
        val before = snapshot.readBytes()
        val draft = viewModel().importDraft
        val preview = viewModel().importPreview
        openDuplicateChoice("import-save-later")
        val pending = requireNotNull(viewModel().pendingImportDuplicate)

        compose.runOnUiThread {
            val vm = viewModel()
            assertFalse(vm.beginPickerLaunch())
            vm.finishPickerResult(Uri.parse("content://import.test/late.txt"))
            vm.setImportText("Competing edit")
            vm.startReadingImport()
        }
        compose.activityRule.scenario.onActivity { activity ->
            val launchIntent = activity.intent
            try {
                activity.onNewIntent(Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "Texto compartido recién llegado.")
                })
            } finally {
                // ActivityScenario matches lifecycle events against its launch intent.
                activity.intent = launchIntent
            }
        }
        compose.waitUntil(15_000) { viewModel().message?.contains("busy with another action") == true }
        assertNull(viewModel().pendingShare)
        compose.runOnUiThread { viewModel().clearMessage() }

        compose.onNodeWithTag("import-duplicate-cancel").performClick()
        assertDraftRetained(snapshot, before, draft)
        assertTrue(preview === viewModel().importPreview)
        openDuplicateChoice("import-save-later")
        assertTrue(pending !== viewModel().pendingImportDuplicate)
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(15_000) { viewModel().pendingImportDuplicate == null }
        compose.runOnUiThread { viewModel().confirmImportDuplicate(pending, resetPosition = true) }
        assertDraftRetained(snapshot, before, draft)
        assertTrue(preview === viewModel().importPreview)
        assertEquals(1, count("documents"))
        assertEquals(20L, repository.listLibrary(includeArchived = true).single().document.archivedAt)
    }

    @Test
    fun changedTargetAndAdmittedWriteFailureKeepDraftAndAllowRetry() {
        val text = "Documento para repetir una operación fallida."
        val id = seedDuplicate(text)
        val snapshot = openPersistedDuplicateDraft(text)
        val before = snapshot.readBytes()
        val draft = viewModel().importDraft
        openDuplicateChoice("import-save-later")
        repository.setDocumentArchived(id, true, 20)
        compose.onNodeWithTag("import-duplicate-keep").performClick()
        compose.waitUntil(15_000) { viewModel().message?.contains("saved document changed") == true }
        assertDraftRetained(snapshot, before, draft)
        compose.runOnUiThread { viewModel().clearMessage() }

        openDuplicateChoice("import-save-later")
        compose.onNodeWithText("Restore and keep saved position").assertIsDisplayed()
        compose.runOnUiThread {
            viewModel().importTestSeams.beforeWrite = { error("Injected duplicate write failure") }
        }
        compose.onNodeWithTag("import-duplicate-keep").performClick()
        compose.waitUntil(15_000) { viewModel().message == "Injected duplicate write failure" }
        assertDraftRetained(snapshot, before, draft)
        assertTrue(repository.listLibrary().isEmpty())
        compose.runOnUiThread {
            viewModel().importTestSeams.reset()
            viewModel().clearMessage()
        }

        openDuplicateChoice("import-save-later")
        compose.onNodeWithTag("import-duplicate-keep").performClick()
        compose.waitUntil(15_000) { viewModel().screen is Screen.Library && !snapshot.exists() }
        assertEquals(id, repository.listLibrary().single().document.id)
        assertNull(viewModel().importDraft)
    }

    @Test
    fun startReadingContinuesFromStoredAnchor() {
        assertDuplicateReaderAnchor(reset = false, archived = false)
    }

    @Test
    fun finishedActiveDuplicateOffersOpenExistingAndKeepsTheFinishedPosition() {
        val text = "Documento leído hasta el final."
        val id = seedDuplicate(text)
        val block = repository.loadDocument(id)!!.second.single()
        repository.saveProgress(id, block.blockId, block.text.length, repository.beginReaderLifetime(id), 1)
        val before = requireNotNull(repository.loadProgress(id))
        assertEquals(1000, before.progressPermille)
        openPasteEditor()
        typeText(text)
        openDuplicateChoice("import-start-reading")
        compose.onNodeWithText("Active · Finished").assertIsDisplayed()
        compose.onNodeWithText("Open existing").performClick()
        compose.waitUntil(15_000) { viewModel().screen == Screen.Reader(id) && viewModel().importDraft == null }
        assertEquals(before, repository.loadProgress(id))
    }

    @Test
    fun startReadingRestoresArchivedDocumentFromBeginning() {
        assertDuplicateReaderAnchor(reset = true, archived = true)
    }

    @Test
    fun startReadingRestoresDeletedDocumentAtTheExactSavedAnchor() {
        assertDuplicateReaderAnchor(reset = false, archived = false, deleted = true)
    }

    private fun assertDuplicateReaderAnchor(reset: Boolean, archived: Boolean, deleted: Boolean = false) {
        val text = (0 until 36).joinToString("\n\n") { index ->
            "Párrafo $index. El árbol del patio tenía muchas hojas y daba sombra por la tarde."
        }
        val id = seedDuplicate(text)
        val index = 20
        val blocks = repository.loadDocument(id)!!.second
        repository.saveProgress(id, blocks[index].blockId, 5, repository.beginReaderLifetime(id), 1)
        val before = repository.loadProgress(id)
        if (archived) repository.setDocumentArchived(id, true, 20)
        if (deleted) repository.deleteDocument(id, 20)
        openPasteEditor()
        typeText(text)
        openDuplicateChoice("import-start-reading")
        val action = when {
            reset -> "Restore and start from beginning"
            deleted -> "Restore and continue"
            else -> "Continue"
        }
        compose.onNodeWithText(action).performClick()
        compose.waitUntil(15_000) { viewModel().screen == Screen.Reader(id) }
        val visible = if (reset) 0 else index
        val hidden = if (reset) index else 0
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("reader-paragraph-$visible").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithTag("reader-paragraph-$hidden").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithTag("reader-paragraph-$visible").assertIsDisplayed()
        assertEquals(id, repository.listLibrary().single().document.id)
        if (reset) {
            assertEquals(blocks.first().blockId, repository.loadProgress(id)?.anchorBlockId)
            assertEquals(0, repository.loadProgress(id)?.anchorOffsetUtf16)
        } else {
            assertEquals(before, repository.loadProgress(id))
        }
    }

    private fun seedDuplicate(text: String): String = runBlocking {
        val imported = TxtImporter.importText(text, "Stored.txt", "Stored title") as ImportResult.Success
        repository.importDocument(imported.document, DocumentSourceKind.PASTE)
    }

    private fun openDuplicateChoice(action: String) {
        compose.onNodeWithTag(action).performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("import-duplicate-keep").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun openPersistedDuplicateDraft(text: String): java.io.File {
        openPasteEditor()
        typeText(text)
        val snapshot = java.io.File(context.noBackupFilesDir, DRAFT_FILE)
        compose.runOnUiThread { viewModel().leaveImportEditor() }
        compose.waitUntil(15_000) { viewModel().screen is Screen.Library && snapshot.isFile }
        openPasteEditor()
        compose.waitUntil(15_000) { viewModel().importPreview is ImportPreview.Ready }
        return snapshot
    }

    private fun assertDraftRetained(snapshot: java.io.File, bytes: ByteArray, draft: ImportDraft?) {
        assertTrue(viewModel().screen is Screen.Import)
        assertNull(viewModel().pendingImportDuplicate)
        assertEquals(draft, viewModel().importDraft)
        assertTrue(viewModel().importPreview is ImportPreview.Ready)
        assertArrayEquals(bytes, snapshot.readBytes())
    }

    @Test
    fun saveForLaterStoresOneUnreadDocumentAndOpensNothing() {
        openPasteEditor()
        typeText("El niño comió una manzana.\n\nLa ventana estaba abierta.")

        val wordCount = compose.onNodeWithTag("import-word-count")
            .fetchSemanticsNode().config.toString()
        assertTrue("preview must show a word count", wordCount.contains("words"))

        compose.onNodeWithTag("import-save-later").performClick()
        compose.waitUntil(15_000) { viewModel().screen is Screen.Library }
        compose.waitForIdle()

        // Committed exactly one document, and it was not opened.
        assertEquals(1, count("documents"))
        assertEquals("Save for later must not create progress", 0, count("reading_progress"))
        assertEquals("Save for later must not write lookups", 0, count("lookup_events"))
        assertEquals("Save for later must not open the Reader", false, viewModel().screen is Screen.Reader)

        val stored = repository.listLibrary().single().document
        assertNull("a saved-for-later document has no last_opened_at", stored.lastOpenedAt)
        assertEquals("El niño comió una manzana.", stored.title)
        assertEquals("El niño comió una manzana. La ventana estaba abierta.".split(" ").count { it.isNotBlank() }, stored.wordCount)

        // Library classifies it as never opened, i.e. "Want to read".
        val projection = LibraryProjection.from(repository.listLibrary())
        assertEquals(1, projection.wantToRead.size)
        assertNull(projection.continueReading)

        // Opening it later yields the exact text that was typed.
        compose.runOnUiThread { viewModel().openDocument(stored.id) }
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("reader-paragraph-0").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        compose.onNodeWithText("La ventana estaba abierta.", substring = true).assertExists()
    }

    @Test
    fun startReadingCommitsThenOpensTheReader() {
        openPasteEditor()
        typeText("Ayer comió una manzana.")

        compose.onNodeWithTag("import-start-reading").performClick()
        compose.waitUntil(15_000) { viewModel().screen is Screen.Reader }
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("reader-paragraph-0").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        assertEquals(1, count("documents"))
        val id = (viewModel().screen as Screen.Reader).documentId
        assertNotNull(repository.loadDocument(id))
        // The draft is cleared only after a successful commit.
        assertNull(viewModel().importDraft)
    }

    @Test
    fun backAndReopenKeepTheDraftWithoutWriting() {
        openPasteEditor()
        typeText("Borrador que no se guarda.")

        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitUntil(15_000) { viewModel().screen is Screen.Library }

        // Leaving must not write anything and must keep the text.
        assertEquals(0, count("documents"))
        compose.waitUntil(15_000) {
            compose.onAllNodesWithText("Paste text").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Paste text").performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("import-word-count").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        assertEquals("draft text survives Back and reopen", "Borrador que no se guarda.", viewModel().importDraft?.text)
        assertEquals(0, count("documents"))
    }


    /**
     * The real TXT path: a file on disk is read through ContentResolver and decoded by
     * the existing bounded reader, then enters the same editor with no DB write.
     *
     * The fixture has Spanish accents, paragraph breaks and a UTF-8 BOM, so provenance
     * (encoding, BOM flag, source name) is checked against what was actually decoded.
     */
    @Test
    fun txtFileEntersTheEditorWithoutWritingAndSavesItsDecodedProvenance() {
        val payload = "\uFEFFEl niño comió una manzana.\n\nEl café estaba caliente."
        val bytes = payload.toByteArray(Charsets.UTF_8)
        val file = java.io.File(context.filesDir, "cuento.txt")
        file.writeBytes(bytes)

        compose.runOnUiThread { viewModel().importTxt(android.net.Uri.fromFile(file)) }
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("import-word-count").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        // The editor opened on the decoded text, and nothing was written yet.
        assertTrue("a TXT must open the shared editor", viewModel().screen is Screen.Import)
        assertEquals(0, count("documents"))
        val draft = requireNotNull(viewModel().importDraft)
        assertEquals(net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind.TXT, draft.sourceKind)
        assertTrue("BOM must be stripped from the editable text", draft.text.startsWith("El niño comió"))
        assertTrue("accents must be preserved", draft.text.contains("café"))
        // The file's own title, not a suggestion derived from the first line.
        assertEquals("cuento", draft.title)

        compose.onNodeWithTag("import-start-reading").performClick()
        compose.waitUntil(15_000) { viewModel().screen is Screen.Reader }
        compose.waitForIdle()

        val stored = repository.listLibrary().single().document
        assertEquals(net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind.TXT, stored.sourceKind)
        assertEquals("UTF_8", stored.encoding)
        assertTrue("the BOM flag must be preserved", stored.hadBom)
        // Start reading is the action that marks a document opened. The Reader load that
        // performs that write is asynchronous, so wait for the durable signal itself
        // instead of assuming it landed with the screen change.
        compose.waitUntil(15_000) {
            repository.listLibrary().single().document.lastOpenedAt != null
        }
        val opened = repository.listLibrary().single().document
        assertNotNull("Start reading must mark the document as opened", opened.lastOpenedAt)
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("reader-paragraph-1").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        compose.onNodeWithText("café estaba caliente", substring = true).assertExists()
    }

    @Test
    fun emptyTextCannotBeSaved() {
        openPasteEditor()
        compose.waitForIdle()

        // Both actions are disabled while there is nothing to save.
        assertTrue(compose.onAllNodesWithTag("import-preview").fetchSemanticsNodes().isNotEmpty())
        compose.onNodeWithTag("import-start-reading").assertIsNotEnabled()
        compose.onNodeWithTag("import-save-later").assertIsNotEnabled()
        assertEquals(0, count("documents"))
    }

    @Test
    fun invalidTextReportsAnActionableErrorAndKeepsTheDraft() {
        openPasteEditor()
        compose.onNodeWithTag("import-text").performTextReplacement("vino\u0000comió")
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("import-error").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        compose.onNodeWithTag("import-start-reading").assertIsNotEnabled()
        assertEquals("invalid text must not be saved", 0, count("documents"))
        assertEquals("vino\u0000comió", viewModel().importDraft?.text)
    }

    @Test
    fun editingTheTitleKeepsItInsteadOfFollowingTheSuggestion() {
        openPasteEditor()
        typeText("Primera línea del texto.")

        compose.waitForIdle()
        assertEquals("Primera línea del texto.", viewModel().importDraft?.title)

        compose.onNodeWithTag("import-title").performTextReplacement("Mi título")
        compose.onNodeWithTag("import-text").performTextReplacement("Otra primera línea.")
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("import-word-count").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        assertEquals("an edited title must not be overwritten", "Mi título", viewModel().importDraft?.title)
    }


    /**
     * Keeping the saved position uses the existing ID, title and progress.
     */
    @Test
    fun savingIdenticalTextAgainKeepsTheOriginalDocumentAndItsState() {
        openPasteEditor()
        typeText("Texto que se guardará dos veces.")
        compose.onNodeWithTag("import-title").performTextReplacement("Título guardado")
        compose.waitUntil(15_000) { viewModel().importPreview is ImportPreview.Ready }
        compose.onNodeWithTag("import-save-later").performClick()
        compose.waitUntil(15_000) { viewModel().screen is Screen.Library }
        compose.waitForIdle()

        val original = repository.listLibrary().single().document
        // Give it state that a careless re-import could wipe.
        compose.runOnUiThread {
            viewModel().openDocument(original.id)
        }
        compose.waitUntil(15_000) { viewModel().screen is Screen.Reader }
        // The load that records recency is asynchronous; wait for the durable result
        // before leaving, otherwise the fixture is not actually "opened".
        compose.waitUntil(15_000) {
            repository.listLibrary().single().document.lastOpenedAt != null
        }
        compose.waitForIdle()
        compose.runOnUiThread { viewModel().showLibrary() }
        compose.waitUntil(15_000) { viewModel().screen is Screen.Library }
        compose.waitForIdle()

        val opened = repository.listLibrary().single().document
        assertNotNull("fixture must have been opened before the duplicate import", opened.lastOpenedAt)
        val progressBefore = count("reading_progress")

        openPasteEditor()
        typeText("Texto que se guardará dos veces.")
        compose.onNodeWithTag("import-title").performTextReplacement("Otro título")
        compose.waitUntil(15_000) { viewModel().importPreview is ImportPreview.Ready }
        openDuplicateChoice("import-save-later")
        compose.onNodeWithText(original.title).assertIsDisplayed()
        compose.onNodeWithText("Keep saved position").performClick()
        compose.waitUntil(15_000) {
            viewModel().importDraft == null && viewModel().screen is Screen.Library
        }
        compose.waitForIdle()

        val after = repository.listLibrary()
        assertEquals("a duplicate must not create a second document", 1, after.size)
        assertEquals("the original ID must be kept", original.id, after.single().document.id)
        assertEquals("the original title must be kept", original.title, after.single().document.title)
        assertEquals("opened state must not be reset", opened.lastOpenedAt, after.single().document.lastOpenedAt)
        assertEquals("progress must not be reset", progressBefore, count("reading_progress"))
    }

    companion object {
        private const val UI_DB = "import-editor-ui.db"

        /**
         * Each test starts without the preceding test's synthetic snapshot.
         */
        private const val DRAFT_FILE = "import-editor-ui-draft.json"

        @JvmStatic
        @BeforeClass
        fun setUpClass() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            context.deleteDatabase(UI_DB)
            java.io.File(context.noBackupFilesDir, DRAFT_FILE).delete()
            val application = context.applicationContext as IntegrationApplication
            application.installTestContainer(AppContainer(application, UI_DB, draftFileName = DRAFT_FILE))
        }

        @JvmStatic
        @AfterClass
        fun tearDownClass() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val application = context.applicationContext as IntegrationApplication
            application.restoreProductionContainer()
            context.deleteDatabase(UI_DB)
            java.io.File(context.noBackupFilesDir, DRAFT_FILE).delete()
        }
    }
}
