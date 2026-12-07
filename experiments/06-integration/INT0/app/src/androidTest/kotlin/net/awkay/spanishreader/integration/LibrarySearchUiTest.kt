package net.awkay.spanishreader.integration

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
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
 * Focused real-UI test for the compact Library search.
 *
 * The library is preseeded before the Activity launches, so the first snapshot is the
 * synthetic one and the startup resume cannot race the assertions. Documents cover all
 * three sections: started, unread and finished.
 */
@RunWith(AndroidJUnit4::class)
class LibrarySearchUiTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private lateinit var repository: UserRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        repository = (context.applicationContext as IntegrationApplication).container.userRepository
        // The Activity composes before @Before, so an auto-resume may have opened the
        // seeded candidate. Return home; search itself is what this test exercises.
        compose.runOnUiThread { viewModel().showLibrary() }
        compose.waitUntil(20_000) {
            val vm = viewModel()
            vm.screen is Screen.Library && vm.reader == null && !vm.libraryLoading && vm.importDraftRestored
        }
        compose.waitForIdle()
    }

    private fun viewModel(): AppViewModel =
        androidx.lifecycle.ViewModelProvider(compose.activity)[AppViewModel::class.java]

    private fun count(table: String): Int =
        repository.databaseForTests().rawQuery("SELECT COUNT(*) FROM $table", null).use {
            it.moveToFirst(); it.getInt(0)
        }

    private fun openSearch() {
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("library-search-open").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("library-search-open").performClick()
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("library-search-field").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
    }

    private fun searchFor(query: String) {
        compose.onNodeWithTag("library-search-field").performTextReplacement(query)
        compose.waitForIdle()
    }

    /**
     * Search reaches finished and unread documents, shows no unrelated rows, opens the
     * correct document, keeps the query across the Reader roundtrip and restores home on
     * close.
     */
    @Test
    fun searchFindsAcrossSectionsOpensTheRightDocumentAndRestoresHome() {
        openSearch()

        // "sol" is only in the unread title, "perros" only in the finished one.
        searchFor("sol")
        compose.onNodeWithText(FINISHED_TITLE).assertDoesNotExist()
        compose.onNodeWithText(UNREAD_TITLE).assertExists()

        searchFor("perros")
        compose.onNodeWithText(UNREAD_TITLE).assertDoesNotExist()
        compose.onNodeWithText(STARTED_TITLE).assertDoesNotExist()
        compose.onNodeWithText(FINISHED_TITLE).assertExists()

        // A query matching both a started and an unread title shows exactly those two.
        searchFor("de")
        compose.onNodeWithText(FINISHED_TITLE).assertDoesNotExist()
        compose.onNodeWithText(STARTED_TITLE).assertExists()
        compose.onNodeWithText(UNREAD_TITLE).assertExists()
        compose.onNodeWithText(UNRELATED_TITLE).assertDoesNotExist()

        // Open the unread hit by its own row, not by a coincidental match.
        searchFor("sol")
        compose.onNodeWithText(UNREAD_TITLE).performClick()
        compose.waitUntil(20_000) { viewModel().screen is Screen.Reader }
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("reader-paragraph-0").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        assertEquals(UNREAD_ID, (viewModel().screen as Screen.Reader).documentId)

        // Returning keeps the active query and the same filtered results.
        compose.runOnUiThread { viewModel().showLibrary() }
        compose.waitUntil(20_000) { viewModel().screen is Screen.Library }
        compose.waitUntil(20_000) { !viewModel().libraryLoading }
        compose.waitForIdle()
        assertTrue("search mode must survive the Reader roundtrip", viewModel().librarySearchOpen)
        assertEquals("sol", viewModel().librarySearchQuery)
        compose.onNodeWithText(UNREAD_TITLE).assertExists()
        compose.onNodeWithText(FINISHED_TITLE).assertDoesNotExist()

        // Closing restores the exact home sections.
        compose.onNodeWithTag("library-search-close").performClick()
        compose.waitForIdle()
        assertTrue(!viewModel().librarySearchOpen)
        assertEquals("", viewModel().librarySearchQuery)
        compose.waitUntil(20_000) {
            compose.onAllNodesWithText("Add a text").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(FINISHED_TITLE).assertExists()
        compose.onNodeWithText(UNREAD_TITLE).assertExists()
        compose.onNodeWithText(UNRELATED_TITLE).assertExists()
    }

    /**
     * Search is read-only: it must not change progress, history, encounters or recency.
     */
    @Test
    fun searchingAndClearingChangesNoUserData() {
        val before = snapshot()
        openSearch()
        searchFor("a")
        searchFor("sol")
        searchFor("perros")
        compose.onNodeWithTag("library-search-close").performClick()
        compose.waitForIdle()
        val after = snapshot()

        assertEquals("search must not change progress", before.progress, after.progress)
        assertEquals("search must not write lookups", before.lookups, after.lookups)
        assertEquals("search must not create encounters", before.encounters, after.encounters)
        assertEquals("search must not touch recency", before.recency, after.recency)
        assertEquals("search must not add or remove documents", before.documents, after.documents)
    }

    /** No results is a distinct message, not the confirmed-empty-library text. */
    @Test
    fun noResultsIsDistinctFromTheEmptyLibraryMessage() {
        openSearch()
        searchFor("zzzz-no-such-title")
        compose.waitForIdle()

        compose.onNodeWithTag("library-search-empty").assertExists()
        compose.onNodeWithTag("library-empty").assertDoesNotExist()
        compose.onNodeWithTag("library-loading").assertDoesNotExist()
        assertEquals(0, count("lookup_events"))
    }

    /**
     * R02: a blank query is not a search.
     *
     * Opening search shows the field, and below it the exact home sections; typing then
     * erasing (including whitespace) returns to those sections with the field still open.
     */
    @Test
    fun aBlankQueryShowsTheHomeSectionsWithTheFieldStillOpen() {
        openSearch()
        compose.waitForIdle()

        // The field stays visible and the home sections are rendered underneath it.
        compose.onNodeWithTag("library-search-field").assertExists()
        compose.waitUntil(20_000) {
            compose.onAllNodesWithText("Add a text").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(STARTED_TITLE).assertExists()
        compose.onNodeWithText(UNREAD_TITLE).assertExists()
        compose.onNodeWithText(FINISHED_TITLE).assertExists()
        compose.onNodeWithText(UNRELATED_TITLE).assertExists()
        compose.onNodeWithText("Paste text").assertExists()
        compose.onNodeWithText("Import file").assertExists()
        compose.onNodeWithTag("library-search-hint").assertDoesNotExist()
        compose.onNodeWithTag("library-search-empty").assertDoesNotExist()

        // A real query replaces the sections with the flat result list...
        searchFor("sol")
        compose.onNodeWithText(UNREAD_TITLE).assertExists()
        compose.onNodeWithText(STARTED_TITLE).assertDoesNotExist()
        compose.onNodeWithText("Add a text").assertDoesNotExist()

        // ...and erasing it, including whitespace only, brings the sections back.
        searchFor("")
        compose.waitUntil(20_000) {
            compose.onAllNodesWithText("Add a text").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(STARTED_TITLE).assertExists()
        compose.onNodeWithTag("library-search-field").assertExists()

        searchFor("   ")
        compose.waitForIdle()
        compose.onNodeWithText(STARTED_TITLE).assertExists()
        compose.onNodeWithText("Add a text").assertExists()
        compose.onNodeWithTag("library-search-field").assertExists()
        assertTrue("the field must remain open", viewModel().librarySearchOpen)
    }

    /**
     * R03: a refresh failure keeps the last good results and shows its own error.
     *
     * The failure is real: the test-only hook throws inside the Library read, so the
     * production [LibraryLoader] error path runs rather than a hand-built state.
     */
    @Test
    fun aRefreshFailureKeepsTheLastResultsAndShowsItsOwnError() {
        openSearch()
        searchFor("sol")
        compose.waitForIdle()
        compose.onNodeWithText(UNREAD_TITLE).assertExists()
        val resultsBefore = viewModel().librarySearch.results.map { it.document.id }
        assertEquals(1, resultsBefore.size)

        // Fail the next read through the real loader.
        val seams = (compose.activity.application as IntegrationApplication).startupResumeSeams
        seams.beforeEveryLibraryRead = { throw java.io.IOException("simulated read failure") }
        compose.runOnUiThread { viewModel().refreshLibrary() }
        compose.waitUntil(20_000) { viewModel().libraryError != null }
        compose.waitForIdle()

        // The error is shown, and the last good results are NOT replaced.
        compose.onNodeWithTag("library-search-error").assertExists()
        compose.onNodeWithText(UNREAD_TITLE).assertExists()
        compose.onNodeWithTag("library-search-empty").assertDoesNotExist()
        assertEquals(
            "the last good results must survive a refresh failure",
            resultsBefore,
            viewModel().librarySearch.results.map { it.document.id },
        )
        assertEquals("the query must be kept", "sol", viewModel().librarySearchQuery)

        // Clearing the error restores a normal search view again.
        seams.reset()
        compose.runOnUiThread { viewModel().refreshLibrary() }
        compose.waitUntil(20_000) { viewModel().libraryError == null }
        compose.waitForIdle()
        compose.onNodeWithTag("library-search-error").assertDoesNotExist()
        compose.onNodeWithText(UNREAD_TITLE).assertExists()
    }

    @Test
    fun archiveContinueExcludesSearchAndFreshResumeThenExplicitOpenAndRestore() {
        val original = repository.listLibrary().first { it.document.title == STARTED_TITLE }
        fun awaitArchive(archived: Boolean) {
            compose.waitUntil(15_000) {
                val item = viewModel().library.firstOrNull { it.document.id == original.document.id }
                item != null && (item.document.archivedAt != null) == archived
            }
        }

        compose.onNodeWithTag("library-overflow-continue").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("library-archive-item").performClick()
        awaitArchive(true)
        assertTrue(repository.listLibrary().none { it.document.id == original.document.id })

        compose.runOnUiThread { viewModel().openLibrarySearch(); viewModel().updateLibrarySearchQuery(STARTED_TITLE) }
        compose.waitUntil(15_000) { viewModel().librarySearch.results.isEmpty() }
        compose.runOnUiThread { viewModel().closeLibrarySearch() }
        val store = androidx.lifecycle.ViewModelStore()
        try {
            val application = ApplicationProvider.getApplicationContext<IntegrationApplication>()
            lateinit var fresh: AppViewModel
            compose.runOnUiThread {
                fresh = androidx.lifecycle.ViewModelProvider(
                    store, androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.getInstance(application),
                )[AppViewModel::class.java]
            }
            compose.waitUntil(15_000) { fresh.startupResumeDecided }
            assertTrue(fresh.screen is Screen.Library)
        } finally {
            compose.runOnUiThread { store.clear() }
        }

        compose.onNodeWithTag("library-archive-toggle").performScrollTo().performClick()
        compose.onNodeWithText(STARTED_TITLE).performScrollTo().performClick()
        compose.waitUntil(15_000) { (viewModel().screen as? Screen.Reader)?.documentId == original.document.id }
        assertTrue(repository.listLibrary().none { it.document.id == original.document.id })
        compose.runOnUiThread { viewModel().showLibrary() }
        compose.waitUntil(15_000) { viewModel().screen is Screen.Library && !viewModel().libraryLoading }
        val toggle = compose.onNodeWithTag("library-archive-toggle").performScrollTo()
        if (compose.onAllNodesWithText(STARTED_TITLE).fetchSemanticsNodes().isEmpty()) toggle.performClick()
        compose.onNodeWithTag("library-overflow-" + original.document.id).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("library-restore-item").performClick()
        awaitArchive(false)
        assertTrue(viewModel().screen is Screen.Library)
        assertEquals(original.progress, repository.listLibrary().first { it.document.id == original.document.id }.progress)
    }

    @Test
    fun confirmsPermanentDeleteByNameCancelsSafelyAndSkipsDocumentOnRestart() {
        val original = repository.listLibrary().first { it.document.title == STARTED_TITLE }
        fun openConfirm() {
            compose.onNodeWithTag("library-overflow-continue").performClick()
            compose.waitForIdle()
            compose.onNodeWithTag("library-delete-item").performClick()
            compose.onNodeWithText("Delete “$STARTED_TITLE”?").assertExists()
        }
        openConfirm()
        compose.onNodeWithTag("library-delete-cancel").performClick()
        assertEquals(original.document.id, repository.listLibrary().first { it.document.title == STARTED_TITLE }.document.id)
        openConfirm()
        compose.onNodeWithTag("library-delete-confirm").performClick()
        compose.waitUntil(15_000) {
            viewModel().library.none { it.document.id == original.document.id } && !viewModel().libraryLoading
        }
        assertTrue(repository.listLibrary(includeArchived = true).none { it.document.id == original.document.id })
        assertNull(repository.loadDocument(original.document.id))
        assertEquals(original.progress, repository.loadProgress(original.document.id))
        compose.runOnUiThread { viewModel().openLibrarySearch(); viewModel().updateLibrarySearchQuery(STARTED_TITLE) }
        compose.waitUntil(15_000) { viewModel().librarySearch.results.isEmpty() }
        val store = androidx.lifecycle.ViewModelStore()
        try {
            val application = ApplicationProvider.getApplicationContext<IntegrationApplication>()
            lateinit var fresh: AppViewModel
            compose.runOnUiThread {
                fresh = androidx.lifecycle.ViewModelProvider(
                    store, androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.getInstance(application),
                )[AppViewModel::class.java]
            }
            compose.waitUntil(15_000) { fresh.startupResumeDecided }
            assertTrue(fresh.screen is Screen.Library)
            assertTrue(fresh.library.none { it.document.id == original.document.id })
        } finally {
            compose.runOnUiThread { store.clear() }
        }
    }

    private data class Snapshot(
        val progress: List<String>,
        val lookups: Int,
        val encounters: Int,
        val recency: List<String>,
        val documents: Int,
    )

    private fun snapshot(): Snapshot {
        val db = repository.databaseForTests()
        fun rows(sql: String) = db.rawQuery(sql, null).use { c ->
            buildList { while (c.moveToNext()) add((0 until c.columnCount).joinToString("|") { c.getString(it) ?: "<null>" }) }
        }
        return Snapshot(
            progress = rows("SELECT document_id, anchor_block_id, anchor_offset_utf16, progress_permille, activity_seq, updated_at FROM reading_progress ORDER BY document_id"),
            lookups = db.rawQuery("SELECT COUNT(*) FROM lookup_events", null).use { it.moveToFirst(); it.getInt(0) },
            encounters = db.rawQuery("SELECT COUNT(*) FROM learning_encounters", null).use { it.moveToFirst(); it.getInt(0) },
            recency = rows("SELECT id, last_opened_at, updated_at FROM documents ORDER BY id"),
            documents = db.rawQuery("SELECT COUNT(*) FROM documents", null).use { it.moveToFirst(); it.getInt(0) },
        )
    }

    companion object {
        private const val UI_DB = "library-search-ui.db"

        private const val STARTED_TITLE = "La casa de los espíritus"
        private const val UNREAD_TITLE = "Cien años de soledad"
        private const val FINISHED_TITLE = "La ciudad y los perros"
        private const val UNRELATED_TITLE = "Rayuela"

        private lateinit var UNREAD_ID: String

        @JvmStatic
        @BeforeClass
        fun preseedBeforeActivityLaunches() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            context.deleteDatabase(UI_DB)
            val application = context.applicationContext as IntegrationApplication
            application.installTestContainer(AppContainer(application, UI_DB))
            val repository = application.container.userRepository

            seed(repository, STARTED_TITLE, opened = 5_000, permille = 400)
            UNREAD_ID = seed(repository, UNREAD_TITLE, opened = null)
            seed(repository, FINISHED_TITLE, opened = 4_000, permille = 1000)
            seed(repository, UNRELATED_TITLE, opened = null)
        }

        private fun seed(
            repository: UserRepository,
            title: String,
            opened: Long?,
            permille: Int = 0,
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
