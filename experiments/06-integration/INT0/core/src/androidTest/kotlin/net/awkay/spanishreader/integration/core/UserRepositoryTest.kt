package net.awkay.spanishreader.integration.core

import net.awkay.spanishreader.integration.core.learning.LearningIntensity
import net.awkay.spanishreader.integration.core.userdb.HighlightOccurrence
import net.awkay.spanishreader.integration.core.userdb.LearningUnitRef
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import net.awkay.spanishreader.integration.core.language.contract.DictionarySenseRef
import net.awkay.spanishreader.integration.core.language.contract.LexicalEngineInfo
import net.awkay.spanishreader.integration.core.language.contract.LexicalResource
import net.awkay.spanishreader.integration.core.language.contract.SenseReferenceKind
import net.awkay.spanishreader.integration.core.language.contract.DetectedUnitKind
import net.awkay.spanishreader.integration.core.language.contract.LexicalDisposition
import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupRequest
import net.awkay.spanishreader.integration.core.language.contract.LexicalProvenance
import net.awkay.spanishreader.integration.core.language.contract.LexicalRequestKind
import net.awkay.spanishreader.integration.core.language.contract.LexicalRole
import net.awkay.spanishreader.integration.core.language.contract.LexicalSpan
import net.awkay.spanishreader.integration.core.userdb.HistoryCandidateRole
import net.awkay.spanishreader.integration.core.userdb.HistoryDisplay
import net.awkay.spanishreader.integration.core.userdb.HistoryDisplayPart
import net.awkay.spanishreader.integration.core.userdb.HistoryPartSelection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.dictionary.DictionaryInstaller
import net.awkay.spanishreader.integration.core.dictionary.LexicalIdentity
import net.awkay.spanishreader.integration.core.reader.ContextClipper
import net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.ImportAdmission
import net.awkay.spanishreader.integration.core.userdb.LookupAcknowledgement
import net.awkay.spanishreader.integration.core.userdb.LookupCandidateSnapshot
import net.awkay.spanishreader.integration.core.userdb.LookupResolution
import net.awkay.spanishreader.integration.core.userdb.LookupResultSource
import net.awkay.spanishreader.integration.core.userdb.LookupTrigger
import net.awkay.spanishreader.integration.core.userdb.ProgressRestore
import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus
import net.awkay.spanishreader.integration.core.userdb.UserDatabase
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UserRepositoryTest {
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
    fun importedDocumentSurvivesRepositoryReopen() {
        val id = importSample()
        repository.close()
        database = UserDatabase(context, DB)
        repository = UserRepository(context, database)
        val library = repository.listLibrary()
        assertEquals(1, library.size)
        assertEquals(id, library.single().document.id)
        assertEquals("El niño comió una manzana en el mercado.", library.single().document.title)
    }

    @Test
    fun identicalImportOpensExistingDocument() {
        val first = importSample()
        val second = importSample()
        assertEquals(first, second)
        assertEquals(1, repository.listLibrary().size)
    }

    @Test
    fun admissionInsertsOnceThenOffersTheStoredTitleWithoutWriting() {
        val text = "Primer texto guardado."
        val original = (TxtImporter.importText(text, title = "Original") as ImportResult.Success).document
        val incoming = (TxtImporter.importText(text, title = "Incoming") as ImportResult.Success).document
        val committed = repository.admitImport(original, DocumentSourceKind.PASTE, 10) as ImportAdmission.Committed
        val id = committed.documentId
        val before = repository.loadDocument(id)
        val duplicate = repository.admitImport(incoming, DocumentSourceKind.TXT, 20) as ImportAdmission.Duplicate

        assertEquals(id, duplicate.documentId)
        assertEquals("Original", duplicate.title)
        assertEquals(null, duplicate.progressPermille)
        assertEquals(before, repository.loadDocument(id))
        assertEquals(id, repository.confirmImportDuplicate(duplicate, resetPosition = true, now = 30))
        assertEquals(null, repository.loadProgress(id))
        assertEquals(before, repository.loadDocument(id))
        assertEquals(1, repository.listLibrary(includeArchived = true).size)
    }

    @Test
    fun concurrentAdmissionCommitsExactlyOneDocumentForTheHash() {
        val document = (TxtImporter.importText("Contenido concurrente.") as ImportResult.Success).document
        val results = runBlocking {
            (1..6).map {
                async(Dispatchers.IO) { repository.admitImport(document, DocumentSourceKind.PASTE) }
            }.awaitAll()
        }
        val id = results.filterIsInstance<ImportAdmission.Committed>().single().documentId
        val duplicates = results.filterIsInstance<ImportAdmission.Duplicate>()
        assertEquals(5, duplicates.size)
        assertTrue(duplicates.all { it.documentId == id })
        assertEquals(id, repository.listLibrary(includeArchived = true).single().document.id)
    }

    @Test
    fun staleArchiveAndDeletedTargetsCannotBeConfirmedOrReassigned() {
        val doc = (TxtImporter.importText("Texto que cambia de estado.") as ImportResult.Success).document
        val id = (repository.admitImport(doc, DocumentSourceKind.PASTE) as ImportAdmission.Committed).documentId
        val active = repository.admitImport(doc, DocumentSourceKind.PASTE) as ImportAdmission.Duplicate
        assertEquals(UserRepository.ArchiveResult.Changed, repository.setDocumentArchived(id, true, 10))
        assertThrows(UserRepository.ImportDuplicateChanged::class.java) {
            repository.confirmImportDuplicate(active, resetPosition = true)
        }
        assertEquals(10L, repository.listLibrary(includeArchived = true).single().document.archivedAt)
        val archived = repository.admitImport(doc, DocumentSourceKind.PASTE) as ImportAdmission.Duplicate
        repository.databaseForTests().execSQL("UPDATE documents SET blocks_revision=blocks_revision+1")
        assertThrows(UserRepository.ImportDuplicateChanged::class.java) {
            repository.confirmImportDuplicate(archived, resetPosition = false)
        }
        val revised = repository.admitImport(doc, DocumentSourceKind.PASTE) as ImportAdmission.Duplicate
        assertEquals(UserRepository.DeleteResult.Deleted, repository.deleteDocument(id, 20))
        assertThrows(UserRepository.ImportDuplicateChanged::class.java) {
            repository.confirmImportDuplicate(revised, resetPosition = false)
        }
        val conflict = assertThrows(UserRepository.DeletedDocumentConflict::class.java) {
            repository.importDocument(doc, DocumentSourceKind.PASTE)
        }
        assertEquals(id, conflict.documentId)
        assertThrows(UserRepository.DeletedSourceIncompatible::class.java) {
            repository.admitImport(doc, DocumentSourceKind.PASTE)
        }
        assertTrue(repository.listLibrary(includeArchived = true).isEmpty())
    }

    @Test
    fun competingLiveMatchWinsAndTheDeletedDecisionCannotReassign() {
        val document = (TxtImporter.importText("Hay un único origen.") as ImportResult.Success).document
        val id = (repository.admitImport(document, DocumentSourceKind.PASTE) as ImportAdmission.Committed).documentId
        val hash = repository.loadDocument(id)!!.first.contentHash
        repository.deleteDocument(id, 20)
        val deleted = repository.admitImport(document, DocumentSourceKind.PASTE) as ImportAdmission.Duplicate

        val other = (TxtImporter.importText("Texto distinto.") as ImportResult.Success).document
        val live = (repository.admitImport(other, DocumentSourceKind.PASTE) as ImportAdmission.Committed).documentId
        assertTrue(live != id)
        val db = repository.databaseForTests()
        db.execSQL("UPDATE documents SET content_hash = ? WHERE id = ?", arrayOf(hash, live))
        val match = repository.admitImport(document, DocumentSourceKind.PASTE) as ImportAdmission.Duplicate
        assertEquals(live, match.documentId)
        assertEquals(null, match.deletedAt)
        assertThrows(UserRepository.ImportDuplicateChanged::class.java) {
            repository.confirmImportDuplicate(deleted, resetPosition = false, restorationDocument = document)
        }
        assertEquals(null, repository.loadDocument(id))
        assertEquals(live, repository.listLibrary().single().document.id)
    }

    @Test
    fun ambiguousTombstonesAndUnscrubbedLegacyRowsAreRefused() {
        val document = (TxtImporter.importText("Un original para varias lápidas.") as ImportResult.Success).document
        val id = (repository.admitImport(document, DocumentSourceKind.PASTE) as ImportAdmission.Committed).documentId
        val hash = repository.loadDocument(id)!!.first.contentHash
        repository.deleteDocument(id, 20)
        val deleted = repository.admitImport(document, DocumentSourceKind.PASTE) as ImportAdmission.Duplicate
        val other = importText("Otro original.", "another.txt")
        repository.deleteDocument(other, 21)
        val db = repository.databaseForTests()
        db.execSQL("UPDATE documents SET content_hash = ? WHERE id = ?", arrayOf(hash, other))
        assertThrows(UserRepository.DeletedSourceIncompatible::class.java) {
            repository.admitImport(document, DocumentSourceKind.TXT)
        }
        assertThrows(UserRepository.DeletedSourceIncompatible::class.java) {
            repository.confirmImportDuplicate(deleted, resetPosition = false, restorationDocument = document)
        }

        db.execSQL("UPDATE documents SET content_hash = 'different' WHERE id = ?", arrayOf(other))
        db.execSQL("UPDATE documents SET source_text = 'legacy payload' WHERE id = ?", arrayOf(id))
        assertThrows(UserRepository.DeletedSourceIncompatible::class.java) {
            repository.confirmImportDuplicate(deleted, resetPosition = false, restorationDocument = document)
        }
        db.execSQL("UPDATE documents SET deleted_at = 31 WHERE id = ?", arrayOf(id))
        assertThrows(UserRepository.ImportDuplicateChanged::class.java) {
            repository.confirmImportDuplicate(deleted, resetPosition = false, restorationDocument = document)
        }
        assertTrue(repository.listLibrary(includeArchived = true).isEmpty())
    }

    @Test
    fun malformedUtf16CannotSupplyAnExactDeletedSource() {
        val original = (TxtImporter.importText("Un signo ? aquí.") as ImportResult.Success).document
        val id = (repository.admitImport(original, DocumentSourceKind.PASTE) as ImportAdmission.Committed).documentId
        repository.deleteDocument(id, 20)
        val match = repository.admitImport(original, DocumentSourceKind.PASTE) as ImportAdmission.Duplicate
        val malformed = (TxtImporter.importText("Un signo \ud800 aquí.") as ImportResult.Success).document
        assertThrows(UserRepository.DeletedSourceIncompatible::class.java) {
            repository.confirmImportDuplicate(match, resetPosition = false, restorationDocument = malformed)
        }
        assertEquals(null, repository.loadDocument(id))
        assertEquals(id, repository.confirmImportDuplicate(match, resetPosition = false, restorationDocument = original))
    }

    @Test
    fun largeDeletedSourceRestoresInPlaceAcrossMetadataPagesAndCursorWindows() {
        val text = (0 until 505).joinToString("\n\n") { ordinal -> "$ordinal " + "ñ".repeat(2200) }
        assertTrue(text.toByteArray().size > 2 * 1024 * 1024)
        val document = (TxtImporter.importText(text) as ImportResult.Success).document
        val id = (repository.admitImport(document, DocumentSourceKind.TXT) as ImportAdmission.Committed).documentId
        val before = repository.loadDocument(id)!!
        repository.deleteDocument(id, 20)
        val match = repository.admitImport(document, DocumentSourceKind.PASTE) as ImportAdmission.Duplicate
        assertEquals(id, repository.confirmImportDuplicate(match, resetPosition = false, restorationDocument = document))
        assertEquals(before, repository.loadDocument(id))
        assertEquals(id, repository.listLibrary().single().document.id)
    }

    @Test
    fun archivedDuplicateIsRefusedOnInitialLookupAndOnUniqueIndexRecovery() {
        val existing = importSample()
        assertEquals(UserRepository.ArchiveResult.Changed, repository.setDocumentArchived(existing, true, 50))
        val first = assertThrows(UserRepository.ArchivedDocumentConflict::class.java) { importSample() }
        assertEquals(existing, first.documentId)
        assertTrue(repository.listLibrary().isEmpty())

        // Simulate a winner becoming visible only at the failed insert boundary.
        // RAISE(FAIL) leaves the trigger's changes visible to the recovery lookup,
        // and the enclosing failed import rolls them back.
        val db = repository.databaseForTests()
        db.execSQL(
            """CREATE TEMP TRIGGER simulate_archive_unique_race BEFORE INSERT ON documents
               BEGIN
                 UPDATE documents SET content_hash = NEW.content_hash WHERE id = '$existing';
                 SELECT RAISE(FAIL, 'simulated unique constraint');
               END""",
        )
        val distinctText = "Otro texto para el límite de unicidad."
        val second = assertThrows(UserRepository.ArchivedDocumentConflict::class.java) {
            importText(distinctText, "distinct.txt")
        }
        assertEquals(existing, second.documentId)
        assertEquals(existing, repository.listLibrary(includeArchived = true).single().document.id)
        db.execSQL("DROP TRIGGER simulate_archive_unique_race")
        assertEquals(50L, repository.listLibrary(includeArchived = true).single().document.archivedAt)
        assertEquals(UserRepository.ArchiveResult.Changed, repository.setDocumentArchived(existing, false))
        assertEquals(existing, importSample())
        assertEquals(1, repository.listLibrary().size)
    }

    @Test
    fun progressRestoresAndNewLifetimeCanSaveAfterRelaunch() {
        val id = importSample()
        val document = repository.loadDocument(id)!!
        val block = document.second.first()
        repository.saveProgress(id, block.blockId, 3, 1, 1)
        val restored = repository.restoreProgress(id) as ProgressRestore.Valid
        assertEquals(3, restored.progress.anchorOffsetUtf16)
        val nextLifetime = repository.beginReaderLifetime(id)
        assertTrue(nextLifetime > restored.progress.readerLifetimeOrdinal)
        repository.saveProgress(id, block.blockId, 5, nextLifetime, 1)
        assertEquals(5, repository.loadProgress(id)!!.anchorOffsetUtf16)
    }

    @Test
    fun successfulLocalLookupIsRecordedOncePerSession() {
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("comió")
        assertEquals(1, result.candidates.size)
        val block = repository.loadDocument(id)!!.second.first()
        val tokenStart = block.text.indexOf("comió")
        val ack = acknowledgement(
            id, block.blockId, block.text, tokenStart, tokenStart + 5,
            "comió", "comió", result,
        )
        val eventId = repository.recordDisplayedLookup(ack)
        assertEquals(eventId, repository.recordDisplayedLookup(ack))
        assertEquals(1, repository.history().size)
        assertEquals("comió", repository.history().single().surfaceForm)
        assertEquals(LookupResolution.RESOLVED, repository.history().single().resolution)
        assertEquals(1, count("SELECT COUNT(*) FROM saved_words WHERE status='AUTO_TRACKED'"))
        assertEquals(1, repository.highlights(id).size)
        assertEquals(tokenStart, repository.highlights(id).single().tokenStartUtf16)
        dictionary.close()
    }

    @Test
    fun pinAndKnownTransitionsFollowTheSpecTableAndAreIdempotent() {
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("comió")
        assertEquals(1, result.candidates.size)
        val block = repository.loadDocument(id)!!.second.first()
        val start = block.text.indexOf("comió")
        repository.recordDisplayedLookup(
            acknowledgement(id, block.blockId, block.text, start, start + 5, "comió", "comió", result),
        )
        val unitId = LexicalIdentity.unitId(result.candidates.single())
        assertEquals(SavedWordStatus.AUTO_TRACKED, repository.savedWordStatus(unitId))

        // AUTO_TRACKED -> PINNED, and the same target again is idempotent.
        assertEquals(SavedWordStatus.PINNED, repository.setWordPinned(unitId, true))
        assertEquals(SavedWordStatus.PINNED, repository.setWordPinned(unitId, true))
        // PINNED -> AUTO_TRACKED.
        assertEquals(SavedWordStatus.AUTO_TRACKED, repository.setWordPinned(unitId, false))
        // AUTO_TRACKED -> KNOWN, idempotent.
        assertEquals(SavedWordStatus.KNOWN, repository.setWordKnown(unitId, true))
        assertEquals(SavedWordStatus.KNOWN, repository.setWordKnown(unitId, true))
        // KNOWN -> AUTO_TRACKED.
        assertEquals(SavedWordStatus.AUTO_TRACKED, repository.setWordKnown(unitId, false))
        assertEquals(SavedWordStatus.AUTO_TRACKED, repository.setWordKnown(unitId, false))

        // The approved table: KNOWN + Pin stores PINNED. An explicit pin wins over a
        // learned mark, so the shown pin is the stored pin.
        repository.setWordKnown(unitId, true)
        assertEquals(SavedWordStatus.PINNED, repository.setWordPinned(unitId, true))
        assertEquals(SavedWordStatus.PINNED, repository.savedWordStatus(unitId))
        // Unpinning returns to the automatic status, not to the dropped KNOWN mark.
        assertEquals(SavedWordStatus.AUTO_TRACKED, repository.setWordPinned(unitId, false))
        // Marking learned from pinned drops the pin.
        repository.setWordPinned(unitId, true)
        assertEquals(SavedWordStatus.KNOWN, repository.setWordKnown(unitId, true))
        assertEquals(SavedWordStatus.KNOWN, repository.savedWordStatus(unitId))
        dictionary.close()
    }

    @Test
    fun repeatingTheSameStatusTargetDoesNotMoveUpdatedAt() {
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("comió")
        val block = repository.loadDocument(id)!!.second.first()
        val start = block.text.indexOf("comió")
        repository.recordDisplayedLookup(
            acknowledgement(id, block.blockId, block.text, start, start + 5, "comió", "comió", result),
        )
        val unitId = LexicalIdentity.unitId(result.candidates.single())

        // The manual-change moment is the timestamp the highlight rule relies on, so
        // a no-op tap must not look like a later change.
        repository.setWordPinned(unitId, true, now = 5_000)
        assertEquals(5_000, updatedAt(unitId))
        repository.setWordPinned(unitId, true, now = 9_000)
        assertEquals("an idempotent pin must not move updated_at", 5_000, updatedAt(unitId))

        repository.setWordKnown(unitId, true, now = 7_000)
        assertEquals(7_000, updatedAt(unitId))
        repository.setWordKnown(unitId, true, now = 11_000)
        assertEquals("an idempotent known mark must not move updated_at", 7_000, updatedAt(unitId))

        // A real transition still records its own moment.
        repository.setWordKnown(unitId, false, now = 13_000)
        assertEquals(13_000, updatedAt(unitId))
        dictionary.close()
    }

    @Test
    fun statusWriteKeepsRowHistoryContextsProgressAndSurvivesReopen() {
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("comió")
        val block = repository.loadDocument(id)!!.second.first()
        val start = block.text.indexOf("comió")
        repository.recordDisplayedLookup(
            acknowledgement(id, block.blockId, block.text, start, start + 5, "comió", "comió", result),
        )
        val unitId = LexicalIdentity.unitId(result.candidates.single())
        val eventsBefore = count("SELECT COUNT(*) FROM lookup_events")
        val contextsBefore = repository.vocabularyDetail(unitId)!!.totalContextCount
        val progressBefore = count("SELECT COUNT(*) FROM reading_progress")
        val createdBefore = database.readableDatabase.rawQuery(
            "SELECT created_at FROM saved_words WHERE lexical_unit_id = ?", arrayOf(unitId),
        ).use { it.moveToFirst(); it.getLong(0) }

        repository.setWordPinned(unitId, true)
        repository.setWordKnown(unitId, true)

        // No history is created and the saved row itself is not replaced.
        assertEquals(eventsBefore, count("SELECT COUNT(*) FROM lookup_events"))
        assertEquals(1, count("SELECT COUNT(*) FROM saved_words WHERE lexical_unit_id = '$unitId'"))
        assertEquals(createdBefore, database.readableDatabase.rawQuery(
            "SELECT created_at FROM saved_words WHERE lexical_unit_id = ?", arrayOf(unitId),
        ).use { it.moveToFirst(); it.getLong(0) })
        assertEquals(contextsBefore, repository.vocabularyDetail(unitId)!!.totalContextCount)
        assertEquals(progressBefore, count("SELECT COUNT(*) FROM reading_progress"))

        repository.close()
        database = UserDatabase(context, DB)
        repository = UserRepository(context, database)
        assertEquals(SavedWordStatus.KNOWN, repository.savedWordStatus(unitId))
        assertEquals(1, repository.vocabularyDetail(unitId)!!.totalContextCount)
        dictionary.close()
    }

    @Test
    fun statusWriteRejectsUnknownUnitId() {
        assertThrows(IllegalArgumentException::class.java) {
            repository.setWordPinned("lu-unknown-not-saved", true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            repository.setWordKnown("lu-unknown-not-saved", true)
        }
        assertEquals(null, repository.savedWordStatus("lu-unknown-not-saved"))
        assertEquals(0, count("SELECT COUNT(*) FROM saved_words"))
    }

    @Test
    fun knownMarkAffectsOnlyTheConfirmedUnitNotTheSharedSurface() {
        // "vino" is ambiguous between wine and to come; promote one candidate so one
        // unit is confirmed while the other value never becomes saved.
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("vino")
        assertEquals(2, result.candidates.size)
        val block = repository.loadDocument(id)!!.second.first()
        val start = block.text.indexOf("vino")
        val eventId = repository.recordDisplayedLookup(
            acknowledgement(id, block.blockId, block.text, start, start + 4, "vino", "vino", result),
        )
        val chosen = result.candidates.first()
        repository.promoteCandidate(eventId, chosen.candidateKey)
        val unitId = LexicalIdentity.unitId(chosen)
        val otherId = LexicalIdentity.unitId(result.candidates[1])
        assertTrue(unitId != otherId)

        assertEquals(1, repository.highlights(id).size)
        repository.setWordKnown(unitId, true)
        // The confirmed occurrence of the learned unit loses its marking.
        assertEquals(0, repository.highlights(id).size)
        // The other value was never saved and never gained a status.
        assertEquals(null, repository.savedWordStatus(otherId))
        // Unmarking restores the automatic marking.
        repository.setWordKnown(unitId, false)
        assertEquals(1, repository.highlights(id).size)
        dictionary.close()
    }

    @Test
    fun knownMarkSurvivesANewLookupAndTheNewLookupRestoresItsOwnMarking() {
        // The same exact unit is met twice in one document. KNOWN suppresses the
        // occurrence confirmed before the mark; a later confirmed translation of the
        // same unit is new evidence and gets its own marking back.
        val id = importText("Hoy comió pan. Ayer comió carne.", "twice.txt")
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("comió")
        val block = repository.loadDocument(id)!!.second.single()
        val first = block.text.indexOf("comió")
        val second = block.text.lastIndexOf("comió")
        assertTrue("the sample must contain two occurrences", first >= 0 && second > first)
        repository.recordDisplayedLookup(
            acknowledgement(
                id, block.blockId, block.text, first, first + 5, "comió", "comió", result,
                sessionId = "session-first", occurredAt = 2_000,
            ),
        )
        val unitId = LexicalIdentity.unitId(result.candidates.single())
        repository.setWordKnown(unitId, true, now = 3_000)
        assertEquals("the earlier occurrence is suppressed", 0, repository.highlights(id).size)

        // A later committed lookup of the same unit is a new confirmed occurrence:
        // the explicit KNOWN status is not cleared, and the fresh occurrence is
        // marked again because it was confirmed after the manual change.
        repository.recordDisplayedLookup(
            acknowledgement(
                id, block.blockId, block.text, second, second + 5, "comió", "comió", result,
                sessionId = "session-second", occurredAt = 4_000,
            ),
        )
        assertEquals(SavedWordStatus.KNOWN, repository.savedWordStatus(unitId))
        val restored = repository.highlights(id).single()
        assertEquals(second, restored.tokenStartUtf16)
        assertEquals(second + 5, restored.tokenEndUtf16)
        dictionary.close()
    }

    @Test
    fun equalTimestampIsNotProofOfALaterConfirmation() {
        // The lookup and the manual mark share one moment. Only a strictly later
        // confirmation may restore the marking, so equality must keep it suppressed.
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("comió")
        val block = repository.loadDocument(id)!!.second.first()
        val start = block.text.indexOf("comió")
        repository.recordDisplayedLookup(
            acknowledgement(
                id, block.blockId, block.text, start, start + 5, "comió", "comió", result,
                sessionId = "session-equal", occurredAt = 3_000,
            ),
        )
        val unitId = LexicalIdentity.unitId(result.candidates.single())
        repository.setWordKnown(unitId, true, now = 3_000)
        assertEquals(0, repository.highlights(id).size)

        // Exactly one tick later the same confirmation counts as new evidence.
        val later = importText("El niño comió una manzana.", "later.txt")
        val laterBlock = repository.loadDocument(later)!!.second.single()
        val laterStart = laterBlock.text.indexOf("comió")
        repository.recordDisplayedLookup(
            acknowledgement(
                later, laterBlock.blockId, laterBlock.text, laterStart, laterStart + 5,
                "comió", "comió", result, sessionId = "session-later", occurredAt = 3_001,
            ),
        )
        assertEquals(1, repository.highlights(later).size)
        assertEquals(SavedWordStatus.KNOWN, repository.savedWordStatus(unitId))
        dictionary.close()
    }

    @Test
    fun promotionConfirmedAfterTheMarkRestoresThatOccurrence() {
        // A promoted occurrence is confirmed at selected_at, not at occurred_at, so
        // the manual mark has to be compared with the promotion moment.
        val id = importText("El vino estaba frío. Ayer vino tarde.", "vino-twice.txt")
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("vino")
        assertEquals(2, result.candidates.size)
        val block = repository.loadDocument(id)!!.second.single()
        val first = block.text.indexOf("vino")
        val second = block.text.lastIndexOf("vino")
        val wine = result.candidates.first()
        val wineId = LexicalIdentity.unitId(wine)

        val firstEvent = repository.recordDisplayedLookup(
            acknowledgement(
                id, block.blockId, block.text, first, first + 4, "vino", "vino", result,
                sessionId = "session-vino-first", occurredAt = 2_000,
            ),
        )
        repository.promoteCandidate(firstEvent, wine.candidateKey, now = 2_000)
        repository.setWordKnown(wineId, true, now = 3_000)
        assertEquals(0, repository.highlights(id).size)

        // The later occurrence is promoted only after the mark: it is confirmed
        // again and its marking returns while KNOWN stays.
        val secondEvent = repository.recordDisplayedLookup(
            acknowledgement(
                id, block.blockId, block.text, second, second + 4, "vino", "vino", result,
                sessionId = "session-vino-second", occurredAt = 4_000,
            ),
        )
        repository.promoteCandidate(secondEvent, wine.candidateKey, now = 5_000)
        assertEquals(SavedWordStatus.KNOWN, repository.savedWordStatus(wineId))
        val restored = repository.highlights(id).single()
        assertEquals(second, restored.tokenStartUtf16)
        dictionary.close()
    }

    @Test
    fun knownMarkDoesNotSpreadToAnotherSenseOrToAnUnconfirmedOccurrence() {
        // Three occurrences of the same surface: one confirmed as the wine sense,
        // one confirmed as the venir sense, one left ambiguous. A KNOWN mark on the
        // wine unit must affect only the wine occurrence confirmed before the mark.
        val id = importText("El vino estaba frío. Ayer vino tarde. Vino aquí.", "vino-senses.txt")
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("vino")
        assertEquals(2, result.candidates.size)
        val block = repository.loadDocument(id)!!.second.single()
        val matches = Regex("\\bvino\\b", RegexOption.IGNORE_CASE).findAll(block.text).toList()
        assertEquals(3, matches.size)
        val occurrences = matches.map { it.range.first }
        val wine = result.candidates.first()
        val venir = result.candidates[1]
        val wineId = LexicalIdentity.unitId(wine)
        val venirId = LexicalIdentity.unitId(venir)

        // The wine occurrence is a direct resolved commit made before the mark, so it
        // is the one the mark suppresses.
        repository.recordDisplayedLookup(
            acknowledgement(
                id, block.blockId, block.text, occurrences[0], occurrences[0] + 4,
                matches[0].value, "vino", result,
                sessionId = "session-wine", occurredAt = 2_000,
                resolution = LookupResolution.RESOLVED,
                only = wine,
            ),
        )
        // The venir occurrence is a direct resolved commit of the other sense.
        repository.recordDisplayedLookup(
            acknowledgement(
                id, block.blockId, block.text, occurrences[1], occurrences[1] + 4,
                matches[1].value, "vino", result,
                sessionId = "session-venir", occurredAt = 2_000,
                resolution = LookupResolution.RESOLVED,
                only = venir,
            ),
        )
        // The third occurrence stays ambiguous and is never attributed to a unit.
        repository.recordDisplayedLookup(
            acknowledgement(
                id, block.blockId, block.text, occurrences[2], occurrences[2] + 4,
                matches[2].value, "vino", result,
                sessionId = "session-ambiguous", occurredAt = 2_000,
            ),
        )
        assertEquals(SavedWordStatus.AUTO_TRACKED, repository.savedWordStatus(wineId))
        assertEquals(SavedWordStatus.AUTO_TRACKED, repository.savedWordStatus(venirId))
        assertEquals(3, repository.highlights(id).size)

        repository.setWordKnown(wineId, true, now = 3_000)

        // Only the wine occurrence disappears: the other sense and the ambiguous
        // occurrence were never confirmed for that unit.
        val remaining = repository.highlights(id).map { it.tokenStartUtf16 }.toSet()
        assertEquals(setOf(occurrences[1], occurrences[2]), remaining)
        assertEquals(SavedWordStatus.AUTO_TRACKED, repository.savedWordStatus(venirId))
        dictionary.close()
    }

    @Test
    fun ambiguousLookupCanBePromotedWithoutReplacingDisplaySnapshot() {
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("vino")
        assertEquals(2, result.candidates.size)
        val block = repository.loadDocument(id)!!.second.first()
        val tokenStart = block.text.indexOf("vino")
        val ack = acknowledgement(
            id, block.blockId, block.text, tokenStart, tokenStart + 4,
            "vino", "vino", result,
        )
        val eventId = repository.recordDisplayedLookup(ack)
        assertEquals(LookupResolution.AMBIGUOUS, repository.history().single().resolution)
        assertEquals(1, repository.highlights(id).size)
        assertEquals(0, count("SELECT COUNT(*) FROM saved_words"))
        repository.promoteCandidate(eventId, result.candidates.first().candidateKey)
        assertEquals(LookupResolution.RESOLVED, repository.history().single().resolution)
        assertEquals(1, count("SELECT COUNT(*) FROM saved_words"))
        assertEquals(1, repository.highlights(id).size)
        dictionary.close()
    }

    @Test
    fun ambiguousCommittedLookupCreatesHighlightWithoutSavedWord() {
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("vino")
        assertEquals(2, result.candidates.size)
        val block = repository.loadDocument(id)!!.second.first()
        val start = block.text.indexOf("vino")
        val ack = acknowledgement(
            id, block.blockId, block.text, start, start + 4,
            "vino", "vino", result,
        )
        repository.recordDisplayedLookup(ack)
        assertEquals(LookupResolution.AMBIGUOUS, repository.history().single().resolution)
        val highlight = repository.highlights(id).single()
        assertEquals(block.blockId, highlight.blockId)
        assertEquals(start, highlight.tokenStartUtf16)
        assertEquals(start + 4, highlight.tokenEndUtf16)
        assertEquals(0, count("SELECT COUNT(*) FROM saved_words"))
        dictionary.close()
    }

    @Test
    fun repeatedLookupOfSameOccurrenceHasOneHighlight() {
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("vino")
        val block = repository.loadDocument(id)!!.second.first()
        val start = block.text.indexOf("vino")
        val ack = acknowledgement(
            id, block.blockId, block.text, start, start + 4,
            "vino", "vino", result,
        )
        repository.recordDisplayedLookup(ack)
        repository.recordDisplayedLookup(ack.copy(sessionId = "session-repeat", occurredAt = 3000))
        assertEquals(2, repository.history().size)
        assertEquals(1, repository.highlights(id).size)
        dictionary.close()
    }

    @Test
    fun highlightIsScopedToDocumentAndOccurrence() {
        val text = "vino ayer. vino hoy."
        val document = (TxtImporter.importText(text, "repeat.txt") as ImportResult.Success).document
        val id = repository.importDocument(document, DocumentSourceKind.PASTE, now = 1000)
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("vino")
        val block = repository.loadDocument(id)!!.second.single()
        val first = block.text.indexOf("vino")
        val ack = acknowledgement(
            id, block.blockId, block.text, first, first + 4,
            "vino", "vino", result,
        )
        repository.recordDisplayedLookup(ack)
        val highlight = repository.highlights(id).single()
        assertEquals(first, highlight.tokenStartUtf16)
        assertEquals(first + 4, highlight.tokenEndUtf16)
        assertEquals(1, repository.highlights(id).size)

        val otherId = repository.importDocument(
            (TxtImporter.importText("El vino llegó.", "other.txt") as ImportResult.Success).document,
            DocumentSourceKind.PASTE,
            now = 2000,
        )
        assertEquals(0, repository.highlights(otherId).size)
        dictionary.close()
    }

    @Test
    fun ambiguousHighlightSurvivesRepositoryReopen() {
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("vino")
        val block = repository.loadDocument(id)!!.second.first()
        val start = block.text.indexOf("vino")
        val ack = acknowledgement(
            id, block.blockId, block.text, start, start + 4,
            "vino", "vino", result,
        )
        repository.recordDisplayedLookup(ack)
        repository.close()
        database = UserDatabase(context, DB)
        repository = UserRepository(context, database)
        val restored = repository.highlights(id).single()
        assertEquals(start, restored.tokenStartUtf16)
        assertEquals(LookupResolution.AMBIGUOUS, repository.history().single().resolution)
        dictionary.close()
    }

    @Test
    fun missingDictionaryWordCreatesNoHistory() {
        val dictionary = DictionaryInstaller.open(context)
        assertEquals(0, dictionary.lookup("guagua").candidates.size)
        assertEquals(0, repository.history().size)
        dictionary.close()
    }

    @Test
    fun concurrentRetriesOfOneSessionWriteOneCommittedRow() {
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("comió")
        val block = repository.loadDocument(id)!!.second.first()
        val start = block.text.indexOf("comió")
        val ack = acknowledgement(
            id, block.blockId, block.text, start, start + 5,
            "comió", "comió", result,
        )
        runBlocking {
            coroutineScope {
                (1..4).map {
                    async(Dispatchers.IO) { repository.recordDisplayedLookup(ack) }
                }.awaitAll()
            }
        }
        assertEquals(1, repository.history().size)
        assertEquals(1, count("SELECT COUNT(*) FROM lookup_events"))
        dictionary.close()
    }

    @Test
    fun retryWithChangedTimestampIsRejectedEvenWhenDisplayHashMatches() {
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("comió")
        val block = repository.loadDocument(id)!!.second.first()
        val start = block.text.indexOf("comió")
        val ack = acknowledgement(
            id, block.blockId, block.text, start, start + 5,
            "comió", "comió", result,
        )
        repository.recordDisplayedLookup(ack)
        assertThrows(IllegalArgumentException::class.java) {
            repository.recordDisplayedLookup(ack.copy(occurredAt = ack.occurredAt + 1))
        }
        assertEquals(1, repository.history().size)
        dictionary.close()
    }

    @Test
    fun repeatedPromotionIsIdempotentButDifferentCandidateIsRejected() {
        val id = importSample()
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("vino")
        val block = repository.loadDocument(id)!!.second.first()
        val start = block.text.indexOf("vino")
        val ack = acknowledgement(
            id, block.blockId, block.text, start, start + 4,
            "vino", "vino", result,
        )
        val eventId = repository.recordDisplayedLookup(ack)
        val first = result.candidates.first()
        repository.promoteCandidate(eventId, first.candidateKey)
        repository.promoteCandidate(eventId, first.candidateKey)
        assertThrows(IllegalArgumentException::class.java) {
            repository.promoteCandidate(eventId, result.candidates[1].candidateKey)
        }
        assertEquals(LookupResolution.RESOLVED, repository.history().single().resolution)
        dictionary.close()
    }

    @Test
    fun lifetimesAreDistinctBeforeAnyProgressIsSaved() {
        val id = importSample()
        val first = repository.beginReaderLifetime(id)
        val second = repository.beginReaderLifetime(id)
        assertTrue(second > first)
    }

    @Test
    fun largestAcceptedTxtCanBeListedAndReopened() {
        val text = "á".repeat(1_200_000)
        val document = (TxtImporter.importText(text, "large.txt") as ImportResult.Success).document
        assertEquals(1, document.chapters.first().blocks.size)
        val id = repository.importDocument(document, DocumentSourceKind.PASTE, now = 1000)

        val library = repository.listLibrary()
        assertEquals(1, library.size)
        assertEquals(id, library.single().document.id)
        assertEquals(null, library.single().document.sourceText)

        val loaded = repository.loadDocument(id)!!
        assertEquals(text, loaded.first.sourceText)
        assertEquals(text, loaded.second.single().text)
        repository.saveProgress(id, loaded.second.single().blockId, 600_000, 1, 1)
        val restored = repository.restoreProgress(id) as ProgressRestore.Valid
        assertEquals(600_000, restored.progress.anchorOffsetUtf16)
    }

    @Test
    fun trueCharacterCapCanBeListedReopenedAndSaved() {
        val text = "á".repeat(2_000_000)
        val document = (TxtImporter.importText(text, "cap.txt") as ImportResult.Success).document
        val id = repository.importDocument(document, DocumentSourceKind.PASTE, now = 1000)
        assertEquals(1, repository.listLibrary().size)
        val loaded = repository.loadDocument(id)!!
        assertEquals(2_000_000, loaded.second.single().text.length)
        repository.saveProgress(id, loaded.second.single().blockId, 1_000_000, 1, 1)
        val restored = repository.restoreProgress(id) as ProgressRestore.Valid
        assertEquals(1_000_000, restored.progress.anchorOffsetUtf16)
    }

    @Test
    fun nearByteCapTxtCanBeReopenedAndSaved() {
        val text = "€".repeat(1_666_666)
        val bytes = text.toByteArray(Charsets.UTF_8)
        assertEquals(4_999_998, bytes.size)
        val document = (TxtImporter.importBytes(bytes, "bytes.txt") as ImportResult.Success).document
        val id = repository.importDocument(document, DocumentSourceKind.TXT, now = 1000)
        assertEquals(1, repository.listLibrary().size)
        val loaded = repository.loadDocument(id)!!
        assertEquals(text, loaded.second.single().text)
        repository.saveProgress(id, loaded.second.single().blockId, 800_000, 1, 1)
        val restored = repository.restoreProgress(id) as ProgressRestore.Valid
        assertEquals(800_000, restored.progress.anchorOffsetUtf16)
    }

    @Test
    fun supplementaryCharacterBeforeTokenUsesUtf16Bounds() {
        val text = "😀 vino"
        val document = (TxtImporter.importText(text, "emoji.txt") as ImportResult.Success).document
        val id = repository.importDocument(document, DocumentSourceKind.PASTE, now = 1000)
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("vino")
        val block = repository.loadDocument(id)!!.second.single()
        val start = block.text.indexOf("vino")
        assertEquals(3, start)
        val ack = acknowledgement(
            id, block.blockId, block.text, start, start + 4,
            "vino", "vino", result,
        )
        repository.recordDisplayedLookup(ack)
        assertEquals(1, repository.history().size)
        dictionary.close()
    }

    @Test
    fun contextFromAnotherOccurrenceIsRejected() {
        val text = "vino ayer. vino hoy."
        val document = (TxtImporter.importText(text, "repeat-word.txt") as ImportResult.Success).document
        val id = repository.importDocument(document, DocumentSourceKind.PASTE, now = 1000)
        val dictionary = DictionaryInstaller.open(context)
        val result = dictionary.lookup("vino")
        val block = repository.loadDocument(id)!!.second.single()
        val first = block.text.indexOf("vino")
        val ack = acknowledgement(
            id, block.blockId, block.text, first, first + 4,
            "vino", "vino", result,
        )
        assertThrows(IllegalArgumentException::class.java) {
            repository.recordDisplayedLookup(ack.copy(contextSentence = "vino hoy."))
        }
        assertEquals(0, repository.history().size)
        dictionary.close()
    }

    @Test
    fun preFixNulBlockIsRejectedWithoutLosingTheRow() {
        val id = importSample()
        val block = repository.loadDocument(id)!!.second.first()
        // Android's bindString truncates at NUL, so seed the pre-fix row with a
        // hex literal to model a database written by another SQLite client.
        database.writableDatabase.execSQL(
            "UPDATE document_blocks SET text = CAST(X'76696E6F00636F6D696F' AS TEXT) " +
                "WHERE document_id = ? AND block_id = ?",
            arrayOf(id, block.blockId),
        )
        assertThrows(IllegalStateException::class.java) {
            repository.loadDocument(id)
        }
        assertEquals(
            1,
            count("SELECT COUNT(*) FROM document_blocks WHERE document_id = '$id' AND block_id = '${block.blockId}'"),
        )
    }

    @Test
    fun nulTextIsRejectedBeforeCommit() {
        val text = "vino\u0000comió"
        val document = (TxtImporter.importText(text, "nul.txt") as ImportResult.Success).document
        assertThrows(IllegalArgumentException::class.java) {
            repository.importDocument(document, DocumentSourceKind.PASTE, now = 1000)
        }
        assertEquals(0, repository.listLibrary().size)
    }

    @Test
    fun visibleContextHistoryIsAtomicOrderedAndOccurrenceScoped() {
        val text = "😀 banco de madera y banco."
        val imported = (TxtImporter.importText(text, "history.txt") as ImportResult.Success).document
        val id = repository.importDocument(imported, DocumentSourceKind.PASTE)
        val (document, blocks) = requireNotNull(repository.loadDocument(id))
        val block = blocks.single()
        val start = block.text.indexOf("banco")
        val hint = LexicalSpan(start, start + 5, "banco")
        val source = LexicalSpan(start, start + "banco de madera".length, "banco de madera")
        val request = LexicalLookupRequest(id, document.contentHash, document.documentModelVersion,
            document.blocksRevision, block.blockId, block.blockTextHash, block.text, block.text, 0,
            "es", "en", LexicalRequestKind.LEXICAL_TAP, start, hint)
        val provenance = LexicalProvenance(LexicalRole.CONTEXTUAL_TRANSLATION, "fixture", "1")
        val contextual = HistoryDisplay(HistoryDisplayPart.CONTEXTUAL, 0, HistoryCandidateRole.PRIMARY,
            HistoryPartSelection.PRIMARY_DESIGNATED, LexicalDisposition.Selected, listOf(source),
            "wooden bench", provenance, provenance, null, DetectedUnitKind.MULTIWORD, source.surface)
        assertThrows(IllegalArgumentException::class.java) {
            repository.recordHistoryDisplay("bad-revision", request.copy(blocksRevision = request.blocksRevision + 1), contextual, 1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            repository.recordHistoryDisplay("split-surrogate", request,
                contextual.copy(sourceSegments = listOf(LexicalSpan(1, 2, block.text.substring(1, 2)))), 1)
        }
        database.writableDatabase.execSQL("""
            CREATE TRIGGER reject_snapshot BEFORE INSERT ON lookup_display_snapshots
            BEGIN SELECT RAISE(ABORT, 'fixture write failure'); END
        """.trimIndent())
        assertThrows(android.database.sqlite.SQLiteConstraintException::class.java) {
            repository.recordHistoryDisplay("a", request, contextual, 20)
        }
        assertEquals(0, count("SELECT COUNT(*) FROM logical_lookup_roots"))
        assertEquals(0, count("SELECT COUNT(*) FROM contextual_provisional_units"))
        database.writableDatabase.execSQL("DROP TRIGGER reject_snapshot")
        repository.recordHistoryDisplay("a", request, contextual, 20)
        repository.recordHistoryDisplay("a", request, contextual, 20)
        repository.recordHistoryDisplay("b", request, contextual, 20)
        assertEquals(1, count("SELECT COUNT(*) FROM contextual_provisional_units"))
        assertThrows(IllegalArgumentException::class.java) {
            repository.recordHistoryDisplay("a", request, contextual.copy(gloss = "changed"), 20)
        }
        database.writableDatabase.execSQL("""
            CREATE TRIGGER reject_snapshot BEFORE INSERT ON lookup_display_snapshots
            BEGIN SELECT RAISE(ABORT, 'fixture append failure'); END
        """.trimIndent())
        val alternative = contextual.copy(slot = 1, role = HistoryCandidateRole.ALTERNATIVE, gloss = "wooden seat")
        assertThrows(android.database.sqlite.SQLiteConstraintException::class.java) {
            repository.recordHistoryDisplay("b", request, alternative, 21)
        }
        assertEquals(listOf("wooden bench"), repository.history().first().displays.map { it.gloss })
        database.writableDatabase.execSQL("DROP TRIGGER reject_snapshot")
        repository.recordHistoryDisplay("b", request, alternative, 21)
        assertEquals(listOf("wooden bench", "wooden seat"), repository.history().first().displays.map { it.gloss })
        val lastStart = block.text.lastIndexOf("banco")
        val other = LexicalSpan(lastStart, lastStart + 5, "banco")
        assertThrows(IllegalArgumentException::class.java) {
            repository.recordHistoryDisplay("wrong-occurrence", request, contextual.copy(sourceSegments = listOf(other)), 21)
        }
        repository.recordHistoryDisplay("c", request.copy(originalTapUtf16 = lastStart, tokenHint = other),
            contextual.copy(sourceSegments = listOf(other), detectedKind = DetectedUnitKind.WORD,
                detectedForm = "banco", gloss = "bank"), 21)
        assertEquals(2, count("SELECT COUNT(*) FROM contextual_provisional_units"))
        assertEquals(listOf("c", "b", "a"), repository.history().map { it.id })
        assertEquals(listOf("c", "b"), repository.history(2).map { it.id })
        assertEquals("wooden bench", repository.history().last().displays.single().gloss)
        assertEquals(0, count("SELECT COUNT(*) FROM lookup_events"))
        assertEquals(0, count("SELECT COUNT(*) FROM saved_words"))
        assertEquals(0, count("SELECT COUNT(*) FROM learning_epochs"))
        assertEquals(0, count("SELECT COUNT(*) FROM learning_encounters"))
        assertTrue(repository.confirmedOccurrences(id).isEmpty())
        fun marks() = repository.highlights(id).sortedBy { it.tokenStartUtf16 }
        val expected = listOf(source, other).map { span ->
            HighlightOccurrence(block.blockId, span.startUtf16, span.endUtf16, null, LearningIntensity.HIGH)
        }
        assertEquals(expected, marks())
        val entries = repository.vocabularyEntries().associateBy { it.displayForm }
        assertEquals(setOf("banco de madera", "banco"), entries.keys)
        assertTrue(entries.values.all { it.unit is LearningUnitRef.Provisional && it.status == SavedWordStatus.AUTO_TRACKED })
        assertEquals(2, entries.getValue("banco de madera").encounterCount)
        assertEquals(1, entries.getValue("banco").encounterCount)

        repository.setDocumentArchived(id, true)
        assertEquals(3, repository.history().size)
        repository.setDocumentArchived(id, false)
        repository.deleteDocument(id)
        assertEquals(3, repository.history().size)
        assertTrue(marks().isEmpty())
        assertThrows(IllegalArgumentException::class.java) {
            repository.recordHistoryDisplay("deleted", request, contextual, 22)
        }
        val duplicate = repository.admitImport(imported, DocumentSourceKind.PASTE) as ImportAdmission.Duplicate
        assertEquals(id, repository.confirmImportDuplicate(duplicate, false, restorationDocument = imported))
        repository.close()
        database = UserDatabase(context, DB)
        repository = UserRepository(context, database)
        assertEquals(listOf("c", "b", "a"), repository.history().map { it.id })
        assertEquals(2, count("SELECT COUNT(*) FROM contextual_provisional_units"))
        assertEquals(expected, marks())
        assertEquals(entries, repository.vocabularyEntries().associateBy { it.displayForm })
        assertEquals(0, count("SELECT COUNT(*) FROM learning_encounters"))
    }

    @Test
    fun vocabularyContextCountMatchesDetailForBothUnitTypesAndDeletedSources() {
        val id = importSample()
        val (document, blocks) = requireNotNull(repository.loadDocument(id))
        val block = blocks.first()
        val start = block.text.indexOf("comió")
        val hint = LexicalSpan(start, start + 5, "comió")
        val request = LexicalLookupRequest(id, document.contentHash, document.documentModelVersion,
            document.blocksRevision, block.blockId, block.blockTextHash, block.text, block.text, 0,
            "es", "en", LexicalRequestKind.LEXICAL_TAP, start, hint)
        val provenance = LexicalProvenance(LexicalRole.CONTEXTUAL_TRANSLATION, "fixture", "1")
        val contextual = HistoryDisplay(HistoryDisplayPart.CONTEXTUAL, 0, HistoryCandidateRole.PRIMARY,
            HistoryPartSelection.PRIMARY_DESIGNATED, LexicalDisposition.Selected, listOf(hint),
            "ate in context", provenance, provenance, null, DetectedUnitKind.WORD, hint.surface)
        val provisional = requireNotNull(repository.recordHistoryDisplay("context-1", request, contextual, 1))
        assertEquals(provisional, repository.recordHistoryDisplay("context-2", request, contextual, 2))
        val local = DictionaryInstaller.open(context).use { it.lookup("comió") }
        val ack = acknowledgement(id, block.blockId, block.text, hint.startUtf16, hint.endUtf16,
            hint.surface, hint.surface, local, sessionId = "dictionary-1")
        repository.recordDisplayedLookup(ack)
        repository.recordDisplayedLookup(ack.copy(sessionId = "dictionary-2"))
        val dictionary = LexicalIdentity.unitId(local.candidates.single())
        val units = listOf(provisional.id, dictionary)

        fun assertCounts(sourceAvailable: Boolean) {
            units.forEach { unit ->
                val detail = requireNotNull(repository.vocabularyDetail(unit))
                assertEquals(2, detail.entry.encounterCount)
                assertEquals(1, detail.totalContextCount)
                assertEquals(detail.totalContextCount, repository.vocabularyContextCount(unit))
                assertEquals(sourceAvailable, detail.contexts.single().sourceAvailable)
            }
        }
        assertCounts(sourceAvailable = true)
        assertEquals(0, repository.vocabularyContextCount("absent-fixture-unit"))
        repository.deleteDocument(id)
        assertCounts(sourceAvailable = false)
    }

    @Test
    fun bothDisplayOrdersShareOneRootAndKeepTheFirstSnapshot() {
        val id = importSample()
        val (document, blocks) = requireNotNull(repository.loadDocument(id))
        val block = blocks.first()
        val start = block.text.indexOf("comió")
        val hint = LexicalSpan(start, start + 5, "comió")
        val request = LexicalLookupRequest(id, document.contentHash, document.documentModelVersion,
            document.blocksRevision, block.blockId, block.blockTextHash, block.text, block.text, 0,
            "es", "en", LexicalRequestKind.LEXICAL_TAP, start, hint)
        val expression = LexicalSpan(start, start + "comió una manzana".length, "comió una manzana")
        val dictionary = DictionaryInstaller.open(context).use { it.lookup("comió") }
        val contextProvenance = LexicalProvenance(LexicalRole.CONTEXTUAL_TRANSLATION, "fixture", "1")
        val contextual = HistoryDisplay(HistoryDisplayPart.CONTEXTUAL, 0, HistoryCandidateRole.PRIMARY,
            HistoryPartSelection.PRIMARY_DESIGNATED, LexicalDisposition.Selected, listOf(expression),
            "ate an apple", contextProvenance, contextProvenance, null, DetectedUnitKind.MULTIWORD, expression.surface)
        val lexical = dictionaryHistoryRow(hint, dictionary.candidates.single(), LookupResolution.RESOLVED)
        val ack = acknowledgement(id, block.blockId, block.text, start, start + 5, "comió", "comió",
            dictionary, sessionId = "context-first")
        repository.recordHistoryDisplay("context-first", request, contextual, 1)
        assertEquals(expression.surface, repository.history().single().surfaceForm)
        repository.recordHistoryDisplay("context-first", request, lexical, 2, ack)
        val other = ack.copy(sessionId = "dictionary-first")
        repository.recordHistoryDisplay("dictionary-first", request, lexical, 3, other)
        repository.recordHistoryDisplay("dictionary-first", request, contextual, 4)
        assertEquals(2, repository.history().size)
        repository.close()
        database = UserDatabase(context, DB)
        repository = UserRepository(context, database)
        val byId = repository.history().associateBy { it.id }
        assertEquals(listOf(HistoryDisplayPart.CONTEXTUAL, HistoryDisplayPart.DICTIONARY),
            byId.getValue("context-first").displays.map { it.part })
        assertEquals(listOf(HistoryDisplayPart.DICTIONARY, HistoryDisplayPart.CONTEXTUAL),
            byId.getValue("dictionary-first").displays.map { it.part })
        assertEquals(expression.surface, byId.getValue("context-first").surfaceForm)
        assertEquals(hint.surface, byId.getValue("dictionary-first").surfaceForm)
        assertEquals(listOf(listOf(expression), listOf(hint)),
            byId.getValue("context-first").displays.map { it.sourceSegments })
        assertEquals(listOf(lexical.gloss, contextual.gloss), byId.getValue("dictionary-first").displays.map { it.gloss })
        assertEquals(1L, byId.getValue("context-first").occurredAt)
        assertEquals(3L, byId.getValue("dictionary-first").occurredAt)
        assertEquals(2, count("SELECT COUNT(*) FROM lookup_events"))
        assertEquals(1, count("SELECT COUNT(*) FROM saved_words"))
        assertEquals(1, count("SELECT COUNT(*) FROM contextual_provisional_units"))
    }

    @Test
    fun dictionaryProjectionReplayChecksVisibleAndHiddenPayloadAndPresence() {
        val id = importSample()
        val (document, blocks) = requireNotNull(repository.loadDocument(id))
        val block = blocks.first()
        fun request(form: String): Pair<LexicalLookupRequest, LexicalSpan> {
            val start = block.text.indexOf(form)
            val hint = LexicalSpan(start, start + form.length, form)
            return LexicalLookupRequest(id, document.contentHash, document.documentModelVersion,
                document.blocksRevision, block.blockId, block.blockTextHash, block.text, block.text, 0,
                "es", "en", LexicalRequestKind.LEXICAL_TAP, start, hint) to hint
        }
        DictionaryInstaller.open(context).use { fixture ->
            val (tap, hint) = request("vino")
            val local = fixture.lookup("vino")
            val ack = acknowledgement(id, block.blockId, block.text, hint.startUtf16, hint.endUtf16,
                hint.surface, hint.surface, local, sessionId = "ambiguous")
            val visible = dictionaryHistoryRow(hint, local.candidates.first(), LookupResolution.AMBIGUOUS)
            assertThrows(IllegalArgumentException::class.java) {
                repository.recordHistoryDisplay("ambiguous", tap,
                    visible.copy(dictionaryRef = visible.dictionaryRef!!.copy(opaqueId = "another-sense")), 1, ack)
            }
            assertThrows(IllegalArgumentException::class.java) {
                repository.recordHistoryDisplay("ambiguous", tap, visible.copy(gloss = "wrong displayed gloss"), 1, ack)
            }
            assertThrows(IllegalArgumentException::class.java) {
                repository.recordHistoryDisplay("ambiguous", tap,
                    visible.copy(engine = visible.engine!!.copy(legacyVersion = "another-version")), 1, ack)
            }
            assertTrue(repository.history().isEmpty())
            repository.recordHistoryDisplay("ambiguous", tap, visible, 1, ack)
            repository.recordHistoryDisplay("ambiguous", tap, visible, 1, ack)
            val hidden = ack.candidates.last()
            val changed = ack.copy(candidates = listOf(ack.candidates.first(),
                hidden.copy(candidate = hidden.candidate.copy(gloss = "changed hidden gloss"))))
            assertThrows(IllegalArgumentException::class.java) {
                repository.recordHistoryDisplay("ambiguous", tap, visible, 1, changed)
            }
            assertThrows(IllegalArgumentException::class.java) {
                repository.recordHistoryDisplay("ambiguous", tap, visible, 1)
            }
            val absent = ack.copy(sessionId = "alternative-only")
            repository.recordHistoryDisplay("alternative-only", tap, visible, 2)
            assertThrows(IllegalArgumentException::class.java) {
                repository.recordHistoryDisplay("alternative-only", tap, visible, 2, absent)
            }
            assertEquals(1, count("SELECT COUNT(*) FROM lookup_events"))
            assertEquals(2, count("SELECT COUNT(*) FROM lookup_candidates"))
            assertEquals(0, count("SELECT COUNT(*) FROM saved_words"))

            val (wordTap, word) = request("comió")
            val wordResult = fixture.lookup("comió")
            val direct = acknowledgement(id, block.blockId, block.text, word.startUtf16, word.endUtf16,
                word.surface, word.surface, wordResult, sessionId = "direct")
            val row = dictionaryHistoryRow(word, wordResult.candidates.single(), LookupResolution.RESOLVED)
            repository.recordHistoryDisplay("direct", wordTap, row, 3, direct)
            val epoch = count("SELECT epoch FROM learning_epochs")
            repository.recordHistoryDisplay("direct", wordTap, row, 3, direct)
            assertEquals(epoch, count("SELECT epoch FROM learning_epochs"))
            assertEquals(2, count("SELECT COUNT(*) FROM lookup_events"))
            assertEquals(3, count("SELECT COUNT(*) FROM lookup_display_snapshots"))
            assertEquals(3, repository.history().size)
        }
    }

    private fun dictionaryHistoryRow(
        hint: LexicalSpan,
        candidate: net.awkay.spanishreader.integration.core.dictionary.LocalDictionaryCandidate,
        resolution: LookupResolution,
    ): HistoryDisplay {
        val resource = LexicalResource("sqlite-fixture", candidate.dictionaryVersion)
        val provenance = LexicalProvenance(LexicalRole.DICTIONARY, "fixture", "1", resource)
        val direct = resolution == LookupResolution.RESOLVED
        return HistoryDisplay(HistoryDisplayPart.DICTIONARY, candidate.rank,
            if (direct) HistoryCandidateRole.PRIMARY else HistoryCandidateRole.ALTERNATIVE,
            if (direct) HistoryPartSelection.PRIMARY_DESIGNATED else HistoryPartSelection.AMBIGUOUS,
            if (direct) LexicalDisposition.Selected else LexicalDisposition.Ambiguous(), listOf(hint),
            candidate.gloss, provenance, provenance,
            LexicalEngineInfo("fixture", "1", setOf(LexicalRequestKind.LEXICAL_TAP), null, candidate.dictionaryVersion),
            dictionaryRef = DictionarySenseRef(resource.id, candidate.senseUid, resource.version,
                SenseReferenceKind.LEGACY_MEANING_ID))
    }

    @Test
    fun legacyBackfillIsAdditiveAndMigrationFailureRollsBack() {
        val id = importSample()
        val block = repository.loadDocument(id)!!.second.first()
        val start = block.text.indexOf("comió")
        val event = DictionaryInstaller.open(context).use { dictionary ->
            repository.recordDisplayedLookup(acknowledgement(id, block.blockId, block.text,
                start, start + 5, "comió", "comió", dictionary.lookup("comió")))
        }
        val original = repository.history()
        val freshSchema = historySchema(database.readableDatabase)
        val tables = listOf("provisional_learning_status", "lookup_display_snapshots", "contextual_provisional_units", "logical_lookup_roots")
        tables.forEach { database.writableDatabase.execSQL("DROP TABLE $it") }
        database.writableDatabase.execSQL("CREATE TABLE lookup_display_snapshots (fixture INTEGER)")
        database.writableDatabase.version = 4
        repository.close()
        UserDatabase(context, DB).use { failed ->
            assertThrows(android.database.sqlite.SQLiteException::class.java) { failed.writableDatabase }
        }
        android.database.sqlite.SQLiteDatabase.openDatabase(
            context.getDatabasePath(DB).path, null, android.database.sqlite.SQLiteDatabase.OPEN_READWRITE,
        ).use { v4 ->
            assertEquals(4, v4.version)
            assertTrue(historySchema(v4).none { it.contains("logical_lookup_roots") })
            v4.rawQuery("SELECT id FROM lookup_events", null).use { row ->
                assertTrue(row.moveToFirst())
                assertEquals(event, row.getString(0))
            }
            v4.execSQL("DROP TABLE lookup_display_snapshots")
        }
        database = UserDatabase(context, DB)
        repository = UserRepository(context, database)
        assertEquals(6, database.writableDatabase.version)
        assertEquals(freshSchema, historySchema(database.readableDatabase))
        assertEquals(original, repository.history())
        assertEquals(1, count("SELECT COUNT(*) FROM logical_lookup_roots WHERE request_binding IS NULL"))
        assertEquals(0, count("SELECT COUNT(*) FROM lookup_display_snapshots"))
        assertEquals(1, count("SELECT COUNT(*) FROM saved_words"))
        assertEquals(1, count("SELECT COUNT(*) FROM learning_epochs"))
        assertEquals(1, repository.highlights(id).size)
    }

    private fun historySchema(db: android.database.sqlite.SQLiteDatabase): List<String> =
        db.rawQuery("""SELECT sql FROM sqlite_master
            WHERE tbl_name IN ('logical_lookup_roots', 'lookup_display_snapshots', 'contextual_provisional_units')
            AND sql IS NOT NULL ORDER BY name""", null).use { rows ->
            buildList { while (rows.moveToNext()) add(rows.getString(0)) }
        }

    private fun importSample(): String {
        val text = "El niño comió una manzana en el mercado. El vino estaba frío.\n\nAyer fui al banco."
        val document = (TxtImporter.importText(text, "sample.txt", "El niño comió una manzana en el mercado.") as ImportResult.Success).document
        return repository.importDocument(document, DocumentSourceKind.PASTE, now = 1000)
    }

    private fun importText(text: String, name: String): String {
        val document = (TxtImporter.importText(text, name) as ImportResult.Success).document
        return repository.importDocument(document, DocumentSourceKind.PASTE, now = 1000)
    }

    private fun updatedAt(unitId: String): Long =
        database.readableDatabase.rawQuery(
            "SELECT updated_at FROM saved_words WHERE lexical_unit_id = ?",
            arrayOf(unitId),
        ).use { cursor -> cursor.moveToFirst(); cursor.getLong(0) }

    private fun acknowledgement(
        documentId: String,
        blockId: String,
        blockText: String,
        start: Int,
        end: Int,
        surface: String,
        normalized: String,
        result: net.awkay.spanishreader.integration.core.dictionary.LocalLookupResult,
        sessionId: String = "session-$surface-${result.candidates.size}",
        occurredAt: Long = 2_000,
        resolution: LookupResolution = if (result.candidates.size == 1) {
            LookupResolution.RESOLVED
        } else {
            LookupResolution.AMBIGUOUS
        },
        only: net.awkay.spanishreader.integration.core.dictionary.LocalDictionaryCandidate? = null,
    ): LookupAcknowledgement {
        val sentence = SentenceSegmenter.boundsAt(blockText, start, end)
        val context = ContextClipper.clip(
            sentence.text,
            start - sentence.startUtf16,
            end - sentence.startUtf16,
        ) ?: throw AssertionError("no context for $surface")
        val candidates = listOfNotNull(only) + result.candidates.filter { it != only }
        val snapshot = if (resolution == LookupResolution.RESOLVED) candidates.take(1) else candidates
        return LookupAcknowledgement(
            sessionId = sessionId,
            documentId = documentId,
            blockId = blockId,
            blockTextHash = net.awkay.spanishreader.integration.core.model.CanonicalHash.block(blockText),
            tokenStartUtf16 = start,
            tokenEndUtf16 = end,
            surfaceForm = surface,
            normalizedForm = normalized,
            contextSentence = context,
            dictionaryVersion = result.dictionaryVersion,
            displayResolution = resolution,
            candidates = snapshot.map {
                LookupCandidateSnapshot(it, LexicalIdentity.unitId(it))
            },
            resultSource = LookupResultSource.LOCAL_DICTIONARY,
            trigger = LookupTrigger.SINGLE_TAP,
            occurredAt = occurredAt,
        )
    }

    private fun count(sql: String): Int =
        database.readableDatabase.rawQuery(sql, null).use { cursor ->
            cursor.moveToFirst(); cursor.getInt(0)
        }

    companion object {
        private const val DB = "int0-user-test.db"
    }
}
