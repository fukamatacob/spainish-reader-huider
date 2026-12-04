package net.awkay.spanishreader.integration

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollToNode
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * One focused real-UI scenario for renaming from the Library.
 *
 * The library is preseeded before the Activity launches. Documents are chosen so the
 * Continue card, a home row and a search result all expose the same overflow action.
 */
@RunWith(AndroidJUnit4::class)
class LibraryRenameUiTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private lateinit var repository: UserRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        repository = (context.applicationContext as IntegrationApplication).container.userRepository
        // Tests share one seeded library, so an earlier rename must not leak into the
        // next one. This restores the fixture title through the same repository path.
        if (seeded) {
            runBlocking { repository.renameDocument(otherId, OTHER_TITLE) }
        }
        // A dialog left bound by a previous test would swallow the next overflow tap.
        compose.runOnUiThread { viewModel().dismissRename() }
        // The Activity composes before @Before, so an auto-resume may have opened the
        // seeded candidate. Return home and refresh so the restored title is the one the
        // screen shows; renaming is what this test exercises.
        compose.runOnUiThread {
            // Search mode is ViewModel state and would otherwise leak in from a previous
            // test, hiding the home rows this scenario asserts on.
            viewModel().closeLibrarySearch()
            viewModel().showLibrary()
            viewModel().refreshLibrary()
        }
        compose.waitUntil(20_000) { !viewModel().libraryLoading }
        compose.waitForIdle()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            compose.onAllNodesWithText(OTHER_TITLE, useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
    }

    /**
     * Leaves the app on a clean Library for the next test.
     *
     * Tests share one Activity and ViewModel, so a Reader left open or a dialog left
     * bound would otherwise leak across cases.
     */
    @After
    fun leaveCleanLibrary() {
        compose.runOnUiThread {
            val vm = viewModel()
            vm.dismissRename()
            vm.closeLibrarySearch()
            vm.showLibrary()
        }
        // `showLibrary` closes the Reader asynchronously, so wait for it before the next
        // test starts: a still-open Reader would hide the Library rows.
        compose.waitUntil(20_000) {
            val vm = viewModel()
            vm.screen is Screen.Library && !vm.libraryLoading && vm.renameTarget == null
        }
        compose.waitForIdle()
    }

    private fun viewModel(): AppViewModel =
        androidx.lifecycle.ViewModelProvider(compose.activity)[AppViewModel::class.java]

    /**
     * Opens the rename dialog from one row's overflow.
     *
     * The overflow is a real clickable node tagged by document id, so it is addressed
     * directly; the surrounding row's open gesture is a different node.
     */
    private fun openRenameFrom(tag: String) {
        // The fixture library holds two short documents, so the row is always composed.
        compose.waitUntil(20_000) { viewModel().library.isNotEmpty() }
        compose.waitForIdle()
        // The Continue card is rendered instead of a plain row, so its overflow carries
        // the dedicated "continue" tag. Resolve which one applies to this document.
        val resolvedTag = tagFor(viewModel().library, tag.removePrefix("library-overflow-"))
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag(resolvedTag).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag(resolvedTag).performClick()
        compose.waitForIdle()
        // The overflow only opens the menu; the dialog appears after Rename is chosen.
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("library-rename-item").fetchSemanticsNodes().isNotEmpty()
        }
        // The menu item lives in a popup, which Compose exposes in a separate root; the
        // merged search can miss it, so it is addressed directly.
        compose.onAllNodesWithTag("library-rename-item").onFirst().performClick()
        compose.waitUntil(20_000) { viewModel().renameTarget != null }
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("rename-field").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
    }

    /** The overflow tag actually rendered for [documentId] in this projection. */
    private fun tagFor(library: List<net.awkay.spanishreader.integration.core.userdb.LibraryItem>, documentId: String): String {
        val projection = LibraryProjection.from(library)
        return if (projection.continueReading?.document?.id == documentId) {
            "library-overflow-continue"
        } else {
            "library-overflow-$documentId"
        }
    }

    private fun typeTitle(title: String) {
        compose.onNodeWithTag("rename-field").performTextReplacement(title)
        compose.waitForIdle()
    }

    private fun shownTitles(): List<String> =
        repository.listLibrary().map { it.document.title }

    /** The Continue card's overflow opens the same dialog, bound to the right document. */
    @Test
    fun continueCardOverflowTargetsTheContinueDocument() {
        openRenameFrom("library-overflow-continue")
        // The dialog is seeded from the Continue document, not from position or title.
        assertEquals(CONTINUE_TITLE, viewModel().renameDraft)
        assertEquals(continueId, viewModel().renameTarget?.documentId)
        assertTrue("the dialog must be bound by id", viewModel().renameTarget != null)
    }

    /**
     * The whole scenario: cancel and invalid leave data untouched; a real save changes
     * the displayed title and search membership while keeping the same id and progress.
     */
    @Test
    fun renameChangesTheTitleOnlyKeepsIdentityAndSearchMembership() {
        val progressBefore = repository.listLibrary().first { it.document.id == otherId }.progress
        val lookupBefore = count("lookup_events")

        // Cancel: nothing is written and the stored title is unchanged.
        openRenameFrom("library-overflow-$otherId")
        typeTitle("Descartado")
        compose.onNodeWithTag("rename-cancel").performClick()
        compose.waitUntil(20_000) { viewModel().renameTarget == null }
        compose.waitForIdle()
        assertEquals(OTHER_TITLE, titleOf(otherId))

        // Invalid: Save is disabled and the actionable error is shown.
        openRenameFrom("library-overflow-$otherId")
        typeTitle("   ")
        compose.onNodeWithTag("rename-save").assertIsNotEnabled()
        compose.onNodeWithTag("rename-error").assertExists()
        compose.onNodeWithTag("rename-cancel").performClick()
        compose.waitUntil(20_000) { viewModel().renameTarget == null }
        compose.waitForIdle()
        assertEquals(OTHER_TITLE, titleOf(otherId))

        // A real rename: Save closes, the list refreshes and the same row changes title.
        openRenameFrom("library-overflow-$otherId")
        typeTitle(RENAMED_TITLE)
        compose.onNodeWithTag("rename-save").performClick()
        compose.waitUntil(20_000) { viewModel().renameTarget == null && !viewModel().libraryLoading }
        compose.waitForIdle()

        assertEquals(RENAMED_TITLE, titleOf(otherId))
        assertEquals("the progress row must be untouched", progressBefore, repository.listLibrary().first { it.document.id == otherId }.progress)
        assertEquals("no lookup may be written by a rename", lookupBefore, count("lookup_events"))
        // The published Library state the screen renders must carry the new title; this
        // is what makes the refresh authoritative rather than a stale local cache.
        compose.waitUntil(20_000) {
            viewModel().library.any { it.document.id == otherId && it.document.title == RENAMED_TITLE }
        }
        compose.waitUntil(20_000) {
            compose.onAllNodesWithText(RENAMED_TITLE, useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(OTHER_TITLE, useUnmergedTree = true).assertDoesNotExist()
        assertTrue("the rename must target exactly one row", shownTitles().count { it == RENAMED_TITLE } == 1)

        // Reopening the renamed document keeps the same id and shows its new title.
        compose.runOnUiThread { viewModel().openDocument(otherId) }
        compose.waitUntil(20_000) { viewModel().screen is Screen.Reader }
        compose.waitForIdle()
        assertEquals(otherId, (viewModel().screen as Screen.Reader).documentId)
        assertEquals(RENAMED_TITLE, repository.loadDocument(otherId)!!.first.title)
    }

    /** Renaming from a search result updates membership without touching the query. */
    @Test
    fun renamingFromSearchUpdatesMembershipAndKeepsTheQuery() {
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("library-search-open").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("library-search-open").performClick()
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("library-search-field").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("library-search-field").performTextReplacement(SEARCH_QUERY)
        compose.waitForIdle()
        compose.onNodeWithText(OTHER_TITLE, useUnmergedTree = true).assertExists()

        openRenameFrom("library-overflow-$otherId")
        typeTitle("Título sin la palabra")
        compose.onNodeWithTag("rename-save").performClick()
        compose.waitUntil(20_000) { viewModel().renameTarget == null && !viewModel().libraryLoading }
        compose.waitForIdle()

        assertEquals("the query must be untouched", SEARCH_QUERY, viewModel().librarySearchQuery)
        // The renamed row no longer matches, so it leaves the result list, but the
        // document itself still exists and keeps its id.
        compose.onNodeWithText(OTHER_TITLE, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("library-search-empty").assertExists()
        assertEquals("Título sin la palabra", titleOf(otherId))
    }

    /** Tapping the row still opens the Reader; the overflow never does. */
    @Test
    fun tappingTheRowOpensTheReaderButTheOverflowDoesNot() {
        val target = viewModel().library.first { it.document.id == otherId }
        openRenameFrom("library-overflow-$otherId")
        // While the dialog is open the Reader must not have been opened by the overflow.
        assertTrue("overflow must not open the Reader", viewModel().screen is Screen.Library)
        compose.onNodeWithTag("rename-cancel").performClick()
        compose.waitUntil(20_000) { viewModel().renameTarget == null }
        compose.waitForIdle()

        // Tap the row itself, not the overflow. The Continue card and a plain row expose
        // the title differently, so the title node is used rather than a row label.
        compose.onNodeWithText(target.document.title, useUnmergedTree = true).performClick()
        compose.waitUntil(20_000) { viewModel().screen is Screen.Reader }
        compose.waitForIdle()
        assertEquals(otherId, (viewModel().screen as Screen.Reader).documentId)
        assertNull(viewModel().renameTarget)
    }

    private fun titleOf(id: String): String = repository.loadDocument(id)!!.first.title

    private fun count(table: String): Int =
        repository.databaseForTests().rawQuery("SELECT COUNT(*) FROM $table", null).use {
            it.moveToFirst(); it.getInt(0)
        }

    companion object {
        private const val UI_DB = "library-rename-ui.db"
        private const val CONTINUE_TITLE = "La casa de los espíritus"
        private const val OTHER_TITLE = "Cien años de soledad"
        private const val RENAMED_TITLE = "Cien años de soledad (nuevo)"
        private const val SEARCH_QUERY = "sol"

        private var seeded = false
        private lateinit var continueId: String
        private lateinit var otherId: String

        @JvmStatic
        @BeforeClass
        fun preseedBeforeActivityLaunches() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            context.deleteDatabase(UI_DB)
            val application = context.applicationContext as IntegrationApplication
            application.installTestContainer(AppContainer(application, UI_DB))
            val repository = application.container.userRepository

            continueId = seed(repository, CONTINUE_TITLE, opened = 9_000, permille = 400)
            otherId = seed(repository, OTHER_TITLE, opened = 300, permille = 250)
            seeded = true
        }

        private fun seed(
            repository: UserRepository,
            title: String,
            opened: Long?,
            permille: Int,
        ): String {
            val document = runBlocking {
                val imported = TxtImporter.importText(
                    "Párrafo uno de $title.\n\nPárrafo dos de $title.",
                    "$title.txt",
                    title,
                )
                val doc = (imported as ImportResult.Success).document
                repository.importDocument(doc, DocumentSourceKind.PASTE, now = 1_000)
            }
            val db = repository.databaseForTests()
            db.execSQL("UPDATE documents SET last_opened_at = ? WHERE id = ?", arrayOf<Any?>(opened, document))
            if (permille > 0) {
                val block = db.rawQuery(
                    "SELECT block_id FROM document_blocks WHERE document_id = ? ORDER BY ordinal LIMIT 1",
                    arrayOf(document),
                ).use { if (it.moveToFirst()) it.getString(0) else "block" }
                db.execSQL(
                    """INSERT OR REPLACE INTO reading_progress
                       (document_id, anchor_block_id, anchor_offset_utf16, content_hash,
                        document_model_version, blocks_revision, reader_lifetime_ordinal,
                        activity_seq, progress_permille, anchor_status, updated_at)
                       SELECT id, ?, 0, content_hash, document_model_version, blocks_revision,
                              1, 1, ?, 'VALID', 900
                       FROM documents WHERE id = ?""",
                    arrayOf<Any?>(block, permille, document),
                )
            }
            return document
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
