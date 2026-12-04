package net.awkay.spanishreader.integration

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.poc05a.document.EncodingKind
import net.awkay.spanishreader.poc05a.document.ImportLimits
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
import java.io.File

/**
 * Roundtrip and failure behaviour of the saved import draft.
 *
 * These run on the real Android filesystem because [android.util.AtomicFile] rollback is
 * the property under test; a fake filesystem would not prove it.
 */
@RunWith(AndroidJUnit4::class)
class ImportDraftStoreTest {
    private lateinit var context: Context
    private lateinit var fileName: String
    private lateinit var store: ImportDraftStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        fileName = "draft-store-test-${counter++}.json"
        File(context.noBackupFilesDir, fileName).delete()
        store = ImportDraftStore(context, fileName)
    }

    @After
    fun tearDown() {
        File(context.noBackupFilesDir, fileName).delete()
    }

    private fun paste(text: String, title: String = "", suggested: Boolean = true) = ImportDraftSnapshot(
        sourceKind = DocumentSourceKind.PASTE,
        sourceName = PASTE_SOURCE_NAME,
        title = title,
        text = text,
        titleIsSuggested = suggested,
    )

    private fun loaded(): ImportDraftSnapshot {
        val result = store.load()
        assertTrue("expected a loaded snapshot, was $result", result is ImportDraftStore.LoadResult.Loaded)
        return (result as ImportDraftStore.LoadResult.Loaded).snapshot
    }

    private fun txtSnapshot(bytes: ByteArray, name: String = "cuento.txt"): Pair<ImportDraftSnapshot, net.awkay.spanishreader.poc05a.document.Document> {
        val document = (TxtImporter.importBytes(bytes, name, null) as ImportResult.Success).document
        val draft = ImportDraft(
            sourceKind = DocumentSourceKind.TXT,
            sourceName = name,
            title = document.title,
            text = document.sourceText,
            original = document,
            titleIsSuggested = false,
        )
        return draft.toSnapshot() to document
    }

    @Test
    fun missingSnapshotIsReportedAsMissing() {
        assertEquals(ImportDraftStore.LoadResult.Missing, store.load())
    }

    @Test
    fun pasteDraftRoundTripsExactly() {
        val snapshot = paste("Ayer comió una manzana.\r\n\r\nEl café estaba frío.", title = "Mi título")
        assertEquals(ImportDraftStore.SaveResult.Saved, store.save(snapshot))

        val restored = loaded()
        assertEquals(snapshot, restored)
        // No normalization: CRLF, accents and interior spacing survive byte for byte.
        assertTrue(restored.text.contains("\r\n"))
        assertTrue(restored.text.contains("café"))
        assertEquals("Mi título", restored.title)
        assertTrue(restored.titleIsSuggested)
    }

    @Test
    fun nonBmpAndOriginalLineEndingsSurvive() {
        val text = "Emoji 😀 y otra línea\ncon salto LF.\n\nPárrafo final."
        assertEquals(ImportDraftStore.SaveResult.Saved, store.save(paste(text)))
        assertEquals(text, loaded().text)
    }

    @Test
    fun titleSuggestionFlagIsPreserved() {
        store.save(paste("Texto", title = "Manual", suggested = false))
        assertFalse(loaded().titleIsSuggested)

        store.save(paste("Texto", title = "Sugerido", suggested = true))
        assertTrue(loaded().titleIsSuggested)
    }

    @Test
    fun untouchedTxtKeepsItsDecodeProvenance() {
        // UTF-8 with BOM plus accents: encoding, BOM flag and source identity must survive.
        val bytes = "\uFEFFEl niño comió una manzana.".toByteArray(Charsets.UTF_8)
        val (snapshot, original) = txtSnapshot(bytes)
        assertEquals(ImportDraftStore.SaveResult.Saved, store.save(snapshot))

        val restored = loaded()
        val stored = restored.original
        assertNotNull("the TXT provenance must be restored", stored)
        assertEquals(EncodingKind.UTF_8, stored!!.encoding)
        assertTrue(stored.hadBom)
        assertFalse(stored.ambiguousEncoding)
        assertEquals("cuento.txt", stored.source.name)
        assertEquals(original.sourceText, stored.sourceText)

        // And the reconstructed Document matches the one that was live.
        val draft = restored.toDraft()
        assertTrue("the TXT provenance must rebuild", draft is DraftRestore.Restored)
        val rebuilt = (draft as DraftRestore.Restored).draft.original!!
        assertEquals(original.sourceText, rebuilt.sourceText)
        assertEquals(original.encoding, rebuilt.encoding)
        assertEquals(original.hadBom, rebuilt.hadBom)
        assertEquals(original.chapters.flatMap { it.blocks }.map { it.text },
            rebuilt.chapters.flatMap { it.blocks }.map { it.text })
    }

    @Test
    fun windows1252FallbackProvenanceSurvives() {
        val bytes = "El ni\u00f1o comió.".toByteArray(Charsets.ISO_8859_1)
        val document = (TxtImporter.importBytes(
            bytes, "latin.txt", null,
            policy = net.awkay.spanishreader.poc05a.document.EncodingPolicy.WINDOWS_1252_FALLBACK,
        ) as ImportResult.Success).document
        val snapshot = ImportDraft(
            sourceKind = DocumentSourceKind.TXT,
            sourceName = "latin.txt",
            title = document.title,
            text = document.sourceText,
            original = document,
            titleIsSuggested = false,
        ).toSnapshot()

        assertEquals(ImportDraftStore.SaveResult.Saved, store.save(snapshot))
        val stored = loaded().original!!
        assertEquals(EncodingKind.WINDOWS_1252, stored.encoding)
        assertTrue(stored.ambiguousEncoding)
        assertTrue(stored.warnings.any { it.code == "WINDOWS_1252_FALLBACK" })
    }

    @Test
    fun editedTxtKeepsProvenanceAndTheEditedText() {
        val bytes = "\uFEFFTexto original.".toByteArray(Charsets.UTF_8)
        val (snapshot, _) = txtSnapshot(bytes)
        val edited = snapshot.copy(text = "Texto editado: ñandú.")
        assertEquals(ImportDraftStore.SaveResult.Saved, store.save(edited))

        val restored = loaded()
        assertEquals("Texto editado: ñandú.", restored.text)
        assertTrue("BOM fact must be preserved", restored.original!!.hadBom)
        assertEquals(EncodingKind.UTF_8, restored.original!!.encoding)
    }

    @Test
    fun clearingRemovesTheSnapshot() {
        store.save(paste("Algo"))
        assertEquals(ImportDraftStore.SaveResult.Saved, store.clear())
        assertEquals(ImportDraftStore.LoadResult.Missing, store.load())
        // Clearing twice is still the desired state.
        assertEquals(ImportDraftStore.SaveResult.Saved, store.clear())
        assertEquals(ImportDraftStore.LoadResult.Missing, store.load())
    }

    @Test
    fun anEmptyDraftSnapshotIsReportedEmpty() {
        assertTrue(paste("", "").isEmpty)
        assertFalse(paste("", "Sólo título").isEmpty)
        assertFalse(paste("Sólo texto").isEmpty)
    }

    @Test
    fun aCorruptFileIsReportedAndNeverSilentlyReplaced() {
        val file = File(context.noBackupFilesDir, fileName)
        file.writeText("{ this is not json")

        val result = store.load()
        assertTrue("corrupt must not look like missing", result is ImportDraftStore.LoadResult.Corrupt)
        // The bytes are untouched: the store never rewrites what it could not read.
        assertEquals("{ this is not json", file.readText())
    }

    @Test
    fun anUnsupportedVersionIsRejected() {
        val file = File(context.noBackupFilesDir, fileName)
        file.writeText("""{"version":99,"sourceKind":"PASTE","sourceName":"x","title":"t","text":"b","titleIsSuggested":true}""")
        val result = store.load()
        assertTrue(result is ImportDraftStore.LoadResult.Corrupt)
        assertTrue((result as ImportDraftStore.LoadResult.Corrupt).reason.contains("version", ignoreCase = true))
    }

    @Test
    fun oversizedTextIsRejectedRatherThanTruncated() {
        val limits = ImportLimits()
        // One char over the parser's own limit: the snapshot must refuse it, not trim it.
        val tooLong = "a".repeat(limits.maxChars + 1)
        val result = store.save(paste(tooLong))
        assertTrue("an oversized draft must fail explicitly", result is ImportDraftStore.SaveResult.Failed)

        // Nothing was written, so no partially valid draft exists.
        assertEquals(ImportDraftStore.LoadResult.Missing, store.load())
    }

    @Test
    fun aFailedWriteKeepsThePreviousSnapshot() {
        val good = paste("Borrador bueno")
        assertEquals(ImportDraftStore.SaveResult.Saved, store.save(good))

        // Deterministic failure through the store's own hook, not filesystem permissions.
        store.beforeWriteForTest = { throw java.io.IOException("simulated write failure") }
        val result = store.save(paste("Nuevo"))
        store.beforeWriteForTest = null

        assertTrue("a failed write must be reported", result is ImportDraftStore.SaveResult.Failed)
        // The previous snapshot is still exactly what it was: AtomicFile rolled back.
        assertEquals(good, loaded())
    }

    @Test
    fun aFailedClearIsReportedAndKeepsTheSnapshot() {
        val good = paste("Borrador que debe sobrevivir")
        assertEquals(ImportDraftStore.SaveResult.Saved, store.save(good))

        store.beforeWriteForTest = { throw java.io.IOException("simulated clear failure") }
        val result = store.clear()
        store.beforeWriteForTest = null

        assertTrue(result is ImportDraftStore.SaveResult.Failed)
        assertEquals("a failed clear must not lose the draft", good, loaded())
    }

    @Test
    fun aDraftAtTheExactTextLimitIsAccepted() {
        val limits = ImportLimits()
        val atLimit = "a".repeat(limits.maxChars)
        assertEquals(ImportDraftStore.SaveResult.Saved, store.save(paste(atLimit)))
        assertEquals(atLimit, loaded().text)
    }


    /** R03: a failed write after startWrite rolls back to the previous snapshot. */
    @Test
    fun aFailureAfterStartWriteRollsBackToThePreviousSnapshot() {
        val good = paste("Borrador anterior")
        assertEquals(ImportDraftStore.SaveResult.Saved, store.save(good))

        store.afterStartWriteForTest = { throw java.io.IOException("simulated failure after startWrite") }
        val result = store.save(paste("Borrador nuevo"))
        store.afterStartWriteForTest = null

        assertTrue("the write must fail", result is ImportDraftStore.SaveResult.Failed)
        // The failed attempt must not leave its bytes, and the old snapshot must survive.
        assertEquals(good, loaded())
    }

    /**
     * R03: verification compares real bytes, not length.
     *
     * The seam runs *after* the write and before the readback, restoring the previous
     * payload of exactly the same length. A length-only check would accept this; the
     * exact-content check must report a failure and keep the original snapshot.
     */
    @Test
    fun aSameSizeFailedReplacementIsDetectedAtVerification() {
        val original = paste("AAAA")
        val replacement = paste("BBBB")
        assertEquals(ImportDraftStore.SaveResult.Saved, store.save(original))

        val file = java.io.File(context.noBackupFilesDir, fileName)
        val originalBytes = file.readBytes()
        // The replacement encodes to the same size, so only content comparison can tell.
        val replacementBytes = encodeForTest(replacement)
        assertEquals(
            "fixture must produce a same-size replacement",
            originalBytes.size,
            replacementBytes.size,
        )

        store.beforeVerifyForTest = {
            // Simulate a failed replace: the file still holds the old bytes.
            file.writeBytes(originalBytes)
        }
        val result = store.save(replacement)
        store.beforeVerifyForTest = null

        assertTrue(
            "a same-size stale file must be detected as a failed write, was $result",
            result is ImportDraftStore.SaveResult.Failed,
        )
        assertEquals("the original snapshot must survive", original, loaded())
    }

    /** R03: reading an oversized file fails without allocating past the bound. */
    @Test
    fun anOversizedFileIsRejectedByBoundedRead() {
        val file = java.io.File(context.noBackupFilesDir, fileName)
        // Write MAX + 1 bytes directly, bypassing save()'s own bound.
        java.io.FileOutputStream(file).use { out ->
            out.write(ByteArray(ImportDraftStore.MAX_FILE_BYTES + 1) { 'x'.code.toByte() })
        }
        val result = store.load()
        assertTrue("an oversized file must be reported, was $result", result is ImportDraftStore.LoadResult.Corrupt)
    }

    /** R03: a snapshot whose base file is gone but backup exists is recovered. */
    @Test
    fun aBackupOnlySnapshotIsRecovered() {
        assertEquals(ImportDraftStore.SaveResult.Saved, store.save(paste("Recuperable")))
        val file = java.io.File(context.noBackupFilesDir, fileName)
        val backup = java.io.File(file.path + ".bak")

        // Move the base to the backup name, which is exactly AtomicFile's recovery shape.
        assertTrue(file.renameTo(backup))
        assertFalse("the base file must be absent for this test", file.exists())
        assertTrue("the backup must exist", backup.exists())

        val result = store.load()
        assertTrue("backup-only snapshots must be recovered, was $result", result is ImportDraftStore.LoadResult.Loaded)
        assertEquals("Recuperable", (result as ImportDraftStore.LoadResult.Loaded).snapshot.text)
    }

    /** R03: clear confirms both files are gone before reporting success. */
    @Test
    fun clearConfirmsBothRecoverableFilesAreRemoved() {
        assertEquals(ImportDraftStore.SaveResult.Saved, store.save(paste("Algo")))
        val file = java.io.File(context.noBackupFilesDir, fileName)
        val backup = java.io.File(file.path + ".bak")
        // Leave a backup behind as well, so a delete that only removes the base fails.
        file.copyTo(backup, overwrite = true)

        val result = store.clear()
        if (result is ImportDraftStore.SaveResult.Saved) {
            assertFalse("the base file must be gone", file.exists())
            assertFalse("the backup must be gone", backup.exists())
        }
    }

    /** Encodes a snapshot through a throwaway store file, for size comparison only. */
    private fun encodeForTest(snapshot: ImportDraftSnapshot): ByteArray {
        val probeName = "draft-probe-${counter++}.json"
        val probe = ImportDraftStore(context, probeName)
        assertEquals(ImportDraftStore.SaveResult.Saved, probe.save(snapshot))
        val bytes = java.io.File(context.noBackupFilesDir, probeName).readBytes()
        java.io.File(context.noBackupFilesDir, probeName).delete()
        return bytes
    }

    private companion object {
        var counter = 0
    }
}
