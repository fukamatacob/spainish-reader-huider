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
    data class Reader(val documentId: String) : Screen
}

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as IntegrationApplication).container
    var screen: Screen by mutableStateOf(Screen.Library)
        private set
    var library: List<LibraryItem> by mutableStateOf(emptyList())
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
            library = try {
                withContext(Dispatchers.IO) { container.userRepository.listLibrary() }
            } catch (error: Exception) {
                message = "Library load failed: ${error.message}"
                emptyList()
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
        val core = container.languageCore
        val coreError = container.languageCoreError
        val controller = ReaderController(
            documentId,
            container.userRepository,
            container.dictionary,
            container.llm,
            viewModelScope,
            core,
            coreError,
        )
        reader = controller
        screen = Screen.Reader(documentId)
        viewModelScope.launch { controller.load() }
    }

    fun showLibrary() {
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
