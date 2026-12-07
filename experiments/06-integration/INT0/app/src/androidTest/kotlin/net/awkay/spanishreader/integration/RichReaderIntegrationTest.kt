package net.awkay.spanishreader.integration

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import net.awkay.spanishreader.integration.core.model.CanonicalHash
import net.awkay.spanishreader.integration.core.reader.SentenceBounds
import net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.ImportAdmission
import net.awkay.spanishreader.integration.core.userdb.ProgressRestore
import net.awkay.spanishreader.integration.core.userdb.UserDatabase
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.poc05a.document.Document
import net.awkay.spanishreader.poc05a.document.Fb2Importer
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.InlineSpanType
import net.awkay.spanishreader.poc05a.document.MarkdownImporter
import net.awkay.spanishreader.poc05a.document.TxtImporter
import net.awkay.spanishreader.poc05b.epub.EpubImportResult
import net.awkay.spanishreader.poc05b.epub.EpubImporter
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RichReaderIntegrationTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun exactCanonicalTextAndOffsetsAcrossFiveInputsAndDurableReopen() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val name = "rich-roundtrip-test.db"
        app.deleteDatabase(name)
        try {
            val epub2 = fixtureEpub(app, false)
            val epub3 = fixtureEpub(app, true)
            try {
                val books = listOf(epub2, epub3).map { file ->
                    (EpubImporter(app).import(file) as EpubImportResult.Success).also {
                        assertEquals(0, it.sourceInfo.networkRequests)
                    }.document
                }
                val docs = listOf(
                    (TxtImporter.importText("Capítulo\n\n$Visible") as ImportResult.Success).document,
                    (MarkdownImporter.importText(Markdown) as ImportResult.Success).document,
                    books[0],
                    books[1],
                    (Fb2Importer.importText(Fb2, "sample.fb2") as ImportResult.Success).document,
                )
                assertEquals(List(5) { Visible }, docs.map { it.chapters.first().blocks.last().text })
                for (rich in docs.drop(1)) {
                    val block = rich.chapters.first().blocks.last()
                    assertEquals(Visible, richText(block).text)
                    assertTrue(block.inlineSpans.any {
                        it.type == InlineSpanType.STRONG && it.blockStartUtf16 == 3 && it.blockEndUtf16 == 8
                    })
                    assertTrue(block.inlineSpans.any {
                        it.type == InlineSpanType.EMPHASIS && it.blockStartUtf16 == 3 && it.blockEndUtf16 == 8
                    })
                    val reader = ReaderDocument.from(rich)
                    val paragraph = reader.paragraphForBlock(block.id)!!
                    assertEquals("comió", reader.tokenAt(paragraph, 3)?.text)
                    assertEquals("comió", reader.tokenAt(paragraph, 7)?.text)
                    assertEquals(SentenceBounds(0, 17, Visible), SentenceSegmenter.boundsAt(block.text, 3, 8))
                }
                for (epub in docs.subList(2, 4)) {
                    assertEquals(listOf("Capítulo", "Segundo"), epub.toc.map { it.title })
                    assertEquals(listOf("text/one.xhtml", "text/two.xhtml"),
                        epub.chapters.map { it.sourceLocator?.substringAfter("OPS/") })
                    assertEquals("Ana", epub.metadata.authors.single())
                }
                val ids = UserRepository(app, UserDatabase(app, name)).use { repo ->
                    docs.map { doc ->
                        val id = (repo.admitImport(doc, DocumentSourceKind.TXT) as ImportAdmission.Committed).documentId
                        assertEquals(id, (repo.admitImport(doc, DocumentSourceKind.TXT) as ImportAdmission.Duplicate).documentId)
                        id
                    }
                }
                UserRepository(app, UserDatabase(app, name)).use { repo ->
                    ids.zip(docs).forEach { (id, original) ->
                        val (stored, blocks) = requireNotNull(repo.loadDocument(id))
                        val loaded = repo.toDocument(stored, blocks)
                        assertEquals(original.content, loaded.content)
                        assertEquals(original.sourceText, loaded.sourceText)
                        assertEquals(original.chapters.flatMap { it.blocks }.map { it.id }, blocks.map { it.blockId })
                        assertEquals(blocks.indices.toList(), blocks.map { it.ordinal })
                        if (original !== docs.first()) {
                            assertEquals(original.chapters, loaded.chapters)
                            assertEquals(original.toc, loaded.toc)
                        }
                    }
                    val restyled = (MarkdownImporter.importText(Markdown.replace("***comió***", "comió")) as ImportResult.Success).document
                    assertEquals(docs[1].content, restyled.content)
                    assertTrue(repo.admitImport(restyled, DocumentSourceKind.TXT) is ImportAdmission.Committed)
                    assertTrue(repo.history().isEmpty())
                }
            } finally {
                epub2.delete()
                epub3.delete()
            }
        } finally { app.deleteDatabase(name) }
    }

    @Test fun legacySchemaUpgradePreservesOriginalIdentityAndRollsBackOnFailure() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        for (fail in listOf(false, true)) {
            val name = "rich-migration-$fail.db"
            app.deleteDatabase(name)
            try {
                val document = (TxtImporter.importText(Visible) as ImportResult.Success).document
                val block = document.chapters.single().blocks.single()
                val hash = CanonicalHash.document("0.2", 1, Visible)
                object : SQLiteOpenHelper(app, name, null, 6) {
                    override fun onCreate(db: SQLiteDatabase) {
                        val schemas = listOf("4.sql", "migration-4-5.sql", "migration-5-6.sql")
                        schemas.forEach { schema ->
                            app.assets.open("schemas/$schema").bufferedReader().use { it.readText() }
                                .split(Regex(";\\s*(?=CREATE\\s)")).filter(String::isNotBlank).forEach(db::execSQL)
                        }
                        db.insertOrThrow("documents", null, ContentValues().apply {
                            put("id", "legacy"); put("title", "Legacy"); put("source_kind", "TXT")
                            put("source_text", Visible); put("content_hash", hash)
                            put("document_model_version", "0.2"); put("blocks_revision", 1)
                            put("encoding","UTF_8"); put("had_bom", 0); put("ambiguous_encoding", 0)
                            put("created_at", 1L); put("updated_at", 1L); put("word_count", 3)
                        })
                        db.insertOrThrow("document_blocks", null, ContentValues().apply {
                            put("document_id", "legacy"); put("block_id", block.id); put("ordinal", 0)
                            put("chapter_index", 0); put("block_type", block.type.name)
                            put("text", Visible); put("block_text_hash", CanonicalHash.block(Visible))
                            put("source_start_utf16", 0); put("source_end_utf16", Visible.length)
                            put("document_start_utf16", 0); put("document_end_utf16", Visible.length)
                        })
                        db.execSQL(
                            """INSERT INTO reading_progress (document_id,anchor_block_id,anchor_offset_utf16,
                                content_hash,document_model_version,blocks_revision,reader_lifetime_ordinal,
                                activity_seq,progress_permille,anchor_status,updated_at)
                                VALUES ('legacy',?,3,?,'0.2',1,1,1,250,'VALID',1)""",
                            arrayOf(block.id, hash),
                        )
                        if (fail) db.execSQL("CREATE TABLE document_rich_metadata (existing INTEGER)")
                    }
                    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = error("Unexpected")
                }.use { it.writableDatabase }
                if (fail) {
                    UserDatabase(app, name).use { helper ->
                        assertThrows(android.database.sqlite.SQLiteException::class.java) { helper.writableDatabase }
                    }
                    SQLiteDatabase.openDatabase(app.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                        assertEquals(6, db.version)
                        db.rawQuery("SELECT content_hash FROM documents WHERE id='legacy'", null).use {
                            assertTrue(it.moveToFirst()); assertEquals(hash, it.getString(0))
                        }
                    }
                } else {
                    UserRepository(app, UserDatabase(app, name)).use { repo ->
                        val (stored, blocks) = requireNotNull(repo.loadDocument("legacy"))
                        assertEquals(hash, stored.contentHash)
                        val progress = requireNotNull(repo.loadProgress("legacy"))
                        assertEquals(block.id, progress.anchorBlockId)
                        assertEquals(3, progress.anchorOffsetUtf16)
                        assertEquals(block.id, blocks.single().blockId)
                        assertEquals(Visible, repo.toDocument(stored, blocks).content)
                        assertEquals("legacy", (repo.admitImport(document, DocumentSourceKind.TXT) as ImportAdmission.Duplicate).documentId)
                    }
                }
            } finally { app.deleteDatabase(name) }
        }
    }

    @Test fun realPickerCallbackPreviewsAndReadsMarkdown() = readThroughPicker("md")

    @Test fun realPickerCallbackReadsTxt() = readThroughPicker("txt")

    @Test fun realPickerCallbackNavigatesEpubContents() = readThroughPicker("epub")

    @Test fun realPickerCallbackReadsFb2() = readThroughPicker("fb2")

    private fun readThroughPicker(format: String) = runBlocking {
        val app = ApplicationProvider.getApplicationContext<IntegrationApplication>()
        val name = "rich-reader-ui.db"
        val draft = "rich-reader-ui-draft.json"
        val store = AppContainer(app, name, draft)
        val file = if (format == "epub") fixtureEpub(app, true, extended = true) else
            File.createTempFile("reader-rich-fixture-", ".$format", app.cacheDir).apply {
                writeText(when (format) {
                    "md" -> Markdown.replace("***comió***", "![](cover.png)[](page)***comió***")
                    "fb2" -> Fb2
                    else -> "Capítulo\n\n$Visible"
                })
            }
        app.installTestContainer(store)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var vm: AppViewModel
                scenario.onActivity { vm = ViewModelProvider(it)[AppViewModel::class.java] }
                compose.waitUntil(20_000) { vm.importDraftRestored }
                compose.runOnIdle { vm.finishPickerResult(Uri.fromFile(file)) }
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                if (format == "md") {
                    compose.onNodeWithText("Formatted preview").performClick()
                    compose.onNodeWithTag("import-formatted").assertExists()
                }
                compose.onNodeWithTag("import-start-reading").performClick()
                compose.waitUntil(20_000) { vm.reader?.readerDocument != null }
                compose.onNodeWithText(Visible).assertExists()
                val bitmap = compose.onNodeWithTag("reader-root").captureToImage().asAndroidBitmap()
                app.openFileOutput("rich-$format.png", Context.MODE_PRIVATE).use {
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
                if (format == "epub") {
                    compose.onNodeWithText("Otra página.").assertIsNotDisplayed()
                    compose.onNodeWithTag("reader-contents").performClick()
                    compose.onNode(hasText("Segundo") and hasClickAction()).performClick()
                    compose.onNodeWithText("Otra página.").assertIsDisplayed()
                    val reader = requireNotNull(vm.reader)
                    val id = reader.documentId
                    val targetBlock = requireNotNull(reader.readerDocument).paragraphs.first { it.text == "Segundo" }.blockId
                    compose.waitUntil(20_000) {
                        store.userRepository.loadProgress(id)?.anchorBlockId == targetBlock
                    }
                    compose.onNodeWithText("Aa").performClick()
                    compose.onNodeWithText("A+").performClick()
                    androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(
                        android.view.KeyEvent.KEYCODE_BACK,
                    )
                    compose.onNodeWithText("Otra página.").assertIsDisplayed()
                    compose.onNodeWithContentDescription("Back").performClick()
                    compose.waitUntil(20_000) { vm.reader == null }
                    scenario.recreate()
                    scenario.onActivity { vm = ViewModelProvider(it)[AppViewModel::class.java] }
                    compose.waitUntil(20_000) { vm.importDraftRestored }
                    compose.runOnIdle { if (vm.reader == null) vm.openDocument(id) }
                    compose.waitUntil(20_000) { vm.reader?.readerDocument != null }
                    compose.onNodeWithText("Otra página.").assertIsDisplayed()
                }
                assertTrue(store.userRepository.history().isEmpty())
            }
        } finally {
            app.restoreProductionContainer()
            app.deleteDatabase(name)
            File(app.noBackupFilesDir, draft).delete()
            file.delete()
        }
    }

    @Test fun longFb2ImportsAndReopensBoundedBlocks() {
        val app = ApplicationProvider.getApplicationContext<IntegrationApplication>()
        val name = "rich-long-test.db"
        val draft = "rich-long-test.json"
        app.deleteDatabase(name)
        try {
            val text = "Él comió café mientras esperaba el tren. ".repeat(5).trim()
            val blocks = 2_500
            val xml = buildString {
                append("<FictionBook><body>")
                repeat(25) { chapter ->
                    append("<section><title><p>Capítulo ").append(chapter).append("</p></title>")
                    repeat(100) { append("<p>").append(text).append("</p>") }
                    append("</section>")
                }
                append("</body></FictionBook>")
            }
            val runtime = Runtime.getRuntime()
            val before = runtime.totalMemory() - runtime.freeMemory()
            val start = android.os.SystemClock.elapsedRealtime()
            val parsed = (Fb2Importer.importText(xml, "long.fb2") as ImportResult.Success).document
            val parsedAt = android.os.SystemClock.elapsedRealtime()
            val id = UserRepository(app, UserDatabase(app, name)).use { repo ->
                val id = (repo.admitImport(parsed, DocumentSourceKind.TXT) as ImportAdmission.Committed).documentId
                val persistedAt = android.os.SystemClock.elapsedRealtime()
                val (document, rows) = requireNotNull(repo.loadDocument(id))
                val reader = ReaderDocument.from(repo.toDocument(document, rows))
                assertEquals(blocks + 25, reader.paragraphs.size)
                assertEquals(text, reader.paragraphs.last().text)
                val reopenedAt = android.os.SystemClock.elapsedRealtime()
                val used = runtime.totalMemory() - runtime.freeMemory()
                println("rich_long_fb2 bytes=${xml.toByteArray().size} blocks=${rows.size} " +
                    "parse_ms=${parsedAt - start} persist_ms=${persistedAt - parsedAt} " +
                    "reopen_ms=${reopenedAt - persistedAt} heap_delta_bytes=${used - before}")
                id
            }
            val store = AppContainer(app, name, draft)
            app.installTestContainer(store)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var vm: AppViewModel
                scenario.onActivity { vm = ViewModelProvider(it)[AppViewModel::class.java] }
                compose.waitUntil(20_000) { vm.importDraftRestored }
                compose.runOnIdle { vm.openDocument(id) }
                compose.waitUntil(20_000) { vm.reader?.readerDocument != null }
                compose.onNodeWithTag("reader-paragraph-0").assertIsDisplayed()
                val thread = android.os.HandlerThread("rich-frame-metrics").apply { start() }
                val frames = java.util.concurrent.ConcurrentLinkedQueue<Long>()
                val listener = android.view.Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
                    frames.add(metrics.getMetric(android.view.FrameMetrics.TOTAL_DURATION))
                }
                scenario.onActivity { it.window.addOnFrameMetricsAvailableListener(listener, android.os.Handler(thread.looper)) }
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
                println("rich_scroll_fb2 gestures=10 frames=${metrics.size} p95_ms=$p95 over_32ms=${metrics.count { it > 32_000_000 }}")
                assertTrue(store.userRepository.history().isEmpty())
            }
        } finally {
            app.restoreProductionContainer()
            app.deleteDatabase(name)
            File(app.noBackupFilesDir, draft).delete()
        }
    }

    @Test fun legacyDecorativeAnchorReopensAndUserScrollCanSaveAgain() {
        val app = ApplicationProvider.getApplicationContext<IntegrationApplication>()
        val name = "rich-decorative-reader-p1.db"
        val draft = "rich-decorative-reader-p1.json"
        val store = AppContainer(app, name, draft)
        val filler = List(60) { "Una página del texto. Continuamos leyendo." }.joinToString("\n\n")
        val source = "---\n\n```\n```\n\nEl inicio.\n\n---\n\nCapítulo siguiente.\n\n$filler\n\n---"
        val document = (MarkdownImporter.importText(source) as ImportResult.Success).document
        val blocks = document.chapters.single().blocks
        val id = store.userRepository.importDocument(document, DocumentSourceKind.TXT)
        app.installTestContainer(store)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var vm: AppViewModel
                scenario.onActivity { vm = ViewModelProvider(it)[AppViewModel::class.java] }
                compose.waitUntil(20_000) { vm.importDraftRestored }
                compose.runOnIdle { vm.openDocument(id) }
                compose.waitUntil(20_000) { vm.reader?.readerDocument != null }
                compose.onNodeWithText("El inicio.").assertIsDisplayed()
                val progress = requireNotNull(store.userRepository.loadProgress(id))
                assertEquals(blocks[2].id, progress.anchorBlockId)
                compose.onNodeWithContentDescription("Back").performClick()
                compose.waitUntil(20_000) { vm.reader == null }
                SQLiteDatabase.openDatabase(app.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use {
                    it.execSQL("UPDATE reading_progress SET anchor_block_id=?, anchor_offset_utf16=0", arrayOf(blocks[3].id))
                }
                scenario.recreate()
                scenario.onActivity { vm = ViewModelProvider(it)[AppViewModel::class.java] }
                compose.waitUntil(20_000) { vm.importDraftRestored }
                compose.runOnIdle { if (vm.reader == null) vm.openDocument(id) }
                compose.waitUntil(20_000) { vm.reader?.let { it.readerDocument != null && it.pendingAnchor == null } == true }
                compose.onNodeWithText("Capítulo siguiente.").assertIsDisplayed()
                compose.onNodeWithTag("reader-list").performTouchInput { swipeUp(durationMillis = 350) }
                compose.waitUntil(20_000) {
                    store.userRepository.loadProgress(id)?.let { saved ->
                        saved.readerLifetimeOrdinal > progress.readerLifetimeOrdinal &&
                            blocks.any { it.id == saved.anchorBlockId && it.text.isNotBlank() }
                    } == true
                }
                assertTrue(store.userRepository.history().isEmpty())
            }
        } finally {
            app.restoreProductionContainer()
            app.deleteDatabase(name)
            File(app.noBackupFilesDir, draft).delete()
        }
    }

    @Test fun brokenEpubKeepsPreviousDraftAndNeverAddsLibraryRow() {
        val app = ApplicationProvider.getApplicationContext<IntegrationApplication>()
        val name = "rich-epub-failure.db"
        val draft = "rich-epub-failure.json"
        val store = AppContainer(app, name, draft)
        val good = File.createTempFile("reader-retained", ".txt", app.cacheDir).apply { writeText(Visible) }
        val invalid = listOf(fixtureEpub(app, false, broken = "missing"), fixtureEpub(app, true, broken = "unreadable"))
        app.installTestContainer(store)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var vm: AppViewModel
                scenario.onActivity { vm = ViewModelProvider(it)[AppViewModel::class.java] }
                compose.waitUntil(20_000) { vm.importDraftRestored }
                compose.runOnIdle { vm.finishPickerResult(Uri.fromFile(good)) }
                compose.waitUntil(20_000) { vm.importPreview is ImportPreview.Ready }
                val original = vm.importDraft
                for (file in invalid) {
                    val priorMessage = vm.message
                    compose.runOnIdle {
                        vm.finishPickerResult(Uri.fromFile(file))
                        vm.confirmReplaceWithPendingFile()
                    }
                    compose.waitUntil(20_000) { vm.message != null && vm.message != priorMessage && vm.importPreview is ImportPreview.Ready }
                    assertEquals(original, vm.importDraft)
                    assertTrue(store.userRepository.listLibrary().isEmpty())
                }
            }
        } finally {
            app.restoreProductionContainer()
            invalid.forEach(File::delete)
            good.delete()
            app.deleteDatabase(name)
            File(app.noBackupFilesDir, draft).delete()
        }
    }

    @Test fun structuralMarkdownRoundTripsDraftAndRestoresDeletedIdentityAndAnchors() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val name = "rich-structural-p1.db"
        val draftFile = "rich-structural-p1.json"
        val source = "---\n\n```\n```\n\nÉl ![](cover.png)[](page)***comió*** café 🧉.\n\n---\n\n```\n```\n\nSegundo.\n\n---"
        fun parse(text: String) = (MarkdownImporter.importText(text) as ImportResult.Success).document
        val document = parse(source)
        val blocks = document.chapters.single().blocks
        assertEquals(listOf("", "", Visible, "", "", "Segundo.", ""), blocks.map { it.text })
        val snapshot = ImportDraft(DocumentSourceKind.TXT, "structural.md", document.title, source, document, false).toSnapshot()
        val drafts = ImportDraftStore(app, draftFile)
        try {
            assertTrue(drafts.save(snapshot) is ImportDraftStore.SaveResult.Saved)
            val restored = ((drafts.load() as ImportDraftStore.LoadResult.Loaded).snapshot.toDraft() as DraftRestore.Restored).draft
            assertNull(importProblem(requireNotNull(restored.original)))
            assertEquals(blocks, restored.original!!.chapters.single().blocks)
            val helper = UserDatabase(app, name)
            UserRepository(app, helper).use { repo ->
                val id = (repo.admitImport(document, DocumentSourceKind.TXT) as ImportAdmission.Committed).documentId
                val initial = requireNotNull(repo.loadDocument(id))
                assertEquals(blocks, repo.toDocument(initial.first, initial.second).chapters.single().blocks)
                val first = blocks[2]
                val second = blocks[5]
                val lifetime = repo.beginReaderLifetime(id)
                repo.saveProgress(id, first.id, 3, lifetime, 1)
                for ((decoration, expected) in listOf(blocks[0] to first, blocks[1] to first,
                    blocks[3] to second, blocks[4] to second, blocks[6] to second)) {
                    helper.writableDatabase.execSQL("UPDATE reading_progress SET anchor_block_id=?, anchor_offset_utf16=0",
                        arrayOf(decoration.id))
                    assertEquals(ProgressRestore.SafePosition(expected.id), repo.restoreProgress(id))
                }
                repo.saveProgress(id, second.id, 0, lifetime, 2)
                val progress = repo.loadProgress(id)
                assertEquals(UserRepository.DeleteResult.Deleted, repo.deleteDocument(id))
                assertTrue(repo.admitImport(parse(source.replace("***comió***", "comió")), DocumentSourceKind.TXT) is ImportAdmission.Committed)
                assertTrue(repo.admitImport(parse(source.replace("Segundo.", "Cambio.")), DocumentSourceKind.TXT) is ImportAdmission.Committed)
                val duplicate = repo.admitImport(document, DocumentSourceKind.TXT) as ImportAdmission.Duplicate
                assertEquals(id, repo.confirmImportDuplicate(duplicate, resetPosition = false, restorationDocument = document))
                val after = requireNotNull(repo.loadDocument(id))
                assertEquals(initial.first.contentHash, after.first.contentHash)
                assertEquals(initial.second, after.second)
                assertEquals(progress, repo.loadProgress(id))
                assertEquals(blocks, repo.toDocument(after.first, after.second).chapters.single().blocks)
                val reset = repo.admitImport(document, DocumentSourceKind.TXT) as ImportAdmission.Duplicate
                repo.confirmImportDuplicate(reset, resetPosition = true)
                assertEquals(first.id, repo.loadProgress(id)?.anchorBlockId)
            }
        } finally {
            app.deleteDatabase(name)
            File(app.noBackupFilesDir, draftFile).delete()
        }
    }

    private fun fixtureEpub(context: Context, modern: Boolean, extended: Boolean = false, broken: String? = null): File {
        val file = File.createTempFile("rich-epub-", ".epub", context.cacheDir)
        val mime = "application/epub+zip".toByteArray()
        val navigation = if (modern) """<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>"""
            else """<item id="nav" href="toc.ncx" media-type="application/x-dtbncx+xml"/>"""
        val padding = if (extended) "<p>Una línea de separación entre las páginas del libro.</p>".repeat(35) else ""
        val entries = linkedMapOf(
            "META-INF/container.xml" to """<container xmlns="urn:oasis:names:tc:opendocument:xmlns:container" version="1.0"><rootfiles><rootfile full-path="OPS/book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""",
            "OPS/book.opf" to """<package xmlns="http://www.idpf.org/2007/opf" version="${if (modern) "3.0" else "2.0"}" unique-identifier="id"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Libro</dc:title><dc:identifier id="id">synthetic-$modern</dc:identifier><dc:language>es</dc:language><dc:creator>Ana</dc:creator></metadata><manifest>$navigation<item id="one" href="text/one.xhtml" media-type="application/xhtml+xml"/><item id="two" href="text/two.xhtml" media-type="application/xhtml+xml"/></manifest><spine toc="nav"><itemref idref="one"/><itemref idref="two"/></spine></package>""",
            "OPS/text/one.xhtml" to """<html xmlns="http://www.w3.org/1999/xhtml"><body><h1 id="one">Capítulo</h1><img src="https://invalid.example/ignored.png" alt=""/><p>Él <strong><em>comió </em></strong><u>café</u> 🧉.</p>$padding</body></html>""".replace("comió </em></strong>", "comió</em></strong> "),
            "OPS/text/two.xhtml" to """<html xmlns="http://www.w3.org/1999/xhtml"><body>${if (extended) "<hr id='two'/>" else ""}<h1${if (extended) "" else " id='two'"}>Segundo</h1><p>Otra página.</p>$padding</body></html>""",
        )
        if (modern) entries["OPS/nav.xhtml"] = """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><body><nav epub:type="toc"><ol><li><a href="text/one.xhtml#one">Capítulo</a></li><li><a href="text/two.xhtml#two">Segundo</a></li></ol></nav></body></html>"""
        else entries["OPS/toc.ncx"] = """<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1"><head/><docTitle><text>Libro</text></docTitle><navMap><navPoint id="one" playOrder="1"><navLabel><text>Capítulo</text></navLabel><content src="text/one.xhtml#one"/></navPoint><navPoint id="two" playOrder="2"><navLabel><text>Segundo</text></navLabel><content src="text/two.xhtml#two"/></navPoint></navMap></ncx>"""
        when (broken) {
            "missing" -> entries.remove("OPS/text/two.xhtml")
            "unreadable" -> entries["OPS/text/two.xhtml"] = "\u0000"
        }
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mime.size.toLong()
                crc = java.util.zip.CRC32().apply { update(mime) }.value
            })
            zip.write(mime)
            zip.closeEntry()
            entries.forEach { (name, body) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(body.toByteArray())
                zip.closeEntry()
            }
        }
        return file
    }

    private companion object {
        const val Visible = "Él comió café 🧉."
        const val Markdown = "# Capítulo\n\nÉl ***comió*** café 🧉."
        const val Fb2 = """<FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0"><description><title-info><book-title>Libro</book-title><author><first-name>Ana</first-name></author><lang>es</lang></title-info></description><body><section><title><p>Capítulo</p></title><p>Él <strong><emphasis>comió</emphasis></strong> café 🧉.</p></section></body></FictionBook>"""
    }
}
