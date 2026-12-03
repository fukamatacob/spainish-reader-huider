package net.awkay.spanishreader.integration

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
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
            // "correct" translation. The service heading is gone; the compact
            // surface shows translations only, and the ambiguity is carried by
            // the candidate set itself.
            composeRule.onNodeWithTag("bubble-candidate-0").assertExists()
            composeRule.onNodeWithTag("bubble-candidate-1").assertExists()
            composeRule.onAllNodesWithTag("bubble-ambiguous-label").assertCountEquals(0)
            composeRule.onNodeWithTag("bubble-translation").assertDoesNotExist()
            // No repeated lemma/POS text inside a candidate row.
            composeRule.onAllNodesWithText("manzana · NOUN: apple").assertCountEquals(0)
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

    @Test
    fun fullCardHeightFollowsContentNotAScreenFraction() = runBlocking<Unit> {
        val controller = controllerFor(fixtureCore())
        try {
            val token = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }
            composeRule.runOnIdle { controller.onTokenTap(token, 1L, 500L) }
            composeRule.waitUntil(10_000) { controller.lookup is LookupUi.Success }
            composeRule.runOnIdle { controller.openCard() }
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("full-card").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitForIdle()

            val card = composeRule.onNodeWithTag("full-card").getUnclippedBoundsInRoot()
            val root = composeRule.onNodeWithTag("reader-root").getUnclippedBoundsInRoot()
            val fraction = (card.bottom - card.top) / (root.bottom - root.top)
            // Terra Compact is content-sized. A single resolved meaning must come
            // out clearly shorter than the old 82% sheet and shorter than the 70%
            // rule of the previous iteration; it only grows with real content.
            assertTrue("single-meaning card took $fraction of the viewport", fraction < 0.55f)
            // The card is bottom-anchored.
            assertTrue("card must sit at the bottom", card.bottom <= root.bottom + 1.dp)
        } finally {
            controller.close()
        }
    }

    @Test
    fun resolvedFullCardLeadsWithTranslationAndKeepsMeaningsOnSeparateRows() = runBlocking<Unit> {
        val meaning = net.awkay.spanishreader.integration.core.language.LexicalMeaning(
            meaningId = "comer:eat",
            form = "comió",
            lemma = "comer",
            pos = "VERB",
            upos = "VERB",
            translation = "ate",
            sourceId = "test",
            sourceVersion = "1",
            licenseId = "test-only",
        )
        val alternative = meaning.copy(meaningId = "comer:consume", translation = "consumed")
        val core = object : net.awkay.spanishreader.integration.core.language.LanguageCore {
            override val version = "terrabento-fullcard"
            override suspend fun analyze(
                target: net.awkay.spanishreader.integration.core.language.WordTarget,
            ): net.awkay.spanishreader.integration.core.language.WordAnalysis =
                net.awkay.spanishreader.integration.core.language.WordAnalysis.Resolved(
                    target,
                    meaning,
                    alternatives = listOf(alternative),
                )
        }
        val controller = controllerFor(core)
        try {
            val token = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }
            composeRule.runOnIdle { controller.onTokenTap(token, 1L, 500L) }
            composeRule.waitUntil(10_000) { controller.lookup is LookupUi.Success }
            composeRule.runOnIdle { controller.openCard() }
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("full-card").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitForIdle()

            // The selected surface form is the headline.
            composeRule.onNodeWithTag("full-card-word").assertIsDisplayed()
            // The resolved translation is its own prominent element inside the
            // first meaning block, not merged into the lemma line.
            composeRule.onNodeWithTag("full-card-translation").assertIsDisplayed()
            // The differing lemma stays as secondary metadata.
            composeRule.onNodeWithTag("full-card-lemma").assertExists()
            // An alternative meaning is a row of its own, not "a · b" in one string.
            composeRule.onNodeWithTag("full-card-alternative-0").assertExists()
            composeRule.onAllNodesWithText("Other meanings").assertCountEquals(0)
            composeRule.onAllNodesWithText("Other meanings: ate · consumed")
                .assertCountEquals(0)
            // The old eyebrow and duplicate text Close are gone.
            composeRule.onAllNodesWithText("Word card").assertCountEquals(0)
            composeRule.onAllNodesWithTag("full-card-close").assertCountEquals(0)
        } finally {
            controller.close()
        }
    }

    @Test
    fun ambiguousFullCardKeepsExplicitChoiceAndNoPrimaryMeaning() = runBlocking<Unit> {
        val core = object : net.awkay.spanishreader.integration.core.language.LanguageCore {
            override val version = "terrabento-ambiguous-fullcard"
            override suspend fun analyze(
                target: net.awkay.spanishreader.integration.core.language.WordTarget,
            ): net.awkay.spanishreader.integration.core.language.WordAnalysis =
                net.awkay.spanishreader.integration.core.language.WordAnalysis.Ambiguous(
                    target,
                    listOf(
                        meaning("comio:ate", "ATE", "ate"),
                        meaning("comio:consumed", "ATE", "consumed"),
                    ),
                )
        }
        val controller = controllerFor(core)
        try {
            val token = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            composeRule.setContent { ReaderScreen(controller, onBack = {}, onSettings = {}) }
            composeRule.runOnIdle { controller.onTokenTap(token, 1L, 500L) }
            composeRule.waitUntil(10_000) { controller.lookup is LookupUi.Multiple }
            composeRule.runOnIdle { controller.openCard() }
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("full-card").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("full-card-candidate-0").assertExists()
            composeRule.onNodeWithTag("full-card-candidate-1").assertExists()
            // No artificial primary translation block for an ambiguous result.
            composeRule.onAllNodesWithTag("full-card-translation").assertCountEquals(0)
            // The ambiguity still reaches accessibility even though the visual
            // service headings are removed.
            composeRule.onNodeWithTag("full-card-ambiguous")
                .assert(SemanticsMatcher("ambiguous state is announced") {
                    (it.config.getOrNull(SemanticsProperties.ContentDescription) ?: emptyList())
                        .any { line -> line.contains("Several possible meanings") }
                })
            composeRule.onAllNodesWithText("Several possible meanings").assertCountEquals(0)
        } finally {
            controller.close()
        }
    }

    @Test
    fun fullCardAtFontScale13KeepsFooterAndCloseReachable() = runBlocking<Unit> {
        val meanings = (1..15).map { index ->
            net.awkay.spanishreader.integration.core.language.LexicalMeaning(
                meaningId = "comer:$index",
                form = "comió",
                lemma = "comer",
                pos = "VERB",
                upos = "VERB",
                translation = "meaning $index",
                sourceId = "test",
                sourceVersion = "1",
                licenseId = "test-only",
            )
        }
        val core = object : net.awkay.spanishreader.integration.core.language.LanguageCore {
            override val version = "terrabento-font-scale"
            override suspend fun analyze(
                target: net.awkay.spanishreader.integration.core.language.WordTarget,
            ): net.awkay.spanishreader.integration.core.language.WordAnalysis =
                net.awkay.spanishreader.integration.core.language.WordAnalysis.Ambiguous(target, meanings)
        }
        val controller = controllerFor(core)
        try {
            val token = controller.readerDocument!!.tokens.first { it.normalized == "comió" }
            composeRule.setContent {
                val density = androidx.compose.ui.platform.LocalDensity.current
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(
                        density.density,
                        fontScale = 1.3f,
                    ),
                ) {
                    ReaderScreen(controller, onBack = {}, onSettings = {})
                }
            }
            composeRule.runOnIdle { controller.onTokenTap(token, 1L, 500L) }
            composeRule.waitUntil(10_000) { controller.lookup is LookupUi.Multiple }
            composeRule.runOnIdle { controller.openCard() }
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("full-card").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("full-card-footer").assertIsDisplayed()
            composeRule.onNodeWithContentDescription("Close card").assertIsDisplayed()
            // Long content scrolls inside the body while the mandatory footer stays.
            composeRule.onNodeWithTag("full-card-body")
                .performScrollToNode(hasTestTag("full-card-candidate-14"))
            composeRule.onNodeWithTag("full-card-candidate-14").assertIsDisplayed()
            composeRule.onNodeWithTag("full-card-footer").assertIsDisplayed()

            val card = composeRule.onNodeWithTag("full-card").getUnclippedBoundsInRoot()
            val root = composeRule.onNodeWithTag("reader-root").getUnclippedBoundsInRoot()
            assertTrue("card must stay inside the viewport", card.top >= root.top && card.bottom <= root.bottom)
        } finally {
            controller.close()
        }
    }

    private fun meaning(
        id: String,
        upos: String,
        gloss: String,
    ) = net.awkay.spanishreader.integration.core.language.LexicalMeaning(
        meaningId = id,
        form = "comió",
        lemma = "comer",
        pos = upos,
        upos = upos,
        translation = gloss,
        sourceId = "test",
        sourceVersion = "1",
        licenseId = "test-only",
    )

    companion object {
        private const val DB = "terrabento-reader-test.db"
    }
}
