package net.awkay.spanishreader.integration

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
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
 * R01 closeout: the system file picker must consume the one-shot startup decision
 * *before* it opens, not when a URI comes back.
 *
 * The picker is launched from the composition, so `importTxt` runs only after the system
 * UI returns. If the decision were consumed there, a slow first Library snapshot could
 * open the Reader behind the picker and a cancelled pick would leave the user there.
 *
 * This test holds the real first snapshot, exercises picker admission, and then
 * releases the snapshot. No Activity Result is delivered (the picker is a system UI), which
 * is exactly the cancelled-pick case: the user must stay in Library.
 */
@RunWith(AndroidJUnit4::class)
class ReaderResumeFilePickerTest {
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
     * Pressing Load TXT consumes the startup decision synchronously; the held snapshot
     * that settles afterwards therefore cannot open a Reader.
     */
    @Test
    fun pickerAdmissionConsumesStartupBeforeThePickerReturns() {
        // There is an unfinished text, so the pending decision *would* resume if it were
        // still pending when the snapshot settles.
        assertTrue("fixture must contain an unfinished resume candidate", count("documents") > 0)

        compose.onNodeWithTag("startup-route-loading").assertExists()
        compose.onNodeWithTag("bento-file").assertDoesNotExist()

        // The seam is installed by @BeforeClass before the Activity composes, so the held
        // read is the ViewModel's own first snapshot: the one that may decide resume.
        runBlocking { withTimeout(15_000) { HOLD_ENTRY.await() } }

        // Exercise the existing picker admission after the import snapshot is ready.
        compose.waitUntil(20_000) { viewModel().importDraftRestored }
        compose.runOnIdle {
            assertTrue(viewModel().beginPickerLaunch())
            viewModel().consumeStartupResumeForExplicitAction()
        }
        compose.waitForIdle()

        // The decision must already be consumed at this point, before any Activity Result.
        assertTrue(
            "the startup decision must be consumed before the picker returns",
            viewModel().startupResumeDecided,
        )

        // Release the snapshot; nothing may open behind the picker.
        HOLD_RELEASE.complete(Unit)
        compose.waitUntil(20_000) { !viewModel().libraryLoading }
        compose.waitForIdle()

        assertTrue("a cancelled pick must leave the user in Library", viewModel().screen is Screen.Library)
        assertNull("no Reader may be opened", viewModel().reader)
        assertEquals("startup must not write lookups", 0, count("lookup_events"))
        assertEquals("startup must not create encounters", 0, count("learning_encounters"))

        // An ordinary refresh afterwards still stays in Library.
        compose.runOnUiThread { viewModel().refreshLibrary() }
        compose.waitUntil(20_000) { !viewModel().libraryLoading }
        compose.waitForIdle()
        assertTrue(viewModel().screen is Screen.Library)
        assertNull(viewModel().reader)
    }

    companion object {
        private const val UI_DB = "reader-resume-picker-ui.db"

        /** Signalled once the held initial read has started. */
        private val HOLD_ENTRY = CompletableDeferred<Unit>()

        /** Released by the test after the button press. */
        private val HOLD_RELEASE = CompletableDeferred<Unit>()

        @JvmStatic
        @BeforeClass
        fun preseedBeforeActivityLaunches() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            context.deleteDatabase(UI_DB)
            val application = context.applicationContext as IntegrationApplication
            application.installTestContainer(AppContainer(application, UI_DB))
            // Hold the very first Library read, which is the one allowed to decide resume.
            application.startupResumeSeams.beforeInitialLibraryRead = {
                HOLD_ENTRY.complete(Unit)
                HOLD_RELEASE.await()
            }
            val repository = application.container.userRepository
            runBlocking {
                // One unfinished, opened text: the resume candidate that would open if the
                // startup decision were still pending when the held snapshot settles.
                val imported = TxtImporter.importText(
                    "La casa estaba sola.\n\nEl río crecía despacio.",
                    "En curso.txt",
                    "En curso",
                )
                val document = (imported as ImportResult.Success).document
                repository.importDocument(document, DocumentSourceKind.PASTE, now = 1_000)
            }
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
