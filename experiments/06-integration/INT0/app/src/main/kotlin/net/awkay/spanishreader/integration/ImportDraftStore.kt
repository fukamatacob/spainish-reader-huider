package net.awkay.spanishreader.integration

import net.awkay.spanishreader.poc05a.document.MarkdownImporter
import net.awkay.spanishreader.poc05a.document.Fb2Importer
import net.awkay.spanishreader.poc05a.document.RichDocumentPayload
import android.content.Context
import android.util.AtomicFile
import android.util.JsonReader
import android.util.JsonWriter
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.poc05a.document.Document
import net.awkay.spanishreader.poc05a.document.DocumentSource
import net.awkay.spanishreader.poc05a.document.EncodingKind
import net.awkay.spanishreader.poc05a.document.ImportLimits
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.ImportWarning
import net.awkay.spanishreader.poc05a.document.SourceKind
import net.awkay.spanishreader.poc05a.document.TxtImporter
import java.io.File
import java.io.IOException
import java.io.StringWriter

/**
 * The one saved import-draft snapshot.
 *
 * It deliberately does not use SharedPreferences, a Bundle, the cache directory or the
 * User DB: a draft is user-authored text that must survive process death but is not a
 * document until the user commits it. It lives in `noBackupFilesDir`, so it is never
 * uploaded to cloud backup.
 *
 * The file is a small versioned JSON record written through [AtomicFile], which is what
 * gives rollback on a failed write: a half-written snapshot never replaces the previous
 * good one. Text is stored as JSON strings, so UTF-16 code units, accents, emoji and
 * original line endings survive unchanged; nothing is normalized.
 *
 * For a TXT draft only the decoded source text and its decode provenance are stored. The
 * original [Document] is reconstructed with [TxtImporter], exactly as the live editor
 * does, so no chapters or blocks are duplicated into the file and no parser is added.
 */
class ImportDraftStore(
    context: Context,
    /**
     * Test-only file name override. Production always uses [FILE_NAME]; instrumentation
     * isolates its snapshot so a real user draft is never touched.
     */
    fileName: String = FILE_NAME,
) {
    private val file = File(context.applicationContext.noBackupFilesDir, fileName)
    private val atomicFile = AtomicFile(file)

    /**
     * Test-only hook, run inside [save] and [clear] before the filesystem call.
     *
     * Throwing produces a deterministic write failure so the rollback and retry contract
     * can be proven without depending on filesystem permissions. Production never sets it.
     */
    internal var beforeWriteForTest: (() -> Unit)? = null

    /** Runs after [AtomicFile.startWrite] and before any bytes are written. */
    internal var afterStartWriteForTest: (() -> Unit)? = null

    /** Runs after [AtomicFile.finishWrite] and before the readback verification. */
    internal var beforeVerifyForTest: (() -> Unit)? = null

    /** Runs at the start of [load], so a test can hold a restore open deterministically. */
    internal var beforeLoadForTest: (() -> Unit)? = null

    /** What was found on disk. */
    sealed interface LoadResult {
        /** No snapshot exists. */
        data object Missing : LoadResult

        /** A snapshot was read and fully validated. */
        data class Loaded(val snapshot: ImportDraftSnapshot) : LoadResult

        /** The file exists but cannot be trusted; it is left untouched. */
        data class Corrupt(val reason: String) : LoadResult

        /** Reading failed for an environmental reason (permissions, storage). */
        data class Failed(val reason: String) : LoadResult
    }

    /** Outcome of a save attempt. */
    sealed interface SaveResult {
        data object Saved : SaveResult
        data class Failed(val reason: String) : SaveResult
    }

    /**
     * Reads the snapshot without ever modifying the file.
     *
     * A corrupt or oversized record is reported as such rather than treated as "no
     * draft": silently discarding a user's text would be worse than an explicit error.
     */
    fun load(): LoadResult {
        beforeLoadForTest?.invoke()
        // No `file.exists()` precheck: AtomicFile.openRead() is what restores a backup
        // when the base file is missing, so checking the base file first would skip the
        // recovery path and report "missing" for a recoverable snapshot.
        val bytes = try {
            readBounded()
        } catch (error: IOException) {
            return if (!hasAnySnapshotFile()) {
                LoadResult.Missing
            } else {
                LoadResult.Failed(error.message ?: "Could not read the saved draft")
            }
        } ?: return if (hasAnySnapshotFile()) {
            LoadResult.Corrupt("Saved draft is larger than the supported limit")
        } else {
            LoadResult.Missing
        }

        return try {
            LoadResult.Loaded(decode(String(bytes, Charsets.UTF_8)))
        } catch (error: Exception) {
            LoadResult.Corrupt(error.message ?: "Saved draft is not readable")
        }
    }

    /**
     * Reads at most [MAX_FILE_BYTES] bytes, through [AtomicFile] so a backup is restored
     * first. Returns null when the file exceeds the bound; the caller must never allocate
     * an arbitrarily large buffer for a file it has not bounded.
     */
    private fun readBounded(): ByteArray? = atomicFile.openRead().use { input ->
        val buffer = ByteArray(MAX_FILE_BYTES + 1)
        var read = 0
        while (read < buffer.size) {
            val count = input.read(buffer, read, buffer.size - read)
            if (count < 0) break
            read += count
        }
        if (read > MAX_FILE_BYTES) null else buffer.copyOf(read)
    }

    /** True when either the base file or AtomicFile's backup exists. */
    private fun hasAnySnapshotFile(): Boolean = file.exists() || backupFile().exists()

    /** AtomicFile's recoverable backup file. */
    private fun backupFile(): File = File(file.path + ".bak")

    /**
     * Writes the snapshot atomically.
     *
     * On failure [AtomicFile] rolls back, so the previous snapshot stays readable. The
     * draft text is never truncated to fit: an oversized value is rejected instead.
     */
    fun save(snapshot: ImportDraftSnapshot): SaveResult {
        // Reject before allocation, in the same currency the parser uses. Truncating a
        // user's text to fit would be silent data loss, so an oversized draft fails.
        val limits = ImportLimits()
        if (snapshot.text.length > limits.maxChars) {
            return SaveResult.Failed(
                "Draft text is ${snapshot.text.length} characters; limit is ${limits.maxChars}",
            )
        }
        if (snapshot.original != null && snapshot.original.sourceText.length > limits.maxChars) {
            return SaveResult.Failed(
                "Draft source is ${snapshot.original.sourceText.length} characters; limit is ${limits.maxChars}",
            )
        }
        val payload = try {
            encode(snapshot).toByteArray(Charsets.UTF_8)
        } catch (error: Exception) {
            return SaveResult.Failed(error.message ?: "Could not encode the draft")
        }
        if (payload.size > MAX_FILE_BYTES) {
            return SaveResult.Failed(
                "Draft is too large to save (${payload.size} bytes; limit is $MAX_FILE_BYTES)",
            )
        }
        var stream: java.io.FileOutputStream? = null
        return try {
            beforeWriteForTest?.invoke()
            stream = atomicFile.startWrite()
            afterStartWriteForTest?.invoke()
            stream.write(payload)
            atomicFile.finishWrite(stream)
            // AtomicFile.finishWrite does not surface a failed replace, so confirm the
            // snapshot really landed by reading it back and comparing the exact bytes.
            // A length-only check would accept a same-size corrupted replacement.
            beforeVerifyForTest?.invoke()
            val written = readBounded()
            if (written == null || !written.contentEquals(payload)) {
                SaveResult.Failed("The saved draft could not be verified after writing")
            } else {
                SaveResult.Saved
            }
        } catch (error: Exception) {
            stream?.let { atomicFile.failWrite(it) }
            SaveResult.Failed(error.message ?: "Could not write the saved draft")
        }
    }

    /**
     * Removes the snapshot and confirms both recoverable files are gone.
     *
     * A missing file is already the desired state. Reporting success without confirming
     * the delete would let a stale draft be restored later.
     */
    fun clear(): SaveResult = try {
        beforeWriteForTest?.invoke()
        atomicFile.delete()
        if (hasAnySnapshotFile()) {
            SaveResult.Failed("The saved draft could not be removed")
        } else {
            SaveResult.Saved
        }
    } catch (error: Exception) {
        SaveResult.Failed(error.message ?: "Could not clear the saved draft")
    }

    // ------------------------------------------------------------- encoding

    private fun encode(snapshot: ImportDraftSnapshot): String {
        val out = StringWriter()
        JsonWriter(out).use { writer ->
            writer.beginObject()
            writer.name("version").value(VERSION.toLong())
            writer.name("sourceKind").value(snapshot.sourceKind.name)
            writer.name("sourceName").value(snapshot.sourceName)
            writer.name("title").value(snapshot.title)
            writer.name("text").value(snapshot.text)
            writer.name("titleIsSuggested").value(snapshot.titleIsSuggested)
            snapshot.original?.let { original ->
                writer.name("original").beginObject()
                writer.name("title").value(original.title)
                writer.name("sourceText").value(original.sourceText)
                writer.name("sourceName").value(original.source.name)
                writer.name("sourceKind").value(original.source.kind.name)
                original.source.mimeType?.let { writer.name("mimeType").value(it) }
                writer.name("encoding").value(original.encoding.name)
                writer.name("hadBom").value(original.hadBom)
                writer.name("ambiguousEncoding").value(original.ambiguousEncoding)
                original.bookPayload?.let { writer.name("bookPayload").value(it) }
                writer.name("warnings").beginArray()
                original.warnings.forEach { warning ->
                    writer.beginObject()
                    writer.name("code").value(warning.code)
                    writer.name("message").value(warning.message)
                    warning.sourceStartUtf16?.let { writer.name("sourceStartUtf16").value(it.toLong()) }
                    writer.endObject()
                }
                writer.endArray()
                writer.endObject()
            }
            writer.endObject()
        }
        return out.toString()
    }

    private fun decode(json: String): ImportDraftSnapshot {
        JsonReader(java.io.StringReader(json)).use { reader ->
            reader.beginObject()
            var version = -1
            var sourceKind: DocumentSourceKind? = null
            var sourceName: String? = null
            var title: String? = null
            var text: String? = null
            var titleIsSuggested = true
            var original: OriginalDraft? = null

            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "version" -> version = reader.nextInt()
                    "sourceKind" -> sourceKind = readEnum(reader.nextString(), DocumentSourceKind.entries)
                    "sourceName" -> sourceName = reader.nextString()
                    "title" -> title = reader.nextString()
                    "text" -> text = reader.nextString()
                    "titleIsSuggested" -> titleIsSuggested = reader.nextBoolean()
                    "original" -> original = readOriginal(reader)
                    else -> reader.skipValue()
                }
            }
            reader.endObject()

            if (version != VERSION) throw IOException("Unsupported draft version $version")
            val kind = sourceKind ?: throw IOException("Draft has no source kind")
            val name = sourceName ?: throw IOException("Draft has no source name")
            val draftTitle = title ?: throw IOException("Draft has no title")
            val body = text ?: throw IOException("Draft has no text")

            // Validate lengths before anything is parsed or reconstructed.
            val limits = ImportLimits()
            if (body.length > limits.maxChars) {
                throw IOException("Saved draft text is longer than the supported limit")
            }
            original?.let {
                if (it.sourceText.length > limits.maxChars) {
                    throw IOException("Saved draft source is longer than the supported limit")
                }
            }
            return ImportDraftSnapshot(
                sourceKind = kind,
                sourceName = name,
                title = draftTitle,
                text = body,
                titleIsSuggested = titleIsSuggested,
                original = original,
            )
        }
    }

    private fun readOriginal(reader: JsonReader): OriginalDraft {
        reader.beginObject()
        var title: String? = null
        var sourceText: String? = null
        var sourceName: String? = null
        var sourceKind: SourceKind = SourceKind.TEXT
        var mimeType: String? = null
        var encoding: EncodingKind = EncodingKind.UTF_8
        var hadBom = false
        var ambiguous = false
        var bookPayload: String? = null
        val warnings = mutableListOf<ImportWarning>()

        while (reader.hasNext()) {
            when (reader.nextName()) {
                "title" -> title = reader.nextString()
                "sourceText" -> sourceText = reader.nextString()
                "sourceName" -> sourceName = reader.nextString()
                "sourceKind" -> sourceKind = readEnum(reader.nextString(), SourceKind.entries)
                "mimeType" -> mimeType = reader.nextString()
                "encoding" -> encoding = readEnum(reader.nextString(), EncodingKind.entries)
                "hadBom" -> hadBom = reader.nextBoolean()
                "ambiguousEncoding" -> ambiguous = reader.nextBoolean()
                "bookPayload" -> bookPayload = reader.nextString()
                "warnings" -> {
                    reader.beginArray()
                    while (reader.hasNext()) {
                        reader.beginObject()
                        var code: String? = null
                        var message = ""
                        var start: Int? = null
                        while (reader.hasNext()) {
                            when (reader.nextName()) {
                                "code" -> code = reader.nextString()
                                "message" -> message = reader.nextString()
                                "sourceStartUtf16" -> start = reader.nextInt()
                                else -> reader.skipValue()
                            }
                        }
                        reader.endObject()
                        warnings += ImportWarning(
                            code = code ?: throw IOException("Draft warning has no code"),
                            message = message,
                            sourceStartUtf16 = start,
                        )
                    }
                    reader.endArray()
                }
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        return OriginalDraft(
            title = title ?: throw IOException("Draft original has no title"),
            sourceText = sourceText ?: throw IOException("Draft original has no source text"),
            source = DocumentSource(
                name = sourceName ?: throw IOException("Draft original has no source name"),
                kind = sourceKind,
                mimeType = mimeType,
            ),
            encoding = encoding,
            hadBom = hadBom,
            ambiguousEncoding = ambiguous,
            warnings = warnings,
            bookPayload = bookPayload,
        )
    }

    private fun <T : Enum<T>> readEnum(value: String, values: List<T>): T =
        values.firstOrNull { it.name == value }
            ?: throw IOException("Unknown draft value '$value'")

    companion object {
        /** Current snapshot format. A different version is rejected, never guessed. */
        const val VERSION: Int = 1

        /** Production snapshot file. */
        const val FILE_NAME: String = "import-draft.json"

        /** Hard bound on the encoded snapshot, well above the 2M-char draft limit. */
        const val MAX_FILE_BYTES: Int = 16 * 1024 * 1024
    }
}

/**
 * The serialized shape of a saved draft.
 *
 * [original] holds only what cannot be recomputed: the decoded source text and the facts
 * about how it was decoded. Chapters and blocks are deliberately absent; they come back
 * from [TxtImporter] when the draft is restored.
 */
data class ImportDraftSnapshot(
    val sourceKind: DocumentSourceKind,
    val sourceName: String,
    val title: String,
    val text: String,
    val titleIsSuggested: Boolean,
    val original: OriginalDraft? = null,
) {
    /** True when there is nothing worth restoring. */
    val isEmpty: Boolean get() = text.isBlank() && title.isBlank()
}

/** Decode provenance of a TXT draft, without the derived structure. */
data class OriginalDraft(
    val title: String,
    val sourceText: String,
    val source: DocumentSource,
    val encoding: EncodingKind,
    val hadBom: Boolean,
    val ambiguousEncoding: Boolean,
    val warnings: List<ImportWarning>,
    val bookPayload: String? = null,
)

/** Converts the live draft to its snapshot form. */
fun ImportDraft.toSnapshot(): ImportDraftSnapshot = ImportDraftSnapshot(
    sourceKind = sourceKind,
    sourceName = sourceName,
    title = title,
    text = text,
    titleIsSuggested = titleIsSuggested,
    original = original?.let {
        OriginalDraft(
            title = it.title,
            sourceText = it.sourceText,
            source = it.source,
            encoding = it.encoding,
            hadBom = it.hadBom,
            ambiguousEncoding = it.ambiguousEncoding,
            warnings = it.warnings,
            bookPayload = if (it.sourceKind == SourceKind.EPUB) RichDocumentPayload.encode(it, includeText = true) else null,
        )
    },
)

/**
 * Rebuilds the live draft from a snapshot.
 *
 * A TXT draft's original [Document] is reconstructed by re-parsing its decoded source
 * text, then re-labelled with the stored decode provenance. That is the same operation
 * an untouched file already goes through, so the restored draft cannot diverge from one
 * that stayed in memory. It does not re-read the URI and does not re-decode bytes.
 */
/**
 * Rebuilds the live draft, or reports why the TXT provenance could not be rebuilt.
 *
 * Failure is explicit rather than a silently null `original`: dropping provenance would
 * turn an untouched file into a re-labelled one on the next save. This is CPU work, so
 * the caller must run it off the main thread.
 */
sealed interface DraftRestore {
    data class Restored(val draft: ImportDraft) : DraftRestore
    data class Failed(val reason: String) : DraftRestore
}

fun ImportDraftSnapshot.toDraft(): DraftRestore {
    val restoredOriginal = if (original == null) {
        null
    } else {
        val stored = original
        val rebuilt = when (stored.source.kind) {
            SourceKind.MARKDOWN -> MarkdownImporter.importText(stored.sourceText, stored.source.name, stored.title)
            SourceKind.FB2 -> Fb2Importer.importText(stored.sourceText, stored.source.name)
            SourceKind.EPUB -> try {
                val payload = requireNotNull(stored.bookPayload)
                ImportResult.Success(RichDocumentPayload.decode(payload, Document(
                    stored.title, stored.source, stored.sourceText, "", emptyList(),
                    stored.encoding, stored.hadBom, stored.ambiguousEncoding, stored.warnings,
                )))
            } catch (_: Exception) {
                return DraftRestore.Failed("Saved EPUB structure could not be restored.")
            }
            else -> TxtImporter.importText(stored.sourceText, stored.source.name, stored.title)
        }
        when (val result = rebuilt) {
            is ImportResult.Success -> result.document.copy(
                source = stored.source,
                encoding = stored.encoding,
                hadBom = stored.hadBom,
                ambiguousEncoding = stored.ambiguousEncoding,
                warnings = stored.warnings,
            )
            is ImportResult.Failure ->
                return DraftRestore.Failed(result.error.message ?: "Saved TXT could not be rebuilt")
        }
    }
    return DraftRestore.Restored(
        ImportDraft(
            sourceKind = sourceKind,
            sourceName = sourceName,
            title = title,
            text = text,
            original = restoredOriginal,
            titleIsSuggested = titleIsSuggested,
        ),
    )
}
