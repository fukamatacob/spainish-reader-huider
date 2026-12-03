package net.awkay.spanishreader.integration

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.LibraryItem
import net.awkay.spanishreader.integration.core.userdb.LookupEventRecord
import net.awkay.spanishreader.poc05a.document.Document
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import java.io.IOException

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

    init {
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
        viewModelScope.launch {
            libraryLoading = true
            try {
                library = withContext(Dispatchers.IO) { container.userRepository.listLibrary() }
                libraryError = null
            } catch (error: Exception) {
                // Keep the previous collection and surface the failure explicitly.
                // Replacing it with an empty list would present a read error as a
                // genuinely empty library, which is the defect this task fixes.
                libraryError = error.message ?: "Library load failed"
            } finally {
                libraryLoading = false
            }
        }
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

    fun clearMessage() {
        message = null
    }

    fun importText(text: String, title: String?) {
        if (text.isBlank()) {
            message = "Text is empty"
            return
        }
        viewModelScope.launch {
            busy = true
            try {
                val document = withContext(Dispatchers.IO) {
                    when (val result = TxtImporter.importText(text, "pasted.txt", title)) {
                        is ImportResult.Success -> result.document
                        is ImportResult.Failure -> throw IllegalArgumentException(result.error.message)
                    }
                }
                requireImportableDocument(document)
                val id = withContext(Dispatchers.IO) {
                    container.userRepository.importDocument(document, DocumentSourceKind.PASTE)
                }
                refreshLibrary()
                openDocument(id)
            } catch (error: Exception) {
                message = error.message ?: "Import failed"
            } finally {
                busy = false
            }
        }
    }

    fun importTxt(uri: Uri) {
        viewModelScope.launch {
            busy = true
            try {
                val bytes = withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
                        val buffer = ByteArray(5 * 1024 * 1024 + 1)
                        var read = 0
                        while (read < buffer.size) {
                            val count = input.read(buffer, read, buffer.size - read)
                            if (count < 0) break
                            read += count
                        }
                        if (read > 5 * 1024 * 1024) throw IOException("TXT is larger than 5 MiB")
                        buffer.copyOf(read)
                    } ?: throw IOException("Could not open the selected file")
                }
                val name = withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                        val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
                    }
                } ?: "import.txt"
                var encodingWarning: String? = null
                val document = withContext(Dispatchers.IO) {
                    when (val strict = TxtImporter.importBytes(bytes, name, null)) {
                        is ImportResult.Success -> strict.document
                        is ImportResult.Failure -> {
                            val fallback = TxtImporter.importBytes(
                                bytes, name, null,
                                policy = net.awkay.spanishreader.poc05a.document.EncodingPolicy.WINDOWS_1252_FALLBACK,
                            )
                            when (fallback) {
                                is ImportResult.Success -> {
                                    encodingWarning = "TXT was decoded as Windows-1252 with ambiguity warning: " +
                                        fallback.document.warnings.joinToString { it.code }
                                    fallback.document
                                }
                                is ImportResult.Failure -> throw IllegalArgumentException(strict.error.message)
                            }
                        }
                    }
                }
                requireImportableDocument(document)
                encodingWarning?.let { message = it }
                val id = withContext(Dispatchers.IO) {
                    container.userRepository.importDocument(document, DocumentSourceKind.TXT)
                }
                refreshLibrary()
                openDocument(id)
            } catch (error: Exception) {
                message = error.message ?: "TXT import failed"
            } finally {
                busy = false
            }
        }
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
    val blocks = document.chapters.flatMap { it.blocks }
    if (blocks.isEmpty()) throw IllegalArgumentException("Text contains no readable paragraph")
    require(!document.sourceText.contains('\u0000')) { "NUL is not supported in text documents" }
    require(blocks.none { it.text.contains('\u0000') }) { "NUL is not supported in text documents" }
    ReaderSupport.requireSupported(document)
}
