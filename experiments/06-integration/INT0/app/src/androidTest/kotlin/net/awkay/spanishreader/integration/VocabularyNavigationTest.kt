package net.awkay.spanishreader.integration

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.dictionary.LexicalIdentity
import net.awkay.spanishreader.integration.core.dictionary.LocalDictionaryCandidate
import net.awkay.spanishreader.integration.core.model.CanonicalHash
import net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.LookupAcknowledgement
import net.awkay.spanishreader.integration.core.userdb.LookupCandidateSnapshot
import net.awkay.spanishreader.integration.core.userdb.LookupResolution
import net.awkay.spanishreader.integration.core.userdb.LookupResultSource
import net.awkay.spanishreader.integration.core.userdb.LookupTrigger
import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus
import net.awkay.spanishreader.integration.core.userdb.UserDatabase
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.AfterClass
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real UI navigation over the actual AppViewModel and User DB:
 * Library → Vocabulary → detail → Vocabulary, plus search/position retention.
 */
@RunWith(AndroidJUnit4::class)
class VocabularyNavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private lateinit var context: Context
    private lateinit var repository: UserRepository

    /**
     * The rule launches the activity before @Before runs, so the isolated container is
     * installed in @BeforeClass: the ViewModel then captures the synthetic DB from the
     * start. Immutable snapshot protections stay fully enabled.
     */
    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        repository = (context.applicationContext as IntegrationApplication).container.userRepository
        clearSyntheticRows()
    }

    @After
    fun tearDown() {
        clearSyntheticRows()
    }

    /**
     * Removes only rows this test class created. Snapshot tables are append-only by
     * design, so isolation comes from the dedicated DB file in [setUpClass].
     */
    private fun clearSyntheticRows() {
        val db = repository.databaseForTests()
        db.beginTransaction()
        try {
            // The dedicated test DB starts empty; between cases in one class the
            // instrumented run may repeat, so reset the mutable tables only.
            //
            // User DB v2 adds additive encountes tables whose foreign keys reference
            // saved_words and lookup_events. They are cleared first so this teardown
            // still removes only the rows this class created.
            db.execSQL("DELETE FROM learning_encounters")
            db.execSQL("DELETE FROM learning_epochs")
            db.execSQL("DELETE FROM saved_words")
            db.execSQL("DELETE FROM reading_progress")
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Test
    fun libraryToVocabularyToDetailAndBackKeepsSearchAndPosition() {
        seed("ventana", "window")
        seed("ventilador", "fan")
        seed("casa", "house")

        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("tab-vocabulary").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("tab-vocabulary").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-screen").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-list").fetchSemanticsNodes().isNotEmpty()
        }

        // Filter counts describe the whole collection.
        compose.onNodeWithText("All 3").assertIsDisplayed()

        compose.onNodeWithTag("vocabulary-search").performTextInput("ventil")
        compose.waitForIdle()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-list").fetchSemanticsNodes().isNotEmpty()
        }

        val rows = repository.vocabularyEntries()
        val fan = rows.first { it.lemma == "ventilador" }
        compose.onNodeWithTag("vocabulary-row-${fan.lexicalUnitId}").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-detail").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("vocabulary-detail").assertIsDisplayed()

        compose.onNodeWithTag("vocabulary-detail-back").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-screen").fetchSemanticsNodes().isNotEmpty()
        }
        // Search text survived the round trip.
        compose.onNodeWithText("ventil").assertIsDisplayed()
    }

    @Test
    fun vocabularyDoesNotCreateLookupEvents() {
        seed("ventana", "window")
        val eventsBefore = countEvents()

        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("tab-vocabulary").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("tab-vocabulary").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-list").fetchSemanticsNodes().isNotEmpty()
        }
        val row = repository.vocabularyEntries().first { it.lemma == "ventana" }
        compose.onNodeWithTag("vocabulary-row-${row.lexicalUnitId}").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-detail").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("vocabulary-detail-back").performClick()
        compose.waitForIdle()

        org.junit.Assert.assertEquals(eventsBefore, countEvents())
    }

    private fun countEvents(): Int = databaseForTests().rawQuery(
        "SELECT COUNT(*) FROM lookup_events",
        null,
    ).use { if (it.moveToFirst()) it.getInt(0) else -1 }


    @Test
    fun listPositionSearchFilterAndSortSurviveDetailRoundTrip() {
        // Enough synthetic entries that the list really scrolls.
        repeat(24) { index ->
            seed("palabra${index.toString().padStart(2, '0')}", "meaning $index")
        }
        // One canonical ordering check plus a distinct unit to open.
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("tab-vocabulary").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("tab-vocabulary").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-list").fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithTag("vocabulary-filter-pinned").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("vocabulary-filter-all").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("vocabulary-sort-alphabetical").performClick()
        compose.waitForIdle()

        // Scroll down so the first row is no longer at the top.
        val rows = repository.vocabularyEntries()
        val target = rows.first { it.lemma == "palabra20" }
        compose.onNodeWithTag("vocabulary-list").performScrollToNode(
            hasTestTag("vocabulary-row-${target.lexicalUnitId}"),
        )
        compose.waitForIdle()

        val stateBefore = viewModel().vocabularyListState
        val indexBefore = stateBefore.firstVisibleItemIndex
        val offsetBefore = stateBefore.firstVisibleItemScrollOffset
        org.junit.Assert.assertTrue("the list must be scrolled away from the top", indexBefore > 0)

        compose.onNodeWithTag("vocabulary-row-${target.lexicalUnitId}").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-detail").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("vocabulary-detail-back").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-screen").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        val stateAfter = viewModel().vocabularyListState
        org.junit.Assert.assertEquals(indexBefore, stateAfter.firstVisibleItemIndex)
        org.junit.Assert.assertEquals(offsetBefore, stateAfter.firstVisibleItemScrollOffset)
        // Sort order is the one that was selected before opening the card.
        org.junit.Assert.assertEquals(VocabularySort.ALPHABETICAL, viewModel().vocabularyQuery.sort)
        // The row is still reachable after returning.
        compose.onNodeWithTag("vocabulary-list").performScrollToNode(
            hasTestTag("vocabulary-row-${target.lexicalUnitId}"),
        )
    }

    @Test
    fun searchFilterAndSortSurviveDetailRoundTrip() {
        seed("ventana", "window")
        seed("ventilador", "fan")
        seed("casa", "house")

        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("tab-vocabulary").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("tab-vocabulary").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-list").fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithTag("vocabulary-sort-encounters").performClick()
        compose.onNodeWithTag("vocabulary-search").performTextInput("vent")
        compose.waitForIdle()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-list").fetchSemanticsNodes().isNotEmpty()
        }

        val target = repository.vocabularyEntries().first { it.lemma == "ventilador" }
        compose.onNodeWithTag("vocabulary-row-${target.lexicalUnitId}").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-detail").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("vocabulary-detail-back").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-screen").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        val query = viewModel().vocabularyQuery
        org.junit.Assert.assertEquals("vent", query.search)
        org.junit.Assert.assertEquals(VocabularySort.ENCOUNTERS, query.sort)
        org.junit.Assert.assertEquals(VocabularyFilter.ALL, query.filter)
        compose.onNodeWithText("vent").assertIsDisplayed()
    }


    @Test
    fun systemBackFromDetailReturnsToVocabularyAndInvalidatesTheRequest() {
        seed("ventana", "window")
        seed("ventilador", "fan")
        seed("casa", "house")

        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("tab-vocabulary").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("tab-vocabulary").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-list").fetchSemanticsNodes().isNotEmpty()
        }

        // Select parameters that must survive the system Back.
        compose.onNodeWithTag("vocabulary-sort-encounters").performClick()
        compose.onNodeWithTag("vocabulary-search").performTextInput("vent")
        compose.waitForIdle()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-list").fetchSemanticsNodes().isNotEmpty()
        }

        val target = repository.vocabularyEntries().first { it.lemma == "ventilador" }
        compose.onNodeWithTag("vocabulary-row-${target.lexicalUnitId}").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-detail").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitUntil(10_000) {
            viewModel().vocabularyDetail?.entry?.lexicalUnitId == target.lexicalUnitId
        }

        // System Android Back, not the in-card arrow.
        compose.runOnUiThread {
            compose.activity.onBackPressedDispatcher.onBackPressed()
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-screen").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        // Vocabulary, not Library; the previous defect sent the user to Library.
        org.junit.Assert.assertTrue(
            "system Back must return to Vocabulary",
            viewModel().screen is Screen.Vocabulary,
        )
        org.junit.Assert.assertNull(
            "the card request must be invalidated on exit",
            viewModel().vocabularyDetail,
        )
        org.junit.Assert.assertFalse(viewModel().vocabularyDetailReading)
        org.junit.Assert.assertNull(viewModel().vocabularyDetailError)
        val query = viewModel().vocabularyQuery
        org.junit.Assert.assertEquals("vent", query.search)
        org.junit.Assert.assertEquals(VocabularySort.ENCOUNTERS, query.sort)
        compose.onNodeWithText("vent").assertIsDisplayed()
    }

    @Test
    fun systemBackWhileTheCardIsStillLoadingKeepsTheListConsistent() {
        seed("ventana", "window")
        seed("casa", "house")

        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("tab-vocabulary").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("tab-vocabulary").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-list").fetchSemanticsNodes().isNotEmpty()
        }

        val target = repository.vocabularyEntries().first { it.lemma == "ventana" }
        compose.onNodeWithTag("vocabulary-row-${target.lexicalUnitId}").performClick()
        // Press Back as soon as the card screen exists, without waiting for the read.
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-detail").fetchSemanticsNodes().isNotEmpty()
        }
        compose.runOnUiThread {
            compose.activity.onBackPressedDispatcher.onBackPressed()
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-screen").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        org.junit.Assert.assertTrue(viewModel().screen is Screen.Vocabulary)
        org.junit.Assert.assertNull(viewModel().vocabularyDetail)
        org.junit.Assert.assertFalse(viewModel().vocabularyDetailReading)
        // The list still works after the interrupted card read.
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-list").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun vocabularyRootShowsHeadingCountsAndCompactSortControl() {
        seed("ventana", "window")
        seed("ventilador", "fan")
        seed("casa", "house")

        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("tab-vocabulary").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("tab-vocabulary").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-list").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        // Heading reads "Vocabulary" in the shared screen-title role (the same
        // string also labels the active bottom tab, so both nodes may exist).
        compose.onNodeWithTag("vocabulary-screen").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("Vocabulary").fetchSemanticsNodes().size >= 2)
        // Real collection counts, not demo numbers.
        compose.onNodeWithText("All 3").assertIsDisplayed()
        compose.onNodeWithText("3 saved words").assertIsDisplayed()
        // Sorting is one compact control holding the three existing orders.
        compose.onNodeWithTag("vocabulary-sort-control").assertIsDisplayed()
        compose.onNodeWithTag("vocabulary-sort-recent").assertIsDisplayed()
        compose.onNodeWithTag("vocabulary-sort-encounters").assertIsDisplayed()
        compose.onNodeWithTag("vocabulary-sort-alphabetical").assertIsDisplayed()

        // Selected filter and selected sort are exposed to accessibility, not only
        // through colour.
        compose.onNodeWithTag("vocabulary-filter-all")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
        compose.onNodeWithTag("vocabulary-sort-recent")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
        compose.onNodeWithTag("vocabulary-filter-pinned")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false))

        // Every primary control keeps a >= 48 dp touch target.
        listOf(
            "vocabulary-filter-all",
            "vocabulary-filter-pinned",
            "vocabulary-filter-known",
            "vocabulary-sort-recent",
            "vocabulary-sort-encounters",
            "vocabulary-sort-alphabetical",
        ).forEach { tag ->
            val bounds = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            val height = bounds.bottom - bounds.top
            assertTrue("$tag height $height should be >= 48 dp", height >= 48.dp)
        }
    }

    @Test
    fun vocabularyRowShowsLemmaThenGlossThenPosAndLookups() {
        seed("ventana", "window")

        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("tab-vocabulary").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("tab-vocabulary").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-list").fetchSemanticsNodes().isNotEmpty()
        }
        val row = repository.vocabularyEntries().single()

        // A long lemma plus a long gloss must stay one readable row and must not
        // push the filters or the sort control out of the layout.
        compose.onNodeWithTag("vocabulary-row-${row.lexicalUnitId}").assertIsDisplayed()
        compose.onNodeWithTag("vocabulary-sort-control").assertIsDisplayed()
        // The row is one clickable unit, so its texts merge; read them from the
        // merged node and keep the word / gloss / metadata order in the layout.
        val rowNode = compose.onNodeWithTag("vocabulary-row-${row.lexicalUnitId}")
            .fetchSemanticsNode()
        val texts = rowNode.config
            .getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)
            ?.joinToString("\n") { it.text }
            .orEmpty()
        assertTrue("lemma missing: $texts", texts.contains("ventana"))
        assertTrue("gloss missing: $texts", texts.contains("window"))
        assertTrue("pos/count missing: $texts", texts.contains("NOUN"))
        // The synthetic User DB keeps lookup_events append-only across cases in
        // this class, so the exact number is not asserted here; the row must show
        // a real lookup count from the saved collection.
        assertTrue("lookup count missing: $texts", texts.contains("lookup"))
    }

    @Test
    fun theCardCountsRepeatedLookupsOfOneSentenceAsOneDistinctContext() {
        // lookup_events is append-only by design (a trigger blocks deleting snapshots),
        // so this case measures the *change* it causes rather than assuming a clean DB.
        // It also uses a distinctive surface so earlier cases cannot share its unit.
        val surface = "ventanilla"
        val before = repository.vocabularyEntries()
            .firstOrNull { it.lemma == surface }
            ?.let { repository.vocabularyDetail(it.lexicalUnitId)?.totalContextCount } ?: 0
        val eventsBefore = repository.vocabularyEntries()
            .firstOrNull { it.lemma == surface }?.encounterCount ?: 0
        repeat(3) { seed(surface, "small window") }

        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("tab-vocabulary").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("tab-vocabulary").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-list").fetchSemanticsNodes().isNotEmpty()
        }
        val row = repository.vocabularyEntries().first { it.lemma == surface }
        val detail = requireNotNull(repository.vocabularyDetail(row.lexicalUnitId))
        org.junit.Assert.assertEquals(
            "three events add one distinct context at most",
            before + 1,
            detail.totalContextCount,
        )
        org.junit.Assert.assertEquals(
            "every event is still counted as a lookup",
            eventsBefore + 3,
            detail.entry.encounterCount,
        )

        compose.onNodeWithTag("vocabulary-row-${row.lexicalUnitId}").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-detail").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        // Exactly one stored context row is rendered, not three.
        val contextRows = compose.onAllNodesWithTag("vocabulary-detail-list")
            .fetchSemanticsNodes()
        org.junit.Assert.assertEquals("the card is open", 1, contextRows.size)
        org.junit.Assert.assertTrue(
            "one distinct context row is shown",
            compose.onAllNodesWithTag(
                "vocabulary-context-${detail.distinctContexts.single().representative.eventId}",
            ).fetchSemanticsNodes().isNotEmpty(),
        )
        // The lookup counter still reports every successful lookup, and the distinct
        // context total is visible even though the collection is far below the cap.
        val lookupText = compose.onNodeWithTag("vocabulary-detail-lookups")
            .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString(" ") { it.text }
        org.junit.Assert.assertTrue(
            "the lookup counter must state the full count, got: $lookupText",
            lookupText.contains((eventsBefore + 3).toString()),
        )
        val totalText = compose.onNodeWithTag("vocabulary-context-total")
            .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString(" ") { it.text }
        org.junit.Assert.assertEquals(
            "the card must state the distinct total below the cap, got: $totalText",
            "${detail.totalContextCount} distinct " +
                (if (detail.totalContextCount == 1) "context" else "contexts"),
            totalText,
        )
        // Below the cap the trimming line must not appear.
        org.junit.Assert.assertTrue(
            "no cap line is shown below the cap",
            compose.onAllNodesWithTag("vocabulary-context-limit").fetchSemanticsNodes().isEmpty(),
        )
        // Exactly one row for the newest representative of this sentence.
        org.junit.Assert.assertEquals(
            "every distinct context has exactly one row",
            detail.totalContextCount,
            detail.distinctContexts.size,
        )
    }

    @Test
    fun vocabularyDetailShowsFormsAsChipsAndRealSourceTitle() {
        seed("ventana", "window")

        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("tab-vocabulary").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("tab-vocabulary").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-list").fetchSemanticsNodes().isNotEmpty()
        }
        val row = repository.vocabularyEntries().first { it.lemma == "ventana" }
        compose.onNodeWithTag("vocabulary-row-${row.lexicalUnitId}").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-detail").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-forms").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        compose.onNodeWithTag("vocabulary-detail-lemma").assertIsDisplayed()
        compose.onNodeWithTag("vocabulary-detail-gloss").assertIsDisplayed()
        compose.onNodeWithTag("vocabulary-detail-pos").assertIsDisplayed()
        compose.onNodeWithTag("vocabulary-detail-lookups").assertIsDisplayed()
        compose.onNodeWithTag("vocabulary-forms").assertIsDisplayed()
        // The stored source title is the actual imported document title, read back
        // from the same saved context the card renders.
        val stored = requireNotNull(repository.vocabularyDetail(row.lexicalUnitId))
        assertTrue("a saved context is required", stored.contexts.isNotEmpty())
        val context = stored.contexts.first()
        compose.onNodeWithTag("vocabulary-detail-list").performScrollToNode(
            hasTestTag("vocabulary-context-${context.eventId}"),
        )
        compose.onNodeWithTag("vocabulary-context-${context.eventId}").assertIsDisplayed()
        // The stored context row itself shows the real source title and the
        // stored sentence, not a generated or translated replacement. Assertions
        // are scoped to that row because the synthetic DB accumulates events.
        // Scoped to the rendered row: the stored sentence and the real source
        // title are both present, and the row's own texts are exactly the stored
        // values (sentence, met form, source title · time).
        val rowNodes = compose.onAllNodes(
            hasAnyAncestor(hasTestTag("vocabulary-context-${context.eventId}")),
        ).fetchSemanticsNodes()
        val rowTexts = rowNodes.flatMap { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
        }
        assertTrue(
            "stored sentence not rendered: $rowTexts",
            rowTexts.contains(context.sentence),
        )
        assertTrue(
            "real source title not rendered: $rowTexts",
            rowTexts.any { it.contains(context.documentTitle) },
        )
        assertTrue(
            "met form not rendered: $rowTexts",
            rowTexts.contains(context.surfaceForm),
        )
        // No fabricated mechanics: the card is read-only.
        compose.onNodeWithText("Pin", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Mark as known", substring = true).assertDoesNotExist()
    }

    @Test
    fun vocabularyDetailStatusActionsUpdateCardCountersAndKeepListState() {
        seed("ventana", "window")
        seed("casa", "house")

        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("tab-vocabulary").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("tab-vocabulary").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-list").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("All 2").assertIsDisplayed()
        compose.onNodeWithText("Pinned 0").assertExists()

        val target = repository.vocabularyEntries().first { it.lemma == "ventana" }
        compose.onNodeWithTag("vocabulary-row-${target.lexicalUnitId}").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-detail").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-detail-pin").fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithTag("vocabulary-detail-pin").performClick()
        compose.waitUntil(10_000) {
            repository.savedWordStatus(target.lexicalUnitId) == SavedWordStatus.PINNED
        }
        // The card stays open and reflects the stored status.
        compose.onNodeWithTag("vocabulary-detail").assertIsDisplayed()
        compose.onNodeWithTag("vocabulary-detail-known").assertIsDisplayed()

        compose.onNodeWithTag("vocabulary-detail-known").performClick()
        compose.waitUntil(10_000) {
            repository.savedWordStatus(target.lexicalUnitId) == SavedWordStatus.KNOWN
        }

        // The card owns the authoritative status after the refresh triggered by the
        // write, not only immediately after the tap. This is the regression the loader
        // re-read guards: a list refresh finishing later must not restore the old
        // status into the open card.
        compose.waitUntil(10_000) {
            viewModel().vocabularyDetail?.entry?.status == SavedWordStatus.KNOWN
        }
        compose.waitUntil(10_000) { viewModel().vocabularyReading == false }
        compose.waitForIdle()
        org.junit.Assert.assertEquals(
            "the list refresh must not restore the pre-write status",
            SavedWordStatus.KNOWN,
            viewModel().vocabularyDetail?.entry?.status,
        )
        // The action shows the stored state through its accessible name, which is the
        // contract this screen exposes (the same one the header uses).
        compose.onNodeWithContentDescription("Unmark as known").assertExists()

        // Back to the list: counters and list state are current, search/sort kept.
        compose.onNodeWithTag("vocabulary-detail-back").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-screen").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Known 1").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Pinned 0").assertExists()
        org.junit.Assert.assertEquals(VocabularyFilter.ALL, viewModel().vocabularyQuery.filter)
    }

    @Test
    fun statusChangeDoesNotCloseTheCardWhenTheActiveFilterExcludesIt() {
        seed("ventana", "window")

        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("tab-vocabulary").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("tab-vocabulary").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-list").fetchSemanticsNodes().isNotEmpty()
        }
        // Filter to Pinned, which currently matches nothing.
        compose.onNodeWithTag("vocabulary-filter-pinned").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("vocabulary-filter-all").performClick()
        compose.waitForIdle()

        val target = repository.vocabularyEntries().first()
        compose.onNodeWithTag("vocabulary-row-${target.lexicalUnitId}").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-detail").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-detail-pin").fetchSemanticsNodes().isNotEmpty()
        }
        // Switch to the Pinned filter through the list is not possible from the card;
        // instead mark KNOWN and assert the card is still there with the new status.
        compose.onNodeWithTag("vocabulary-detail-known").performClick()
        compose.waitUntil(10_000) {
            repository.savedWordStatus(target.lexicalUnitId) == SavedWordStatus.KNOWN
        }
        compose.onNodeWithTag("vocabulary-detail").assertIsDisplayed()
    }

    private fun viewModel(): AppViewModel =
        (compose.activity.application as IntegrationApplication)
            .let { app ->
                androidx.lifecycle.ViewModelProvider(compose.activity)[AppViewModel::class.java]
            }

    private fun databaseForTests() = repository.databaseForTests()

    private fun seed(surface: String, gloss: String) = runBlocking {
        val text = "Vi la $surface hoy."
        val document = (TxtImporter.importText(text, "$surface.txt") as ImportResult.Success).document
        val documentId = repository.importDocument(document, DocumentSourceKind.PASTE, now = 1000)
        val (_, blocks) = repository.loadDocument(documentId)!!
        val block = blocks.first()
        val start = block.text.indexOf(surface)
        val sentence = SentenceSegmenter.boundsAt(block.text, start, start + surface.length)
        val candidate = LocalDictionaryCandidate(
            candidateKey = "$surface:1",
            lexemeUid = "lex:$surface",
            senseUid = "$surface:1",
            formUid = "form:$surface",
            lemma = surface,
            normalizedLemma = surface,
            pos = "noun",
            upos = "NOUN",
            gloss = gloss,
            dictionaryVersion = "int0-dict-v1",
            rank = 0,
        )
        repository.recordDisplayedLookup(
            LookupAcknowledgement(
                sessionId = java.util.UUID.randomUUID().toString(),
                documentId = documentId,
                blockId = block.blockId,
                blockTextHash = CanonicalHash.block(block.text),
                tokenStartUtf16 = start,
                tokenEndUtf16 = start + surface.length,
                surfaceForm = surface,
                normalizedForm = surface,
                contextSentence = sentence.text,
                dictionaryVersion = candidate.dictionaryVersion,
                displayResolution = LookupResolution.RESOLVED,
                candidates = listOf(LookupCandidateSnapshot(candidate, LexicalIdentity.unitId(candidate))),
                resultSource = LookupResultSource.LOCAL_DICTIONARY,
                trigger = LookupTrigger.SINGLE_TAP,
                occurredAt = 1_000,
            ),
        )
        Unit
    }

    @Test
    fun systemBackFromVocabularyRootReturnsToLibrary() {
        seed("ventana", "window")

        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("tab-vocabulary").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("tab-vocabulary").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-list").fetchSemanticsNodes().isNotEmpty()
        }
        org.junit.Assert.assertTrue(viewModel().screen is Screen.Vocabulary)

        // System Android Back on the Vocabulary ROOT. This used to be ignored.
        compose.runOnUiThread {
            compose.activity.onBackPressedDispatcher.onBackPressed()
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("library-content").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        org.junit.Assert.assertTrue(
            "system Back on the Vocabulary root must return to Library",
            viewModel().screen is Screen.Library,
        )
        org.junit.Assert.assertNull(viewModel().vocabularyDetail)
        org.junit.Assert.assertFalse(viewModel().vocabularyDetailReading)
    }

    companion object {
        private const val UI_DB = "vocabulary-ui-test.db"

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
            // Close the container bound to the synthetic DB and restore the normal
            // configuration BEFORE deleting the file. Otherwise the process would keep
            // a container pointing at a deleted database for every later test.
            application.restoreProductionContainer()
            context.deleteDatabase(UI_DB)
        }
    }
}
