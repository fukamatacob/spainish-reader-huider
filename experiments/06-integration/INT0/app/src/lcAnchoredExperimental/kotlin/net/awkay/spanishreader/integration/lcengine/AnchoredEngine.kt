package net.awkay.spanishreader.integration.lcengine

import android.content.Context
import android.os.SystemClock
import android.util.Log
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import net.awkay.spanishreader.diagnostic.NativeBergamot
import org.json.JSONObject

/**
 * The one resident experimental engine for the process.
 *
 * Lifecycle contract for LC-READER-EXPERIMENTAL-01:
 *
 * * nothing heavy loads until the first explicit contextual request;
 * * exactly one engine exists per process ([obtain]);
 * * at most one native/ONNX lookup executes at a time — the [execution] mutex
 *   serialises them, so no unbounded queue can form;
 * * a superseded request is dropped before it starts an inference;
 * * a running native call is never torn down because a coroutine was cancelled.
 *
 * Source selection is the accepted U-LONGEST rule: the exact context is
 * tokenized, [UInventory] selects the source span covering the tap, and the
 * overlapping source token indices of that span are what Bergamot/SimAlign/
 * Anchored consume. The detected form is the exact substring of the source
 * text, never a join of tokens.
 *
 * The engine owns no Reader state and no cache.
 */
class AnchoredEngine private constructor(
    private val appContext: Context,
) : Closeable {

    /** One contextual result for one request. All offsets are context-relative. */
    data class Outcome(
        val status: String,
        val reason: String?,
        val baselineStatus: String,
        val baselinePrimary: String?,
        val detectedForm: String?,
        val detectedKind: String,
        val selectionStatus: String,
        val selectedIsTap: Boolean,
        val selectedStart: Int,
        val selectedEnd: Int,
        val sourceSegments: List<IntArray>,
        val primary: String?,
        val targetText: String?,
        val targetStart: Int,
        val targetEnd: Int,
        val targetSegments: List<IntArray>,
        val attempted: Boolean,
        val changedPrimary: Boolean,
        val mtText: String,
        val bergamotMs: Long,
        val simAlignMs: Long,
        val anchoredMs: Long,
        val selectionMs: Long,
    )

    /**
     * The intermediates a single request actually used, offered to an optional
     * diagnostics sink after routing. Capturing does not run any inference.
     */
    data class Intermediates(
        val mt: String,
        val sourceTokens: List<Tokenizer.Token>,
        val targetTokens: List<Tokenizer.Token>,
        val selectedIndices: IntArray,
        val similarity: Array<DoubleArray>,
        val sourceBpeToWord: IntArray,
        val targetBpeToWord: IntArray,
        val pairs: Array<IntArray>,
        val baseline: SimAlign.Extraction,
        val status: String,
        val reason: String?,
        val surface: String?,
        val start: Int,
        val end: Int,
        val attempted: Boolean,
        val changedPrimary: Boolean,
        val proposed: Array<IntArray>,
        val eligible: IntArray,
        val admitted: IntArray,
        val component: IntArray,
        val candidatePairs: Array<IntArray>,
    )

    /** Descriptive measurements; not production thresholds. */
    data class Measurements(
        val coldInitMs: Long,
        val bergamotMs: Long,
        val simAlignMs: Long,
        val anchoredMs: Long,
        val bergamotRequests: Int,
        val onnxSessionRuns: Int,
        val memoryBeforeLoadKb: Long,
        val memoryAfterLoadKb: Long,
        val assetsBytes: Long,
        val inventorySequences: Int,
    )

    private data class Loaded(
        val simAlign: SimAlign,
        val inventory: UInventory,
        val generation: String,
        val assetsBytes: Long,
    )

    private val loadLock = Mutex()
    private var loaded: Loaded? = null
    private var loadError: String? = null
    private var closed = false
    private var coldInitMs = -1L
    private var memoryBeforeLoadKb = -1L
    private var memoryAfterLoadKb = -1L
    private val execution = Mutex()
    private val bergamotRequests = AtomicInteger()
    private val onnxRuns = AtomicInteger()
    /** Optional diagnostics sink; replaced by the verification harness only. */
    @Volatile
    var intermediateSink: ((Intermediates) -> Unit)? = null

    @Volatile private var lastBergamotMs = -1L
    @Volatile private var lastSimAlignMs = -1L
    @Volatile private var lastAnchoredMs = -1L

    val generation: String?
        get() = loaded?.generation

    val unavailableReason: String?
        get() = loadError

    /** Load once, lazily, off the main thread; then reuse the resident runtime. */
    suspend fun ensureLoaded(): String? = loadLock.withLock {
        if (closed) return "experimental runtime released"
        loaded?.let { return null }
        loadError?.let { return it }
        val started = SystemClock.elapsedRealtime()
        memoryBeforeLoadKb = residentMemoryKb()
        var model: SimAlign? = null
        var nativeReady = false
        var installedBytes = 0L
        try {
            val prepared = prepareAssets()
            installedBytes = prepared.second
            nativeReady = true
            NativeBergamot.nativeInit(File(prepared.first, "config.yml").absolutePath)
            model = SimAlign(
                File(prepared.first, "compacted-8layer-int8.onnx"),
                File(prepared.first, "vocab.txt"),
                THREADS,
                { onnxRuns.incrementAndGet() },
            )
            val inventory = UInventory()
            FileInputStream(File(prepared.first, "u_inventory.txt")).use { inventory.load(it) }
            if (inventory.sequenceCount() != INVENTORY_SEQUENCES) {
                throw IllegalStateException(
                    "U inventory sequence count ${inventory.sequenceCount()} != $INVENTORY_SEQUENCES")
            }
            loaded = Loaded(model, inventory, GENERATION, installedBytes)
            coldInitMs = SystemClock.elapsedRealtime() - started
            memoryAfterLoadKb = residentMemoryKb()
            Log.i(TAG, "loaded coldInitMs=$coldInitMs assetsBytes=$installedBytes" +
                " inventorySequences=${inventory.sequenceCount()}" +
                " memoryBeforeKb=$memoryBeforeLoadKb memoryAfterKb=$memoryAfterLoadKb")
            null
        } catch (error: Throwable) {
            // A partially initialised native/ONNX runtime is torn down here so a
            // failed load cannot leave a live session behind.
            runCatching { model?.close() }
            if (nativeReady) runCatching { NativeBergamot.nativeClose() }
            removePartialFiles()
            loadError = error.message ?: error.javaClass.simpleName
            loadError
        }
    }

    sealed interface Analyzed {
        data object Dropped : Analyzed
        data class Unavailable(val message: String) : Analyzed
        data class Ready(val outcome: Outcome) : Analyzed
    }

    /**
     * Translate the context and run one aligned lookup using U-LONGEST selection.
     *
     * @param tapStart context-relative start of the source tap span
     * @param tapEnd context-relative end of the source tap span
     * @param isStillWanted consulted before the serialized section and again
     *   immediately before the native call, so a superseded request never starts
     *   an inference.
     */
    suspend fun analyze(
        isStillWanted: () -> Boolean,
        contextText: String,
        tapStart: Int,
        tapEnd: Int,
    ): Analyzed {
        if (!isStillWanted()) return Analyzed.Dropped
        return execution.withLock {
            if (!isStillWanted()) return Analyzed.Dropped
            val runtime = loaded ?: return Analyzed.Unavailable(
                loadError ?: "experimental runtime unavailable")

            // 1-3. Tokenize, U-LONGEST selection, overlapping source indices of the
            // selected span, and the preserved overlap/lexical gates.
            val selectionStarted = SystemClock.elapsedRealtime()
            val selection = try {
                SourceSelection.select(runtime.inventory, contextText, tapStart, tapEnd)
            } catch (error: Throwable) {
                return Analyzed.Ready(errorOutcome(
                    "SELECTION_FAILED: ${error.message ?: error.javaClass.simpleName}",
                    contextText, selectionStarted))
            }
            val selectionMs = SystemClock.elapsedRealtime() - selectionStarted
            val sourceTokens = selection.tokens
            val selected = selection.selected
            val selectedIndices = selection.sourceIndices
            if (!selection.lexical()) {
                return Analyzed.Ready(abstainedOutcome(
                    selection.gate!!, contextText, selection, selectionMs))
            }
            if (!isStillWanted()) return Analyzed.Dropped

            // 4. Bergamot.
            val bergamotStarted = SystemClock.elapsedRealtime()
            bergamotRequests.incrementAndGet()
            val translated = try {
                JSONObject(NativeBergamot.nativeTranslate(contextText))
            } catch (error: Throwable) {
                return Analyzed.Ready(errorOutcome(
                    "TRANSLATION_FAILED: ${error.message ?: error.javaClass.simpleName}",
                    contextText, selectionStarted))
            }
            val bergamotMs = SystemClock.elapsedRealtime() - bergamotStarted
            lastBergamotMs = bergamotMs
            if (translated.has("error")) {
                return Analyzed.Ready(errorOutcome(
                    "TRANSLATION_FAILED: ${translated.optString("error")}",
                    contextText, selectionStarted))
            }
            val mt = translated.getString("translation")
            // The MT is the tokenizer input for the alignment side, exactly as in
            // the accepted pipeline: it is not re-tokenized anywhere else.
            val targetTokens = Tokenizer.tokenize(mt)
            val sourceWords = sourceTokens.map { it.surface }
            val targetWords = targetTokens.map { it.surface }

            if (!isStillWanted()) return Analyzed.Dropped

            // 5. SimAlign, one session.run.
            val alignStarted = SystemClock.elapsedRealtime()
            val aligned = try {
                runtime.simAlign.align(sourceWords, targetWords)
            } catch (error: Throwable) {
                return Analyzed.Ready(errorOutcome(
                    "ALIGNMENT_FAILED: ${error.message ?: error.javaClass.simpleName}",
                    contextText, selectionStarted))
            }
            val simAlignMs = SystemClock.elapsedRealtime() - alignStarted
            lastSimAlignMs = simAlignMs

            // 6. Anchored post-processing over the same intermediates.
            val anchoredStarted = SystemClock.elapsedRealtime()
            val baseline = SimAlign.extractTargetSpan(mt, targetTokens, aligned.pairs,
                sourceWords.size, selectedIndices)
            val anchorTokens = sourceTokens.map {
                AnchoredTargetSpan.Token(it.index, it.surface, it.start, it.end, it.lexical)
            }
            val targetAnchors = targetTokens.map {
                AnchoredTargetSpan.Token(it.index, it.surface, it.start, it.end, it.lexical)
            }
            val routed = try {
                AnchoredCandidateRouting.compute(
                    mt, anchorTokens, targetAnchors,
                    AnchoredCandidateRouting.Inputs(selectedIndices, sourceWords.size, aligned.pairs,
                        baseline, aligned.similarity, aligned.sourceBpeToWord, aligned.targetBpeToWord),
                    AnchoredCandidateRouting.RecordedCandidate(baseline.status, baseline.reason, null,
                        baseline.surface, baseline.start, baseline.end, aligned.pairs),
                )
            } catch (error: Throwable) {
                return Analyzed.Ready(errorOutcome(
                    "ANCHORED_FAILED: ${error.message ?: error.javaClass.simpleName}",
                    contextText, selectionStarted))
            }
            val anchoredMs = SystemClock.elapsedRealtime() - anchoredStarted
            lastAnchoredMs = anchoredMs

            // Offer the intermediates of this very request to an optional sink.
            // No extra inference, tokenization or session run happens here.
            intermediateSink?.invoke(Intermediates(
                mt = mt,
                sourceTokens = sourceTokens,
                targetTokens = targetTokens,
                selectedIndices = selectedIndices,
                similarity = aligned.similarity,
                sourceBpeToWord = aligned.sourceBpeToWord,
                targetBpeToWord = aligned.targetBpeToWord,
                pairs = aligned.pairs,
                baseline = baseline,
                status = routed.status,
                reason = routed.reason,
                surface = routed.surface,
                start = routed.start,
                end = routed.end,
                attempted = routed.attempted,
                changedPrimary = routed.changedPrimary,
                proposed = routed.proposed,
                eligible = routed.eligible,
                admitted = routed.admitted,
                component = routed.component,
                candidatePairs = routed.pairs ?: emptyArray(),
            ))

            val outcome = Outcome(
                status = routed.status,
                reason = routed.reason,
                baselineStatus = baseline.status,
                baselinePrimary = if (baseline.ok()) baseline.surface else null,
                detectedForm = selected.surface,
                detectedKind = if (selection.multiword()) "MULTIWORD" else "WORD",
                selectionStatus = selected.status,
                selectedIsTap = selected.selectedIsTap,
                selectedStart = selected.start,
                selectedEnd = selected.end,
                // One exact, continuous source span for the U-LONGEST unit. The
                // individual overlapping token indices above are what alignment
                // consumes; they are never reported as a segmented unit.
                sourceSegments = listOf(intArrayOf(selected.start, selected.end)),
                primary = routed.surface,
                targetText = mt,
                targetStart = routed.start,
                targetEnd = routed.end,
                targetSegments = if (routed.surface == null) emptyList()
                else listOf(intArrayOf(routed.start, routed.end)),
                attempted = routed.attempted,
                changedPrimary = routed.changedPrimary,
                mtText = mt,
                bergamotMs = bergamotMs,
                simAlignMs = simAlignMs,
                anchoredMs = anchoredMs,
                selectionMs = selectionMs,
            )
            Log.i(TAG, "result status=${outcome.status} selection=${outcome.selectionStatus}" +
                " kind=${outcome.detectedKind} changedPrimary=${outcome.changedPrimary}" +
                " selectionMs=${outcome.selectionMs} bergamotMs=${outcome.bergamotMs}" +
                " simAlignMs=${outcome.simAlignMs} anchoredMs=${outcome.anchoredMs}" +
                " bergamotRequests=${bergamotRequests.get()} onnxRuns=${onnxRuns.get()}" +
                " memoryKb=${residentMemoryKb()}")
            Analyzed.Ready(outcome)
        }
    }

    private fun abstainedOutcome(
        reason: String,
        contextText: String,
        selection: SourceSelection.Selection,
        selectionMs: Long,
    ): Outcome {
        val selected = selection.selected
        return Outcome(
            status = "ABSTAIN",
            reason = reason,
            baselineStatus = "ABSTAIN",
            baselinePrimary = null,
            detectedForm = selected.surface,
            detectedKind = if (selection.multiword()) "MULTIWORD" else "WORD",
            selectionStatus = selected.status,
            selectedIsTap = selected.selectedIsTap,
            selectedStart = selected.start,
            selectedEnd = selected.end,
            sourceSegments = selection.segments(),
            primary = null,
            targetText = null,
            targetStart = 0,
            targetEnd = 0,
            targetSegments = emptyList(),
            attempted = false,
            changedPrimary = false,
            mtText = "",
            bergamotMs = -1,
            simAlignMs = -1,
            anchoredMs = -1,
            selectionMs = selectionMs,
        )
    }

    private fun errorOutcome(
        reason: String,
        contextText: String,
        selectionStarted: Long,
    ): Outcome = Outcome(
        status = "ERROR",
        reason = reason,
        baselineStatus = "ERROR",
        baselinePrimary = null,
        detectedForm = null,
        detectedKind = "WORD",
        selectionStatus = "UNKNOWN",
        selectedIsTap = false,
        selectedStart = 0,
        selectedEnd = 0,
        sourceSegments = emptyList(),
        primary = null,
        targetText = null,
        targetStart = 0,
        targetEnd = 0,
        targetSegments = emptyList(),
        attempted = false,
        changedPrimary = false,
        mtText = "",
        bergamotMs = -1,
        simAlignMs = -1,
        anchoredMs = -1,
        selectionMs = SystemClock.elapsedRealtime() - selectionStarted,
    )

    fun measurements(): Measurements = Measurements(
        coldInitMs = coldInitMs,
        bergamotMs = lastBergamotMs,
        simAlignMs = lastSimAlignMs,
        anchoredMs = lastAnchoredMs,
        bergamotRequests = bergamotRequests.get(),
        onnxSessionRuns = onnxRuns.get(),
        memoryBeforeLoadKb = memoryBeforeLoadKb,
        memoryAfterLoadKb = memoryAfterLoadKb,
        assetsBytes = loaded?.assetsBytes ?: -1,
        inventorySequences = loaded?.inventory?.sequenceCount() ?: -1,
    )

    /**
     * Verified local files, prepared once.
     *
     * <p>Every file is identified by the accepted SHA-256, copied to a temporary
     * name, hashed again and only then atomically renamed into place. A file
     * already present is hashed — its non-zero size alone is never accepted as
     * proof of integrity. A partial or corrupt copy is removed before retrying.
     */
    private fun prepareAssets(): Pair<File, Long> {
        val target = File(appContext.filesDir, ASSET_DIR)
        if (!target.isDirectory && !target.mkdirs()) {
            throw IllegalStateException("cannot create runtime asset directory")
        }
        val files = listOf(
            Asset("model.esen.intgemm.alphas.bin",
                "models/bergamot/model.esen.intgemm.alphas.bin", BERGAMOT_MODEL_SHA),
            Asset("vocab.esen.spm", "models/bergamot/vocab.esen.spm", BERGAMOT_VOCAB_SHA),
            Asset("lex.50.50.esen.s2t.bin",
                "models/bergamot/lex.50.50.esen.s2t.bin", BERGAMOT_SHORTLIST_SHA),
            Asset("compacted-8layer-int8.onnx",
                "models/simalign/compacted-8layer-int8.onnx", SIMALIGN_INT8_SHA),
            Asset("vocab.txt", "models/simalign/vocab.txt", VOCAB_TXT_SHA),
            Asset("u_inventory.txt", "inventory/u_inventory.txt", INVENTORY_SHA),
        )
        var bytes = 0L
        for (asset in files) {
            bytes += install(asset, File(target, asset.name))
        }
        verifyInventoryManifest()
        File(target, "config.yml").writeText(bergamotConfig(target))
        return target to bytes
    }

    private data class Asset(val name: String, val assetPath: String, val sha256: String)

    private fun install(asset: Asset, target: File): Long {
        if (target.isFile) {
            if (sha256(target) == asset.sha256) return target.length()
            if (!target.delete()) throw IllegalStateException("cannot remove corrupt asset ${target.name}")
        }
        val temp = File(target.path + ".part")
        temp.delete()
        try {
            appContext.assets.open(asset.assetPath).use { input ->
                temp.outputStream().use { output ->
                    input.copyTo(output, 1024 * 1024)
                    output.flush()
                    output.fd.sync()
                }
            }
            val actual = sha256(temp)
            if (actual != asset.sha256) {
                throw IllegalStateException(
                    "asset hash mismatch for ${asset.assetPath}: $actual")
            }
            if (!temp.renameTo(target)) {
                throw IllegalStateException("cannot install ${target.name}")
            }
            return target.length()
        } catch (error: Throwable) {
            temp.delete()
            throw error
        }
    }

    private fun verifyInventoryManifest() {
        val manifest = appContext.assets.open("inventory/u_inventory.manifest.json")
            .bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
        if (manifest.optString("sha256") != INVENTORY_SHA) {
            throw IllegalStateException("inventory projection manifest hash mismatch")
        }
        if (manifest.optString("source_sha256") != INVENTORY_SOURCE_SHA) {
            throw IllegalStateException("inventory source manifest hash mismatch")
        }
        if (manifest.optInt("sequences", -1) != INVENTORY_SEQUENCES) {
            throw IllegalStateException("inventory sequence count mismatch")
        }
        if (manifest.optLong("source_bytes", -1) != INVENTORY_SOURCE_BYTES) {
            throw IllegalStateException("inventory source byte count mismatch")
        }
        if (manifest.optInt("max_tokens", -1) != INVENTORY_MAX_TOKENS) {
            throw IllegalStateException("inventory max token count mismatch")
        }
    }

    private fun removePartialFiles() {
        val target = File(appContext.filesDir, ASSET_DIR)
        target.listFiles()?.forEach { file ->
            if (file.name.endsWith(".part")) file.delete()
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        val out = StringBuilder(64)
        for (byte in digest.digest()) out.append(String.format(Locale.ROOT, "%02x", byte.toInt() and 0xff))
        return out.toString()
    }

    private fun bergamotConfig(root: File): String {
        val model = File(root, "model.esen.intgemm.alphas.bin").absolutePath
        val vocab = File(root, "vocab.esen.spm").absolutePath
        val shortlist = File(root, "lex.50.50.esen.s2t.bin").absolutePath
        return """
models:
  - $model
vocabs:
  - $vocab
  - $vocab
shortlist:
  - $shortlist
  - false
beam-size: 1
normalize: 1.0
word-penalty: 0
max-length-break: 128
mini-batch-words: 1024
workspace: 128
max-length-factor: 2.0
skip-cost: true
cpu-threads: 1
quiet: true
quiet-translation: true
gemm-precision: int8shiftAlphaAll
alignment: soft
""".trimIndent() + "\n"
    }

    private fun residentMemoryKb(): Long {
        return try {
            val statm = File("/proc/self/statm")
            if (!statm.isFile) return -1
            val pages = statm.readText().trim().split(" ").getOrNull(1)?.toLongOrNull()
            pages?.let { it * 4 } ?: -1
        } catch (_: Throwable) {
            -1
        }
    }

    override fun close() {
        // Called only by the holder after the running native call finished.
        closed = true
        loaded?.simAlign?.close()
        loaded = null
        runCatching { NativeBergamot.nativeClose() }
    }

    companion object {
        private const val TAG = "AnchoredEngine"
        const val GENERATION = "simalign-int8/41c0e6ff|bergamot/9271618e|inventory/3f5f94e3"
        private const val THREADS = 4
        private const val ASSET_DIR = "lc-anchored-assets"

        const val BERGAMOT_MODEL_SHA = "4aed7734152ae0045d1a69ae49c86cfda18f53c61f90e95e1d1de1c7c7c3b033"
        const val BERGAMOT_VOCAB_SHA = "5ae254fa9b15aa182e70fd2a6186b1333c63a29a48043a9224c6aa4fcac058ad"
        const val BERGAMOT_SHORTLIST_SHA = "e2610211d3b9577d012638fe7e7e74ed7b4b708ce96b9e792e67c282a6492daa"
        const val SIMALIGN_INT8_SHA = "41c0e6ffd8386b746c900a971f04b172b64b922e503e6bfaf19d0a35ebc2594c"
        const val VOCAB_TXT_SHA = "fe0fda7c425b48c516fc8f160d594c8022a0808447475c1a7c6d6479763f310c"
        const val INVENTORY_SHA = "3f5f94e3faca733fa25f7d586c461cdec842fca2f434d68192ce1532c0c4a18e"
        const val INVENTORY_SOURCE_SHA = "89f8da5a74a997662dc0c6ac55519bc68329afe6b094b269321c9e54ea05e8ae"
        const val INVENTORY_SOURCE_BYTES = 91212903L
        const val INVENTORY_SEQUENCES = 92365
        const val INVENTORY_MAX_TOKENS = 16

        private var instance: AnchoredEngine? = null

        /** Process-wide singleton, created on the first explicit request. */
        @Synchronized
        fun obtain(context: Context): AnchoredEngine =
            instance ?: AnchoredEngine(context.applicationContext).also { instance = it }

        @Synchronized
        fun resident(): AnchoredEngine? = instance
    }
}
