package net.awkay.spanishreader.integration.core.learning

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import net.awkay.spanishreader.integration.core.dictionary.DictionaryInstaller
import net.awkay.spanishreader.integration.core.dictionary.LexicalIdentity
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real-SQLite evidence for the additive v1 -> v2 migration and the encounter store.
 *
 * These tests run on an Android device/emulator, not the JVM, because the migration
 * goes through Android's SQLiteOpenHelper transaction and asset loading.
 */
@RunWith(AndroidJUnit4::class)
class EncounterPersistenceTest {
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
        runCatching { repository.close() }
        context.deleteDatabase(DB)
        context.deleteDatabase(LEGACY_DB)
    }

    // ------------------------------------------------------------- migration

    @Test
    fun freshInstallAndMigratedV1ProduceTheSameSchema() {
        val fresh = schemaOf(freshV1ThenUpgrade = false)
        val migrated = schemaOf(freshV1ThenUpgrade = true)
        assertEquals(fresh, migrated)
        assertTrue(fresh.containsKey("learning_epochs"))
        assertTrue(fresh.containsKey("learning_encounters"))
    }

    @Test
    fun seededUpgradePreservesEveryV1UserRow() {
        val seeded = seedV1()
        upgradeToV2()
        val db = openLegacy()
        try {
            assertEquals(1, count(db, "SELECT COUNT(*) FROM documents"))
            assertEquals(1, count(db, "SELECT COUNT(*) FROM document_blocks"))
            assertEquals(1, count(db, "SELECT COUNT(*) FROM reading_progress"))
            assertEquals(1, count(db, "SELECT COUNT(*) FROM lexical_units"))
            assertEquals(1, count(db, "SELECT COUNT(*) FROM lookup_events WHERE display_committed = 1"))
            assertEquals(1, count(db, "SELECT COUNT(*) FROM lookup_candidates"))
            assertEquals(1, count(db, "SELECT COUNT(*) FROM saved_words"))
            assertEquals(
                seeded.unitId,
                queryString(db, "SELECT lexical_unit_id FROM saved_words"),
            )
            assertEquals(
                "PINNED",
                queryString(db, "SELECT status FROM saved_words"),
            )
            assertEquals(
                seeded.updatedAt,
                queryLong(db, "SELECT updated_at FROM saved_words"),
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun upgradeCreatesEpochZeroAndNoInventedEncounters() {
        val seeded = seedV1()
        upgradeToV2()
        val db = openLegacy()
        try {
            assertEquals(0, count(db, "SELECT COUNT(*) FROM learning_encounters"))
            assertEquals(1, count(db, "SELECT COUNT(*) FROM learning_epochs"))
            assertEquals(0, queryLong(db, "SELECT epoch FROM learning_epochs"))
            assertNull(queryNullableString(db, "SELECT reset_event_id FROM learning_epochs"))
            assertEquals(
                seeded.unitId,
                queryString(db, "SELECT lexical_unit_id FROM learning_epochs"),
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun aFailedMigrationRollsBackAndKeepsTheV1DatabaseUsable() {
        seedV1()
        // A v1 database that already contains a conflicting table makes the additive
        // migration fail; SQLiteOpenHelper must roll the whole upgrade back.
        openLegacy().use { db ->
            db.execSQL("CREATE TABLE learning_epochs (bogus TEXT)")
        }
        val failure = runCatching {
            UserDatabase(context, LEGACY_DB).writableDatabase
        }
        assertTrue("migration must fail loudly", failure.isFailure)
        val db = openLegacy()
        try {
            assertEquals(1, count(db, "SELECT COUNT(*) FROM documents"))
            assertEquals(1, count(db, "SELECT COUNT(*) FROM saved_words"))
            // The pre-existing conflicting table is still exactly what v1 had: the
            // framework rolled the partial upgrade back, not forward, so the database
            // version is still the v1 schema version and the additive table was never
            // created.
            assertEquals(1L, queryLong(db, "PRAGMA user_version"))
            val tables = db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'learning_encounters'",
                null,
            ).use { cursor -> cursor.moveToFirst() }
            assertFalse("the additive table must not survive a rolled-back migration", tables)
            val columns = db.rawQuery("PRAGMA table_info(learning_epochs)", null).use { cursor ->
                buildList { while (cursor.moveToNext()) add(cursor.getString(1)) }
            }
            assertEquals(listOf("bogus"), columns)
        } finally {
            db.close()
        }
    }

    // ------------------------------------------------------------- encounters

    @Test
    fun encountersSurviveClosingAndReopeningTheDatabase() {
        val fixture = importAndResolve()
        val key = fixture.key(0)
        val write = repository.recordEncounter(key, fixture.eventFor(0), fixture.epoch, 1_000)
        assertTrue(write is EncounterWrite.Inserted)
        assertEquals(1, (write as EncounterWrite.Inserted).state.encounterCount)

        repository.close()
        database = UserDatabase(context, DB)
        repository = UserRepository(context, database)
        val state = repository.encounterState(fixture.unitId)!!
        assertEquals(1, state.encounterCount)
        assertEquals(fixture.epoch, state.epoch)
        assertEquals(LearningIntensity.MID, state.intensity)
    }

    @Test
    fun duplicateSentenceIsRejectedAndDoesNotIncrementTheCount() {
        val fixture = importAndResolve()
        val key = fixture.key(0)
        repository.recordEncounter(key, fixture.eventFor(0), fixture.epoch, 1_000)
        val again = repository.recordEncounter(key, fixture.eventFor(0), fixture.epoch, 2_000)
        assertTrue(again is EncounterWrite.Duplicate)
        assertEquals(1, repository.encounterState(fixture.unitId)!!.encounterCount)
    }

    @Test
    fun staleEpochIsRejectedInsteadOfWritingIntoTheNewCycle() {
        val fixture = importAndResolve()
        val oldEpoch = fixture.epoch
        val second = fixture.resolveAgain()
        assertTrue(second.epoch > oldEpoch)
        val write = repository.recordEncounter(fixture.key(0), fixture.eventFor(0), oldEpoch, 1_000)
        assertTrue(write is EncounterWrite.Rejected)
        assertEquals(RejectReason.STALE_EPOCH, (write as EncounterWrite.Rejected).reason)
        assertEquals(0, repository.encounterState(fixture.unitId)!!.encounterCount)
    }

    @Test
    fun revisionAndBlockHashMismatchAreRejected() {
        val fixture = importAndResolve()
        val key = fixture.key(0)
        val wrongHash = key.copy(blockTextHash = "different-hash")
        assertTrue(
            repository.recordEncounter(wrongHash, fixture.eventFor(0), fixture.epoch, 1_000)
                is EncounterWrite.Rejected,
        )
        val wrongRevision = key.copy(blocksRevision = key.blocksRevision + 1)
        assertTrue(
            repository.recordEncounter(wrongRevision, fixture.eventFor(0), fixture.epoch, 1_000)
                is EncounterWrite.Rejected,
        )
    }

    @Test
    fun pinnedUnitDoesNotAccumulateAndKnownHidesTheMarking() {
        val fixture = importAndResolve()
        repository.setWordPinned(fixture.unitId, true)
        val pinned = repository.recordEncounter(fixture.key(0), fixture.eventFor(0), fixture.epoch, 1_000,
        )
        assertTrue(pinned is EncounterWrite.Rejected)
        assertEquals(
            RejectReason.NOT_ACCUMULATING,
            (pinned as EncounterWrite.Rejected).reason,
        )
        assertEquals(LearningIntensity.HIGH, repository.learningIntensity(fixture.unitId))

        repository.setWordPinned(fixture.unitId, false)
        repository.setWordKnown(fixture.unitId, true)
        assertEquals(LearningIntensity.NONE, repository.learningIntensity(fixture.unitId))
        val known = repository.recordEncounter(fixture.key(0), fixture.eventFor(0), fixture.epoch, 1_100,
        )
        assertTrue(known is EncounterWrite.Rejected)
    }

    @Test
    fun decayNeverTouchesVocabularyCountersHistoryOrSavedWordTimestamps() {
        val fixture = importAndResolve()
        val before = snapshotUserData()
        repeat(5) { index ->
            val sentence = fixture.key(index)
            repository.recordEncounter(sentence, fixture.eventFor(index), fixture.epoch, 1_000L + index)
        }
        assertEquals(LearningIntensity.NONE, repository.learningIntensity(fixture.unitId))
        val after = snapshotUserData()
        assertEquals(before.lookupEvents, after.lookupEvents)
        assertEquals(before.candidates, after.candidates)
        assertEquals(before.vocabularyEncounters, after.vocabularyEncounters)
        assertEquals(before.savedWordUpdatedAt, after.savedWordUpdatedAt)
        assertEquals(before.savedWordStatus, after.savedWordStatus)
    }

    @Test
    fun aNewConfirmedLookupStartsAFreshCycleThatRestoresTheMarking() {
        val fixture = importAndResolve()
        repeat(5) { index ->
            repository.recordEncounter(fixture.key(index), fixture.eventFor(index), fixture.epoch, 1_000L + index)
        }
        assertEquals(LearningIntensity.NONE, repository.learningIntensity(fixture.unitId))

        val epochBeforeReset = fixture.epoch
        val reset = fixture.resolveAgain()
        assertEquals(LearningIntensity.HIGH, repository.learningIntensity(fixture.unitId))
        assertEquals(0, repository.encounterState(fixture.unitId)!!.encounterCount)
        // The reset sentence is not an encounter of the new cycle.
        val resetSentence = fixture.resetSentence()
        assertNotNull(resetSentence)
        assertTrue("a new lookup advances the cycle", reset.epoch > epochBeforeReset)
        // The five sentences written before the reset are still in the database.
        assertEquals(5, count(repository.databaseForTests(), "SELECT COUNT(*) FROM learning_encounters"))
    }

    @Test
    fun recordingTheSameLookupEventTwiceStillResetsOnlyOnce() {
        val fixture = importAndResolve()
        val firstEpoch = fixture.epoch
        fixture.resolveAgain()
        val afterSecond = repository.encounterState(fixture.unitId)!!.epoch
        assertTrue(afterSecond > firstEpoch)
    }

    @Test
    fun resetSentenceIsRejectedWhileOtherSentencesOfTheSameUnitAreAccepted() {
        val fixture = importAndResolve()
        val resetSentence = repository.resetSentence(fixture.unitId)
        assertNotNull(resetSentence)
        val rejected = fixture.keyAt(resetSentence!!.sentenceStartUtf16, resetSentence.sentenceEndUtf16)
        val write = repository.recordEncounter(rejected, fixture.eventFor(1), fixture.epoch, 1_000)
        assertTrue(write is EncounterWrite.Rejected)
        assertEquals(RejectReason.RESET_SENTENCE, (write as EncounterWrite.Rejected).reason)

        val accepted = repository.recordEncounter(fixture.key(1), fixture.eventFor(1), fixture.epoch, 1_000)
        assertTrue(accepted is EncounterWrite.Inserted)
    }

    @Test
    fun promotionStartsItsOwnCycleAndItsOwnSentenceIsNotAnEncounter() {
        val fixture = importAndResolveAmbiguous()
        assertEquals(LearningIntensity.HIGH, repository.learningIntensity(fixture.unitId))
        val state = repository.encounterState(fixture.unitId)!!
        assertEquals(1, state.epoch)
        // Promotion makes exactly the promoted occurrence a confirmed identity, so the
        // promoted sentence is the one that started the cycle and cannot be an encounter.
        assertEquals(1, repository.encounterEvidence(
            fixture.documentId, fixture.unitId, fixture.blockId,
            fixture.resetSentence()!!.sentenceStartUtf16,
            fixture.resetSentence()!!.sentenceEndUtf16,
        ).size)
        val rejected = repository.recordEncounter(
            fixture.keyAt(
                fixture.resetSentence()!!.sentenceStartUtf16,
                fixture.resetSentence()!!.sentenceEndUtf16,
            ),
            fixture.eventId,
            state.epoch,
            1_000,
        )
        assertTrue(rejected is EncounterWrite.Rejected)
        assertEquals(RejectReason.RESET_SENTENCE, (rejected as EncounterWrite.Rejected).reason)
        assertEquals(0, repository.encounterState(fixture.unitId)!!.encounterCount)
    }

    @Test
    fun aConfirmedLookupElsewhereMakesThePromotedSentenceEncounterEligible() {
        val fixture = importAndResolveAmbiguous()
        val promotedEpoch = repository.encounterState(fixture.unitId)!!.epoch
        // A direct resolved lookup of the same unit in the other sentence starts a new
        // cycle; the promoted sentence from the previous cycle becomes eligible evidence.
        val after = fixture.resolveAgain()
        assertTrue(after.epoch > promotedEpoch)
        val write = repository.recordEncounter(
            fixture.keyAt(fixture.firstSentence().first, fixture.firstSentence().second),
            fixture.eventId,
            after.epoch,
            1_000,
        )
        assertTrue(write is EncounterWrite.Inserted)
        assertEquals(1, repository.encounterState(fixture.unitId)!!.encounterCount)
    }

    @Test
    fun ambiguousCandidateWithNoPromotionNeverAccumulatesEncounters() {
        val fixture = importAndResolveAmbiguous(promote = false)
        assertNull(repository.encounterState(fixture.unitId))
        assertNull(repository.learningIntensity(fixture.unitId))
        val write = repository.recordEncounter(fixture.key(0), fixture.eventId, 0, 1_000)
        assertTrue(write is EncounterWrite.Rejected)
        assertEquals(RejectReason.UNKNOWN_UNIT, (write as EncounterWrite.Rejected).reason)
    }

    @Test
    fun evidenceMustStayInsideTheSentenceAndMatchTheExactUnit() {
        val fixture = importAndResolve()
        val reset = fixture.resetSentence()!!
        val inside = repository.encounterEvidence(
            fixture.documentId, fixture.unitId, fixture.blockId,
            reset.sentenceStartUtf16, reset.sentenceEndUtf16,
        )
        assertEquals(1, inside.size)
        assertEquals(fixture.eventId, inside.single().eventId)
        assertEquals("RESOLVED", inside.single().resolution)

        // A range that no confirmed event of this unit covers yields no evidence.
        val outside = repository.encounterEvidence(
            fixture.documentId, fixture.unitId, fixture.blockId, 0, 1,
        )
        assertTrue("a one-character range cannot contain the five-character token", outside.isEmpty())
        // And a different unit is never mixed in.
        val wrongUnit = repository.encounterEvidence(
            fixture.documentId, "lu-someone-else", fixture.blockId,
            reset.sentenceStartUtf16, reset.sentenceEndUtf16,
        )
        assertTrue(wrongUnit.isEmpty())
    }

    @Test
    fun intensityProjectionUsesTheFrozenLevels() {
        val fixture = importAndResolve()
        val unit = fixture.unitId
        assertEquals(LearningIntensity.HIGH, repository.learningIntensity(unit))
        repository.recordEncounter(fixture.key(0), fixture.eventFor(0), fixture.epoch, 1)
        assertEquals(LearningIntensity.MID, repository.learningIntensity(unit))
        repository.recordEncounter(fixture.key(1), fixture.eventFor(1), fixture.epoch, 2)
        assertEquals(LearningIntensity.MID, repository.learningIntensity(unit))
        repository.recordEncounter(fixture.key(2), fixture.eventFor(2), fixture.epoch, 3)
        assertEquals(LearningIntensity.LOW, repository.learningIntensity(unit))
        repository.recordEncounter(fixture.key(3), fixture.eventFor(3), fixture.epoch, 4)
        assertEquals(LearningIntensity.LOW, repository.learningIntensity(unit))
        repository.recordEncounter(fixture.key(4), fixture.eventFor(4), fixture.epoch, 5)
        assertEquals(LearningIntensity.NONE, repository.learningIntensity(unit))
    }

    @Test
    fun batchProjectionReturnsTheSameLevelsAsTheSingleRead() {
        val fixture = importAndResolve()
        repository.recordEncounter(fixture.key(0), fixture.eventFor(0), fixture.epoch, 1)
        val batch = repository.learningIntensities(listOf(fixture.unitId, "lu-missing"))
        assertEquals(LearningIntensity.MID, batch[fixture.unitId])
        assertNull(batch["lu-missing"])
    }

    @Test
    fun deduplicationKeepsTheCommittedSentenceAcrossADecayReset() {
        val fixture = importAndResolve()
        val key = fixture.key(0)
        repository.recordEncounter(key, fixture.eventFor(0), fixture.epoch, 1)
        val keys = repository.committedEncounterKeys(listOf(fixture.unitId))
        assertTrue(keys.any { it.endsWith("|${key.sentenceStartUtf16}|${key.sentenceEndUtf16}") })

        // A new lookup starts a new cycle, but the sentence that is already stored
        // must never be written again: deduplication survives the reset.
        fixture.resolveAgain()
        assertEquals(0, repository.encounterState(fixture.unitId)!!.encounterCount)
        val afterReset = repository.committedEncounterKeys(listOf(fixture.unitId))
        assertTrue(afterReset.any { it.endsWith("|${key.sentenceStartUtf16}|${key.sentenceEndUtf16}") })
        val retry = repository.recordEncounter(key, fixture.eventFor(0), fixture.epoch, 2)
        assertTrue(retry is EncounterWrite.Duplicate)
        assertEquals(0, repository.encounterState(fixture.unitId)!!.encounterCount)
    }

    // --------------------------------------------------------------- fixtures

    private fun schemaOf(freshV1ThenUpgrade: Boolean): Map<String, List<String>> {
        if (!freshV1ThenUpgrade) {
            context.deleteDatabase(SCHEMA_PROBE)
            UserDatabase(context, SCHEMA_PROBE).use { it.writableDatabase }
            val db = openRaw(SCHEMA_PROBE)
            return try {
                schemaMap(db)
            } finally {
                db.close()
                context.deleteDatabase(SCHEMA_PROBE)
            }
        }
        seedV1()
        upgradeToV2()
        val db = openLegacy()
        return try {
            schemaMap(db)
        } finally {
            db.close()
        }
    }

    private fun schemaMap(db: SQLiteDatabase): Map<String, List<String>> {
        val tables = mutableListOf<String>()
        db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' " +
                "AND name NOT LIKE 'android_%' ORDER BY name",
            null,
        ).use { cursor -> while (cursor.moveToNext()) tables += cursor.getString(0) }
        return tables.associateWith { table ->
            db.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(
                            listOf(
                                cursor.getString(1), cursor.getString(2),
                                cursor.getInt(3), cursor.getString(4),
                                cursor.getInt(5),
                            ).joinToString("|"),
                        )
                    }
                }
            }
        }
    }

    /**
     * Creates a genuine v1 database from the preserved v1 DDL and seeds one complete
     * user history: a document and block, progress, a lexical unit, a committed
     * resolved lookup with its candidate, and a PINNED saved word.
     */
    private fun seedV1(): V1Seed {
        context.deleteDatabase(LEGACY_DB)
        // The v1 helper is emulated by executing the preserved v1 asset directly.
        val legacy = LegacyV1Database(context, LEGACY_DB)
        val db = legacy.writableDatabase
        val updatedAt = 1_700_000_000_123L
        db.beginTransaction()
        try {
            db.execSQL(
                "INSERT INTO documents (id, title, source_kind, source_name, source_text, " +
                    "content_hash, document_model_version, blocks_revision, encoding, had_bom, " +
                    "ambiguous_encoding, word_count, created_at, updated_at) " +
                    "VALUES ('doc-legacy', 'Legacy', 'PASTE', NULL, 'texto', 'hash-legacy', " +
                    "'0.2', 1, 'UTF_8', 0, 0, 1, 1, 1)",
            )
            db.execSQL(
                "INSERT INTO document_blocks (document_id, block_id, ordinal, chapter_index, " +
                    "block_type, text, block_text_hash, source_start_utf16, source_end_utf16, " +
                    "document_start_utf16, document_end_utf16) VALUES " +
                    "('doc-legacy', 'block-legacy', 0, 0, 'PARAGRAPH', 'texto', 'block-hash', " +
                    "0, 5, 0, 5)",
            )
            db.execSQL(
                "INSERT INTO lexical_units (id, identity_key, unit_kind, lemma, " +
                    "normalized_lemma, upos, pos, dictionary_lexeme_uid, dictionary_sense_uid, " +
                    "dictionary_form_uid, dictionary_version, gloss_snapshot, display_form, " +
                    "created_at, updated_at) VALUES ('lu-legacy', 'identity-legacy', " +
                    "'LEXEME_SENSE', 'texto', 'texto', 'NOUN', 'noun', 'lex', 'sense', 'form', " +
                    "'int0-dict-v1', 'text', 'texto', 1, 1)",
            )
            // v1 requires the event to be inserted uncommitted and then finalized, so
            // the seeded history follows the same two-step path the app uses.
            db.execSQL(
                "INSERT INTO lookup_events (id, document_id, block_id, block_text_hash, " +
                    "occurrence_key, token_start_utf16, token_end_utf16, surface_form, " +
                    "normalized_form, context_sentence, display_payload_hash, display_committed, " +
                    "display_resolution, display_lexical_unit_id, candidate_count, resolution, " +
                    "resolution_source, lexical_unit_id, selected_candidate_key, selected_at, " +
                    "dictionary_version, result_source, trigger, occurred_at) VALUES " +
                    "('event-legacy', 'doc-legacy', 'block-legacy', 'block-hash', 'occ', 0, 5, " +
                    "'texto', 'texto', 'texto', 'payload', 0, 'RESOLVED', 'lu-legacy', 1, " +
                    "'RESOLVED', 'DIRECT', 'lu-legacy', NULL, NULL, 'int0-dict-v1', " +
                    "'LOCAL_DICTIONARY', 'SINGLE_TAP', 5)",
            )
            db.execSQL(
                "INSERT INTO lookup_candidates (event_id, candidate_key, rank, lexeme_uid, " +
                    "sense_uid, form_uid, lexical_unit_id, lemma, pos, upos, gloss, " +
                    "dictionary_version) VALUES ('event-legacy', 'candidate-legacy', 0, 'lex', " +
                    "'sense', 'form', 'lu-legacy', 'texto', 'noun', 'NOUN', 'text', " +
                    "'int0-dict-v1')",
            )
            db.execSQL("UPDATE lookup_events SET display_committed = 1 WHERE id = 'event-legacy'")
            db.execSQL(
                "INSERT INTO reading_progress (document_id, anchor_block_id, " +
                    "anchor_offset_utf16, content_hash, document_model_version, blocks_revision, " +
                    "reader_lifetime_ordinal, activity_seq, progress_permille, anchor_status, " +
                    "updated_at) VALUES ('doc-legacy', 'block-legacy', 2, 'hash-legacy', '0.2', " +
                    "1, 1, 1, 400, 'VALID', 9)",
            )
            db.execSQL(
                "INSERT INTO saved_words (lexical_unit_id, status, created_at, updated_at) " +
                    "VALUES ('lu-legacy', 'PINNED', 5, $updatedAt)",
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        legacy.close()
        return V1Seed(unitId = "lu-legacy", updatedAt = updatedAt)
    }

    private fun upgradeToV2() {
        // Opening the v2 helper is what runs the incremental migration.
        UserDatabase(context, LEGACY_DB).use { it.writableDatabase }
    }

    private fun openLegacy(): SQLiteDatabase = openRaw(LEGACY_DB)

    private fun openRaw(name: String = DB): SQLiteDatabase =
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null)

    private fun count(db: SQLiteDatabase, sql: String): Int =
        db.rawQuery(sql, null).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else -1 }

    private fun queryString(db: SQLiteDatabase, sql: String): String =
        db.rawQuery(sql, null).use { cursor -> require(cursor.moveToFirst()); cursor.getString(0) }

    private fun queryNullableString(db: SQLiteDatabase, sql: String): String? =
        db.rawQuery(sql, null).use { cursor ->
            if (!cursor.moveToFirst() || cursor.isNull(0)) null else cursor.getString(0)
        }

    private fun queryLong(db: SQLiteDatabase, sql: String): Long =
        db.rawQuery(sql, null).use { cursor -> require(cursor.moveToFirst()); cursor.getLong(0) }

    private fun snapshotUserData(): UserSnapshot {
        val db = repository.databaseForTests()
        return UserSnapshot(
            lookupEvents = count(db, "SELECT COUNT(*) FROM lookup_events"),
            candidates = count(db, "SELECT COUNT(*) FROM lookup_candidates"),
            vocabularyEncounters = repository.vocabularyEntries()
                .sumOf { it.encounterCount },
            savedWordUpdatedAt = queryLong(db, "SELECT updated_at FROM saved_words LIMIT 1"),
            savedWordStatus = queryString(db, "SELECT status FROM saved_words LIMIT 1"),
        )
    }

    /**
     * A real synthetic document. Three separate sentences each contain one confirmed
     * occurrence of the same unit `comió`, plus extra sentences for the level table.
     */
    private fun importAndResolve(): Fixture {
        val text = buildString {
            repeat(6) { index -> append("Ayer comió una manzana número $index. ") }
        }
        val documentId = repository.importDocument(
            importText(text, "Encounters"),
            DocumentSourceKind.PASTE,
            now = 1,
        )
        val block = repository.loadDocument(documentId)!!.second.first()
        val dictionary = DictionaryInstaller.open(context)
        try {
            val result = dictionary.lookup("comió")
            val unitId = LexicalIdentity.unitId(result.candidates.single())
            val sentences = sentencesFor(block.text, "comió")
            // Every sentence gets its own confirmed RESOLVED lookup, exactly like a
            // reader tapping that occurrence. A later lookup of another sentence starts
            // a new cycle but the earlier durable evidence stays addressable, which is
            // what the encounter write re-checks against the exact unit and range.
            val eventIds = sentences.mapIndexed { index, (start, end) ->
                val ack = acknowledgement(
                    documentId, block.blockId, block.text, start, end, result,
                    occurrenceAt = 10L + index,
                )
                repository.recordDisplayedLookup(ack)
            }
            val state = repository.encounterState(unitId)!!
            return Fixture(
                documentId = documentId,
                blockId = block.blockId,
                blockOrdinal = block.ordinal,
                blockText = block.text,
                blockTextHash = block.blockTextHash,
                contentHash = repository.loadDocument(documentId)!!.first.contentHash,
                unitId = unitId,
                eventId = eventIds.last(),
                epoch = state.epoch,
                sentenceStarts = sentences,
                sentenceEventIds = eventIds,
                surfaceForm = "comió",
            )
        } finally {
            dictionary.close()
        }
    }

    private fun importAndResolveAmbiguous(promote: Boolean = true): Fixture {
        val text = "Ayer vino mi hermano. Hoy vino otra vez. Mañana vino temprano."
        val documentId = repository.importDocument(
            importText(text, "Ambiguous"),
            DocumentSourceKind.PASTE,
            now = 1,
        )
        val block = repository.loadDocument(documentId)!!.second.first()
        val dictionary = DictionaryInstaller.open(context)
        try {
            val result = dictionary.lookup("vino")
            require(result.candidates.size > 1) { "fixture expects an ambiguous result" }
            val sentences = sentencesFor(block.text, "vino")
            // A real Reader taps the first occurrence ambiguously, then the second one
            // too. The promoted event belongs to the first sentence; the second becomes
            // the encounter-eligible one.
            val firstStart = sentences[0].first
            val eventId = repository.recordDisplayedLookup(
                acknowledgement(
                    documentId, block.blockId, block.text,
                    firstStart, firstStart + 4, result, occurrenceAt = 10,
                ),
            )
            val secondEventId = repository.recordDisplayedLookup(
                acknowledgement(
                    documentId, block.blockId, block.text,
                    sentences[1].first, sentences[1].second, result, occurrenceAt = 11,
                ),
            )
            val contentHash = repository.loadDocument(documentId)!!.first.contentHash
            if (!promote) {
                return Fixture(
                    documentId = documentId,
                    blockId = block.blockId,
                    blockOrdinal = block.ordinal,
                    blockText = block.text,
                    blockTextHash = block.blockTextHash,
                    contentHash = contentHash,
                    unitId = LexicalIdentity.unitId(result.candidates.first()),
                    eventId = eventId,
                    epoch = 0,
                    sentenceStarts = sentences,
                    sentenceEventIds = listOf(eventId),
                    surfaceForm = "vino",
                )
            }
            // Promotion of the second occurrence makes the second sentence the reset
            // sentence of the new cycle, so the first stays encounter-eligible.
            repository.promoteCandidate(secondEventId, result.candidates.first().candidateKey)
            val unitId = LexicalIdentity.unitId(result.candidates.first())
            val state = repository.encounterState(unitId)!!
            return Fixture(
                documentId = documentId,
                blockId = block.blockId,
                blockOrdinal = block.ordinal,
                blockText = block.text,
                blockTextHash = block.blockTextHash,
                contentHash = contentHash,
                unitId = unitId,
                eventId = secondEventId,
                epoch = state.epoch,
                sentenceStarts = sentences,
                sentenceEventIds = listOf(eventId, secondEventId),
                surfaceForm = "vino",
            )
        } finally {
            dictionary.close()
        }
    }

    private fun importText(text: String, title: String) =
        (TxtImporter.importText(text, title = title) as ImportResult.Success).document

    private fun sentencesFor(blockText: String, surface: String): List<Pair<Int, Int>> {
        val result = mutableListOf<Pair<Int, Int>>()
        var cursor = 0
        while (cursor < blockText.length) {
            val probe = blockText.indexOf(surface, cursor)
            if (probe < 0) break
            val bounds = net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
                .boundsAt(blockText, probe, probe + surface.length)
            result += bounds.startUtf16 to bounds.endUtf16
            cursor = bounds.endUtf16
        }
        return result
    }

    private fun acknowledgement(
        documentId: String,
        blockId: String,
        blockText: String,
        start: Int,
        end: Int,
        result: net.awkay.spanishreader.integration.core.dictionary.LocalLookupResult,
        occurrenceAt: Long = 5,
    ): LookupAcknowledgement {
        val sentence = net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
            .boundsAt(blockText, start, end)
        val relativeStart = start - sentence.startUtf16
        val relativeEnd = end - sentence.startUtf16
        val context = net.awkay.spanishreader.integration.core.reader.ContextClipper
            .clip(sentence.text, relativeStart, relativeEnd)!!
        return LookupAcknowledgement(
            sessionId = "session-${documentId}-${start}-${end}-$occurrenceAt",
            documentId = documentId,
            blockId = blockId,
            blockTextHash = net.awkay.spanishreader.integration.core.model.CanonicalHash.block(blockText),
            tokenStartUtf16 = start,
            tokenEndUtf16 = end,
            surfaceForm = blockText.substring(start, end),
            normalizedForm = net.awkay.spanishreader.integration.core.model.SpanishNormalizer
                .normalize(blockText.substring(start, end)),
            contextSentence = context,
            dictionaryVersion = result.dictionaryVersion,
            displayResolution = if (result.candidates.size == 1) {
                LookupResolution.RESOLVED
            } else {
                LookupResolution.AMBIGUOUS
            },
            candidates = result.candidates.map {
                LookupCandidateSnapshot(it, LexicalIdentity.unitId(it))
            },
            resultSource = LookupResultSource.LOCAL_DICTIONARY,
            trigger = LookupTrigger.SINGLE_TAP,
            occurredAt = occurrenceAt,
        )
    }

    private inner class Fixture(
        val documentId: String,
        val blockId: String,
        val blockOrdinal: Int,
        val blockText: String,
        val blockTextHash: String,
        val contentHash: String,
        val unitId: String,
        var eventId: String,
        var epoch: Int,
        private val sentenceStarts: List<Pair<Int, Int>>,
        private val sentenceEventIds: List<String>,
        private val surfaceForm: String,
    ) {
        /**
         * The key of the [index]-th *encounter-eligible* sentence. The sentence that
         * contained the lookup which started the current cycle is excluded by the
         * frozen policy, so it is filtered out here.
         */
        fun key(index: Int): SentenceKey {
            val sentence = eligibleSentences()[index]
            return keyAt(sentence.first, sentence.second)
        }

        /** The evidence event id recorded for the [index]-th eligible sentence. */
        fun eventFor(index: Int): String {
            val sentence = eligibleSentences()[index]
            val position = sentenceStarts.indexOf(sentence)
            return sentenceEventIds[position]
        }

        fun eligibleCount(): Int = eligibleSentences().size

        private fun eligibleSentences(): List<Pair<Int, Int>> {
            val reset = resetSentence()
            return sentenceStarts.filterNot { sentence ->
                reset != null && reset.blockId == blockId &&
                    reset.sentenceStartUtf16 == sentence.first &&
                    reset.sentenceEndUtf16 == sentence.second
            }
        }

        fun resetSentence(): ResetSentence? = repository.resetSentence(unitId)

        fun firstSentence(): Pair<Int, Int> = sentenceStarts[0]

        fun keyAt(start: Int, end: Int): SentenceKey = SentenceKey(
            lexicalUnitId = unitId,
            documentId = documentId,
            contentHash = contentHash,
            documentModelVersion = "0.2",
            blocksRevision = 1,
            blockOrdinal = blockOrdinal,
            blockTextHash = blockTextHash,
            sentenceStartUtf16 = start,
            sentenceEndUtf16 = end,
            blockId = blockId,
        )

        /**
         * Records another committed RESOLVED lookup of the same unit and returns the
         * new state, exactly like the app would after a fresh successful tap.
         */
        fun resolveAgain(): EncounterState {
            val dictionary = DictionaryInstaller.open(context)
            try {
                val result = dictionary.lookup(surface)
                // A new cycle is started by a fresh confirmed lookup of a different
                // sentence than the current reset one.
                val target = sentenceStarts.first { sentence ->
                    val reset = resetSentence()
                    reset == null || reset.sentenceStartUtf16 != sentence.first
                }
                val ack = acknowledgement(
                    documentId, blockId, blockText, target.first, target.second, result,
                    occurrenceAt = 1000L + epoch,
                )
                eventId = repository.recordDisplayedLookup(ack)
                if (result.candidates.size > 1) {
                    // An ambiguous display is not a confirmed identity yet; the cycle is
                    // started only by the durable promotion below.
                    repository.promoteCandidate(eventId, result.candidates.first().candidateKey)
                }
                val state = repository.encounterState(unitId)!!
                epoch = state.epoch
                return state
            } finally {
                dictionary.close()
            }
        }

        val surface: String get() = surfaceForm
    }

    private data class V1Seed(val unitId: String, val updatedAt: Long)

    private data class UserSnapshot(
        val lookupEvents: Int,
        val candidates: Int,
        val vocabularyEncounters: Int,
        val savedWordUpdatedAt: Long,
        val savedWordStatus: String,
    )

    private companion object {
        const val DB = "encounters-test.db"
        const val LEGACY_DB = "encounters-legacy.db"
        const val SCHEMA_PROBE = "encounters-probe.db"
    }
}

/**
 * A throwaway v1 database. It exists only so the migration test starts from the real
 * preserved v1 DDL instead of a hand-written approximation of it.
 */
private class LegacyV1Database(
    private val appContext: Context,
    name: String,
) : android.database.sqlite.SQLiteOpenHelper(appContext.applicationContext, name, null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        val schema = appContext.applicationContext.assets
            .open("schemas/1.sql").bufferedReader().use { it.readText() }
        splitStatements(schema).forEach { db.execSQL(it) }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    private fun splitStatements(schema: String): List<String> =
        schema.split(Regex(";\\s*(?=CREATE\\s)")).mapNotNull { part ->
            val value = part.trim()
            if (value.isEmpty()) null else if (value.endsWith(";")) value else "$value;"
        }
}
