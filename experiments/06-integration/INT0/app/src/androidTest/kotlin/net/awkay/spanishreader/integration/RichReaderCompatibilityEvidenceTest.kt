package net.awkay.spanishreader.integration

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.Handler
import android.os.HandlerThread
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentLinkedQueue
import net.awkay.spanishreader.integration.core.dictionary.DictionaryInstaller
import net.awkay.spanishreader.integration.core.dictionary.LexicalIdentity
import net.awkay.spanishreader.integration.core.language.contract.*
import net.awkay.spanishreader.integration.core.learning.EncounterWrite
import net.awkay.spanishreader.integration.core.learning.SentenceKey
import net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
import net.awkay.spanishreader.integration.core.userdb.*
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import net.awkay.spanishreader.poc05e.secure.AndroidKeystoreSecretStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Runs against the accepted APK as well as the candidate using the same test APK. */
@RunWith(AndroidJUnit4::class)
class RichReaderCompatibilityEvidenceTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun populatedV6MigrationPreservesRowsAndRepositoryBehavior() = verifyUpdate(migrate = true)

    @Test fun samePackageUpdatePreservesUserStateAndCredentials() = verifyUpdate(migrate = false)

    private fun verifyUpdate(migrate: Boolean) {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val name = if (migrate) DbName else "single-product-update-evidence.db"
        val markerName = if (migrate) "rich-p1-v6-evidence.json" else "$name.json"
        val marker = File(app.noBackupFilesDir, markerName)
        val startingVersion = if (migrate) 6 else 7
        val profile = "single-product-fixture"
        val secret = "synthetic-android-update-fixture"
        val store = AndroidKeystoreSecretStore(app)
        val phase = InstrumentationRegistry.getArguments().getString("phase")
        if (!migrate) assumeTrue(phase == "seed" || phase == "upgrade")
        val document = (TxtImporter.importText(Fixture) as ImportResult.Success).document
        if (phase == "seed") {
            app.deleteDatabase(name)
            val helper = UserDatabase(app, name)
            UserRepository(app, helper).use { repo ->
                val db = helper.writableDatabase
                assertEquals(startingVersion, db.version)
                val id = repo.importDocument(document, DocumentSourceKind.TXT, now = 100)
                val (stored, blocks) = requireNotNull(repo.loadDocument(id))
                val units = DictionaryInstaller.open(app).use { dictionary ->
                    listOf("comió", "manzana").associateWith { word ->
                        val result = dictionary.lookup(word)
                        val candidate = result.candidates.first()
                        val unit = LexicalIdentity.unitId(candidate)
                        blocks.filter { word in it.text }.forEach { block ->
                            val start = block.text.indexOf(word)
                            val end = start + word.length
                            val sentence = SentenceSegmenter.boundsAt(block.text, start, end)
                            repo.recordDisplayedLookup(LookupAcknowledgement(
                                sessionId = "fixture-$word-${block.ordinal}", documentId = id,
                                blockId = block.blockId, blockTextHash = block.blockTextHash,
                                tokenStartUtf16 = start, tokenEndUtf16 = end, surfaceForm = word, normalizedForm = word,
                                contextSentence = sentence.text, dictionaryVersion = result.dictionaryVersion,
                                displayResolution = LookupResolution.RESOLVED,
                                candidates = listOf(LookupCandidateSnapshot(candidate, unit)),
                                resultSource = LookupResultSource.LOCAL_DICTIONARY, trigger = LookupTrigger.SINGLE_TAP,
                                occurredAt = 200L + block.ordinal,
                            ))
                        }
                        unit
                    }
                }
                val pinned = units.getValue("comió")
                val known = units.getValue("manzana")
                assertEquals(SavedWordStatus.PINNED, repo.setWordPinned(pinned, true))
                assertEquals(SavedWordStatus.KNOWN, repo.setWordKnown(known, true))
                val resetBlocks = repo.resetSentences(known).map { it.blockId }.toSet()
                val occurrence = repo.confirmedOccurrences(id).first { it.lexicalUnitId == known && it.blockId !in resetBlocks }
                val block = blocks.first { it.blockId == occurrence.blockId }
                val bounds = SentenceSegmenter.boundsAt(block.text, occurrence.tokenStartUtf16, occurrence.tokenEndUtf16)
                val key = SentenceKey(known, id, stored.contentHash, stored.documentModelVersion, stored.blocksRevision,
                    block.ordinal, block.blockTextHash, bounds.startUtf16, bounds.endUtf16, block.blockId)
                assertTrue(repo.recordEncounter(key, occurrence.evidenceLookupEventId,
                    repo.encounterState(known)?.epoch ?: 0, recordedAt = System.currentTimeMillis()) is EncounterWrite.Inserted)
                val context = blocks.last()
                val token = LexicalSpan(0, 5, "banco")
                val request = LexicalLookupRequest(id, stored.contentHash, stored.documentModelVersion, stored.blocksRevision,
                    context.blockId, context.blockTextHash, context.text, context.text, 0, "es", "en",
                    LexicalRequestKind.LEXICAL_TAP, 0, token)
                val source = LexicalSpan(0, 15, "banco de madera")
                val provenance = LexicalProvenance(LexicalRole.CONTEXTUAL_TRANSLATION, "fixture", "1")
                val provisional = requireNotNull(repo.recordHistoryDisplay("fixture-context", request,
                    HistoryDisplay(HistoryDisplayPart.CONTEXTUAL, 0, HistoryCandidateRole.PRIMARY,
                        HistoryPartSelection.PRIMARY_DESIGNATED, LexicalDisposition.Selected, listOf(source),
                        "wooden bench", provenance, provenance, null, DetectedUnitKind.MULTIWORD, source.surface), 420))
                val lifetime = repo.beginReaderLifetime(id)
                repo.saveProgress(id, block.blockId, occurrence.tokenStartUtf16, lifetime, 1, now = 500)
                marker.writeText(JSONObject().put("id", id).put("pinned", pinned).put("known", known)
                    .put("snapshot", snapshot(db)).toString())
                assertNotNull(provisional)
                println("rich_migration_seed v=${db.version} tables=${snapshot(db)}")
            }
            if (!migrate) runBlocking {
                store.put(profile, secret)
                assertEquals(secret, store.get(profile))
            }
            return
        }

        check(phase == "upgrade")
        val expected = JSONObject(marker.readText())
        if (migrate) {
            val dbFile = app.getDatabasePath(name)
            fun open() = SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READWRITE)
            open().use { db ->
                assertEquals(startingVersion, db.version)
                db.execSQL("CREATE TABLE document_rich_metadata (collision INTEGER)")
            }
            UserDatabase(app, name).use { helper ->
                assertThrows(android.database.sqlite.SQLiteException::class.java) { helper.writableDatabase }
            }
            open().use { db ->
                assertEquals(startingVersion, db.version)
                assertEquals(expected.getString("snapshot"), snapshot(db))
                db.execSQL("DROP TABLE document_rich_metadata")
            }
        }
        val helper = UserDatabase(app, name)
        UserRepository(app, helper).use { repo ->
            val db = helper.writableDatabase
            assertEquals(7, db.version)
            assertEquals(expected.getString("snapshot"), snapshot(db))
            val id = expected.getString("id")
            val (stored, blocks) = requireNotNull(repo.loadDocument(id))
            assertEquals(document.content, repo.toDocument(stored, blocks).content)
            assertEquals(id, (repo.admitImport(document, DocumentSourceKind.TXT) as ImportAdmission.Duplicate).documentId)
            assertEquals(SavedWordStatus.PINNED, repo.savedWordStatus(expected.getString("pinned")))
            assertEquals(SavedWordStatus.KNOWN, repo.savedWordStatus(expected.getString("known")))
            assertTrue(repo.vocabularyEntries().size >= 3)
            assertNotNull(repo.vocabularyDetail(expected.getString("known")))
            assertTrue(repo.history().isNotEmpty())
            assertTrue(repo.restoreProgress(id) is ProgressRestore.Valid)
            assertEquals(1, repo.committedEncounterKeys(listOf(expected.getString("known"))).size)
            println("rich_migration_upgrade v=${db.version} rollback_v6=$migrate tables=${snapshot(db)}")
        }
        if (!migrate) runBlocking {
            assertEquals(secret, store.get(profile))
            println("single_product_update keystore=PASS")
        }
    }

    @Test fun sameTxtScrollFixture() {
        val app = ApplicationProvider.getApplicationContext<IntegrationApplication>()
        val name = "rich-p1-scroll.db"
        val draft = "rich-p1-scroll.json"
        app.deleteDatabase(name)
        val store = AppContainer(app, name, draft)
        val text = "Él comió café mientras esperaba el tren. ".repeat(5).trim()
        val source = (0 until 25).joinToString("\n\n") { chapter ->
            "Capítulo $chapter\n\n" + List(100) { text }.joinToString("\n\n")
        }
        val parsed = (TxtImporter.importText(source) as ImportResult.Success).document
        val id = store.userRepository.importDocument(parsed, DocumentSourceKind.TXT)
        app.installTestContainer(store)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var vm: AppViewModel
                scenario.onActivity { vm = ViewModelProvider(it)[AppViewModel::class.java] }
                compose.waitUntil(20_000) { vm.importDraftRestored }
                compose.runOnIdle { vm.openDocument(id) }
                compose.waitUntil(20_000) { vm.reader?.readerDocument != null }
                compose.onNodeWithTag("reader-paragraph-0").assertIsDisplayed()
                val thread = HandlerThread("rich-p1-frames").apply { start() }
                val frames = ConcurrentLinkedQueue<Long>()
                val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
                    frames.add(metrics.getMetric(FrameMetrics.TOTAL_DURATION))
                }
                var viewport = ""
                scenario.onActivity {
                    viewport = "${it.window.decorView.width}x${it.window.decorView.height}/${it.resources.configuration.fontScale}"
                    it.window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper))
                }
                try {
                    repeat(10) {
                        compose.onNodeWithTag("reader-list").performTouchInput { swipeUp(durationMillis = 300) }
                        compose.waitForIdle()
                    }
                } finally {
                    scenario.onActivity { it.window.removeOnFrameMetricsAvailableListener(listener) }
                    thread.quitSafely()
                    thread.join(2_000)
                }
                val metrics = frames.filter { it > 0 }.sorted()
                assertTrue(metrics.isNotEmpty())
                val p95 = metrics[(metrics.lastIndex * .95).toInt()] / 1_000_000.0
                println("rich_p1_scroll format=txt blocks=${parsed.chapters.sumOf { it.blocks.size }} " +
                    "viewport=$viewport gestures=10 frames=${metrics.size} p95_ms=$p95 over_32ms=${metrics.count { it > 32_000_000 }}")
            }
        } finally {
            app.restoreProductionContainer()
            app.deleteDatabase(name)
            File(app.noBackupFilesDir, draft).delete()
        }
    }

    private fun snapshot(db: SQLiteDatabase): String = Tables.joinToString(";") { table ->
        val rows = JSONArray()
        db.rawQuery("SELECT * FROM $table ORDER BY rowid", null).use { cursor ->
            while (cursor.moveToNext()) {
                rows.put(JSONArray(List(cursor.columnCount) { index -> cursor.getString(index) }))
            }
        }
        assertTrue("fixture must fill $table", rows.length() > 0)
        val digest = MessageDigest.getInstance("SHA-256").digest(rows.toString().toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        "$table:${rows.length()}:$digest"
    }

    private companion object {
        const val DbName = "rich-p1-populated-v6.db"
        const val Fixture = "Él comió una manzana.\n\nOtra manzana roja.\n\nbanco de madera cerca de la casa."
        val Tables = listOf("documents", "document_blocks", "reading_progress", "lookup_events", "lookup_candidates",
            "lexical_units", "saved_words", "learning_epochs", "learning_encounters", "logical_lookup_roots",
            "contextual_provisional_units", "lookup_display_snapshots")
    }
}
