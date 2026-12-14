package net.awkay.spanishreader.integration

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Startup-resume decisions that need their own library, exercised on the real
 * AppViewModel without an Activity.
 *
 * TASK allows a fresh ViewModel for startup logic. These cases cannot share the
 * Activity test's preseeded library: one needs a library with nothing unfinished, the
 * others need to hold the very first read while an explicit action is taken.
 *
 * One test container is installed for the whole class: each container parses the large
 * language pack, so creating one per test would exhaust the process heap. Individual
 * tests therefore reseed rows inside the same database instead of replacing it.
 */
@RunWith(AndroidJUnit4::class)
class ReaderResumeDecisionTest {

    private lateinit var application: IntegrationApplication
    private val stores = mutableListOf<ViewModelStore>()

    private val repository: UserRepository
        get() = application.container.userRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        application = context.applicationContext as IntegrationApplication
        clearRows()
    }

    @After
    fun tearDown() {
        // Clear any ViewModel scopes so no coroutine outlives the test, and never leave
        // a hook installed for the next one.
        application.startupResumeSeams.reset()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            stores.forEach { it.clear() }
            stores.clear()
        }
    }

    private fun clearRows() {
        val db = repository.databaseForTests()
        // Child rows first: lookup_events and reading_progress RESTRICT deletes.
        db.execSQL("DELETE FROM lookup_candidates")
        db.execSQL("DELETE FROM lookup_events")
        db.execSQL("DELETE FROM reading_progress")
        db.execSQL("DELETE FROM document_blocks")
        db.execSQL("DELETE FROM documents")
    }

    /**
     * A ViewModel owned by a store, so the test ends it exactly the way a destroyed
     * component would and no coroutine outlives the test.
     */
    private fun newViewModel(): AppViewModel {
        val store = ViewModelStore()
        stores += store
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                AppViewModel(application) as T
        }
        return ViewModelProvider(store, factory)[AppViewModel::class.java]
    }

    private fun seed(vararg docs: Seeded) {
        docs.forEach { seed ->
            val id = runBlocking {
                val imported = TxtImporter.importText(seed.text, "${seed.title}.txt", seed.title)
                val document = (imported as ImportResult.Success).document
                repository.importDocument(document, DocumentSourceKind.PASTE, now = 1_000)
            }
            val db = repository.databaseForTests()
            db.execSQL(
                "UPDATE documents SET last_opened_at = ? WHERE id = ?",
                arrayOf<Any?>(seed.opened, id),
            )
            if (seed.permille > 0) {
                val block = db.rawQuery(
                    "SELECT block_id FROM document_blocks WHERE document_id = ? ORDER BY ordinal LIMIT 1",
                    arrayOf(id),
                ).use { if (it.moveToFirst()) it.getString(0) else "block" }
                db.execSQL(
                    """INSERT OR REPLACE INTO reading_progress
                       (document_id, anchor_block_id, anchor_offset_utf16, content_hash,
                        document_model_version, blocks_revision, reader_lifetime_ordinal,
                        activity_seq, progress_permille, anchor_status, updated_at)
                       SELECT id, ?, 5, content_hash, document_model_version, blocks_revision,
                              1, 1, ?, 'VALID', 900
                       FROM documents WHERE id = ?""",
                    arrayOf<Any?>(block, seed.permille, id),
                )
            }
        }
    }

    private fun countLookups(): Int =
        repository.databaseForTests()
            .rawQuery("SELECT COUNT(*) FROM lookup_events", null).use {
                it.moveToFirst(); it.getInt(0)
            }

    /**
     * With nothing unfinished, startup must remain in Library: the decision is made and
     * no Reader is opened.
     */
    @Test
    fun startupStaysInLibraryWhenNothingIsUnfinished() {
        val vm = newViewModel()
        waitForDecision(vm)
        assertTrue("an empty library must stay in Library", vm.screen is Screen.Library)
        assertNull("no Reader may be created", vm.reader)
    }

    /** A library containing only finished and unread documents must also stay put. */
    @Test
    fun finishedAndUnreadDocumentsAreNeverResumed() {
        seed(
            Seeded("Terminado", "El barco llegó al puerto.", opened = 5_000, permille = 1000),
            Seeded("Sin abrir", "Escribió muchas cartas.", opened = null),
        )
        val vm = newViewModel()
        waitForDecision(vm)
        assertTrue("no unfinished text exists, so Library stays", vm.screen is Screen.Library)
        assertNull(vm.reader)
    }

    /**
     * A slow first snapshot must not override an explicit user action taken while it is
     * still in flight.
     *
     * The startup read is held through the seam, the user navigates away, and only then
     * is the snapshot released. The late snapshot must not open the unfinished document.
     */
    @Test
    fun aDelayedInitialSnapshotCannotOverrideAnExplicitUserChoice() {
        seed(Seeded("En curso", "La casa estaba sola.", opened = 4_000, permille = 350))

        val entered = CompletableDeferred<Unit>()
        val hold = CompletableDeferred<Unit>()
        stores += ViewModelStore()

        // The hook is installed on the Application, so the ViewModel's own very first
        // read — the only one allowed to decide — is the one being held.
        application.startupResumeSeams.beforeInitialLibraryRead = {
            entered.complete(Unit)
            hold.await()
        }
        lateinit var vm: AppViewModel
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            vm = AppViewModel(application)
        }

        runBlocking { withTimeout(10_000) { entered.await() } }

        // The user starts something else while the first snapshot is still in flight.
        InstrumentationRegistry.getInstrumentation().runOnMainSync { vm.showHistory() }
        assertEquals(Screen.History, vm.screen)

        // Now let the late snapshot settle.
        hold.complete(Unit)
        waitForSettled(vm)

        assertTrue(
            "a late snapshot must not replace the user's screen",
            vm.screen is Screen.History,
        )
        assertNull("no Reader may be opened after an explicit choice", vm.reader)
        assertEquals(0, countLookups())
    }

    /**
     * The decision is one-shot: ordinary refreshes after the user moves on must never
     * resume.
     */
    @Test
    fun anOrdinaryRefreshNeverResumes() {
        seed(Seeded("En curso", "La casa estaba sola.", opened = 4_000, permille = 350))

        // Hold the very first read so the explicit action is guaranteed to happen while
        // the startup decision is still pending; otherwise the decision may legitimately
        // complete before the user acts and this test would be racy rather than wrong.
        val entered = CompletableDeferred<Unit>()
        val hold = CompletableDeferred<Unit>()
        application.startupResumeSeams.beforeInitialLibraryRead = {
            entered.complete(Unit)
            hold.await()
        }
        lateinit var vm: AppViewModel
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            vm = AppViewModel(application)
        }
        runBlocking { withTimeout(10_000) { entered.await() } }

        InstrumentationRegistry.getInstrumentation().runOnMainSync { vm.showSettings() }
        hold.complete(Unit)
        waitForSettled(vm)

        repeat(3) {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { vm.refreshLibrary() }
            waitForSettled(vm)
            assertTrue("refresh must stay where the user is", vm.screen is Screen.Settings)
            assertNull(vm.reader)
        }
    }

    @Test
    fun aShareTakesOverWhileAutomaticReaderLoadIsPending() {
        seed(Seeded("En curso", "La casa estaba sola.", opened = 4_000, permille = 350))
        val entered = CompletableDeferred<Unit>()
        val hold = CompletableDeferred<Unit>()
        application.startupResumeSeams.beforeStartupReaderLoad = {
            entered.complete(Unit)
            hold.await()
        }
        val vm = newViewModel()
        runBlocking { withTimeout(10_000) { entered.await() } }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            assertTrue(vm.startupResolving)
            assertNull(vm.reader)
            vm.onShareText(parseSharedText("android.intent.action.SEND", "text/plain", "https://example.com/article"))
        }
        hold.complete(Unit)
        waitForDecision(vm)
        assertEquals("https://example.com/article", vm.urlInput)
        assertNull(vm.reader)
    }

    @Test
    fun deletedBeforeAutomaticOpenReturnsToLibrary() {
        seed(Seeded("En curso", "La casa estaba sola.", opened = 4_000, permille = 350))
        val entered = CompletableDeferred<Unit>()
        val hold = CompletableDeferred<Unit>()
        application.startupResumeSeams.beforeStartupReaderLoad = {
            entered.complete(Unit)
            hold.await()
        }
        val vm = newViewModel()
        runBlocking { withTimeout(10_000) { entered.await() } }
        clearRows()
        hold.complete(Unit)
        waitForDecision(vm)
        assertEquals(Screen.Library, vm.screen)
        assertNull(vm.reader)
    }

    private fun waitForDecision(vm: AppViewModel) {
        waitUntil(20_000) { vm.startupResumeDecided && !vm.libraryLoading }
    }

    private fun waitForSettled(vm: AppViewModel) {
        waitUntil(20_000) { !vm.libraryLoading }
    }

    /** Polls main-thread state from the instrumentation thread. */
    private fun waitUntil(timeoutMs: Long, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            var ok = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync { ok = condition() }
            if (ok) return
            Thread.sleep(20)
        }
        throw AssertionError("condition not satisfied within ${timeoutMs}ms")
    }

    private data class Seeded(
        val title: String,
        val text: String,
        val opened: Long?,
        val permille: Int = 0,
    )

    companion object {
        private const val UI_DB = "reader-resume-decision.db"

        @JvmStatic
        @BeforeClass
        fun installContainer() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            context.deleteDatabase(UI_DB)
            val application = context.applicationContext as IntegrationApplication
            application.installTestContainer(AppContainer(application, UI_DB))
        }

        @JvmStatic
        @AfterClass
        fun restoreContainer() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val application = context.applicationContext as IntegrationApplication
            application.restoreProductionContainer()
            context.deleteDatabase(UI_DB)
        }
    }
}
