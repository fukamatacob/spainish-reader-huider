package net.awkay.spanishreader.diagnostic;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.nio.LongBuffer;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;

/**
 * Exact port of the accepted SimAlign compact INT8/FP32 ArgMax path:
 * WordPiece subwords, one two-row BERT call, cosine similarity, forward and
 * backward ArgMax intersection, then the frozen target-span extraction rule.
 */
final class SimAlign implements AutoCloseable {
    static final int MAX_LENGTH = 512;

    private final OrtEnvironment environment;
    private final OrtSession session;
    private final Tokenizer tokenizer;

    static final class Result {
        final List<String> sourceBpe;
        final List<String> targetBpe;
        final int[][] pairs;
        final long modelRunMs;
        /**
         * The transformed similarity that produced {@code pairs}, plus both
         * BPE-to-word maps. Exposed so the anchored post-processing can reuse the
         * single ONNX pass and the single tokenization instead of recomputing
         * either. These arrays are only referenced by the caller for the current
         * case; {@link SimAlign#align} builds fresh ones per call and nothing is
         * retained between requests.
         */
        final double[][] similarity;
        final int[] sourceBpeToWord;
        final int[] targetBpeToWord;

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

    SimAlign(File model, File vocab, int threads) throws Exception {
        tokenizer = new Tokenizer();
        try (FileInputStream in = new FileInputStream(vocab)) {
            tokenizer.loadVocab(in);
        }
        environment = OrtEnvironment.getEnvironment();
        OrtSession.SessionOptions options = new OrtSession.SessionOptions();
        options.setIntraOpNumThreads(threads);
        options.setInterOpNumThreads(1);
        session = environment.createSession(model.getAbsolutePath(), options);
    }

    int vocabSize() {
        return tokenizer.vocabSize();
    }

    Result align(List<String> sourceWords, List<String> targetWords) throws OrtException {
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
            try (OrtSession.Result result = session.run(feed)) {
                Object value = result.get(0).getValue();
                hidden = (float[][][]) value;
            }
        }
        long runMs = (System.nanoTime() - started) / 1_000_000L;

        BpeAlignment bpeAlignment = alignBpe(hidden, sourceBpe.size(), targetBpe.size());
        List<int[]> bpePairs = bpeAlignment.pairs;
        double[][] similarity = bpeAlignment.similarity;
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

    private int[] tokenizeIds(List<String> pieces) {
        int[] ids = new int[pieces.size()];
        for (int i = 0; i < pieces.size(); i++) ids[i] = idOf(pieces.get(i));
        return ids;
    }

    private int idOf(String piece) {
        // The vocabulary is loaded by Tokenizer; ids are supplied by the
        // tokenizer's insertion order, which is the vocab.txt order.
        return tokenizer.vocabId(piece);
    }

    /** The BPE-level ArgMax result together with the similarity it came from. */
    private static final class BpeAlignment {
        final List<int[]> pairs;
        final double[][] similarity;

        BpeAlignment(List<int[]> pairs, double[][] similarity) {
            this.pairs = pairs;
            this.similarity = similarity;
        }
    }

    private static BpeAlignment alignBpe(float[][][] hidden, int sourceCount, int targetCount) {
        // hidden: [2, sequence, 768]. Exclude [CLS] and [SEP]. The similarity
        // arithmetic lives in SimilarityComputation so the anchored replay can
        // compare against the identical production path.
        float[][] source = new float[sourceCount][];
        float[][] target = new float[targetCount][];
        for (int i = 0; i < sourceCount; i++) source[i] = hidden[0][i + 1];
        for (int j = 0; j < targetCount; j++) target[j] = hidden[1][j + 1];
        double[][] sim = SimilarityComputation.transformedSimilarity(source, target);

        List<int[]> pairs = new ArrayList<>();
        for (int[] link : MutualArgMax.links(sim)) pairs.add(link);
        return new BpeAlignment(pairs, sim);
    }

    static int[] overlappingSourceIndices(List<Tokenizer.Token> tokens, int start, int end) {
        List<Integer> indices = new ArrayList<>();
        for (Tokenizer.Token token : tokens) {
            if (token.start < end && token.end > start) indices.add(token.index);
        }
        int[] out = new int[indices.size()];
        for (int i = 0; i < out.length; i++) out[i] = indices.get(i);
        return out;
    }

    /** Thin view over the single shared extraction implementation. */
    static final class Extraction {
        final String status;
        final String reason;
        final String surface;
        final int start;
        final int end;
        final int[] linkedTargetIndices;
        final int[] retainedTargetIndices;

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

    /**
     * Delegate to {@link TargetSpanExtraction}: one pure-JVM implementation is
     * shared by the baseline SimAlign path and the anchored path, so the two can
     * never drift apart.
     */
    static Extraction extractTargetSpan(String targetText, List<Tokenizer.Token> targetTokens,
                                        int[][] pairs, int sourceCount, int[] selectedSourceIndices) {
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
