package net.awkay.spanishreader.integration

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The actual Activity Result lifecycle of the one OpenDocument picker.
 *
 * The ViewModel owns the single launch slot; the composition only registers the launcher.
 * These tests therefore drive the *registered* callback through an injected
 * `ActivityResultRegistry`, including across an Activity recreation, instead of calling
 * `importTxt` directly. That is what proves the retained ViewModel keeps ownership of an
 * outstanding picker and that a real cancellation or result is consumed exactly once.
 */
@RunWith(AndroidJUnit4::class)
class FilePickerRegistryLifecycleTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private lateinit var context: Context
    private lateinit var repository: UserRepository
    private lateinit var registry: RecordingRegistry
    private val scenarios = mutableListOf<ActivityScenario<MainActivity>>()
    private val activities = mutableListOf<MainActivity>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val application = context.applicationContext as IntegrationApplication
        repository = application.container.userRepository
        val db = repository.databaseForTests()
        db.execSQL("DELETE FROM lookup_candidates")
        db.execSQL("DELETE FROM lookup_events")
        db.execSQL("DELETE FROM reading_progress")
        db.execSQL("DELETE FROM document_blocks")
        db.execSQL("DELETE FROM documents")
        db.execSQL("DELETE FROM saved_words")
        java.io.File(context.noBackupFilesDir, ImportDraftStore.FILE_NAME).delete()
        application.container.importDraftStore.beforeLoadForTest = null
        registry = RecordingRegistry()
        application.filePickerRegistryForTest = registry
        awaitNoMainActivity()
    }

    @After
    fun tearDown() {
        (context.applicationContext as IntegrationApplication).filePickerRegistryForTest = null
        activities.forEach { activity -> runCatching { activity.finish() } }
        activities.clear()
        scenarios.forEach { scenario -> runCatching { scenario.close() } }
        scenarios.clear()
        awaitNoMainActivity()
    }

    /**
     * A cancelled picker survives an Activity recreation: the retained ViewModel still
     * owns the slot, the real callback releases it exactly once, and Share is admissible
     * again immediately. A competing Share cannot take the slot while the picker is open.
     */
    @Test
    fun aCancelledPickerSurvivesRecreationAndReleasesTheSlotExactlyOnce() {
        val scenario = launchLauncherRoute()
        val vm = viewModel(scenario)
        compose.waitUntil(20_000) { vm.importDraftRestored }
        compose.waitForIdle()
        assertNull(vm.importDraft)

        pressLoadTxt()
        assertEquals("the registered launcher must actually start", 1, registry.launches.size)
        assertTrue("the ViewModel owns the outstanding launch", vm.pickerLaunchPending)

        // A single registry launcher cannot start a second request while one is outstanding.
        pressLoadTxt()
        assertEquals("no second picker may start", 1, registry.launches.size)

        // A competing Share is refused explicitly and must not take the picker's slot.
        scenario.onActivity { activity ->
            val launchIntent = activity.intent
            activity.onNewIntent(shareIntent("Share competidor."))
            // Test bookkeeping only: ActivityScenario tracks its own launch intent and
            // stops seeing lifecycle events once a warm send replaced it, which would make
            // `recreate()` below unable to observe the recreated instance.
            activity.setIntent(launchIntent)
        }
        compose.waitUntil(20_000) { vm.message != null }
        compose.waitForIdle()
        assertNull("the competing Share is not queued", vm.pendingShare)
        assertTrue("the picker keeps the slot", vm.pickerLaunchPending)
        compose.runOnUiThread { vm.clearMessage() }
        compose.waitForIdle()

        // Recreate with the picker outstanding: the ViewModel is retained and keeps the
        // launch, and the re-registered launcher can still deliver its result.
        scenario.recreate()
        val restored = viewModel(scenario)
        assertSame("the ViewModel must survive recreation", vm, restored)
        assertTrue("the outstanding launch must survive recreation", restored.pickerLaunchPending)
        waitForLibraryControls()

        // The real cancellation callback, through the registry, consumes the launch once.
        registry.dispatch(Activity.RESULT_CANCELED, null)
        compose.waitUntil(20_000) { !restored.pickerLaunchPending }
        compose.waitForIdle()
        assertNull("cancellation opens no editor", restored.importDraft)
        assertTrue(restored.screen is Screen.Library)
        assertEquals("cancellation commits nothing", 0, count("documents"))

        // A duplicate/late callback must not resurrect the slot or adopt anything.
        // A duplicate/late callback must not resurrect the slot or adopt anything; the
        // registry may already consider the request finished, so only the state is fixed.
        registry.dispatchIgnoringDelivery(Activity.RESULT_CANCELED, null)
        compose.waitForIdle()
        assertFalse(restored.pickerLaunchPending)
        assertNull(restored.importDraft)

        // Share is immediately admissible again on the same retained ViewModel: it is
        // adopted straight into the empty editor instead of being refused.
        scenario.onActivity { activity ->
            activity.onNewIntent(shareIntent("Compartido tras cancelar."))
        }
        compose.waitUntil(20_000) { restored.importDraft?.text == "Compartido tras cancelar." }
        compose.waitUntil(20_000) { restored.importPreview is ImportPreview.Ready }
        compose.waitForIdle()
        assertNull("the admitted Share was adopted", restored.pendingShare)
        assertNull("no refusal message may appear", restored.message)
        assertTrue(restored.screen is Screen.Import)
        assertEquals("a Share still commits nothing", 0, count("documents"))
    }

    /**
     * A non-null picker result delivered after recreation reaches the exact file editor
     * and preview, releases the launch, and performs no premature database write.
     */
    @Test
    fun aPickedFileAfterRecreationReachesTheEditorWithItsExactText() {
        val file = java.io.File(context.filesDir, "lifecycle.txt")
        file.writeText("Contenido exacto del archivo elegido.")

        val scenario = launchLauncherRoute()
        val vm = viewModel(scenario)
        compose.waitUntil(20_000) { vm.importDraftRestored }
        compose.waitForIdle()

        pressLoadTxt()
        assertEquals(1, registry.launches.size)
        assertTrue(vm.pickerLaunchPending)

        scenario.recreate()
        val restored = viewModel(scenario)
        assertSame(vm, restored)
        assertTrue(restored.pickerLaunchPending)
        waitForLibraryControls()

        registry.dispatch(Activity.RESULT_OK, pickedFileIntent(file))
        compose.waitUntil(20_000) { restored.importDraft?.text == "Contenido exacto del archivo elegido." }
        compose.waitUntil(20_000) { restored.importPreview is ImportPreview.Ready }
        compose.waitForIdle()

        assertFalse("the launch must be released by its own result", restored.pickerLaunchPending)
        assertTrue("the file opens in the editor", restored.screen is Screen.Import)
        assertEquals(
            "the exact source text is retained",
            "Contenido exacto del archivo elegido.",
            restored.importDraft?.text,
        )
        assertNotNull("a TXT keeps its decoded original document", restored.importDraft?.original)
        assertEquals(0, count("documents"))
        assertEquals(0, count("reading_progress"))
        assertEquals(0, count("lookup_events"))

        // The same result must not be adopted twice or reopen a read.
        registry.dispatchIgnoringDelivery(Activity.RESULT_OK, pickedFileIntent(file))
        compose.waitForIdle()
        assertFalse(restored.pickerLaunchPending)
        assertEquals("Contenido exacto del archivo elegido.", restored.importDraft?.text)
        assertEquals(0, count("documents"))
    }

    // ---------------------------------------------------------------- helpers

    private fun RecordingRegistry.dispatch(resultCode: Int, data: Intent?) {
        val launch = launches.last()
        var delivered = false
        compose.runOnUiThread {
            delivered = dispatchResult(launch.requestCode, resultCode, data)
        }
        assertTrue("the registered callback must receive the result", delivered)
    }

    private fun RecordingRegistry.dispatchIgnoringDelivery(resultCode: Int, data: Intent?) {
        val launch = launches.last()
        compose.runOnUiThread { dispatchResult(launch.requestCode, resultCode, data) }
    }

    private fun pressLoadTxt() {
        waitForLibraryControls()
        compose.onNodeWithTag("bento-file").performClick()
        compose.waitForIdle()
    }

    private fun waitForLibraryControls() {
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("bento-file").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun pickedFileIntent(file: java.io.File): Intent =
        Intent().apply { data = android.net.Uri.fromFile(file) }

    private fun shareIntent(text: String): Intent =
        Intent("android.intent.action.SEND").apply {
            type = "text/plain"
            addCategory(Intent.CATEGORY_DEFAULT)
            setPackage(context.packageName)
            putExtra(Intent.EXTRA_TEXT, text)
        }

    private fun launchLauncherRoute(): ActivityScenario<MainActivity> {
        val scenario = ActivityScenario.launch<MainActivity>(
            Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
            },
        )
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

    /** Records the real launch instead of opening SAF, so its callback can be dispatched. */
    private class RecordingRegistry : ActivityResultRegistry() {
        data class Launch(val requestCode: Int, val input: Any?)

        val launches = mutableListOf<Launch>()

        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?,
        ) {
            launches += Launch(requestCode, input)
        }
    }

    companion object {
        private const val UI_DB = "file-picker-registry-ui.db"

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
