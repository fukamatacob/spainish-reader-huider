package net.awkay.spanishreader.integration

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import kotlinx.coroutines.runBlocking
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
 * External-delivery acceptance for ALPHA-IMPORT-SHARE-TEXT-01.
 *
 * The share is delivered through the real Activity intent path: `ActivityScenario`
 * launches `MainActivity` with an implicit `ACTION_SEND text/plain` intent exactly as
 * an external sender/chooser would, and a warm delivery goes through `onNewIntent`.
 * Nothing calls the ViewModel share entry directly.
 */
@RunWith(AndroidJUnit4::class)
class ShareTextDeliveryTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private lateinit var context: Context
    private lateinit var repository: UserRepository
    private val scenarios = mutableListOf<ActivityScenario<MainActivity>>()
    private val activities = mutableListOf<MainActivity>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        repository = (context.applicationContext as IntegrationApplication).container.userRepository
        val db = repository.databaseForTests()
        db.execSQL("DELETE FROM lookup_candidates")
        db.execSQL("DELETE FROM lookup_events")
        db.execSQL("DELETE FROM reading_progress")
        db.execSQL("DELETE FROM document_blocks")
        db.execSQL("DELETE FROM documents")
        db.execSQL("DELETE FROM saved_words")
        draftFile.delete()
        (context.applicationContext as IntegrationApplication).container.importDraftStore
            .beforeWriteForTest = null
        (context.applicationContext as IntegrationApplication).container.importDraftStore
            .beforeLoadForTest = null
        awaitNoMainActivity()
    }

    @After
    fun tearDown() {
        // Scenario.close() waits for a lifecycle transition matched to its launch intent.
        // A real onNewIntent replaces that intent, so those waits can time out; finish the
        // captured Activity directly and never let cleanup hide a product result.
        activities.forEach { activity -> runCatching { activity.finish() } }
        activities.clear()
        scenarios.forEach { scenario -> runCatching { scenario.close() } }
        scenarios.clear()
        awaitNoMainActivity()
    }

    /**
     * Waits until no MainActivity instance is alive.
     *
     * `singleTask` is exactly what makes a warm external send land in the existing task,
     * so a test that launches a new scenario before the previous Activity is really gone
     * would be routed into that old instance. This is a test-isolation wait, not product
     * behaviour.
     */
    private fun awaitNoMainActivity() {
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline) {
            var alive = 0
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val monitor = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                alive = androidx.test.runner.lifecycle.Stage.entries
                    .filter { it != androidx.test.runner.lifecycle.Stage.DESTROYED }
                    .sumOf { stage -> monitor.getActivitiesInStage(stage).count { it is MainActivity } }
            }
            if (alive == 0) return
            android.os.SystemClock.sleep(100)
        }
    }

    @Test
    fun anExternalSendReachesTheExistingEditorWithTheExactTextAndWithoutCommitting() {
        val exact = "Primera línea con café.\r\nSegunda línea: niño.\n\nTercera 𝔘𝔫𝔦𝔠𝔬𝔡𝔢 🚀  "
        val scenario = launchWithShare(exact)
        val vm = viewModel(scenario)

        compose.waitUntil(20_000) { vm.screen is Screen.Import }
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("import-editor").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        assertEquals("the editor must receive the exact source", exact, vm.importDraft?.text)
        assertEquals("Primera línea con café.", vm.importDraft?.title)
        assertEquals(SHARED_SOURCE_NAME, vm.importDraft?.sourceName)
        assertEquals(DocumentSourceKind.PASTE, vm.importDraft?.sourceKind)
        assertNull("a Share has no original file contract", vm.importDraft?.original)
        assertEquals("nothing may be committed before the user acts", 0, count("documents"))
        assertEquals(0, count("reading_progress"))
        assertEquals(0, count("lookup_events"))
    }

    @Test
    fun aWarmDeliveryThroughOnNewIntentDoesNotDuplicateAndDoesNotReplayOnRecreation() {
        val first = launchWithShare("Texto compartido número uno.")
        val vm = viewModel(first)
        compose.waitUntil(20_000) { vm.screen is Screen.Import }
        compose.waitForIdle()

        // A second external send to the same Activity/task goes through onNewIntent.
        first.onActivity { activity ->
            activity.onNewIntent(shareIntent("Texto compartido número dos."))
        }
        compose.waitUntil(20_000) {
            vm.pendingShareReplace?.text == "Texto compartido número dos." ||
                vm.pendingShare?.text == "Texto compartido número dos."
        }
        assertEquals("the first text is already in the editor", "Texto compartido número uno.", vm.importDraft?.text)
        compose.waitForIdle()
        // The occupied editor refuses to overwrite itself: the second request goes
        // through the existing explicit Replace confirmation, never a silent swap.
        assertNotNull(vm.pendingShareReplace)

        // Recreate: the delivered intent must not replay, and the draft is not duplicated.
        first.recreate()
        val restored = viewModel(first)
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("import-editor").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        assertEquals(0, count("documents"))
        assertEquals(
            "the first approved draft must be unchanged, not swapped at recreation",
            "Texto compartido número uno.",
            restored.importDraft?.text,
        )
        assertEquals(
            "exactly one second request still waits for the same replacement decision",
            "Texto compartido número dos.",
            restored.pendingShareReplace?.text,
        )
        assertNull("the pending slot is not duplicated", restored.pendingShare)
        assertNull("no replay or busy message may appear", restored.message)
    }

    @Test
    fun coldStartWithADurableResumeCandidateOpensTheShareEditorNotTheReader() {
        val resumeId = runBlocking {
            val document = (TxtImporter.importText(
                "Texto anterior en curso.\n\nSegundo párrafo.",
                "en-curso.txt",
                "En curso",
            ) as ImportResult.Success).document
            repository.importDocument(document, DocumentSourceKind.PASTE, now = 1_000)
        }
        repository.touchDocument(resumeId, now = 5_000)

        val scenario = launchWithShare("Texto compartido en frío.")
        val vm = viewModel(scenario)
        compose.waitUntil(20_000) { vm.screen is Screen.Import }
        compose.waitUntil(20_000) { !vm.libraryLoading }
        compose.waitForIdle()

        assertFalse("the startup resume must not open a Reader over a Share", vm.screen is Screen.Reader)
        assertNull(vm.reader)
        assertEquals("Texto compartido en frío.", vm.importDraft?.text)
        assertEquals("one durable candidate is untouched", 1, repository.listLibrary().size)
    }

    @Test
    fun coldLoneUrlOpensFetchDialogAndCancelKeepsDurableDraftAndResumeCandidate() {
        val document = (TxtImporter.importText("Texto en curso.\n\nOtro párrafo.", "actual.txt")
            as ImportResult.Success).document
        val id = repository.importDocument(document, DocumentSourceKind.PASTE, now = 1_000)
        repository.touchDocument(id, now = 5_000)
        val original = ImportDraft(DocumentSourceKind.PASTE, "fixture.txt", "Borrador", "Borrador previo.")
        val store = (context.applicationContext as IntegrationApplication).container.importDraftStore
        assertTrue(store.save(original.toSnapshot()) is ImportDraftStore.SaveResult.Saved)
        val scenario = launchWithShare("https://article.invalid/a")
        val vm = viewModel(scenario)
        compose.waitUntil(20_000) { vm.urlInput != null && vm.importDraftRestored && !vm.libraryLoading }
        assertEquals(Screen.Library, vm.screen)
        assertNull(vm.reader)
        assertFalse(vm.urlLoading)
        assertNull(vm.urlError)
        assertNull(vm.importDraftRecoveryError)
        assertEquals(original.toSnapshot(), vm.importDraft?.toSnapshot())
        compose.onNodeWithText("Cancel").performClick()
        assertNull(vm.urlInput)
        assertEquals(original.toSnapshot(), (store.load() as ImportDraftStore.LoadResult.Loaded).snapshot)
        assertEquals(1, repository.listLibrary().size)
    }

    @Test
    fun emptyMalformedAndLoneLinkSharesNeverCreateADraftOrDocument() {
        // A non-text MIME never resolves to this app at all (the manifest filter is
        // text/plain only), so refusal for that case is proven by the pure parser test.
        for (intent in listOf(
            shareIntent(null),
            shareIntent("   \n "),
            shareIntent("https://example.com/articulo"),
        )) {
            val scenario = launchWithShareIntent(intent)
            val vm = viewModel(scenario)
            compose.waitUntil(20_000) { vm.importDraftRestored }
            compose.waitForIdle()
            assertNull("no draft may be created for $intent", vm.importDraft)
            assertFalse(vm.screen is Screen.Import)
            assertEquals(0, count("documents"))
            scenario.close()
            scenarios.remove(scenario)
        }
    }

    @Test
    fun startReadingAndSaveForLaterCommitTheSharedTextThroughTheExistingActions() {
        val startScenario = launchWithShare("Texto para empezar a leer.")
        val startVm = viewModel(startScenario)
        compose.waitUntil(20_000) { startVm.screen is Screen.Import }
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("import-start-reading").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitUntil(20_000) {
            startVm.importPreview is ImportPreview.Ready
        }
        compose.onNodeWithTag("import-start-reading").performClick()
        compose.waitUntil(20_000) { startVm.screen is Screen.Reader }
        compose.waitUntil(20_000) { startVm.reader?.readerDocument != null }
        compose.waitForIdle()
        val started = repository.listLibrary().single().document
        val startedSource = requireNotNull(repository.loadDocument(started.id))
            .first.sourceText
        assertEquals("Texto para empezar a leer.", startedSource)
        compose.waitUntil(20_000) {
            repository.loadDocument(started.id)?.first?.lastOpenedAt != null
        }
        assertNotNull(
            "Start reading marks the document opened",
            repository.loadDocument(started.id)!!.first.lastOpenedAt,
        )
        assertEquals(1, count("documents"))
        assertEquals("no lookup is created automatically", 0, count("lookup_events"))
        val progressAfterStart = count("reading_progress")
        startScenario.close()
        scenarios.remove(startScenario)

        val saveScenario = launchWithShare("Texto para guardar para después.")
        val saveVm = viewModel(saveScenario)
        compose.waitUntil(20_000) { saveVm.screen is Screen.Import }
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("import-save-later").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitUntil(20_000) {
            saveVm.importPreview is ImportPreview.Ready
        }
        compose.onNodeWithTag("import-save-later").performClick()
        compose.waitUntil(20_000) { saveVm.screen is Screen.Library }
        compose.waitForIdle()
        val saved = repository.listLibrary()
            .first { it.document.title.startsWith("Texto para guardar") }
        val savedSource = requireNotNull(repository.loadDocument(saved.document.id))
            .first.sourceText
        assertEquals("Texto para guardar para después.", savedSource)
        assertNull("Save for later does not open the document", saved.document.lastOpenedAt)
        assertEquals(
            "Save for later adds no progress row beyond Start reading's own",
            progressAfterStart,
            count("reading_progress"),
        )
        assertEquals(2, count("documents"))
    }

    @Test
    fun shareOverAnExistingDraftRequiresExplicitReplaceAndCancelKeepsTheOriginal() {
        val scenario = launchWithShare("Borrador original.")
        val vm = viewModel(scenario)
        compose.waitUntil(20_000) { vm.screen is Screen.Import }
        compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }

        // Bring the existing draft to the durable snapshot through the normal exit.
        compose.onNodeWithTag("import-back").performClick()
        compose.waitUntil(20_000) { vm.screen is Screen.Library }
        compose.waitForIdle()

        scenario.recreate()
        val reopened = viewModel(scenario)
        compose.waitUntil(20_000) { reopened.importDraftRestored }
        compose.waitForIdle()
        assertEquals("the saved draft is restored", "Borrador original.", reopened.importDraft?.text)

        scenario.onActivity { activity ->
            activity.onNewIntent(shareIntent("Texto compartido nuevo."))
        }
        compose.waitUntil(20_000) { reopened.pendingShareReplace != null }
        compose.waitForIdle()
        assertEquals("nothing is replaced before confirmation", "Borrador original.", reopened.importDraft?.text)

        compose.onNodeWithTag("share-replace-cancel").performClick()
        compose.waitForIdle()
        assertEquals("Cancel keeps the exact original draft", "Borrador original.", reopened.importDraft?.text)
        assertNull(reopened.pendingShare)
        assertEquals(0, count("documents"))
    }

    @Test
    fun shareWhileAReaderOwnsTheScreenWaitsBehindBackAndKeepsTheDurableAnchor() {
        val documentId = runBlocking {
            val document = (TxtImporter.importText(
                "Primer párrafo del texto.\n\nSegundo párrafo del texto.",
                "lector.txt",
                "Lector",
            ) as ImportResult.Success).document
            repository.importDocument(document, DocumentSourceKind.PASTE, now = 1_000)
        }
        // Start with the ordinary launcher route and no initial Share, then make the
        // Reader the live screen before the external send arrives.
        val first = launchWithShareIntent(
            Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
            },
        )
        val vm = viewModel(first)
        compose.waitUntil(20_000) { vm.importDraftRestored }
        compose.runOnUiThread { vm.openDocument(documentId) }
        compose.waitUntil(20_000) { vm.reader?.readerDocument != null }
        compose.waitForIdle()
        val anchorBefore = repository.loadProgress(documentId)

        first.onActivity { activity ->
            activity.onNewIntent(shareIntent("Compartido durante la lectura."))
        }
        compose.waitUntil(20_000) { vm.pendingShare?.text == "Compartido durante la lectura." }
        compose.waitForIdle()
        assertTrue("a live Reader is never closed by a Share", vm.screen is Screen.Reader)
        assertNull("no draft may be adopted behind the Reader", vm.importDraft)
        // The notice is non-modal: while the Reader owns the screen it is informational,
        // and its Open is disabled rather than silently cancelling anything.
        compose.onNodeWithTag("share-open").assertIsNotEnabled()
        compose.onNodeWithTag("share-notice").assertExists()
        assertEquals(
            "the notice never cancels the request by itself",
            "Compartido durante la lectura.",
            vm.pendingShare?.text,
        )
        assertTrue("the Reader stays the active screen", vm.screen is Screen.Reader)

        // Existing Back path drains the Reader; the Share remains pending meanwhile.
        first.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(20_000) { vm.reader == null }
        compose.waitForIdle()
        assertEquals("the durable anchor row is unchanged", anchorBefore, repository.loadProgress(documentId))
        assertEquals("Compartido durante la lectura.", vm.pendingShare?.text)

        // Real user-facing open: the notice reappears after the drain and its Open now
        // starts the bounded preparation of the shared text.
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("share-open").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("share-open").performClick()
        compose.waitUntil(20_000) { vm.importDraft?.text == "Compartido durante la lectura." }
        compose.waitForIdle()
        assertEquals("still nothing committed", 1, count("documents"))
        assertNull("the drained Reader stays gone", vm.reader)
        assertEquals(
            "the durable anchor was not rewritten by the Share route",
            anchorBefore,
            repository.loadProgress(documentId),
        )
    }

    @Test
    fun theExistingDraftReplaceDialogIsStillTheOnlyConfirmation() {
        val scenario = launchWithShare("Texto compartido para reemplazo.")
        val vm = viewModel(scenario)
        compose.waitUntil(20_000) { vm.screen is Screen.Import }
        compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
        // Shared text enters through the ordinary editor, not a second one.
        assertTrue(compose.onAllNodesWithTag("import-editor").fetchSemanticsNodes().size == 1)
        scenario.onActivity { activity ->
            activity.onNewIntent(shareIntent("Segundo compartido."))
        }
        compose.waitUntil(20_000) { vm.pendingShareReplace != null }
        compose.waitForIdle()
        compose.onNodeWithTag("share-replace-confirm").performClick()
        compose.waitUntil(20_000) { vm.importDraft?.text == "Segundo compartido." }
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithTag("import-editor").fetchSemanticsNodes().size == 1)
    }

    @Test
    fun anInvalidSharedDraftNeverReplacesTheExistingDraftOrItsSnapshot() {
        // A real valid original draft, persisted through the normal exit.
        val scenario = launchWithShare("Borrador válido original.")
        val vm = viewModel(scenario)
        compose.waitUntil(20_000) { vm.screen is Screen.Import }
        compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
        compose.onNodeWithTag("import-back").performClick()
        compose.waitUntil(20_000) { vm.screen is Screen.Library }
        compose.waitUntil(20_000) { draftFile.isFile }
        compose.waitForIdle()
        val snapshotBefore = draftFile.readBytes()

        // Same VM, a shared paragraph over ReaderSupport.MAX_BLOCK_UTF16 (50_000) that the
        // top-level 2M parser accepts but the existing preparation must reject.
        val overlong = "Palabra ".repeat(9_000)
        scenario.onActivity { activity ->
            activity.onNewIntent(shareIntent(overlong))
        }
        compose.waitUntil(20_000) { vm.pendingShareReplace != null }
        compose.waitForIdle()
        compose.onNodeWithTag("share-replace-confirm").performClick()
        compose.waitUntil(20_000) {
            vm.message != null || vm.importDraft?.text == "Borrador válido original."
        }
        compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
        compose.waitForIdle()

        assertEquals(
            "a failed preparation must keep the exact original draft",
            "Borrador válido original.",
            vm.importDraft?.text,
        )
        assertEquals(
            "the original draft keeps its suggested title",
            "Borrador válido original.",
            vm.importDraft?.title,
        )
        assertEquals(
            "the original preview is restored rather than left invalid",
            ImportPreview.Ready::class,
            vm.importPreview::class,
        )
        assertTrue(
            "the existing preparation message is surfaced",
            vm.message?.isNotBlank() == true,
        )
        assertTrue(
            "the persisted snapshot bytes are exactly unchanged",
            snapshotBefore.contentEquals(draftFile.readBytes()),
        )
        assertEquals("no partial document was written", 0, count("documents"))
        assertEquals(0, count("documents") + count("reading_progress"))
    }

    @Test
    fun anInvalidSharedDraftWithNulNeverReplacesTheExistingDraft() {
        val scenario = launchWithShare("Otro borrador válido.")
        val vm = viewModel(scenario)
        compose.waitUntil(20_000) { vm.screen is Screen.Import }
        compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
        compose.onNodeWithTag("import-back").performClick()
        compose.waitUntil(20_000) { vm.screen is Screen.Library }
        compose.waitUntil(20_000) { draftFile.isFile }
        compose.waitForIdle()

        scenario.onActivity { activity ->
            activity.onNewIntent(shareIntent("vino\u0000comió"))
        }
        compose.waitUntil(20_000) { vm.pendingShareReplace != null }
        compose.waitForIdle()
        compose.onNodeWithTag("share-replace-confirm").performClick()
        compose.waitUntil(20_000) {
            vm.message != null || vm.importDraft?.text == "Otro borrador válido."
        }
        compose.waitForIdle()

        assertEquals(
            "a NUL candidate must not discard the original draft",
            "Otro borrador válido.",
            vm.importDraft?.text,
        )
        assertTrue("the existing NUL validation message is surfaced", vm.message?.isNotBlank() == true)
        assertEquals("no partial document was written", 0, count("documents"))
    }

    @Test
    fun aPendingShareOverAnUnreadableSnapshotKeepsRecoveryReachableAndResumesAfterDiscard() {
        val corrupt = java.io.File(context.noBackupFilesDir, UI_DRAFT)
        corrupt.writeText("{ corrupt")
        val bytesBefore = corrupt.readBytes()

        val scenario = launchWithShare("Texto compartido tras recuperar.")
        val vm = viewModel(scenario)
        compose.waitUntil(20_000) { vm.importDraftRestored }
        compose.waitUntil(20_000) { vm.importDraftRecoveryError != null }
        compose.waitForIdle()

        // The request is kept, but the non-blocking notice must not cover Retry/Discard.
        assertEquals(
            "the request survives the unreadable snapshot",
            "Texto compartido tras recuperar.",
            vm.pendingShare?.text,
        )
        compose.onNodeWithTag("share-notice").assertExists()
        compose.onNodeWithTag("library-draft-notice").assertExists()
        compose.onNodeWithTag("library-recovery-retry").assertExists()
        compose.onNodeWithTag("library-recovery-discard").assertExists()
        compose.onNodeWithTag("library-recovery-retry").assertIsDisplayed()
        compose.onNodeWithTag("library-recovery-discard").performClick()
        compose.waitUntil(20_000) { vm.importDraftRecoveryError == null }
        compose.waitForIdle()
        assertFalse("the unreadable bytes are gone only after explicit discard", corrupt.isFile)

        // Discard success must resume the request; explicit Open adopts it without a
        // second Share delivery.
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("share-open").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("share-open").performClick()
        compose.waitUntil(20_000) { vm.importDraft?.text == "Texto compartido tras recuperar." }
        compose.waitForIdle()
        assertNull(vm.pendingShare)
        assertEquals(0, count("documents"))
        assertTrue("bytes were only removed by the explicit discard", bytesBefore.isNotEmpty())
    }

    @Test
    fun aFailedRecoveryRetryPreservesTheSnapshotAndThePendingShare() {
        val corrupt = java.io.File(context.noBackupFilesDir, UI_DRAFT)
        corrupt.writeText("{ corrupt")
        val bytesBefore = corrupt.readBytes()
        val store = (context.applicationContext as IntegrationApplication).container.importDraftStore
        store.beforeLoadForTest = { throw java.io.IOException("read failed") }

        val scenario = launchWithShare("Texto que espera el retry.")
        val vm = viewModel(scenario)
        compose.waitUntil(20_000) { vm.importDraftRestored }
        compose.waitUntil(20_000) { vm.importDraftRecoveryError != null }
        compose.waitForIdle()

        compose.onNodeWithTag("library-recovery-retry").performClick()
        compose.waitUntil(20_000) { !vm.importDraftRecovering }
        compose.waitForIdle()
        // The retry failed; both the bytes and the request survive.
        assertNotNull("the recovery error remains after a failed retry", vm.importDraftRecoveryError)
        assertTrue("the snapshot bytes are untouched", bytesBefore.contentEquals(corrupt.readBytes()))
        assertEquals(
            "the pending request is not lost on a failed retry",
            "Texto que espera el retry.",
            vm.pendingShare?.text,
        )
        store.beforeLoadForTest = null
        assertEquals(0, count("documents"))
    }

    @Test
    fun editorBackDuringHeldSharePreparationReleasesOwnershipAndAdmitsTheNextShare() {
        val scenario = launchWithShare("Borrador persistido original.")
        val vm = viewModel(scenario)
        compose.waitUntil(20_000) { vm.screen is Screen.Import }
        compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
        compose.onNodeWithTag("import-back").performClick()
        compose.waitUntil(20_000) { vm.screen is Screen.Library }
        compose.waitUntil(20_000) { draftFile.isFile }
        compose.waitForIdle()
        val snapshotBefore = draftFile.readBytes()

        // Hold preparation deterministically with the existing seam.
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        compose.runOnUiThread {
            vm.importTestSeams.beforePrepare = {
                entered.countDown()
                release.await()
            }
        }
        scenario.onActivity { activity ->
            activity.onNewIntent(shareIntent("Primer compartido retenido."))
        }
        compose.waitUntil(20_000) { vm.pendingShareReplace != null }
        compose.waitForIdle()
        compose.onNodeWithTag("share-replace-confirm").performClick()
        assertTrue(
            "preparation must be held",
            entered.await(15, java.util.concurrent.TimeUnit.SECONDS),
        )

        // The actual editor Back while preparation is held: it must release operation
        // ownership synchronously and persist the untouched original draft.
        compose.onNodeWithTag("import-back").performClick()
        compose.waitUntil(20_000) { vm.screen is Screen.Library }
        compose.waitForIdle()
        assertTrue(
            "the original persisted snapshot is untouched",
            snapshotBefore.contentEquals(draftFile.readBytes()),
        )
        assertEquals(0, count("documents"))

        // Without the fix the stale adoption flag would refuse every later Share forever.
        // A next valid Share must be admitted and only publish after its own preparation.
        val second = java.util.concurrent.CountDownLatch(1)
        compose.runOnUiThread {
            vm.importTestSeams.beforePrepare = { second.countDown() }
        }
        scenario.onActivity { activity ->
            activity.onNewIntent(shareIntent("Segundo compartido válido."))
        }
        compose.waitUntil(20_000) { vm.pendingShareReplace != null }
        compose.waitForIdle()
        // Release the older held preparation first; it must not publish as non-owner.
        release.countDown()
        compose.onNodeWithTag("share-replace-confirm").performClick()
        assertTrue(
            "the next Share reaches preparation",
            second.await(15, java.util.concurrent.TimeUnit.SECONDS),
        )
        compose.waitUntil(20_000) { vm.importDraft?.text == "Segundo compartido válido." }
        compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
        compose.waitForIdle()
        compose.runOnUiThread { vm.importTestSeams.beforePrepare = null }

        assertEquals(
            "only the exact new text is adopted after valid preparation",
            "Segundo compartido válido.",
            vm.importDraft?.text,
        )
        assertNull("the older held candidate never publishes", vm.message)
        assertTrue(
            "the original snapshot is still untouched before commit",
            snapshotBefore.contentEquals(draftFile.readBytes()),
        )
        assertEquals(0, count("documents"))
    }

    @Test
    fun aHeldInitialRestoreFollowedByANewerRouteKeepsTheShareVisibleWithoutAutoOpening() {
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val store = (context.applicationContext as IntegrationApplication).container.importDraftStore
        store.beforeLoadForTest = {
            entered.countDown()
            release.await()
        }

        val scenario = launchWithShare("Compartido durante el restore.")
        val vm = viewModel(scenario)
        assertTrue(
            "the initial restore must be held",
            entered.await(15, java.util.concurrent.TimeUnit.SECONDS),
        )
        compose.waitForIdle()

        // Leave to History and come BACK to Library before the restore settles. A mere
        // screen check would pass; the navigation ownership must not.
        compose.runOnUiThread { vm.showHistory() }
        compose.waitUntil(20_000) { vm.screen is Screen.History }
        compose.waitForIdle()
        compose.runOnUiThread { vm.showLibrary() }
        compose.waitUntil(20_000) { vm.screen is Screen.Library }
        compose.waitForIdle()

        store.beforeLoadForTest = null
        release.countDown()
        compose.waitUntil(20_000) { vm.importDraftRestored }
        compose.waitForIdle()

        assertTrue(
            "an old cold request must not auto-open after leaving and returning",
            vm.screen is Screen.Library,
        )
        assertNull(vm.importDraft)
        assertEquals(
            "the request stays visible for an explicit Open",
            "Compartido durante el restore.",
            vm.pendingShare?.text,
        )

        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("share-open").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("share-open").performClick()
        compose.waitUntil(20_000) { vm.importDraft?.text == "Compartido durante el restore." }
        compose.waitForIdle()
        assertEquals(0, count("documents"))
    }

    @Test
    fun aFailedInitialRestoreDoesNotAutoAdoptTheHeldShareAndKeepsItVisible() {
        draftFile.writeText("{ corrupt")
        val scenario = launchWithShare("Compartido tras restore fallido.")
        val vm = viewModel(scenario)
        compose.waitUntil(20_000) { vm.importDraftRestored }
        compose.waitUntil(20_000) { vm.importDraftRecoveryError != null }
        compose.waitForIdle()

        assertNull("a failed initial restore must not auto-open the Share", vm.importDraft)
        assertFalse(vm.screen is Screen.Import)
        assertEquals(
            "the pending request is still visible",
            "Compartido tras restore fallido.",
            vm.pendingShare?.text,
        )
        compose.onNodeWithTag("share-notice").assertExists()
        compose.onNodeWithTag("share-open").assertIsNotEnabled()

        compose.onNodeWithTag("library-recovery-discard").performClick()
        compose.waitUntil(20_000) { vm.importDraftRecoveryError == null }
        compose.waitForIdle()
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("share-open").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("share-open").performClick()
        compose.waitUntil(20_000) { vm.importDraft?.text == "Compartido tras restore fallido." }
        compose.waitForIdle()
        assertEquals(0, count("documents"))
    }

    @Test
    fun aPendingFileConfirmationOwnsTheSlotAndANewerShareCannotReplaceIt() {
        val scenario = launchWithShare("Borrador con texto.")
        val vm = viewModel(scenario)
        compose.waitUntil(20_000) { vm.screen is Screen.Import }
        compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }

        // A file pick over a nonempty draft opens the existing file-confirmation slot.
        val file = java.io.File(context.filesDir, "pending.txt")
        file.writeText("Archivo pendiente exacto.")
        compose.runOnUiThread { vm.importTxt(android.net.Uri.fromFile(file)) }
        compose.waitUntil(20_000) { vm.pendingFileImport != null }
        compose.waitForIdle()

        // An incoming Share must not silently take the slot from the unresolved file,
        // and, critically, it must not invalidate the admitted confirmation.
        scenario.onActivity { activity ->
            activity.onNewIntent(shareIntent("Share competidor."))
        }
        compose.waitUntil(20_000) { vm.message != null }
        compose.waitForIdle()
        assertNotNull("the file confirmation is still the slot owner", vm.pendingFileImport)
        assertNull("no competing Share was queued", vm.pendingShare)
        assertEquals("the original draft is untouched", "Borrador con texto.", vm.importDraft?.text)

        // Dismiss the rejection message, then actually confirm: the file must load with
        // its exact content and a ready preview. Before the fix this click silently died.
        compose.onNodeWithText("OK").performClick()
        compose.waitUntil(20_000) { vm.message == null }
        compose.waitForIdle()
        assertEquals(
            "the original draft is retained until the confirmed file is ready",
            "Borrador con texto.",
            vm.importDraft?.text,
        )
        compose.onNodeWithTag("import-replace-confirm").performClick()
        compose.waitUntil(20_000) { vm.importDraft?.text == "Archivo pendiente exacto." }
        compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
        compose.waitForIdle()
        assertNull("the admitted confirmation completed", vm.pendingFileImport)
        assertFalse("the read must not leave a stuck preparing flag", vm.importPreparing)
        assertEquals(0, count("documents"))

        // After the file slot is settled, a Share is admitted normally.
        scenario.onActivity { activity ->
            activity.onNewIntent(shareIntent("Share admitido después."))
        }
        compose.waitUntil(20_000) { vm.pendingShareReplace?.text == "Share admitido después." }
        compose.waitForIdle()
        assertEquals(0, count("documents"))
    }

    @Test
    fun aRejectedShareDoesNotInvalidateAnAdmittedFileRead() {
        // Ordinary launcher route with no draft, so the picked file starts a real read.
        val scenario = launchWithShareIntent(
            Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
            },
        )
        val vm = viewModel(scenario)
        compose.waitUntil(20_000) { vm.importDraftRestored }
        compose.waitForIdle()
        assertNull(vm.importDraft)

        val file = java.io.File(context.filesDir, "held.txt")
        file.writeText("Contenido del archivo retenido.")
        // Hold the actual read with the existing seam.
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        compose.runOnUiThread {
            vm.importTestSeams.beforeRead = {
                entered.countDown()
                release.await()
            }
        }
        compose.runOnUiThread { vm.importTxt(android.net.Uri.fromFile(file)) }
        assertTrue(
            "the file read must be held",
            entered.await(15, java.util.concurrent.TimeUnit.SECONDS),
        )
        compose.waitForIdle()
        assertTrue("the read owns the flow", vm.importPreparing)

        // A Share while a real file read owns the slot is refused.
        scenario.onActivity { activity ->
            activity.onNewIntent(shareIntent("Share rechazado."))
        }
        compose.waitUntil(20_000) { vm.message != null }
        compose.waitForIdle()
        assertNull("the rejected Share is not queued", vm.pendingShare)

        // Releasing the read must still publish its own result and clear preparing.
        release.countDown()
        compose.waitUntil(20_000) { vm.importDraft?.text == "Contenido del archivo retenido." }
        compose.waitUntil(20_000) { !vm.importPreparing }
        compose.waitForIdle()
        compose.runOnUiThread { vm.importTestSeams.beforeRead = null }
        assertEquals(0, count("documents"))
    }

    // ---------------------------------------------------------------- helpers

    private fun shareIntent(
        text: String?,
        action: String = "android.intent.action.SEND",
        type: String = "text/plain",
    ): Intent =
        Intent(action).apply {
            this.type = type
            addCategory(Intent.CATEGORY_DEFAULT)
            // Restrict the implicit intent to this app so the system resolver selects it
            // deterministically; the delivery still goes through the real manifest filter
            // and Activity lifecycle, not a direct ViewModel call.
            setPackage(context.packageName)
            if (text != null) putExtra(Intent.EXTRA_TEXT, text)
        }

    private fun launchWithShare(text: String?): ActivityScenario<MainActivity> =
        launchWithShareIntent(shareIntent(text))

    private fun launchWithShareIntent(intent: Intent): ActivityScenario<MainActivity> {
        val scenario = ActivityScenario.launch<MainActivity>(intent)
        scenarios += scenario
        scenario.onActivity { activities += it }
        return scenario
    }

    private fun viewModel(scenario: ActivityScenario<MainActivity>): AppViewModel {
        lateinit var vm: AppViewModel
        scenario.onActivity { activity ->
            vm = androidx.lifecycle.ViewModelProvider(activity)[AppViewModel::class.java]
        }
        return vm
    }

    private fun count(table: String): Int =
        repository.databaseForTests().rawQuery("SELECT COUNT(*) FROM $table", null).use {
            it.moveToFirst(); it.getInt(0)
        }

    private val draftFile: java.io.File
        get() = java.io.File(context.noBackupFilesDir, UI_DRAFT)

    companion object {
        private const val UI_DB = "share-text-ui.db"
        private const val UI_DRAFT = "share-text-ui-draft.json"

        @JvmStatic
        @BeforeClass
        fun setUpClass() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            context.deleteDatabase(UI_DB)
            val application = context.applicationContext as IntegrationApplication
            application.installTestContainer(AppContainer(application, UI_DB, UI_DRAFT))
        }

        @JvmStatic
        @AfterClass
        fun tearDownClass() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val application = context.applicationContext as IntegrationApplication
            application.restoreProductionContainer()
            context.deleteDatabase(UI_DB)
            java.io.File(context.noBackupFilesDir, UI_DRAFT).delete()
        }
    }
}
