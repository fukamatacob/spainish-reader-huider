package net.awkay.spanishreader.integration

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import org.junit.AfterClass
import org.junit.Assert.assertEquals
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
    fun reimportOfDeletedTextKeepsDraftAndSnapshotAndDoesNotCreateACopy() {
        val text = "Este texto eliminado conserva el historial."
        val id = kotlinx.coroutines.runBlocking {
            val result = net.awkay.spanishreader.poc05a.document.TxtImporter.importText(text, "Deleted.txt", "Deleted")
            repository.importDocument(
                (result as net.awkay.spanishreader.poc05a.document.ImportResult.Success).document,
                net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind.PASTE,
            )
        }
        assertEquals(UserRepository.DeleteResult.Deleted, repository.deleteDocument(id, 10))
        openPasteEditor()
        typeText(text)
        val draft = requireNotNull(viewModel().importDraft)
        val snapshot = java.io.File(context.noBackupFilesDir, DRAFT_FILE)
        compose.runOnUiThread { viewModel().leaveImportEditor() }
        compose.waitUntil(15_000) { viewModel().screen is Screen.Library && snapshot.isFile }
        val before = snapshot.readText()
        openPasteEditor()
        compose.waitUntil(15_000) { viewModel().importDraft?.text == text }
        compose.onNodeWithTag("import-save-later").performClick()
        compose.waitUntil(15_000) { viewModel().message?.contains("previously deleted") == true }
        assertTrue(viewModel().screen is Screen.Import)
        assertEquals(draft, viewModel().importDraft)
        assertEquals(before, snapshot.readText())
        assertEquals(1, count("documents"))
        assertTrue(repository.listLibrary(includeArchived = true).isEmpty())
    }

    @Test
    fun archivedCollisionKeepsEditorAndDraftSnapshotUntilExplicitRestore() {
        val text = "Este texto archivado conserva su identidad."
        val id = kotlinx.coroutines.runBlocking {
            val imported = net.awkay.spanishreader.poc05a.document.TxtImporter.importText(text, "Archive.txt", "Archive")
            repository.importDocument(
                (imported as net.awkay.spanishreader.poc05a.document.ImportResult.Success).document,
                net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind.PASTE,
            )
        }
        assertEquals(UserRepository.ArchiveResult.Changed, repository.setDocumentArchived(id, true, 10))
        openPasteEditor()
        typeText(text)
        val draft = requireNotNull(viewModel().importDraft)
        val snapshot = java.io.File(context.noBackupFilesDir, DRAFT_FILE)
        compose.runOnUiThread { viewModel().leaveImportEditor() }
        compose.waitUntil(15_000) { viewModel().screen is Screen.Library && snapshot.isFile }
        val before = snapshot.readText()
        openPasteEditor()
        compose.waitUntil(15_000) { viewModel().importDraft?.text == text }
        compose.onNodeWithTag("import-save-later").performClick()
        compose.waitUntil(15_000) { viewModel().message?.contains("Restore it from Archive") == true }
        assertTrue(viewModel().screen is Screen.Import)
        assertEquals(draft, viewModel().importDraft)
        assertEquals(before, snapshot.readText())
        assertEquals(1, count("documents"))
        assertEquals(10L, repository.listLibrary(includeArchived = true).single().document.archivedAt)
        assertEquals(UserRepository.ArchiveResult.Changed, repository.setDocumentArchived(id, false))
        compose.runOnUiThread { viewModel().clearMessage() }
        compose.onNodeWithTag("import-save-later").performClick()
        compose.waitUntil(15_000) { viewModel().screen is Screen.Library }
        assertEquals(id, repository.listLibrary().single().document.id)
        assertEquals(1, count("documents"))
        assertNull(viewModel().importDraft)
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
     * The TASK's duplicate rule: a re-import of active identical content returns the
     * existing document, so its ID, title and any learning state are preserved rather
     * than reset.
     */
    @Test
    fun savingIdenticalTextAgainKeepsTheOriginalDocumentAndItsState() {
        openPasteEditor()
        typeText("Texto que se guardará dos veces.")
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

        // Same active content again, with a different title.
        compose.runOnUiThread {
            val vm = viewModel()
            vm.setImportText("Texto que se guardará dos veces.")
            vm.setImportTitle("Otro título")
            vm.saveImportForLater()
        }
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
         * This class has its own draft snapshot. Otherwise a draft persisted by one test
         * would be restored into the next, which is the behaviour this suite is not about.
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
