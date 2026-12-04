package net.awkay.spanishreader.integration

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
 * A slow first Library snapshot must not replace the user's screen once they have
 * entered search mode.
 *
 * The initial read is held through the existing startup seam before the Activity
 * composes, the user presses the real search button (no typing is needed: entering
 * search already consumes the decision), and only then is the snapshot released. The
 * snapshot settles with matching results and must still not open a Reader.
 */
@RunWith(AndroidJUnit4::class)
class LibrarySearchStartupTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private lateinit var repository: UserRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        repository = (context.applicationContext as IntegrationApplication).container.userRepository
    }

    @After
    fun tearDown() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        (context.applicationContext as IntegrationApplication).startupResumeSeams.reset()
    }

    private fun viewModel(): AppViewModel =
        androidx.lifecycle.ViewModelProvider(compose.activity)[AppViewModel::class.java]

    private fun count(table: String): Int =
        repository.databaseForTests().rawQuery("SELECT COUNT(*) FROM $table", null).use {
            it.moveToFirst(); it.getInt(0)
        }

    /**
     * Entering search consumes the startup decision before the snapshot settles; the
     * settled snapshot then produces matching results instead of opening a Reader.
     */
    @Test
    fun enteringSearchBeforeASlowSnapshotSettlesDoesNotResume() {
        // The seam is installed by @BeforeClass, so this is the ViewModel's own first
        // read: the only one allowed to decide the resume.
        runBlocking { withTimeout(15_000) { HOLD_ENTRY.await() } }

        // Enter search while the first snapshot is still in flight.
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("library-search-open").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("library-search-open").performClick()
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("library-search-field").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(
            "entering search must consume the startup decision",
            viewModel().startupResumeDecided,
        )

        // Release the held snapshot; it settles with the seeded candidate present.
        HOLD_RELEASE.complete(Unit)
        compose.waitUntil(20_000) { !viewModel().libraryLoading }
        compose.waitForIdle()

        // The delayed snapshot must not have taken over the screen.
        assertTrue("the user must stay in search", viewModel().librarySearchOpen)
        assertTrue("no Reader may be opened", viewModel().screen is Screen.Library)
        assertNull(viewModel().reader)

        // And the settled results are real and match the query.
        compose.onNodeWithTag("library-search-field").performTextReplacement("sol")
        compose.waitForIdle()
        compose.onNodeWithText("Cien años de soledad").assertExists()
        compose.onNodeWithText("Rayuela").assertDoesNotExist()

        assertEquals(0, count("lookup_events"))
        assertEquals(0, count("learning_encounters"))
    }

    companion object {
        private const val UI_DB = "library-search-startup-ui.db"

        private val HOLD_ENTRY = CompletableDeferred<Unit>()
        private val HOLD_RELEASE = CompletableDeferred<Unit>()

        @JvmStatic
        @BeforeClass
        fun preseedAndHoldFirstRead() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            context.deleteDatabase(UI_DB)
            val application = context.applicationContext as IntegrationApplication
            application.installTestContainer(AppContainer(application, UI_DB))
            // Hold the very first Library read, which is the one that may decide resume.
            application.startupResumeSeams.beforeInitialLibraryRead = {
                HOLD_ENTRY.complete(Unit)
                HOLD_RELEASE.await()
            }

            val repository = application.container.userRepository
            seed(repository, "Cien años de soledad", opened = 4_000, permille = 300)
            seed(repository, "Rayuela", opened = null)
        }

        private fun seed(
            repository: UserRepository,
            title: String,
            opened: Long?,
            permille: Int = 0,
        ) {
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
        }

        @JvmStatic
        @AfterClass
        fun tearDownClass() {
            // Never leave the process on a held read if the test failed early.
            HOLD_RELEASE.complete(Unit)
            val context = ApplicationProvider.getApplicationContext<Context>()
            val application = context.applicationContext as IntegrationApplication
            application.startupResumeSeams.reset()
            application.restoreProductionContainer()
            context.deleteDatabase(UI_DB)
        }
    }
}
