package net.awkay.spanishreader.integration.lcengine;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import java.io.File;
import java.io.FileInputStream;
import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The accepted SimAlign INT8 path, ported from #131.
 *
 * <p>The numerical body is the accepted one: WordPiece subwords, one two-row
 * BERT call, {@link SimilarityComputation}, {@link MutualArgMax}, then the
 * frozen extraction through {@link TargetSpanExtraction}. Only the surrounding
 * wiring changed, to fit the Reader:
 *
 * <ul>
 *   <li>the model and vocabulary arrive as already-verified app-private files
 *       instead of Android assets;</li>
 *   <li>{@link #align} returns the similarity and both BPE-to-word maps so the
 *       anchored step reuses the single call without re-tokenizing.</li>
 * </ul>
 *
 * <p>No algorithm, tie-breaking or precision rule was changed.
 */
public final class SimAlign implements AutoCloseable {

    public static final int MAX_LENGTH = 512;

    private final OrtEnvironment environment;
    private final OrtSession session;
    private final Tokenizer tokenizer;
    /** Counted immediately before the real {@code session.run} call. */
    private final Runnable onSessionRun;

    public static final class Result {
        public final List<String> sourceBpe;
        public final List<String> targetBpe;
        public final int[][] pairs;
        public final long modelRunMs;
        public final double[][] similarity;
        public final int[] sourceBpeToWord;
        public final int[] targetBpeToWord;

        Result(List<String> sourceBpe, List<String> targetBpe, int[][] pairs, long modelRunMs,
               double[][] similarity, int[] sourceBpeToWord, int[] targetBpeToWord) {
            this.sourceBpe = sourceBpe;
            this.targetBpe = targetBpe;
            this.pairs = pairs;
            this.modelRunMs = modelRunMs;
            this.similarity = similarity;
            this.sourceBpeToWord = sourceBpeToWord;
            this.targetBpeToWord = targetBpeToWord;
        }
    }

    public SimAlign(File model, File vocab, int threads, Runnable onSessionRun) throws Exception {
        tokenizer = new Tokenizer();
        try (FileInputStream in = new FileInputStream(vocab)) {
            tokenizer.loadVocab(in);
        }
        this.onSessionRun = onSessionRun == null ? () -> { } : onSessionRun;
        environment = OrtEnvironment.getEnvironment();
        OrtSession.SessionOptions options = new OrtSession.SessionOptions();
        options.setIntraOpNumThreads(threads);
        options.setInterOpNumThreads(1);
        session = environment.createSession(model.getAbsolutePath(), options);
    }

    public int vocabSize() {
        return tokenizer.vocabSize();
    }

    /** The accepted single align pass; performs exactly one ONNX session run. */
    public Result align(List<String> sourceWords, List<String> targetWords) throws OrtException {
        List<String> sourceBpe = new ArrayList<>();
        for (String word : sourceWords) sourceBpe.addAll(tokenizer.wordPiece(word));
        List<String> targetBpe = new ArrayList<>();
        for (String word : targetWords) targetBpe.addAll(tokenizer.wordPiece(word));
        if (sourceBpe.isEmpty() || targetBpe.isEmpty()) {
            throw new IllegalArgumentException("empty BPE sequence");
        }
        if (sourceBpe.size() + 2 > MAX_LENGTH || targetBpe.size() + 2 > MAX_LENGTH) {
            throw new IllegalArgumentException("BPE sequence exceeds " + MAX_LENGTH);
        }

        int sourceLength = sourceBpe.size() + 2;
        int targetLength = targetBpe.size() + 2;
        int sequence = Math.max(sourceLength, targetLength);
        long[] inputIds = new long[2 * sequence];
        long[] attentionMask = new long[2 * sequence];
        long[] tokenTypeIds = new long[2 * sequence];

        int[] sourceIds = tokenizeIds(sourceBpe);
        int[] targetIds = tokenizeIds(targetBpe);
        inputIds[0] = 101;
        attentionMask[0] = 1;
        for (int i = 0; i < sourceIds.length; i++) {
            inputIds[i + 1] = sourceIds[i];
            attentionMask[i + 1] = 1;
        }
        inputIds[sourceIds.length + 1] = 102;
        attentionMask[sourceIds.length + 1] = 1;

        int row = sequence;
        inputIds[row] = 101;
        attentionMask[row] = 1;
        for (int i = 0; i < targetIds.length; i++) {
            inputIds[row + i + 1] = targetIds[i];
            attentionMask[row + i + 1] = 1;
        }
        inputIds[row + targetIds.length + 1] = 102;
        attentionMask[row + targetIds.length + 1] = 1;

        long started = System.nanoTime();
        float[][][] hidden;
        try (OnnxTensor ids = OnnxTensor.createTensor(environment, LongBuffer.wrap(inputIds), new long[]{2, sequence});
             OnnxTensor mask = OnnxTensor.createTensor(environment, LongBuffer.wrap(attentionMask), new long[]{2, sequence});
             OnnxTensor types = OnnxTensor.createTensor(environment, LongBuffer.wrap(tokenTypeIds), new long[]{2, sequence})) {
            Map<String, OnnxTensor> feed = new HashMap<>();
            feed.put("input_ids", ids);
            feed.put("attention_mask", mask);
            feed.put("token_type_ids", types);
            // Counted at the real call site, before the operation starts.
            onSessionRun.run();
            try (OrtSession.Result result = session.run(feed)) {
                hidden = (float[][][]) result.get(0).getValue();
            }
        }
        long runMs = (System.nanoTime() - started) / 1_000_000L;

        double[][] similarity = SimilarityComputation.transformedSimilarity(
                hiddenVectors(hidden, 0, sourceBpe.size()),
                hiddenVectors(hidden, 1, targetBpe.size()));
        int[][] bpePairs = MutualArgMax.links(similarity);

        int[] sourceB2W = new int[sourceBpe.size()];
        int cursor = 0;
        for (int w = 0; w < sourceWords.size(); w++) {
            int count = tokenizer.wordPiece(sourceWords.get(w)).size();
            for (int i = 0; i < count; i++) sourceB2W[cursor++] = w;
        }
        int[] targetB2W = new int[targetBpe.size()];
        cursor = 0;
        for (int w = 0; w < targetWords.size(); w++) {
            int count = tokenizer.wordPiece(targetWords.get(w)).size();
            for (int i = 0; i < count; i++) targetB2W[cursor++] = w;
        }
        Set<String> wordPairs = new HashSet<>();
        for (int[] pair : bpePairs) {
            wordPairs.add(sourceB2W[pair[0]] + ":" + targetB2W[pair[1]]);
        }
        List<int[]> mapped = new ArrayList<>();
        for (String key : wordPairs) {
            String[] parts = key.split(":");
            mapped.add(new int[]{Integer.parseInt(parts[0]), Integer.parseInt(parts[1])});
        }
        mapped.sort((a, b) -> a[0] != b[0] ? Integer.compare(a[0], b[0]) : Integer.compare(a[1], b[1]));
        return new Result(sourceBpe, targetBpe, mapped.toArray(new int[0][]), runMs,
                similarity, sourceB2W, targetB2W);
    }

    /** The accepted hidden-state slice, excluding [CLS] and [SEP]. */
    private static float[][] hiddenVectors(float[][][] hidden, int side, int count) {
        float[][] vectors = new float[count][];
        for (int i = 0; i < count; i++) vectors[i] = hidden[side][i + 1];
        return vectors;
    }

    private int[] tokenizeIds(List<String> pieces) {
        int[] ids = new int[pieces.size()];
        for (int i = 0; i < pieces.size(); i++) ids[i] = tokenizer.vocabId(pieces.get(i));
        return ids;
    }

    public static int[] overlappingSourceIndices(List<Tokenizer.Token> tokens, int start, int end) {
        List<Integer> indices = new ArrayList<>();
        for (Tokenizer.Token token : tokens) {
            if (token.start < end && token.end > start) indices.add(token.index);
        }
        int[] out = new int[indices.size()];
        for (int i = 0; i < out.length; i++) out[i] = indices.get(i);
        return out;
    }

    /** Thin view over the single shared extraction implementation. */
    public static final class Extraction {
        public final String status;
        public final String reason;
        public final String surface;
        public final int start;
        public final int end;
        public final int[] linkedTargetIndices;
        public final int[] retainedTargetIndices;

        boolean ok() {
            return "OK".equals(status);
        }

        Extraction(TargetSpanExtraction.Result result) {
            this.status = result.status;
            this.reason = result.reason;
            this.surface = result.surface;
            this.start = result.start;
            this.end = result.end;
            this.linkedTargetIndices = result.linkedTargetIndices;
            this.retainedTargetIndices = result.retainedTargetIndices;
        }
    }

    public static Extraction extractTargetSpan(String targetText, List<Tokenizer.Token> targetTokens,
                                              int[][] pairs, int sourceCount,
                                              int[] selectedSourceIndices) {
        return new Extraction(TargetSpanExtraction.extract(
                targetText, targetTokens, pairs, sourceCount, selectedSourceIndices));
    }

    @Override
    public void close() {
        try {
            session.close();
        } catch (Exception ignored) {
        }
    }
}
