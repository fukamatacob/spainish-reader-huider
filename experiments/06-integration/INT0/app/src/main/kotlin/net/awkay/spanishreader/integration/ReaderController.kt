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
import net.awkay.spanishreader.integration.core.dictionary.DictionaryLookup
import net.awkay.spanishreader.integration.core.dictionary.LocalDictionaryCandidate
import net.awkay.spanishreader.integration.core.dictionary.LocalLookupResult
import net.awkay.spanishreader.integration.core.dictionary.LexicalIdentity
import net.awkay.spanishreader.integration.core.language.LanguageCore
import net.awkay.spanishreader.integration.core.language.LexicalMeaning
import net.awkay.spanishreader.integration.core.language.MissingReason
import net.awkay.spanishreader.integration.core.language.WordAnalysis
import net.awkay.spanishreader.integration.core.language.WordTarget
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
    private val dictionary: DictionaryLookup,
    private val llm: LlmCoordinator,
    private val scope: CoroutineScope,
    private val languageCore: LanguageCore? = null,
    private val languageCoreError: String? = null,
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

    private val cache = mutableMapOf<String, LocalLookupResult>()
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

    fun onTokenTap(token: ReaderToken, nowMillis: Long, doubleTapWindow: Long) {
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
            val coreError = languageCoreError
            if (languageCore == null && coreError != null) {
                if (isCurrent(session)) lookup = LookupUi.Failure(coreError)
                return@launch
            }
            val cacheKey = lookupCacheKey(token)
            val cached = cache[cacheKey]
            val result = try {
                cached ?: withContext(Dispatchers.IO) {
                    val core = languageCore
                    if (core != null) lookupWithLanguageCore(core, token) else dictionary.lookup(token.text)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (isCurrent(session)) lookup = LookupUi.Failure("Local dictionary failed: ${error.message}")
                return@launch
            }
            if (!isCurrent(session)) return@launch
            if (result.isMissing) {
                lookup = LookupUi.Missing(token.normalized)
                session.acknowledgement = null
                return@launch
            }
            if (!result.isMissing) cache[cacheKey] = result
            val entry = toEntry(result)
            val ack = try {
                toAcknowledgement(
                    session = session,
                    token = token,
                    result = result,
                    fromCache = cached != null,
                    now = System.currentTimeMillis(),
                )
            } catch (error: Exception) {
                if (isCurrent(session)) {
                    lookup = LookupUi.Failure("Local context snapshot failed: ${error.message}")
                }
                return@launch
            }
            if (!isCurrent(session)) return@launch
            session.acknowledgement = ack
            lookup = if (result.isAmbiguous) {
                LookupUi.Multiple(entry, cached != null, session.id, session.displayVersion)
            } else {
                LookupUi.Success(entry, cached != null, session.id, session.displayVersion)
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
                deferred.complete(id)
                if (isCurrent(session) && error?.startsWith("History write failed") == true) {
                    error = null
                }
                refreshHighlights()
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
        scope.launch {
            highlights = withContext(Dispatchers.IO) { repository.highlights(documentId) }
        }
    }

    private fun closeActiveSession() {
        activeSession?.closed = true
        lookupJob?.cancel()
        lookupJob = null
        activeSession = null
    }

    private fun isCurrent(session: LookupSession): Boolean =
        activeSession === session && generation == session.generation && !session.closed

    private fun isActive(session: LookupSession, selectedGeneration: Int): Boolean =
        activeSession === session && generation == selectedGeneration && !session.closed

    /**
     * The same surface form can have different local meanings in different
     * sentences and in different occurrences of one sentence. The key therefore
     * includes the sentence-relative token span, not only the surface form and
     * sentence text.
     */
    private fun lookupCacheKey(token: ReaderToken): String {
        val paragraph = readerDocument?.paragraphs?.getOrNull(token.blockIndex)
            ?: return buildString {
                append(token.normalized)
                append('\u0000')
                append(token.blockIndex)
                append(':')
                append(token.startUtf16)
                append(':')
                append(token.endUtf16)
            }
        val sentence = SentenceSegmenter.boundsAt(paragraph.text, token.startUtf16, token.endUtf16)
        val relativeStart = token.startUtf16 - sentence.startUtf16
        val relativeEnd = token.endUtf16 - sentence.startUtf16
        return buildString {
            append(token.normalized)
            append('\u0000')
            append(relativeStart)
            append(':')
            append(relativeEnd)
            append('\u0000')
            append(sentence.text)
        }
    }

    private suspend fun lookupWithLanguageCore(core: LanguageCore, token: ReaderToken): LocalLookupResult {
        val paragraph = readerDocument?.paragraphs?.getOrNull(token.blockIndex)
            ?: return emptyLookup(token)
        val sentence = SentenceSegmenter.boundsAt(paragraph.text, token.startUtf16, token.endUtf16)
        val start = token.startUtf16 - sentence.startUtf16
        val end = token.endUtf16 - sentence.startUtf16
        if (start < 0 || end > sentence.text.length || end <= start) return emptyLookup(token)
        val target = WordTarget(
            surfaceForm = token.text,
            normalizedForm = token.normalized,
            blockId = paragraph.blockId,
            tokenStartUtf16 = start,
            tokenEndUtf16 = end,
            sentence = sentence.text,
        )
        val started = System.nanoTime()
        val result = when (val analysis = core.analyze(target)) {
            is WordAnalysis.Resolved -> (listOf(analysis.meaning) + analysis.alternatives)
                .toLookupResult(core.version, token, resolved = true)
            is WordAnalysis.Ambiguous -> analysis.alternatives.toLookupResult(core.version, token, resolved = false)
            is WordAnalysis.Missing -> emptyLookup(token)
            is WordAnalysis.Error -> throw IllegalStateException(analysis.message)
        }
        if (BuildConfig.DEBUG) {
            Log.i("INT1Timing", "analyze ms=${(System.nanoTime() - started) / 1_000_000}")
        }
        return result
    }

    private fun List<LexicalMeaning>.toLookupResult(
        version: String,
        token: ReaderToken,
        resolved: Boolean,
    ): LocalLookupResult {
        val candidates = mapIndexed { index, meaning -> meaning.toCandidate(index, version) }
            .distinctBy { listOf(it.lemma, it.pos, it.gloss) }
            .mapIndexed { index, candidate -> candidate.copy(rank = index) }
        return LocalLookupResult(
            query = token.text,
            normalizedQuery = token.normalized,
            dictionaryVersion = version,
            candidates = candidates,
            resolvedPrimary = resolved,
        )
    }

    private fun LexicalMeaning.toCandidate(rank: Int, version: String): LocalDictionaryCandidate {
        val gloss = contextualTranslation ?: translation.orEmpty()
        return LocalDictionaryCandidate(
            candidateKey = meaningId,
            lexemeUid = "$sourceId:$lemma",
            senseUid = meaningId,
            formUid = "$sourceId:$form",
            lemma = lemma,
            normalizedLemma = lemma.lowercase(),
            pos = pos,
            upos = upos ?: pos,
            gloss = gloss,
            // The current User DB requires one dictionary version per event.
            // Source/version provenance will get its own additive field in C2.
            dictionaryVersion = version,
            rank = rank,
        )
    }

    private fun emptyLookup(token: ReaderToken): LocalLookupResult =
        LocalLookupResult(
            query = token.text,
            normalizedQuery = token.normalized,
            dictionaryVersion = languageCore?.version ?: "int1",
            candidates = emptyList(),
        )

    private fun toEntry(result: LocalLookupResult): TranslationEntry {
        val first = result.candidates.firstOrNull()
        return TranslationEntry(
            lemma = first?.lemma ?: result.query,
            partOfSpeech = first?.upos ?: "?",
            primary = first?.gloss ?: "",
            alternatives = result.candidates.drop(1).map { it.gloss },
            candidates = result.candidates,
        )
    }

    private fun toAcknowledgement(
        session: LookupSession,
        token: ReaderToken,
        result: LocalLookupResult,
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
        val historyCandidates = if (result.resolvedPrimary) {
            result.candidates.take(1)
        } else {
            result.candidates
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
            dictionaryVersion = result.dictionaryVersion,
            displayResolution = if (result.resolvedPrimary || candidates.size == 1) {
                LookupResolution.RESOLVED
            } else {
                LookupResolution.AMBIGUOUS
            },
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
