package net.awkay.spanishreader.integration

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.LibraryItem
import net.awkay.spanishreader.integration.core.userdb.LookupEventRecord
import net.awkay.spanishreader.poc05a.document.Document
import net.awkay.spanishreader.poc05a.document.EncodingPolicy
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import net.awkay.spanishreader.poc05a.document.storedWordCount
import java.io.IOException

/** A picked file waiting for the user to confirm replacing the current draft. */
data class PendingFileImport(val uri: Uri)

/** Same bound the pre-existing TXT path enforced. */
private const val MAX_TXT_BYTES = 5 * 1024 * 1024

sealed interface Screen {
    data object Library : Screen
    data object Import : Screen
    data object History : Screen
    data object Settings : Screen
    data object Vocabulary : Screen
    data class VocabularyDetail(val lexicalUnitId: String) : Screen
    data class Reader(val documentId: String) : Screen
}

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as IntegrationApplication).container
    var screen: Screen by mutableStateOf(Screen.Library)
        private set
    var library: List<LibraryItem> by mutableStateOf(emptyList())
        private set

    /**
     * True while a Library read is in flight. Kept separate from [library] so an
     * empty list during the first load is not shown as a confirmed empty library.
     */
    var libraryLoading: Boolean by mutableStateOf(false)
        private set

    /**
     * Non-null when the last Library read failed. The list is left untouched in that
     * case, so a failed refresh never turns a populated library into "empty".
     */
    var libraryError: String? by mutableStateOf(null)
        private set

    /**
     * Owns cancellation and the generation guard for Library reads, mirroring the
     * accepted VocabularyLoader. AppViewModel only mirrors its published state.
     */
    private val libraryLoader = LibraryLoader(viewModelScope) {
        withContext(Dispatchers.IO) { container.userRepository.listLibrary() }
    }
    var history: List<LookupEventRecord> by mutableStateOf(emptyList())
        private set
    var reader: ReaderController? by mutableStateOf(null)
        private set
    var busy: Boolean by mutableStateOf(false)
        private set
    var message: String? by mutableStateOf(null)
        private set
    var keyConfigured: Boolean by mutableStateOf(false)
        private set

    /**
     * The one source of the current display preference. ReaderScreen receives it as
     * state and reports user selections back here, so there is no competing per-document
     * `remember` and no second copy to drift.
     */
    var readingPreferences: ReadingPreferences by mutableStateOf(
        container.readingPreferences.load(),
    )
        private set

    /**
     * Applies a user selection and persists it. The two values are independent: changing
     * the mode never rewrites the retained intensity, and vice versa.
     */
    fun setReadingMode(mode: ReadingMode) {
        if (readingPreferences.mode == mode) return
        val next = readingPreferences.copy(mode = mode)
        readingPreferences = next
        container.readingPreferences.save(next)
    }

    fun setMarkingIntensity(intensity: MarkingIntensity) {
        if (readingPreferences.intensity == intensity) return
        val next = readingPreferences.copy(intensity = intensity)
        readingPreferences = next
        container.readingPreferences.save(next)
    }

    /**
     * Vocabulary reads go through [VocabularyLoader], which owns request identity and
     * cancellation. The composition root only mirrors its published state here.
     */
    private val vocabularyLoader = VocabularyLoader(
        viewModelScope,
        object : VocabularySource {
            override suspend fun entries() = withContext(Dispatchers.IO) {
                container.userRepository.vocabularyEntries()
            }

            override suspend fun detail(lexicalUnitId: String) = withContext(Dispatchers.IO) {
                container.userRepository.vocabularyDetail(lexicalUnitId)
            }
        },
    )

    /** Whole read-only Vocabulary collection; null until the first successful read. */
    var vocabulary: List<net.awkay.spanishreader.integration.core.userdb.VocabularyEntry>? by mutableStateOf(null)
        private set
    var vocabularyReading: Boolean by mutableStateOf(false)
        private set
    var vocabularyError: String? by mutableStateOf(null)
        private set
    var vocabularyQuery: VocabularyQuery by mutableStateOf(VocabularyQuery())
        private set
    var vocabularyDetail: net.awkay.spanishreader.integration.core.userdb.VocabularyDetail? by mutableStateOf(null)
        private set
    var vocabularyDetailReading: Boolean by mutableStateOf(false)
        private set
    var vocabularyDetailError: String? by mutableStateOf(null)
        private set

    /** Set while a Vocabulary status write is in flight, so buttons cannot double-fire. */
    var vocabularyStatusBusy: Boolean by mutableStateOf(false)
        private set
    private var statusGeneration = 0

    init {
        libraryLoader.listener = {
            val state = libraryLoader.list
            library = state.items
            libraryLoading = state.reading
            libraryError = state.error
        }
        vocabularyLoader.listener = {
            vocabulary = vocabularyLoader.list.entries
            vocabularyReading = vocabularyLoader.list.reading
            vocabularyError = vocabularyLoader.list.error
            publishDetailState()
        }
    }

    /**
     * Detail state is published only when the current screen is the card the result
     * belongs to. A result for another unit, or any result arriving while the user is
     * elsewhere, never touches the shared detail fields.
     */
    private fun publishDetailState() {
        val state = vocabularyLoader.detail
        val expected = state.requestedUnitId ?: run {
            vocabularyDetail = null
            vocabularyDetailReading = false
            vocabularyDetailError = null
            return
        }
        val current = screen as? Screen.VocabularyDetail
        if (current == null || current.lexicalUnitId != expected) return
        vocabularyDetail = state.detail
        vocabularyDetailReading = state.reading
        vocabularyDetailError = state.error
    }

    /**
     * List scroll position survives detail navigation and Library switches for the
     * lifetime of the ViewModel. The screen owns the LazyListState instance so the
     * position is not recreated on recomposition.
     */
    val vocabularyListState = androidx.compose.foundation.lazy.LazyListState()

    init {
        refreshLibrary()
        refreshKeyState()
        // Parse the large real-English pack off the main thread while the user
        // is still in the library, so the first card does not pay the cold
        // pack-load cost.
        viewModelScope.launch(Dispatchers.IO) { container.languageCore }
    }

    fun refreshLibrary() {
        libraryLoader.refresh()
    }

    fun refreshHistory() {
        viewModelScope.launch {
            history = try {
                withContext(Dispatchers.IO) { container.userRepository.history() }
            } catch (error: Exception) {
                message = "History load failed: ${error.message}"
                emptyList()
            }
        }
    }

    fun refreshKeyState() {
        viewModelScope.launch {
            keyConfigured = container.llm.hasKey()
        }
    }

    fun openDocument(documentId: String) {
        val binding = container.lexicalLookupBinding
        val lookupError = container.languageCoreError
        val controller = ReaderController(
            documentId,
            container.userRepository,
            container.llm,
            viewModelScope,
            binding,
            lookupError,
        )
        reader = controller
        screen = Screen.Reader(documentId)
        viewModelScope.launch { controller.load() }
    }

    fun showLibrary() {
        // Any route out of the card must invalidate its request, not only the arrow
        // and the system Back handled in App.kt.
        if (screen is Screen.VocabularyDetail) {
            vocabularyLoader.cancelDetail()
            publishDetailState()
        }
        val controller = reader
        if (controller == null) {
            screen = Screen.Library
            refreshLibrary()
            return
        }
        viewModelScope.launch {
            // The explicit leave anchor is queued asynchronously. Keep the previous
            // Reader alive until that write commits so an immediate reopen cannot
            // restore an older row and then be overwritten by the late save.
            controller.awaitPendingProgress()
            controller.close()
            reader = null
            screen = Screen.Library
            refreshLibrary()
        }
    }

    fun showImport() {
        screen = Screen.Import
        // Recover the preview for a draft restored from a previous visit.
        val draft = importDraft
        if (draft != null) preview(draft) else publishPreview(ImportPreview.Empty)
    }

    // ------------------------------------------------------------ import editor

    /**
     * The one preparation draft. It survives Back/reopen because it belongs to the
     * ViewModel, and it is intentionally not persisted anywhere else.
     */
    var importDraft: ImportDraft? by mutableStateOf(null)
        private set

    /** What the editor should show for [importDraft]. */
    var importPreview: ImportPreview by mutableStateOf(ImportPreview.Empty)
        private set

    /** Set while a TXT file is being read and decoded, before the editor opens. */
    var importPreparing: Boolean by mutableStateOf(false)
        private set

    /** Set while a commit is in flight, so Start reading and Save for later cannot double-fire. */
    var importSaving: Boolean by mutableStateOf(false)
        private set

    /** A file was picked while a nonempty draft existed; the user must decide. */
    var pendingFileImport: PendingFileImport? by mutableStateOf(null)
        private set

    private var importGeneration = 0
    private var previewGeneration = 0

    /**
     * Opens Paste in the shared editor. An existing draft is kept so Back and reopen do
     * not lose it; only the source kind is guaranteed to be a paste when there was none.
     */
    fun showPasteEditor() {
        if (importDraft == null) {
            importDraft = ImportDraft(
                sourceKind = DocumentSourceKind.PASTE,
                sourceName = PASTE_SOURCE_NAME,
                title = "",
                text = "",
            )
        }
        showImport()
    }

    fun setImportTitle(title: String) {
        val draft = importDraft ?: return
        importDraft = draft.copy(title = title, titleIsSuggested = false)
        schedulePreview()
    }

    fun setImportText(text: String) {
        val draft = importDraft ?: return
        val title = if (draft.titleIsSuggested) suggestedPasteTitle(text) else draft.title
        importDraft = draft.copy(text = text, title = title)
        schedulePreview()
    }

    fun clearImportText() {
        val draft = importDraft ?: return
        val title = if (draft.titleIsSuggested) "" else draft.title
        importDraft = draft.copy(text = "", title = title)
        schedulePreview()
    }

    /** Back from the editor keeps the draft, exactly as the TASK requires. */
    fun leaveImportEditor() {
        previewGeneration += 1
        showLibrary()
    }

    /**
     * Reads and decodes a picked TXT off the main thread and opens it in the same
     * editor without any DB write.
     *
     * Nothing is read when the user cancels, and a file picked while a nonempty draft
     * exists is not applied silently: it waits for an explicit replace confirmation.
     */
    fun importTxt(uri: Uri) {
        val existing = importDraft
        if (existing.hasUnsavedText()) {
            pendingFileImport = PendingFileImport(uri)
            return
        }
        loadFileIntoEditor(uri)
    }

    fun confirmReplaceWithPendingFile() {
        val pending = pendingFileImport ?: return
        pendingFileImport = null
        loadFileIntoEditor(pending.uri)
    }

    fun cancelReplaceWithPendingFile() {
        // Keep the current draft untouched; the picked file is simply not opened.
        pendingFileImport = null
    }

    private fun loadFileIntoEditor(uri: Uri) {
        importGeneration += 1
        val generation = importGeneration
        viewModelScope.launch {
            importPreparing = true
            try {
                val loaded = withContext(Dispatchers.IO) { readTxtFile(uri) }
                if (generation != importGeneration) return@launch
                importDraft = loaded
                screen = Screen.Import
                preview(loaded)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (generation != importGeneration) return@launch
                // A failed read must not destroy the draft the user already had.
                message = error.message ?: "TXT import failed"
            } finally {
                if (generation == importGeneration) importPreparing = false
            }
        }
    }

    /**
     * Start reading: commit once, then open the resulting ID.
     *
     * A repository duplicate returns the existing ID, so an already-stored text opens
     * with its original title, history and progress instead of being reset.
     */
    fun startReadingImport() {
        commitImport(openAfterCommit = true)
    }

    /** Save for later: commit once, then return to Library without opening or marking it. */
    fun saveImportForLater() {
        commitImport(openAfterCommit = false)
    }

    private fun commitImport(openAfterCommit: Boolean) {
        if (importSaving) return
        val draft = importDraft ?: return
        importGeneration += 1
        val generation = importGeneration
        viewModelScope.launch {
            importSaving = true
            try {
                val document = withContext(Dispatchers.IO) {
                    when (val prepared = prepareImport(draft)) {
                        is ImportPreparation.Invalid -> throw IllegalArgumentException(prepared.message)
                        is ImportPreparation.Ready -> prepared.document
                    }
                }
                requireImportableDocument(document)
                val id = withContext(Dispatchers.IO) {
                    container.userRepository.importDocument(document, draft.sourceKind)
                }
                // Only a commit that actually landed clears the draft.
                if (generation != importGeneration) return@launch
                importDraft = null
                publishPreview(ImportPreview.Empty)
                if (openAfterCommit) {
                    openDocument(id)
                } else {
                    showLibrary()
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // The draft and its text stay exactly as they were.
                if (generation == importGeneration) {
                    publishPreview(ImportPreview.Invalid(error.message ?: "Import failed"))
                    message = error.message ?: "Import failed"
                }
            } finally {
                if (generation == importGeneration) importSaving = false
            }
        }
    }

    private fun schedulePreview() {
        previewGeneration += 1
        val generation = previewGeneration
        val draft = importDraft ?: run {
            publishPreview(ImportPreview.Empty)
            return
        }
        if (draft.text.isBlank()) {
            publishPreview(ImportPreview.Empty)
            return
        }
        publishPreview(ImportPreview.Checking)
        viewModelScope.launch {
            val prepared = withContext(Dispatchers.IO) { prepareImport(draft) }
            // A newer keystroke already owns the preview; a late parse must not land.
            if (generation != previewGeneration) return@launch
            publishPreview(
                when (prepared) {
                    is ImportPreparation.Invalid -> ImportPreview.Invalid(prepared.message)
                    is ImportPreparation.Ready -> ImportPreview.Ready(
                        prepared.document,
                        prepared.document.storedWordCount(),
                    )
                },
            )
        }
    }

    private fun preview(draft: ImportDraft) {
        if (draft.text.isBlank()) {
            publishPreview(ImportPreview.Empty)
            return
        }
        schedulePreview()
    }

    private fun publishPreview(preview: ImportPreview) {
        importPreview = preview
    }

    fun showHistory() {
        refreshHistory()
        screen = Screen.History
    }

    fun showSettings() {
        refreshKeyState()
        screen = Screen.Settings
    }

    /**
     * Read-only Vocabulary entry point. It never writes to the User DB, and it does
     * not require a Language Core binding: the collection comes entirely from the
     * saved user data.
     */
    fun showVocabulary() {
        screen = Screen.Vocabulary
        // Entering the list drops any card request left over from a previous session.
        vocabularyLoader.cancelDetail()
        publishDetailState()
        refreshVocabulary()
    }

    fun refreshVocabulary() {
        // A newer refresh cancels the older one and wins by generation, so a slow
        // earlier read can never overwrite a newer collection.
        vocabularyLoader.refreshList()
    }

    fun setVocabularyFilter(filter: VocabularyFilter) {
        vocabularyQuery = vocabularyQuery.copy(filter = filter)
    }

    fun setVocabularySearch(search: String) {
        vocabularyQuery = vocabularyQuery.copy(search = search)
    }

    fun setVocabularySort(sort: VocabularySort) {
        vocabularyQuery = vocabularyQuery.copy(sort = sort)
    }

    fun openVocabularyDetail(lexicalUnitId: String) {
        screen = Screen.VocabularyDetail(lexicalUnitId)
        vocabularyLoader.openDetail(lexicalUnitId)
        // The loader publishes synchronously on open; re-check so the new card starts
        // from a clean loading state even if the previous card left values behind.
        publishDetailState()
    }

    /** Returns to the list with the filter, search, sort and scroll position intact. */
    fun backToVocabulary() {
        screen = Screen.Vocabulary
        // Invalidating on exit is what makes a late result invisible.
        vocabularyLoader.cancelDetail()
        publishDetailState()
    }

    fun showLibraryFromVocabulary() {
        screen = Screen.Library
        refreshLibrary()
    }

    /**
     * Manual learning status for the unit open in the Vocabulary card.
     *
     * The write is bound to the exact `lexicalUnitId` the card was opened with and
     * to a generation, so a late result cannot publish over a different card. On
     * success the open card is re-read through [VocabularyLoader], which stays the
     * single source of the detail state: the loader's previous request is
     * invalidated by a new generation, so a stale in-flight read cannot land after
     * the write and republish the old status. The collection is re-read for the
     * All/Pinned/Known counters and the current filter, and the card stays open even
     * if the new status removes it from the active filter. Search, sort and list
     * position are untouched.
     *
     * Because the detail fields are never patched locally, a list refresh that
     * finishes later cannot restore the pre-write status.
     */
    fun setVocabularyStatus(pinned: Boolean? = null, known: Boolean? = null) {
        val current = screen as? Screen.VocabularyDetail ?: return
        val unitId = current.lexicalUnitId
        if (vocabularyStatusBusy) return
        statusGeneration += 1
        val generation = statusGeneration
        vocabularyStatusBusy = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    when {
                        pinned != null -> container.userRepository.setWordPinned(unitId, pinned)
                        known != null -> container.userRepository.setWordKnown(unitId, known)
                        else -> error("no status action")
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (generation == statusGeneration) {
                    vocabularyStatusBusy = false
                    // Report the failure; never show an unconfirmed status.
                    message = "Status could not be saved: ${error.message}"
                }
                return@launch
            }
            if (generation != statusGeneration) return@launch
            vocabularyStatusBusy = false
            // Still the same card?
            val stillOpen = (screen as? Screen.VocabularyDetail)?.lexicalUnitId == unitId
            if (!stillOpen) {
                refreshVocabulary()
                return@launch
            }
            // Re-read the authoritative card instead of patching it locally, then
            // refresh the collection for counters and filter membership. The stored
            // value is already durable at this point, so the read cannot lose it.
            vocabularyLoader.reloadDetail(unitId)
            publishDetailState()
            refreshVocabulary()
        }
    }

    fun clearMessage() {
        message = null
    }

    /**
     * Reads one TXT with the existing bounded reader and decode policy: strict
     * BOM/UTF first, then the explicit Windows-1252 fallback that records its warning.
     *
     * The decoded [Document] is kept as the draft's original so an untouched file is
     * stored with exactly the contract it was decoded with. This performs no DB write.
     */
    private fun readTxtFile(uri: Uri): ImportDraft {
        val resolver = getApplication<Application>().contentResolver
        val bytes = resolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(MAX_TXT_BYTES + 1)
            var read = 0
            while (read < buffer.size) {
                val count = input.read(buffer, read, buffer.size - read)
                if (count < 0) break
                read += count
            }
            if (read > MAX_TXT_BYTES) throw IOException("TXT is larger than 5 MiB")
            buffer.copyOf(read)
        } ?: throw IOException("Could not open the selected file")

        val name = resolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        } ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        ?: "import.txt"

        val document = when (val strict = TxtImporter.importBytes(bytes, name, null)) {
            is ImportResult.Success -> strict.document
            is ImportResult.Failure -> {
                val fallback = TxtImporter.importBytes(
                    bytes, name, null,
                    policy = EncodingPolicy.WINDOWS_1252_FALLBACK,
                )
                when (fallback) {
                    is ImportResult.Success -> fallback.document
                    is ImportResult.Failure -> throw IllegalArgumentException(strict.error.message)
                }
            }
        }

        return ImportDraft(
            sourceKind = DocumentSourceKind.TXT,
            sourceName = name,
            title = document.title,
            text = document.sourceText,
            original = document,
            // A file's own title is the author's, not a running suggestion.
            titleIsSuggested = false,
        )
    }

    fun saveKey(key: String) {
        if (key.isBlank()) {
            message = "Key is empty"
            return
        }
        viewModelScope.launch {
            busy = true
            try {
                container.llm.saveKey(key)
                keyConfigured = true
                message = "DeepSeek key saved in Android Keystore"
            } catch (error: Exception) {
                message = "Key save failed: ${error.message}"
            } finally {
                busy = false
            }
        }
    }

    fun deleteKey() {
        viewModelScope.launch {
            busy = true
            try {
                container.llm.deleteKey()
                keyConfigured = false
                message = "DeepSeek key deleted"
            } catch (error: Exception) {
                message = "Key delete failed: ${error.message}"
            } finally {
                busy = false
            }
        }
    }
}

internal fun requireImportableDocument(document: Document) {
    importProblem(document)?.let { throw IllegalArgumentException(it) }
}
