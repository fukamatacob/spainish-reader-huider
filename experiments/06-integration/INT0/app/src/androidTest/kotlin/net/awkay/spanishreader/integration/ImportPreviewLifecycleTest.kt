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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Deterministic preview-lifecycle and retry regression tests for
 * ALPHA-IMPORT-EDITOR-01-CLOSEOUT (R02).
 *
 * Each test holds exactly one async boundary with a [CompletableDeferred], so the
 * ordering is explicit and there are no sleeps.
 */
@RunWith(AndroidJUnit4::class)
class ImportPreviewLifecycleTest {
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

    private fun readyWordCount(): Int {
        val preview = viewModel().importPreview as ImportPreview.Ready
        return preview.wordCount
    }

    /**
     * R02: a slow older parse must not publish over a newer one.
     *
     * The first parse is held, a newer edit is prepared and published, and only then is
     * the older parse released. The preview shown must remain the newer one, and the
     * older parse must not republish its word count.
     */
    @Test
    fun aDelayedOlderPreviewCannotOverwriteANewerOne() {
        openPasteEditor()

        // Preparation is serialized by a mutex, so this test holds the first parse
        // noncooperatively: it keeps the lock until released. Superseded requests must
        // then wait, and only the latest one may run next.
        val firstHold = CompletableDeferred<Unit>()
        val firstEntered = CompletableDeferred<Unit>()
        val entries = java.util.concurrent.atomic.AtomicInteger(0)
        val concurrent = java.util.concurrent.atomic.AtomicInteger(0)
        val maxConcurrent = java.util.concurrent.atomic.AtomicInteger(0)

        compose.runOnUiThread {
            viewModel().importTestSeams.beforePrepare = {
                val mine = entries.incrementAndGet()
                maxConcurrent.updateAndGet { maxOf(it, concurrent.incrementAndGet()) }
                try {
                    if (mine == 1) {
                        firstEntered.complete(Unit)
                        // NonCancellable: the obsolete parse is genuinely noncooperative
                        // and keeps holding the serialization lock until the test says so.
                        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                            firstHold.await()
                        }
                    }
                } finally {
                    concurrent.decrementAndGet()
                }
            }
        }

        // First parse: one word. It enters and is held.
        compose.onNodeWithTag("import-text").performTextReplacement("Uno")
        runBlocking { withTimeout(10_000) { firstEntered.await() } }

        // Several newer edits while the first parse still holds the lock. Each one
        // supersedes the previous request, so none of them may start yet.
        compose.onNodeWithTag("import-text").performTextReplacement("Uno dos")
        compose.onNodeWithTag("import-text").performTextReplacement("Uno dos tres")
        compose.onNodeWithTag("import-text").performTextReplacement("Uno dos tres cuatro")
        compose.onNodeWithTag("import-text").performTextReplacement("Uno dos tres cuatro cinco")
        compose.waitForIdle()

        assertEquals("only the held parse may have entered", 1, entries.get())
        assertEquals("preparations must never run in parallel", 1, maxConcurrent.get())

        // Release the obsolete parse. It finishes without publishing, then only the
        // latest pending request runs.
        firstHold.complete(Unit)
        compose.waitUntil(15_000) {
            (viewModel().importPreview as? ImportPreview.Ready)?.wordCount == 5
        }
        compose.waitForIdle()

        assertEquals(
            "only the latest queued request may run after the old one is released",
            2,
            entries.get(),
        )
        assertEquals("preparations must never run in parallel", 1, maxConcurrent.get())

        val settled = viewModel().importPreview
        assertTrue("the preview must be a ready state", settled is ImportPreview.Ready)
        assertEquals(5, (settled as ImportPreview.Ready).wordCount)
        assertNotEquals("the stale one-word result must not land", 1, settled.wordCount)
    }

    /**
     * R02: clearing the text must invalidate an outstanding parse.
     *
     * A held parse is released after the draft was cleared; it must not republish a
     * ready preview for text the user no longer has.
     */
    @Test
    fun clearingTheTextInvalidatesAnOutstandingPreview() {
        openPasteEditor()

        val hold = CompletableDeferred<Unit>()
        val entered = CompletableDeferred<Unit>()
        compose.runOnUiThread {
            viewModel().importTestSeams.beforePrepare = {
                entered.complete(Unit)
                hold.await()
            }
        }

        compose.onNodeWithTag("import-text").performTextReplacement("Texto que luego se borra.")
        runBlocking { withTimeout(10_000) { entered.await() } }

        compose.runOnUiThread { viewModel().clearImportText() }
        compose.waitForIdle()

        hold.complete(Unit)
        compose.waitForIdle()

        assertEquals("the draft must stay empty", "", viewModel().importDraft?.text)
        assertEquals(
            "a stale parse must not republish after a clear",
            ImportPreview.Empty,
            viewModel().importPreview,
        )
    }

    /**
     * R02: a transient storage failure must be retryable without editing.
     *
     * The write fails once. The text is still valid, so the editor must return to a
     * ready state and both actions must remain usable; the second attempt succeeds.
     */
    @Test
    fun aTransientWriteFailureCanBeRetriedWithoutEditing() {
        openPasteEditor()
        compose.onNodeWithTag("import-text").performTextReplacement("Texto válido que falla una vez.")
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("import-word-count").fetchSemanticsNodes().isNotEmpty()
        }

        var attempts = 0
        compose.runOnUiThread {
            viewModel().importTestSeams.beforeWrite = {
                attempts += 1
                if (attempts == 1) throw java.io.IOException("simulated storage failure")
            }
            viewModel().saveImportForLater()
        }

        compose.waitUntil(15_000) { !viewModel().importSaving }
        compose.waitForIdle()

        assertEquals("the failed attempt must write nothing", 0, count("documents"))
        assertTrue(
            "valid text must return to a retryable ready state, not a permanent error",
            viewModel().importPreview is ImportPreview.Ready,
        )
        assertEquals(
            "the draft must be unchanged after a transient failure",
            "Texto válido que falla una vez.",
            viewModel().importDraft?.text,
        )
        assertTrue(
            "the save action must be usable again",
            compose.onAllNodesWithTag("import-save-later").fetchSemanticsNodes().isNotEmpty(),
        )

        // Retry without touching the text.
        compose.onNodeWithTag("import-save-later").performClick()
        compose.waitUntil(15_000) { !viewModel().importSaving && viewModel().screen is Screen.Library }
        compose.waitForIdle()

        assertEquals("the retry must write exactly one document", 1, count("documents"))
        assertFalse(viewModel().importSaving)
    }

    companion object {
        private const val UI_DB = "import-preview-ui.db"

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
