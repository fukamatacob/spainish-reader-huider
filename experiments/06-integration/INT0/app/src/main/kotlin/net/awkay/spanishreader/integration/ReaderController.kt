package net.awkay.spanishreader.integration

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
import net.awkay.spanishreader.integration.core.model.CanonicalHash
import net.awkay.spanishreader.integration.core.reader.ContextClipper
import net.awkay.spanishreader.integration.core.reader.ReaderToken
import net.awkay.spanishreader.integration.core.reader.SentenceSegmenter
import net.awkay.spanishreader.integration.core.userdb.HighlightOccurrence
import net.awkay.spanishreader.integration.core.userdb.LookupAcknowledgement
import net.awkay.spanishreader.integration.core.userdb.LookupCandidateSnapshot
import net.awkay.spanishreader.integration.core.userdb.LookupResolution
import net.awkay.spanishreader.integration.core.userdb.LookupResultSource
import net.awkay.spanishreader.integration.core.userdb.LookupTrigger
import net.awkay.spanishreader.integration.core.userdb.ProgressRestore
import net.awkay.spanishreader.integration.core.userdb.SavedWordStatus
import net.awkay.spanishreader.integration.core.userdb.UserRepository
import net.awkay.spanishreader.poc05a.document.Document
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

class ReaderController(
    val documentId: String,
    private val repository: UserRepository,
    private val llm: LlmCoordinator,
    private val scope: CoroutineScope,
    lexicalLookupBinding: LexicalLookupBinding? = null,
    private val lexicalLookupError: String? = null,
) {
    var document: Document? by mutableStateOf(null)
        private set
    var readerDocument: ReaderDocument? by mutableStateOf(null)
        private set
    var selection: Selection? by mutableStateOf(null)
        private set
    var lookup: LookupUi by mutableStateOf(LookupUi.Idle)
        private set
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
     * Manual learning status of the unit the open card currently refers to.
     *
     * It is read back from the database after every write, so the buttons always
     * show stored truth rather than an optimistic guess. Null means "no actionable
     * identity": either no unit is committed yet or the result is still ambiguous.
     */
    var wordStatus: SavedWordStatus? by mutableStateOf(null)
        private set

    /** Set while a status write is in flight, so the buttons cannot double-fire. */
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

    private var statusGeneration = 0

    /** Guards publication of stored-status reads so a stale read cannot win. */
    private var statusReadGeneration = 0

    /** Guards publication of highlight reads so an older list cannot overwrite a newer. */
    private var highlightGeneration = 0

    /**
     * The one Reader-facing lexical path. It is built over the fixed port binding
     * supplied by the composition root and keeps a bounded cache for this Reader's
     * lifetime. There is no direct legacy-language-core call in the controller.
     */
    private val lookupFlow: LexicalLookupFlow? = lexicalLookupBinding?.let { LexicalLookupFlow(it) }

    private var requestFactory: LexicalLookupRequestFactory? = null

    private var generation = 0
    private var lifetimeOrdinal = 1
    private var activitySeq = 0
    private var lastTapAt = 0L
    private var aiJob: Job? = null
    private var aiGeneration = 0
    private var lookupJob: Job? = null
    private var activeSession: LookupSession? = null
    private val lookupWriteMutex = Mutex()
    private val progressWriteMutex = Mutex()
    private var lastProgressSave: Job? = null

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
    ) {
        var acknowledgement: LookupAcknowledgement? = null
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

    suspend fun load() {
        val loaded = try {
            withContext(Dispatchers.IO) { repository.loadDocument(documentId) }
        } catch (error: Exception) {
            this.error = "Document load failed: ${error.message}"
            return
        } ?: run {
            error = "Document not found"
            return
        }
        val (stored, blocks) = loaded
        // Reserve the lifetime and read the saved anchor before publishing the Reader.
        // Otherwise a gesture could arrive while lifetimeOrdinal still has its default
        // value and write progress under an ordinal that was never assigned.
        val assignedLifetime = withContext(Dispatchers.IO) { repository.beginReaderLifetime(documentId) }
        val restored = withContext(Dispatchers.IO) { repository.restoreProgress(documentId) }
        val model = withContext(Dispatchers.IO) { repository.toDocument(stored, blocks) }
        ReaderSupport.problem(model)?.let {
            error = it
            return
        }
        // Tokenization and paragraph construction can be large; keep it off the UI
        // thread so opening an accepted but large TXT does not block input dispatch.
        val reader = withContext(Dispatchers.IO) { ReaderDocument.from(model) }
        val identity = ReaderDocumentIdentity(
            documentId = documentId,
            contentHash = stored.contentHash,
            documentModelVersion = stored.documentModelVersion,
            blocksRevision = stored.blocksRevision,
        )
        lifetimeOrdinal = assignedLifetime
        pendingAnchor = when (restored) {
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
        if (restored == ProgressRestore.None) {
            // A new document has no saved anchor to overwrite. This is the one
            // non-passive open decision allowed by the contract; existing progress is
            // never rewritten merely because the Reader opened.
            val first = blocks.firstOrNull()
            if (first != null) {
                withContext(Dispatchers.IO) {
                    repository.saveProgress(documentId, first.blockId, 0, lifetimeOrdinal, 0)
                }
            }
        }
        withContext(Dispatchers.IO) { repository.touchDocument(documentId) }
    }

    fun onTokenTap(
        token: ReaderToken,
        nowMillis: Long,
        doubleTapWindow: Long,
        tapUtf16: Int? = null,
    ) {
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
        )
        activeSession = session
        lookup = LookupUi.Loading(token.text)
        lookupJob?.cancel()
        lookupJob = scope.launch {
            val flow = lookupFlow
            if (flow == null) {
                if (isCurrent(session)) {
                    lookup = LookupUi.Failure(lexicalLookupError ?: LexicalLookupFlow.UNAVAILABLE_MESSAGE)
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
    }

    /**
     * Called only after the first candidate row of the matching session is actually
     * visible in the active Reader viewport. The caller passes the exact session and
     * display version so a late callback cannot attach to a newer focus.
     */
    fun acknowledgeDisplayed(sessionId: String, displayVersion: Int) {
        val session = activeSession ?: return
        if (session.id != sessionId || session.displayVersion != displayVersion) return
        if (session.closed || session.acknowledgement == null) return
        admit(session)
    }

    private fun admit(session: LookupSession): Boolean {
        if (session.closed || activeSession !== session || session.acknowledgement == null) return false
        if (session.admitted) return true
        val ack = session.acknowledgement ?: return false
        session.admitted = true
        val deferred = CompletableDeferred<String>()
        session.write = deferred
        scope.launch {
            try {
                val id = lookupWriteMutex.withLock {
                    withContext(Dispatchers.IO) { repository.recordDisplayedLookup(ack) }
                }
                session.eventId = id
                // The event is durably committed and its identity is fixed now.
                if (ack.displayResolution == LookupResolution.RESOLVED) {
                    session.committedUnitId = ack.candidates.singleOrNull()?.lexicalUnitId
                }
                deferred.complete(id)
                if (error?.startsWith("History write failed") == true) {
                    error = null
                }
                // The document marking changed for every Reader, not only this card.
                refreshHighlights()
                // Publish the actionable identity and its stored status together, so
                // the header can never enable an action on an uncommitted unit.
                refreshWordStatus(session)
            } catch (error: CancellationException) {
                deferred.cancel(error)
                throw error
            } catch (error: Exception) {
                deferred.completeExceptionally(error)
                if (isCurrent(session)) this@ReaderController.error = "History write failed: ${error.message}"
            }
        }
        return true
    }

    fun selectCandidate(sessionId: String, displayVersion: Int, candidateKey: String) {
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
        scope.launch {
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
        }
    }

    fun clarify() {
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
        startAi(session, AiAction.CLARIFY, preflight = { llm.preflightError() }) {
            when (val result = llm.clarify(text, sentence)) {
                is LlmResult.Success -> AiUi.Success(result.value.meaning, result.value.alternatives)
                is LlmResult.Failure -> AiUi.Error(describe(result.error), AiAction.CLARIFY)
            }
        }
    }

    fun translateSentence() {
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
        startAi(session, AiAction.TRANSLATE, preflight = { llm.preflightError() }) {
            when (val result = llm.translate(sentence)) {
                is LlmResult.Success -> AiUi.Success(result.value.translation, emptyList())
                is LlmResult.Failure -> AiUi.Error(describe(result.error), AiAction.TRANSLATE)
            }
        }
    }

    private fun startAi(
        session: LookupSession,
        action: AiAction,
        preflight: suspend () -> LlmError? = { null },
        block: suspend () -> AiUi,
    ) {
        aiJob?.cancel()
        val actionGeneration = ++aiGeneration
        ai = AiUi.Idle
        aiJob = scope.launch {
            fun stillCurrent(): Boolean =
                isCurrent(session) && cardVisible && aiGeneration == actionGeneration
            try {
                // Do not show "Talking to DeepSeek..." while the pure offline
                // preflight is still deciding; no network request happens here.
                val preflightError = preflight()
                if (preflightError != null) {
                    if (stillCurrent()) ai = AiUi.Error(describe(preflightError), action)
                    return@launch
                }
                if (stillCurrent()) ai = AiUi.Loading
                val next = block()
                if (stillCurrent()) ai = next
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (stillCurrent()) {
                    ai = AiUi.Error("DeepSeek request failed: ${error.message}", action)
                }
            }
        }
    }

    fun openCard() {
        if (selection != null) cardVisible = true
    }

    fun closeCard() {
        cardVisible = false
        aiGeneration += 1
        aiJob?.cancel()
        aiJob = null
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
        ai = AiUi.Idle
        lookupJob?.cancel()
        lookupJob = null
        lastTapAt = 0L
    }

    fun consumePendingAnchor() {
        pendingAnchor = null
    }

    /** Reserves input order before a debounce so a stale delayed save cannot win. */
    fun reserveActivitySequence(): Int = ++activitySeq

    fun saveAnchor(anchor: ReadingAnchor) {
        saveAnchor(anchor, reserveActivitySequence())
    }

    fun saveAnchor(anchor: ReadingAnchor, sequence: Int) {
        if (sequence > activitySeq) activitySeq = sequence
        lastProgressSave = scope.launch {
            try {
                progressWriteMutex.withLock {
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
        }
    }

    /** Wait for the latest explicit anchor write before leaving or reopening. */
    suspend fun awaitPendingProgress() {
        lastProgressSave?.join()
    }

    fun clearError() {
        error = null
    }

    private fun refreshHighlights() {
        val generation = ++highlightGeneration
        scope.launch {
            val next = withContext(Dispatchers.IO) { repository.highlights(documentId) }
            // An older read must not overwrite the marking of a newer state, even when
            // it finishes last. This is what keeps a successful write after a focus
            // change from publishing a stale document.
            if (highlightGeneration == generation) highlights = next
        }
    }

    /**
     * Resolves the exact committed unit id this session may act on, or null.
     *
     * Three things are required, and admission alone is not one of them: the session
     * must still be current, the durable event id must have come back, and the
     * identity must be confirmed either by a direct resolved display or by a
     * successful promotion. An ambiguous result has no committed unit until the
     * existing candidate promotion succeeds, so the buttons stay inert until then.
     */
    private fun actionableUnitId(session: LookupSession): String? {
        if (!isCurrent(session) || session.closed) return null
        // A committed event id is the proof that the occurrence was durably recorded.
        if (session.eventId == null) return null
        return session.committedUnitId
    }

    /**
     * Publishes the stored status for the current session, or clears it.
     *
     * The read is generation-guarded: a status read that started for an earlier
     * focus can never land in the current card, and the actionable unit is part of
     * the guard so a same-session identity change is also covered.
     */
    private fun refreshWordStatus(session: LookupSession) {
        val generation = ++statusReadGeneration
        val unitId = actionableUnitId(session)
        statusActionUnitId = unitId
        if (unitId == null) {
            wordStatus = null
            return
        }
        val readFor = unitId
        scope.launch {
            val stored = withContext(Dispatchers.IO) { repository.savedWordStatus(readFor) }
            if (statusReadGeneration != generation) return@launch
            // Do not publish a status for a session that is no longer current.
            if (isCurrent(session) && actionableUnitId(session) == readFor) {
                wordStatus = stored
            }
        }
    }

    /**
     * Applies an explicit pin or learned mark to the unit the open card refers to.
     *
     * The target id is captured at the moment of the tap together with the session
     * and a generation, so a focus change during the write cannot apply the result
     * to another word. The UI is never blocked: the write runs on IO and the stored
     * status is read back before it is published. A write error is reported and the
     * buttons keep showing the last confirmed status, never an assumed success.
     *
     * A write that wins after the user moved on still belongs to the unit it was
     * started on: it refreshes the document marking so the confirmed change is not
     * lost, but it never publishes that unit's status into the new card.
     */
    fun setCurrentWordPinned(pinned: Boolean) = applyWordStatus(pinned = pinned, known = null)

    fun setCurrentWordKnown(known: Boolean) = applyWordStatus(pinned = null, known = known)

    private fun applyWordStatus(pinned: Boolean?, known: Boolean?) {
        val session = activeSession ?: return
        val unitId = actionableUnitId(session) ?: return
        if (wordStatusBusy) return
        val generation = ++statusGeneration
        wordStatusBusy = true
        scope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    when {
                        pinned != null -> repository.setWordPinned(unitId, pinned)
                        known != null -> repository.setWordKnown(unitId, known)
                        else -> error("no status action")
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (statusGeneration == generation) {
                    this@ReaderController.error = "Status could not be saved: ${error.message}"
                    wordStatusBusy = false
                }
                return@launch
            }
            // The marking depends on this unit's status, so the document is refreshed
            // for every successful write, whoever is focused now.
            refreshHighlights()
            if (statusGeneration != generation || activeSession !== session) {
                // The user moved on: their new card must not show this unit's status.
                return@launch
            }
            if (actionableUnitId(session) != unitId) return@launch
            wordStatus = result
            wordStatusBusy = false
        }
    }

    private fun closeActiveSession() {
        activeSession?.closed = true
        lookupJob?.cancel()
        lookupJob = null
        activeSession = null
        // A status action belongs to the session it started in. Invalidate it so a
        // late write can never be attributed to the newly focused word.
        statusGeneration += 1
        statusReadGeneration += 1
        statusActionUnitId = null
        wordStatusBusy = false
        wordStatus = null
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

    private fun describe(error: LlmError): String {
        if (BuildConfig.DEBUG) {
            LlmErrorPresenter.diagnostic(error)?.let { Log.w("ReaderHuiderDeepSeek", it) }
        }
        return LlmErrorPresenter.userMessage(error)
    }
}
