package net.awkay.spanishreader.integration

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Regression for ALPHA-TXT-IMPORT-CRASH-01.
 *
 * A large but valid draft used to be laid out by the multi-line editor at its full
 * text height. Around 1,630 rendered lines that exceeds Compose's packed constraint
 * limit (2^18 - 1 = 262,143 px) and the measure pass throws
 * `IllegalArgumentException: Can't represent a width of ... and height of ... in
 * Constraints`, killing the process before the user can act.
 *
 * The draft is well inside the import limits (2,000,000 UTF-16 units), so the file was
 * valid and the crash was purely a layout problem.
 */
@RunWith(AndroidJUnit4::class)
class ImportLargeDraftTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun viewModel(): AppViewModel =
        ViewModelProvider(compose.activity)[AppViewModel::class.java]

    /** ~120k UTF-16 units over ~2,600 short lines: valid, and past the old limit. */
    private fun largeDraft(): String {
        val line = "El niño comió una manzana en el mercado y la ventana estaba abierta."
        return buildString {
            var i = 0
            while (length < 120_000) {
                append(line)
                append('\n')
                i++
                if (i % 12 == 0) append('\n')
            }
        }
    }

    @Test
    fun aLargeValidDraftOpensTheEditorWithoutExceedingTheConstraintLimit() {
        val text = largeDraft()
        assertTrue("the fixture must exceed the constraint limit", text.length >= 120_000)

        compose.waitUntil(20_000) { viewModel().importDraftRestored }
        compose.waitUntil(15_000) {
            compose.onAllNodesWithText("Paste text").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Paste text").performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("import-editor").fetchSemanticsNodes().isNotEmpty()
        }

        // The regression fires during the measure pass triggered by this edit: on the
        // unfixed build the process dies here with the Constraints IllegalArgumentException.
        compose.onNodeWithTag("import-text").performTextReplacement(text)
        compose.waitForIdle()

        // waitForIdle measures and lays out but does not draw, and the production crash
        // is thrown from AndroidComposeView.dispatchDraw -> measureAndLayout. Force a
        // real draw so the same code path runs here as on a device.
        compose.onNodeWithTag("import-editor").captureToImage()

        // The editor must still be alive and must hold the whole draft, not a truncation.
        assertTrue(
            "the editor must remain on screen after a large draft",
            compose.onAllNodesWithTag("import-text").fetchSemanticsNodes().isNotEmpty(),
        )
        val editable = compose.onNodeWithTag("import-text")
            .fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        assertEquals("the draft must not be truncated", text.length, editable.length)

        // And the ViewModel must keep the same text that will be parsed and committed.
        assertEquals(text, viewModel().importDraft?.text)
    }
}
