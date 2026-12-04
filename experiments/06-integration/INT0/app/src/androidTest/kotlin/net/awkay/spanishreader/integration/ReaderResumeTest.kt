package net.awkay.spanishreader.integration

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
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
import org.junit.Assert.assertSame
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

    /**
     * Waits until the Reader is loaded for [expectId]. It deliberately does not wait for
     * paragraph 0: after a real anchor restore that paragraph has scrolled away, and
     * waiting for it would contradict the behaviour under test.
     */
    private fun awaitReader(expectId: String) {
        compose.waitUntil(20_000) {
            val screen = viewModel().screen
            val controller = viewModel().reader
            screen is Screen.Reader && screen.documentId == expectId && controller?.document != null
        }
        compose.waitForIdle()
    }

    /**
     * The core acceptance: the resumed document is the latest opened unfinished text,
     * not the most recently created finished or unread one, and its saved offset is
     * actually restored.
     */
    @Test
    fun startupOpensTheLatestUnfinishedTextAndActuallyShowsTheSavedPosition() {
        compose.waitUntil(20_000) { viewModel().startupResumeDecided }
        awaitReader(RESUME_ID)

        val screen = viewModel().screen as Screen.Reader
        assertEquals(RESUME_ID, screen.documentId)

        // The saved position is a request until the Reader consumes it. Waiting for the
        // consumption is what distinguishes "asked to restore" from "restored".
        compose.waitUntil(20_000) { viewModel().reader?.pendingAnchor == null }
        compose.waitForIdle()

        // The target paragraph must be the one on screen, not merely composed somewhere
        // far below the fold. Its top must sit at/above the viewport and its body must be
        // visible: geometry, not just node existence.
        val targetTag = "reader-paragraph-$ANCHOR_PARAGRAPH"
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag(targetTag).fetchSemanticsNodes().isNotEmpty()
        }
        val root = compose.onNodeWithTag("reader-root").getUnclippedBoundsInRoot()
        val target = compose.onNodeWithTag(targetTag).getUnclippedBoundsInRoot()
        assertTrue(
            "the restored paragraph must be at the top of the viewport, was ${target.top} vs root ${root.top}",
            target.top <= root.top + VIEWPORT_TOP_TOLERANCE,
        )
        assertTrue(
            "the restored paragraph must be visible, not just composed",
            target.bottom > root.top,
        )

        // The first paragraph must have scrolled away: this is what makes the anchor
        // outside the initial viewport meaningful.
        compose.onNodeWithTag("reader-paragraph-0").assertDoesNotExist()

        // The stored block and offset are the ones the fixture saved, unchanged.
        val progress = requireNotNull(repository.loadProgress(RESUME_ID))
        assertEquals(ANCHOR_OFFSET, progress.anchorOffsetUtf16)
        assertEquals(resumeBlockId, progress.anchorBlockId)

        // ...and startup must not create lookups or learning events.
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
        compose.waitUntil(20_000) { viewModel().reader?.pendingAnchor == null }
        compose.waitForIdle()

        // A real configuration change: the Activity is recreated and the ViewModel must
        // survive it, keeping the Reader the user is in.
        val before = requireNotNull(viewModel().reader)
        val documentIdBefore = (viewModel().screen as Screen.Reader).documentId
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("reader-paragraph-$ANCHOR_PARAGRAPH")
                .fetchSemanticsNodes().isNotEmpty()
        }

        assertSame("the ViewModel must survive rotation", before, viewModel().reader)
        val after = viewModel().screen
        assertTrue("rotation must stay in the Reader", after is Screen.Reader)
        assertEquals(documentIdBefore, (after as Screen.Reader).documentId)
        // The startup decision is already consumed, so the recreated Activity cannot
        // trigger a second auto-open.
        assertTrue(viewModel().startupResumeDecided)

        // And leaving afterwards still does not resume, which proves nothing queued up
        // behind the recreation.
        compose.runOnUiThread { viewModel().showLibrary() }
        compose.waitUntil(20_000) { viewModel().screen is Screen.Library }
        compose.waitUntil(20_000) { !viewModel().libraryLoading }
        compose.waitForIdle()
        assertTrue(viewModel().screen is Screen.Library)
        assertNull(viewModel().reader)
    }

    companion object {
        private const val UI_DB = "reader-resume-ui.db"
        private lateinit var resumeId: String
        private lateinit var resumeBlockId: String

        private val RESUME_ID: String get() = resumeId

        /** Latest opened, unfinished: the one that must be resumed. */
        /**
         * Paragraph index the saved anchor points at. Chosen so that at least a full
         * screen of text precedes it and it cannot be in the initial viewport.
         */
        /**
         * A restored line may sit slightly below the very top of the list because the
         * title row precedes the paragraphs. This bounds that offset without accepting a
         * different paragraph as "restored".
         */
        private val VIEWPORT_TOP_TOLERANCE = 240.dp

        private const val ANCHOR_PARAGRAPH = 12
        private const val ANCHOR_OFFSET = 9

        /**
         * A long document: 30 paragraphs, all distinct, so a rendered paragraph is
         * unambiguous and the saved anchor is far below the fold.
         */
        private val LONG_TEXT: String = (0 until 30).joinToString("\n\n") { i ->
            "Párrafo número $i sobre la casa y el río que crecía despacio por la tarde."
        }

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

            // Unfinished and most recently opened: the resume candidate. It is long
            // enough that the saved anchor is well outside the initial viewport, so the
            // test can tell a real restore from "paragraph 0 happens to be visible".
            resumeId = importDoc(repository, RESUME_TITLE, LONG_TEXT, opened = 4_000)
            val db = repository.databaseForTests()
            resumeBlockId = db.rawQuery(
                "SELECT block_id FROM document_blocks WHERE document_id = ? AND ordinal = ? LIMIT 1",
                arrayOf(resumeId, ANCHOR_PARAGRAPH.toString()),
            ).use { if (it.moveToFirst()) it.getString(0) else "block" }
            db.execSQL(
                """INSERT OR REPLACE INTO reading_progress
                   (document_id, anchor_block_id, anchor_offset_utf16, content_hash,
                    document_model_version, blocks_revision, reader_lifetime_ordinal,
                    activity_seq, progress_permille, anchor_status, updated_at)
                   SELECT id, ?, ?, content_hash, document_model_version, blocks_revision,
                          1, 1, 750, 'VALID', 900
                   FROM documents WHERE id = ?""",
                arrayOf<Any?>(resumeBlockId, ANCHOR_OFFSET, resumeId),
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
