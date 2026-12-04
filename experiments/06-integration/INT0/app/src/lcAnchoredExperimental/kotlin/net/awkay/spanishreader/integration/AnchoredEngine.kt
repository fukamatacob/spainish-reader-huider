package net.awkay.spanishreader.integration.lcengine

import android.content.Context
import android.os.SystemClock
import java.io.Closeable
import java.io.File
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
 * The engine owns no Reader state and no cache.
 */
class AnchoredEngine private constructor(
    private val appContext: Context,
) : Closeable {

    /** One contextual result for one request. */
    data class Outcome(
        val status: String,
        val reason: String?,
        val baselineStatus: String,
        val baselinePrimary: String?,
        val detectedForm: String?,
        val sourceSegments: List<IntArray>,
        val primary: String?,
        val targetText: String?,
        val targetStart: Int,
        val targetEnd: Int,
        val targetSegments: List<IntArray>,
        val attempted: Boolean,
        val changedPrimary: Boolean,
        val mtText: String,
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
    )

    private data class Loaded(val simAlign: SimAlign, val generation: String)

    private val loadLock = Mutex()
    private var loaded: Loaded? = null
    private var loadError: String? = null
    private var coldInitMs = -1L
    private var memoryBeforeLoadKb = -1L
    private var memoryAfterLoadKb = -1L
    private val execution = Mutex()
    private val bergamotRequests = AtomicInteger()
    private val onnxRuns = AtomicInteger()

    val generation: String?
        get() = loaded?.generation

    val unavailableReason: String?
        get() = loadError

    /** Load once, lazily, off the main thread; then reuse the resident runtime. */
    suspend fun ensureLoaded(): String? = loadLock.withLock {
        loaded?.let { return null }
        loadError?.let { return it }
        val started = SystemClock.elapsedRealtime()
        memoryBeforeLoadKb = residentMemoryKb()
        try {
            val prepared = prepareAssets()
            NativeBergamot.nativeInit(File(prepared, "config.yml").absolutePath)
            val model = SimAlign(
                File(prepared, "compacted-8layer-int8.onnx"),
                File(prepared, "vocab.txt"),
                THREADS,
            )
            loaded = Loaded(model, GENERATION)
            coldInitMs = SystemClock.elapsedRealtime() - started
            memoryAfterLoadKb = residentMemoryKb()
            null
        } catch (error: Throwable) {
            loadError = error.message ?: error.javaClass.simpleName
            loadError
        }
    }

    sealed interface Analyzed {
        data object Dropped : Analyzed
        data class Unavailable(val message: String) : Analyzed
        data class Ready(val outcome: Outcome, val bergamotMs: Long, val simAlignMs: Long,
                         val anchoredMs: Long) : Analyzed
    }

    /**
     * Translate the context and run one aligned lookup.
     *
     * @param isStillWanted consulted before the serialized section and again
     *   immediately before the native call, so a superseded request never starts
     *   an inference.
     */
    suspend fun analyze(
        isStillWanted: () -> Boolean,
        contextText: String,
        selected: IntArray,
        sourceTokens: List<Tokenizer.Token>,
    ): Analyzed {
        if (!isStillWanted()) return Analyzed.Dropped
        return execution.withLock {
            if (!isStillWanted()) return Analyzed.Dropped
            val model = loaded?.simAlign ?: return Analyzed.Unavailable(
                loadError ?: "experimental runtime unavailable")

            val bergamotStarted = SystemClock.elapsedRealtime()
            bergamotRequests.incrementAndGet()
            val translated = try {
                JSONObject(NativeBergamot.nativeTranslate(contextText))
            } catch (error: Throwable) {
                return Analyzed.Unavailable(error.message ?: "translation failed")
            }
            if (translated.has("error")) {
                return Analyzed.Unavailable(translated.optString("error"))
            }
            val mt = translated.getString("translation")
            val bergamotMs = SystemClock.elapsedRealtime() - bergamotStarted
            // The MT is the tokenizer input for the alignment side, exactly as in
            // the accepted pipeline: it is not re-tokenized anywhere else.
            val targetTokens = Tokenizer.tokenize(mt)

            val sourceWords = sourceTokens.map { it.surface }
            val targetWords = targetTokens.map { it.surface }
            val sourceSelected = selected.filter { it in sourceWords.indices }.toIntArray()

            val alignStarted = SystemClock.elapsedRealtime()
            val aligned = try {
                model.align(sourceWords, targetWords)
            } catch (error: Throwable) {
                return Analyzed.Unavailable(error.message ?: "alignment failed")
            }
            onnxRuns.incrementAndGet()
            val simAlignMs = SystemClock.elapsedRealtime() - alignStarted

            val anchoredStarted = SystemClock.elapsedRealtime()
            val baseline = SimAlign.extractTargetSpan(mt, targetTokens, aligned.pairs,
                sourceWords.size, sourceSelected)
            val anchorTokens = sourceTokens.map {
                AnchoredTargetSpan.Token(it.index, it.surface, it.start, it.end, it.lexical)
            }
            val targetAnchors = targetTokens.map {
                AnchoredTargetSpan.Token(it.index, it.surface, it.start, it.end, it.lexical)
            }
            val routed = AnchoredCandidateRouting.compute(
                mt, anchorTokens, targetAnchors,
                AnchoredCandidateRouting.Inputs(sourceSelected, sourceWords.size, aligned.pairs,
                    baseline, aligned.similarity, aligned.sourceBpeToWord, aligned.targetBpeToWord),
                AnchoredCandidateRouting.RecordedCandidate(baseline.status, baseline.reason, null,
                    baseline.surface, baseline.start, baseline.end, aligned.pairs),
            )
            val anchoredMs = SystemClock.elapsedRealtime() - anchoredStarted

            val baselineSpan = if (baseline.ok()) baseline else null
            val outcome = Outcome(
                status = routed.status,
                reason = routed.reason,
                baselineStatus = baseline.status,
                baselinePrimary = baselineSpan?.surface,
                detectedForm = anchorTokens.takeIf { it.isNotEmpty() }?.let { tokens ->
                    tokens.filter { it.index in selected.toSet() }.joinToString(" ") { it.surface }
                        .trim().ifEmpty { null }
                },
                sourceSegments = selected.map { index ->
                    sourceTokens.getOrNull(index)?.let { intArrayOf(it.start, it.end) }
                }.filterNotNull(),
                primary = routed.surface,
                targetText = mt,
                targetStart = routed.start,
                targetEnd = routed.end,
                targetSegments = if (routed.surface == null) emptyList()
                else listOf(intArrayOf(routed.start, routed.end)),
                attempted = routed.attempted,
                changedPrimary = routed.changedPrimary,
                mtText = mt,
            )
            Analyzed.Ready(outcome, bergamotMs, simAlignMs, anchoredMs)
        }
    }

    fun measurements(): Measurements = Measurements(
        coldInitMs = coldInitMs,
        bergamotMs = -1,
        simAlignMs = -1,
        anchoredMs = -1,
        bergamotRequests = bergamotRequests.get(),
        onnxSessionRuns = onnxRuns.get(),
        memoryBeforeLoadKb = memoryBeforeLoadKb,
        memoryAfterLoadKb = memoryAfterLoadKb,
    )

    /** Verified local files, prepared once. */
    private fun prepareAssets(): File {
        val target = File(appContext.filesDir, ASSET_DIR)
        if (!target.isDirectory && !target.mkdirs()) {
            throw IllegalStateException("cannot create runtime asset directory")
        }
        val files = mapOf(
            "model.esen.intgemm.alphas.bin" to "models/bergamot/model.esen.intgemm.alphas.bin",
            "vocab.esen.spm" to "models/bergamot/vocab.esen.spm",
            "lex.50.50.esen.s2t.bin" to "models/bergamot/lex.50.50.esen.s2t.bin",
            "compacted-8layer-int8.onnx" to "models/simalign/compacted-8layer-int8.onnx",
            "vocab.txt" to "models/simalign/vocab.txt",
        )
        for ((name, assetPath) in files) {
            val out = File(target, name)
            if (!out.isFile || out.length() == 0L) {
                appContext.assets.open(assetPath).use { input ->
                    out.outputStream().use { output -> input.copyTo(output) }
                }
            }
        }
        File(target, "config.yml").writeText(bergamotConfig(target))
        return target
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
        loaded?.simAlign?.close()
        loaded = null
        runCatching { NativeBergamot.nativeClose() }
    }

    companion object {
        const val GENERATION = "simalign-int8/41c0e6ff|bergamot/9271618e"
        private const val THREADS = 4
        private const val ASSET_DIR = "lc-anchored-assets"

        private var instance: AnchoredEngine? = null

        /** Process-wide singleton, created on the first explicit request. */
        @Synchronized
        fun obtain(context: Context): AnchoredEngine =
            instance ?: AnchoredEngine(context.applicationContext).also { instance = it }

        @Synchronized
        fun resident(): AnchoredEngine? = instance
    }
}
