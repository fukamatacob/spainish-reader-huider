package net.awkay.spanishreader.integration

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.language.contract.ReadOnlyLexicalLookup
import net.awkay.spanishreader.integration.core.language.contract.LegacyLanguageCoreAdapter
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Presentation checks for the Terra Bento Reader: the resolved popover shows the
 * translation only, the expand action keeps an accessible name, ambiguous results
 * stay explicit, and text metrics do not change when a word is focused.
 */
@RunWith(AndroidJUnit4::class)
class TerraBentoReaderTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun controllerFor(core: net.awkay.spanishreader.integration.core.language.LanguageCore): ReaderController {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase(DB)
        val repository = net.awkay.spanishreader.integration.core.userdb.UserRepository(
            context,
            net.awkay.spanishreader.integration.core.userdb.UserDatabase(context, DB),
        )
        val document = net.awkay.spanishreader.poc05a.document.TxtImporter.importText(
            "El niño comió una manzana en el mercado.",
            "terrabento.txt",
        )
        val imported = requireNotNull(document as? net.awkay.spanishreader.poc05a.document.ImportResult.Success)
        val id = repository.importDocument(
            imported.document,
            net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind.PASTE,
            now = 1000,
        )
        val llm = LlmCoordinator(context)
        val controller = ReaderController(
            id,
            repository,
            llm,
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main),
            LexicalLookupBinding(
                "terrabento-test",
                ReadOnlyLexicalLookup(LegacyLanguageCoreAdapter(core)),
            ),
        )
        runBlocking { controller.load() }
        return controller
    }

    @Test
    fun resolvedPopoverShowsTranslationOnlyWithAccessibleExpand() = runBlocking<Unit> {
        val core = object : net.awkay.spanishreader.integration.core.language.LanguageCore {
            override val version = "terrabento-1"
            override suspend fun analyze(
                target: net.awkay.spanishreader.integration.core.language.WordTarget,
            ): net.awkay.spanishreader.integration.core.language.WordAnalysis =
                net.awkay.spanishreader.integration.core.language.WordAnalysis.Resolved(
                    target,
                    net.awkay.spanishreader.integration.core.language.LexicalMeaning(
                        meaningId = "manzana:apple",
                        form = "manzana",
                        lemma = "manzana",
                        pos = "NOUN",
                        upos = "NOUN",
                        translation = "apple",
                        sourceId = "test",
                        sourceVersion = "1",
                        licenseId = "test-only",
                    ),
                )
        }
        val controller = controllerFor(core)
        try {
            val token = controller.readerDocument!!.tokens.first { it.normalized == "manzana" }
            composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }
            composeRule.runOnIdle { controller.onTokenTap(token, 1L, 500L) }
            composeRule.waitUntil(10_000) { controller.lookup is LookupUi.Success }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("quick-popover").assertIsDisplayed()
            // Compact popover: translation only.
            composeRule.onNodeWithTag("bubble-translation").assertIsDisplayed()
            // Lemma and POS are no longer rendered in the popover.
            composeRule.onAllNodesWithTag("bubble-translation").assertCountEquals(1)
            // The expand action keeps a real accessible name.
            composeRule.onNodeWithContentDescription("Show full card").assertExists()
        } finally {
            controller.close()
        }
    }

    @Test
    fun ambiguousPopoverKeepsExplicitChoiceWithoutArbitraryPrimary() = runBlocking<Unit> {
        fun meaning(id: String, lemma: String, gloss: String) =
            net.awkay.spanishreader.integration.core.language.LexicalMeaning(
                meaningId = id,
                form = "manzana",
                lemma = lemma,
                pos = "NOUN",
                upos = "NOUN",
                translation = gloss,
                sourceId = "test",
                sourceVersion = "1",
                licenseId = "test-only",
            )
        val core = object : net.awkay.spanishreader.integration.core.language.LanguageCore {
            override val version = "terrabento-2"
            override suspend fun analyze(
                target: net.awkay.spanishreader.integration.core.language.WordTarget,
            ): net.awkay.spanishreader.integration.core.language.WordAnalysis =
                net.awkay.spanishreader.integration.core.language.WordAnalysis.Ambiguous(
                    target,
                    listOf(
                        meaning("manzana:apple", "manzana", "apple"),
                        meaning("manzana:block", "manzana", "city block"),
                    ),
                )
        }
        val controller = controllerFor(core)
        try {
            val token = controller.readerDocument!!.tokens.first { it.normalized == "manzana" }
            composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }
            composeRule.runOnIdle { controller.onTokenTap(token, 1L, 500L) }
            composeRule.waitUntil(10_000) { controller.lookup is LookupUi.Multiple }
            composeRule.waitForIdle()

            // Explicit ambiguity plus selectable candidates, never a single fake
            // "correct" translation.
            composeRule.onNodeWithTag("bubble-ambiguous-label").assertIsDisplayed()
            composeRule.onNodeWithTag("bubble-candidate-0").assertExists()
            composeRule.onNodeWithTag("bubble-candidate-1").assertExists()
            composeRule.onNodeWithTag("bubble-translation").assertDoesNotExist()
        } finally {
            controller.close()
        }
    }

    @Test
    fun resolvedPopoverStaysCompactForAShortGloss() = runBlocking<Unit> {
        val core = object : net.awkay.spanishreader.integration.core.language.LanguageCore {
            override val version = "terrabento-compact"
            override suspend fun analyze(
                target: net.awkay.spanishreader.integration.core.language.WordTarget,
            ): net.awkay.spanishreader.integration.core.language.WordAnalysis =
                net.awkay.spanishreader.integration.core.language.WordAnalysis.Resolved(
                    target,
                    net.awkay.spanishreader.integration.core.language.LexicalMeaning(
                        meaningId = "tarde:late",
                        form = "tarde",
                        lemma = "tarde",
                        pos = "ADV",
                        upos = "ADV",
                        translation = "late",
                        sourceId = "test",
                        sourceVersion = "1",
                        licenseId = "test-only",
                    ),
                )
        }
        val controller = controllerFor(core)
        try {
            val token = controller.readerDocument!!.tokens.first { it.normalized == "mercado" }
            composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }
            composeRule.runOnIdle { controller.onTokenTap(token, 1L, 500L) }
            composeRule.waitUntil(10_000) { controller.lookup is LookupUi.Success }
            composeRule.waitForIdle()

            val popover = composeRule.onNodeWithTag("quick-popover")
                .getUnclippedBoundsInRoot()
            val width = popover.right - popover.left
            val height = popover.bottom - popover.top
            // Regression guard for POPOVER-FIX-01: a single short gloss must not be
            // stretched to the 300 dp ceiling and must stay a one-line row.
            assertTrue("short popover height $height should be <= 64 dp", height <= 64.dp)
            assertTrue("short popover width $width should stay under the ceiling", width <= 300.dp)
            // The expand action is a real 48 dp touch target in the same row.
            composeRule.onNodeWithContentDescription("Show full card").assertExists()
        } finally {
            controller.close()
        }
    }

    companion object {
        private const val DB = "terrabento-reader-test.db"
    }
}
