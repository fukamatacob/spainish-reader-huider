package net.awkay.spanishreader.integration

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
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
        // The Activity composes before @Before runs, so its one-shot startup resume may
        // legitimately have opened a document left behind by the previous test in this
        // class. These tests need a fresh empty Library, so undo that and let the empty
        // snapshot settle. This adapts the fixture only; the resume behaviour is covered
        // by ReaderResumeTest.
        compose.runOnUiThread { viewModel().showLibrary() }
        compose.waitForIdle()
    }

    private fun clearRows() {
        val db = repository.databaseForTests()
        db.execSQL("DELETE FROM reading_progress")
        db.execSQL("DELETE FROM document_blocks")
        db.execSQL("DELETE FROM documents")
    }

    private fun import(
        title: String, text: String, permille: Int, lastOpenedAt: Long?,
        sourceName: String = "$title.txt", kind: DocumentSourceKind = DocumentSourceKind.PASTE,
    ) {
        val document = runBlocking {
            val imported = TxtImporter.importText(text, sourceName, title)
            val doc = (imported as ImportResult.Success).document
            repository.importDocument(doc, kind, now = 1000)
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
        // The unfinished document must sit INSIDE the continue card, not merely be
        // present somewhere on the screen. Assert the card exists and that the title
        // is a descendant of the node carrying the continue-card tag.
        compose.onNodeWithTag("continue-card").assertExists()
        val insideCard = hasAnyAncestor(hasTestTag("continue-card"))
        compose.onNode(insideCard and hasText("En curso"), useUnmergedTree = true).assertExists()
        compose.onNode(insideCard and hasText("Terminado"), useUnmergedTree = true).assertDoesNotExist()

        // The finished document is reachable and actually opens: clicking it must
        // navigate to the Reader, which is the behaviour that makes it "available".
        compose.onAllNodesWithText("Terminado").onFirst().performScrollTo().performClick()
        compose.waitUntil(15_000) {
            viewModel().screen is Screen.Reader
        }
        compose.waitForIdle()
        assertTrue(
            "clicking a finished document must open the Reader",
            viewModel().screen is Screen.Reader,
        )
    }

    @Test
    fun editorialLibraryUsesActualSourcesAndKeepsQueueReachable() {
        import("Un fin de semana en Madrid", "Viajamos en tren por primera vez.", 420, 6000)
        import("La Fórmula 1 en 2027", "Los equipos esperan cambios en las reglas.", 650, 4000, "Web · example.org")
        import("El principito", "El viajero visitó otro planeta.", 280, 3000, "principito.txt", DocumentSourceKind.TXT)
        import("El café de la esquina", "Pide una taza de café con leche.", 120, 2000, "AI generated text")
        import("La historia del fútbol", "Los primeros equipos jugaban en el parque.", 0, null)
        import("Cómo funciona un motor de Fórmula 1", "Cada motor tiene muchas piezas.", 0, null)
        import("Una opción más", "Quedamos mañana por la tarde.", 0, null)
        refreshLibrary()

        compose.onNodeWithTag("continue-card").assertExists()
        for (label in listOf("Web article ·", "Text file ·", "AI text ·")) {
            compose.onAllNodesWithText(label, substring = true, useUnmergedTree = true).onFirst().assertExists()
        }
        compose.onNodeWithTag("bento-practice").assertExists()
        val instrumentation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        if (androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("libraryScreenshot") == "true") {
            val screenshot = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
            context.openFileOutput("library-review.png", Context.MODE_PRIVATE).use {
                check(screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
            }
            screenshot.recycle()
        }

        compose.onNodeWithTag("queue-show-more").performScrollTo().performClick()
        compose.onAllNodesWithText("Una opción más").onFirst().assertExists()
        compose.onNodeWithTag("queue-show-more").performScrollTo().performClick()
        assertTrue(compose.onAllNodesWithText("Una opción más").fetchSemanticsNodes().isEmpty())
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

        // Snapshot BEFORE the refresh runs. Capturing after it would already include
        // any write the refresh itself performed, which is exactly the gap the TL
        // flagged.
        val before = snapshot()

        refreshLibrary()

        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("library-content").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        val after = snapshot()
        assertEquals("viewing Library must not write lookups", before.lookups, after.lookups)
        assertEquals("viewing Library must not add documents", before.documents, after.documents)
        assertEquals(
            "existing progress rows must not change",
            before.progress,
            after.progress,
        )
        assertEquals(
            "document metadata must not change",
            before.documentMetadata,
            after.documentMetadata,
        )
    }

    private data class DbSnapshot(
        val lookups: Int,
        val documents: Int,
        val progress: List<String>,
        val documentMetadata: List<String>,
    )

    /** Full read-only fingerprint of the tables a Library view must never touch. */
    private fun snapshot(): DbSnapshot {
        val db = repository.databaseForTests()
        fun count(sql: String) = db.rawQuery(sql, null).use { it.moveToFirst(); it.getInt(0) }
        fun rows(sql: String) = db.rawQuery(sql, null).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add((0 until c.columnCount).joinToString("|") { c.getString(it) ?: "<null>" })
                }
            }
        }
        return DbSnapshot(
            lookups = count("SELECT COUNT(*) FROM lookup_events"),
            documents = count("SELECT COUNT(*) FROM documents"),
            progress = rows(
                "SELECT document_id, progress_permille, activity_seq, updated_at " +
                    "FROM reading_progress ORDER BY document_id",
            ),
            documentMetadata = rows(
                "SELECT id, title, word_count, last_opened_at, updated_at " +
                    "FROM documents ORDER BY id",
            ),
        )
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
