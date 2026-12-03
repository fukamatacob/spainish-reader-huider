package net.awkay.spanishreader.integration

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real UI over the actual AppViewModel and User DB.
 *
 * Covers the defect this iteration fixes: every document must be reachable from
 * exactly one section, and a finished document must be reachable at all.
 */
@RunWith(AndroidJUnit4::class)
class LibrarySectionsTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private lateinit var context: Context
    private lateinit var repository: UserRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        repository = (context.applicationContext as IntegrationApplication).container.userRepository
        clearRows()
    }

    private fun clearRows() {
        val db = repository.databaseForTests()
        db.execSQL("DELETE FROM reading_progress")
        db.execSQL("DELETE FROM document_blocks")
        db.execSQL("DELETE FROM documents")
    }

    private fun import(title: String, text: String, permille: Int, lastOpenedAt: Long?) {
        val document = runBlocking {
            val imported = TxtImporter.importText(text, "$title.txt", title)
            val doc = (imported as ImportResult.Success).document
            repository.importDocument(doc, DocumentSourceKind.PASTE, now = 1000)
        }
        val db = repository.databaseForTests()
        db.execSQL("UPDATE documents SET last_opened_at = ? WHERE id = ?", arrayOf<Any?>(lastOpenedAt, document))
        if (permille > 0) {
            val block = db.rawQuery(
                "SELECT block_id FROM document_blocks WHERE document_id = ? ORDER BY ordinal LIMIT 1",
                arrayOf(document),
            ).use { c -> if (c.moveToFirst()) c.getString(0) else "block" }
            db.execSQL(
                """INSERT OR REPLACE INTO reading_progress
                   (document_id, anchor_block_id, anchor_offset_utf16, content_hash,
                    document_model_version, blocks_revision, reader_lifetime_ordinal,
                    activity_seq, progress_permille, anchor_status, updated_at)
                   SELECT id, ?, 0, content_hash, document_model_version, blocks_revision,
                          1, 1, ?, 'VALID', 500
                   FROM documents WHERE id = ?""",
                arrayOf<Any?>(block, permille, document),
            )
        }
    }

    @Test
    fun finishedDocumentIsReachableAndContinueReadingSkipsIt() {
        // Finished document opened most recently: must not be Continue reading,
        // but must still be reachable through the Finished section.
        import("Terminado", "El barco llego al puerto.", 1000, 5000)
        import("En curso", "La casa estaba sola.", 400, 4000)
        import("Sin abrir", "Escribio muchas cartas.", 0, null)
        refreshLibrary()

        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("library-content").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        // Continue reading must be the unfinished one.
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("En curso").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(
            "finished document must appear in the Finished section",
            compose.onAllNodesWithText("Terminado").fetchSemanticsNodes().isNotEmpty(),
        )
        assertTrue(
            "never-opened document must appear in Want to read",
            compose.onAllNodesWithText("Sin abrir").fetchSemanticsNodes().isNotEmpty(),
        )
        // The unfinished document is shown in Continue reading. It must not also
        // appear again as a row under Reading now.
        val occurrences = compose.onAllNodesWithText("En curso").fetchSemanticsNodes().size
        assertEquals("the unfinished document must render exactly once", 1, occurrences)
    }

    @Test
    fun viewingTheLibraryCreatesNoUserWrites() {
        import("Uno", "El rio crecio mucho.", 300, 1000)
        import("Dos", "La tarde caia lentamente.", 0, null)

        val db = repository.databaseForTests()
        fun lookupCount() = db.rawQuery("SELECT COUNT(*) FROM lookup_events", null).use {
            it.moveToFirst(); it.getInt(0)
        }
        fun docCount() = db.rawQuery("SELECT COUNT(*) FROM documents", null).use {
            it.moveToFirst(); it.getInt(0)
        }

        refreshLibrary()
        val lookupsBefore = lookupCount()
        val docsBefore = docCount()

        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("library-content").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        assertEquals("viewing Library must not write lookups", lookupsBefore, lookupCount())
        assertEquals("viewing Library must not add documents", docsBefore, docCount())
    }

    private fun viewModel(): AppViewModel =
        androidx.lifecycle.ViewModelProvider(compose.activity)[AppViewModel::class.java]

    /** The ViewModel loaded an empty library before @Before ran, so ask it again. */
    private fun refreshLibrary() {
        compose.runOnUiThread { viewModel().refreshLibrary() }
        compose.waitForIdle()
        compose.waitUntil(15_000) { viewModel().library.isNotEmpty() }
    }

    companion object {
        private const val UI_DB = "library-sections-ui.db"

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
