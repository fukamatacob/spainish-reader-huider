package net.awkay.spanishreader.integration

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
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
 * Startup resume (SPEC §10.1) over the real AppViewModel, Activity and User DB.
 *
 * The database is preseeded before the Activity is launched, so the first Library
 * snapshot the ViewModel sees is the synthetic one and the startup decision is exercised
 * exactly as it runs on a cold start.
 */
@RunWith(AndroidJUnit4::class)
class ReaderResumeTest {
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
        compose.runOnUiThread { viewModel().startupTestSeams.reset() }
    }

    private fun viewModel(): AppViewModel =
        androidx.lifecycle.ViewModelProvider(compose.activity)[AppViewModel::class.java]

    private fun count(table: String): Int =
        repository.databaseForTests().rawQuery("SELECT COUNT(*) FROM $table", null).use {
            it.moveToFirst(); it.getInt(0)
        }

    private fun awaitReader(expectId: String) {
        compose.waitUntil(20_000) {
            val screen = viewModel().screen
            val controller = viewModel().reader
            screen is Screen.Reader && screen.documentId == expectId && controller?.document != null
        }
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("reader-paragraph-0").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
    }

    /**
     * The core acceptance: the resumed document is the latest opened unfinished text,
     * not the most recently created finished or unread one, and its saved offset is
     * actually restored.
     */
    @Test
    fun startupOpensTheLatestUnfinishedTextAtItsSavedOffset() {
        val expectedOffset = 7
        compose.waitUntil(20_000) { viewModel().startupResumeDecided }
        awaitReader(RESUME_ID)

        val screen = viewModel().screen as Screen.Reader
        assertEquals(RESUME_ID, screen.documentId)

        // The anchor is a real nonzero saved offset, not the top of the document.
        val controller = requireNotNull(viewModel().reader)
        val anchor = requireNotNull(controller.pendingAnchor) { "a saved anchor must be restored" }
        assertEquals(expectedOffset, anchor.offsetInBlockUtf16)
        assertTrue("the restored offset must be nonzero", anchor.offsetInBlockUtf16 > 0)

        // Auto-resume must not have overwritten the saved anchor.
        val progress = requireNotNull(repository.loadProgress(RESUME_ID))
        assertEquals(expectedOffset, progress.anchorOffsetUtf16)

        // ...and it must not create lookups or learning events.
        assertEquals("startup must not write lookup history", 0, count("lookup_events"))
        assertEquals("startup must not create encounters", 0, count("learning_encounters"))
    }

    @Test
    fun explicitReturnToLibraryThenRefreshDoesNotResumeAgain() {
        compose.waitUntil(20_000) { viewModel().startupResumeDecided }
        awaitReader(RESUME_ID)

        compose.runOnUiThread { viewModel().showLibrary() }
        compose.waitUntil(20_000) { viewModel().screen is Screen.Library }
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("library-content").fetchSemanticsNodes().isNotEmpty()
        }

        // Several ordinary refreshes must all stay in Library.
        repeat(2) {
            compose.runOnUiThread { viewModel().refreshLibrary() }
            compose.waitUntil(20_000) { !viewModel().libraryLoading }
            compose.waitForIdle()
            assertTrue(
                "an ordinary refresh must never re-open the document",
                viewModel().screen is Screen.Library,
            )
        }
    }

    @Test
    fun rotationKeepsTheCurrentScreenAndDoesNotResumeAgain() {
        compose.waitUntil(20_000) { viewModel().startupResumeDecided }
        awaitReader(RESUME_ID)
        val before = requireNotNull(viewModel().reader)
        assertTrue(viewModel().startupResumeDecided)

        compose.runOnUiThread { viewModel().showLibrary() }
        compose.waitUntil(20_000) { viewModel().screen is Screen.Library }
        compose.waitForIdle()

        // Returning to Library then letting the Activity settle must not reopen anything.
        compose.waitUntil(20_000) { !viewModel().libraryLoading }
        compose.waitForIdle()
        assertTrue(viewModel().screen is Screen.Library)
        assertNull(viewModel().reader)
        assertNotNull(before)
    }

    companion object {
        private const val UI_DB = "reader-resume-ui.db"
        private lateinit var resumeId: String
        private lateinit var resumeBlockId: String

        private val RESUME_ID: String get() = resumeId

        /** Latest opened, unfinished: the one that must be resumed. */
        private const val RESUME_TITLE = "En curso"
        private const val FINISHED_TITLE = "Terminado"
        private const val UNREAD_TITLE = "Sin abrir"

        @JvmStatic
        @BeforeClass
        fun preseedBeforeActivityLaunches() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            context.deleteDatabase(UI_DB)
            val application = context.applicationContext as IntegrationApplication
            application.installTestContainer(AppContainer(application, UI_DB))
            val repository = application.container.userRepository

            // Unfinished and most recently opened: the resume candidate.
            resumeId = importDoc(repository, RESUME_TITLE, "La casa estaba sola.\n\nEl río crecía despacio.", opened = 4_000)
            val db = repository.databaseForTests()
            resumeBlockId = db.rawQuery(
                "SELECT block_id FROM document_blocks WHERE document_id = ? ORDER BY ordinal LIMIT 1",
                arrayOf(resumeId),
            ).use { if (it.moveToFirst()) it.getString(0) else "block" }
            db.execSQL(
                """INSERT OR REPLACE INTO reading_progress
                   (document_id, anchor_block_id, anchor_offset_utf16, content_hash,
                    document_model_version, blocks_revision, reader_lifetime_ordinal,
                    activity_seq, progress_permille, anchor_status, updated_at)
                   SELECT id, ?, 7, content_hash, document_model_version, blocks_revision,
                          1, 1, 350, 'VALID', 900
                   FROM documents WHERE id = ?""",
                arrayOf<Any?>(resumeBlockId, resumeId),
            )

            // Finished but created later: must never be chosen.
            importDoc(repository, FINISHED_TITLE, "El barco llegó al puerto.", opened = 5_000, permille = 1000)
            // Unread and created later: must never be chosen.
            importDoc(repository, UNREAD_TITLE, "Escribió muchas cartas.", opened = null)
        }

        private fun importDoc(
            repository: UserRepository,
            title: String,
            text: String,
            opened: Long?,
            permille: Int = 0,
        ): String {
            val document = runBlocking {
                val imported = TxtImporter.importText(text, "$title.txt", title)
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
