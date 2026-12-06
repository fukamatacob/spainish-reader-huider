package net.awkay.spanishreader.integration

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.dictionary.LexicalIdentity
import net.awkay.spanishreader.integration.core.dictionary.LocalDictionaryCandidate
import net.awkay.spanishreader.integration.core.language.LanguageCore
import net.awkay.spanishreader.integration.core.language.MissingReason
import net.awkay.spanishreader.integration.core.language.WordAnalysis
import net.awkay.spanishreader.integration.core.language.WordTarget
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
import net.awkay.spanishreader.integration.core.userdb.VocabularyContextRequest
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
 * Real Compose acceptance for SPEC §11.2 context → Reader → card → list.
 *
 * Fixtures use the actual User DB and the actual Vocabulary/Reader screens. The
 * duplicate-sentence fixture puts the *same* sentence at the *same* token offsets into
 * two distinct blocks of one document, so a document-only or text-based target would
 * visibly open the wrong place.
 */
@RunWith(AndroidJUnit4::class)
class VocabularyContextNavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private lateinit var context: Context
    private lateinit var repository: UserRepository
    private val createdDocuments = mutableListOf<String>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        repository = (context.applicationContext as IntegrationApplication).container.userRepository
        createdDocuments.clear()
        clearSyntheticRows()
        // This class navigates from the Library itself. Consume the one-shot startup
        // resume before a fixture sets last_opened_at, otherwise a slow first Library
        // snapshot could open that fixture and steal the screen from the test.
        compose.runOnUiThread { viewModel().consumeStartupResumeForExplicitAction() }
    }

    @After
    fun tearDown() {
        // A previous test's last-opened timestamp would otherwise auto-resume at the
        // next Activity launch and steal the screen from the navigation under test.
        repository.databaseForTests().execSQL(
            "UPDATE documents SET last_opened_at = NULL WHERE last_opened_at IS NOT NULL",
        )
        clearSyntheticRows()
        compose.runOnUiThread { viewModel().readerTestSeams.reset() }
    }

    private fun clearSyntheticRows() {
        val db = repository.databaseForTests()
        db.beginTransaction()
        try {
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
    fun deletedSourceStillShowsSavedContextWithoutAnOpenAction() {
        val fixture = seedSimpleContextFixture("deleted-source")
        assertEquals(UserRepository.DeleteResult.Deleted, repository.deleteDocument(fixture.documentId))
        openVocabulary()
        openTargetDetail(fixture)
        compose.onNodeWithTag("vocabulary-context-" + fixture.newestEventId).assertHasNoClickAction()
        compose.onNodeWithText("Source unavailable").assertExists()
        assertTrue(viewModel().screen is Screen.VocabularyDetail)
    }

    @Test
    fun exactContextOpensTheNewestDuplicateSentenceAndBothBackRoutesRestoreTheList() {
        val fixture = seedLongContextFixture("a")
        val progressBefore = requireNotNull(repository.loadProgress(fixture.documentId))
        val openedBefore = repository.loadDocument(fixture.documentId)!!.first.lastOpenedAt
        val eventsBefore = countTable("lookup_events")
        val encountersBefore = countTable("learning_encounters")

        openVocabulary()
        compose.onNodeWithTag("vocabulary-filter-known").performClick()
        compose.onNodeWithTag("vocabulary-sort-alphabetical").performClick()
        compose.onNodeWithTag("vocabulary-search").performTextInput("vent")
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-list").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitUntil(10_000) {
            repository.vocabularyEntries().any { it.lexicalUnitId == fixture.unitId }
        }
        // Scroll the list away from the top; the target is the last alphabetical row.
        compose.onNodeWithTag("vocabulary-list").performScrollToNode(
            hasTestTag("vocabulary-row-${fixture.unitId}"),
        )
        compose.waitForIdle()
        val list = viewModel().vocabularyListState
        val indexBefore = list.firstVisibleItemIndex
        val offsetBefore = list.firstVisibleItemScrollOffset
        assertTrue("the list must be scrolled", indexBefore > 0)

        compose.onNodeWithTag("vocabulary-row-${fixture.unitId}").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-detail").fetchSemanticsNodes().isNotEmpty()
        }
        val detail = requireNotNull(repository.vocabularyDetail(fixture.unitId))
        assertEquals("both occurrences are distinct stored contexts", 2, detail.distinctContexts.size)
        assertEquals(
            "the duplicate sentence text really is identical",
            1,
            detail.distinctContexts.map { it.representative.sentence }.toSet().size,
        )
        val newest = detail.distinctContexts.maxByOrNull { it.representative.occurredAt }!!
        assertEquals(fixture.newestEventId, newest.representative.eventId)
        assertTrue(
            "the representative must be the newest event",
            detail.distinctContexts.all {
                it.representative.occurredAt <= newest.representative.occurredAt
            },
        )
        val request = VocabularyContextRequest(
            lexicalUnitId = fixture.unitId,
            eventId = newest.representative.eventId,
            identity = requireNotNull(newest.identity),
        )

        compose.onNodeWithTag("vocabulary-detail-list").performScrollToNode(
            hasTestTag("vocabulary-context-${request.eventId}"),
        )
        compose.onNodeWithTag("vocabulary-context-${request.eventId}").performClick()
        awaitReader(fixture.documentId)
        compose.waitUntil(20_000) { viewModel().reader?.pendingAnchor == null }
        compose.waitForIdle()

        val inspectingReader = requireNotNull(viewModel().reader)
        assertEquals(ContextualTranslationSeam.provider != null, inspectingReader.contextualUiEnabled)
        assertNull("opening an exact saved occurrence is passive", inspectingReader.contextualTranslation)
        assertTargetVisible(fixture.targetParagraphIndex)
        // The durable resume position (block 0) is not the context target.
        compose.onNodeWithTag("reader-paragraph-0").assertDoesNotExist()
        // A passive inspection may dwell, but it must not count as reading activity.
        android.os.SystemClock.sleep(2_500)
        compose.waitForIdle()
        assertEquals("lookups are untouched", eventsBefore, countTable("lookup_events"))
        assertEquals("encounters are untouched", encountersBefore, countTable("learning_encounters"))
        assertEquals("progress row is byte-for-byte preserved", progressBefore,
            repository.loadProgress(fixture.documentId))
        assertEquals("recency is preserved", openedBefore,
            repository.loadDocument(fixture.documentId)!!.first.lastOpenedAt)
        assertNull("no Reader may remain after a failed inspection", viewModel().message)

        // Reader arrow → originating card, not Library.
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-detail").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(viewModel().screen is Screen.VocabularyDetail)
        assertEquals(
            fixture.unitId,
            (viewModel().screen as Screen.VocabularyDetail).lexicalUnitId,
        )
        compose.onNodeWithTag("vocabulary-detail").assertIsDisplayed()

        // Card back → the existing list with its filter/search/sort/scroll intact.
        compose.onNodeWithTag("vocabulary-detail-back").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-list").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        val query = viewModel().vocabularyQuery
        assertEquals(VocabularyFilter.KNOWN, query.filter)
        assertEquals(VocabularySort.ALPHABETICAL, query.sort)
        assertEquals("vent", query.search)
        assertEquals(indexBefore, viewModel().vocabularyListState.firstVisibleItemIndex)
        assertEquals(offsetBefore, viewModel().vocabularyListState.firstVisibleItemScrollOffset)
    }

    @Test
    fun systemBackDuringLoadReturnsToTheCardAndALateCompletionCannotReopenTheReader() {
        val fixture = seedSimpleContextFixture("b")
        openVocabulary()
        openTargetDetail(fixture)
        val request = requestFor(fixture)

        val gate = CompletableDeferred<Unit>()
        compose.runOnUiThread {
            viewModel().readerTestSeams.beforeContextLoad = { gate.await() }
        }
        compose.onNodeWithTag("vocabulary-context-${request.eventId}").performClick()
        compose.waitUntil(10_000) { viewModel().screen is Screen.Reader }
        // Wait until the Reader composition (and its BackHandler) really exists.
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("reader-loading").fetchSemanticsNodes().isNotEmpty()
        }
        val admitted = viewModel().reader
        assertNotNull(admitted)
        // Rapid repeat is gated by the same request ownership: no second controller.
        compose.runOnUiThread {
            viewModel().openVocabularyContext(request)
            viewModel().openVocabularyContext(request)
        }
        assertSame(admitted, viewModel().reader)

        // System Back while the inspection load is still deliberately held.
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(10_000) { viewModel().screen is Screen.VocabularyDetail }
        compose.waitUntil(10_000) { viewModel().reader == null }
        // Wait for the card to be composed, so the next Back is handled by the card and
        // not by the still-composed Reader handler.
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-detail").fetchSemanticsNodes().isNotEmpty()
        }
        assertNull("cancelled load leaves no Reader", viewModel().reader)

        // Leave the card too, then let the stale request finish.
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(10_000) { viewModel().screen is Screen.Vocabulary }
        gate.complete(Unit)
        android.os.SystemClock.sleep(500)
        compose.waitForIdle()
        assertTrue("a late completion must not reopen the Reader", viewModel().screen is Screen.Vocabulary)
        assertNull(viewModel().reader)

        // The same route with a settled load: system Back returns to the card.
        openTargetDetail(fixture)
        compose.onNodeWithTag("vocabulary-context-${request.eventId}").performClick()
        awaitReader(fixture.documentId)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(10_000) { viewModel().screen is Screen.VocabularyDetail }
        assertEquals(
            fixture.unitId,
            (viewModel().screen as Screen.VocabularyDetail).lexicalUnitId,
        )
    }

    @Test
    fun staleAndDeletedSourcesFailOnTheSameCardWithoutWritingHistoryOrProgress() {
        val fixture = seedSimpleContextFixture("c")
        openVocabulary()
        openTargetDetail(fixture)
        val request = requestFor(fixture)
        val eventsBefore = countTable("lookup_events")
        val encountersBefore = countTable("learning_encounters")
        val progressBefore = repository.loadProgress(fixture.documentId)

        repository.databaseForTests().execSQL(
            "UPDATE document_blocks SET block_text_hash = 'stale' WHERE document_id = ? AND block_id = ?",
            arrayOf<Any?>(fixture.documentId, request.identity.blockId),
        )
        compose.onNodeWithTag("vocabulary-context-${request.eventId}").performClick()
        compose.waitUntil(10_000) { viewModel().screen is Screen.VocabularyDetail }
        compose.waitUntil(10_000) { viewModel().message != null }
        assertNull(viewModel().reader)
        compose.onNodeWithTag("vocabulary-detail").assertIsDisplayed()
        assertTrue(
            "the message must explain the changed source",
            viewModel().message!!.contains("changed", ignoreCase = true),
        )
        compose.onNodeWithText("OK").performClick()
        assertEquals(eventsBefore, countTable("lookup_events"))
        assertEquals(encountersBefore, countTable("learning_encounters"))
        assertEquals(progressBefore, repository.loadProgress(fixture.documentId))

        // A soft-deleted document is refused the same way, with the already-open card
        // still intact and no fabricated anchor.
        repository.databaseForTests().execSQL(
            "UPDATE documents SET deleted_at = 1 WHERE id = ?",
            arrayOf<Any?>(fixture.documentId),
        )
        compose.onNodeWithTag("vocabulary-context-${request.eventId}").performClick()
        compose.waitUntil(10_000) { viewModel().screen is Screen.VocabularyDetail }
        compose.waitUntil(10_000) { viewModel().message != null }
        assertNull(viewModel().reader)
        compose.onNodeWithTag("vocabulary-detail").assertIsDisplayed()
        compose.onNodeWithText("OK").performClick()
        assertEquals(eventsBefore, countTable("lookup_events"))
        assertEquals(encountersBefore, countTable("learning_encounters"))
    }

    @Test
    fun aNoProgressInspectionStaysPassiveUntilARealUserScrollStartsTheNormalSave() {
        val fixture = seedSimpleContextFixture("d")
        assertNull("fixture starts without progress", repository.loadProgress(fixture.documentId))
        assertNull(
            "fixture starts without recency",
            repository.loadDocument(fixture.documentId)!!.first.lastOpenedAt,
        )
        openVocabulary()
        openTargetDetail(fixture)
        val request = requestFor(fixture)

        compose.onNodeWithTag("vocabulary-context-${request.eventId}").performClick()
        awaitReader(fixture.documentId)
        compose.waitUntil(20_000) { viewModel().reader?.pendingAnchor == null }
        compose.waitForIdle()
        assertNull("jump-only open creates no progress row", repository.loadProgress(fixture.documentId))
        assertNull(
            "jump-only open does not become last-opened",
            repository.loadDocument(fixture.documentId)!!.first.lastOpenedAt,
        )

        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitUntil(10_000) { viewModel().screen is Screen.VocabularyDetail }
        assertNull("closing a passive visit writes nothing", repository.loadProgress(fixture.documentId))
        assertNull(repository.loadDocument(fixture.documentId)!!.first.lastOpenedAt)

        // Reopen and make one real gesture: this is genuine reading activity.
        compose.onNodeWithTag("vocabulary-context-${request.eventId}").performClick()
        awaitReader(fixture.documentId)
        compose.waitUntil(20_000) { viewModel().reader?.pendingAnchor == null }
        compose.onNodeWithTag("reader-list").performTouchInput { swipeUp() }
        compose.waitUntil(20_000) { repository.loadProgress(fixture.documentId) != null }
        compose.waitUntil(20_000) {
            repository.loadDocument(fixture.documentId)!!.first.lastOpenedAt != null
        }
        val saved = requireNotNull(repository.loadProgress(fixture.documentId))
        assertTrue("the saved anchor is a real block", saved.anchorBlockId.isNotEmpty())

        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitUntil(10_000) { viewModel().screen is Screen.VocabularyDetail }
        assertNotNull("genuine reading keeps its progress", repository.loadProgress(fixture.documentId))
        assertNotNull(
            "genuine reading keeps last-opened recency",
            repository.loadDocument(fixture.documentId)!!.first.lastOpenedAt,
        )
    }

    @Test
    fun settingsFromAContextReaderReturnToTheOriginatingCardWithoutADanglingRoute() {
        val fixture = seedSimpleContextFixture("e")
        openVocabulary()
        openTargetDetail(fixture)
        val request = requestFor(fixture)

        compose.onNodeWithTag("vocabulary-context-${request.eventId}").performClick()
        awaitReader(fixture.documentId)
        compose.onNodeWithText("Aa").performClick()
        compose.onNodeWithText("AI / DeepSeek settings").performClick()
        compose.waitUntil(10_000) { viewModel().screen is Screen.Settings }

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-detail").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(viewModel().screen is Screen.VocabularyDetail)
        assertEquals(
            fixture.unitId,
            (viewModel().screen as Screen.VocabularyDetail).lexicalUnitId,
        )
        compose.waitUntil(10_000) { viewModel().reader == null }
        assertNull("the inspection session was closed explicitly", viewModel().reader)
    }

    @Test
    fun acceptedLookupAndPinRefreshTheDetailAndListWithoutResettingTheQuery() {
        val fixture = seedLongContextFixture("f")
        val before = requireNotNull(repository.vocabularyDetail(fixture.unitId)).entry.encounterCount
        val statusEntered = CompletableDeferred<Unit>()
        val statusRelease = CompletableDeferred<Unit>()
        compose.runOnUiThread {
            viewModel().readerTestSeams.lookupBindingOverride =
                bindingFor(targetCore(fixture.surface, "large window"))
            viewModel().readerTestSeams.statusGate = object : StatusGate {
                override suspend fun beforeRead(lexicalUnitId: String) = Unit
                override suspend fun beforeWrite(
                    lexicalUnitId: String,
                    status: SavedWordStatus,
                ) {
                    statusEntered.complete(Unit)
                    statusRelease.await()
                }
                override suspend fun afterCommit(sessionId: String) = Unit
                override suspend fun afterRead(lexicalUnitId: String, status: SavedWordStatus?) = Unit
                override suspend fun afterStatusPass(sessionId: String) = Unit
            }
        }

        openVocabulary()
        compose.onNodeWithTag("vocabulary-sort-alphabetical").performClick()
        compose.onNodeWithTag("vocabulary-search").performTextInput("vent")
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-list").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("vocabulary-list").performScrollToNode(
            hasTestTag("vocabulary-row-${fixture.unitId}"),
        )
        compose.waitForIdle()
        val list = viewModel().vocabularyListState
        val indexBefore = list.firstVisibleItemIndex
        val offsetBefore = list.firstVisibleItemScrollOffset
        assertTrue("the target row must be scrolled", indexBefore > 0)

        compose.onNodeWithTag("vocabulary-row-${fixture.unitId}").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-detail").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("vocabulary-detail-list").performScrollToNode(
            hasTestTag("vocabulary-context-${fixture.newestEventId}"),
        )
        compose.onNodeWithTag("vocabulary-context-${fixture.newestEventId}").performClick()
        awaitReader(fixture.documentId)
        compose.waitUntil(20_000) { viewModel().reader?.pendingAnchor == null }

        // A real Reader lookup through the same controller/admission path the UI uses.
        val reader = requireNotNull(viewModel().reader)
        val token = reader.readerDocument!!.tokens.first { it.normalized == fixture.surface }
        compose.runOnUiThread { reader.onTokenTap(token, 1_000L, 500L) }
        if (reader.contextualUiEnabled) {
            assertEquals("only the user's tap starts the context request", true, reader.contextualTranslation != null)
        }
        compose.waitUntil(10_000) { reader.lookup is LookupUi.Success }
        val success = reader.lookup as LookupUi.Success
        compose.runOnUiThread {
            reader.acknowledgeDisplayed(success.sessionId, success.displayVersion)
        }
        compose.waitUntil(20_000) {
            repository.vocabularyDetail(fixture.unitId)?.entry?.encounterCount == before + 1
        }
        compose.waitUntil(20_000) {
            reader.statusActionUnitId == fixture.unitId && reader.wordStatus != null
        }
        compose.runOnUiThread { reader.setCurrentWordPinned(true) }
        compose.waitUntil(10_000) { statusEntered.isCompleted }

        // Return while the accepted status write is deliberately still in flight.
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitUntil(10_000) { viewModel().screen is Screen.VocabularyDetail }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-detail").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(
            "the stale card is visible until the barrier re-reads it",
            SavedWordStatus.KNOWN,
            viewModel().vocabularyDetail?.entry?.status,
        )
        // The stale card must not accept a competing status intent, either through the
        // UI or through a direct ViewModel call.
        compose.onNodeWithTag("vocabulary-detail-pin").assertIsNotEnabled()
        compose.onNodeWithTag("vocabulary-detail-known").assertIsNotEnabled()
        compose.runOnUiThread { viewModel().setVocabularyStatus(known = false) }
        android.os.SystemClock.sleep(300)
        compose.waitForIdle()
        assertEquals(
            "a direct stale status mutation must be refused",
            SavedWordStatus.KNOWN,
            repository.savedWordStatus(fixture.unitId),
        )
        // A stale card must not admit a context Reader while the accepted write drains.
        val request = requestFor(fixture)
        compose.runOnUiThread { viewModel().openVocabularyContext(request) }
        android.os.SystemClock.sleep(300)
        compose.waitForIdle()
        assertTrue(viewModel().screen is Screen.VocabularyDetail)
        assertNull(viewModel().reader)

        statusRelease.complete(Unit)
        compose.waitUntil(20_000) {
            viewModel().vocabularyDetail?.entry?.status == SavedWordStatus.PINNED
        }
        compose.waitUntil(20_000) {
            viewModel().vocabularyDetail?.entry?.encounterCount == before + 1
        }
        compose.waitUntil(20_000) {
            viewModel().vocabulary?.firstOrNull { it.lexicalUnitId == fixture.unitId }
                ?.let { it.status == SavedWordStatus.PINNED && it.encounterCount == before + 1 } == true
        }
        assertEquals(SavedWordStatus.PINNED, repository.savedWordStatus(fixture.unitId))
        assertEquals(VocabularyFilter.ALL, viewModel().vocabularyQuery.filter)
        assertEquals(VocabularySort.ALPHABETICAL, viewModel().vocabularyQuery.sort)
        assertEquals("vent", viewModel().vocabularyQuery.search)
        assertEquals(indexBefore, viewModel().vocabularyListState.firstVisibleItemIndex)
        assertEquals(offsetBefore, viewModel().vocabularyListState.firstVisibleItemScrollOffset)

        val lookups = compose.onNodeWithTag("vocabulary-detail-lookups")
            .fetchSemanticsNode().config[SemanticsProperties.Text]
            .joinToString(" ") { it.text }
        assertTrue("detail must show the new lookup count: $lookups", lookups.contains("${before + 1}"))

        // After the authoritative read the card is actionable again. A new admitted
        // action must be the final durable status, not an older in-flight one.
        compose.waitUntil(20_000) { !viewModel().vocabularyStatusActionsBlocked }
        compose.onNodeWithTag("vocabulary-detail-pin").assertIsEnabled()
        compose.onNodeWithTag("vocabulary-detail-pin").performClick()
        compose.waitUntil(20_000) {
            repository.savedWordStatus(fixture.unitId) == SavedWordStatus.AUTO_TRACKED
        }
        compose.waitUntil(20_000) {
            viewModel().vocabularyDetail?.entry?.status == SavedWordStatus.AUTO_TRACKED
        }
        compose.waitUntil(20_000) {
            viewModel().vocabulary?.firstOrNull { it.lexicalUnitId == fixture.unitId }
                ?.let { it.status == SavedWordStatus.AUTO_TRACKED && it.encounterCount == before + 1 } == true
        }

        compose.onNodeWithTag("vocabulary-detail-back").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-list").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-row-${fixture.unitId}")
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(indexBefore, viewModel().vocabularyListState.firstVisibleItemIndex)
        assertEquals(offsetBefore, viewModel().vocabularyListState.firstVisibleItemScrollOffset)
        val rowText = compose.onNodeWithTag("vocabulary-row-${fixture.unitId}")
            .fetchSemanticsNode().config[SemanticsProperties.Text]
            .joinToString(" ") { it.text }
        assertFalse("the new action removed Pinned: $rowText", rowText.contains("Pinned"))
        assertTrue("list row must show the new count: $rowText", rowText.contains("${before + 1}"))
    }

    @Test
    fun delayedProgressIsDrainedBeforeAnImmediateLibraryReopenAndRestoresTheNewAnchor() {
        val fixture = seedLongContextFixture("g")
        val oldProgress = requireNotNull(repository.loadProgress(fixture.documentId))
        val oldOpened = repository.loadDocument(fixture.documentId)!!.first.lastOpenedAt
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        compose.runOnUiThread {
            viewModel().readerTestSeams.progressGate = object : ProgressWriteGate {
                override suspend fun beforeWrite(documentId: String) {
                    entered.complete(Unit)
                    release.await()
                }
            }
        }

        openVocabulary()
        openTargetDetail(fixture)
        compose.onNodeWithTag("vocabulary-context-${fixture.newestEventId}").performClick()
        awaitReader(fixture.documentId)
        compose.waitUntil(20_000) { viewModel().reader?.pendingAnchor == null }
        compose.onNodeWithTag("reader-list").performTouchInput { swipeUp() }
        compose.waitUntil(20_000) { entered.isCompleted }

        // Leave while the accepted anchor/recency writes are still held.
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitUntil(10_000) { viewModel().screen is Screen.VocabularyDetail }
        compose.onNodeWithTag("vocabulary-detail-back").performClick()
        compose.waitUntil(10_000) { viewModel().screen is Screen.Vocabulary }
        compose.onNodeWithTag("tab-library").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("library-content").fetchSemanticsNodes().isNotEmpty()
        }

        // Reopen the same document immediately from Library. It must not start a load
        // until the old write has settled.
        compose.onAllNodesWithText(fixture.title).onFirst().performClick()
        android.os.SystemClock.sleep(300)
        compose.waitForIdle()
        assertTrue("the new Reader must wait for the old write", viewModel().screen is Screen.Library)
        assertNull("no Reader may be admitted during the drain", viewModel().reader)

        // A later explicit navigation must cancel that queued admission.
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitUntil(10_000) { viewModel().screen is Screen.Settings }
        release.complete(Unit)
        android.os.SystemClock.sleep(500)
        compose.waitForIdle()
        assertTrue(
            "the released barrier must not open the queued Reader over Settings",
            viewModel().screen is Screen.Settings,
        )
        assertNull(viewModel().reader)

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(10_000) { viewModel().screen is Screen.Library }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("library-content").fetchSemanticsNodes().isNotEmpty()
        }
        // The later explicit reopen uses the saved anchor.
        compose.onAllNodesWithText(fixture.title).onFirst().performClick()
        awaitReader(fixture.documentId)
        compose.waitUntil(20_000) { viewModel().reader?.pendingAnchor == null }
        compose.waitForIdle()

        val saved = requireNotNull(repository.loadProgress(fixture.documentId))
        assertTrue(
            "the old progress row must be replaced by the genuine scroll position",
            saved.anchorBlockId != oldProgress.anchorBlockId ||
                saved.anchorOffsetUtf16 != oldProgress.anchorOffsetUtf16,
        )
        assertTrue(
            "the old lifetime is not reused",
            saved.readerLifetimeOrdinal > oldProgress.readerLifetimeOrdinal,
        )
        assertNotNull("recency must be drained too", repository.loadDocument(fixture.documentId)!!.first.lastOpenedAt)
        assertTrue(
            "recency must move for genuine reading",
            repository.loadDocument(fixture.documentId)!!.first.lastOpenedAt != oldOpened,
        )

        val blocks = repository.loadDocument(fixture.documentId)!!.second
        val restoredIndex = blocks.indexOfFirst { it.blockId == saved.anchorBlockId }
        assertTrue("the saved block must be in the document", restoredIndex >= 0)
        assertTargetVisible(restoredIndex)

        val admitted = viewModel().reader
        assertNotNull(admitted)
        android.os.SystemClock.sleep(300)
        compose.waitForIdle()
        assertSame("a late old completion must not replace the new Reader", admitted, viewModel().reader)
        assertEquals("the final durable row must not change", saved, repository.loadProgress(fixture.documentId))
    }

    @Test
    fun contextAnchorRestoresTheExactLineInsideOneLongParagraph() {
        val fixture = seedLongParagraphFixture("h")
        openVocabulary()
        openTargetDetail(fixture)
        compose.onNodeWithTag("vocabulary-context-${fixture.newestEventId}").performClick()
        awaitReader(fixture.documentId)
        compose.waitUntil(20_000) { viewModel().reader?.pendingAnchor == null }
        compose.waitForIdle()

        val target = viewModel().reader!!.readerDocument!!.tokens
            .first { it.normalized == fixture.surface }
        val layout = textLayoutFor("reader-paragraph-0")
        val line = layout.getLineForOffset(target.startUtf16)
        assertTrue("the target must be deep in the paragraph, line=$line", line > 10)

        val paragraph = compose.onNodeWithTag("reader-paragraph-0").getUnclippedBoundsInRoot()
        val viewport = compose.onNodeWithTag("reader-list").getUnclippedBoundsInRoot()
        assertTrue(
            "the anchor must move inside the paragraph, paragraphTop=${paragraph.top} viewportTop=${viewport.top}",
            paragraph.top < viewport.top,
        )
        val density = compose.density
        val lineTop = paragraph.top + with(density) { layout.getLineTop(line).toDp() }
        val lineBottom = paragraph.top + with(density) { layout.getLineBottom(line).toDp() }
        assertTrue(
            "the target line must start inside the viewport: $lineTop vs ${viewport.top}",
            lineTop >= viewport.top - 1.dp,
        )
        assertTrue(
            "the target line must end inside the viewport: $lineBottom vs ${viewport.bottom}",
            lineBottom <= viewport.bottom + 1.dp,
        )
    }

    // ---------------------------------------------------------------- fixtures

    private data class Fixture(
        val documentId: String,
        val unitId: String,
        val newestEventId: String,
        val targetParagraphIndex: Int,
        val surface: String,
        val title: String,
    )

    /**
     * One document with 20 KNOWN filler units, then the same sentence in two distinct
     * blocks with identical token offsets. The newest event belongs to the longer
     * second block, which becomes the requested representative.
     */
    private fun seedLongContextFixture(prefix: String): Fixture {
        val blocks = mutableListOf<String>()
        for (index in 0 until 20) {
            blocks += "Vi la ${prefix}venta${index.toString().padStart(2, '0')} junto al río."
        }
        val targetSurface = "ventanal$prefix"
        blocks += "El $targetSurface estaba abierto."
        blocks += "El $targetSurface estaba abierto. La tarde era larga y el aire olía a mar."
        for (index in 0 until 8) {
            blocks += "Después caminé por la calle $index y miré el cielo."
        }
        val title = "$prefix long context"
        val documentId = importBlocks(title, blocks)
        val blockIds = blockIds(documentId)
        for (index in 0 until 20) {
            val surface = "${prefix}venta${index.toString().padStart(2, '0')}"
            val eventId = recordInBlock(
                documentId, index, surface, gloss = "filler $index", now = 1_000L + index,
            )
            markKnown(unitIdFor(surface))
            assertTrue(eventId.isNotEmpty())
        }
        recordInBlock(documentId, 20, targetSurface, gloss = "large window", now = 1_000)
        val newest = recordInBlock(documentId, 21, targetSurface, gloss = "large window", now = 2_000)
        val unitId = unitIdFor(targetSurface)
        markKnown(unitId)
        // Durable resume position far away from the context target.
        createProgress(documentId, blockIds.first(), now = 900)
        repository.touchDocument(documentId, now = 1_500)
        return Fixture(
            documentId, unitId, newest, targetParagraphIndex = 21,
            surface = targetSurface, title = title,
        )
    }

    private fun seedLongParagraphFixture(prefix: String): Fixture {
        val surface = "ventanal$prefix"
        val leading = (0 until 90).joinToString(" ") { index ->
            "La frase $index sigue con calma."
        }
        val block = "$leading El $surface estaba abierto al final."
        val title = "$prefix long paragraph"
        val documentId = importBlocks(title, listOf(block))
        val eventId = recordInBlock(
            documentId, 0, surface, gloss = "large window", now = 2_000,
        )
        return Fixture(
            documentId, unitIdFor(surface), eventId, targetParagraphIndex = 0,
            surface = surface, title = title,
        )
    }

    private fun seedSimpleContextFixture(prefix: String): Fixture {
        val targetSurface = "ventanal$prefix"
        val blocks = (0 until 30).map { index ->
            if (index == 2) {
                "El $targetSurface estaba abierto y la luz entraba despacio."
            } else {
                "Párrafo $index de la ${prefix}historia junto al mar."
            }
        }
        val title = "$prefix simple context"
        val documentId = importBlocks(title, blocks)
        val eventId = recordInBlock(
            documentId, 2, targetSurface, gloss = "large window", now = 2_000,
        )
        val unitId = unitIdFor(targetSurface)
        return Fixture(
            documentId, unitId, eventId, targetParagraphIndex = 2,
            surface = targetSurface, title = title,
        )
    }

    private fun importBlocks(title: String, blocks: List<String>): String = runBlocking {
        val text = blocks.joinToString("\n\n")
        val document = (TxtImporter.importText(text, "$title.txt", title) as ImportResult.Success).document
        val id = repository.importDocument(document, DocumentSourceKind.PASTE, now = 1_000)
        createdDocuments += id
        id
    }

    private fun blockIds(documentId: String): List<String> {
        val (_, blocks) = repository.loadDocument(documentId)!!
        return blocks.map { it.blockId }
    }

    private fun recordInBlock(
        documentId: String,
        blockIndex: Int,
        surface: String,
        gloss: String,
        now: Long,
    ): String {
        val (_, blocks) = repository.loadDocument(documentId)!!
        val block = blocks[blockIndex]
        val start = block.text.indexOf(surface)
        require(start >= 0) { "surface $surface missing in block $blockIndex" }
        val end = start + surface.length
        val sentence = SentenceSegmenter.boundsAt(block.text, start, end)
        val candidate = LocalDictionaryCandidate(
            candidateKey = "$surface:1",
            lexemeUid = "test:$surface",
            senseUid = "$surface:1",
            formUid = "test:$surface",
            lemma = surface,
            normalizedLemma = surface,
            pos = "noun",
            upos = "NOUN",
            gloss = gloss,
            dictionaryVersion = "int0-dict-v1",
            rank = 0,
        )
        return repository.recordDisplayedLookup(
            LookupAcknowledgement(
                sessionId = java.util.UUID.randomUUID().toString(),
                documentId = documentId,
                blockId = block.blockId,
                blockTextHash = CanonicalHash.block(block.text),
                tokenStartUtf16 = start,
                tokenEndUtf16 = end,
                surfaceForm = surface,
                normalizedForm = net.awkay.spanishreader.integration.core.model.SpanishNormalizer
                    .normalize(surface),
                contextSentence = sentence.text,
                dictionaryVersion = candidate.dictionaryVersion,
                displayResolution = LookupResolution.RESOLVED,
                candidates = listOf(
                    LookupCandidateSnapshot(candidate, LexicalIdentity.unitId(candidate)),
                ),
                resultSource = LookupResultSource.LOCAL_DICTIONARY,
                trigger = LookupTrigger.SINGLE_TAP,
                occurredAt = now,
            ),
        )
    }

    private fun unitIdFor(surface: String): String {
        val candidate = LocalDictionaryCandidate(
            candidateKey = "$surface:1",
            lexemeUid = "test:$surface",
            senseUid = "$surface:1",
            formUid = "test:$surface",
            lemma = surface,
            normalizedLemma = surface,
            pos = "noun",
            upos = "NOUN",
            gloss = "test",
            dictionaryVersion = "int0-dict-v1",
            rank = 0,
        )
        return LexicalIdentity.unitId(candidate)
    }

    private fun markKnown(unitId: String) {
        repository.setWordKnown(unitId, true)
    }

    /**
     * A synthetic legacy core that represents the fixture surface with the same
     * meaning identity the seeded event uses. It exercises the real Reader tap →
     * admission → repository write path without a production dictionary asset.
     */
    private fun targetCore(surface: String, gloss: String): LanguageCore = object : LanguageCore {
        override val version = "int0-dict-v1"

        override suspend fun analyze(target: WordTarget): WordAnalysis =
            if (target.normalizedForm == surface) {
                WordAnalysis.Resolved(
                    target,
                    fixtureMeaning("$surface:1", surface, surface, "noun", "NOUN", gloss),
                )
            } else {
                WordAnalysis.Missing(target, MissingReason.NO_FORM)
            }
    }

    private fun textLayoutFor(tag: String): TextLayoutResult {
        val node = compose.onNodeWithTag(tag).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        val action = node.config[SemanticsActions.GetTextLayoutResult].action
            ?: error("No text layout action for $tag")
        action(results)
        return results.firstOrNull() ?: error("No text layout result for $tag")
    }

    private fun createProgress(documentId: String, blockId: String, now: Long) {
        repository.databaseForTests().execSQL(
            """INSERT OR REPLACE INTO reading_progress
               (document_id, anchor_block_id, anchor_offset_utf16, content_hash,
                document_model_version, blocks_revision, reader_lifetime_ordinal,
                activity_seq, progress_permille, anchor_status, updated_at)
               SELECT id, ?, 0, content_hash, document_model_version, blocks_revision,
                      1, 1, 0, 'VALID', ?
               FROM documents WHERE id = ?""",
            arrayOf<Any?>(blockId, now, documentId),
        )
    }

    private fun requestFor(fixture: Fixture): VocabularyContextRequest {
        val detail = requireNotNull(repository.vocabularyDetail(fixture.unitId))
        val group = detail.distinctContexts.first {
            it.representative.eventId == fixture.newestEventId
        }
        return VocabularyContextRequest(
            lexicalUnitId = fixture.unitId,
            eventId = group.representative.eventId,
            identity = requireNotNull(group.identity),
        )
    }

    // ---------------------------------------------------------------- UI helpers

    private fun openVocabulary() {
        // The suite is independent of the screen a previous case left behind: every
        // test starts from an explicit Library route.
        compose.runOnUiThread { viewModel().showLibrary() }
        compose.waitUntil(20_000) { viewModel().screen is Screen.Library }
        compose.waitUntil(20_000) { !viewModel().libraryLoading }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("tab-vocabulary").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("tab-vocabulary").performClick()
        compose.waitUntil(10_000) { viewModel().screen is Screen.Vocabulary }
        compose.waitUntil(20_000) {
            viewModel().vocabulary != null || viewModel().vocabularyError != null
        }
        val error = viewModel().vocabularyError
        if (error != null) error("Vocabulary read failed: $error")
        val loaded = requireNotNull(viewModel().vocabulary)
        if (loaded.isEmpty()) error("Vocabulary collection is empty after seeding")
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-list").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
    }

    private fun openTargetDetail(fixture: Fixture) {
        compose.waitUntil(10_000) {
            repository.vocabularyEntries().any { it.lexicalUnitId == fixture.unitId }
        }
        compose.onNodeWithTag("vocabulary-list").performScrollToNode(
            hasTestTag("vocabulary-row-${fixture.unitId}"),
        )
        compose.onNodeWithTag("vocabulary-row-${fixture.unitId}").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("vocabulary-detail").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitUntil(10_000) {
            viewModel().vocabularyDetail?.entry?.lexicalUnitId == fixture.unitId
        }
        compose.onNodeWithTag("vocabulary-detail-list").performScrollToNode(
            hasTestTag("vocabulary-context-${fixture.newestEventId}"),
        )
    }

    private fun awaitReader(documentId: String) {
        compose.waitUntil(20_000) {
            val screen = viewModel().screen
            screen is Screen.Reader && screen.documentId == documentId &&
                viewModel().reader?.readerDocument != null
        }
        compose.waitForIdle()
    }

    private fun assertTargetVisible(paragraphIndex: Int) {
        val root = compose.onNodeWithTag("reader-root").getUnclippedBoundsInRoot()
        val target = compose.onNodeWithTag("reader-paragraph-$paragraphIndex")
            .getUnclippedBoundsInRoot()
        assertTrue(
            "target paragraph must be at the top, was ${target.top} vs root ${root.top}",
            target.top <= root.top + 240.dp,
        )
        assertTrue("target paragraph must be visible", target.bottom > root.top)
    }

    private fun countTable(table: String): Int =
        repository.databaseForTests().rawQuery("SELECT COUNT(*) FROM $table", null).use {
            if (it.moveToFirst()) it.getInt(0) else -1
        }

    private fun viewModel(): AppViewModel =
        androidx.lifecycle.ViewModelProvider(compose.activity)[AppViewModel::class.java]

    companion object {
        private const val UI_DB = "vocabulary-context-nav-ui.db"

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
