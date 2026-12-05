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
 * Normative regression for ALPHA-VOCABULARY-CONTEXT-IDENTITY-01.
 *
 * SPEC §11.2 asks the card to show the number of *distinct* saved contexts. This case
 * was originally a diagnostic probe that demonstrated the opposite: three lookups of
 * one sentence produced three rows. It is now the regression that pins the contract:
 * three events, one distinct context, the newest event as representative, and the raw
 * history still intact.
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
    fun repeatedLookupOfOneSentenceCountsAsOneDistinctContext() = runBlocking {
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

        println(
            "PROBE|lookup_events=3|encounterCount=${entry.encounterCount}" +
                "|distinctContexts=${detail.totalContextCount}" +
                "|visibleContexts=${detail.contexts.size}" +
                "|unavailable=${detail.unverifiedLookupEventCount}",
        )

        // The contract: three events are ONE distinct saved context.
        assertEquals("three events, one distinct context", 1, detail.totalContextCount)
        assertEquals(1, detail.contexts.size)
        assertEquals(1, repository.vocabularyContextCount(entry.lexicalUnitId))
        assertEquals("all three events belong to that context", 3, detail.distinctContexts.single().eventCount)
        assertEquals("the representative is the newest event", 1_002L, detail.contexts.single().occurredAt)
        assertEquals(0, detail.unverifiedLookupEventCount)
        // The projection never rewrites history.
        assertEquals(3, entry.encounterCount)
        assertEquals("the raw events are preserved", 3, countRows())
    }

    private fun countRows(): Int =
        database.readableDatabase.rawQuery("SELECT COUNT(*) FROM lookup_events", null).use {
            if (it.moveToFirst()) it.getInt(0) else -1
        }

    private companion object {
        const val DB = "vocabulary-duplicate-context-probe.db"
    }
}
