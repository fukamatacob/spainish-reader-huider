package net.awkay.spanishreader.integration

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.dictionary.LexicalIdentity
import net.awkay.spanishreader.integration.core.dictionary.LocalDictionaryCandidate
import net.awkay.spanishreader.integration.core.model.CanonicalHash
import net.awkay.spanishreader.integration.core.model.SpanishNormalizer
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
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verification-only probe for ALPHA-VOCABULARY-VERIFY-01.
 *
 * SPEC §11.2 says the card shows the number of *distinct* saved contexts
 * ("различных сохранённых контекстов"). This test records the SAME sentence for the
 * same unit several times and reports what the read models count, so the
 * difference between "distinct sentences" and "lookup events" is measured rather
 * than argued. It asserts the current behaviour so it describes the implementation
 * honestly; the report classifies whether that matches SPEC.
 *
 * The test uses its own database, the same way VocabularyRepositoryTest does, so it
 * cannot touch a real user database and does not need to delete protected rows.
 */
@RunWith(AndroidJUnit4::class)
class VocabularyDuplicateContextProbeTest {
    private lateinit var context: Context
    private lateinit var database: UserDatabase
    private lateinit var repository: UserRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = UserDatabase(context, DB)
        repository = UserRepository(context, database)
    }

    @After
    fun tearDown() {
        repository.close()
        context.deleteDatabase(DB)
    }

    @Test
    fun repeatedLookupOfOneSentenceCountsAsSeveralContexts() = runBlocking {
        // One paragraph, so every recorded lookup carries the same context sentence.
        val text = "La ventana está abierta."
        val imported = requireNotNull(TxtImporter.importText(text, title = "Ventana"))
        val document = (imported as ImportResult.Success).document
        val documentId = repository.importDocument(document, DocumentSourceKind.PASTE, now = 1)

        val block = document.chapters.flatMap { it.blocks }.single()
        val start = block.text.indexOf("ventana")
        val candidate = LocalDictionaryCandidate(
            candidateKey = "ventana:window",
            lexemeUid = "lex:ventana",
            senseUid = "ventana:window",
            formUid = "form:ventana",
            lemma = "ventana",
            normalizedLemma = "ventana",
            pos = "noun",
            upos = "NOUN",
            gloss = "window",
            dictionaryVersion = "int0-dict-v1",
            rank = 0,
        )

        repeat(3) { index ->
            repository.recordDisplayedLookup(
                LookupAcknowledgement(
                    sessionId = java.util.UUID.randomUUID().toString(),
                    documentId = documentId,
                    blockId = block.id,
                    blockTextHash = CanonicalHash.block(block.text),
                    tokenStartUtf16 = start,
                    tokenEndUtf16 = start + "ventana".length,
                    surfaceForm = "ventana",
                    normalizedForm = SpanishNormalizer.normalize("ventana"),
                    contextSentence = block.text,
                    dictionaryVersion = candidate.dictionaryVersion,
                    displayResolution = LookupResolution.RESOLVED,
                    candidates = listOf(
                        LookupCandidateSnapshot(candidate, LexicalIdentity.unitId(candidate)),
                    ),
                    resultSource = LookupResultSource.LOCAL_DICTIONARY,
                    trigger = LookupTrigger.SINGLE_TAP,
                    occurredAt = 1_000L + index,
                ),
            )
        }

        val entry = repository.vocabularyEntries().single()
        val detail = requireNotNull(repository.vocabularyDetail(entry.lexicalUnitId))

        val distinctSentences = detail.contexts.map { it.sentence }.distinct().size
        println(
            "PROBE|lookup_events=3|encounterCount=${entry.encounterCount}" +
                "|storedContexts=${detail.totalContextCount}" +
                "|visibleContexts=${detail.contexts.size}" +
                "|distinctSentences=$distinctSentences",
        )

        // What the implementation actually does: every event is a stored context.
        assertEquals("the implementation counts lookup events, not distinct sentences", 3, entry.encounterCount)
        assertEquals(3, detail.totalContextCount)
        assertEquals(3, detail.contexts.size)
        // The fact that makes the distinction observable: three rows, one sentence.
        assertEquals("all three stored contexts are the same sentence", 1, distinctSentences)
    }

    private companion object {
        const val DB = "vocabulary-duplicate-context-probe.db"
    }
}
