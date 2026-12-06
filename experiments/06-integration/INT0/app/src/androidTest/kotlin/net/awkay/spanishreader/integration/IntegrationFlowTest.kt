package net.awkay.spanishreader.integration

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
import org.junit.AfterClass
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test

class IntegrationFlowTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    /**
     * These flows start from Library and write real lookups, so they run on their own
     * isolated database. The Activity composes before @Before runs, so the one-shot
     * startup resume may have opened a document from the shared DB; a dedicated empty
     * database makes every run start from an empty library. The resume behaviour itself
     * is covered by ReaderResumeTest.
     */
    @Before
    fun returnToLibrary() {
        compose.runOnUiThread {
            androidx.lifecycle.ViewModelProvider(compose.activity)[AppViewModel::class.java]
                .showLibrary()
        }
        compose.waitForIdle()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithText("Paste text").fetchSemanticsNodes().isNotEmpty()
        }
    }

    companion object {
        private const val UI_DB = "integration-flow-ui.db"

        @JvmStatic
        @BeforeClass
        fun installIsolatedLibrary() {
            val context = androidx.test.core.app.ApplicationProvider
                .getApplicationContext<android.content.Context>()
            context.deleteDatabase(UI_DB)
            val application = context.applicationContext as IntegrationApplication
            application.installTestContainer(AppContainer(application, UI_DB))
        }

        @JvmStatic
        @AfterClass
        fun restoreLibrary() {
            val context = androidx.test.core.app.ApplicationProvider
                .getApplicationContext<android.content.Context>()
            val application = context.applicationContext as IntegrationApplication
            application.restoreProductionContainer()
            context.deleteDatabase(UI_DB)
        }
    }

    @Test
    fun pasteSampleOpenReaderLookupAndCard() {
        compose.onNodeWithText("Paste text").performClick()
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Use sample text").performClick()
        waitForImportPreview()
        compose.onNodeWithText("Start reading").performClick()

        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("reader-paragraph-0").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("reader-paragraph-0").performTouchInput {
            click(Offset(20f, 20f))
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("quick-popover").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithTag("full-card").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("quick-popover").assertExists()
        // The popover now exposes the full card through a compact icon action with an
        // explicit accessible name instead of a "More" text row.
        compose.onNodeWithTag("bubble-more").performClick()
        compose.onNodeWithTag("full-card").assertExists()
        compose.onNodeWithTag("full-card-word").assertExists()
    }

    @Test
    fun outsideTapClosesQuickPopoverAndKeepsReader() {
        openSampleReader()
        compose.onNodeWithTag("reader-paragraph-0").performTouchInput { click(Offset(20f, 20f)) }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("quick-popover").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("reader-root").performTouchInput {
            click(Offset(width / 2f, 120f))
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("quick-popover").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithTag("reader-paragraph-0").assertExists()
    }

    @Test
    fun backClosesQuickPopoverWithoutLeavingReader() {
        openSampleReader()
        compose.onNodeWithTag("reader-paragraph-0").performTouchInput { click(Offset(20f, 20f)) }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("quick-popover").fetchSemanticsNodes().isNotEmpty()
        }
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("quick-popover").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithTag("reader-paragraph-0").assertExists()
    }

    @Test
    fun xClosesFullWordCardAndKeepsReader() {
        openSampleReader()
        compose.onNodeWithTag("reader-paragraph-0").performTouchInput { click(Offset(20f, 20f)) }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("quick-popover").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("bubble-more").performClick()
        compose.onNodeWithTag("full-card").assertExists()
        compose.onNodeWithContentDescription("Close card").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("full-card").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithTag("reader-paragraph-0").assertExists()
    }

    @Test
    fun outsideTapClosesFullWordCardAndKeepsReader() {
        openSampleReader()
        compose.onNodeWithTag("reader-paragraph-0").performTouchInput { click(Offset(20f, 20f)) }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("quick-popover").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("bubble-more").performClick()
        compose.onNodeWithTag("full-card").assertExists()
        compose.onNodeWithTag("reader-root").performTouchInput {
            click(Offset(width / 2f, 120f))
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("full-card").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithTag("reader-paragraph-0").assertExists()
    }

    @Test
    fun backClosesFullWordCardAndKeepsReader() {
        openSampleReader()
        compose.onNodeWithTag("reader-paragraph-0").performTouchInput { click(Offset(20f, 20f)) }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("quick-popover").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("bubble-more").performClick()
        compose.onNodeWithTag("full-card").assertExists()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("full-card").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithTag("reader-paragraph-0").assertExists()
    }

    /** The preview and its word count are prepared off the main thread. */
    private fun waitForImportPreview() {
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("import-word-count").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
    }

    private fun openSampleReader() {
        repeat(4) {
            if (compose.onAllNodesWithText("Paste text").fetchSemanticsNodes().isNotEmpty()) {
                compose.onNodeWithText("Paste text").performClick()
        compose.onNodeWithContentDescription("More options").performClick()
                compose.onNodeWithText("Use sample text").performClick()
                waitForImportPreview()
                compose.onNodeWithText("Start reading").performClick()
                compose.waitUntil(10_000) {
                    compose.onAllNodesWithTag("reader-paragraph-0").fetchSemanticsNodes().isNotEmpty()
                }
                return
            }
            compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
        }
        error("Library was not reached")
    }

    @Test
    fun keyDraftIsNotRestoredAfterActivityRecreation() {
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithTag("deepseek-key-field").performTextInput("dummy-not-a-key")
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        val text = compose.onNodeWithTag("deepseek-key-field")
            .fetchSemanticsNode()
            .config[SemanticsProperties.EditableText]
            .text
        assertEquals("", text)
    }
}
