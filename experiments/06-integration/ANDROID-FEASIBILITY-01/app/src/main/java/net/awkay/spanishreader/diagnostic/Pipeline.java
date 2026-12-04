package net.awkay.spanishreader.diagnostic;

import android.content.Context;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One diagnostic configuration at a time. Models are resident between
 * requests; there is no translation or alignment result cache.
 */
final class Pipeline implements AutoCloseable {
    interface Progress {
        void onProgress(String message);
    }

    static final class LoadInfo {
        final Config config;
        final long totalInitMs;
        final long assetMs;
        final long nativeInitMs;
        final long onnxInitMs;
        final long inventoryMs;
        final double nativeModelLoadMs;
        final long nativePeakRssKbAtLoad;
        final long onnxFileBytes;
        final String onnxSha256;

        LoadInfo(Config config, long totalInitMs, long assetMs, long nativeInitMs, long onnxInitMs,
                 long inventoryMs, double nativeModelLoadMs, long nativePeakRssKbAtLoad,
                 long onnxFileBytes, String onnxSha256) {
            this.config = config;
            this.totalInitMs = totalInitMs;
            this.assetMs = assetMs;
            this.nativeInitMs = nativeInitMs;
            this.onnxInitMs = onnxInitMs;
            this.inventoryMs = inventoryMs;
            this.nativeModelLoadMs = nativeModelLoadMs;
            this.nativePeakRssKbAtLoad = nativePeakRssKbAtLoad;
            this.onnxFileBytes = onnxFileBytes;
            this.onnxSha256 = onnxSha256;
        }

        String toJson() {
            return "{"
                    + "\"configuration\":" + Json.quote(config.label)
                    + ",\"total_init_ms\":" + totalInitMs
                    + ",\"asset_ensure_ms\":" + assetMs
                    + ",\"native_init_ms\":" + nativeInitMs
                    + ",\"onnx_init_ms\":" + onnxInitMs
                    + ",\"inventory_load_ms\":" + inventoryMs
                    + ",\"native_model_load_ms\":" + Metrics.fmt(nativeModelLoadMs)
                    + ",\"native_peak_rss_kb_at_load\":" + nativePeakRssKbAtLoad
                    + ",\"onnx_file_bytes\":" + onnxFileBytes
                    + ",\"onnx_sha256\":" + Json.quote(onnxSha256)
                    + "}";
        }
    }

    static final class Span {
        final String surface;
        final int start;
        final int end;

        Span(String surface, int start, int end) {
            this.surface = surface;
            this.start = start;
            this.end = end;
        }

        String json() {
            return "{\"surface\":" + Json.quote(surface) + ",\"start\":" + start + ",\"end\":" + end + "}";
        }

        String textJson() {
            return "{\"surface\":" + Json.quote(surface) + ",\"start_utf16\":" + start
                    + ",\"end_utf16\":" + end + "}";
        }
    }

    static final class Candidate {
        String status = "ERROR";
        Span span;
        String primary;
        String reason;
        String error;
        int[][] pairs;

        void markError(String message) {
            status = "ERROR";
            span = null;
            primary = null;
            reason = null;
            pairs = null;
            error = message;
        }

        String json() {
            return "{"
                    + "\"status\":" + Json.quote(status)
                    + ",\"target_en_span\":" + (span == null ? "null" : span.json())
                    + ",\"primary_translation\":" + Json.quote(primary)
                    + ",\"abstention_reason\":" + Json.quote(reason)
                    + ",\"error\":" + (error == null ? "null" : "{\"message\":" + Json.quote(error) + "}")
                    + (pairs == null ? "" : ",\"pairs\":" + pairsJson(pairs))
                    + "}";
        }
    }

    static final class CaseResult {
        String caseId;
        String phase;
        String sentence;
        Span tap;
        UInventory.Selection selection;
        String mt;
        String mtSha;
        Candidate a = new Candidate();
        Candidate b;
        /**
         * The anchored candidate, present only in the experimental anchored mode.
         * It is a third, independent result: a failure here never overwrites or
         * hides the SimAlign baseline result in {@link #b}.
         */
        Candidate anchored;
        boolean usesAlign;
        boolean bImpacted;
        String status;
        String error;
        long selectionMs;
        long bergamotMs;
        long simalignPrepMs;
        long simalignMs;
        long extractionMs;
        long totalMs;
        String[] sourceBpe = new String[0];
        String[] targetBpe = new String[0];
        /** Intermediates of the single SimAlign pass, when it produced one. */
        AlignInputs alignInputs;
        /** Anchored evidence, present only in the experimental mode. */
        /** R01: explicit fact, never inferred from the presence of pairs. */
        boolean anchoredAttempted;
        int[][] anchoredPairs;
        int[][] anchoredProposed;
        int[] anchoredEligible;
        int[] anchoredAdmitted;
        int[] anchoredComponent;
        List<AnchoredTargetSpan.Rejected> anchoredRejected;

        String measurementJson(String configLabel, String sessionId, String processSessionId, int pid) {
            return "{"
                    + "\"phase\":" + Json.quote(phase)
                    + ",\"configuration\":" + Json.quote(configLabel)
                    + ",\"session_id\":" + Json.quote(sessionId)
                    + ",\"process_session_id\":" + Json.quote(processSessionId)
                    + ",\"pid\":" + pid
                    + ",\"case_id\":" + Json.quote(caseId)
                    + ",\"status\":" + Json.quote(status)
                    + ",\"selected_span\":" + (selection == null ? "null" : selectionJson(selection))
                    + ",\"mt_sha256\":" + Json.quote(mtSha)
                    + ",\"timing\":{"
                    + "\"selection_ms\":" + selectionMs
                    + ",\"bergamot_ms\":" + bergamotMs
                    + ",\"simalign_prep_ms\":" + simalignPrepMs
                    + ",\"simalign_ms\":" + simalignMs
                    + ",\"extraction_ms\":" + extractionMs
                    + ",\"total_ms\":" + totalMs
                    + "}"
                    + ",\"error\":" + (error == null ? "null" : Json.quote(error))
                    + "}";
        }

        String resultJson(String configLabel, String sessionId) {
            return "{"
                    + "\"phase\":" + Json.quote(phase)
                    + ",\"configuration\":" + Json.quote(configLabel)
                    + ",\"session_id\":" + Json.quote(sessionId)
                    + ",\"case_id\":" + Json.quote(caseId)
                    + ",\"sentence\":" + Json.quote(sentence)
                    + ",\"sentence_sha256\":" + Json.quote(Json.sha256(sentence))
                    + ",\"tap\":" + (tap == null ? "null" : tap.json())
                    + ",\"source_selection\":" + (selection == null ? "null" : selectionJson(selection))
                    + ",\"machine_translation\":" + Json.quote(mt)
                    + ",\"mt_sha256\":" + Json.quote(mtSha)
                    + ",\"candidates\":{\"A\":" + a.json() + (b == null ? "" : ",\"B\":" + b.json())
                    + (anchored == null ? "" : ",\"anchored\":" + anchored.json()) + "}"
                    + (anchored == null ? "" : ",\"anchored_evidence\":" + anchoredEvidenceJson())
                    + ",\"source_bpe\":" + stringArray(sourceBpe)
                    + ",\"target_bpe\":" + stringArray(targetBpe)
                    + ",\"status\":" + Json.quote(status)
                    + ",\"error\":" + (error == null ? "null" : Json.quote(error))
                    + "}";
        }

        /** Text-free anchored evidence: indices and reasons only, never text. */
        String anchoredEvidenceJson() {
            if (anchored == null) return "null";
            String proposed = anchoredProposed == null ? "[]"
                    : pairsJson(anchoredProposed);
            String eligible = anchoredEligible == null ? "[]"
                    : pairsJson(flatToPairs(anchoredEligible));
            String admitted = anchoredAdmitted == null ? "[]"
                    : pairsJson(flatToPairs(anchoredAdmitted));
            String component = anchoredComponent == null ? "[]"
                    : intArrayJson(anchoredComponent);
            String pairs = anchoredPairs == null ? "null" : pairsJson(anchoredPairs);
            StringBuilder rejected = new StringBuilder("[]");
            if (anchoredRejected != null) {
                rejected = new StringBuilder("[");
                for (int i = 0; i < anchoredRejected.size(); i++) {
                    if (i > 0) rejected.append(',');
                    rejected.append("{\"edge\":[")
                            .append(anchoredRejected.get(i).edge[0]).append(',')
                            .append(anchoredRejected.get(i).edge[1])
                            .append("],\"reason\":")
                            .append(Json.quote(anchoredRejected.get(i).reason)).append('}');
                }
                rejected.append(']');
            }
            return "{"
                    + "\"attempted\":" + anchoredAttempted
                    + ",\"proposed_edges\":" + proposed
                    + ",\"eligible_edges\":" + eligible
                    + ",\"admitted_edges\":" + admitted
                    + ",\"component\":" + component
                    + ",\"candidate_pairs\":" + pairs
                    + ",\"rejected\":" + rejected
                    + "}";
        }
    }

    private final Context context;
    private final ModelAssets assets;
    private final UInventory inventory = new UInventory();
    private Config loadedConfig;
    private SimAlign simAlign;
    private LoadInfo loadInfo;
    private boolean inventoryLoaded;
    private boolean nativeLoaded;

    Pipeline(Context context, ModelAssets assets) {
        this.context = context.getApplicationContext();
        this.assets = assets;
    }

    synchronized LoadInfo ensureLoaded(Config config, Progress progress) throws Exception {
        if (loadedConfig == config && loadInfo != null) return loadInfo;
        closeInternal();
        long totalStart = SystemClock.elapsedRealtimeNanos();

        if (progress != null) progress.onProgress("Verifying and copying model assets");
        long assetStart = SystemClock.elapsedRealtimeNanos();
        assets.ensureBergamot((message, bytes, total) -> {
            if (progress != null) progress.onProgress(message + (total > 0
                    ? " " + (bytes * 100 / total) + "%" : ""));
        });
        long assetMs = elapsedMs(assetStart);

        long inventoryStart = SystemClock.elapsedRealtimeNanos();
        if (!inventoryLoaded) {
            assets.ensureInventory(null);
            try (FileInputStream in = new FileInputStream(assets.inventoryFile())) {
                inventory.load(in);
            }
            inventoryLoaded = true;
        }
        long inventoryMs = elapsedMs(inventoryStart);

        if (progress != null) progress.onProgress("Initializing Bergamot native model");
        long nativeStart = SystemClock.elapsedRealtimeNanos();
        String initJson = NativeBergamot.nativeInit(assets.configFile().getAbsolutePath());
        long nativeMs = elapsedMs(nativeStart);
        JSONObject nativeInfo = new JSONObject(initJson);
        if (nativeInfo.has("error")) {
            throw new IllegalStateException("Bergamot init failed: " + nativeInfo.optString("error"));
        }
        nativeLoaded = true;

        long onnxMs = 0;
        long onnxBytes = -1;
        String onnxSha = null;
        if (config.usesSimAlign) {
            if (progress != null) progress.onProgress("Verifying and copying " + config.label + " ONNX model");
            long onnxStart = SystemClock.elapsedRealtimeNanos();
            assets.ensureSimAlign(config, (message, bytes, total) -> {
                if (progress != null) progress.onProgress(message + (total > 0
                        ? " " + (bytes * 100 / total) + "%" : ""));
            });
            File onnx = assets.simalignOnnx(config);
            onnxBytes = onnx.length();
            onnxSha = Json.sha256(onnx);
            if (!config.onnxSha256.equals(onnxSha)) {
                throw new IllegalStateException("ONNX hash mismatch: " + onnxSha);
            }
            simAlign = new SimAlign(onnx, assets.simalignVocab(), 8);
            onnxMs = elapsedMs(onnxStart);
        }

        loadedConfig = config;
        loadInfo = new LoadInfo(config, elapsedMs(totalStart), assetMs, nativeMs, onnxMs, inventoryMs,
                nativeInfo.optDouble("model_load_ms", -1),
                nativeInfo.optLong("peak_rss_kb_at_load", -1),
                onnxBytes, onnxSha);
        return loadInfo;
    }

    synchronized LoadInfo loadInfo() {
        return loadInfo;
    }

    synchronized Config loadedConfig() {
        return loadedConfig;
    }

    synchronized CaseResult process(String phase, String caseId, String sentence, int tapStart, int tapEnd) {
        CaseResult result = new CaseResult();
        result.phase = phase;
        result.caseId = caseId;
        result.sentence = sentence;
        result.a = new Candidate();
        boolean alignEnabled = loadedConfig != null && loadedConfig.usesSimAlign;
        boolean anchoredEnabled = loadedConfig != null && loadedConfig.usesAnchored;
        result.b = alignEnabled ? new Candidate() : null;
        result.anchored = anchoredEnabled ? new Candidate() : null;
        result.usesAlign = alignEnabled;
        long totalStart = SystemClock.elapsedRealtimeNanos();
        try {
            validateInput(sentence, tapStart, tapEnd);
            result.tap = new Span(sentence.substring(tapStart, tapEnd), tapStart, tapEnd);

            List<Tokenizer.Token> sourceTokens = Tokenizer.tokenize(sentence);
            long selectionStart = SystemClock.elapsedRealtimeNanos();
            result.selection = inventory.select(sentence, sourceTokens, tapStart, tapEnd);
            result.selectionMs = elapsedMs(selectionStart);

            long bergamotStart = SystemClock.elapsedRealtimeNanos();
            JSONObject nativeResult = new JSONObject(NativeBergamot.nativeTranslate(sentence));
            result.bergamotMs = elapsedMs(bergamotStart);
            if (nativeResult.has("error")) {
                throw new IllegalStateException("Bergamot translation failed: " + nativeResult.optString("error"));
            }
            String nativeSourceText = nativeResult.getString("source_text");
            if (!sentence.equals(nativeSourceText)) {
                throw new IllegalStateException("native source_text does not match the Java input");
            }
            result.mt = nativeResult.getString("translation");
            result.mtSha = Json.sha256(result.mt);
            List<NativeToken> nativeSource = parseNativeTokens(nativeResult.getJSONArray("source_tokens"),
                    nativeSourceText);
            List<NativeToken> nativeTarget = parseNativeTokens(nativeResult.getJSONArray("target_tokens"),
                    result.mt);
            JSONArray alignments = nativeResult.getJSONArray("alignments");

            try {
                result.a = extractNative(result.selection, nativeSource, nativeTarget, alignments, result.mt);
            } catch (Throwable nativeError) {
                result.a = new Candidate();
                result.a.markError(message(nativeError));
                android.util.Log.e("DiagnosticPipeline", "native extraction failed", nativeError);
            }

            // The target is tokenized exactly once and the same list is handed to
            // both candidates. Nothing downstream re-tokenizes or re-runs a model.
            // The target is tokenized at most once and the same list reaches both
            // candidates. R07: a tokenization failure is isolated to the SimAlign
            // slot — it is recorded there and cannot destroy a successful Native A
            // candidate, nor run the anchored step on a half-built state.
            List<Tokenizer.Token> targetTokens = null;
            Throwable tokenizationError = null;
            if (alignEnabled || anchoredEnabled) {
                try {
                    targetTokens = targetTokens(result.mt);
                } catch (Throwable error) {
                    tokenizationError = error;
                    android.util.Log.e("DiagnosticPipeline", "target tokenization failed", error);
                }
            }
            if (alignEnabled) {
                if (tokenizationError != null) {
                    result.bImpacted = true;
                    result.b.markError(message(tokenizationError));
                } else {
                    try {
                        runSimAlign(result, sourceTokens, targetTokens);
                    } catch (Throwable alignError) {
                        result.bImpacted = true;
                        result.b.markError(message(alignError));
                        android.util.Log.e("DiagnosticPipeline", "SimAlign failed", alignError);
                    }
                }
            }
            if (anchoredEnabled) {
                // A separate try block: an anchored failure is recorded in its own
                // candidate and must never hide a valid SimAlign baseline.
                try {
                    if (tokenizationError != null) {
                        result.anchored.markError(message(tokenizationError));
                    } else {
                        runAnchored(result, sourceTokens, targetTokens);
                    }
                } catch (Throwable anchoredError) {
                    result.anchored.markError(message(anchoredError));
                    android.util.Log.e("DiagnosticPipeline", "Anchored failed", anchoredError);
                }
            }
            // The similarity matrix has served its purpose; do not let it, or the
            // BPE strings, outlive the case.
            if (result.alignInputs != null) result.alignInputs.release();
            result.status = topStatus(result.a, result.b);
        } catch (Throwable error) {
            android.util.Log.e("DiagnosticPipeline", "process failed", error);
            result.error = message(error);
            result.a.markError(result.error);
            if (result.b != null) result.b.markError(result.error);
            if (result.anchored != null) result.anchored.markError(result.error);
            result.status = "ERROR";
        }
        result.totalMs = elapsedMs(totalStart);
        return result;
    }

    private void runSimAlign(CaseResult result, List<Tokenizer.Token> sourceTokens,
                             List<Tokenizer.Token> targetTokens) throws Exception {
        List<String> sourceWords = new ArrayList<>();
        for (Tokenizer.Token token : sourceTokens) sourceWords.add(token.surface);
        List<String> targetWords = new ArrayList<>();
        for (Tokenizer.Token token : targetTokens) targetWords.add(token.surface);
        long prepStart = SystemClock.elapsedRealtimeNanos();
        int[] sourceIndices = SimAlign.overlappingSourceIndices(sourceTokens,
                result.selection.start, result.selection.end);
        boolean anyLexical = false;
        for (int index : sourceIndices) anyLexical |= sourceTokens.get(index).lexical;
        result.simalignPrepMs = elapsedMs(prepStart);
        if (sourceIndices.length == 0) {
            result.b.status = "ABSTAIN";
            result.b.reason = "NO_SOURCE_TOKEN_OVERLAP";
            return;
        }
        if (!anyLexical) {
            result.b.status = "ABSTAIN";
            result.b.reason = "NO_LEXICAL_SOURCE_TOKEN";
            return;
        }
        long alignStart = SystemClock.elapsedRealtimeNanos();
        SimAlign.Result aligned = simAlign.align(sourceWords, targetWords);
        result.simalignMs = elapsedMs(alignStart);
        result.sourceBpe = aligned.sourceBpe.toArray(new String[0]);
        result.targetBpe = aligned.targetBpe.toArray(new String[0]);
        long extractionStart = SystemClock.elapsedRealtimeNanos();
        SimAlign.Extraction extraction = SimAlign.extractTargetSpan(result.mt, targetTokens,
                aligned.pairs, sourceWords.size(), sourceIndices);
        result.extractionMs = elapsedMs(extractionStart);
        result.b.pairs = aligned.pairs;
        if ("OK".equals(extraction.status)) {
            result.b.status = "OK";
            result.b.span = new Span(extraction.surface, extraction.start, extraction.end);
            result.b.primary = extraction.surface;
        } else {
            result.b.status = "ABSTAIN";
            result.b.reason = extraction.reason;
        }
        // Hand the already-computed intermediates to the anchored step. Only the
        // small, decision-bearing values are kept; the similarity matrix and the
        // BPE token strings are not retained on the result and die with this call.
        result.alignInputs = new AlignInputs(sourceIndices, aligned, extraction,
                sourceWords.size(), aligned.pairs);
    }

    /**
     * Intermediates of one SimAlign pass, reused by the anchored step.
     *
     * <p>Holds the similarity and the maps only for the duration of this case's
     * processing; {@link #release()} clears the reference once the anchored
     * candidate has consumed it, so no heavy evidence outlives the case.
     */
    private static final class AlignInputs {
        final int[] sourceIndices;
        final int[][] baselinePairs;
        final SimAlign.Extraction baseline;
        final int sourceWordCount;
        double[][] similarity;
        int[] sourceBpeToWord;
        int[] targetBpeToWord;

        AlignInputs(int[] sourceIndices, SimAlign.Result aligned,
                    SimAlign.Extraction baseline, int sourceWordCount, int[][] baselinePairs) {
            this.sourceIndices = sourceIndices;
            this.baseline = baseline;
            this.sourceWordCount = sourceWordCount;
            this.baselinePairs = baselinePairs;
            this.similarity = aligned.similarity;
            this.sourceBpeToWord = aligned.sourceBpeToWord;
            this.targetBpeToWord = aligned.targetBpeToWord;
        }

        /** Drop the heavy intermediates; safe to call more than once. */
        void release() {
            similarity = null;
            sourceBpeToWord = null;
            targetBpeToWord = null;
        }

        boolean released() {
            return similarity == null;
        }
    }

    /**
     * Run the anchored candidate over the intermediates of the SimAlign pass.
     *
     * <p>R02: no second ONNX call, no second tokenization; the similarity and
     * both BPE-to-word maps come from the single pass and are released at the end.
     *
     * <p>The routing itself lives in {@link AnchoredCandidateRouting}, which is
     * pure JVM and therefore covered by the JVM regression tests. This method only
     * adapts the Android types to it and copies the outcome back.
     */
    private void runAnchored(CaseResult result, List<Tokenizer.Token> sourceTokens,
                             List<Tokenizer.Token> targetTokens) {
        if (result.anchored == null) return;
        AlignInputs inputs = result.alignInputs;
        AnchoredCandidateRouting.Inputs routingInputs = null;
        if (inputs != null) {
            routingInputs = new AnchoredCandidateRouting.Inputs(inputs.sourceIndices,
                    inputs.sourceWordCount, inputs.baselinePairs, inputs.baseline,
                    inputs.similarity, inputs.sourceBpeToWord, inputs.targetBpeToWord);
        }
        Candidate baseline = result.b;
        AnchoredCandidateRouting.RecordedCandidate recorded = baseline == null ? null
                : new AnchoredCandidateRouting.RecordedCandidate(baseline.status,
                        baseline.reason, baseline.error,
                        baseline.span == null ? null : baseline.span.surface,
                        baseline.span == null ? 0 : baseline.span.start,
                        baseline.span == null ? 0 : baseline.span.end,
                        baseline.pairs);

        AnchoredCandidateRouting.Outcome outcome = AnchoredCandidateRouting.compute(
                result.mt, anchoredTokens(sourceTokens), anchoredTokens(targetTokens),
                routingInputs, recorded);

        result.anchoredAttempted = outcome.attempted;
        result.anchoredPairs = outcome.pairs;
        result.anchoredProposed = outcome.proposed;
        result.anchoredEligible = outcome.eligible;
        result.anchoredAdmitted = outcome.admitted;
        result.anchoredComponent = outcome.component;
        result.anchoredRejected = outcome.rejected;
        result.anchored.status = outcome.status;
        result.anchored.reason = outcome.reason;
        result.anchored.error = outcome.error;
        result.anchored.pairs = outcome.pairs;
        if ("OK".equals(outcome.status)) {
            result.anchored.span = new Span(outcome.surface, outcome.start, outcome.end);
            result.anchored.primary = outcome.surface;
        }
    }

    private static List<AnchoredTargetSpan.Token> anchoredTokens(List<Tokenizer.Token> tokens) {
        List<AnchoredTargetSpan.Token> out = new ArrayList<>(tokens.size());
        for (Tokenizer.Token token : tokens) {
            out.add(new AnchoredTargetSpan.Token(token.index, token.surface,
                    token.start, token.end, token.lexical));
        }
        return out;
    }

    private static int[][] flatten(int[][] pairs) {
        return pairs;
    }

    private static List<Tokenizer.Token> targetTokens(String text) {
        return Tokenizer.tokenize(text);
    }

    private static String topStatus(Candidate a, Candidate b) {
        // Keep candidate outcomes independent: an otherwise valid Native result
        // must not be turned into a top-level ABSTAIN/ERROR by SimAlign.
        if ((a != null && "OK".equals(a.status)) || (b != null && "OK".equals(b.status))) {
            return "OK";
        }
        if ((a != null && "ABSTAIN".equals(a.status)) || (b != null && "ABSTAIN".equals(b.status))) {
            return "ABSTAIN";
        }
        return "ERROR";
    }

    private static String message(Throwable error) {
        return error.getClass().getSimpleName() + ": " + String.valueOf(error.getMessage());
    }

    private static void validateInput(String sentence, int tapStart, int tapEnd) {
        if (sentence == null) throw new IllegalArgumentException("input text is null");
        if (sentence.trim().isEmpty()) throw new IllegalArgumentException("input text is empty");
        if (tapStart < 0 || tapEnd <= tapStart || tapEnd > sentence.length()) {
            throw new IllegalArgumentException("tap range is outside the UTF-16 text: "
                    + tapStart + ".." + tapEnd + " of " + sentence.length());
        }
        if (splitsSurrogate(sentence, tapStart) || splitsSurrogate(sentence, tapEnd)) {
            throw new IllegalArgumentException("tap range splits a UTF-16 surrogate pair");
        }
    }

    private static boolean splitsSurrogate(String text, int offset) {
        if (offset <= 0 || offset >= text.length()) return false;
        return Character.isLowSurrogate(text.charAt(offset))
                && Character.isHighSurrogate(text.charAt(offset - 1));
    }

    private Candidate extractNative(UInventory.Selection selection, List<NativeToken> source,
                                    List<NativeToken> target, JSONArray alignments, String targetText) {
        Candidate candidate = new Candidate();
        String sentence = null;
        int byteStart = 0;
        int byteEnd = 0;
        // Native tokens carry UTF-8 byte offsets. Compute the selected span in
        // the same coordinate system from the UTF-16 span.
        int selectedByteStart = -1;
        int selectedByteEnd = -1;
        if (source.isEmpty()) {
            candidate.status = "ABSTAIN";
            candidate.reason = "NO_SOURCE_TOKEN_OVERLAP";
            return candidate;
        }
        sentence = source.get(0).sentenceText;
        selectedByteStart = source.get(0).utf16ToByte(selection.start);
        selectedByteEnd = source.get(0).utf16ToByte(selection.end);

        List<NativeToken> selected = new ArrayList<>();
        for (NativeToken token : source) {
            if (token.begin < selectedByteEnd && token.end > selectedByteStart) selected.add(token);
        }
        if (selected.isEmpty()) {
            candidate.status = "ABSTAIN";
            candidate.reason = "NO_SOURCE_TOKEN_OVERLAP";
            return candidate;
        }
        Set<Integer> sentenceIndexes = new HashSet<>();
        for (NativeToken token : selected) sentenceIndexes.add(token.sentence);
        if (sentenceIndexes.size() != 1) {
            candidate.status = "ABSTAIN";
            candidate.reason = "MULTI_SENTENCE_SPAN";
            return candidate;
        }
        int sentenceIndex = sentenceIndexes.iterator().next();
        Set<Integer> selectedWords = new HashSet<>();
        for (NativeToken token : selected) if (token.sentence == sentenceIndex) selectedWords.add(token.word);
        List<NativeToken> targetSentence = new ArrayList<>();
        for (NativeToken token : target) if (token.sentence == sentenceIndex) targetSentence.add(token);
        if (alignments.length() <= sentenceIndex) {
            candidate.status = "ERROR";
            candidate.error = "ALIGNMENT_SHAPE_MISMATCH";
            return candidate;
        }
        JSONArray matrix = alignments.optJSONArray(sentenceIndex);
        if (matrix == null || matrix.length() != targetSentence.size()) {
            candidate.status = "ERROR";
            candidate.error = "ALIGNMENT_SHAPE_MISMATCH";
            return candidate;
        }
        int sourceCount = 0;
        for (NativeToken token : source) if (token.sentence == sentenceIndex) sourceCount++;
        for (int i = 0; i < matrix.length(); i++) {
            JSONArray row = matrix.optJSONArray(i);
            if (row == null || row.length() != sourceCount) {
                candidate.status = "ERROR";
                candidate.error = "ALIGNMENT_SHAPE_MISMATCH";
                return candidate;
            }
        }
        List<NativeToken> candidates = new ArrayList<>();
        for (int i = 0; i < targetSentence.size(); i++) {
            NativeToken token = targetSentence.get(i);
            if (token.surface.trim().isEmpty()) continue;
            JSONArray row = matrix.optJSONArray(i);
            int argmax = 0;
            for (int j = 1; j < row.length(); j++) {
                if (row.optDouble(j, 0) > row.optDouble(argmax, 0)) argmax = j;
            }
            if (selectedWords.contains(argmax)) candidates.add(token);
        }
        if (candidates.isEmpty()) {
            candidate.status = "ABSTAIN";
            candidate.reason = "NO_ALIGNED_TARGET_TOKEN";
            return candidate;
        }
        int begin = Integer.MAX_VALUE;
        int end = Integer.MIN_VALUE;
        for (NativeToken token : candidates) {
            begin = Math.min(begin, token.begin);
            end = Math.max(end, token.end);
        }
        byte[] targetBytes = targetText.getBytes(StandardCharsets.UTF_8);
        while (begin < end && isAsciiWhitespace(targetBytes[begin])) begin++;
        while (end > begin && isAsciiWhitespace(targetBytes[end - 1])) end--;
        if (begin >= end) {
            candidate.status = "ABSTAIN";
            candidate.reason = "EMPTY_TARGET_SPAN";
            return candidate;
        }
        String surface = new String(targetBytes, begin, end - begin, StandardCharsets.UTF_8);
        int startUtf16 = utf8OffsetToUtf16(targetText, begin);
        int endUtf16 = utf8OffsetToUtf16(targetText, end);
        candidate.status = "OK";
        candidate.span = new Span(surface, startUtf16, endUtf16);
        candidate.primary = surface;
        return candidate;
    }

    private static boolean isAsciiWhitespace(byte value) {
        return value == ' ' || value == '\t' || value == '\n' || value == '\r'
                || value == 0x0b || value == 0x0c;
    }

    private static int utf8OffsetToUtf16(String text, int byteOffset) {
        int bytes = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            int count = Character.charCount(cp);
            if (bytes == byteOffset) return i;
            bytes += new String(Character.toChars(cp)).getBytes(StandardCharsets.UTF_8).length;
            i += count;
        }
        if (bytes == byteOffset) return text.length();
        throw new IllegalArgumentException("byte offset is not a UTF-8 boundary: " + byteOffset);
    }

    private static List<NativeToken> parseNativeTokens(JSONArray array, String sentence) throws Exception {
        Utf8Map map = new Utf8Map(sentence);
        List<NativeToken> tokens = new ArrayList<>();
        int byteLength = sentence.getBytes(StandardCharsets.UTF_8).length;
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.getJSONObject(i);
            int begin = item.getInt("begin");
            int end = item.getInt("end");
            if (begin < 0 || end < begin || end > byteLength) {
                throw new IllegalArgumentException("native token byte range outside source_text: "
                        + begin + ".." + end + " of " + byteLength);
            }
            map.byteToUtf16(begin);
            map.byteToUtf16(end);
            tokens.add(new NativeToken(sentence, map, item.getInt("sentence"), item.getInt("word"),
                    begin, end, item.getString("surface")));
        }
        return tokens;
    }

    private static final class Utf8Map {
        final int[] byteToUtf16;

        Utf8Map(String text) {
            byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
            byteToUtf16 = new int[bytes.length + 1];
            java.util.Arrays.fill(byteToUtf16, -1);
            int byteOffset = 0;
            byteToUtf16[0] = 0;
            for (int i = 0; i < text.length(); ) {
                int cp = text.codePointAt(i);
                int count = Character.charCount(cp);
                byteOffset += new String(Character.toChars(cp)).getBytes(StandardCharsets.UTF_8).length;
                byteToUtf16[byteOffset] = i + count;
                i += count;
            }
        }

        int utf16ToByte(int offset) {
            for (int i = 0; i < byteToUtf16.length; i++) {
                if (byteToUtf16[i] == offset) return i;
            }
            throw new IllegalArgumentException("UTF-16 offset is not a UTF-8 boundary: " + offset);
        }

        int byteToUtf16(int offset) {
            if (offset < 0 || offset >= byteToUtf16.length || byteToUtf16[offset] < 0) {
                throw new IllegalArgumentException("byte offset is not a UTF-8 boundary: " + offset);
            }
            return byteToUtf16[offset];
        }
    }

    private static final class NativeToken {
        final String sentenceText;
        final Utf8Map map;
        final int sentence;
        final int word;
        final int begin;
        final int end;
        final String surface;

        NativeToken(String sentenceText, Utf8Map map, int sentence, int word, int begin, int end,
                    String surface) {
            this.sentenceText = sentenceText;
            this.map = map;
            this.sentence = sentence;
            this.word = word;
            this.begin = begin;
            this.end = end;
            this.surface = surface;
        }

        int utf16ToByte(int offset) {
            return map.utf16ToByte(offset);
        }
    }

    private static long elapsedMs(long startNanos) {
        return (SystemClock.elapsedRealtimeNanos() - startNanos) / 1_000_000L;
    }

    static String selectionJson(UInventory.Selection selection) {
        return "{"
                + "\"status\":" + Json.quote(selection.status)
                + ",\"selected_span\":{\"surface\":" + Json.quote(selection.surface)
                + ",\"start_utf16\":" + selection.start + ",\"end_utf16\":" + selection.end + "}"
                + ",\"selected_is_tap\":" + selection.selectedIsTap
                + ",\"candidate_status\":" + Json.quote(selection.candidateStatus)
                + ",\"candidate_count\":" + selection.candidateCount
                + ",\"selector\":\"u_longest\""
                + "}";
    }

    static String pairsJson(int[][] pairs) {
        StringBuilder out = new StringBuilder("[");
        for (int i = 0; i < pairs.length; i++) {
            if (i > 0) out.append(',');
            out.append('[').append(pairs[i][0]).append(',').append(pairs[i][1]).append(']');
        }
        return out.append(']').toString();
    }

    static String stringArray(String[] values) {
        StringBuilder out = new StringBuilder("[");
        for (int i = 0; i < values.length; i++) {
            if (i > 0) out.append(',');
            out.append(Json.quote(values[i]));
        }
        return out.append(']').toString();
    }

    /** Flattened [s0,t0,s1,t1,...] evidence to pair rows. */
    static int[][] flatToPairs(int[] flat) {
        int[][] out = new int[flat.length / 2][];
        for (int i = 0; i < out.length; i++) out[i] = new int[]{flat[2 * i], flat[2 * i + 1]};
        return out;
    }

    /**
     * The candidate this configuration is evaluated on. The decision itself is
     * {@link Config#evaluatedCandidate()} so it is covered by the JVM tests; this
     * method only maps that decision onto the result slots.
     *
     * <p>R04: the experimental anchored mode is evaluated on its anchored
     * candidate, not on the SimAlign baseline. The baseline remains available
     * separately through {@link CaseResult#b}.
     */
    static Candidate selectedCandidate(Config config, CaseResult result) {
        switch (config.evaluatedCandidate()) {
            case NATIVE:
                return result.a;
            case ANCHORED:
                return result.anchored;
            default:
                return result.b;
        }
    }

    /** The frozen evaluation-candidate label, including the anchored mode. */
    static String selectedCandidateLabel(Config config) {
        return config.evaluatedCandidateLabel();
    }

    static String intArrayJson(int[] values) {
        if (values == null) return "[]";
        StringBuilder out = new StringBuilder("[");
        for (int i = 0; i < values.length; i++) {
            if (i > 0) out.append(',');
            out.append(values[i]);
        }
        return out.append(']').toString();
    }

    synchronized void closeInternal() {
        if (simAlign != null) {
            simAlign.close();
            simAlign = null;
        }
        if (nativeLoaded) {
            NativeBergamot.nativeClose();
            nativeLoaded = false;
        }
        loadedConfig = null;
    }

    @Override
    public void close() {
        closeInternal();
    }
}
