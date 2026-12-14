package net.awkay.spanishreader.integration

import net.awkay.spanishreader.poc05a.document.Fb2Importer
import net.awkay.spanishreader.poc05a.document.MarkdownImporter
import net.awkay.spanishreader.poc05b.epub.EpubImporter
import net.awkay.spanishreader.poc05b.epub.EpubImportResult
import net.awkay.spanishreader.poc05b.epub.EpubLimits
import net.awkay.spanishreader.poc05b.epub.EpubOptions
import android.app.Application
import net.awkay.spanishreader.poc05d.llm.AdaptTextRequest
import net.awkay.spanishreader.poc05d.llm.GenerateTextRequest
import net.awkay.spanishreader.poc05d.llm.LlmError
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.awkay.spanishreader.poc05d.llm.LlmClient
import net.awkay.spanishreader.poc05d.llm.LlmResult
import net.awkay.spanishreader.integration.core.userdb.DocumentSourceKind
import net.awkay.spanishreader.integration.core.userdb.ImportAdmission
import net.awkay.spanishreader.integration.core.userdb.LibraryItem
import net.awkay.spanishreader.integration.core.userdb.LookupEventRecord
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.integration.core.userdb.VocabularyContextRequest
import net.awkay.spanishreader.poc05a.document.Document
import net.awkay.spanishreader.poc05a.document.EncodingPolicy
import net.awkay.spanishreader.poc05a.document.ImportResult
import net.awkay.spanishreader.poc05a.document.TxtImporter
import net.awkay.spanishreader.poc05a.document.storedWordCount
import java.io.IOException

/** A picked file waiting for the user to confirm replacing the current draft. */
data class PendingFileImport(val uri: Uri)

/**
 * One bounded in-memory text received through Android Share.
 *
 * It is not durable and is never written to a Bundle or log. It waits until the user
 * explicitly opens it or cancels it; nothing is committed until the normal editor
 * actions are used.
 */
data class PendingShareText(val text: String, val title: String, val articleUrl: String? = null)

/** Same bound the pre-existing TXT path enforced. */
private const val MAX_TXT_BYTES = 5 * 1024 * 1024

/** One document targeted for rename, bound by id rather than by list position. */
data class RenameTarget(val documentId: String, val currentTitle: String)

sealed interface Screen {
    data object TextStudio : Screen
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

    /** The same seam the Application carries, so a test can install it before construction. */
    internal val startupTestSeams: StartupResumeTestSeams =
        (application as IntegrationApplication).startupResumeSeams
    private var currentScreen: Screen by mutableStateOf(Screen.Library)
    var screen: Screen
        get() = currentScreen
        private set(value) {
            if (value == currentScreen) return
            if (currentScreen == Screen.Import && studioResultEditing) return
            if (currentScreen == Screen.TextStudio) {
                ++studioVisit
                invalidateStudioRequest()
            }
            closeUrlImport()
            currentScreen = value
        }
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
     * One-shot startup resume (SPEC §10.1).
     *
     * True until the first settled Library snapshot has made the decision, or until the
     * user explicitly starts some other action. The flag is consumed exactly once per
     * AppViewModel, so an ordinary refresh, an explicit return to Library, rotation or
     * foreground can never re-open a document.
     */
    private var startupResumePending: Boolean = true

    var startupResolving by mutableStateOf(true)
        private set
    private var startupReaderLoad: Job? = null

    /** True once startup has a settled destination or an explicit action took over. */
    val startupResumeDecided: Boolean get() = !startupResolving

    /**
     * Owns cancellation and the generation guard for Library reads, mirroring the
     * accepted VocabularyLoader. AppViewModel only mirrors its published state.
     */
    private val libraryLoader = LibraryLoader(viewModelScope) {
        // The seam only applies while the startup decision is still pending, so an
        // ordinary refresh never pays for the test hook.
        if (startupResumePending) startupTestSeams.beforeInitialLibraryRead?.invoke()
        startupTestSeams.beforeEveryLibraryRead?.invoke()
        withContext(Dispatchers.IO) { container.userRepository.listLibrary(includeArchived = true) }
    }
    /**
     * True while the Library is in search mode.
     *
     * Search mode is an explicit action, so entering it consumes the one-shot startup
     * decision: a slow initial snapshot must never replace the user's screen while they
     * are searching. The flag is kept in the ViewModel so a Reader roundtrip and a
     * rotation both return to the same search instead of the home sections.
     */
    var librarySearchOpen: Boolean by mutableStateOf(false)
        private set

    /**
     * The raw query text. It is presentation state only: the DB is never re-read per
     * keystroke, and results are derived from the already-authoritative library list.
     */
    var librarySearchQuery: String by mutableStateOf("")
        private set

    /**
     * The filtered library for the current query.
     *
     * It filters [LibraryProjection.all], not the repository's raw row order: the two
     * differ because the repository sorts by `COALESCE(last_opened_at, created_at)`
     * while the authoritative order is continue-reading, reading-now, want-to-read,
     * finished. Filtering the raw list would let a document appear out of position.
     */
    val librarySearch: LibrarySearch.State
        get() = LibrarySearch.searchLibrary(library, librarySearchQuery)

    /**
     * The document currently being renamed, bound by ID so a later list change cannot
     * retarget the dialog at a different document.
     */
    var renameTarget: RenameTarget? by mutableStateOf(null)
        private set

    /** The editable title in the rename dialog, seeded from the stored title. */
    var renameDraft: String by mutableStateOf("")
        private set

    /** True while an admitted rename write is in flight; blocks dismissal and re-submit. */
    var renameSaving: Boolean by mutableStateOf(false)
        private set

    var libraryMutationSaving: Boolean by mutableStateOf(false)
        private set

    var history: List<LookupEventRecord> by mutableStateOf(emptyList())
        private set
    var reader: ReaderController? by mutableStateOf(null)
        private set

    /**
     * The Vocabulary card this Reader session must return to, or null for an ordinary
     * Library/Start-reading route. It is scoped to the current Reader session, so a
     * late load from an older request can never restore an outdated card.
     */
    private var contextReturnUnitId: String? = null
    private var contextOpenInFlight = false
    private var settingsFromContextReader = false

    /**
     * Request identity for the Reader route. Every new Reader route advances it; a
     * completion from a superseded request publishes nothing.
     */
    private var readerSessionGeneration = 0
    private var readerLoadJob: Job? = null

    /**
     * The drain of the departing Reader. A newer Reader admission awaits it, so an
     * accepted old anchor/recency write cannot land after the new position restored.
     */
    private var readerExitBarrier: Job? = null

    /** Observable mirror of the barrier, so UI prompts recompose when it settles. */
    private var readerExitActive: Boolean by mutableStateOf(false)

    /** Test-only ordering seam for the context load; production never sets it. */
    internal val readerTestSeams = ReaderNavigationTestSeams()

    var busy: Boolean by mutableStateOf(false)
        private set
    var message: String? by mutableStateOf(null)
        private set
    var keyConfigured: Boolean by mutableStateOf(false)
        private set
    var connectionStatus by mutableStateOf<String?>(null)
        private set
    var testingConnection by mutableStateOf(false)
        private set
    var changingKey by mutableStateOf(false)
        private set
    private var connectionJob: kotlinx.coroutines.Job? = null
    private var keyRefreshJob: kotlinx.coroutines.Job? = null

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

    /**
     * False while a departing Reader is still draining or the current card has not
     * been re-read after those accepted writes. Status actions and context admission
     * stay closed until the loader publishes the authoritative current card.
     */
    private var vocabularyStatusReady: Boolean by mutableStateOf(true)

    /** The UI flag: both a local status write and a Reader drain block the actions. */
    val vocabularyStatusActionsBlocked: Boolean
        get() = vocabularyStatusBusy || !vocabularyStatusReady

    private var statusGeneration = 0
    private var vocabularyClampJob: Job? = null

    /**
     * Identity of the current explicit navigation intent. A deferred Reader admission
     * is bound to this token and to its origin screen, so Settings/History/import or
     * another route is never overwritten by an older queued open.
     */
    private var pendingAdmissionGeneration = 0

    /**
     * Marks a new explicit navigation or entry intent.
     *
     * Besides the deferred Reader admission token, this also invalidates every cold
     * Share auto-adoption that belonged to the previous intent: leaving and returning
     * must not revive a request that was received under an older navigation. Clearing
     * the Share request itself would be wrong; only its auto-adoption eligibility goes
     * away, and the visible notice with an explicit Open remains.
     */
    private fun invalidatePendingAdmissions() {
        pendingAdmissionGeneration += 1
        explicitNavigationGeneration += 1
        coldShareNavigationGeneration = null
        coldShareRestoreGeneration = null
    }

    init {
        libraryLoader.listener = {
            val state = libraryLoader.list
            library = state.items
            libraryLoading = state.reading
            libraryError = state.error
            // The startup decision is made from the first settled snapshot only, so it
            // can never fire again from an ordinary refresh.
            if (!state.reading) maybeResumeLastUnfinishedText(state)
        }
        vocabularyLoader.listener = {
            vocabulary = vocabularyLoader.list.entries
            vocabularyReading = vocabularyLoader.list.reading
            vocabularyError = vocabularyLoader.list.error
            publishDetailState()
            clampVocabularyListPosition()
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
            if (screen !is Screen.VocabularyDetail) vocabularyStatusReady = true
            return
        }
        val current = screen as? Screen.VocabularyDetail
        if (current == null || current.lexicalUnitId != expected) return
        vocabularyDetail = state.detail
        vocabularyDetailReading = state.reading
        vocabularyDetailError = state.error
        if (state.reading) {
            vocabularyStatusReady = false
        } else if (readerExitBarrier?.isActive != true) {
            // The loader has published the authoritative current card after every
            // accepted Reader write settled.
            vocabularyStatusReady = true
        }
    }

    /**
     * List scroll position survives detail navigation and Library switches for the
     * lifetime of the ViewModel. The screen owns the LazyListState instance so the
     * position is not recreated on recomposition.
     */
    val vocabularyListState = androidx.compose.foundation.lazy.LazyListState()

    init {
        refreshKeyState()
        // Parse the large real-English pack off the main thread while the user
        // is still in the library, so the first card does not pay the cold
        // pack-load cost.
        viewModelScope.launch(Dispatchers.IO) { container.languageCore }
    }

    fun refreshLibrary() {
        libraryLoader.refresh()
    }

    /**
     * Enters search mode and consumes the startup decision before anything is typed.
     *
     * The consumption happens on entering, not on the first keystroke: otherwise a slow
     * initial snapshot could open the Reader while the user is already looking at search.
     */
    fun openLibrarySearch() {
        consumeStartupResume()
        invalidatePendingAdmissions()
        librarySearchOpen = true
    }

    fun updateLibrarySearchQuery(query: String) {
        librarySearchQuery = query
    }

    /** Closes search and discards the query; the Library returns to its home sections. */
    fun closeLibrarySearch() {
        librarySearchOpen = false
        librarySearchQuery = ""
    }

    /**
     * Opens the rename dialog for one document, bound by ID.
     *
     * Rename is an explicit action, so it consumes the one-shot startup decision before
     * the dialog appears; a slow first snapshot must not replace the user's screen.
     */
    fun openRename(documentId: String, currentTitle: String) {
        if (renameSaving || libraryMutationSaving || deleteTarget != null) return
        consumeStartupResume()
        invalidatePendingAdmissions()
        renameTarget = RenameTarget(documentId, currentTitle)
        renameDraft = currentTitle
    }

    var deleteTarget: DeleteTarget? by mutableStateOf(null)
        private set

    data class DeleteTarget(val documentId: String, val title: String)

    private fun libraryMutationAllowed(): Boolean =
        screen is Screen.Library && reader == null && readerTransitionSettled && !libraryMutationSaving &&
            renameTarget == null && !renameSaving && !importBusy && !importPreparing && !sharePreparationActive &&
            !importDraftRecovering && !importDraftPersisting && !pickerLaunchPending &&
            pendingFileImport == null && queuedFileImport == null && pendingShareReplace == null

    fun openLibraryDelete(documentId: String, title: String) {
        if (!libraryMutationAllowed() || deleteTarget != null) return
        consumeStartupResume()
        invalidatePendingAdmissions()
        deleteTarget = DeleteTarget(documentId, title)
    }

    fun dismissLibraryDelete() {
        if (!libraryMutationSaving) deleteTarget = null
    }

    fun confirmLibraryDelete() {
        val target = deleteTarget ?: return
        if (!libraryMutationAllowed()) return
        mutateLibrary("Could not delete the document") {
            val result = withContext(Dispatchers.IO) {
                container.userRepository.deleteDocument(target.documentId)
            }
            if (result == UserRepository.DeleteResult.NotFound) {
                message = "This document no longer exists."
            }
            deleteTarget = null
        }
    }

    fun setLibraryDocumentArchived(documentId: String, archived: Boolean) {
        if (!libraryMutationAllowed() || deleteTarget != null) return
        mutateLibrary("Could not update Archive") {
            val result = withContext(Dispatchers.IO) {
                container.userRepository.setDocumentArchived(documentId, archived)
            }
            if (result == UserRepository.ArchiveResult.NotFound) {
                message = "This document no longer exists."
            }
        }
    }

    private fun mutateLibrary(failureMessage: String, write: suspend () -> Unit) {
        consumeStartupResume()
        invalidatePendingAdmissions()
        libraryMutationSaving = true
        viewModelScope.launch {
            try {
                write()
                refreshLibrary()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                message = "$failureMessage: " + (error.message ?: "Try again.")
            } finally {
                libraryMutationSaving = false
            }
        }
    }

    fun updateRenameDraft(title: String) {
        if (renameSaving) return
        renameDraft = title
    }

    /** Dismisses without writing. Refused while an admitted save is in flight. */
    fun dismissRename() {
        if (renameSaving) return
        renameTarget = null
        renameDraft = ""
    }

    /**
     * Saves the rename through the repository, which is the only writer.
     *
     * The write happens on IO. A blank or invalid title is rejected with an actionable
     * message and the draft is retained, so the user can correct it. An unchanged title
     * closes without touching the row. On success the existing LibraryLoader refresh is
     * the only way the list changes, so no local patching can reintroduce a stale row.
     */
    fun saveRename() {
        if (renameSaving) return
        val target = renameTarget ?: return
        renameSaving = true
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    container.userRepository.renameDocument(target.documentId, renameDraft)
                }
                when (result) {
                    is UserRepository.RenameResult.Renamed -> {
                        renameTarget = null
                        renameDraft = ""
                        refreshLibrary()
                    }
                    UserRepository.RenameResult.Unchanged -> {
                        renameTarget = null
                        renameDraft = ""
                    }
                    UserRepository.RenameResult.NotFound -> {
                        message = "This document no longer exists."
                    }
                    is UserRepository.RenameResult.Invalid -> {
                        message = result.message
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                message = "Rename failed: ${error.message ?: "unknown error"}"
            } finally {
                // Release the flag unconditionally, like the accepted import closeout.
                renameSaving = false
            }
        }
    }

    /**
     * Opens the saved position of the most recently opened unfinished text, once.
     *
     * The snapshot is the one the loader already produced, so this performs no second
     * database read. Only a confirmed successful snapshot may decide; a failed first
     * read leaves the user in Library with the existing error presentation and consumes
     * the decision, because a later retry is an ordinary refresh.
     */
    private fun maybeResumeLastUnfinishedText(
        state: LibraryLoader.ListState,
    ) {
        if (!startupResumePending) return
        startupResumePending = false
        val item = if (state.error == null && screen == Screen.Library) {
            LibraryProjection.from(state.items).continueReading
        } else null
        if (item == null) {
            startupResolving = false
            return
        }
        // Load behind the neutral startup surface. Keep this controller private so
        // a Share can take over without leaving a half-open Reader behind it.
        val controller = createReader(item.document.id)
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val owner = coroutineContext[Job]
            try {
                startupTestSeams.beforeStartupReaderLoad?.invoke()
                if (controller.load() && startupReaderLoad === owner && screen == Screen.Library) {
                    reader = controller
                    screen = Screen.Reader(item.document.id)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A failed automatic restore leaves the Library usable.
            } finally {
                if (reader !== controller) controller.close()
                if (startupReaderLoad === owner) {
                    startupReaderLoad = null
                    startupResolving = false
                }
            }
        }
        startupReaderLoad = job
        job.start()
    }

    /** Explicit navigation withdraws the unpublished automatic Reader route. */
    private fun consumeStartupResume() {
        startupResumePending = false
        val previous = startupReaderLoad
        startupReaderLoad = null
        startupResolving = false
        previous?.cancel()
    }

    /**
     * Consumes the one-shot startup decision for an explicit action that starts outside
     * the ViewModel.
     *
     * The system file picker is launched from the composition, so `importTxt` only runs
     * after the picker returns. The decision must be taken when the user presses the
     * button, not when a URI comes back, or a slow first snapshot could open the Reader
     * behind the picker and a cancelled pick could leave the user there.
     */
    fun consumeStartupResumeForExplicitAction() {
        consumeStartupResume()
        invalidatePendingAdmissions()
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
        keyRefreshJob?.cancel()
        if (changingKey) return
        keyRefreshJob = viewModelScope.launch { keyConfigured = container.llm.hasKey() }
    }

    private fun resetConnectionTest() {
        val previous = connectionJob
        connectionJob = null
        previous?.cancel()
        testingConnection = false
        connectionStatus = null
    }

    fun testConnection() {
        if (screen !is Screen.Settings || changingKey || testingConnection || !keyConfigured) return
        val coordinator = container.llm
        val generation = coordinator.credentialGeneration()
        testingConnection = true
        connectionStatus = "Testing connection…"
        connectionJob = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val diagnosticJob = coroutineContext[Job]
            fun ownsDiagnostic(): Boolean =
                screen is Screen.Settings && connectionJob === diagnosticJob && diagnosticJob?.isActive == true
            try {
                val result = coordinator.testConnection()
                if (ownsDiagnostic()) {
                    when (result) {
                        is LlmResult.Success -> if (coordinator.isCurrentCredentialGeneration(generation)) {
                            connectionStatus = "Connected to DeepSeek · ${result.meta.latencyMillis} ms"
                        }
                        is LlmResult.Failure -> connectionStatus = connectionTestError(result.error)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (ownsDiagnostic()) {
                    connectionStatus = "Could not use the saved DeepSeek key. Re-enter it or delete it before retrying."
                }
            } finally {
                if (connectionJob === diagnosticJob) {
                    connectionJob = null
                    testingConnection = false
                    if (connectionStatus == "Testing connection…") connectionStatus = null
                }
            }
        }
        connectionJob?.start()
    }

    fun openDocument(documentId: String) {
        if (libraryMutationSaving || deleteTarget != null) return
        consumeStartupResume()
        invalidatePendingAdmissions()
        val admission = pendingAdmissionGeneration
        val origin = screen
        invalidateReaderSession()
        val generation = readerSessionGeneration
        // A previous Reader may still be draining an accepted anchor/recency write.
        // The user stays on the current screen until that barrier settles, so a new
        // load can never restore an older row and then be overwritten by the old save.
        if (readerExitBarrier?.isActive == true) {
            viewModelScope.launch {
                awaitReaderExitBarrier()
                // Explicit Settings/History/import/tab navigation advances the token or
                // replaces the origin, so this older request must not open anything.
                if (admission != pendingAdmissionGeneration) return@launch
                if (generation != readerSessionGeneration) return@launch
                if (screen != origin) return@launch
                openDocumentNow(documentId, generation)
            }
        } else {
            openDocumentNow(documentId, generation)
        }
    }

    private fun createReader(documentId: String, request: VocabularyContextRequest? = null) =
        ReaderController(
            documentId = documentId,
            repository = container.userRepository,
            llm = container.llm,
            scope = viewModelScope,
            loadLexicalLookup = {
                val binding = readerTestSeams.lookupBindingOverride ?: container.lexicalLookupBinding
                binding to if (binding == null) container.languageCoreError else null
            },
            contextRequest = request,
            statusGate = readerTestSeams.statusGate,
            progressGate = readerTestSeams.progressGate,
            autoContextTranslation = ContextualTranslationSeam.provider != null,
        )

    private fun openDocumentNow(documentId: String, generation: Int) {
        if (generation != readerSessionGeneration) return
        val controller = createReader(documentId)
        reader = controller
        screen = Screen.Reader(documentId)
        val job = viewModelScope.launch { controller.load() }
        readerLoadJob = job
        job.invokeOnCompletion { if (readerLoadJob === job) readerLoadJob = null }
    }

    /**
     * Opens the exact source occurrence of one verified Vocabulary card row.
     *
     * The card must still be the active screen and the request must name its unit.
     * The Reader resolves the event and validates the stored block/sentence against
     * its own loaded model before publishing anything; a failure returns to this same
     * card with an actionable message and leaves history/progress untouched.
     *
     * Duplicate taps are refused while the route is being admitted, and the request
     * generation prevents a late load from publishing after Back or another route.
     */
    fun openVocabularyContext(request: VocabularyContextRequest) {
        val current = screen as? Screen.VocabularyDetail ?: return
        if (current.lexicalUnitId != request.lexicalUnitId) return
        // A card shown while accepted Reader writes drain, or while its own status
        // write is in flight, is not authoritative and must not launch a Reader.
        if (!vocabularyStatusReady || vocabularyStatusBusy) return
        if (readerExitBarrier?.isActive == true) return
        if (contextOpenInFlight) return
        consumeStartupResume()
        invalidatePendingAdmissions()
        val admission = pendingAdmissionGeneration
        val origin = current
        invalidateReaderSession()
        val generation = readerSessionGeneration
        contextOpenInFlight = true
        viewModelScope.launch {
            // A context row must not create a second Reader while the previous one
            // is still committing an accepted write.
            awaitReaderExitBarrier()
            if (admission != pendingAdmissionGeneration) return@launch
            if (generation != readerSessionGeneration) return@launch
            if (screen != origin) {
                contextOpenInFlight = false
                return@launch
            }
            if (!vocabularyStatusReady || vocabularyStatusBusy) {
                contextOpenInFlight = false
                return@launch
            }
            admitVocabularyContext(request, generation)
        }
    }

    private fun admitVocabularyContext(request: VocabularyContextRequest, generation: Int) {
        if (generation != readerSessionGeneration) return
        settingsFromContextReader = false
        contextReturnUnitId = request.lexicalUnitId
        val controller = createReader(request.identity.documentId, request)
        reader = controller
        screen = Screen.Reader(request.identity.documentId)
        val job = viewModelScope.launch {
            var failure: String? = null
            val loaded = try {
                readerTestSeams.beforeContextLoad?.invoke()
                controller.load()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                failure = "The saved context could not be opened: ${error.message}"
                false
            }
            if (generation != readerSessionGeneration || reader !== controller) return@launch
            contextOpenInFlight = false
            if (loaded) return@launch
            val message = controller.error ?: failure ?: "The saved context could not be opened."
            controller.close()
            reader = null
            contextReturnUnitId = null
            screen = Screen.VocabularyDetail(request.lexicalUnitId)
            ensureDetailLoaded(request.lexicalUnitId)
            publishDetailState()
            this@AppViewModel.message = message
        }
        readerLoadJob = job
        job.invokeOnCompletion { if (readerLoadJob === job) readerLoadJob = null }
    }

    /**
     * Leaves the current Reader. A context session returns to its originating card;
     * every ordinary Reader route keeps the established Library return.
     */
    fun leaveReader() {
        val unitId = contextReturnUnitId
        if (unitId == null) {
            // A second Back can still be delivered by the departing Reader
            // composition after the first one already returned to its card.
            if (screen is Screen.VocabularyDetail) return
            showLibrary()
            return
        }
        val controller = reader
        val loadJob = readerLoadJob
        invalidatePendingAdmissions()
        readerSessionGeneration += 1
        val generation = readerSessionGeneration
        contextOpenInFlight = false
        loadJob?.cancel()
        readerLoadJob = null
        contextReturnUnitId = null
        settingsFromContextReader = false
        // Stop all new Reader input/writes now; already admitted durable writes keep
        // running and are drained by the barrier below.
        vocabularyStatusReady = false
        controller?.freezeForExit()
        reader = null
        // The card is shown immediately for navigation, but its actions stay blocked
        // until the barrier re-reads the authoritative current card.
        screen = Screen.VocabularyDetail(unitId)
        beginReaderExit(controller, loadJob, generation) { }
    }

    fun showLibrary() {
        // A repeated Back from the departing Reader composition must not start a
        // second drain after the first one already owns the screen transition.
        if (screen is Screen.Reader && readerExitBarrier?.isActive == true) return
        invalidatePendingAdmissions()
        // Any route out of the card must invalidate its request, not only the arrow
        // and the system Back handled in App.kt.
        if (screen is Screen.VocabularyDetail) {
            vocabularyLoader.cancelDetail()
            publishDetailState()
        }
        val controller = reader
        val loadJob = readerLoadJob
        invalidateReaderSession()
        val generation = readerSessionGeneration
        if (controller == null) {
            vocabularyStatusReady = true
            screen = Screen.Library
            refreshLibrary()
            return
        }
        // Stop new writes immediately; the Reader stays composed but frozen until the
        // accepted progress/recency/lookup/status writes finish.
        vocabularyStatusReady = false
        controller.freezeForExit()
        beginReaderExit(controller, loadJob, generation) {
            if (reader === controller) reader = null
            screen = Screen.Library
            refreshLibrary()
        }
    }

    /**
     * Invalidates any Reader route that has not published yet and drops the context
     * return target, so nothing from a superseded session can surface later.
     */
    private fun invalidateReaderSession() {
        readerSessionGeneration += 1
        contextOpenInFlight = false
        readerLoadJob?.cancel()
        readerLoadJob = null
        contextReturnUnitId = null
        settingsFromContextReader = false
    }

    /**
     * Drains one departing Reader before the route is allowed to complete.
     *
     * The controller was already closed so no new lookup/status can start. Its
     * admitted commit/promotion/status writes and the anchor/recency writes must all
     * settle before a newer Reader may load, otherwise an old anchor could overwrite
     * the newer restored position. [after] runs only while this route still owns the
     * screen generation.
     */
    private fun beginReaderExit(
        controller: ReaderController?,
        loadJob: Job?,
        generation: Int,
        after: suspend () -> Unit,
    ): Job {
        val prior = readerExitBarrier
        val barrier = viewModelScope.launch {
            prior?.join()
            loadJob?.join()
            controller?.freezeForExit()
            controller?.awaitAcceptedWrites()
            controller?.close()
            // Required data refresh is independent of route generation: whatever card
            // is open now (possibly another unit) and the collection must be re-read.
            // It never reopens or retargets a departed card.
            refreshVocabularyAfterReaderWrites()
            if (generation != readerSessionGeneration) return@launch
            try {
                after()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                this@AppViewModel.message =
                    "Reader did not close cleanly: ${error.message ?: "unknown error"}"
            }
        }
        readerExitBarrier = barrier
        readerExitActive = true
        barrier.invokeOnCompletion {
            if (readerExitBarrier === barrier) {
                readerExitBarrier = null
                readerExitActive = false
                // The Reader is really gone now; surface the request that was waiting
                // behind it, without navigating anywhere by itself.
                if (pendingShare != null) sharePromptVisible = true
            }
        }
        return barrier
    }

    private suspend fun awaitReaderExitBarrier() {
        readerExitBarrier?.join()
    }

    /**
     * Reads the authoritative current Vocabulary view after accepted Reader writes.
     *
     * The card that is currently open is re-read even if it is not the origin of the
     * departed Reader; a card the user already left is never re-opened. The list is
     * always refreshed, independently of whether the route generation changed.
     */
    private fun refreshVocabularyAfterReaderWrites() {
        val current = screen as? Screen.VocabularyDetail
        if (current != null) {
            vocabularyStatusReady = false
            vocabularyLoader.openDetail(current.lexicalUnitId)
            publishDetailState()
        } else {
            vocabularyStatusReady = true
        }
        refreshVocabulary()
    }

    /** Diag: reader exit barrier reference for share gating. */
    private val readerTransitionSettled: Boolean
        get() = !readerExitActive

    /**
     * Receives one already-parsed external Share.
     *
     * Only the first request is kept. A later Share while the slot is occupied or while
     * the editor owns an admitted write is refused with an actionable message instead of
     * silently replacing the earlier one.
     */
    fun onShareText(parsed: ShareTextParse) {
        when (parsed) {
            ShareTextParse.Ignored -> Unit
            is ShareTextParse.Rejected -> {
                // An explicit navigation action by the sender: the received content is
                // not adopted, and no stored draft or pending request is touched.
                consumeStartupResume()
                invalidatePendingAdmissions()
                message = parsed.message
            }
            is ShareTextParse.Accepted -> acceptSharedText(parsed)
        }
    }

    private fun acceptSharedText(parsed: ShareTextParse.Accepted) {
        if (urlReaderHandoffActive) {
            message = "The first article is opening. Share again when Prepare text is ready."
            return
        }
        // A Share is an explicit action, so it takes the one-shot startup decision before
        // the first Library snapshot can open a Reader over it.
        consumeStartupResume()
        invalidatePendingAdmissions()
        // Admission is decided BEFORE any slot/generation state is touched: a rejected
        // Share must never invalidate a previously admitted picker, confirmation or read.
        if (pendingShare != null || pendingShareReplace != null) {
            message = "A shared text is already waiting. Open it or cancel it before sharing another."
            return
        }
        // An admitted commit/persistence, an actual picker launch, its pending
        // confirmation or a queued result all own the single import slot.
        if (urlInput != null || importBusy || importPreparing || renameTarget != null ||
            pendingFileImport != null || queuedFileImport != null ||
            pickerLaunchPending
        ) {
            message = when {
                pickerLaunchPending ->
                    "A file picker is open. Choose or cancel it first, then share again."
                pendingFileImport != null || queuedFileImport != null ->
                    "A selected file is waiting. Finish or cancel that first, then share again."
                else ->
                    "Reader Huider is busy with another action. Try sharing the text again."
            }
            return
        }
        // A URL opens an overlay, which has no authority to read the network
        // or replace the draft until the user confirms and draft entry is safe.
        parsed.articleUrl?.let {
            urlInput = it
            return
        }
        // Only the very first restore attempt is an owner that may auto-adopt cold text.
        // A recovery retry or a later failure is not the initial restore.
        val ownedInitialRestore = !importDraftRestored &&
            !importDraftRecovering &&
            importDraftRecoveryError == null
        if (!importDraftEntryAllowed()) {
            // Restore/retry/error owns entry. Keep one visible request; only its own
            // initial restore, still owned by the same explicit navigation, may adopt it
            // without an explicit Open.
            pendingShare = PendingShareText(parsed.text, parsed.title, parsed.articleUrl)
            coldShareRestoreGeneration = if (ownedInitialRestore) restoreGeneration else null
            coldShareNavigationGeneration =
                if (ownedInitialRestore) explicitNavigationGeneration else null
            sharePromptVisible = true
            return
        }
        pendingShare = PendingShareText(parsed.text, parsed.title, parsed.articleUrl)
        coldShareRestoreGeneration = null
        coldShareNavigationGeneration = null
        sharePromptVisible = true
        if (reader != null) {
            // A live Reader owns the screen: do not force-close it or bypass its anchor
            // save. The pending text waits behind the normal Back route.
            return
        }
        if (!readerTransitionSettled) return
        if (screen is Screen.Library || screen is Screen.Import) {
            // The library (cold start or warm) and a blank editor are safe to adopt.
            // Any other explicit route keeps the request visible instead of navigating
            // over it; the user opens it from the notice.
            openPendingShareIfSafe()
        }
    }

    /**
     * Adopts the pending Share into the one editor when that cannot discard work.
     *
     * The editor may already be open with a nonblank text or a title: in that case the
     * normal replacement confirmation is raised instead of overwriting it. Nothing is
     * changed until that confirmation is accepted.
     */
    private fun openPendingShareIfSafe() {
        if (studioResultEditing) return
        val pending = pendingShare ?: return
        if (!shareAdmissionOpen()) return
        if (pending.articleUrl != null) {
            openSharedArticle(pending)
            return
        }
        val existing = importDraft
        if (existing.hasUnsavedDraft()) {
            // The existing explicit Replace/Cancel confirmation owns this decision. The
            // dialog is visible only when a screen that can render it is current. The
            // request moves into the confirmation slot; it is never kept in both places.
            pendingShareReplace = pending
            pendingShare = null
            sharePromptVisible = false
            return
        }
        adoptShare(pending)
    }

    /** The user explicitly opens the waiting Share (cold prompt or after closing Reader). */
    fun openPendingShare() {
        if (screen == Screen.TextStudio || studioResultEditing) return
        val pending = pendingShare ?: return
        if (reader != null) {
            // Hiding the notice is not cancellation: the text stays in memory and the
            // notice returns once the Reader is really gone.
            sharePromptVisible = false
            return
        }
        if (!importDraftEntryAllowed()) {
            // Do not hide the request: it must stay visible next to the recovery notice
            // so the user can retry/discard and then open it.
            sharePromptVisible = true
            return
        }
        if (!shareAdmissionOpen()) {
            sharePromptVisible = true
            return
        }
        val current = screen as? Screen.Library
        if (current == null && screen !is Screen.Import) {
            // A newer explicit route owns the screen; keep the request visible instead
            // of navigating over it.
            sharePromptVisible = true
            return
        }
        openPendingShareIfSafe()
    }

    /** Dismisses the visible notice; the request itself is kept for a later explicit open. */
    fun hidePendingSharePrompt() {
        if (pendingShare == null) return
        sharePromptVisible = false
    }

    fun cancelPendingShare() {
        pendingShare = null
        pendingShareReplace = null
        coldShareRestoreGeneration = null
        sharePromptVisible = false
    }

    fun confirmShareReplace() {
        val pending = pendingShareReplace ?: return
        // Full admission is re-checked at execution time, not only when the dialog opened.
        if (!shareAdmissionOpen()) {
            // Keep the pending request and the decision; only the preview may be stale.
            pendingShareReplace = pending
            return
        }
        if (!importDraftEntryAllowed()) return
        pendingShareReplace = null
        adoptShare(pending)
    }

    fun cancelShareReplace() {
        // Cancel is not destructive: the old draft and its snapshot stay exactly as they
        // were, and the Share request is dropped explicitly.
        pendingShareReplace = null
        pendingShare = null
        coldShareRestoreGeneration = null
        sharePromptVisible = false
    }

    /**
     * Validates the candidate with the existing bounded preparation before it may
     * replace anything.
     *
     * The current draft, its title, provenance, preview and saved snapshot stay exactly
     * as they are until the candidate has parsed and passed every existing validation.
     * Preparation uses the same [ImportOwner] and [preparationMutex] as every editor
     * preview, so a superseded or newer edit wins by generation. No database write
     * happens here; the normal commit actions remain the only writers.
     *
     * Ownership is the single [ImportOwner] token in [shareOperationToken]: every
     * cancellation or supersession path advances that owner, which synchronously makes
     * this operation non-owning. The token is therefore never left set by a cancelled
     * coroutine, and an older completion cannot clear or publish over a newer operation.
     */
    private fun adoptShare(pending: PendingShareText) {
        if (sharePreparationActive) return
        val retainedDraft = importDraft
        val retainedPreview = importPreview
        val candidate = ImportDraft(
            sourceKind = DocumentSourceKind.PASTE,
            sourceName = SHARED_SOURCE_NAME,
            title = pending.title,
            text = pending.text,
            original = null,
        )
        // A Share replaces any in-flight file read/preview: its token dies here.
        val token = importOwner.begin()
        shareOperationToken = token
        importPreparing = true
        // The request is consumed only once this operation owns preparation. The visible
        // notice is hidden because the editor now shows the staged candidate.
        pendingShare = null
        pendingShareReplace = null
        coldShareRestoreGeneration = null
        sharePromptVisible = false
        screen = Screen.Import
        publishPreview(ImportPreview.Checking)
        val started = viewModelScope.launch {
            try {
                when (val prepared = prepareHeavy(candidate)) {
                    is HeavyPreparation.Invalid -> {
                        if (!importOwner.owns(token)) return@launch
                        finishShareOperation(token)
                        // Nothing was replaced: restore the exact prior draft and derive
                        // its preview again so the editor stays usable for a retry.
                        importDraft = retainedDraft
                        if (retainedDraft != null) {
                            preview(retainedDraft)
                        } else {
                            publishPreview(retainedPreview)
                            screen = Screen.Library
                        }
                        message = prepared.message
                    }
                    is HeavyPreparation.Ready -> {
                        if (!importOwner.owns(token)) return@launch
                        finishShareOperation(token)
                        shortenAdaptation = false
                        importDraft = candidate
                        publishPreview(
                            ImportPreview.Ready(prepared.document, prepared.wordCount),
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                // The token is released synchronously by whoever advanced the owner; this
                // coroutine must not publish or clear a newer operation.
                throw cancelled
            } catch (error: Exception) {
                if (!importOwner.owns(token)) return@launch
                finishShareOperation(token)
                importDraft = retainedDraft
                if (retainedDraft != null) {
                    preview(retainedDraft)
                } else {
                    publishPreview(retainedPreview)
                    screen = Screen.Library
                }
                message = error.message ?: "Could not prepare the shared text."
            }
        }
        importOwner.attach(token, started)
    }

    /** Releases this operation's state only while it still owns the importer. */
    private fun finishShareOperation(token: Int) {
        if (!importOwner.owns(token)) return
        if (shareOperationToken == token) shareOperationToken = null
        importPreparing = false
    }

    /**
     * Cancels any in-flight Share preparation as part of a competing operation.
     *
     * Called synchronously by every path that advances [ImportOwner] for another purpose
     * (editor Back, a new share, a picker, a commit), so the cancelled candidate is
     * discarded exactly like the existing editor Back behaviour and never lingers as
     * hidden pending text.
     */
    private fun cancelSharePreparation() {
        shareOperationToken = null
        importPreparing = false
    }

    /** The existing replacement rule, extended to a title-only draft. */
    private fun ImportDraft?.hasUnsavedDraft(): Boolean =
        this != null && (text.isNotBlank() || title.isNotBlank())

    /**
     * Offers a held Share once the saved draft restore has settled.
     *
     * Called from the existing restore/resume and discard paths only; a request waiting
     * behind an unreadable snapshot stays exactly there until the user resolves it.
     */
    private fun resumePendingShareAfterRestore() {
        if (pendingShare == null || !importDraftEntryAllowed()) return
        // Auto-adoption belongs only to the very restore attempt and the very navigation
        // intent that received the cold Share. A retry (new restore generation), a later
        // failure or any newer explicit navigation leaves only the visible request for an
        // explicit Open.
        val ownedColdRestore = coldShareRestoreGeneration == restoreGeneration &&
            coldShareRestoreGeneration != null &&
            coldShareNavigationGeneration == explicitNavigationGeneration &&
            screen is Screen.Library &&
            renameTarget == null &&
            pendingFileImport == null &&
            !pickerLaunchPending &&
            !importBusy
        coldShareRestoreGeneration = null
        coldShareNavigationGeneration = null
        if (!ownedColdRestore) {
            // Never hide the request here: the notice keeps it actionable, and the user
            // can still discard/recover the draft and then open it explicitly.
            sharePromptVisible = true
            return
        }
        sharePromptVisible = false
        if (reader == null && readerTransitionSettled) openPendingShareIfSafe()
    }

    //
    // One ownership boundary covers preparation, editing and saving. Every async step
    // runs under the same [ImportOwner], which owns a single cancelable Job and a
    // generation. Only the owner may publish a result, and a superseded owner publishes
    // nothing: a cancelled job is a convenience, the generation is the guarantee.

    /**
     * The owner of the current import operation.
     *
     * Starting any new operation ([begin]) cancels and invalidates the previous one by
     * incrementing [generation]. A step may only publish while it still holds the
     * current generation, which is checked *before* admission as well as after.
     */
    private inner class ImportOwner {
        private var generation = 0
        private var job: kotlinx.coroutines.Job? = null

        /** Cancels the previous operation and returns the token of the new one. */
        fun begin(): Int {
            job?.cancel()
            job = null
            generation += 1
            return generation
        }

        fun finish(token: Int) {
            check(owns(token))
            job = null
            generation += 1
        }

        fun owns(token: Int): Boolean = token == generation

        /** The current owner token, for callers that must not hold another boolean. */
        val current: Int get() = generation

        /** Records the Job for [token] so a later [begin] can cancel it. */
        fun attach(token: Int, newJob: kotlinx.coroutines.Job) {
            if (token == generation) job = newJob else newJob.cancel()
        }
    }

    private val importOwner = ImportOwner()

    /**
     * The one bound on heavy document preparation.
     *
     * [net.awkay.spanishreader.poc05a.document.TxtImporter.importText] and
     * [storedWordCount] are synchronous CPU work, so cancelling a coroutine cannot stop
     * a parse that has already started. This mutex is what actually limits concurrency:
     * one preparation runs at a time and superseded requests waiting behind it are
     * cancelled while they are still suspended on the lock, so at most one obsolete
     * parse can be finishing and only the latest pending request runs next.
     *
     * Preview and commit both use it, so a commit never competes with a preview parse.
     */
    private val preparationMutex = Mutex()

    /** The result of one bounded preparation, including the count computed in the worker. */
    private sealed interface HeavyPreparation {
        data class Ready(
            val document: net.awkay.spanishreader.poc05a.document.Document,
            val wordCount: Int,
        ) : HeavyPreparation
        data class Invalid(val message: String) : HeavyPreparation
    }

    /**
     * Parses, validates and counts one draft as a single bounded background operation.
     *
     * The word count is produced here, inside the worker and under the same lock, rather
     * than after returning to the main thread. Cancellation is checked before and after
     * acquiring the lock, so a request that was superseded while queued never runs.
     */
    private suspend fun prepareHeavy(draft: ImportDraft): HeavyPreparation =
        withContext(Dispatchers.IO) {
            currentCoroutineContext().ensureActive()
            preparationMutex.withLock {
                currentCoroutineContext().ensureActive()
                importTestSeams.beforePrepare?.invoke()
                when (val prepared = prepareImport(draft)) {
                    is ImportPreparation.Invalid -> HeavyPreparation.Invalid(prepared.message)
                    is ImportPreparation.Ready -> {
                        val document = prepared.document
                        // Same validation the commit used to repeat on the main thread.
                        val problem = importProblem(document)
                        if (problem != null) {
                            HeavyPreparation.Invalid(problem)
                        } else {
                            HeavyPreparation.Ready(document, document.storedWordCount())
                        }
                    }
                }
            }
        }

    /**
     * Test-only seams, used only by instrumentation to hold or fail one async boundary.
     * Production never sets them, so the flow is unchanged outside tests.
     */
    internal val importTestSeams = ImportTestSeams()

    /**
     * The one preparation draft. It survives Back/reopen because it belongs to the
     * ViewModel, and it is intentionally not persisted anywhere else.
     */
    var importDraft: ImportDraft? by mutableStateOf(null)
        private set

    /** What the editor should show for [importDraft]. */
    var importPreview: ImportPreview by mutableStateOf(ImportPreview.Empty)
        private set

    /** Set while a TXT file is being read and decoded. */
    var importPreparing: Boolean by mutableStateOf(false)
        private set

    /** Set while an admitted commit is in flight. Freezes editing, Back and navigation. */
    var importSaving: Boolean by mutableStateOf(false)
        private set

    /** A file picked while a nonempty draft existed; the user must confirm replacing it.
     *
     * This is deliberately separate from [queuedFileImport]: a confirmation dialog must
     * never appear for a pick that is still waiting on the restore.
     */
    var pendingFileImport: PendingFileImport? by mutableStateOf(null)
        private set

    /** The single Share request held in memory until it is opened or cancelled. */
    var pendingShare: PendingShareText? by mutableStateOf(null)
        private set

    /** True while the Share notice is currently surfaced to the user. */
    var sharePromptVisible: Boolean by mutableStateOf(false)
        private set

    /** A Share waiting for the existing-style replace confirmation over a draft. */
    var pendingShareReplace: PendingShareText? by mutableStateOf(null)
        private set

    /** True while a Share candidate is being validated before replacing the draft. */
    private var shareOperationToken: Int? = null

    /** True while the initial draft restore is the only owner of cold Share adoption. */
    private var coldShareRestoreGeneration: Int? = null

    /** The explicit navigation intent that owned the cold Share, or null. */
    private var coldShareNavigationGeneration: Int? = null

    /** Restore attempt identity; a retry is never the original cold restore. */
    private var restoreGeneration: Int = 0

    /** Identity of the current explicit navigation intent. */
    private var explicitNavigationGeneration: Int = 0

    /**
     * True while the one registered system picker owns the import slot.
     *
     * The retained ViewModel owns this slot, not the composition: an Activity recreation
     * with the picker in front must not lose the outstanding launch, because the result
     * still belongs to it. The launcher is only started after admission, so a rejected
     * Share can never invalidate it.
     */
    var pickerLaunchPending: Boolean by mutableStateOf(false)
        private set

    /** True while the current Share candidate preparation still owns the importer. */
    private val sharePreparationActive: Boolean
        get() = shareOperationToken?.let { it == importOwner.current } == true

    /**
     * Full admission predicate for adopting a Share right now.
     *
     * It is evaluated both when the notice is rendered and again at execution time, so a
     * recovery error, running retry, Reader barrier, picker/replace dialog or admitted
     * write cannot be bypassed by a stale confirmation.
     */
    private fun shareAdmissionOpen(): Boolean =
        urlInput == null && !studioOwnsImporter &&
        importDraftEntryAllowed() &&
            !importBusy &&
            !importPreparing &&
            !sharePreparationActive &&
            !importDraftRecovering &&
            reader == null &&
            readerTransitionSettled &&
            renameTarget == null &&
            pendingFileImport == null &&
            queuedFileImport == null &&
            !pickerLaunchPending &&
            !vocabularyStatusBusy

    /** True when the pending Share may be opened without disturbing another flow. */
    val sharePromptCanOpen: Boolean
        get() = pendingShare != null &&
            (screen is Screen.Library || screen is Screen.Import) &&
            shareAdmissionOpen()

    /**
     * Why the visible pending Share currently cannot be opened, or null when it can.
     * The notice uses this to stay actionable instead of silently doing nothing.
     */
    val sharePromptBlockedReason: String?
        get() {
            if (pendingShare == null) return null
            return when {
                reader != null ->
                    "Leave the Reader with Back first; the shared text stays waiting."
                importDraftRecoveryError != null ->
                    "Restore or discard the saved draft below, then open the shared text."
                importDraftRecovering -> "The saved draft is being read. Try again in a moment."
                importBusy -> "Another import action is in progress. Try again in a moment."
                sharePreparationActive -> "The shared text is being prepared."
                pickerLaunchPending ->
                    "A file picker is open. Choose or cancel it first."
                pendingFileImport != null || queuedFileImport != null ->
                    "A selected file is waiting. Resolve it first."
                renameTarget != null -> "Close the rename dialog first."
                !readerTransitionSettled -> "The Reader is still saving. Try again in a moment."
                else -> null
            }
        }

    /** True while an active Reader session makes the Share prompt informational only. */
    val shareBlockedByReader: Boolean
        get() = reader != null

    /**
     * A file picked before the saved draft was read. It is queued silently and only
     * becomes a replacement decision after the restore settles.
     */
    var queuedFileImport: Uri? by mutableStateOf(null)
        private set

    /**
     * Monotonic identity of the snapshot currently on disk.
     *
     * Every successful save or clear advances it. A deferred cleanup remembers the
     * generation it failed at, so a retry can prove it still owns the snapshot it meant
     * to delete and can never erase a newer draft.
     */
    private var draftStoreGeneration: Int = 0

    /** Generation the pending cleanup failed at, or null when nothing is pending. */
    private var pendingCleanupGeneration: Int? = null

    /**
     * Takes ownership of the snapshot before any admitted replace or remove.
     *
     * It advances the generation and drops the previous cleanup intent *before* the store
     * is touched. This matters because [ImportDraftStore.save] commits its replacement in
     * `finishWrite` before the readback verification: a "failed" save may already have
     * written a newer snapshot. Invalidation therefore cannot depend on the reported
     * outcome, or an old cleanup could later delete that newer draft.
     */
    private fun beginSnapshotMutation() {
        draftStoreGeneration += 1
        importDraftCleanupPending = false
        pendingCleanupGeneration = null
    }

    /**
     * True until the saved snapshot has been read once.
     *
     * Import entry is gated on this so a fresh ViewModel cannot let a new paste or TXT
     * overwrite the disk snapshot before the restore has had a chance to run. Library and
     * Reader startup are unaffected: only the import entry points wait.
     */
    var importDraftRestored: Boolean by mutableStateOf(false)
        private set

    /** Set while the restored draft is being read off the main thread. */
    var importDraftRestoring: Boolean by mutableStateOf(false)
        private set

    /**
     * Non-null when a saved draft exists but could not be read.
     *
     * While this is set, import entry and the replacement dialog stay gated and the
     * snapshot bytes are left untouched until the user chooses retry or discard.
     */
    var importDraftRecoveryError: String? by mutableStateOf(null)
        private set

    /** True while a recovery retry is running. */
    var importDraftRecovering: Boolean by mutableStateOf(false)
        private set

    /** Set while the snapshot is being written on explicit editor exit. */
    var importDraftPersisting: Boolean by mutableStateOf(false)
        private set

    /** True when a committed import left a stale snapshot that still needs clearing. */
    var importDraftCleanupPending: Boolean by mutableStateOf(false)
        private set

    /**
     * An admitted write or an explicit duplicate decision owns the editor slot.
     * Back can cancel a decision, while a write must settle before leaving.
     */
    val importBusy: Boolean get() = importSaving || importDraftPersisting || pendingImportDuplicate != null

    data class PendingImportDuplicate internal constructor(
        val duplicate: ImportAdmission.Duplicate,
        val openAfterCommit: Boolean,
        internal val owner: Int,
        internal val draft: ImportDraft,
        internal val prepared: Document,
    )

    var pendingImportDuplicate: PendingImportDuplicate? by mutableStateOf(null)
        private set

    /**
     * Serializes every store operation (load, save, clear, discard, cleanup).
     *
     * The store itself is not re-entrant: a save and a clear racing would let the older
     * result win. One mutex means a stale retry can never delete a newer snapshot.
     */
    private val draftStoreMutex = kotlinx.coroutines.sync.Mutex()

    /**
     * The one admission boundary for store mutation.
     *
     * A save, clear, discard or cleanup may not start while a commit or another store
     * write is admitted. Retry paths use this too, so a retry can never run during a
     * commit and erase the snapshot that commit is about to write.
     */
    private fun draftStoreAdmissionOpen(): Boolean = !importBusy && !studioOwnsImporter && urlInput == null

    init {
        // Started here, after every piece of import state is initialized. A ViewModel
        // constructor publishes itself to `viewModels()` before init finishes, so code
        // that runs earlier can observe uninitialized state.
        restoreImportDraftOnce()
    }

    /**
     * Reads the saved draft once, entirely off the main thread.
     *
     * Loading and TXT reconstruction both happen on IO: reconstruction parses the decoded
     * source, which is CPU work that must not run on Main. A failed reconstruction is a
     * recovery error, not a silent loss of provenance. Nothing navigates and Library
     * stays usable; only import entry waits for the restore.
     */
    private fun restoreImportDraftOnce() {
        importDraftRestoring = true
        val attempt = restoreGeneration
        viewModelScope.launch {
            try {
                applyRestoreOutcome(loadSavedDraft())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                importDraftRecoveryError = error.message ?: "Could not restore the saved draft"
            } finally {
                importDraftRestoring = false
                importDraftRestored = true
            }
            if (attempt == restoreGeneration) resumeQueuedFileAfterRestore()
        }
    }

    /** The restore outcome, including "nothing was saved". */
    private sealed interface RestoreOutcome {
        data class Restored(val draft: ImportDraft) : RestoreOutcome
        data object NothingSaved : RestoreOutcome
        data class Unreadable(val reason: String) : RestoreOutcome
    }

    /**
     * Loads and reconstructs the saved draft entirely on IO, under the store mutex.
     *
     * Reconstruction is CPU work (it parses the decoded TXT source), so it belongs with
     * the load rather than on Main after it.
     */
    private suspend fun loadSavedDraft(): RestoreOutcome = withContext(Dispatchers.IO) {
        draftStoreMutex.withLock {
            when (val loaded = container.importDraftStore.load()) {
                is ImportDraftStore.LoadResult.Loaded -> when (val rebuilt = loaded.snapshot.toDraft()) {
                    is DraftRestore.Restored -> RestoreOutcome.Restored(rebuilt.draft)
                    is DraftRestore.Failed -> RestoreOutcome.Unreadable(rebuilt.reason)
                }
                ImportDraftStore.LoadResult.Missing -> RestoreOutcome.NothingSaved
                is ImportDraftStore.LoadResult.Corrupt -> RestoreOutcome.Unreadable(loaded.reason)
                is ImportDraftStore.LoadResult.Failed -> RestoreOutcome.Unreadable(loaded.reason)
            }
        }
    }

    /** Adopts a restore result only when nothing was typed in the meantime. */
    private fun applyRestoreOutcome(outcome: RestoreOutcome) {
        when (outcome) {
            is RestoreOutcome.Restored -> {
                if (importDraft == null) {
                    shortenAdaptation = false
                    importDraft = outcome.draft
                    preview(outcome.draft)
                }
            }
            RestoreOutcome.NothingSaved -> Unit
            is RestoreOutcome.Unreadable -> importDraftRecoveryError = outcome.reason
        }
    }

    /**
     * True when the saved draft has settled into a usable state.
     *
     * Every path that may replace the snapshot (paste, picker, replacement confirmation)
     * reads this one predicate, so rendering and admission cannot drift apart.
     */
    fun importDraftEntryAllowed(): Boolean =
        !libraryMutationSaving && deleteTarget == null && importDraftRestored && !importDraftRecovering && importDraftRecoveryError == null

    /** A file picked while the restore ran must not be dropped. */
    private fun resumeQueuedFileAfterRestore() {
        resumePendingShareAfterRestore()
        val queued = queuedFileImport ?: return
        // A queued pick becomes a real replacement decision only once the saved draft is
        // readable. While it is not, the URI stays queued and no dialog is shown.
        if (!importDraftEntryAllowed()) return
        queuedFileImport = null
        importTxt(queued)
    }

    /** Retries the restore after a failure, without touching the stored bytes. */
    fun retryImportDraftRecovery() {
        if (importDraftRecovering || !draftStoreAdmissionOpen()) return
        importDraftRecoveryError = null
        // A retry is a new restore attempt, not the initial cold restore that may have
        // owned a pending Share.
        restoreGeneration += 1
        val attempt = restoreGeneration
        coldShareRestoreGeneration = null
        // Keep the entry gate closed for the whole retry: `importDraftRestored` is already
        // true, so only `importDraftRecovering` can hold it shut.
        importDraftRecovering = true
        viewModelScope.launch {
            try {
                applyRestoreOutcome(loadSavedDraft())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                importDraftRecoveryError = error.message ?: "Could not restore the saved draft"
            } finally {
                importDraftRecovering = false
                importDraftRestored = true
            }
            if (attempt == restoreGeneration) resumeQueuedFileAfterRestore()
        }
    }

    /**
     * Retries clearing a snapshot left behind by a committed import.
     *
     * It only proceeds when the snapshot on disk is still the one the failed cleanup
     * owned. If a newer draft has replaced it, the pending cleanup is invalidated instead
     * of deleting that newer draft.
     */
    fun retryDraftCleanup() {
        if (!importDraftCleanupPending || !draftStoreAdmissionOpen()) return
        val ownedGeneration = pendingCleanupGeneration
        // Freeze the flow for the same reason a save does: the clear owns the store.
        importDraftPersisting = true
        viewModelScope.launch {
            try {
                // Ownership check and clear happen under one lock, so nothing can replace
                // the snapshot between proving ownership and deleting it.
                val ownership = withContext(Dispatchers.IO) {
                    draftStoreMutex.withLock {
                        if (ownedGeneration != draftStoreGeneration) {
                            null
                        } else {
                            container.importDraftStore.clear()
                        }
                    }
                }
                if (ownership == null) {
                    // A newer snapshot replaced the one this cleanup failed on. Deleting it
                    // would destroy real user text, so the stale intent is dropped.
                    importDraftCleanupPending = false
                    pendingCleanupGeneration = null
                    return@launch
                }
                when (ownership) {
                    ImportDraftStore.SaveResult.Saved -> {
                        importDraftCleanupPending = false
                        pendingCleanupGeneration = null
                    }
                    is ImportDraftStore.SaveResult.Failed ->
                        message = "Saved draft could not be cleared: ${ownership.reason}"
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                message = "Saved draft could not be cleared: ${error.message ?: "unknown error"}"
            } finally {
                importDraftPersisting = false
            }
        }
    }

    /**
     * Explicitly discards an unreadable snapshot so the user can start clean.
     *
     * This is the only path that removes bytes the store could not read; until the user
     * chooses it, the file is left exactly as it is.
     */
    fun discardUnreadableImportDraft() {
        if (!draftStoreAdmissionOpen() || importDraftRecovering) return
        // A removal attempt also takes ownership, for the same unknown-outcome reason.
        beginSnapshotMutation()
        importDraftPersisting = true
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    draftStoreMutex.withLock { container.importDraftStore.clear() }
                }
                when (result) {
                    ImportDraftStore.SaveResult.Saved -> {
                        importDraftRecoveryError = null
                        // Ownership was already advanced before the attempt.
                        resumePendingShareAfterRestore()
                    }
                    is ImportDraftStore.SaveResult.Failed ->
                        message = "Could not discard the saved draft: ${result.reason}"
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                message = "Could not discard the saved draft: ${error.message ?: "unknown error"}"
            } finally {
                importDraftPersisting = false
            }
        }
    }

    /**
     * Opens Paste in the shared editor. An existing draft is kept so Back and reopen do
     * not lose it; only the source kind is guaranteed to be a paste when there was none.
     */
    fun showPasteEditor() {
        if (studioOwnsImporter || urlInput != null) return
        consumeStartupResume()
        invalidatePendingAdmissions()
        // An admitted commit or persistence owns the flow; a competing entry must not start.
        if (importBusy) return
        // A restore that has not settled (or is being retried) would be overwritten by a
        // fresh empty draft, and an unreadable snapshot must not be replaced until the
        // user chooses what to do.
        if (!importDraftEntryAllowed()) return
        // A paste session invalidates any file read or preview still in flight.
        importOwner.begin()
        cancelSharePreparation()
        if (importDraft == null) {
            shortenAdaptation = false
            importDraft = ImportDraft(
                sourceKind = DocumentSourceKind.PASTE,
                sourceName = PASTE_SOURCE_NAME,
                title = "",
                text = "",
            )
        }
        screen = Screen.Import
        importDraft?.let { preview(it) }
    }

    private fun canEditImport(): Boolean =
        urlInput == null && !importBusy && !importPreparing &&
            (screen == Screen.Import || screen == Screen.TextStudio && studioMode == StudioMode.ADAPT)

    private fun exitAdaptationForEdit() {
        if (screen == Screen.TextStudio) screen = Screen.Import
    }

    fun setImportTitle(title: String) {
        if (!canEditImport()) return
        val draft = importDraft ?: return
        if (draft.title == title) return
        exitAdaptationForEdit()
        importDraft = draft.copy(title = title, titleIsSuggested = false)
        schedulePreview()
    }

    fun setImportText(text: String) {
        if (!canEditImport()) return
        val draft = importDraft ?: return
        if (draft.text == text) return
        exitAdaptationForEdit()
        val title = if (draft.titleIsSuggested) suggestedPasteTitle(text) else draft.title
        importDraft = draft.copy(text = text, title = title)
        schedulePreview()
    }

    fun clearImportText() {
        if (!canEditImport()) return
        val draft = importDraft ?: return
        exitAdaptationForEdit()
        val title = if (draft.titleIsSuggested) "" else draft.title
        if (studioResultEditing) {
            // Clear explicitly leaves result review. The previous original remains
            // on disk until the ordinary draft save/commit replaces it.
            studioEdit = null
            confirmDiscardStudioResult = false
            adaptedLevel = null
            shortenAdaptation = false
            importDraft = ImportDraft(DocumentSourceKind.PASTE, PASTE_SOURCE_NAME, "", "")
        } else {
            importDraft = draft.copy(text = "", title = title)
        }
        schedulePreview()
    }

    /**
     * The single exit from the editor, used by the toolbar arrow and system Back.
     *
     * Leaving cancels the owned operation, so a read or preview that finishes later
     * cannot publish onto the Library or onto a draft the user typed after returning.
     * A draft is kept; an in-flight read's result is discarded, not applied.
     */
    fun leaveImportEditor() {
        if (studioResultEditing && pendingImportDuplicate == null) {
            if (!importBusy) confirmDiscardStudioResult = true
            return
        }
        pendingImportDuplicate?.let {
            cancelImportDuplicate(it)
            return
        }
        if (importBusy) return
        // Cancel anything in flight first, then freeze and capture the draft that is
        // actually on screen. Nothing may publish between capture and navigation.
        importOwner.begin()
        // The owner advanced, so an in-flight Share candidate is no longer owning and is
        // discarded exactly like a normal editor Back; its token cannot linger.
        cancelSharePreparation()
        dropStalePreview()
        val draft = importDraft
        // Ownership changes here, before the write is even attempted: whatever the store
        // reports, the old cleanup intent no longer has a claim on the snapshot.
        beginSnapshotMutation()
        importDraftPersisting = true
        viewModelScope.launch {
            try {
                // The whole store operation runs under the same mutex as load/clear, so a
                // stale retry or a concurrent cleanup cannot interleave with this write.
                val result = withContext(Dispatchers.IO) {
                    draftStoreMutex.withLock { persistOrClear(draft) }
                }
                when (result) {
                    is ImportDraftStore.SaveResult.Saved -> showLibrary()
                    is ImportDraftStore.SaveResult.Failed -> {
                        // Stay in the editor with the text intact; nothing was lost.
                        message = "Draft could not be saved: ${result.reason}"
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                message = "Draft could not be saved: ${error.message ?: "unknown error"}"
            } finally {
                importDraftPersisting = false
            }
        }
    }

    /**
     * Writes the snapshot for a nonempty draft, or removes it when nothing meaningful is
     * left. A draft with text but a blank title is still worth keeping, so only an empty
     * text and title together clear the file.
     */
    private fun persistOrClear(draft: ImportDraft?): ImportDraftStore.SaveResult {
        if (draft == null || draft.toSnapshot().isEmpty) {
            return container.importDraftStore.clear()
        }
        return container.importDraftStore.save(draft.toSnapshot())
    }

    /**
     * Reads and decodes a picked TXT off the main thread and opens it in the same
     * editor without any DB write.
     *
     * Nothing is read when the user cancels, and a file picked while a nonempty draft
     * exists is not applied silently: it waits for an explicit replace confirmation.
     *
     * A direct caller (a test) is not a registry result, so it must never be mistaken for
     * one: while a real launch is outstanding an unidentified import is ignored.
     */
    fun importTxt(uri: Uri) {
        if (pickerLaunchPending) return
        adoptPickedFile(uri)
    }

    /**
     * The real `ActivityResult` callback of the one registered picker.
     *
     * The retained ViewModel, not the composition, owns the launch slot, so an Activity
     * recreation cannot lose it. A callback for the outstanding launch consumes it
     * exactly once before any decision: a null result (cancellation) only releases the
     * slot, a duplicate callback finds nothing and is ignored, and a URI runs the same
     * safe entry gates as any other picked file. A non-null result with no outstanding
     * launch can only be a registry result restored after process death; it takes the
     * normal safe import/recovery entry instead of leaving a phantom owner.
     */
    fun finishPickerResult(uri: Uri?) {
        pickerLaunchPending = false
        // A non-null result may be restored after process death. It still needs
        // admission at the same boundary as an ordinary picker callback.
        if (uri != null) adoptPickedFile(uri)
    }

    private fun adoptPickedFile(uri: Uri) {
        if (urlInput != null) {
            message = "Finish or cancel the web article import, then select the file again."
            return
        }
        if (studioOwnsImporter) {
            message = "Finish or leave the AI editor, then select the file again."
            return
        }
        consumeStartupResume()
        invalidatePendingAdmissions()
        if (importBusy) return
        // A Share request already owns the slot: refuse explicitly instead of replacing.
        if (pendingShare != null || pendingShareReplace != null) {
            message = "A shared text is waiting. Open it or cancel it before loading a file."
            return
        }
        if (pendingFileImport != null) {
            // The existing confirmation is the slot owner; never queue a duplicate result.
            message = "A selected file is waiting. Confirm or cancel it first."
            return
        }
        // A file picked before the restore settles is queued, never treated as an
        // approved replacement.
        if (!importDraftEntryAllowed()) {
            queuedFileImport = uri
            return
        }
        val existing = importDraft
        if (existing.hasUnsavedText()) {
            pendingFileImport = PendingFileImport(uri)
            return
        }
        loadFileIntoEditor(uri)
    }

    /**
     * Admits the one system picker launch and takes the slot for it.
     *
     * The caller must start the launcher only when this returns true, and must release
     * the slot through [cancelPickerLaunch] if starting it fails. Admission is checked
     * before any state is touched, so a refused launch never invalidates an admitted
     * Share preparation, file confirmation or read.
     */
    fun beginPickerLaunch(): Boolean {
        if (!pickerAdmissionOpen()) return false
        pickerLaunchPending = true
        return true
    }

    /** The picker could not start, or its result was already consumed: free the slot. */
    fun cancelPickerLaunch() {
        pickerLaunchPending = false
    }

    /**
     * True when a picker may take the slot: the saved draft is readable and nothing else
     * (Share candidate, file confirmation, queued file, busy write) owns the importer.
     */
    private fun pickerAdmissionOpen(): Boolean =
        urlInput == null && !studioOwnsImporter &&
            importDraftEntryAllowed() &&
            !importBusy &&
            !importPreparing &&
            !sharePreparationActive &&
            !importDraftRecovering &&
            renameTarget == null &&
            pendingShare == null &&
            pendingShareReplace == null &&
            pendingFileImport == null &&
            queuedFileImport == null &&
            !pickerLaunchPending &&
            !vocabularyStatusBusy

    fun confirmReplaceWithPendingFile() {
        if (importBusy || studioOwnsImporter || urlInput != null) return
        // Same gate as the picker: no replacement until the saved draft is readable.
        if (!importDraftEntryAllowed()) return
        val pending = pendingFileImport ?: return
        if (pendingShare != null || pendingShareReplace != null) return
        pendingFileImport = null
        loadFileIntoEditor(pending.uri)
    }

    fun cancelReplaceWithPendingFile() {
        pendingFileImport = null
    }

    /** Drops a file that was queued before the restore settled. */
    fun cancelQueuedFileImport() {
        queuedFileImport = null
    }

    /**
     * Admitted file read.
     *
     * Entering the loading state happens synchronously, so the editor is already the
     * active screen and Back is available while the provider is slow. The existing
     * draft stays untouched until the read actually succeeds.
     */
    private fun loadFileIntoEditor(uri: Uri) {
        if (importBusy || studioOwnsImporter || urlInput != null) return
        val retainedDraft = importDraft
        val token = importOwner.begin()
        cancelSharePreparation()
        importPreview = ImportPreview.Empty
        importPreparing = true
        // Own the screen immediately: a slow provider must not leave the user on
        // Library with a read running that could later replace their work.
        screen = Screen.Import
        val started = viewModelScope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) { readDocumentFile(uri) }
                // Ownership is checked before anything is published.
                if (!importOwner.owns(token)) return@launch
                shortenAdaptation = false
                importDraft = loaded
                importPreparing = false
                preview(loaded)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (!importOwner.owns(token)) return@launch
                importPreparing = false
                // A failed read must not destroy the draft the user already had, and it
                // must not leave that draft unable to save: restore its preview so the
                // retained text can be committed again without editing it.
                if (retainedDraft != null) {
                    preview(retainedDraft)
                }
                message = error.message ?: "File import failed"
            }
        }
        importOwner.attach(token, started)
    }

    /** Start reading after a new insert or an explicit duplicate decision. */
    fun startReadingImport() {
        invalidatePendingAdmissions()
        commitImport(openAfterCommit = true)
    }

    /** Save for later: commit once, then return to Library without opening or marking it. */
    fun saveImportForLater() {
        invalidatePendingAdmissions()
        commitImport(openAfterCommit = false)
    }

    fun cancelImportDuplicate(pending: PendingImportDuplicate) {
        if (pendingImportDuplicate !== pending) return
        pendingImportDuplicate = null
        importOwner.begin()
    }

    fun confirmImportDuplicate(pending: PendingImportDuplicate, resetPosition: Boolean) {
        if (pendingImportDuplicate !== pending) return
        if (!importOwner.owns(pending.owner) || screen != Screen.Import || importDraft !== pending.draft) {
            pendingImportDuplicate = null
            return
        }
        if (reader != null || !readerTransitionSettled) {
            cancelImportDuplicate(pending)
            message = "Wait for the Reader to finish, then try importing again."
            return
        }
        pendingImportDuplicate = null
        commitImport(pending.openAfterCommit, pending, resetPosition)
    }

    /** One admitted operation owns the write and the post-commit snapshot cleanup. */
    private fun commitImport(
        openAfterCommit: Boolean,
        pending: PendingImportDuplicate? = null,
        resetPosition: Boolean = false,
    ) {
        if (importBusy || urlInput != null || screen != Screen.Import) return
        val draft = importDraft ?: return
        val token = importOwner.begin()
        cancelSharePreparation()
        var readyPreview = importPreview as? ImportPreview.Ready
        importSaving = true
        publishPreview(ImportPreview.Checking)
        val started = viewModelScope.launch {
            try {
                val document = pending?.prepared ?: when (val prepared = prepareHeavy(draft)) {
                    is HeavyPreparation.Invalid -> throw InvalidImportText(prepared.message)
                    is HeavyPreparation.Ready -> {
                        readyPreview = readyPreview ?: ImportPreview.Ready(prepared.document, prepared.wordCount)
                        prepared.document
                    }
                }
                if (!importOwner.owns(token)) return@launch
                val admission = withContext(Dispatchers.IO) {
                    importTestSeams.beforeWrite?.invoke()
                    if (pending == null) {
                        container.userRepository.admitImport(document, draft.sourceKind)
                    } else {
                        val id = container.userRepository.confirmImportDuplicate(
                            pending.duplicate,
                            resetPosition,
                            restorationDocument = document,
                        )
                        ImportAdmission.Committed(id)
                    }
                }
                if (!importOwner.owns(token)) return@launch
                val id = when (admission) {
                    is ImportAdmission.Duplicate -> {
                        pendingImportDuplicate = PendingImportDuplicate(admission, openAfterCommit, token, draft, document)
                        publishPreview(checkNotNull(readyPreview))
                        return@launch
                    }
                    is ImportAdmission.Committed -> admission.documentId
                }
                // Only a completed insert or confirmation makes the saved draft redundant.
                val retainedOriginal = studioEdit
                importDraft = if (retainedOriginal != null) retainedOriginal.draft else null
                studioEdit = null
                publishPreview(ImportPreview.Empty)
                if (retainedOriginal != null) {
                    // The disk slot still contains the original, which was saved before the request.
                    if (openAfterCommit) openDocument(id) else showLibrary()
                    return@launch
                }
                // The post-commit clear takes ownership before it runs, for the same
                // unknown-outcome reason as any other mutation.
                beginSnapshotMutation()
                val cleanup = withContext(Dispatchers.IO) {
                    draftStoreMutex.withLock { container.importDraftStore.clear() }
                }
                if (cleanup is ImportDraftStore.SaveResult.Saved) {
                    // A successful clear leaves nothing to clean up: no stale notice.
                    importDraftCleanupPending = false
                    pendingCleanupGeneration = null
                }
                if (openAfterCommit) {
                    openDocument(id)
                } else {
                    showLibrary()
                }
                if (cleanup is ImportDraftStore.SaveResult.Failed) {
                    // The import succeeded; only the stale snapshot remains. Remember which
                    // snapshot generation failed so a later retry cannot delete a newer one.
                    importDraftCleanupPending = true
                    pendingCleanupGeneration = draftStoreGeneration
                    message = "Saved draft could not be cleared: ${cleanup.reason}"
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: InvalidImportText) {
                // The text itself is not saveable: this is a permanent state until edited.
                if (importOwner.owns(token)) {
                    importSaving = false
                    publishPreview(ImportPreview.Invalid(error.message))
                }
            } catch (error: Exception) {
                // A transient failure (for example storage) is retryable: the draft and
                // its text are unchanged, so the user can simply press the action again.
                if (importOwner.owns(token)) {
                    importSaving = false
                    // Restore the preview that was already computed for this draft, so
                    // both actions stay available for the retry without re-parsing.
                    publishPreview(readyPreview ?: ImportPreview.Empty)
                    message = error.message ?: "Import failed. Try again."
                }
            } finally {
                // Not generation-gated: a busy flag must always be released by the
                // operation that set it, or the editor could stay frozen forever.
                importSaving = false
            }
        }
        importOwner.attach(token, started)
    }

    /** Marks invalid text so a commit can tell it from a transient storage failure. */
    private class InvalidImportText(override val message: String) : Exception(message)

    /**
     * Latest-only preview.
     *
     * Every new keystroke cancels the previous parse and invalidates it by generation,
     * so slow input cannot queue any number of full 2M-UTF16 parses. The parse and the
     * word count both happen on IO, and nothing is published after a superseding edit,
     * a clear, a save or leaving the editor.
     */
    private fun schedulePreview() {
        if (importBusy) return
        // An edit supersedes any file read that is still in flight. Clearing the flag
        // here is what keeps "Reading file…" from outliving the cancelled read.
        importPreparing = false
        // A newer edit also supersedes an in-flight Share preparation.
        shareOperationToken = null
        val draft = importDraft
        if (draft == null || draft.text.isBlank()) {
            importOwner.begin()
            publishPreview(ImportPreview.Empty)
            return
        }
        val token = importOwner.begin()
        publishPreview(ImportPreview.Checking)
        val started = viewModelScope.launch {
            try {
                // One bounded background operation: parse, validate and count together.
                val next = when (val prepared = prepareHeavy(draft)) {
                    is HeavyPreparation.Invalid -> ImportPreview.Invalid(prepared.message)
                    is HeavyPreparation.Ready ->
                        ImportPreview.Ready(prepared.document, prepared.wordCount)
                }
                importTestSeams.beforePreviewPublish?.invoke()
                if (!importOwner.owns(token) || importDraft !== draft || screen == Screen.TextStudio) return@launch
                publishPreview(next)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (!importOwner.owns(token) || importDraft !== draft || screen == Screen.TextStudio) return@launch
                publishPreview(ImportPreview.Invalid(error.message ?: "Preview failed"))
            }
        }
        importOwner.attach(token, started)
    }

    /** Resumes a preview for a kept draft without claiming a new import operation. */
    private fun preview(draft: ImportDraft) {
        if (draft.text.isBlank()) {
            publishPreview(ImportPreview.Empty)
            return
        }
        schedulePreview()
    }

    /** Drops a preview that belonged to the previous session but keeps the draft. */
    private fun dropStalePreview() {
        if (importDraft != null) publishPreview(ImportPreview.Empty)
    }

    private fun publishPreview(preview: ImportPreview) {
        importPreview = preview
    }

    fun showHistory() {
        if (libraryMutationSaving || deleteTarget != null) return
        consumeStartupResume()
        invalidatePendingAdmissions()
        refreshHistory()
        screen = Screen.History
    }

    fun showSettings() {
        if (libraryMutationSaving || deleteTarget != null) return
        consumeStartupResume()
        invalidatePendingAdmissions()
        resetConnectionTest()
        refreshKeyState()
        // Remember only whether this settings visit belongs to a context Reader. An
        // ordinary Reader keeps its established Library return; a context session must
        // not leave a dangling return target behind the settings screen.
        settingsFromContextReader =
            screen is Screen.Reader && contextReturnUnitId != null && reader != null
        screen = Screen.Settings
    }

    /**
     * Leaves Settings without changing the established ordinary-Reader route.
     *
     * A Settings visit opened from a context Reader explicitly closes that inspection
     * session (after draining any pending progress) and returns to the originating
     * card. Ordinary Library/Vocabulary/Reader visits still return to Library.
     */
    fun leaveSettings() {
        // Ignore a second Back delivered by the departing Settings composition after
        // the first one already moved to the card or Library.
        if (screen !is Screen.Settings) return
        resetConnectionTest()
        val returnUnit = contextReturnUnitId.takeIf { settingsFromContextReader }
        settingsFromContextReader = false
        if (returnUnit == null) {
            showLibrary()
            return
        }
        val controller = reader
        val loadJob = readerLoadJob
        invalidatePendingAdmissions()
        readerSessionGeneration += 1
        val generation = readerSessionGeneration
        contextOpenInFlight = false
        loadJob?.cancel()
        readerLoadJob = null
        contextReturnUnitId = null
        vocabularyStatusReady = false
        controller?.freezeForExit()
        reader = null
        screen = Screen.VocabularyDetail(returnUnit)
        beginReaderExit(controller, loadJob, generation) { }
    }

    /**
     * Makes the originating card the loader's current request without disturbing a
     * load that is already in flight for it. The card is never patched locally.
     */
    private fun ensureDetailLoaded(lexicalUnitId: String) {
        val state = vocabularyLoader.detail
        if (state.requestedUnitId != lexicalUnitId || (state.detail == null && !state.reading)) {
            vocabularyLoader.openDetail(lexicalUnitId)
        }
    }

    /**
     * Read-only Vocabulary entry point. It never writes to the User DB, and it does
     * not require a Language Core binding: the collection comes entirely from the
     * saved user data.
     */
    fun showVocabulary() {
        if (libraryMutationSaving || deleteTarget != null) return
        consumeStartupResume()
        invalidatePendingAdmissions()
        screen = Screen.Vocabulary
        contextOpenInFlight = false
        vocabularyStatusReady = true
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

    /**
     * Keeps the existing list position when a refreshed collection is still large
     * enough, and clamps it only when a filter/status change removed trailing rows.
     * The query itself is never reset.
     */
    private fun clampVocabularyListPosition() {
        val entries = vocabulary ?: return
        if (vocabularyReading) return
        val lastIndex = VocabularyProjection.list(entries, vocabularyQuery).rows.lastIndex
        if (lastIndex < 0) return
        val state = vocabularyListState
        if (state.firstVisibleItemIndex <= lastIndex) return
        vocabularyClampJob?.cancel()
        vocabularyClampJob = viewModelScope.launch { state.scrollToItem(lastIndex) }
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
        invalidatePendingAdmissions()
        screen = Screen.VocabularyDetail(lexicalUnitId)
        contextOpenInFlight = false
        vocabularyStatusReady = false
        vocabularyLoader.openDetail(lexicalUnitId)
        // The loader publishes synchronously on open; re-check so the new card starts
        // from a clean loading state even if the previous card left values behind.
        publishDetailState()
    }

    /** Returns to the list with the filter, search, sort and scroll position intact. */
    fun backToVocabulary() {
        invalidatePendingAdmissions()
        screen = Screen.Vocabulary
        contextOpenInFlight = false
        vocabularyStatusReady = true
        // Invalidating on exit is what makes a late result invisible.
        vocabularyLoader.cancelDetail()
        publishDetailState()
    }

    fun showLibraryFromVocabulary() {
        invalidatePendingAdmissions()
        // Never bypass a pending Reader drain: if one is still holding writes, the
        // normal Library route keeps the same barrier before another document opens.
        if (reader != null) {
            showLibrary()
            return
        }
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
        val unit = vocabularyDetail?.entry?.unit?.takeIf { it.id == unitId } ?: return
        // The card may be stale while a departing Reader drains, or its own previous
        // status write may still be settling. Neither may accept a new mutation.
        if (!vocabularyStatusReady || vocabularyStatusBusy) return
        if (readerExitBarrier?.isActive == true) return
        statusGeneration += 1
        val generation = statusGeneration
        vocabularyStatusBusy = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    when {
                        pinned != null -> container.userRepository.setUnitPinned(unit, pinned)
                        known != null -> container.userRepository.setUnitKnown(unit, known)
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
    private suspend fun readDocumentFile(uri: Uri): ImportDraft {
        importTestSeams.beforeRead?.invoke()
        val app = getApplication<Application>()
        val resolver = app.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        } ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "import.txt"
        val extension = name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
        val type = resolver.getType(uri)
        val document = when {
            extension == "epub" || type == "application/epub+zip" -> {
                val limits = EpubLimits(maxContentChars = ReaderSupport.MAX_TOTAL_UTF16,
                    maxSourceChars = ReaderSupport.MAX_TOTAL_UTF16, maxBlocks = 10_000)
                val temporary = java.io.File.createTempFile("reader-import-", ".epub", app.cacheDir)
                try {
                    resolver.openInputStream(uri)?.use { input ->
                        temporary.outputStream().use { output ->
                            val buffer = ByteArray(32 * 1024)
                            var total = 0L
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val count = input.read(buffer)
                                if (count < 0) break
                                total += count
                                if (total > limits.maxContainerBytes) throw IOException("EPUB exceeds its archive limit")
                                output.write(buffer, 0, count)
                            }
                        }
                    } ?: throw IOException("Could not open the selected EPUB")
                    when (val result = EpubImporter(app).import(temporary, EpubOptions(limits = limits))) {
                        is EpubImportResult.Success -> result.document.copy(source = result.document.source.copy(name = name))
                        is EpubImportResult.Failure -> throw IOException(result.error.message)
                    }
                } finally {
                    temporary.delete()
                }
            }
            else -> {
                val bytes = resolver.openInputStream(uri)?.use { input ->
                    val buffer = ByteArray(MAX_TXT_BYTES + 1)
                    var read = 0
                    while (read < buffer.size) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer, read, buffer.size - read)
                        if (count < 0) break
                        read += count
                    }
                    if (read > MAX_TXT_BYTES) throw IOException("File is larger than 5 MiB")
                    buffer.copyOf(read)
                } ?: throw IOException("Could not open the selected file")
                val result = when {
                    extension in setOf("md", "markdown") || type == "text/markdown" -> MarkdownImporter.importBytes(bytes, name)
                    extension == "fb2" || type == "application/x-fictionbook+xml" -> Fb2Importer.importBytes(bytes, name)
                    else -> when (val strict = TxtImporter.importBytes(bytes, name, null)) {
                        is ImportResult.Success -> strict
                        is ImportResult.Failure -> when (val fallback = TxtImporter.importBytes(
                            bytes, name, null, policy = EncodingPolicy.WINDOWS_1252_FALLBACK,
                        )) {
                            is ImportResult.Success -> fallback
                            is ImportResult.Failure -> strict
                        }
                    }
                }
                when (result) {
                    is ImportResult.Success -> result.document
                    is ImportResult.Failure -> throw IOException(result.error.message)
                }
            }
        }
        importProblem(document)?.let { throw IOException(it) }
        return ImportDraft(DocumentSourceKind.TXT, name, document.title, document.sourceText, document, titleIsSuggested = false)
    }

    fun saveKey(key: String) {
        if (!LlmClient.isValidApiKey(key)) {
            message = "Enter a DeepSeek key with at most 4096 printable ASCII characters."
            return
        }
        changeKey("DeepSeek key saved in Android Keystore") { container.llm.saveKey(key) }
    }

    fun deleteKey() {
        changeKey("DeepSeek key deleted") { container.llm.deleteKey() }
    }

    private fun changeKey(success: String, mutate: suspend () -> Unit) {
        if (screen !is Screen.Settings || changingKey) return
        changingKey = true
        keyRefreshJob?.cancel()
        resetConnectionTest()
        viewModelScope.launch {
            try {
                mutate()
                message = success
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = "Could not update the stored DeepSeek key. Retry."
            } finally {
                try {
                    keyConfigured = container.llm.hasKey()
                } finally {
                    changingKey = false
                }
            }
        }
    }

    var urlInput by mutableStateOf<String?>(null)
        private set
    var urlLoading by mutableStateOf(false)
        private set
    var urlError by mutableStateOf<String?>(null)
        private set
    private var urlJob: Job? = null
    private var urlReaderHandoffActive = false

    val draftHasTextForUrl: Boolean get() = importDraft.hasUnsavedDraft()

    fun openUrlImport(initial: String = "") {
        if (!pickerAdmissionOpen() || reader != null || !readerTransitionSettled) {
            message = "Finish the current import or navigation before importing a URL."
            return
        }
        consumeStartupResume()
        invalidatePendingAdmissions()
        urlInput = initial
    }

    private fun openSharedArticle(pending: PendingShareText) {
        if (!shareAdmissionOpen() || pendingShare !== pending) return
        val link = pending.articleUrl ?: return
        pendingShare = null
        sharePromptVisible = false
        urlInput = link
    }

    fun editUrlInput(value: String) {
        if (urlLoading) return
        urlInput = value
        urlError = null
    }

    fun closeUrlImport() {
        if (urlInput == null) return
        val refreshOriginal = screen == Screen.Import && importPreview is ImportPreview.Checking
        if (urlJob != null) importOwner.begin()
        clearUrlEditor()
        if (refreshOriginal) importDraft?.let { preview(it) }
    }

    private fun clearUrlEditor() {
        urlJob = null
        urlInput = null
        urlLoading = false
        urlError = null
    }

    fun fetchUrlArticle() {
        val url = urlInput ?: return
        if (urlLoading || importBusy || !importDraftEntryAllowed()) return
        if (studioRunning && studioRequest != null) {
            urlError = "Wait for the current AI request to finish, then fetch the article."
            return
        }
        val original = importDraft
        urlLoading = true
        urlError = null
        val token = importOwner.begin()
        val work = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                when (val result = container.articleImporter.fetch(url.trim())) {
                    is net.awkay.spanishreader.poc05c.web.ArticleResult.Failed -> {
                        if (importOwner.owns(token) && urlInput != null && importDraft === original) urlError = result.message
                    }
                    is net.awkay.spanishreader.poc05c.web.ArticleResult.Ready -> {
                        val candidate = ImportDraft(DocumentSourceKind.PASTE, result.sourceName,
                            result.title, result.text, titleIsSuggested = false)
                        val prepared = prepareHeavy(candidate)
                        if (!importOwner.owns(token) || urlInput == null || importDraft !== original) return@launch
                        if (prepared !is HeavyPreparation.Ready) {
                            urlError = "This article could not be prepared for the editor."
                            return@launch
                        }
                        awaitReaderExitBarrier()
                        if (!importOwner.owns(token) || urlInput == null || importDraft !== original) return@launch
                        val departingReader = reader
                        val load = readerLoadJob

                        // Preparing the article succeeded. Close its dialog before
                        // navigating so the screen setter cannot cancel this handoff.
                        studioVisit += 1
                        studioRequest?.cancel()
                        studioRequest = null
                        studioRunning = false
                        studioEdit = null
                        confirmDiscardStudioResult = false
                        importOwner.finish(token)
                        clearUrlEditor()

                        fun publishArticle() {
                            shortenAdaptation = false
                            importDraft = candidate
                            screen = Screen.Import
                            publishPreview(ImportPreview.Ready(prepared.document, prepared.wordCount))
                        }

                        if (departingReader == null) {
                            publishArticle()
                        } else {
                            invalidateReaderSession()
                            vocabularyStatusReady = false
                            departingReader.freezeForExit()
                            urlReaderHandoffActive = true
                            val handoff = beginReaderExit(departingReader, load, readerSessionGeneration) {
                                if (reader === departingReader) {
                                    reader = null
                                    publishArticle()
                                }
                            }
                            handoff.invokeOnCompletion { urlReaderHandoffActive = false }
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (importOwner.owns(token) && urlInput != null && importDraft === original) urlError = "Could not prepare the article."
            } finally {
                if (urlJob === coroutineContext[Job]) {
                    urlLoading = false
                    urlJob = null
                }
            }
        }
        urlJob = work
        importOwner.attach(token, work)
        work.start()
    }

    var shortenAdaptation by mutableStateOf(false)
    var adaptPinnedPreview by mutableStateOf<StudioPinned?>(null)
        private set
    var adaptPinnedError by mutableStateOf(false)
        private set
    var adaptedLevel by mutableStateOf<String?>(null)
        private set

    suspend fun loadAdaptPinnedPreview() {
        adaptPinnedPreview = null
        adaptPinnedError = false
        try {
            adaptPinnedPreview = withContext(Dispatchers.IO) {
                selectStudioPinned(container.userRepository.vocabularyEntries())
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            adaptPinnedError = true
        }
    }

    private val studioPrefs = application.getSharedPreferences("text-studio-settings", 0)
    var studioSettings by mutableStateOf(StudioSettings.load(studioPrefs))
        private set
    var studioMode by mutableStateOf(StudioMode.GENERATE)
        private set
    var studioTopic by mutableStateOf("")
        private set
    var studioUsePinned by mutableStateOf(false)
        private set
    var studioPinned by mutableStateOf<StudioPinned?>(null)
        private set
    var studioError by mutableStateOf<String?>(null)
        private set
    var studioRunning by mutableStateOf(false)
        private set
    private var studioRequest: Job? = null
    private var studioVisit = 0
    private var studioOrigin: Screen = Screen.Library
    private data class StudioOriginal(val draft: ImportDraft?, val origin: Screen)
    private var studioEdit by mutableStateOf<StudioOriginal?>(null)
    val studioResultEditing: Boolean get() = studioEdit != null
    val studioHasOriginal: Boolean get() = studioEdit?.draft != null
    private val studioOwnsImporter: Boolean get() = screen == Screen.TextStudio || studioResultEditing
    var confirmDiscardStudioResult by mutableStateOf(false)
        private set

    fun openTextStudio(mode: StudioMode, immediate: Boolean = false) {
        if (!pickerAdmissionOpen() || reader != null || !readerTransitionSettled ||
            pendingImportDuplicate != null
        ) {
            message = "Finish the current import or navigation before opening Text Studio."
            return
        }
        val origin = when (mode) {
            StudioMode.ADAPT -> Screen.Import
            StudioMode.PRACTICE -> if (screen == Screen.Library) Screen.Library else Screen.Vocabulary
            StudioMode.GENERATE -> Screen.Library
        }
        if (screen != origin) return
        if (mode == StudioMode.ADAPT) {
            if (importPreview !is ImportPreview.Ready) return
            AdaptTextRequest.sourceSizeProblem(importDraft!!.text)?.let {
                message = it
                return
            }
        }
        consumeStartupResume()
        invalidatePendingAdmissions()
        // The only import work that may still exist after admission is a preview.
        // Its draft remains available but its result must never reach the AI editor.
        importOwner.begin()
        if (mode != StudioMode.ADAPT) dropStalePreview()
        studioOrigin = origin
        studioMode = mode
        studioTopic = ""
        studioUsePinned = mode == StudioMode.PRACTICE || (mode == StudioMode.ADAPT && studioSettings.adaptPinned)
        studioPinned = if (mode == StudioMode.ADAPT && immediate) adaptPinnedPreview else null
        studioError = null
        val visit = ++studioVisit
        screen = Screen.TextStudio
        if (mode == StudioMode.ADAPT && immediate) {
            requestStudioText()
            return
        }
        viewModelScope.launch {
            val words = try {
                withContext(Dispatchers.IO) { selectStudioPinned(container.userRepository.vocabularyEntries()) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (studioVisit == visit && screen == Screen.TextStudio) {
                studioPinned = words
                if (words == null && studioUsePinned) studioError = "Pinned words could not be loaded."
            }
        }
        if (immediate && !studioUsePinned) requestStudioText()
    }

    fun editStudioTopic(value: String) {
        invalidateStudioRequest()
        studioTopic = value
    }

    fun editStudioSettings(value: StudioSettings) {
        invalidateStudioRequest()
        studioSettings = value
        value.save(studioPrefs)
    }

    fun useStudioPinned(value: Boolean) {
        if (studioMode == StudioMode.PRACTICE) return
        invalidateStudioRequest()
        studioUsePinned = value
        if (studioMode == StudioMode.ADAPT) {
            studioSettings = studioSettings.copy(adaptPinned = value)
            studioSettings.save(studioPrefs)
        }
    }

    private fun invalidateStudioRequest() {
        studioRequest?.cancel()
        studioRequest = null
        studioRunning = false
        studioError = null
    }

    fun leaveTextStudio() {
        if (screen != Screen.TextStudio) return
        screen = studioOrigin
        importDraft?.let { preview(it) }
    }

    fun dismissStudioDiscard() { confirmDiscardStudioResult = false }

    fun discardStudioResult() {
        val retained = studioEdit ?: return
        if (importBusy) return
        confirmDiscardStudioResult = false
        importOwner.begin()
        studioEdit = null
        importDraft = retained.draft
        screen = retained.origin
        dropStalePreview()
        retained.draft?.let { preview(it) }
    }

    fun requestStudioText() {
        if (screen != Screen.TextStudio || studioRunning || importBusy) return
        val mode = studioMode
        val retained = StudioOriginal(importDraft, studioOrigin)
        val settings = studioSettings
        val pinned = studioPinned
        if (studioUsePinned && pinned?.words.isNullOrEmpty()) {
            studioError = "Pin words in Vocabulary or turn off pinned words before requesting a text."
            return
        }
        val words = if (studioUsePinned) pinned!!.words else emptyList()
        val request = if (mode == StudioMode.ADAPT) {
            val original = retained.draft ?: return
            AdaptTextRequest(original.text, settings.level, words, shortenAdaptation, settings.variant.prompt)
        } else {
            val topic = studioTopic.trim().ifEmpty {
                if (mode == StudioMode.PRACTICE) "An everyday topic for adult learners" else ""
            }
            GenerateTextRequest(topic, settings.level, words, settings.length, settings.variant.prompt)
        }
        request.problems().firstOrNull()?.let { studioError = it; return }
        studioError = null
        studioRunning = true
        val llm = container.llm
        val credential = llm.credentialGeneration()
        val job = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            val self = coroutineContext[Job]
            try {
                if (retained.draft != null) {
                    beginSnapshotMutation()
                    importDraftPersisting = true
                    val persisted = try {
                        // Cancellation may stop the cloud request, but the admitted
                        // atomic write keeps the slot until the durable save finishes.
                        withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
                            draftStoreMutex.withLock { persistOrClear(retained.draft) }
                        }
                    } finally {
                        importDraftPersisting = false
                        if (screen == Screen.Import && importDraft === retained.draft) {
                            preview(retained.draft)
                        }
                    }
                    if (studioRequest !== self || screen != Screen.TextStudio) return@launch
                    if (persisted is ImportDraftStore.SaveResult.Failed) {
                        studioError = "The original draft could not be saved. Try again."
                        return@launch
                    }
                }
                if (!llm.isCurrentCredentialGeneration(credential)) {
                    studioError = "DeepSeek settings changed. Retry."
                    return@launch
                }
                val result = when (request) {
                    is AdaptTextRequest -> llm.adapt(request)
                    is GenerateTextRequest -> llm.generate(request)
                    else -> error("Unsupported text operation")
                }
                if (studioRequest !== self || screen != Screen.TextStudio) return@launch
                if (!llm.isCurrentCredentialGeneration(credential)) {
                    studioError = "DeepSeek settings changed. Retry."
                    return@launch
                }
                when (result) {
                    is LlmResult.Failure -> studioError = when (result.error) {
                        LlmError.Truncated -> "DeepSeek did not finish the text. Try a shorter length and retry."
                        else -> LlmErrorPresenter.userMessage(result.error)
                    }
                    is LlmResult.Success -> {
                        val generated = result.value
                        val draft = ImportDraft(
                            sourceKind = DocumentSourceKind.PASTE,
                            sourceName = if (mode == StudioMode.ADAPT) "AI adaptation" else "AI generated text",
                            title = generated.title,
                            text = generated.text,
                            original = null,
                            titleIsSuggested = false,
                        )
                        when (val prepared = prepareHeavy(draft)) {
                            is HeavyPreparation.Invalid -> {
                                if (studioRequest === self && screen == Screen.TextStudio) {
                                    studioError = "DeepSeek returned text that could not be imported. Retry."
                                }
                            }
                            is HeavyPreparation.Ready -> {
                                if (studioRequest !== self || screen != Screen.TextStudio ||
                                    !llm.isCurrentCredentialGeneration(credential)
                                ) return@launch
                                importOwner.begin()
                                studioEdit = retained
                                adaptedLevel = settings.level.name.takeIf { mode == StudioMode.ADAPT }
                                importDraft = draft
                                publishPreview(ImportPreview.Ready(prepared.document, prepared.wordCount))
                                // The successful request has finished owning navigation.
                                studioRequest = null
                                screen = Screen.Import
                            }
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                if (studioRequest === self && !llm.isCurrentCredentialGeneration(credential)) {
                    studioError = "DeepSeek settings changed. Retry."
                }
                throw cancelled
            } catch (_: Exception) {
                if (studioRequest === self) studioError = "Could not prepare an AI text. Retry."
            } finally {
                if (studioRequest === self) {
                    studioRequest = null
                    studioRunning = false
                }
            }
        }
        studioRequest = job
        job.start()
    }

    init {
        // Dispatch past construction and MainActivity's synchronous launch Share delivery.
        // Even a synchronous Library result must not resume Reader ahead of that intent.
        viewModelScope.launch(Dispatchers.Main) { refreshLibrary() }
    }

}

internal fun requireImportableDocument(document: Document) {
    importProblem(document)?.let { throw IllegalArgumentException(it) }
}
