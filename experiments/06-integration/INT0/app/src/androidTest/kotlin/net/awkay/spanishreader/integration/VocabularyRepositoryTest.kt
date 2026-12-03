package net.awkay.spanishreader.integration

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.dictionary.LocalDictionaryCandidate
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.LookupAcknowledgement
import net.awkay.spanishreader.integration.core.userdb.LookupCandidateSnapshot
import net.awkay.spanishreader.integration.core.userdb.LookupResolution
import net.awkay.spanishreader.integration.core.userdb.LookupResultSource
import net.awkay.spanishreader.integration.core.userdb.LookupTrigger
import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus
import net.awkay.spanishreader.integration.core.userdb.UserDatabase
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.integration.core.dictionary.LexicalIdentity
import net.awkay.spanishreader.integration.core.model.CanonicalHash
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Vocabulary projection against a real Android SQLite database. Every case uses a
 * separate synthetic test DB and records lookups only through the existing public
 * admission path.
 */
@RunWith(AndroidJUnit4::class)
class VocabularyRepositoryTest {
    private lateinit var context: Context
    private lateinit var database: UserDatabase
    private lateinit var repository: UserRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DB)
        database = UserDatabase(context, DB)
        repository = UserRepository(context, database)
    }

    @After
    fun tearDown() {
        repository.close()
        context.deleteDatabase(DB)
    }

    @Test
    fun emptyCollectionIsEmptyAndNullDetail() {
        assertTrue(repository.vocabularyEntries().isEmpty())
        assertNull(repository.vocabularyDetail("missing"))
    }

    @Test
    fun oneCommittedResolvedEventCreatesExactlyOneVisibleUnit() = runBlocking {
        val documentId = importText("La ventana está abierta.")
        record(
            documentId,
            "ventana",
            candidate("ventana:window", "ventana", "window"),
        )

        val entries = repository.vocabularyEntries()
        assertEquals(1, entries.size)
        val entry = entries.single()
        assertEquals("ventana", entry.lemma)
        assertEquals("window", entry.gloss)
        assertEquals(SavedWordStatus.AUTO_TRACKED, entry.status)
        assertEquals(1, entry.encounterCount)
        assertNotNull(entry.lastEncounterAt)
    }

    @Test
    fun repeatedCommittedLookupsIncreaseTheSameCount() = runBlocking {
        val documentId = importText("La ventana está abierta.")
        val candidate = candidate("ventana:window", "ventana", "window")
        record(documentId, "ventana", candidate, now = 1_000)
        record(documentId, "ventana", candidate, now = 2_000)
        record(documentId, "ventana", candidate, now = 3_000)

        val entry = repository.vocabularyEntries().single()
        assertEquals(3, entry.encounterCount)
        assertEquals(3_000L, entry.lastEncounterAt)
    }

    @Test
    fun twoDifferentMeaningsOfOneFormStaySeparate() = runBlocking {
        val documentId = importText("El vino estaba frío. Mateo vino después.")
        record(documentId, "vino", candidate("vino:wine", "vino", "wine"), now = 1_000)
        record(documentId, "vino", candidate("venir:come", "venir", "came"), now = 2_000)

        val entries = repository.vocabularyEntries()
        assertEquals(2, entries.size)
        assertEquals(setOf("vino", "venir"), entries.map { it.lemma }.toSet())
        assertEquals(setOf("wine", "came"), entries.map { it.gloss }.toSet())
        assertTrue(entries.map { it.lexicalUnitId }.toSet().size == 2)
    }

    @Test
    fun ambiguousEventDoesNotBecomeASavedUnitUntilPromotion() = runBlocking {
        val documentId = importText("El vino estaba frío.")
        val wine = candidate("vino:wine", "vino", "wine")
        val come = candidate("venir:come", "venir", "came")
        val eventId = recordAmbiguous(documentId, "vino", listOf(wine, come))

        assertTrue("unresolved ambiguity must not appear in Vocabulary", repository.vocabularyEntries().isEmpty())
        // The ambiguous display itself is a committed history event; it is simply not
        // attributed to any single lexical unit.
        assertEquals(1, repository.history().size)
        assertEquals(
            "AMBIGUOUS",
            database.readableDatabase.rawQuery(
                "SELECT display_resolution FROM lookup_events LIMIT 1",
                null,
            ).use { if (it.moveToFirst()) it.getString(0) else null },
        )

        repository.promoteCandidate(eventId, wine.candidateKey, now = 5_000)
        val entry = repository.vocabularyEntries().single()
        assertEquals("vino", entry.lemma)
        assertEquals("wine", entry.gloss)
        assertEquals(1, entry.encounterCount)
    }

    @Test
    fun promotedAmbiguousEventIsCountedExactlyOnce() = runBlocking {
        val documentId = importText("El vino estaba frío.")
        val wine = candidate("vino:wine", "vino", "wine")
        val come = candidate("venir:come", "venir", "came")
        val eventId = recordAmbiguous(documentId, "vino", listOf(wine, come))
        repository.promoteCandidate(eventId, wine.candidateKey, now = 5_000)

        val entry = repository.vocabularyEntries().single()
        assertEquals(1, entry.encounterCount)
        assertEquals(1, repository.vocabularyDetail(entry.lexicalUnitId)!!.contexts.size)
    }

    @Test
    fun uncommittedEventDoesNotAffectTheDisplayedCollection() = runBlocking {
        val documentId = importText("La ventana está abierta.")
        val window = candidate("ventana:window", "ventana", "window")
        record(documentId, "ventana", window, now = 1_000)
        val entry = repository.vocabularyEntries().single()
        assertEquals(1, entry.encounterCount)

        // A second admission that never finalized: the schema permits inserting an
        // event only with display_committed = 0 and forbids rolling a committed row
        // back, so the row is inserted directly in the uncommitted state.
        val located = locate(documentId, "ventana")
        database.writableDatabase.execSQL(
            """INSERT INTO lookup_events (
                   id, document_id, block_id, block_text_hash, occurrence_key,
                   token_start_utf16, token_end_utf16, surface_form, normalized_form,
                   context_sentence, display_payload_hash, display_committed,
                   display_resolution, display_lexical_unit_id, candidate_count,
                   resolution, resolution_source, lexical_unit_id,
                   dictionary_version, result_source, trigger, occurred_at)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 'RESOLVED', ?, 1,
                       'RESOLVED', 'DIRECT', ?, ?, 'LOCAL_DICTIONARY', 'SINGLE_TAP', ?)""",
            arrayOf<Any>(
                "uncommitted-event",
                documentId,
                located.blockId,
                CanonicalHash.block(located.blockText),
                "uncommitted-occurrence",
                located.start,
                located.end,
                "ventana",
                "ventana",
                located.sentence,
                "uncommitted-payload",
                entry.lexicalUnitId,
                entry.lexicalUnitId,
                window.dictionaryVersion,
                9_000L,
            ),
        )
        database.writableDatabase.execSQL(
            """INSERT INTO lookup_candidates (
                   event_id, candidate_key, rank, lexeme_uid, sense_uid, form_uid,
                   lexical_unit_id, lemma, pos, upos, gloss, dictionary_version)
               VALUES ('uncommitted-event', ?, 0, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
            arrayOf(
                window.candidateKey,
                window.lexemeUid,
                window.senseUid,
                window.formUid,
                entry.lexicalUnitId,
                window.lemma,
                window.pos,
                window.upos,
                window.gloss,
                window.dictionaryVersion,
            ),
        )

        val after = repository.vocabularyEntries().single()
        assertEquals("uncommitted events must not change the encounter count", 1, after.encounterCount)
        assertEquals(1_000L, after.lastEncounterAt)
        assertEquals(1, repository.vocabularyDetail(after.lexicalUnitId)!!.contexts.size)
    }

    @Test
    fun pinnedAndKnownStatusesAreReadFromSeededRows() = runBlocking {
        val documentId = importText("La ventana está abierta. El niño comió.")
        record(documentId, "ventana", candidate("ventana:window", "ventana", "window"), now = 1_000)
        record(documentId, "comió", candidate("comer:ate", "comer", "ate"), now = 2_000)

        val entries = repository.vocabularyEntries()
        val window = entries.first { it.lemma == "ventana" }
        val eat = entries.first { it.lemma == "comer" }
        database.writableDatabase.execSQL(
            "UPDATE saved_words SET status = 'PINNED' WHERE lexical_unit_id = ?",
            arrayOf(window.lexicalUnitId),
        )
        database.writableDatabase.execSQL(
            "UPDATE saved_words SET status = 'KNOWN' WHERE lexical_unit_id = ?",
            arrayOf(eat.lexicalUnitId),
        )

        val after = repository.vocabularyEntries().associateBy { it.lexicalUnitId }
        assertEquals(SavedWordStatus.PINNED, after.getValue(window.lexicalUnitId).status)
        assertEquals(SavedWordStatus.KNOWN, after.getValue(eat.lexicalUnitId).status)
    }

    @Test
    fun contextsBelongOnlyToTheSelectedUnit() = runBlocking {
        val first = importText("El vino estaba frío.", name = "wine.txt")
        val second = importText("Mateo vino después de desayunar.", name = "come.txt")
        val wine = candidate("vino:wine", "vino", "wine")
        val come = candidate("venir:come", "venir", "came")
        record(first, "vino", wine, now = 1_000)
        record(second, "vino", come, now = 2_000)

        val entries = repository.vocabularyEntries().associateBy { it.lemma }
        val wineDetail = repository.vocabularyDetail(entries.getValue("vino").lexicalUnitId)!!
        val comeDetail = repository.vocabularyDetail(entries.getValue("venir").lexicalUnitId)!!

        assertEquals(1, wineDetail.contexts.size)
        assertTrue(wineDetail.contexts.single().sentence.contains("frío"))
        assertEquals(1, comeDetail.contexts.size)
        assertTrue(comeDetail.contexts.single().sentence.contains("desayunar"))
        assertTrue(wineDetail.contexts.single().documentId != comeDetail.contexts.single().documentId)
    }

    @Test
    fun moreThanOneHundredEventsDoNotTruncateTheCollectionOrCounts() = runBlocking {
        val documentId = importText("La ventana está abierta. El niño comió una manzana.")
        val window = candidate("ventana:window", "ventana", "window")
        val eat = candidate("comer:ate", "comer", "ate")
        for (index in 0 until 120) {
            record(documentId, "ventana", window, now = 10_000L + index)
        }
        record(documentId, "comió", eat, now = 20_000)

        val entries = repository.vocabularyEntries()
        assertEquals(2, entries.size)
        val windowEntry = entries.first { it.lemma == "ventana" }
        assertEquals(120, windowEntry.encounterCount)
        assertEquals(1, entries.first { it.lemma == "comer" }.encounterCount)
        assertEquals(120, repository.vocabularyDetail(windowEntry.lexicalUnitId)!!.contexts.size.coerceAtMost(120))
    }

    @Test
    fun viewingVocabularyDoesNotWriteEventsOrChangeStatuses() = runBlocking {
        val documentId = importText("La ventana está abierta.")
        record(documentId, "ventana", candidate("ventana:window", "ventana", "window"))

        val eventsBefore = countRows("lookup_events")
        val candidatesBefore = countRows("lookup_candidates")
        val unitsBefore = countRows("lexical_units")
        val savedBefore = countRows("saved_words")
        val statusBefore = repository.vocabularyEntries().single().status

        repository.vocabularyEntries()
        repository.vocabularyEntries()
        val detail = repository.vocabularyDetail(repository.vocabularyEntries().single().lexicalUnitId)
        assertNotNull(detail)

        assertEquals(eventsBefore, countRows("lookup_events"))
        assertEquals(candidatesBefore, countRows("lookup_candidates"))
        assertEquals(unitsBefore, countRows("lexical_units"))
        assertEquals(savedBefore, countRows("saved_words"))
        assertEquals(statusBefore, repository.vocabularyEntries().single().status)
    }

    @Test
    fun formsReflectEncounteredSurfaceForms() = runBlocking {
        val documentId = importText("Mateo vino. Ayer vino también.")
        val come = candidate("venir:come", "venir", "came")
        record(documentId, "vino", come, now = 1_000)
        record(documentId, "vino", come, now = 2_000)

        val entry = repository.vocabularyEntries().single()
        assertEquals(listOf("vino"), entry.forms)
    }

    @Test
    fun vocabularyReadsWithoutAnyLanguageBinding() = runBlocking {
        // No AppContainer / Language Core is instantiated in this test at all.
        val documentId = importText("La ventana está abierta.")
        record(documentId, "ventana", candidate("ventana:window", "ventana", "window"))

        val entry = repository.vocabularyEntries().single()
        assertEquals("window", entry.gloss)
        assertEquals("La ventana está abierta.", repository.vocabularyDetail(entry.lexicalUnitId)!!.contexts.single().sentence)
    }


    @Test
    fun contextsBeyondTheDisplayLimitAreReportedButTruncatedInOrder() = runBlocking {
        val documentId = importText("La ventana está abierta. El niño comió una manzana.")
        val window = candidate("ventana:window", "ventana", "window")
        val eat = candidate("comer:ate", "comer", "ate")
        repeat(205) { index ->
            record(documentId, "ventana", window, now = 10_000L + index)
        }
        record(documentId, "comió", eat, now = 50_000)

        val entries = repository.vocabularyEntries()
        val windowEntry = entries.first { it.lemma == "ventana" }
        assertEquals("the encounter count stays complete", 205, windowEntry.encounterCount)

        val detail = repository.vocabularyDetail(windowEntry.lexicalUnitId)!!
        assertEquals("only the display window is returned", 200, detail.contexts.size)
        assertEquals("the true total is reported", 205, detail.totalContextCount)
        assertEquals(205, repository.vocabularyContextCount(windowEntry.lexicalUnitId))

        // Newest first, with the newest timestamp at the head.
        val times = detail.contexts.map { it.occurredAt }
        assertEquals(times.sortedDescending(), times)
        assertEquals(10_000L + 204, times.first())

        // No context of another unit leaked in.
        assertTrue(detail.contexts.all { it.sentence.contains("ventana") || it.surfaceForm == "ventana" })
        assertTrue(detail.contexts.none { it.surfaceForm == "comió" })

        // Stored data is unchanged by the read.
        assertEquals(206, countRows("lookup_events"))
        assertEquals(205, windowEntry.encounterCount)
    }

    @Test
    fun contextLimitDoesNotHideTheTotalForASmallCollection() = runBlocking {
        val documentId = importText("La ventana está abierta.")
        record(documentId, "ventana", candidate("ventana:window", "ventana", "window"))
        val entry = repository.vocabularyEntries().single()
        val detail = repository.vocabularyDetail(entry.lexicalUnitId)!!
        assertEquals(1, detail.contexts.size)
        assertEquals(1, detail.totalContextCount)
    }

    // ---------------------------------------------------------------- helpers

    private fun countRows(table: String): Int =
        database.readableDatabase.rawQuery("SELECT COUNT(*) FROM $table", null).use {
            if (it.moveToFirst()) it.getInt(0) else -1
        }

    private fun candidate(key: String, lemma: String, gloss: String): LocalDictionaryCandidate =
        LocalDictionaryCandidate(
            candidateKey = key,
            lexemeUid = "lex:$lemma",
            senseUid = key,
            formUid = "form:$lemma",
            lemma = lemma,
            normalizedLemma = lemma,
            pos = "noun",
            upos = "NOUN",
            gloss = gloss,
            dictionaryVersion = "int0-dict-v1",
            rank = 0,
        )

    private fun record(
        documentId: String,
        surface: String,
        candidate: LocalDictionaryCandidate,
        now: Long = 1_000,
    ) = runBlocking {
        val located = locate(documentId, surface)
        repository.recordDisplayedLookup(
            LookupAcknowledgement(
                sessionId = java.util.UUID.randomUUID().toString(),
                documentId = documentId,
                blockId = located.blockId,
                blockTextHash = CanonicalHash.block(located.blockText),
                tokenStartUtf16 = located.start,
                tokenEndUtf16 = located.end,
                surfaceForm = surface,
                normalizedForm = net.awkay.spanishreader.integration.core.model.SpanishNormalizer.normalize(surface),
                contextSentence = located.sentence,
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

    private fun recordAmbiguous(
        documentId: String,
        surface: String,
        candidates: List<LocalDictionaryCandidate>,
    ): String {
        val located = locate(documentId, surface)
        val withRanks = candidates.mapIndexed { index, candidate -> candidate.copy(rank = index) }
        return repository.recordDisplayedLookup(
            LookupAcknowledgement(
                sessionId = java.util.UUID.randomUUID().toString(),
                documentId = documentId,
                blockId = located.blockId,
                blockTextHash = CanonicalHash.block(located.blockText),
                tokenStartUtf16 = located.start,
                tokenEndUtf16 = located.end,
                surfaceForm = surface,
                normalizedForm = net.awkay.spanishreader.integration.core.model.SpanishNormalizer.normalize(surface),
                contextSentence = located.sentence,
                dictionaryVersion = withRanks.first().dictionaryVersion,
                displayResolution = LookupResolution.AMBIGUOUS,
                candidates = withRanks.map {
                    LookupCandidateSnapshot(it, LexicalIdentity.unitId(it))
                },
                resultSource = LookupResultSource.LOCAL_DICTIONARY,
                trigger = LookupTrigger.SINGLE_TAP,
                occurredAt = 1_000,
            ),
        )
    }

    private data class Located(
        val blockId: String,
        val blockText: String,
        val start: Int,
        val end: Int,
        val sentence: String,
    )

    private fun locate(documentId: String, surface: String): Located {
        val (_, blocks) = repository.loadDocument(documentId)!!
        for (block in blocks) {
            val index = block.text.indexOf(surface)
            if (index < 0) continue
            val sentence = net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
                .boundsAt(block.text, index, index + surface.length)
            return Located(
                blockId = block.blockId,
                blockText = block.text,
                start = index,
                end = index + surface.length,
                sentence = sentence.text,
            )
        }
        error("surface '$surface' not found in document")
    }

    private fun importText(text: String, name: String = "vocabulary.txt"): String {
        val document = (TxtImporter.importText(text, name) as ImportResult.Success).document
        return repository.importDocument(document, DocumentSourceKind.PASTE, now = 1000)
    }

    private companion object {
        const val DB = "vocabulary-projection-test.db"
    }
}
