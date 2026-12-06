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
import net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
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
        // 120 lookups of the same sentence are ONE distinct saved context (SPEC §11.2).
        val windowDetail = repository.vocabularyDetail(windowEntry.lexicalUnitId)!!
        assertEquals(120, windowDetail.distinctContexts.single().eventCount)
        assertEquals(1, windowDetail.totalContextCount)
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
    fun repeatedLookupOfOneSentenceIsOneDistinctContext() = runBlocking {
        // Normative regression: SPEC §11.2 asks for *distinct* saved contexts.
        // Three lookups of the same word in the same sentence are one context, not three.
        val documentId = importText("La ventana está abierta.")
        val window = candidate("ventana:window", "ventana", "window")
        record(documentId, "ventana", window, now = 1_000)
        record(documentId, "ventana", window, now = 2_000)
        record(documentId, "ventana", window, now = 3_000)

        val entry = repository.vocabularyEntries().single()
        // Raw history and the encounter counter are untouched by the projection.
        assertEquals(3, entry.encounterCount)
        assertEquals(3_000L, entry.lastEncounterAt)

        val detail = repository.vocabularyDetail(entry.lexicalUnitId)!!
        assertEquals("three events, one distinct sentence", 1, detail.totalContextCount)
        assertEquals(1, detail.contexts.size)
        assertEquals(1, detail.distinctContexts.size)
        assertEquals("the whole event count stays inside the group", 3, detail.distinctContexts.single().eventCount)
        assertEquals("the representative is the newest event", 3_000L, detail.contexts.single().occurredAt)
        assertEquals(0, detail.unverifiedLookupEventCount)
        assertEquals(1, repository.vocabularyContextCount(entry.lexicalUnitId))

        // Nothing was physically deleted: the raw rows are all still there.
        assertEquals(3, countRows("lookup_events"))
    }

    @Test
    fun sameSentenceTextAtDistinctPositionsCountsSeparately() = runBlocking {
        // Two paragraphs with the SAME sentence text, plus a repeat inside the first.
        // Equal clipped text must not merge them; the position is the identity.
        val documentId = importText(
            "La ventana está abierta.\n\nLa ventana está abierta.",
        )
        val window = candidate("ventana:window", "ventana", "window")
        repeat(2) { index -> record(documentId, "ventana", window, now = 1_000L + index) }
        recordInBlock(documentId, blockIndex = 1, "ventana", window, now = 2_000)

        val entry = repository.vocabularyEntries().single()
        val detail = repository.vocabularyDetail(entry.lexicalUnitId)!!
        assertEquals("two positions, two distinct contexts", 2, detail.totalContextCount)
        assertEquals(2, detail.distinctContexts.size)
        assertEquals(2, repository.vocabularyContextCount(entry.lexicalUnitId))
        // The first group is the repeated one.
        assertEquals(2, detail.distinctContexts.map { it.eventCount }.max())
    }

    @Test
    fun deletedContextsKeepExactGroupsAndExposeUnverifiedExcerptsSeparately() = runBlocking {
        val id = importText("La ventana está abierta.\n\nLa ventana está abierta.")
        val window = candidate("delete-window", "ventana", "window")
        repeat(2) { record(id, "ventana", window, now = 1_000L + it) }
        recordInBlock(id, 1, "ventana", window, now = 2_000)
        val secondId = importText("Otra ventana en la casa.")
        record(secondId, "ventana", window, now = 3_000)
        database.writableDatabase.execSQL(
            "UPDATE document_blocks SET block_text_hash='unverified' WHERE document_id=?", arrayOf(secondId),
        )
        val unit = repository.vocabularyEntries().single().lexicalUnitId
        val before = requireNotNull(repository.vocabularyDetail(unit))
        assertEquals(2, before.totalContextCount)
        assertEquals(1, before.unverifiedLookupEventCount)
        assertEquals(UserRepository.DeleteResult.Deleted, repository.deleteDocument(id, 5_000))
        assertEquals(UserRepository.DeleteResult.Deleted, repository.deleteDocument(secondId, 6_000))
        val after = requireNotNull(repository.vocabularyDetail(unit))
        assertEquals(before.totalContextCount, after.totalContextCount)
        assertEquals(before.distinctContexts.map { group ->
            group.copy(representative = group.representative.copy(sourceAvailable = false))
        }, after.distinctContexts)
        assertEquals(1, after.unverifiedLookupEventCount)
        assertEquals("Otra ventana en la casa.", after.unavailableSnapshots.single().sentence)
        assertTrue(!after.unavailableSnapshots.single().sourceAvailable)
        val group = after.distinctContexts.first()
        val request = net.awkay.spanishreader.integration.core.userdb.VocabularyContextRequest(
            unit, group.representative.eventId, requireNotNull(group.identity),
        )
        assertTrue(repository.lookupVocabularyContext(request) is
            net.awkay.spanishreader.integration.core.userdb.VocabularyContextLookup.Unavailable)
    }

    @Test
    fun equalTokenOffsetsInTwoBlocksDoNotShareSentenceBounds() = runBlocking {
        // Two blocks of ONE document with the word at the SAME token offsets but sentences
        // of different length. A bounds cache keyed by document + offsets (without the
        // block) would reuse the first block's sentence for the second, producing an
        // identity that can run past the shorter block. The cache key must include the
        // whole block identity.
        val shortSentence = "La ventana está aquí."
        val longSentence = "La ventana está abierta en el mercado desde ayer por la mañana."
        val documentId = importText("$shortSentence\n\n$longSentence")
        val window = candidate("ventana:window", "ventana", "window")
        val (_, blocks) = repository.loadDocument(documentId)!!
        assertEquals(2, blocks.size)
        val shortBlock = blocks[0]
        val longBlock = blocks[1]

        val shortStart = shortBlock.text.indexOf("ventana")
        val longStart = longBlock.text.indexOf("ventana")
        assertEquals("the fixture needs equal token offsets", shortStart, longStart)
        assertEquals("the sentences must differ in length", false, shortBlock.text.length == longBlock.text.length)
        assertTrue("the long block must be longer", longBlock.text.length > shortBlock.text.length)

        val shortBounds = SentenceSegmenter.boundsAt(shortBlock.text, shortStart, shortStart + "ventana".length)
        val longBounds = SentenceSegmenter.boundsAt(longBlock.text, longStart, longStart + "ventana".length)
        assertTrue(
            "the fixture must produce different sentence bounds",
            shortBounds.endUtf16 != longBounds.endUtf16,
        )

        // The NEWEST event is in the LONG block, so a shared cache would be seeded from
        // the short block first only if it were newer; use the older/longer pairing and
        // then the reverse too, so both traversal orders are covered.
        recordAt(documentId, longBlock.blockId, longBlock.text, longStart, "ventana", window, now = 2_000)
        recordAt(documentId, shortBlock.blockId, shortBlock.text, shortStart, "ventana", window, now = 1_000)

        val entry = repository.vocabularyEntries().single()
        val detail = repository.vocabularyDetail(entry.lexicalUnitId)!!
        assertEquals("two blocks are two distinct contexts", 2, detail.totalContextCount)
        val byBlock = detail.distinctContexts.associateBy { requireNotNull(it.identity).blockId }

        val shortIdentity = requireNotNull(byBlock.getValue(shortBlock.blockId).identity)
        val longIdentity = requireNotNull(byBlock.getValue(longBlock.blockId).identity)
        assertEquals("short sentence start", shortBounds.startUtf16, shortIdentity.sentenceStartUtf16)
        assertEquals("short sentence end", shortBounds.endUtf16, shortIdentity.sentenceEndUtf16)
        assertEquals("long sentence start", longBounds.startUtf16, longIdentity.sentenceStartUtf16)
        assertEquals("long sentence end", longBounds.endUtf16, longIdentity.sentenceEndUtf16)

        // No identity may run past the block it claims.
        assertTrue("short bounds stay inside the short block", shortIdentity.sentenceEndUtf16 <= shortBlock.text.length)
        assertTrue("long bounds stay inside the long block", longIdentity.sentenceEndUtf16 <= longBlock.text.length)

        // The newest event's block owns the representative.
        assertEquals(longBlock.blockId, requireNotNull(detail.distinctContexts.first().identity).blockId)
        assertEquals(2_000L, detail.distinctContexts.first().representative.occurredAt)
        // Raw history is untouched: the two recorded events are still there.
        assertEquals(2, countEventsFor(entry.lexicalUnitId))
    }

    @Test
    fun equalTokenOffsetsInTwoBlocksAreStableWhenTheLongBlockIsOlder() = runBlocking {
        // Reverse traversal order: the short block is newest, so it is read first. A
        // document-only cache key would then leak the SHORT bounds into the long block.
        val shortSentence = "La ventana está aquí."
        val longSentence = "La ventana está abierta en el mercado desde ayer por la mañana."
        val documentId = importText("$shortSentence\n\n$longSentence")
        val window = candidate("ventana:window", "ventana", "window")
        val (_, blocks) = repository.loadDocument(documentId)!!
        val shortBlock = blocks[0]
        val longBlock = blocks[1]
        val shortStart = shortBlock.text.indexOf("ventana")
        val longStart = longBlock.text.indexOf("ventana")

        recordAt(documentId, shortBlock.blockId, shortBlock.text, shortStart, "ventana", window, now = 2_000)
        recordAt(documentId, longBlock.blockId, longBlock.text, longStart, "ventana", window, now = 1_000)

        val longBounds = SentenceSegmenter.boundsAt(longBlock.text, longStart, longStart + "ventana".length)
        val entry = repository.vocabularyEntries().single()
        val detail = repository.vocabularyDetail(entry.lexicalUnitId)!!
        val longIdentity = requireNotNull(
            detail.distinctContexts.single { requireNotNull(it.identity).blockId == longBlock.blockId }.identity,
        )
        assertEquals("the long block must keep its own sentence end", longBounds.endUtf16, longIdentity.sentenceEndUtf16)
        assertTrue("the long sentence end stays inside its block", longIdentity.sentenceEndUtf16 <= longBlock.text.length)
    }

    @Test
    fun equalSentenceTextAtTwoPositionsInsideOneBlockCountsSeparately() = runBlocking {
        // One block, one paragraph, the SAME sentence text twice. Both occurrences share
        // the block hash AND the sentence text, so only the sentence offsets can tell
        // them apart. The assertion below pins that the fixture really is identical.
        val text = "La ventana está abierta. La ventana está abierta."
        val documentId = importText(text)
        val window = candidate("ventana:window", "ventana", "window")
        val (_, blocks) = repository.loadDocument(documentId)!!
        val block = blocks.single()
        val first = block.text.indexOf("ventana")
        val second = block.text.indexOf("ventana", first + 1)
        assertTrue("the fixture must repeat the sentence in one block", second > first)
        val sentenceOne = SentenceSegmenter.boundsAt(block.text, first, first + "ventana".length)
        val sentenceTwo = SentenceSegmenter.boundsAt(block.text, second, second + "ventana".length)
        assertEquals(
            "the fixture must contain two IDENTICAL sentences, not two different ones",
            sentenceOne.text,
            sentenceTwo.text,
        )
        assertTrue("but at different offsets", sentenceOne.startUtf16 != sentenceTwo.startUtf16)

        recordAt(documentId, block.blockId, block.text, first, "ventana", window, now = 1_000)
        recordAt(documentId, block.blockId, block.text, second, "ventana", window, now = 2_000)

        val entry = repository.vocabularyEntries().single()
        val detail = repository.vocabularyDetail(entry.lexicalUnitId)!!
        assertEquals("two sentence positions in one block are two contexts", 2, detail.totalContextCount)
        assertEquals(2, detail.distinctContexts.size)
        assertEquals(2, repository.vocabularyContextCount(entry.lexicalUnitId))
        val identities = detail.distinctContexts.map { requireNotNull(it.identity) }
        assertEquals("both rows share the block", 1, identities.map { it.blockId }.toSet().size)
        assertEquals("but differ by sentence start", 2, identities.map { it.sentenceStartUtf16 }.toSet().size)
    }

    @Test
    fun theSameSentenceInDifferentDocumentsCountsSeparately() = runBlocking {
        // Documents are deduplicated by content_hash, so two imports of identical text
        // are one document by contract. Use texts that differ elsewhere but keep the
        // same sentence in both: the sentence text matches, the document does not.
        val window = candidate("ventana:window", "ventana", "window")
        val first = importText("La ventana está abierta.\n\nPrimero.", name = "one.txt")
        val second = importText("La ventana está abierta.\n\nSegundo.", name = "two.txt")
        assertTrue("the two documents must be distinct rows", first != second)
        record(first, "ventana", window, now = 1_000)
        record(second, "ventana", window, now = 2_000)

        val entry = repository.vocabularyEntries().single()
        val detail = repository.vocabularyDetail(entry.lexicalUnitId)!!
        assertEquals("the same sentence text in two documents is two contexts", 2, detail.totalContextCount)
        assertEquals(2, repository.vocabularyContextCount(entry.lexicalUnitId))
        assertEquals(2, detail.distinctContexts.map { it.identity?.documentId }.toSet().size)
    }

    @Test
    fun repeatedWordInsideOneSentenceIsStillOneContext() = runBlocking {
        // "vino" appears twice in one sentence: two lookups, one sentence identity.
        val documentId = importText("El vino y el vino estaban fríos.")
        val wine = candidate("vino:wine", "vino", "wine")
        val (_, blocks) = repository.loadDocument(documentId)!!
        val text = blocks.single().text
        val first = text.indexOf("vino")
        val second = text.indexOf("vino", first + 1)
        assertTrue("the fixture must repeat the word in one sentence", second > first)
        recordAt(documentId, blocks.single().blockId, text, first, "vino", wine, now = 1_000)
        recordAt(documentId, blocks.single().blockId, text, second, "vino", wine, now = 2_000)

        val entry = repository.vocabularyEntries().single()
        val detail = repository.vocabularyDetail(entry.lexicalUnitId)!!
        assertEquals("both occurrences share one sentence", 1, detail.totalContextCount)
        assertEquals(2, detail.distinctContexts.single().eventCount)
    }

    @Test
    fun theDisplayCapKeepsTheLatestDistinctContextsAndTheTrueTotal() = runBlocking {
        // 205 genuinely distinct sentence locations, then 210 newer events that all
        // repeat the SAME newest sentence. Deduplication must happen before the cap.
        val paragraphs = (0 until 205).joinToString("\n\n") { "La ventana número $it está abierta." }
        val documentId = importText(paragraphs)
        val window = candidate("ventana:window", "ventana", "window")

        val (_, blocks) = repository.loadDocument(documentId)!!
        assertEquals(205, blocks.size)
        blocks.forEachIndexed { index, block ->
            recordAt(documentId, block.blockId, block.text, block.text.indexOf("ventana"), "ventana", window, now = 1_000L + index)
        }
        // Repeat only the newest sentence, with later timestamps.
        val newest = blocks.last()
        repeat(210) { index ->
            recordAt(
                documentId, newest.blockId, newest.text,
                newest.text.indexOf("ventana"), "ventana", window,
                now = 10_000L + index,
            )
        }

        val entry = repository.vocabularyEntries().single()
        assertEquals("encounter count still counts every event", 205 + 210, entry.encounterCount)

        // The read must touch each block once, not once per event. Set the counter to a
        // known value and check the exact number of block reads this read performs.
        repository.resetBlockSourceReadsForTest()
        val detail = repository.vocabularyDetail(entry.lexicalUnitId)!!
        assertEquals(
            "one block read per distinct block, not per event",
            205,
            repository.blockSourceReadsForTest,
        )
        assertEquals("the true distinct total ignores duplicates and the cap", 205, detail.totalContextCount)
        assertEquals(205, repository.vocabularyContextCount(entry.lexicalUnitId))
        assertEquals("only the display window is returned", 200, detail.contexts.size)
        assertEquals(200, detail.distinctContexts.size)

        // Every returned row is unique by its typed identity.
        val keys = detail.distinctContexts.map { requireNotNull(it.identity) }
        assertEquals("returned rows must be unique", keys.size, keys.toSet().size)
        // Newest first: the first row is the repeated newest sentence.
        assertEquals(newest.blockId, keys.first().blockId)
        assertEquals(
            "the repeated sentence stays one row even though it has 211 events",
            211,
            detail.distinctContexts.first().eventCount,
        )
        // The cap must keep the ACTUAL latest 200 distinct keys, not merely 200 rows.
        // Build the expected keys from the fixture itself: every block is one distinct
        // sentence, ordered by its newest event time. The newest block has 211 events,
        // the other blocks one each, so the expected window is the newest 200 blocks.
        val expectedBlocks = blocks.map { it.blockId }.toSet()
        val returnedBlocks = keys.map { it.blockId }.toSet()
        assertEquals("200 distinct block keys are shown", 200, returnedBlocks.size)
        assertTrue(
            "every returned key belongs to a real fixture block",
            returnedBlocks.all { it in expectedBlocks },
        )
        // Exact bounds for the newest representative, not just its block id: the cached
        // span must belong to THIS block.
        val newestText = "La ventana número 204 está abierta."
        val newestStart = newestText.indexOf("ventana")
        val newestBounds = SentenceSegmenter.boundsAt(newestText, newestStart, newestStart + "ventana".length)
        assertEquals(newestBounds.startUtf16, keys.first().sentenceStartUtf16)
        assertEquals(newestBounds.endUtf16, keys.first().sentenceEndUtf16)

        // The five oldest blocks must be exactly the ones outside the window.
        val expectedNewest200 = blocks.takeLast(200).map { it.blockId }.toSet()
        assertEquals(
            "the window is exactly the newest 200 distinct locations",
            expectedNewest200,
            returnedBlocks,
        )
        val excluded = expectedBlocks - expectedNewest200
        assertEquals("exactly five distinct locations are outside the window", 5, excluded.size)
        assertTrue(
            "the excluded keys are the five oldest",
            excluded == blocks.take(5).map { it.blockId }.toSet(),
        )
        // Deterministic order: strictly descending by representative time.
        val times = detail.contexts.map { it.occurredAt }
        assertEquals(times.sortedDescending(), times)
    }

    @Test
    fun aTieInsideOneGroupPicksTheLowestEventIdAndStaysStable() = runBlocking {
        // One unit, two distinct sentences, the SAME occurred_at. The newest-event rule
        // cannot decide, so the event id must order them, and inside a single group the
        // representative must be the lowest id of that group's events. This is the tie
        // the earlier test did not actually create (it used two different units).
        val documentId = importText("La ventana está abierta.\n\nLa ventana está cerrada.")
        val window = candidate("ventana:window", "ventana", "window")
        val (_, blocks) = repository.loadDocument(documentId)!!
        assertEquals(2, blocks.size)
        val first = blocks[0]
        val second = blocks[1]
        val firstStart = first.text.indexOf("ventana")
        val secondStart = second.text.indexOf("ventana")

        recordAt(documentId, first.blockId, first.text, firstStart, "ventana", window, now = 7_000)
        recordAt(documentId, first.blockId, first.text, firstStart, "ventana", window, now = 7_000)
        recordAt(documentId, second.blockId, second.text, secondStart, "ventana", window, now = 7_000)

        fun eventIds(blockId: String, start: Int): List<String> =
            repository.databaseForTests().rawQuery(
                "SELECT id FROM lookup_events WHERE document_id = ? AND block_id = ? " +
                    "AND token_start_utf16 = ? ORDER BY id ASC",
                arrayOf(documentId, blockId, start.toString()),
            ).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }

        val repeatedIds = eventIds(first.blockId, firstStart)
        val singleIds = eventIds(second.blockId, secondStart)
        assertEquals("the first sentence has two events", 2, repeatedIds.size)
        assertEquals("the second sentence has one event", 1, singleIds.size)

        val entry = repository.vocabularyEntries().single()
        val detail = repository.vocabularyDetail(entry.lexicalUnitId)!!
        assertEquals("two distinct sentences", 2, detail.totalContextCount)

        // Inside the repeated group the representative is the lowest id of its own events.
        val repeatedGroup = detail.distinctContexts.single { it.eventCount == 2 }
        assertEquals(
            "inside one group the representative is the lowest event id",
            repeatedIds.first(),
            repeatedGroup.representative.eventId,
        )
        val singleGroup = detail.distinctContexts.single { it.eventCount == 1 }
        assertEquals(singleIds.single(), singleGroup.representative.eventId)

        // With equal timestamps rows are ordered by ascending id.
        val orderedIds = detail.distinctContexts.map { it.representative.eventId }
        assertEquals("equal timestamps order by ascending event id", orderedIds.sorted(), orderedIds)

        // Stable across reads: no dependence on SQLite row order.
        val again = repository.vocabularyDetail(entry.lexicalUnitId)!!
        assertEquals(orderedIds, again.distinctContexts.map { it.representative.eventId })
    }

    @Test
    fun aBlockMissingFromTheDocumentIsQueriedOnceAndNotOnceperEvent() = runBlocking {
        // The read must cache absence. A nullable getOrPut treats the stored null as
        // "not computed" and re-queries the missing block for every event.
        //
        // Foreign keys and the immutability triggers keep a real user database from ever
        // reaching this state, so the fixture is built with enforcement temporarily off.
        // That does not change the schema and only prepares the unverifiable input; the
        // read under test runs with the normal configuration.
        val documentId = importText("La ventana está abierta.")
        val window = candidate("ventana:window", "ventana", "window")
        val (_, blocks) = repository.loadDocument(documentId)!!
        val block = blocks.single()
        val start = block.text.indexOf("ventana")
        repeat(3) { index ->
            recordAt(documentId, block.blockId, block.text, start, "ventana", window, now = 1_000L + index)
        }
        val entry = repository.vocabularyEntries().single()

        val db = repository.databaseForTests()
        db.execSQL("PRAGMA foreign_keys = OFF")
        try {
            db.execSQL(
                "DELETE FROM document_blocks WHERE document_id = ? AND block_id = ?",
                arrayOf(documentId, block.blockId),
            )
        } finally {
            db.execSQL("PRAGMA foreign_keys = ON")
        }
        assertEquals("the fixture must have no block row", 0, countRows("document_blocks"))

        repository.resetBlockSourceReadsForTest()
        val detail = repository.vocabularyDetail(entry.lexicalUnitId)!!
        assertEquals("the missing block is queried once, not per event", 1, repository.blockSourceReadsForTest)
        assertEquals("a missing block is not a distinct context", 0, detail.totalContextCount)
        assertEquals("every affected event is reported honestly", 3, detail.unverifiedLookupEventCount)
        assertEquals("history is preserved", 3, countRows("lookup_events"))
    }

    @Test
    fun unverifiableContextsAreCountedSeparatelyAndNeverMergedByText() = runBlocking {
        val documentId = importText("La ventana está abierta.")
        val window = candidate("ventana:window", "ventana", "window")
        record(documentId, "ventana", window, now = 1_000)

        val entry = repository.vocabularyEntries().single()
        val before = repository.vocabularyDetail(entry.lexicalUnitId)!!
        assertEquals(1, before.totalContextCount)
        assertEquals(0, before.unverifiedLookupEventCount)

        // Staling the stored block hash simulates a source the read cannot verify. The
        // event is not deleted, and it must not be merged into the distinct total.
        repository.databaseForTests().execSQL(
            "UPDATE document_blocks SET block_text_hash = 'stale'",
        )
        val after = repository.vocabularyDetail(entry.lexicalUnitId)!!
        assertEquals("stale rows are not counted as distinct", 0, after.totalContextCount)
        assertEquals("stale rows are reported honestly", 1, after.unverifiedLookupEventCount)
        assertEquals("history is preserved", 1, countRows("lookup_events"))
        assertEquals(0, repository.vocabularyContextCount(entry.lexicalUnitId))
    }

    @Test
    fun committedContextLookupResolvesTheExactEventAndRejectsMismatchedKeys() = runBlocking {
        val documentId = importText("La ventana está abierta.")
        val window = candidate("ventana:window", "ventana", "window")
        record(documentId, "ventana", window, now = 1_000)
        val entry = repository.vocabularyEntries().single()
        val group = repository.vocabularyDetail(entry.lexicalUnitId)!!.distinctContexts.single()
        val identity = requireNotNull(group.identity)
        val request = net.awkay.spanishreader.integration.core.userdb.VocabularyContextRequest(
            lexicalUnitId = entry.lexicalUnitId,
            eventId = group.representative.eventId,
            identity = identity,
        )

        val found = repository.lookupVocabularyContext(request)
        assertTrue("the exact committed event must resolve", found is
            net.awkay.spanishreader.integration.core.userdb.VocabularyContextLookup.Found)
        found as net.awkay.spanishreader.integration.core.userdb.VocabularyContextLookup.Found
        assertEquals(documentId, found.occurrence.documentId)
        assertEquals(identity.blockId, found.occurrence.blockId)
        assertEquals(identity.blockTextHash, found.occurrence.blockTextHash)
        assertEquals("ventana", found.occurrence.surfaceForm)
        assertEquals(3, found.occurrence.tokenStartUtf16)
        assertEquals(10, found.occurrence.tokenEndUtf16)
        assertEquals(UserRepository.ArchiveResult.Changed, repository.setDocumentArchived(documentId, true))
        assertEquals(found, repository.lookupVocabularyContext(request))

        suspend fun unavailable(next: net.awkay.spanishreader.integration.core.userdb.VocabularyContextRequest) {
            val result = repository.lookupVocabularyContext(next)
            assertTrue("request must be refused: $next", result is
                net.awkay.spanishreader.integration.core.userdb.VocabularyContextLookup.Unavailable)
        }
        unavailable(request.copy(eventId = "missing"))
        unavailable(request.copy(lexicalUnitId = "other"))
        unavailable(request.copy(identity = identity.copy(documentId = "other")))
        unavailable(request.copy(identity = identity.copy(blockId = "other")))
        unavailable(request.copy(identity = identity.copy(blockTextHash = "stale")))
        // The stored block changed after the event: its hash no longer agrees.
        database.writableDatabase.execSQL(
            "UPDATE document_blocks SET block_text_hash = 'stale'",
        )
        unavailable(request)
        // A soft-deleted source is refused even though the event row is intact.
        database.writableDatabase.execSQL(
            "UPDATE document_blocks SET block_text_hash = ?",
            arrayOf<Any?>(identity.blockTextHash),
        )
        database.writableDatabase.execSQL(
            "UPDATE documents SET deleted_at = 1 WHERE id = ?",
            arrayOf<Any?>(documentId),
        )
        unavailable(request)
        assertEquals("history is untouched", 1, countRows("lookup_events"))
    }

    @Test
    fun committedContextLookupRefusesAnAmbiguousOrUncommittedEvent() = runBlocking {
        val documentId = importText("El vino estaba frío.")
        val wine = candidate("vino:wine", "vino", "wine")
        val come = candidate("venir:come", "venir", "came")
        val ambiguousId = recordAmbiguous(documentId, "vino", listOf(wine, come))
        val located = locate(documentId, "vino")
        val identity = net.awkay.spanishreader.integration.core.userdb.SentenceIdentity(
            documentId = documentId,
            blockId = located.blockId,
            blockTextHash = CanonicalHash.block(located.blockText),
            sentenceStartUtf16 = 0,
            sentenceEndUtf16 = SentenceSegmenter.boundsAt(
                located.blockText, located.start, located.end,
            ).endUtf16,
        )
        // An ambiguous (not RESOLVED) event is never a verified card row.
        val ambiguous = repository.lookupVocabularyContext(
            net.awkay.spanishreader.integration.core.userdb.VocabularyContextRequest(
                lexicalUnitId = LexicalIdentity.unitId(wine),
                eventId = ambiguousId,
                identity = identity,
            ),
        )
        assertTrue(ambiguous is net.awkay.spanishreader.integration.core.userdb.VocabularyContextLookup.Unavailable)

        // Even after promotion the event is resolved, so the same exact event opens.
        repository.promoteCandidate(ambiguousId, wine.candidateKey, now = 2_000)
        val promoted = repository.lookupVocabularyContext(
            net.awkay.spanishreader.integration.core.userdb.VocabularyContextRequest(
                lexicalUnitId = LexicalIdentity.unitId(wine),
                eventId = ambiguousId,
                identity = identity,
            ),
        )
        assertTrue(promoted is net.awkay.spanishreader.integration.core.userdb.VocabularyContextLookup.Found)
        assertEquals(1, countRows("lookup_events"))
    }

    // ---------------------------------------------------------------- helpers

    /** Raw lookup events attributed to one unit, independent of the projection. */
    private fun countEventsFor(lexicalUnitId: String): Int =
        repository.databaseForTests().rawQuery(
            "SELECT COUNT(*) FROM lookup_events WHERE lexical_unit_id = ?",
            arrayOf(lexicalUnitId),
        ).use { if (it.moveToFirst()) it.getInt(0) else -1 }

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

    /**
     * Records one lookup at an explicit block and offset. Needed where the fixture has
     * several identical words or identical sentences, so a text search would be
     * ambiguous.
     */
    private fun recordAt(
        documentId: String,
        blockId: String,
        blockText: String,
        start: Int,
        surface: String,
        candidate: LocalDictionaryCandidate,
        now: Long,
    ) = runBlocking {
        val sentence = net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
            .boundsAt(blockText, start, start + surface.length)
        repository.recordDisplayedLookup(
            LookupAcknowledgement(
                sessionId = java.util.UUID.randomUUID().toString(),
                documentId = documentId,
                blockId = blockId,
                blockTextHash = CanonicalHash.block(blockText),
                tokenStartUtf16 = start,
                tokenEndUtf16 = start + surface.length,
                surfaceForm = surface,
                normalizedForm = net.awkay.spanishreader.integration.core.model.SpanishNormalizer.normalize(surface),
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

    /** Records a lookup in a specific paragraph of the imported document. */
    private fun recordInBlock(
        documentId: String,
        blockIndex: Int,
        surface: String,
        candidate: LocalDictionaryCandidate,
        now: Long,
    ) {
        val (_, blocks) = repository.loadDocument(documentId)!!
        val block = blocks[blockIndex]
        recordAt(
            documentId, block.blockId, block.text,
            block.text.indexOf(surface), surface, candidate, now,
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
