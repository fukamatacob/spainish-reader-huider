package net.awkay.spanishreader.integration

import net.awkay.spanishreader.integration.core.userdb.LearningUnitRef
import net.awkay.spanishreader.integration.core.language.contract.LexicalLookupRequest
import net.awkay.spanishreader.integration.core.userdb.HistoryDisplay
import android.util.Log

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.awkay.spanishreader.integration.core.dictionary.LexicalIdentity
import net.awkay.spanishreader.integration.core.learning.EncounterForegroundState
import net.awkay.spanishreader.integration.core.learning.EncounterUpdate
import net.awkay.spanishreader.integration.core.learning.EncounterWrite
import net.awkay.spanishreader.integration.core.learning.MonotonicClock
import net.awkay.spanishreader.integration.core.learning.ReaderIdentity
import net.awkay.spanishreader.integration.core.model.CanonicalHash
import net.awkay.spanishreader.integration.core.reader.ContextClipper
import net.awkay.spanishreader.integration.core.reader.ReaderToken
import net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
import net.awkay.spanishreader.integration.core.userdb.HighlightOccurrence
import net.awkay.spanishreader.integration.core.userdb.CommittedVocabularyContext
import net.awkay.spanishreader.integration.core.userdb.ConfirmedOccurrence
import net.awkay.spanishreader.integration.core.userdb.LookupAcknowledgement
import net.awkay.spanishreader.integration.core.userdb.LookupCandidateSnapshot
import net.awkay.spanishreader.integration.core.userdb.LookupResolution
import net.awkay.spanishreader.integration.core.userdb.LookupResultSource
import net.awkay.spanishreader.integration.core.userdb.LookupTrigger
import net.awkay.spanishreader.integration.core.userdb.ProgressRestore
import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus
import net.awkay.spanishreader.integration.core.userdb.SentenceIdentity
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.integration.core.userdb.VocabularyContextLookup
import net.awkay.spanishreader.integration.core.userdb.VocabularyContextRequest
import net.awkay.spanishreader.poc05a.document.Document
import net.awkay.spanishreader.poc05d.llm.TeachingGrammarRequest
import net.awkay.spanishreader.poc05d.llm.LlmError
import net.awkay.spanishreader.poc05d.llm.LlmResult
import java.util.UUID

data class Selection(
    val paragraphIndex: Int,
    val firstToken: Int,
    val lastToken: Int,
    val text: String,
    val key: String,
    val isPhrase: Boolean = false,
)

/**
 * Test seam for ordering status reads and writes without timing assumptions.
 *
 * Production uses [StatusGate.None]; the tests supply a barrier so an interleaving can
 * be produced on purpose instead of hoped for. It wraps the repository calls the
 * controller already makes, so no production behaviour changes.
 */
/**
 * Test seam for ordering progress/recency writes without timing assumptions.
 *
 * Production uses [ProgressWriteGate.None]; instrumentation can hold the write and
 * prove that leaving a Reader is not admitted into a newer Reader before it settles.
 */
interface ProgressWriteGate {
    suspend fun beforeWrite(documentId: String)

    data object None : ProgressWriteGate {
        override suspend fun beforeWrite(documentId: String) = Unit
    }
}

interface StatusGate {
    /** Called before a stored-status read; may suspend to order it against a write. */
    suspend fun beforeRead(lexicalUnitId: String)

    /** Called before a status write; may suspend to order it against a read. */
    suspend fun beforeWrite(lexicalUnitId: String, status: SavedWordStatus)

    /** Called after the durable commit, before that session's status pass. */
    suspend fun afterCommit(sessionId: String)

    /** Called after a stored-status read returns, before it may be published. */
    suspend fun afterRead(lexicalUnitId: String, status: SavedWordStatus?)

    /** Called when a session's whole post-commit status pass has finished. */
    suspend fun afterStatusPass(sessionId: String)

    data object None : StatusGate {
        override suspend fun beforeRead(lexicalUnitId: String) = Unit
        override suspend fun beforeWrite(lexicalUnitId: String, status: SavedWordStatus) = Unit
        override suspend fun afterCommit(sessionId: String) = Unit
        override suspend fun afterRead(lexicalUnitId: String, status: SavedWordStatus?) = Unit
        override suspend fun afterStatusPass(sessionId: String) = Unit
    }
}

class ReaderController(
    val documentId: String,
    private val repository: UserRepository,
    private val llm: LlmCoordinator,
    private val scope: CoroutineScope,
    lexicalLookupBinding: LexicalLookupBinding? = null,
    private val lexicalLookupError: String? = null,
    private val statusGate: StatusGate = StatusGate.None,
    private val monotonicClock: MonotonicClock = MonotonicClock { android.os.SystemClock.elapsedRealtime() },
    /**
     * Exact Vocabulary context this Reader was opened to inspect, or null for every
     * ordinary Library/Start-reading route. An inspection load restores the requested
     * token instead of the durable anchor and never writes recency or a new progress
     * row merely because the document was opened.
     */
    private val contextRequest: VocabularyContextRequest? = null,
    private val progressGate: ProgressWriteGate = ProgressWriteGate.None,
    /** Enabled by the experimental composition root for ordinary gestures. */
    private val autoContextTranslation: Boolean = false,
    loadLexicalLookup: (() -> Pair<LexicalLookupBinding?, String?>)? = null,
) {
    var document: Document? by mutableStateOf(null)
        private set
    var readerDocument: ReaderDocument? by mutableStateOf(null)
        private set
    var selection: Selection? by mutableStateOf(null)
        private set
    var lookup: LookupUi by mutableStateOf(LookupUi.Idle)
        private set

    /** True when an experimental provider is installed for this process. */
    val contextualTranslationAvailable: Boolean
        get() = ContextualTranslationSeam.provider != null

    /**
     * True when this Reader both has a provider and starts the request on a tap.
     *
     * <p>The surfaces key their contextual section off this, not merely off the
     * installed provider: a Reader that never starts a request must not show a
     * perpetual loading row, and the ordinary build shows nothing at all.
     */
    val contextualUiEnabled: Boolean
        get() = autoContextTranslation && ContextualTranslationSeam.provider != null

    /** Null until the tap starts a context request, or after the card closes. */
    var contextualTranslation: ContextualTranslationSeam.View? by mutableStateOf(null)
        private set

    /**
     * The validated continuous multiword source span of the current selection, or
     * null when the current result is not an extended source unit.
     *
     * <p>The range comes from the validated projection and is already block-local.
     * It is published only while the view belongs to the active session, so a late
     * result, a word change or a closed card can never leave a stale highlight.
     */
    val contextualSourceSpan: Pair<Int, Int>?
        get() {
            val view = contextualTranslation ?: return null
            val session = activeSession ?: return null
            if (departing || !isCurrent(session) || view.displayVersion != session.displayVersion) return null
            if (view.state != "OK" || !view.multiword) return null
            val start = view.sourceStartUtf16 ?: return null
            val end = view.sourceEndUtf16 ?: return null
            val token = session.token ?: return null
            val paragraph = readerDocument?.paragraphs?.getOrNull(token.blockIndex) ?: return null
            if (start !in 0..token.startUtf16 || end !in token.endUtf16..paragraph.text.length ||
                end <= start || !isCodePointBoundary(paragraph.text, start) || !isCodePointBoundary(paragraph.text, end) ||
                paragraph.text.substring(start, end) != view.detectedForm
            ) return null
            return start to end
        }

    var cardVisible: Boolean by mutableStateOf(false)
        private set
    var ai: AiUi by mutableStateOf(AiUi.Idle)
        private set
    var pendingAnchor: ReadingAnchor? by mutableStateOf(null)
        private set
    var error: String? by mutableStateOf(null)
        private set
    var highlights: List<HighlightOccurrence> by mutableStateOf(emptyList())
        private set

    /**
     * Encounter qualification for this Reader lifetime. It is owned by the
     * controller so the state survives recomposition but not a Reader replacement.
     */
    private val encounterObserver = EncounterObserver(monotonicClock)
    private var encounterIdentity: ReaderIdentity? = null
    private var confirmedOccurrences: List<ConfirmedOccurrence> = emptyList()
    private var reopenedCommittedKeys: Set<String> = emptySet()

    /**
     * Reader lifetime of the encounter subsystem. A late database result is only
     * published while this value still matches and the lifetime is not closed.
     */
    private var encounterLifetime: Int = 0
    private var encounterLifetimeClosed: Boolean = false

    /** Guards candidate reloads so an older read cannot overwrite a newer index. */
    private var encounterCandidateGeneration: Int = 0

    /** True while the settings sheet covers the Reader. */
    private var settingsOpen: Boolean = false

    /** True while the quick popover or the full card covers the text. */
    private var overlayVisible: Boolean = false

    /** True while an anchor restore owns the scroll position. */
    private var restoringPosition: Boolean = false

    /** The window/Reader resumed + focused state the policy needs. */
    private var readerResumed: Boolean = true
    private var windowFocused: Boolean = true

    /**
     * Manual learning status of the unit the open card currently refers to.
     *
     * It is read back from the database after every write, so the buttons always
     * show stored truth rather than an optimistic guess. Null means "no actionable
     * identity": either no unit is committed yet or the result is still ambiguous.
     */
    var wordStatus: SavedWordStatus? by mutableStateOf(null)
        private set

    var contextualStatus: SavedWordStatus? by mutableStateOf(null)
        private set
    var contextualStatusTarget: LearningUnitRef.Provisional? by mutableStateOf(null)
        private set
    private var contextualStatusReadGeneration = 0

    /** Both targets share one in-flight status write. */
    var wordStatusBusy: Boolean by mutableStateOf(false)
        private set

    /**
     * The exact unit id a status operation is allowed to address right now, or null.
     *
     * The UI renders its actions from this value, so it is deliberately the same
     * predicate the write path uses: admitted is not enough, the event must also be
     * durably committed and the identity must be confirmed.
     */
    var statusActionUnitId: String? by mutableStateOf(null)
        private set


    /** Guards publication of stored-status reads so a stale read cannot win. */
    private var statusReadGeneration = 0

    /** Guards publication of highlight reads so an older list cannot overwrite a newer. */
    private var highlightGeneration = 0

    /**
     * The one Reader-facing lexical path. It is built over the fixed port binding
     * supplied by the composition root and keeps a bounded cache for this Reader's
     * lifetime. There is no direct legacy-language-core call in the controller.
     */
    private val lexicalLookupState by lazy {
        val (binding, error) = loadLexicalLookup?.invoke() ?: (lexicalLookupBinding to lexicalLookupError)
        binding?.let(::LexicalLookupFlow) to error
    }

    private var requestFactory: LexicalLookupRequestFactory? = null

    private var generation = 0
    private var lifetimeOrdinal = 1
    private var activitySeq = 0
    private var lastTapAt = 0L
    private var aiJob: Job? = null
    private var aiGeneration = 0
    private data class GrammarEntry(
        val session: LookupSession,
        val credential: Long,
        val previous: AiUi.Success?,
        val request: TeachingGrammarRequest?,
    )

    private var grammarEntry: GrammarEntry? = null
    private var answerCredential: Long? = null
    private var activeAiAction: AiAction? = null
    private var lookupJob: Job? = null
    private var activeSession: LookupSession? = null
    private val lookupWriteMutex = Mutex()
    private val progressWriteMutex = Mutex()
    private var lastProgressSave: Job? = null
    private var lastRecencyWrite: Job? = null

    /**
     * Every accepted durable write of this Reader lifetime. A set, not a "last job"
     * reference: lookup writes and promotions can overlap, so joining one latest job
     * would only be safe if serialization by another primitive proved it. Completion
     * removes the job; the exit barrier joins a snapshot until the set is empty.
     */
    private val acceptedWrites: MutableSet<Job> =
        java.util.Collections.synchronizedSet(mutableSetOf())

    /**
     * True after the screen has asked to leave this Reader. Accepted writes keep
     * running, but late taps, status actions, progress saves, recency touches and
     * encounter observations are refused from that moment on.
     */
    private var departing = false

    /** True once a real user scroll turned a context inspection into reading activity. */
    private var inspectionTouchStarted = false

    private fun trackWrite(job: Job): Job {
        acceptedWrites.add(job)
        job.invokeOnCompletion { acceptedWrites.remove(job) }
        return job
    }

    /**
     * Terminal departure state for this Reader instance.
     *
     * [close] only dismisses the current focus/card and is used by ordinary UI. This
     * method additionally freezes every mutation entry point while leaving already
     * accepted writes untouched for [awaitAcceptedWrites].
     */
    fun freezeForExit() {
        departing = true
        close()
        encounterObserver.stop()
    }

    /**
     * One focus/display session. Admission is decided on the UI thread, while the
     * frozen payload is written under [lookupWriteMutex]. Once admission succeeds the
     * durable write is allowed to finish even if the card closes or the user moves on.
     */
    private class LookupSession(
        val id: String,
        val generation: Int,
        val displayVersion: Int,
        val selection: Selection,
        /** The exact token the gesture produced; the experimental action needs it. */
        val token: ReaderToken? = null,
        /** The real gesture coordinate when the path has one. */
        val tapUtf16: Int? = null,
    ) {
        var contextRequested = false
        var acknowledgement: LookupAcknowledgement? = null
        var historyRequest: LexicalLookupRequest? = null
        var contextUnit: LearningUnitRef.Provisional? = null
        var committedContextDisplay: HistoryDisplay? = null
        var dictionaryDisplays: Map<String, HistoryDisplay> = emptyMap()
        val acceptedDisplays = mutableSetOf<String>()
        var historyWriteOrder: CompletableDeferred<Unit>? = null
        var admitted: Boolean = false
        var closed: Boolean = false
        var write: CompletableDeferred<String>? = null
        var eventId: String? = null

        /**
         * Set only after this session's ambiguous occurrence was successfully
         * promoted. The frozen acknowledgement keeps its original AMBIGUOUS display
         * snapshot by design, so the promoted unit is tracked separately instead of
         * being inferred from the acknowledgement.
         */
        var promotedUnitId: String? = null

        /**
         * The exact unit a committed write proved this session may act on.
         *
         * It is separate from [admitted]: admission only displays the frozen payload,
         * while this is set after the durable event id came back and the identity was
         * confirmed. Status operations require both.
         */
        var committedUnitId: String? = null
    }

    /**
     * Loads the document and publishes it only after every read succeeded.
     *
     * An ordinary open keeps the established progress behaviour. A Vocabulary context
     * inspection is different: it resolves and validates the exact stored occurrence,
     * anchors at that token, and does not touch recency or create an initial progress
     * row. Recency and a normal save are allowed only after a genuine user scroll.
     *
     * @return true once the Reader model is published, false when nothing was published
     *         and [error] explains why.
     */
    suspend fun load(): Boolean {
        val loaded = try {
            withContext(Dispatchers.IO) { repository.loadDocument(documentId) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            this.error = "Document load failed: ${error.message}"
            return false
        } ?: run {
            error = "Document not found"
            return false
        }
        val (stored, blocks) = loaded
        // A context jump must never publish a soft-deleted source. Ordinary Library
        // entry already filters it out, but the race is checked explicitly here.
        if (stored.deletedAt != null) {
            error = "This document is no longer available."
            return false
        }
        // Reserve the lifetime and read the saved anchor before publishing the Reader.
        // Otherwise a gesture could arrive while lifetimeOrdinal still has its default
        // value and write progress under an ordinal that was never assigned.
        val assignedLifetime = withContext(Dispatchers.IO) { repository.beginReaderLifetime(documentId) }
        val restored = withContext(Dispatchers.IO) { repository.restoreProgress(documentId) }
        val model = withContext(Dispatchers.IO) { repository.toDocument(stored, blocks) }
        ReaderSupport.problem(model)?.let {
            error = it
            return false
        }
        // Tokenization and paragraph construction can be large; keep it off the UI
        // thread so opening an accepted but large TXT does not block input dispatch.
        val reader = withContext(Dispatchers.IO) { ReaderDocument.from(model, blocks) }
        val inspectionAnchor = if (contextRequest != null) {
            val occurrence = when (
                val lookup = withContext(Dispatchers.IO) {
                    repository.lookupVocabularyContext(contextRequest)
                }
            ) {
                is VocabularyContextLookup.Found -> lookup.occurrence
                is VocabularyContextLookup.Unavailable -> {
                    error = lookup.message
                    return false
                }
            }
            val provisional = occurrence.provisionalSource
            if (provisional != null && (provisional.contentHash != stored.contentHash ||
                provisional.documentModelVersion != stored.documentModelVersion ||
                provisional.blocksRevision != stored.blocksRevision)
            ) {
                error = "This saved context no longer matches the stored revision."
                return false
            }
            validateContextAnchor(reader, occurrence, contextRequest.identity) ?: run {
                error = "This saved context no longer matches the stored text."
                return false
            }
        } else {
            null
        }
        val identity = ReaderDocumentIdentity(
            documentId = documentId,
            contentHash = stored.contentHash,
            documentModelVersion = stored.documentModelVersion,
            blocksRevision = stored.blocksRevision,
        )
        lifetimeOrdinal = assignedLifetime
        pendingAnchor = inspectionAnchor ?: when (restored) {
            is ProgressRestore.Valid -> {
                reader.paragraphForBlock(restored.progress.anchorBlockId)?.let {
                    ReadingAnchor(it, restored.progress.anchorBlockId, restored.progress.anchorOffsetUtf16)
                }
            }
            is ProgressRestore.Rebased -> reader.paragraphForBlock(restored.blockId)
                ?.let { ReadingAnchor(it, restored.blockId, 0) }
            is ProgressRestore.Fallback -> reader.paragraphForBlock(restored.blockId)
                ?.let { ReadingAnchor(it, restored.blockId, 0) }
            is ProgressRestore.SafePosition -> reader.paragraphForBlock(restored.blockId)
                ?.let { ReadingAnchor(it, restored.blockId, 0) }
            ProgressRestore.None -> null
        }
        requestFactory = LexicalLookupRequestFactory(identity)
        document = model
        readerDocument = reader
        highlights = withContext(Dispatchers.IO) { repository.highlights(documentId) }
        confirmedOccurrences = withContext(Dispatchers.IO) { repository.confirmedOccurrences(documentId) }
        val readerIdentity = ReaderIdentity(
            contentHash = identity.contentHash,
            documentModelVersion = identity.documentModelVersion,
            blocksRevision = identity.blocksRevision,
        )
        encounterIdentity = readerIdentity
        val committed = withContext(Dispatchers.IO) {
            repository.committedEncounterKeys(confirmedOccurrences.map { it.lexicalUnitId }.toSet())
        }
        reopenedCommittedKeys = committed
        val pinned = withContext(Dispatchers.IO) {
            confirmedOccurrences.map { it.lexicalUnitId }.toSet()
                .filter { repository.savedWordStatus(it) == SavedWordStatus.PINNED }
                .toSet()
        }
        encounterObserver.start(readerIdentity, committed, pinned)
        encounterObserver.rebindCandidates(
            paragraphs = reader.paragraphs,
            occurrences = confirmedOccurrences,
            identity = readerIdentity,
        )
        if (contextRequest != null) {
            // Positioning for a context jump is programmatic, not reading activity.
            // Until a real user scroll takes provenance, a passive dwell must not
            // qualify encounters; the ordinary scroll path restores provenance.
            encounterObserver.onProgrammaticScrollStarted()
        }
        if (contextRequest == null) {
            if (restored == ProgressRestore.None) {
                // A new document has no saved anchor to overwrite. This is the one
                // non-passive open decision allowed by the contract; existing progress is
                // never rewritten merely because the Reader opened.
                val first = blocks.firstOrNull { it.isReadingAnchor }
                if (first != null) {
                    withContext(Dispatchers.IO) {
                        repository.saveProgress(documentId, first.blockId, 0, lifetimeOrdinal, 0)
                    }
                }
            }
            withContext(Dispatchers.IO) { repository.touchDocument(documentId) }
        }
        return true
    }

    /**
     * Validates the committed event against the exact Reader model that is about to be
     * published.
     *
     * The repository already checked the event's unit, document, active source and
     * stored block hash. Here the stored token span, code-point boundaries, surface
     * text and the derived sentence identity must all agree with that same model. Only
     * then may the token start become the pending anchor; no text search or fallback
     * anchor is attempted.
     */
    private fun validateContextAnchor(
        reader: ReaderDocument,
        occurrence: CommittedVocabularyContext,
        requested: SentenceIdentity,
    ): ReadingAnchor? {
        if (occurrence.documentId != requested.documentId) return null
        if (occurrence.blockId != requested.blockId) return null
        if (occurrence.blockTextHash != requested.blockTextHash) return null
        val paragraphIndex = reader.paragraphForBlock(occurrence.blockId) ?: return null
        val paragraph = reader.paragraphs[paragraphIndex]
        if (paragraph.documentId != requested.documentId) return null
        if (paragraph.blockTextHash != requested.blockTextHash) return null
        if (CanonicalHash.block(paragraph.text) != requested.blockTextHash) return null
        val start = occurrence.tokenStartUtf16
        val end = occurrence.tokenEndUtf16
        if (start < 0 || end <= start || end > paragraph.text.length) return null
        if (!isCodePointBoundary(paragraph.text, start)) return null
        if (!isCodePointBoundary(paragraph.text, end)) return null
        if (paragraph.text.substring(start, end) != occurrence.surfaceForm) return null
        occurrence.provisionalSource?.let { source ->
            if (requested.sentenceStartUtf16 != source.context.startUtf16 ||
                requested.sentenceEndUtf16 != source.context.endUtf16
            ) return null
            val spans = listOf(source.context) + source.segments
            if (spans.any { span ->
                span.startUtf16 < 0 || span.endUtf16 <= span.startUtf16 || span.endUtf16 > paragraph.text.length ||
                    !isCodePointBoundary(paragraph.text, span.startUtf16) ||
                    !isCodePointBoundary(paragraph.text, span.endUtf16) ||
                    paragraph.text.substring(span.startUtf16, span.endUtf16) != span.surface
            }) return null
            return ReadingAnchor(paragraphIndex, paragraph.blockId, start)
        }
        val sentence = SentenceSegmenter.boundsAt(paragraph.text, start, end)
        if (sentence.startUtf16 != requested.sentenceStartUtf16) return null
        if (sentence.endUtf16 != requested.sentenceEndUtf16) return null
        if (sentence.endUtf16 <= sentence.startUtf16) return null
        if (start < sentence.startUtf16 || end > sentence.endUtf16) return null
        if (!isCodePointBoundary(paragraph.text, sentence.startUtf16)) return null
        if (!isCodePointBoundary(paragraph.text, sentence.endUtf16)) return null
        return ReadingAnchor(paragraphIndex, paragraph.blockId, start)
    }

    fun onTokenTap(
        token: ReaderToken,
        nowMillis: Long,
        doubleTapWindow: Long,
        tapUtf16: Int? = null,
    ) {
        if (departing) return
        val current = activeSession
        val same = current?.selection?.let {
            !it.isPhrase && it.firstToken == token.index && it.lastToken == token.index
        } == true
        if (same) {
            if (nowMillis - lastTapAt <= doubleTapWindow) {
                cardVisible = true
                return
            }
            close()
            return
        }
        closeActiveSession()
        cardVisible = false
        aiGeneration += 1
        aiJob?.cancel()
        aiJob = null
        grammarEntry = null
        answerCredential = null
        ai = AiUi.Idle
        val selected = Selection(
            paragraphIndex = token.blockIndex,
            firstToken = token.index,
            lastToken = token.index,
            text = token.text,
            key = token.normalized,
        )
        selection = selected
        lastTapAt = nowMillis
        val nextGeneration = ++generation
        val session = LookupSession(
            id = UUID.randomUUID().toString(),
            generation = nextGeneration,
            displayVersion = nextGeneration,
            selection = selected,
            token = token,
            tapUtf16 = tapUtf16,
        )
        activeSession = session
        encounterObserver.invalidateLookup()
        lookup = LookupUi.Loading(token.text)
        lookupJob?.cancel()
        lookupJob = scope.launch {
            val (flow, bindingError) = try {
                withContext(Dispatchers.IO) { lexicalLookupState }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (isCurrent(session)) lookup = LookupUi.Failure(LexicalLookupFlow.UNAVAILABLE_MESSAGE)
                return@launch
            }
            if (!isCurrent(session)) return@launch
            if (flow == null) {
                if (isCurrent(session)) {
                    lookup = LookupUi.Failure(bindingError ?: LexicalLookupFlow.UNAVAILABLE_MESSAGE)
                }
                return@launch
            }
            val request = tapRequest(token, tapUtf16)
            if (request == null) {
                if (isCurrent(session)) lookup = LookupUi.Missing(token.normalized)
                return@launch
            }
            val outcome = try {
                flow.lookup(request) { isCurrent(session) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (isCurrent(session)) {
                    lookup = LookupUi.Failure("Local lexical analysis failed: ${error.message}")
                }
                return@launch
            }
            if (!isCurrent(session) || outcome is LexicalLookupFlow.Outcome.Stale) return@launch
            when (outcome) {
                is LexicalLookupFlow.Outcome.Presented -> {
                    val presentation = outcome.presentation
                    val ack = try {
                        toAcknowledgement(
                            session = session,
                            token = token,
                            presentation = presentation,
                            fromCache = outcome.fromCache,
                            now = System.currentTimeMillis(),
                        )
                    } catch (error: Exception) {
                        if (isCurrent(session)) {
                            lookup = LookupUi.Failure("Local context snapshot failed: ${error.message}")
                        }
                        return@launch
                    }
                    if (!isCurrent(session)) return@launch
                    if (ack == null) {
                        lookup = LookupUi.Missing(token.normalized)
                        session.acknowledgement = null
                        return@launch
                    }
                    session.acknowledgement = ack
                    session.historyRequest = request
                    session.dictionaryDisplays = presentation.history
                    lookup = if (presentation.resolution == LookupResolution.AMBIGUOUS) {
                        LookupUi.Multiple(
                            presentation.entry,
                            outcome.fromCache,
                            session.id,
                            session.displayVersion,
                        )
                    } else {
                        LookupUi.Success(
                            presentation.entry,
                            outcome.fromCache,
                            session.id,
                            session.displayVersion,
                        )
                    }
                    // Read the stored status of whatever unit this session resolves
                    // to. Until the lookup is committed there is nothing to address,
                    // so this is refreshed again after acknowledgement and promotion.
                    refreshWordStatus(session)
                }
                is LexicalLookupFlow.Outcome.Missing -> {
                    lookup = LookupUi.Missing(token.normalized)
                    session.acknowledgement = null
                }
                is LexicalLookupFlow.Outcome.Failure -> {
                    lookup = LookupUi.Failure(outcome.message)
                    session.acknowledgement = null
                }
                LexicalLookupFlow.Outcome.Stale -> Unit
            }
        }
        // A tap owns a single contextual request. The Bubble waits for its terminal
        // result before it can expose or acknowledge a dictionary fallback.
        if (autoContextTranslation) requestContextualTranslation()
    }

    /**
     * Called only after the first candidate row of the matching session is actually
     * visible in the active Reader viewport. The caller passes the exact session and
     * display version so a late callback cannot attach to a newer focus.
     */
    fun acknowledgeDisplayed(sessionId: String, displayVersion: Int, candidateKey: String? = null) {
        if (departing) return
        val session = activeSession ?: return
        if (!isCurrent(session) || session.id != sessionId || session.displayVersion != displayVersion) return
        val ack = session.acknowledgement ?: return
        val request = session.historyRequest ?: return
        val key = candidateKey ?: ack.candidates.first().candidate.candidateKey
        val display = session.dictionaryDisplays[key] ?: return
        if (display.key in session.acceptedDisplays) return
        // An alternative can be the first visible History snapshot, but it does not
        // confirm a direct dictionary primary that has not been shown.
        val firstDictionary = !session.admitted &&
            (ack.displayResolution == LookupResolution.AMBIGUOUS ||
                key == ack.candidates.singleOrNull()?.candidate?.candidateKey)
        if (firstDictionary) {
            session.admitted = true
            session.write = CompletableDeferred()
        }
        admitHistory(session, request, display, ack.takeIf { firstDictionary })
    }

    /** The geometry callback carries the exact immutable View that supplied this row. */
    fun acknowledgeContextDisplayed(view: ContextualTranslationSeam.View) {
        if (departing || contextualTranslation !== view || view.state != "OK") return
        val session = activeSession ?: return
        if (!isCurrent(session) || view.displayVersion != session.displayVersion) return
        val evidence = view.history ?: return
        val token = session.token ?: return
        if (evidence.request != tapRequest(token, session.tapUtf16) || view.text != evidence.row.gloss) return
        admitHistory(session, evidence.request, evidence.row, null)
    }

    private fun admitHistory(
        session: LookupSession,
        request: LexicalLookupRequest,
        display: HistoryDisplay,
        dictionary: LookupAcknowledgement?,
    ) {
        if (!session.acceptedDisplays.add(display.key)) return
        val admittedAt = System.currentTimeMillis()
        val before = session.historyWriteOrder
        val finished = CompletableDeferred<Unit>()
        session.historyWriteOrder = finished
        val dictionaryWrite = session.write.takeIf { dictionary != null }
        trackWrite(scope.launch {
            val provisional = try {
                before?.await()
                lookupWriteMutex.withLock {
                    withContext(Dispatchers.IO) {
                        try {
                            repository.recordHistoryDisplay(session.id, request, display, admittedAt, dictionary)
                        } catch (_: android.database.sqlite.SQLiteException) {
                            // Retry precisely the command admitted by the original geometry callback.
                            repository.recordHistoryDisplay(session.id, request, display, admittedAt, dictionary)
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                dictionaryWrite?.cancel(cancelled)
                throw cancelled
            } catch (_: Exception) {
                dictionaryWrite?.completeExceptionally(IllegalStateException("Dictionary display was not saved"))
                if (isCurrent(session)) error = "History write failed. A displayed result was not saved."
                return@launch
            } finally {
                // This gate orders storage attempts; a terminal failure is not inherited by successors.
                finished.complete(Unit)
            }
            if (provisional != null) {
                session.contextUnit = provisional
                session.committedContextDisplay = display
                refreshHighlights()
                refreshContextualStatus(session)
            }
            if (dictionaryWrite != null && dictionary != null) {
                session.eventId = session.id
                if (dictionary.displayResolution == LookupResolution.RESOLVED) {
                    session.committedUnitId = dictionary.candidates.singleOrNull()?.lexicalUnitId
                }
                dictionaryWrite.complete(session.id)
                statusGate.afterCommit(session.id)
                refreshHighlights()
                refreshEncounterCandidates()
                refreshWordStatus(session)?.join()
                statusGate.afterStatusPass(session.id)
            }
        })
    }

    fun selectCandidate(sessionId: String, displayVersion: Int, candidateKey: String) {
        if (departing) return
        val session = activeSession ?: return
        if (session.id != sessionId || session.displayVersion != displayVersion) return
        if (session.closed) return
        val ack = session.acknowledgement ?: return
        val candidateSnapshot = ack.candidates.firstOrNull {
            it.candidate.candidateKey == candidateKey
        } ?: return
        // Selection is not a substitute for the first-ranked row visibility check.
        // The row layout callback must have admitted the frozen payload already.
        if (!session.admitted) return
        val write = session.write ?: return
        val selectedGeneration = session.generation
        trackWrite(scope.launch {
            val eventId = try {
                write.await()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (isActive(session, selectedGeneration)) {
                    this@ReaderController.error = "Candidate selection failed: ${error.message}"
                }
                return@launch
            }
            try {
                lookupWriteMutex.withLock {
                    withContext(Dispatchers.IO) {
                        repository.promoteCandidate(eventId, candidateSnapshot.candidate.candidateKey)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (isActive(session, selectedGeneration)) {
                    this@ReaderController.error = "Candidate selection failed: ${error.message}"
                }
                return@launch
            }
            refreshHighlights()
            refreshEncounterCandidates()
            if (isActive(session, selectedGeneration)) {
                session.promotedUnitId = candidateSnapshot.lexicalUnitId
                session.committedUnitId = candidateSnapshot.lexicalUnitId
                lookup = LookupUi.Success(
                    TranslationEntry(
                        lemma = candidateSnapshot.candidate.lemma,
                        partOfSpeech = candidateSnapshot.candidate.upos,
                        primary = candidateSnapshot.candidate.gloss,
                        alternatives = emptyList(),
                        candidates = listOf(candidateSnapshot.candidate),
                    ),
                    fromCache = false,
                    sessionId = session.id,
                    displayVersion = session.displayVersion,
                )
                // Promotion is what makes an ambiguous result addressable; the pin
                // and known actions become available only now.
                refreshWordStatus(session)
            }
        })
    }

    fun clarify() {
        if (departing || !cardVisible) return
        val session = activeSession ?: return
        val text = session.selection.text
        val sentence = contextForSelection(session.selection) ?: run {
            ai = AiUi.Error("No valid sentence context is available for this selection.", AiAction.CLARIFY)
            return
        }
        if (sentence.length > 2000) {
            ai = AiUi.Error(
                "Sentence is longer than 2,000 UTF-16 units; AI clarification is disabled for this sentence.",
                AiAction.CLARIFY,
            )
            return
        }
        startAi(session, AiAction.CLARIFY) {
            when (val result = llm.clarify(text, sentence)) {
                is LlmResult.Success -> AiUi.Success(result.value.meaning, result.value.alternatives)
                is LlmResult.Failure -> AiUi.Error(describe(result.error), AiAction.CLARIFY)
            }
        }
    }

    fun translateSentence() {
        if (departing || !cardVisible) return
        val session = activeSession ?: return
        val sentence = contextForSelection(session.selection) ?: run {
            ai = AiUi.Error("No valid sentence context is available for this selection.", AiAction.TRANSLATE)
            return
        }
        if (sentence.length > 2000) {
            ai = AiUi.Error(
                "Sentence is longer than 2,000 UTF-16 units; translation is disabled for this sentence.",
                AiAction.TRANSLATE,
            )
            return
        }
        startAi(session, AiAction.TRANSLATE) {
            when (val result = llm.translate(sentence)) {
                is LlmResult.Success -> AiUi.Success(result.value.translation, emptyList())
                is LlmResult.Failure -> AiUi.Error(describe(result.error), AiAction.TRANSLATE)
            }
        }
    }

    fun airSource(): TeachingGrammarRequest? {
        val selection = selection ?: return null
        val document = readerDocument ?: return null
        val paragraph = document.paragraphs.getOrNull(selection.paragraphIndex) ?: return null
        val first = document.tokens.getOrNull(selection.firstToken) ?: return null
        val last = document.tokens.getOrNull(selection.lastToken) ?: return null
        val (start, end) = contextualSourceSpan ?: (first.startUtf16 to last.endUtf16)
        val bounds = SentenceSegmenter.boundsAt(paragraph.text, first.startUtf16, first.endUtf16)
        return if (first.blockIndex == selection.paragraphIndex && last.blockIndex == selection.paragraphIndex &&
            start >= bounds.startUtf16 && end <= bounds.endUtf16 && start < end
        ) TeachingGrammarRequest(bounds.text, start - bounds.startUtf16, end - bounds.startUtf16) else null
    }

    private var airCredential by mutableStateOf<Long?>(null)
    private var airJob: Job? = null
    private var airEpoch = 0
    private var airPending by mutableStateOf<AirOperation?>(null)
    private var airSlots by mutableStateOf<Map<AirOperation, AirSlot>>(emptyMap())

    val airBusy: Boolean
        get() = airPending != null && airCredential?.let(llm::isCurrentCredentialGeneration) == true

    val airLoadingOperation: AirOperation?
        get() = airPending.takeIf { airBusy }

    val airExplicitMeaning: Boolean
        get() = activeSession?.promotedUnitId != null

    fun airSameDictionaryScope(): Boolean {
        val session = activeSession ?: return false
        val token = session.token ?: return false
        val view = contextualTranslation ?: return false
        val source = view.history?.row?.sourceSegments
        if (!source.isNullOrEmpty()) {
            return source.singleOrNull()?.let { it.startUtf16 == token.startUtf16 && it.endUtf16 == token.endUtf16 } == true
        }
        val span = contextualSourceSpan
        return if (span != null) span == (token.startUtf16 to token.endUtf16)
        else !view.multiword && view.detectedForm == token.text
    }

    private fun airRequestMatches(operation: AirOperation, request: TeachingGrammarRequest): Boolean {
        val current = airSource() ?: return false
        return if (operation.isWord) request == current else request.sentence == current.sentence
    }

    fun airSlot(operation: AirOperation): AirSlot {
        if (airCredential?.let(llm::isCurrentCredentialGeneration) != true) return AirSlot()
        val slot = airSlots[operation] ?: return AirSlot()
        val request = slot.request ?: return slot
        return slot.takeIf { airRequestMatches(operation, request) } ?: AirSlot()
    }

    private fun reconcileAirFocus() {
        val obsolete = airSlots.filter { (operation, slot) ->
            slot.request?.let { !airRequestMatches(operation, it) } ?: operation.isWord
        }.keys
        if (airPending in obsolete) cancelAir()
        airSlots = airSlots - obsolete
    }

    fun runAir(operation: AirOperation, retry: Boolean = false) {
        if (departing || !cardVisible || airBusy) return
        val owner = activeSession ?: return
        val credential = llm.credentialGeneration()
        if (airCredential != credential) {
            clearAir()
            airCredential = credential
            if (retry) return
        }
        val slot = airSlot(operation)
        val request = if (retry) slot.request ?: return else airSource()
        val invalid = request?.problems()?.firstOrNull()
        if (request == null || invalid != null) {
            airSlots = airSlots + (operation to slot.copy(request = null,
                error = invalid ?: "Select a word or phrase inside one sentence."))
            return
        }
        val form = request.sentence.substring(request.focusStart, request.focusEnd)
        if (operation.isWord && (form.length > 200 ||
                request.sentence.indexOf(form) != request.sentence.lastIndexOf(form))) {
            airSlots = airSlots + (operation to slot.copy(request = null,
                error = "This word cannot be identified uniquely in the sentence. Try Sentence."))
            return
        }
        airSlots = airSlots + (operation to slot.copy(request = request, error = null, loading = true))
        airPending = operation
        val epoch = ++airEpoch
        airJob = scope.launch {
            fun current() = !departing && cardVisible && isCurrent(owner) && airEpoch == epoch
            fun publish(next: AirSlot) {
                if (current() && airRequestMatches(operation, request) && llm.isCurrentCredentialGeneration(credential)) {
                    airSlots = airSlots + (operation to next)
                }
            }
            try {
                when (operation) {
                    AirOperation.CLARIFY, AirOperation.WORD_RU -> when (
                        val result = llm.clarify(form, request.sentence, language = operation.language)
                    ) {
                        is LlmResult.Success -> publish(AirSlot(request, AirAnswer.Word(result.value)))
                        is LlmResult.Failure -> publish(slot.copy(request = request, error = describe(result.error)))
                    }
                    AirOperation.SENTENCE_EN, AirOperation.SENTENCE_RU -> when (
                        val result = llm.translate(request.sentence, operation.language)
                    ) {
                        is LlmResult.Success -> publish(AirSlot(request, AirAnswer.Text(result.value.translation)))
                        is LlmResult.Failure -> publish(slot.copy(request = request, error = describe(result.error)))
                    }
                    AirOperation.GRAMMAR -> when (val result = llm.grammar(request)) {
                        is LlmResult.Success -> publish(AirSlot(request, AirAnswer.Grammar(result.value)))
                        is LlmResult.Failure -> publish(slot.copy(request = request, error = describeGrammar(result.error)))
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                publish(slot.copy(request = request, error = "DeepSeek request failed. Retry."))
            } finally {
                if (current()) {
                    if (llm.isCurrentCredentialGeneration(credential)) {
                        airPending = null
                        val latest = airSlot(operation)
                        if (latest.loading) publish(latest.copy(loading = false))
                    } else clearAir()
                }
            }
        }
    }

    fun cancelAir() {
        val operation = airPending ?: return
        ++airEpoch
        airJob?.cancel()
        airJob = null
        airPending = null
        airSlots[operation]?.let { airSlots = airSlots + (operation to it.copy(loading = false)) }
    }

    private fun clearAir() {
        cancelAir()
        airSlots = emptyMap()
        airCredential = null
    }

    val airDictionaryScope: Boolean
        get() = contextualTranslation?.let { it.state == "OK" && !it.text.isNullOrBlank() } != true ||
            activeSession?.promotedUnitId != null

    data class AirStatusTarget internal constructor(
        val dictionary: Boolean, val id: String, val status: SavedWordStatus,
        val session: String, val displayVersion: Int, val statusGeneration: Int,
    )

    fun airStatusTarget(): AirStatusTarget? {
        val session = activeSession ?: return null
        if (!cardVisible || wordStatusBusy) return null
        val dictionary = airDictionaryScope
        val id = (if (dictionary) statusActionUnitId else contextualStatusTarget?.id) ?: return null
        val status = (if (dictionary) wordStatus else contextualStatus) ?: return null
        return AirStatusTarget(dictionary, id, status, session.id, session.displayVersion,
            if (dictionary) statusReadGeneration else contextualStatusReadGeneration)
    }

    fun applyAirStatus(target: AirStatusTarget, learned: Boolean) {
        if (airStatusTarget() != target) return
        val known = target.status != SavedWordStatus.KNOWN
        val pinned = target.status != SavedWordStatus.PINNED
        if (target.dictionary) {
            if (learned) setCurrentWordKnown(known) else setCurrentWordPinned(pinned)
        } else {
            if (learned) setCurrentContextKnown(known) else setCurrentContextPinned(pinned)
        }
    }

    fun grammar() {
        if (departing || !cardVisible) return
        val session = activeSession ?: return
        if (grammarEntry != null) return
        val credential = llm.credentialGeneration()
        val previous = (ai as? AiUi.Success)?.takeIf {
            answerCredential == credential && llm.isCurrentCredentialGeneration(credential)
        }
        val request = airSource()
        val problem = request?.problems()?.firstOrNull()
        val entry = GrammarEntry(session, credential, previous, request?.takeIf { problem == null })
        grammarEntry = entry
        if (entry.request == null) {
            ai = AiUi.Error(problem ?: "Select a word or phrase within one sentence.", AiAction.GRAMMAR)
            return
        }
        runGrammar(entry, entry.request)
    }

    val canRetryGrammar: Boolean
        get() = grammarEntry?.let {
            it.request != null && isCurrent(it.session) && cardVisible && llm.isCurrentCredentialGeneration(it.credential)
        } == true

    fun retryGrammar() {
        val entry = grammarEntry ?: return
        if ((ai as? AiUi.Error)?.action != AiAction.GRAMMAR) return
        if (canRetryGrammar) entry.request?.let { runGrammar(entry, it) }
        else if (!llm.isCurrentCredentialGeneration(entry.credential)) dismissGrammar()
    }

    private fun runGrammar(entry: GrammarEntry, request: TeachingGrammarRequest) {
        startAi(entry.session, AiAction.GRAMMAR, entry.credential) {
            when (val result = llm.grammar(request)) {
                is LlmResult.Success -> AiUi.Grammar(result.value)
                is LlmResult.Failure -> AiUi.Error(describe(result.error), AiAction.GRAMMAR)
            }
        }
    }

    fun dismissGrammar(): Boolean {
        val entry = grammarEntry ?: return false
        aiGeneration += 1
        aiJob?.cancel()
        aiJob = null
        grammarEntry = null
        val previous = entry.previous?.takeIf {
            !departing && cardVisible && isCurrent(entry.session) && llm.isCurrentCredentialGeneration(entry.credential)
        }
        answerCredential = entry.credential.takeIf { previous != null }
        ai = previous ?: AiUi.Idle
        return true
    }

    private fun startAi(
        session: LookupSession,
        action: AiAction,
        credentialGeneration: Long = llm.credentialGeneration(),
        block: suspend () -> AiUi,
    ) {
        if (activeAiAction == action && aiJob?.isActive == true) return
        val actionGeneration = ++aiGeneration
        aiJob?.cancel()
        if (action != AiAction.GRAMMAR) {
            grammarEntry = null
            answerCredential = null
        }
        activeAiAction = action
        ai = if (action == AiAction.GRAMMAR) AiUi.GrammarLoading else AiUi.Loading
        aiJob = scope.launch {
            fun stillCurrent(): Boolean =
                !departing && isCurrent(session) && cardVisible && aiGeneration == actionGeneration
            try {
                val next = block()
                if (stillCurrent()) {
                    if (llm.isCurrentCredentialGeneration(credentialGeneration)) {
                        if (next is AiUi.Success) answerCredential = credentialGeneration
                        ai = next
                    } else {
                        grammarEntry = null
                        answerCredential = null
                        ai = AiUi.Idle
                    }
                }
            } catch (error: CancellationException) {
                if (stillCurrent()) {
                    grammarEntry = null
                    answerCredential = null
                    ai = AiUi.Idle
                }
                throw error
            } catch (_: Exception) {
                if (stillCurrent()) {
                    ai = if (llm.isCurrentCredentialGeneration(credentialGeneration)) {
                        AiUi.Error("DeepSeek request failed. Retry.", action)
                    } else {
                        grammarEntry = null
                        answerCredential = null
                        AiUi.Idle
                    }
                }
            }
        }
    }

    fun openCard() {
        if (selection != null) {
            if (!cardVisible) encounterObserver.invalidateModal()
            cardVisible = true
        }
    }

    /**
     * Start the experimental context translation for the current word.
     *
     * <p>Offered for any valid current gesture, including a legacy Missing. It
     * never replaces [lookup] or writes vocabulary, pin/known or an encounter, and does nothing when no experimental provider is installed.
     *
     * <p>A tap owns at most one context request: once this session already has a
     * loading or terminal view, another call is a no-op rather than a second
     * inference. Opening the full card therefore cannot repeat the work.
     */
    fun requestContextualTranslation() {
        val provider = ContextualTranslationSeam.provider ?: return
        val session = activeSession ?: return
        if (departing || !isCurrent(session) || session.contextRequested) return
        session.contextRequested = true
        val token = session.token
        val factory = requestFactory
        val paragraph = token?.let { readerDocument?.paragraphs?.getOrNull(it.blockIndex) }
        val hint = token?.let { tapRequest(it, session.tapUtf16)?.tokenHint }
        if (token == null || factory == null || paragraph == null || hint == null) {
            contextualTranslation = ContextualTranslationSeam.View(
                state = "ABSTAIN",
                detail = "No valid context for this selection",
                displayVersion = session.displayVersion,
            )
            return
        }
        // Clearing this view closes publication for the session, even if a provider
        // cannot cancel inference that has already reached its native call.
        contextualTranslation = ContextualTranslationSeam.View(
            state = "LOADING",
            requestId = null,
            displayVersion = session.displayVersion,
        )
        try {
            provider.request(
                sessionToken = session.id,
                blockIndex = token.blockIndex,
                tokenText = token.text,
                tokenStartUtf16 = hint.startUtf16,
                tokenEndUtf16 = hint.endUtf16,
                tapUtf16 = session.tapUtf16,
                displayVersion = session.displayVersion,
                factory = factory,
                paragraphId = paragraph.blockId,
                paragraphText = paragraph.text,
                publish = publish@ { view ->
                    if (departing || !isCurrent(session) ||
                        contextualTranslation?.state != "LOADING" ||
                        contextualTranslation?.displayVersion != session.displayVersion ||
                        view.displayVersion != session.displayVersion
                    ) return@publish
                    contextualTranslation = view
                    reconcileAirFocus()
                },
            )
        } catch (_: Exception) {
            if (isCurrent(session) && contextualTranslation?.state == "LOADING") {
                contextualTranslation = ContextualTranslationSeam.View(
                    state = "ERROR", displayVersion = session.displayVersion,
                )
            }
        }
    }

    /** Drops the experimental view and invalidates this session's request. */
    private fun invalidateContextual() {
        val session = activeSession
        contextualTranslation = null
        contextualStatusReadGeneration += 1
        contextualStatus = null
        contextualStatusTarget = null
        if (session != null) {
            ContextualTranslationSeam.provider?.invalidate(session.id)
        }
    }

    fun closeCard() {
        clearAir()
        invalidateContextual()
        cardVisible = false
        encounterObserver.invalidateModal()
        aiGeneration += 1
        aiJob?.cancel()
        aiJob = null
        grammarEntry = null
        answerCredential = null
        ai = AiUi.Idle
    }

    /** Close an outside tap, Back, or the card X and remove the word highlight. */
    fun dismissSelection() {
        if (selection != null || cardVisible) close()
    }

    fun close() {
        closeActiveSession()
        generation += 1
        selection = null
        lookup = LookupUi.Idle
        cardVisible = false
        aiGeneration += 1
        aiJob?.cancel()
        aiJob = null
        grammarEntry = null
        answerCredential = null
        ai = AiUi.Idle
        lookupJob?.cancel()
        lookupJob = null
        lastTapAt = 0L
    }

    fun consumePendingAnchor() {
        pendingAnchor = null
    }

    /** Reserves input order before a debounce so a stale delayed save cannot win. */
    fun reserveActivitySequence(): Int = if (departing) activitySeq else ++activitySeq

    fun saveAnchor(anchor: ReadingAnchor) {
        saveAnchor(anchor, reserveActivitySequence())
    }

    /**
     * Reports the first real pointer-origin scroll the list actually consumed.
     *
     * An ordinary Reader already touched the document on load, so this is a no-op
     * there. A Vocabulary inspection deliberately skipped that write; the first genuine
     * scroll is the moment it becomes reading activity, so only now is recency updated
     * (and the normal progress-save path becomes available to the screen).
     */
    fun onGenuineUserScroll() {
        if (departing) return
        if (contextRequest == null || inspectionTouchStarted) return
        inspectionTouchStarted = true
        lastRecencyWrite = trackWrite(scope.launch {
            try {
                progressGate.beforeWrite(documentId)
                withContext(Dispatchers.IO) { repository.touchDocument(documentId) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                this@ReaderController.error = "Reading activity could not be saved: ${error.message}"
            }
        })
    }

    fun saveAnchor(anchor: ReadingAnchor, sequence: Int) {
        if (departing) return
        if (sequence > activitySeq) activitySeq = sequence
        lastProgressSave = trackWrite(scope.launch {
            try {
                progressWriteMutex.withLock {
                    progressGate.beforeWrite(documentId)
                    withContext(Dispatchers.IO) {
                        repository.saveProgress(
                            documentId,
                            anchor.blockId,
                            anchor.offsetInBlockUtf16,
                            lifetimeOrdinal,
                            sequence,
                        )
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                this@ReaderController.error = "Progress save failed: ${error.message}"
            }
        })
    }

    /**
     * Waits for the latest accepted anchor and recency writes.
     *
     * Both are activity writes of this Reader lifetime; leaving it must not publish
     * either one after a newer Reader has restored an older row.
     */
    suspend fun awaitPendingProgress() {
        lastProgressSave?.join()
        lastRecencyWrite?.join()
    }

    /**
     * Waits for every accepted durable write this Reader may still have in flight.
     *
     * The caller closes the controller first, so no new lookup or status can start;
     * already admitted commit/promotion/status writes are allowed to finish. Network
     * inference and unadmitted lookups are deliberately not part of this barrier.
     */
    suspend fun awaitAcceptedWrites() {
        awaitPendingProgress()
        // Snapshot and re-check until empty: a promotion can be admitted while another
        // write is completing, and a single "last job" reference could miss it.
        while (true) {
            val pending = synchronized(acceptedWrites) { acceptedWrites.toList() }
            if (pending.isEmpty()) return
            pending.forEach { it.join() }
        }
    }

    fun clearError() {
        error = null
    }

    private fun refreshHighlights(): Job {
        val generation = ++highlightGeneration
        return scope.launch {
            val next = withContext(Dispatchers.IO) { repository.highlights(documentId) }
            // An older read must not overwrite the marking of a newer state, even when
            // it finishes last. This is what keeps a successful write after a focus
            // change from publishing a stale document.
            if (highlightGeneration == generation) highlights = next
        }
    }

    // ------------------------------------------------------- encounter policy

    /**
     * Called by the Reader screen on a real viewport pass.
     *
     * The controller owns the lifecycle/focus/modal predicate and the durable write;
     * the screen only supplies real geometry. Updates are handled in one batch per pass
     * and only [EncounterUpdate.Committed] produces a database call.
     */
    fun observeViewport(
        layouts: Map<Int, androidx.compose.ui.text.TextLayoutResult>,
        origins: Map<Int, androidx.compose.ui.geometry.Offset>,
        viewport: androidx.compose.ui.geometry.Rect,
        userScroll: Boolean,
    ) {
        if (departing) return
        if (!encounterObserver.isReady) return
        if (encounterLifetimeClosed) return
        // A pass over a restoring list is not reading activity, whatever the caller
        // believes; the screen marks restores explicitly and this closes the gap.
        if (userScroll && restoringPosition) return
        val updates = encounterObserver.observe(
            layouts = layouts,
            origins = origins,
            viewport = viewport,
            state = EncounterForegroundState(
                resumed = readerResumed,
                windowFocused = windowFocused,
                cardOpen = cardVisible || settingsOpen || overlayVisible,
                lookupInFlight = lookup is LookupUi.Loading,
            ),
        )
        updates.forEach { update ->
            when (update) {
                is EncounterUpdate.Committed -> commitEncounter(update)
                else -> Unit
            }
        }
    }

    /**
     * One durable insert for one qualified sentence.
     *
     * The candidate already carries the epoch and the single evidence event that were
     * valid when it was indexed; neither is re-read here. The store re-checks them
     * transactionally, so a reset between qualification and write is rejected instead
     * of being absorbed into the new cycle.
     */
    private fun commitEncounter(update: EncounterUpdate.Committed) {
        if (departing) return
        val identity = encounterIdentity ?: return
        if (encounterLifetimeClosed) return
        val candidate = update.visit.candidate
        val key = candidate.key(identity)
        val lifetime = encounterLifetime
        scope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    repository.recordEncounter(
                        key = key,
                        evidenceLookupEventId = candidate.evidenceLookupEventId,
                        expectedEpoch = candidate.expectedEpoch,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // The write did not happen, so the sentence is not permanently spent.
                encounterObserver.releasePending(candidate)
                if (isEncounterLifetimeCurrent(lifetime)) {
                    this@ReaderController.error =
                        "Encounter could not be recorded: ${error.message}"
                }
                return@launch
            }
            // The tracker keeps the sentence pending until the database confirms it.
            // An inserted row and a confirmed duplicate are both durable; a rejection or
            // a thrown error releases the pending marker so a later, separately qualified
            // visit of the same sentence is allowed again.
            when (result) {
                is EncounterWrite.Inserted -> {
                    encounterObserver.confirmCommitted(candidate)
                }
                is EncounterWrite.Duplicate -> {
                    encounterObserver.confirmCommitted(candidate)
                }
                is EncounterWrite.Rejected -> {
                    encounterObserver.releasePending(candidate)
                }
                else -> encounterObserver.releasePending(candidate)
            }
            // A result for a closed or replaced Reader must not publish anything.
            if (!isEncounterLifetimeCurrent(lifetime)) return@launch
            if (result is EncounterWrite.Inserted) refreshHighlights()
        }
    }

    private fun isEncounterLifetimeCurrent(lifetime: Int): Boolean =
        !encounterLifetimeClosed && encounterLifetime == lifetime

    /** The Reader screen reports lifecycle state changes that invalidate visits. */
    fun onReaderResumed() {
        readerResumed = true
        // Qualification resumes from a clean slate: an unfinished visit from before the
        // pause is never restored.
        if (!encounterObserver.isReady && encounterIdentity != null) {
            startEncounterObserver()
        } else {
            encounterObserver.invalidateLifecycle()
        }
    }

    fun onReaderPaused() {
        readerResumed = false
        encounterObserver.invalidateLifecycle()
    }

    fun onWindowFocusChanged(focused: Boolean) {
        if (windowFocused == focused) return
        windowFocused = focused
        if (!focused) encounterObserver.invalidateLifecycle()
    }

    /**
     * The covering surfaces that stay on screen: the quick popover and the full card.
     * This is a persistent predicate, not a one-shot event, so a timer can never restart
     * while such a surface is still showing.
     */
    fun onOverlayVisibilityChanged(overlayVisible: Boolean) {
        if (this.overlayVisible == overlayVisible) return
        this.overlayVisible = overlayVisible
        encounterObserver.setOverlayVisible(overlayVisible)
    }

    /** The settings sheet is a covering modal surface, not reading time. */
    fun onSettingsVisibilityChanged(open: Boolean) {
        if (settingsOpen == open) return
        settingsOpen = open
        if (open) encounterObserver.invalidateModal()
    }

    /** The screen reports a real layout/font change, so timers cannot survive it. */
    fun onReaderLayoutChanged() {
        encounterObserver.invalidateLayout()
    }

    /**
     * Declares the provenance of the movement that is starting. The screen derives it
     * from actual pointer input, not from `isScrollInProgress`, so an app-driven move
     * can never be mistaken for a reader gesture.
     */
    fun onMovementProvenance(userDriven: Boolean) {
        encounterObserver.setMovementProvenance(userDriven)
    }

    fun onEncounterScrollStarted(userDriven: Boolean) {
        if (userDriven) {
            restoringPosition = false
            encounterObserver.setMovementProvenance(true)
            encounterObserver.onUserScrollStarted()
        } else {
            // A programmatic move (anchor restore, app-driven jump) invalidates an
            // in-flight visit instead of qualifying the sentence it scrolls past.
            restoringPosition = true
            encounterObserver.onProgrammaticScrollStarted()
        }
    }

    fun onEncounterScrollStopped() {
        encounterObserver.onUserScrollStopped()
    }

    /** True while the observer may still qualify new visits for this Reader. */
    val encountersActive: Boolean
        get() = encounterObserver.isReady && readerResumed && !encounterLifetimeClosed

    /** Stops qualification for this Reader lifetime; the list stays in the database. */
    fun stopEncounters() {
        encounterLifetimeClosed = true
        encounterLifetime += 1
        encounterObserver.stop()
    }

    /**
     * Committed occurrences of confirmed units, used by the screen to rebuild the
     * candidate index after a new lookup or a promotion.
     */
    fun refreshEncounterCandidates() {
        val identity = encounterIdentity ?: return
        refillEncounterCandidates(identity)
    }

    /**
     * Reloads the candidate index. The read is generation- and lifetime-guarded: a
     * result that arrives after another refresh, a reset of the observer or the close of
     * this Reader is discarded rather than published into a different state.
     */
    private fun refillEncounterCandidates(identity: ReaderIdentity) {
        val reader = readerDocument ?: return
        val lifetime = encounterLifetime
        val request = ++encounterCandidateGeneration
        scope.launch {
            val occurrences = withContext(Dispatchers.IO) {
                repository.confirmedOccurrences(documentId)
            }
            if (!isEncounterLifetimeCurrent(lifetime)) return@launch
            if (encounterCandidateGeneration != request) return@launch
            if (encounterIdentity != identity) return@launch
            confirmedOccurrences = occurrences
            encounterObserver.rebindCandidates(
                paragraphs = reader.paragraphs,
                occurrences = occurrences,
                identity = identity,
            )
        }
    }

    /**
     * Builds the observer for this Reader lifetime from the durable state. Only PINNED
     * units are suppressed; KNOWN still accumulates because a later confirmed lookup
     * reactivates its marking.
     */
    private fun startEncounterObserver() {
        val identity = encounterIdentity ?: return
        val reader = readerDocument ?: return
        val lifetime = encounterLifetime
        val request = ++encounterCandidateGeneration
        scope.launch {
            val occurrences = withContext(Dispatchers.IO) {
                repository.confirmedOccurrences(documentId)
            }
            if (!isEncounterLifetimeCurrent(lifetime)) return@launch
            if (encounterCandidateGeneration != request) return@launch
            val committed = withContext(Dispatchers.IO) {
                repository.committedEncounterKeys(occurrences.map { it.lexicalUnitId }.toSet())
            }
            if (!isEncounterLifetimeCurrent(lifetime)) return@launch
            if (encounterCandidateGeneration != request) return@launch
            val pinned = withContext(Dispatchers.IO) {
                occurrences.map { it.lexicalUnitId }.toSet()
                    .filter { repository.savedWordStatus(it) == SavedWordStatus.PINNED }
                    .toSet()
            }
            if (!isEncounterLifetimeCurrent(lifetime)) return@launch
            confirmedOccurrences = occurrences
            encounterObserver.start(identity, committed, pinned)
            encounterObserver.rebindCandidates(
                paragraphs = reader.paragraphs,
                occurrences = occurrences,
                identity = identity,
            )
        }
    }

    /**
     * Resolves the exact committed unit id this session may act on, or null.     *
     * Three things are required, and admission alone is not one of them: the session
     * must still be current, the durable event id must have come back, and the
     * identity must be confirmed either by a direct resolved display or by a
     * successful promotion. An ambiguous result has no committed unit until the
     * existing candidate promotion succeeds, so the buttons stay inert until then.
     */
    /**
     * The exact unit a session addresses, or null.
     *
     * This is about the session's own durable state, not about whether it is still
     * focused: a committed session keeps addressing its unit after the user moved on,
     * which is what lets a late write update a card that re-opened the same unit. The
     * caller decides whether it also has to be the current session.
     */
    private fun committedUnitIdOf(session: LookupSession): String? {
        if (session.closed) return null
        // A committed event id is the proof that the occurrence was durably recorded.
        if (session.eventId == null) return null
        return session.committedUnitId
    }

    /** The unit the open card may act on right now: committed and still current. */
    private fun actionableUnitId(session: LookupSession): String? {
        if (!isCurrent(session)) return null
        return committedUnitIdOf(session)
    }

    /**
     * Publishes the stored status for the current session, or clears it.
     *
     * A stale session must not touch anything here. Bumping the read generation or
     * clearing the observable status for a session the user already left would
     * invalidate a newer, valid read and blank the card that is actually open, so the
     * currency check comes first and the method returns before it changes any state.
     *
     * Actions are published only together with the stored status: until the read for
     * this exact unit comes back, `statusActionUnitId` stays null and the buttons are
     * inert. The read is generation-guarded and re-checks the actionable unit, so a
     * read that started before a write, a promotion or a focus change cannot publish.
     */
    private fun refreshWordStatus(session: LookupSession): Job? {
        if (!isCurrent(session)) return null
        val unitId = actionableUnitId(session)
        val generation = ++statusReadGeneration
        // Withdraw the actions while the authoritative status is unknown.
        statusActionUnitId = null
        if (unitId == null) {
            wordStatus = null
            return null
        }
        wordStatus = null
        return scope.launch {
            val stored = try {
                withContext(Dispatchers.IO) {
                    statusGate.beforeRead(unitId)
                    val read = repository.savedWordStatus(unitId)
                    statusGate.afterRead(unitId, read)
                    read
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (statusReadGeneration == generation) {
                    statusActionUnitId = null
                    wordStatus = null
                    this@ReaderController.error = "Status could not be read: ${error.message}"
                }
                return@launch
            }
            if (statusReadGeneration != generation) return@launch
            // Do not publish a status for a session that is no longer current.
            if (!isCurrent(session) || actionableUnitId(session) != unitId) return@launch
            wordStatus = stored
            // A unit that is not part of the saved collection has no status to act on.
            statusActionUnitId = unitId.takeIf { stored != null }
        }
    }

    /**
     * Applies an explicit pin or learned mark to the unit the open card refers to.
     *
     * No action is allowed before the stored status of this exact unit is known: the
     * write would otherwise guess a transition from an unknown starting point.
     *
     * The target id is captured at the moment of the tap together with a generation,
     * so focus changes during the write cannot retarget it. Starting the write
     * invalidates every status read that began earlier, so none of them can publish
     * over the confirmed result.
     *
     * On success the confirmed status is published to whichever card is open at that
     * moment, as long as it addresses the **same** `lexical_unit_id` — including a
     * card opened after the originating session was closed. A card showing a
     * different unit is never touched; only the document marking is refreshed for it.
     */
    private fun actionableContextUnit(session: LookupSession): LearningUnitRef.Provisional? =
        session.contextUnit.takeIf { contextualTranslation?.history?.row === session.committedContextDisplay }

    private fun refreshContextualStatus(session: LookupSession) {
        if (!isCurrent(session)) return
        val unit = actionableContextUnit(session) ?: return
        val generation = ++contextualStatusReadGeneration
        contextualStatus = null
        contextualStatusTarget = null
        scope.launch {
            val stored = try {
                withContext(Dispatchers.IO) {
                    statusGate.beforeRead(unit.id)
                    val read = repository.learningStatus(unit)
                    statusGate.afterRead(unit.id, read)
                    read
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (contextualStatusReadGeneration == generation && isCurrent(session)) {
                    error = "Contextual status could not be read."
                }
                return@launch
            }
            if (contextualStatusReadGeneration == generation && isCurrent(session) &&
                actionableContextUnit(session) == unit
            ) {
                contextualStatus = stored
                contextualStatusTarget = unit.takeIf { stored != null }
            }
        }
    }

    fun setCurrentContextPinned(pinned: Boolean) = applyWordStatus(pinned, null, contextual = true)

    fun setCurrentContextKnown(known: Boolean) = applyWordStatus(null, known, contextual = true)

    fun setCurrentWordPinned(pinned: Boolean) = applyWordStatus(pinned = pinned, known = null)

    fun setCurrentWordKnown(known: Boolean) = applyWordStatus(pinned = null, known = known)

    private fun applyWordStatus(pinned: Boolean?, known: Boolean?, contextual: Boolean = false) {
        if (departing) return
        val session = activeSession ?: return
        // Actions stay inert until the authoritative status has been read back: the
        // published unit is set only together with a successful read, so this single
        // guard covers both "no committed unit" and "status not known yet".
        val unit = if (contextual) {
            actionableContextUnit(session)?.takeIf { it == contextualStatusTarget && cardVisible }
        } else {
            actionableUnitId(session)?.takeIf { it == statusActionUnitId }?.let { LearningUnitRef.Dictionary(it) }
        } ?: return
        val unitId = unit.id
        // One status write at a time, whichever card started it. The slot is held until
        // the write really finishes, so a focus change cannot open a second write and a
        // confirmed result can never be superseded by a later one.
        if (wordStatusBusy) return
        // Reads that started before this write are stale from here on.
        if (contextual) contextualStatusReadGeneration += 1 else statusReadGeneration += 1
        wordStatusBusy = true
        trackWrite(scope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    val target = when {
                        pinned != null -> if (pinned) SavedWordStatus.PINNED else SavedWordStatus.AUTO_TRACKED
                        known != null -> if (known) SavedWordStatus.KNOWN else SavedWordStatus.AUTO_TRACKED
                        else -> error("no status action")
                    }
                    statusGate.beforeWrite(unitId, target)
                    when {
                        pinned != null -> repository.setUnitPinned(unit, pinned)
                        known != null -> repository.setUnitKnown(unit, known)
                        else -> error("no status action")
                    }
                }
            } catch (error: CancellationException) {
                // The write did not confirm anything, so the slot is released without
                // publishing a status.
                wordStatusBusy = false
                throw error
            } catch (error: Exception) {
                this@ReaderController.error = "Status could not be saved: ${error.message}"
                wordStatusBusy = false
                return@launch
            }
            // The marking depends on this unit's status, so the document is refreshed
            // for every successful write, whoever is focused now. It is awaited so the
            // published status and the visible marking are consistent at the moment the
            // card shows the confirmed result.
            refreshHighlights().join()
            if (unit is LearningUnitRef.Dictionary) refreshEncounterCandidates()
            val current = activeSession
            if (unit is LearningUnitRef.Provisional && current != null && actionableContextUnit(current) == unit) {
                contextualStatusReadGeneration += 1
                contextualStatus = result
                contextualStatusTarget = unit
            } else if (unit is LearningUnitRef.Dictionary && current != null && actionableUnitId(current) == unitId) {
                // Invalidate reads that raced this commit, then publish the stored truth.
                statusReadGeneration += 1
                wordStatus = result
                statusActionUnitId = unitId
            }
            // Otherwise the user is on another unit: its own read owns its status, and
            // the confirmed change above is already reflected in the document marking.
            // The result itself is never dropped — it is durable and its marking is live.
            wordStatusBusy = false
        })
    }

    private fun closeActiveSession() {
        clearAir()
        invalidateContextual()
        activeSession?.closed = true
        lookupJob?.cancel()
        lookupJob = null
        activeSession = null
        // Reads that belong to the session being closed must not publish into the next
        // card.
        statusReadGeneration += 1
        statusActionUnitId = null
        wordStatus = null
        // wordStatusBusy is deliberately NOT reset here. A status write that is still
        // running keeps its single-in-flight slot until it really finishes, otherwise a
        // focus change would allow a second concurrent write and the first confirmed
        // result could be dropped.
    }

    private fun isCurrent(session: LookupSession): Boolean =
        activeSession === session && generation == session.generation && !session.closed

    private fun isActive(session: LookupSession, selectedGeneration: Int): Boolean =
        activeSession === session && generation == selectedGeneration && !session.closed

    /**
     * Builds the canonical tap request from the exact displayed block and the token
     * the gesture produced. [tapUtf16] is the actual character coordinate when the
     * gesture path has one; it is passed through unchanged and never synthesized
     * from the token start.
     */
    private fun tapRequest(
        token: ReaderToken,
        tapUtf16: Int?,
    ): net.awkay.spanishreader.integration.core.language.contract.LexicalLookupRequest? {
        val factory = requestFactory ?: return null
        val paragraph = readerDocument?.paragraphs?.getOrNull(token.blockIndex) ?: return null
        return factory.tapRequest(paragraph.blockId, paragraph.text, token, tapUtf16)
    }

    private fun toAcknowledgement(
        session: LookupSession,
        token: ReaderToken,
        presentation: LexicalPresentationMapper.LexicalPresentation.Representable,
        fromCache: Boolean,
        now: Long,
    ): LookupAcknowledgement? {
        val paragraph = readerDocument?.paragraphs?.getOrNull(token.blockIndex) ?: return null
        val sentence = SentenceSegmenter.boundsAt(paragraph.text, token.startUtf16, token.endUtf16)
        val relativeStart = token.startUtf16 - sentence.startUtf16
        val relativeEnd = token.endUtf16 - sentence.startUtf16
        if (relativeStart < 0 || relativeEnd > sentence.text.length || relativeEnd < relativeStart) return null
        val context = ContextClipper.clip(sentence.text, relativeStart, relativeEnd) ?: return null
        if (!context.contains(token.text)) return null
        // The v1 User DB contract permits exactly one candidate for a direct
        // RESOLVED event. The card may show alternatives through More, but only
        // the selected primary is persisted as the viewed value. Ambiguous
        // events keep all candidates because the user can explicitly promote
        // one of them later.
        val historyCandidates = if (presentation.resolution == LookupResolution.RESOLVED) {
            presentation.candidates.take(1)
        } else {
            presentation.candidates
        }
        val candidates = historyCandidates.map {
            LookupCandidateSnapshot(
                candidate = it,
                lexicalUnitId = LexicalIdentity.unitId(it),
            )
        }
        if (candidates.isEmpty()) return null
        return LookupAcknowledgement(
            sessionId = session.id,
            documentId = documentId,
            blockId = paragraph.blockId,
            blockTextHash = CanonicalHash.block(paragraph.text),
            tokenStartUtf16 = token.startUtf16,
            tokenEndUtf16 = token.endUtf16,
            surfaceForm = token.text,
            normalizedForm = token.normalized,
            contextSentence = context.take(4000),
            dictionaryVersion = presentation.dictionaryVersion,
            displayResolution = presentation.resolution,
            candidates = candidates,
            resultSource = if (fromCache) LookupResultSource.LOCAL_CACHE else LookupResultSource.LOCAL_DICTIONARY,
            trigger = LookupTrigger.SINGLE_TAP,
            occurredAt = now,
        )
    }

    private fun contextForSelection(selected: Selection): String? {
        val paragraph = readerDocument?.paragraphs?.getOrNull(selected.paragraphIndex) ?: return null
        val token = readerDocument?.tokens?.getOrNull(selected.firstToken) ?: return null
        val sentence = SentenceSegmenter.boundsAt(paragraph.text, token.startUtf16, token.endUtf16)
        val relativeStart = token.startUtf16 - sentence.startUtf16
        val relativeEnd = token.endUtf16 - sentence.startUtf16
        if (relativeStart < 0 || relativeEnd > sentence.text.length || relativeEnd < relativeStart) return null
        return ContextClipper.clip(sentence.text, relativeStart, relativeEnd)
    }

    private fun describeGrammar(error: LlmError): String = when (error) {
        is LlmError.MalformedResponse, is LlmError.EmptyResponse, LlmError.Truncated,
        LlmError.UnsupportedContentType -> {
            if (BuildConfig.DEBUG) {
                val reason = (error as? LlmError.MalformedResponse)?.reason
                val code = reason?.takeIf { it.startsWith("GRAMMAR_") &&
                    it.all { c -> c in 'A'..'Z' || c in "_[]:," } }
                    ?: error::class.simpleName
                Log.w("ReaderHuiderDeepSeek", "Grammar response rejected: $code")
            }
            "DeepSeek couldn’t provide a usable grammar explanation. Try again."
        }
        else -> describe(error)
    }

    private fun describe(error: LlmError): String {
        if (BuildConfig.DEBUG) {
            LlmErrorPresenter.diagnostic(error)?.let { Log.w("ReaderHuiderDeepSeek", it) }
        }
        return LlmErrorPresenter.userMessage(error)
    }
}

/** The same UTF-16 boundary contract the User DB applies to stored offsets. */
private fun isCodePointBoundary(text: String, offset: Int): Boolean {
    if (offset !in 0..text.length) return false
    if (offset in 1 until text.length &&
        Character.isLowSurrogate(text[offset]) && Character.isHighSurrogate(text[offset - 1])
    ) {
        return false
    }
    return true
}
