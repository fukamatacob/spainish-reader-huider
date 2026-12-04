package net.awkay.spanishreader.integration

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Regression and end-to-end coverage for ALPHA-TXT-IMPORT-CRASH-01.
 *
 * Before the fix, a large but valid draft was laid out by the multi-line editor at its
 * full text height. Around 1,630 rendered lines that exceeds Compose's packed constraint
 * limit (2^18 - 1 = 262,143 px) and the measure pass threw
 *
 *   IllegalArgumentException: Can't represent a width of ... and height of ... in Constraints
 *
 * killing the process before the user could act. The draft was well inside the import
 * limits (2,000,000 UTF-16 units), so the file was valid and this was purely layout.
 *
 * The tests deliberately cover the whole path, not just the first frame: opening the
 * editor, editing, committing to the User DB, checking the stored text, and restoring
 * the draft after leaving the editor. TL's warning was that a shallow fix can simply
 * move the crash to the next stage.
 */
@RunWith(AndroidJUnit4::class)
class ImportLargeDraftTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private lateinit var repository: UserRepository
    private lateinit var draftFile: File

    private fun viewModel(): AppViewModel =
        ViewModelProvider(compose.activity)[AppViewModel::class.java]

    @Before
    fun setUp() {
        repository = (ApplicationProvider.getApplicationContext<android.content.Context>()
            .applicationContext as IntegrationApplication).container.userRepository
        clearRows()
        // The draft snapshot lives in noBackupFilesDir, not filesDir. Checking the wrong
        // directory would prove nothing about whether a snapshot was written.
        draftFile = File(compose.activity.applicationContext.noBackupFilesDir, ImportDraftStore.FILE_NAME)
        draftFile.delete()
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
    fun tearDown() {
        draftFile.delete()
        clearRows()
    }

    private fun clearRows() {
        val db = repository.databaseForTests()
        db.execSQL("DELETE FROM reading_progress")
        db.execSQL("DELETE FROM document_blocks")
        db.execSQL("DELETE FROM documents")
    }

    private fun count(table: String): Int =
        repository.databaseForTests().rawQuery("SELECT COUNT(*) FROM $table", null).use {
            it.moveToFirst(); it.getInt(0)
        }

    private fun openPasteEditor() {
        compose.waitUntil(20_000) { viewModel().importDraftRestored }
        compose.waitUntil(15_000) {
            compose.onAllNodesWithText("Paste text").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Paste text").performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("import-editor").fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * ~120k UTF-16 units over ~2,600 short lines. Valid for the importer, and far past
     * the ~1,630 rendered lines where the unfixed editor overflowed the constraint.
     */
    private fun largeDraft(): String {
        val line = "El niño comió una manzana en el mercado y la ventana estaba abierta."
        return buildString {
            var i = 0
            while (length < 120_000) {
                append(line)
                append('\n')
                i++
                if (i % 12 == 0) append('\n')
            }
        }
    }

    /** The text the editor is actually showing, read from Compose semantics. */
    private fun editorText(): String =
        compose.onNodeWithTag("import-text")
            .fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    private fun wordCount(text: String): Int =
        text.split(Regex("\\s+")).count { it.isNotBlank() }

    @Test
    fun aLargeValidDraftOpensTheEditorWithoutExceedingTheConstraintLimit() {
        val text = largeDraft()
        assertTrue("the fixture must exceed the constraint limit", text.length >= 120_000)

        openPasteEditor()

        // The regression fires during the measure pass triggered by this edit: on the
        // unfixed build the process dies here with the Constraints IllegalArgumentException.
        compose.onNodeWithTag("import-text").performTextReplacement(text)
        compose.waitForIdle()

        // waitForIdle measures and lays out but does not draw, and the production crash
        // is thrown from AndroidComposeView.dispatchDraw -> measureAndLayout. Force a
        // real draw so the same code path runs here as on a device.
        compose.onNodeWithTag("import-editor").captureToImage()

        assertTrue(
            "the editor must remain on screen after a large draft",
            compose.onAllNodesWithTag("import-text").fetchSemanticsNodes().isNotEmpty(),
        )
        assertEquals("the draft must not be truncated", text.length, editorText().length)
        assertEquals(text, viewModel().importDraft?.text)
    }

    /**
     * The whole path TL asked for: a long draft is committed and the stored text is
     * compared with the source, rather than trusted by size.
     */
    @Test
    fun aLargeDraftCommitsWithoutTruncationAndStoresTheWholeText() {
        val text = largeDraft()
        openPasteEditor()
        compose.onNodeWithTag("import-text").performTextReplacement(text)
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("import-word-count").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        compose.onNodeWithTag("import-save-later").performClick()
        compose.waitUntil(30_000) { viewModel().screen is Screen.Library }
        compose.waitForIdle()

        assertEquals("exactly one document is committed", 1, count("documents"))
        val stored = repository.listLibrary().single().document
        val loaded = repository.loadDocument(stored.id)
        assertNotNull("the committed document must be readable", loaded)
        loaded!!

        assertEquals(
            "source_text must equal the draft exactly, not merely match in length",
            text,
            loaded.first.sourceText,
        )
        assertEquals(
            "the stored word count must cover the whole text",
            wordCount(text),
            loaded.first.wordCount,
        )

        // Blocks must carry the same text, in order. Finding each block in the source
        // proves both that nothing was dropped and that the order is preserved.
        val blocks = loaded.second
        assertTrue("a large draft must produce many blocks", blocks.size > 100)
        var cursor = 0
        for (block in blocks) {
            val at = text.indexOf(block.text, cursor)
            assertTrue(
                "block ${block.ordinal} must appear in the source after position $cursor",
                at >= 0,
            )
            cursor = at + block.text.length
        }
        assertEquals(
            "every source paragraph must be stored",
            count("document_blocks"),
            blocks.size,
        )
    }

    /**
     * Leaving the editor writes the snapshot; reopening must restore the whole draft.
     * The snapshot is checked at its real location (noBackupFilesDir), which is the
     * check the diagnostic report performed against the wrong directory.
     */
    @Test
    fun aLargeDraftSurvivesLeaveAndReopenWithTheWholeText() {
        val text = largeDraft()
        openPasteEditor()
        compose.onNodeWithTag("import-text").performTextReplacement(text)
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("import-word-count").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitUntil(20_000) { viewModel().screen is Screen.Library }
        compose.waitForIdle()

        // The snapshot must exist at the real path, and it must hold the whole draft.
        assertTrue("the draft snapshot must be written to noBackupFilesDir", draftFile.exists())
        assertTrue("the snapshot must not be empty", draftFile.length() > 100_000)

        openPasteEditor()
        compose.waitUntil(20_000) { editorText().isNotEmpty() }
        compose.waitForIdle()

        val restored = editorText()
        assertEquals("the restored draft must not be truncated", text.length, restored.length)
        assertEquals(text, restored)
        assertEquals(text, viewModel().importDraft?.text)
        assertEquals("opening the editor must not write a document", 0, count("documents"))
    }
}
