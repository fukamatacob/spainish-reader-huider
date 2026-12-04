package net.awkay.spanishreader.integration

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import net.awkay.spanishreader.integration.core.dictionary.DictionaryInstaller
import net.awkay.spanishreader.integration.core.dictionary.LexicalIdentity
import net.awkay.spanishreader.integration.core.dictionary.LocalLookupResult
import net.awkay.spanishreader.integration.core.learning.EncounterWrite
import net.awkay.spanishreader.integration.core.learning.SentenceKey
import net.awkay.spanishreader.integration.core.model.CanonicalHash
import net.awkay.spanishreader.integration.core.model.SpanishNormalizer
import net.awkay.spanishreader.integration.core.reader.ContextClipper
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ALPHA-DATA-RECOVERY-01: does synthetic user state survive a real force stop?
 *
 * A force stop kills the process, so this cannot be one ordinary test: the check is
 * split into phases, each run as its own `am instrument` process by
 * `artifacts/ALPHA-DATA-RECOVERY-01/run-force-stop-check.sh`:
 *  - [phase1SeedSyntheticUserState] writes the state through the production repositories.
 *  - [phase2HoldTheDatabaseOpenToBeForceStopped] keeps a live process with the database
 *    open so the executor can stop a real, running app rather than an already-exited one.
 *  - [phase3EverythingSurvivedTheForceStop] runs after the stop and asserts.
 *
 * Every phase requires the `forceStopRecoveryPhase` instrumentation argument, and a phase
 * skips unless that argument names it. The class is therefore inert in an ordinary suite
 * run: it neither writes the shared preference file other tests rely on nor blocks for the
 * holder's lifetime.
 *
 * Everything is written to a dedicated database file so no other data is touched.
 */
@RunWith(AndroidJUnit4::class)
class ForceStopRecoveryTest {

    private fun repository(context: Context) =
        UserRepository(context, UserDatabase(context, DB))

    /** Skips unless the executor explicitly selected this phase. */
    private fun requirePhase(phase: String) {
        Assume.assumeTrue(
            "force-stop recovery phase '$phase' is driven by run-force-stop-check.sh",
            InstrumentationRegistry.getArguments().getString(PHASE_ARGUMENT) == phase,
        )
    }

    @Test
    fun phase1SeedSyntheticUserState() {
        requirePhase("seed")
        val context: Context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DB)
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit().clear().commit()

        val repository = repository(context)
        try {
            val imported = TxtImporter.importText(TEXT, title = "Force stop") as ImportResult.Success
            val documentId = repository.importDocument(imported.document, DocumentSourceKind.PASTE, now = 1_000)
            val stored = repository.loadDocument(documentId)!!
            val document = stored.first
            val blocks = stored.second
            check(blocks.size >= 2) { "fixture needs two paragraphs" }
            val firstBlock = blocks[0]
            val secondBlock = blocks[1]

            val dictionary = DictionaryInstaller.open(context)
            val lookup = { word: String -> dictionary.lookup(word) }
            val results = try {
                listOf("comió" to firstBlock, "manzana" to firstBlock, "manzana" to secondBlock)
                    .map { (word, block) -> lookup(word) to block }
            } finally {
                dictionary.close()
            }
            check(results.all { it.first.candidates.isNotEmpty() }) { "fixture words must resolve" }

            // History: every committed, resolved single-tap lookup.
            results.forEachIndexed { index, (result, block) ->
                val surface = result.query
                val start = block.text.indexOf(surface)
                check(start >= 0) { "block must contain $surface" }
                repository.recordDisplayedLookup(
                    acknowledgement(documentId, block.blockId, block.text, start, result, index),
                )
            }

            val firstUnit = LexicalIdentity.unitId(results[0].first.candidates.single())
            val secondUnit = LexicalIdentity.unitId(results[1].first.candidates.single())
            check(firstUnit != secondUnit) { "fixture needs two distinct identities" }

            // Pins and Known.
            repository.setWordPinned(firstUnit, true)
            repository.setWordKnown(secondUnit, true)

            // Reading progress.
            repository.saveProgress(
                documentId = documentId,
                blockId = firstBlock.blockId,
                offsetUtf16 = 4,
                lifetimeOrdinal = 3,
                activitySeq = 7,
                now = 2_000,
            )

            // Encounter state: one durable, evidence-backed encounter.
            //
            // Two product rules shape this: PINNED never accumulates encounters
            // (DecayPolicy), and a confirmed lookup starts a new cycle whose own
            // paragraph is excluded (resetSentence). The encounter therefore belongs to
            // the KNOWN unit and uses its occurrence in the *other* paragraph, which the
            // reset does not exclude.
            val epoch = repository.encounterState(secondUnit)?.epoch ?: 0
            val resetBlocks = repository.resetSentences(secondUnit).map { it.blockId }.toSet()
            val eligible = repository.confirmedOccurrences(documentId)
                .filter { it.lexicalUnitId == secondUnit && it.blockId !in resetBlocks }
            check(eligible.isNotEmpty()) { "fixture needs an occurrence outside the reset paragraph" }
            val occurrence = eligible.first()
            val occurrenceBlock = blocks.first { it.blockId == occurrence.blockId }

            val bounds = SentenceSegmenter.boundsAt(
                occurrenceBlock.text, occurrence.tokenStartUtf16, occurrence.tokenEndUtf16,
            )
            val write = repository.recordEncounter(
                SentenceKey(
                    lexicalUnitId = secondUnit,
                    documentId = documentId,
                    contentHash = document.contentHash,
                    documentModelVersion = document.documentModelVersion,
                    blocksRevision = document.blocksRevision,
                    blockOrdinal = occurrenceBlock.ordinal,
                    blockTextHash = occurrenceBlock.blockTextHash,
                    sentenceStartUtf16 = bounds.startUtf16,
                    sentenceEndUtf16 = bounds.endUtf16,
                    blockId = occurrenceBlock.blockId,
                ),
                occurrence.evidenceLookupEventId,
                epoch,
                recordedAt = 3_000,
            )
            assertTrue("seeding must insert one encounter, got $write", write is EncounterWrite.Inserted)

            // The real display-preference store production reads.
            ReadingPreferencesStore(context).save(
                ReadingPreferences(mode = ReadingMode.READING, intensity = MarkingIntensity.SUBTLE),
            )
            println("RECOVERY_PHASE1 seeded document=$documentId pinned=$firstUnit known=$secondUnit")
            // ReadingPreferencesStore.save() uses SharedPreferences.apply(), which writes
            // asynchronously. A real app keeps its process alive after a settings change;
            // give that queued write the same opportunity before this process ends.
            Thread.sleep(PREFERENCE_FLUSH_MS)
        } finally {
            repository.close()
        }
    }

    /**
     * Opens the production repository and reports, then stays alive briefly. Running this
     * under `am instrument` keeps a real app process with the database open, which is
     * what the executor force-stops. This phase asserts nothing; it exists so the stop is
     * an actual interruption of a live process rather than an orderly shutdown.
     */
    @Test
    fun phase2HoldTheDatabaseOpenToBeForceStopped() {
        requirePhase("hold")
        val context: Context = ApplicationProvider.getApplicationContext()
        val repository = repository(context)
        try {
            val library = repository.listLibrary()
            println("RECOVERY_HOLD pid=${android.os.Process.myPid()} library=${library.size}")
            Thread.sleep(120_000)
        } finally {
            repository.close()
        }
    }

    @Test
    fun phase3EverythingSurvivedTheForceStop() {
        requirePhase("verify")
        val context: Context = ApplicationProvider.getApplicationContext()
        val repository = repository(context)
        try {
            // The document itself.
            val library = repository.listLibrary()
            assertEquals("the document is still in the library", 1, library.size)
            val documentId = library.single().document.id

            // History. Order is newest-first, so compare content rather than sequence.
            val history = repository.history()
            assertEquals("all lookups are still in history", 3, history.size)
            assertEquals(listOf("comió", "manzana", "manzana"), history.map { it.surfaceForm }.sorted())

            // Pins and Known, read back by identity.
            val entries = repository.vocabularyEntries()
            val pinned = entries.single { it.status == SavedWordStatus.PINNED }
            val known = entries.single { it.status == SavedWordStatus.KNOWN }
            assertEquals(SavedWordStatus.PINNED, repository.savedWordStatus(pinned.lexicalUnitId))
            assertEquals(SavedWordStatus.KNOWN, repository.savedWordStatus(known.lexicalUnitId))

            // Reading progress, including the generation counters that drive restore.
            val progress = repository.loadProgress(documentId)
            requireNotNull(progress) { "reading progress did not survive" }
            assertEquals("the reading anchor offset survived", 4, progress.anchorOffsetUtf16)
            assertEquals("the reader lifetime ordinal survived", 3, progress.readerLifetimeOrdinal)
            assertEquals("the activity sequence survived", 7, progress.activitySeq)

            // Encounter state for the known unit, which is the one accumulating encounters.
            val knownState = repository.encounterStates(listOf(known.lexicalUnitId))
                .getValue(known.lexicalUnitId)
            assertEquals("the committed encounter survived", 1, knownState.encounterCount)
            assertTrue("the cycle epoch survived", knownState.epoch >= 0)

            // Reading/Learning display preference.
            val preferences = ReadingPreferencesStore(context).load()
            assertEquals("the reading mode survived", ReadingMode.READING, preferences.mode)
            assertEquals("the marking intensity survived", MarkingIntensity.SUBTLE, preferences.intensity)

            println(
                "RECOVERY_PHASE3 ok history=${history.size} pinned=${pinned.lexicalUnitId} " +
                    "known=${known.lexicalUnitId} encounters=${knownState.encounterCount} " +
                    "progress=${progress.anchorOffsetUtf16} mode=${preferences.mode} " +
                    "intensity=${preferences.intensity}",
            )
        } finally {
            repository.close()
        }
    }

    private fun acknowledgement(
        documentId: String,
        blockId: String,
        blockText: String,
        start: Int,
        result: LocalLookupResult,
        index: Int,
    ): LookupAcknowledgement {
        val surface = result.query
        val end = start + surface.length
        val sentence = SentenceSegmenter.boundsAt(blockText, start, end)
        val clipped = ContextClipper.clip(
            sentence.text, start - sentence.startUtf16, end - sentence.startUtf16,
        )!!
        return LookupAcknowledgement(
            sessionId = "force-stop-$index",
            documentId = documentId,
            blockId = blockId,
            blockTextHash = CanonicalHash.block(blockText),
            tokenStartUtf16 = start,
            tokenEndUtf16 = end,
            surfaceForm = surface,
            normalizedForm = SpanishNormalizer.normalize(surface),
            contextSentence = clipped,
            dictionaryVersion = result.dictionaryVersion,
            displayResolution = LookupResolution.RESOLVED,
            candidates = result.candidates.map { LookupCandidateSnapshot(it, LexicalIdentity.unitId(it)) },
            resultSource = LookupResultSource.LOCAL_DICTIONARY,
            trigger = LookupTrigger.SINGLE_TAP,
            occurredAt = 10L + index,
        )
    }

    private companion object {
        const val DB = "force-stop-recovery.db"
        const val PREFERENCES = "reader-display-preferences"

        /**
         * Two paragraphs. The encounter rule excludes the paragraph that contained the
         * lookup that opened the cycle, so an eligible occurrence must live in a
         * different block: "manzana" appears once in each paragraph.
         */
        const val TEXT = "Ayer comió una manzana.\n\nHoy el perro mira la manzana."

        /** Instrumentation argument that selects exactly one phase. */
        const val PHASE_ARGUMENT = "forceStopRecoveryPhase"

        /** Time for SharedPreferences.apply() to reach disk while the process lives. */
        const val PREFERENCE_FLUSH_MS = 2_000L
    }
}
