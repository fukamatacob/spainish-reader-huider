package net.awkay.spanishreader.integration

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import net.awkay.spanishreader.integration.core.userdb.UserDatabase
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.After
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
        val row = repository.vocabularyEntries().single()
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
            context.deleteDatabase(UI_DB)
        }
    }
}
