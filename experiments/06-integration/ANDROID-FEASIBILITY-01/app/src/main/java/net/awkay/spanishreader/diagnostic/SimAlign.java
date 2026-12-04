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
        // hidden: [2, sequence, 768]. Exclude [CLS] and [SEP].
        double[][] sim = new double[sourceCount][targetCount];
        for (int i = 0; i < sourceCount; i++) {
            double sourceNorm = 0.0;
            for (int d = 0; d < hidden[0][i + 1].length; d++) {
                double value = hidden[0][i + 1][d];
                sourceNorm += value * value;
            }
            sourceNorm = Math.sqrt(sourceNorm);
            for (int j = 0; j < targetCount; j++) {
                double dot = 0.0;
                double targetNorm = 0.0;
                for (int d = 0; d < hidden[0][i + 1].length; d++) {
                    double s = hidden[0][i + 1][d];
                    double t = hidden[1][j + 1][d];
                    dot += s * t;
                    targetNorm += t * t;
                }
                double cosine = dot / (sourceNorm * Math.sqrt(targetNorm));
                sim[i][j] = (cosine + 1.0) / 2.0;
            }
        }

        int[] forward = new int[sourceCount];
        for (int i = 0; i < sourceCount; i++) {
            int best = 0;
            for (int j = 1; j < targetCount; j++) {
                if (sim[i][j] > sim[i][best]) best = j;
            }
            forward[i] = best;
        }
        int[] backward = new int[targetCount];
        for (int j = 0; j < targetCount; j++) {
            int best = 0;
            for (int i = 1; i < sourceCount; i++) {
                if (sim[i][j] > sim[best][j]) best = i;
            }
            backward[j] = best;
        }
        List<int[]> pairs = new ArrayList<>();
        for (int i = 0; i < sourceCount; i++) {
            int j = forward[i];
            if (backward[j] == i) pairs.add(new int[]{i, j});
        }
        pairs.sort((a, b) -> a[0] != b[0] ? Integer.compare(a[0], b[0]) : Integer.compare(a[1], b[1]));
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

    static final class Extraction {
        final String status;
        final String reason;
        final String surface;
        final int start;
        final int end;
        final int[] linkedTargetIndices;
        final int[] retainedTargetIndices;

        Extraction(String status, String reason, String surface, int start, int end,
                   int[] linkedTargetIndices, int[] retainedTargetIndices) {
            this.status = status;
            this.reason = reason;
            this.surface = surface;
            this.start = start;
            this.end = end;
            this.linkedTargetIndices = linkedTargetIndices;
            this.retainedTargetIndices = retainedTargetIndices;
        }
    }

    static Extraction extractTargetSpan(String targetText, List<Tokenizer.Token> targetTokens,
                                        int[][] pairs, int sourceCount, int[] selectedSourceIndices) {
        Set<Integer> selected = new HashSet<>();
        for (int index : selectedSourceIndices) {
            if (index < 0 || index >= sourceCount) throw new IllegalArgumentException("source index out of range");
            selected.add(index);
        }
        Set<Integer> linkedSet = new HashSet<>();
        for (int[] pair : pairs) {
            if (pair.length != 2) throw new IllegalArgumentException("alignment pair is not a pair");
            if (pair[0] < 0 || pair[0] >= sourceCount) throw new IllegalArgumentException("source pair out of range");
            if (pair[1] < 0 || pair[1] >= targetTokens.size()) throw new IllegalArgumentException("target pair out of range");
            if (selected.contains(pair[0])) linkedSet.add(pair[1]);
        }
        List<Integer> linked = new ArrayList<>(linkedSet);
        linked.sort(Integer::compareTo);

        List<Integer> retained = new ArrayList<>(linked);
        while (!retained.isEmpty() && !targetTokens.get(retained.get(0)).lexical) retained.remove(0);
        while (!retained.isEmpty() && !targetTokens.get(retained.get(retained.size() - 1)).lexical) {
            retained.remove(retained.size() - 1);
        }

        int[] linkedArray = new int[linked.size()];
        for (int i = 0; i < linkedArray.length; i++) linkedArray[i] = linked.get(i);
        int[] retainedArray = new int[retained.size()];
        for (int i = 0; i < retainedArray.length; i++) retainedArray[i] = retained.get(i);

        if (retained.isEmpty()) {
            return new Extraction("ABSTAIN", "NO_ALIGNED_TARGET_TOKEN", null, 0, 0,
                    linkedArray, retainedArray);
        }
        Set<Integer> retainedSet = new HashSet<>(retained);
        for (int index = retained.get(0); index <= retained.get(retained.size() - 1); index++) {
            if (!retainedSet.contains(index) && targetTokens.get(index).lexical) {
                return new Extraction("ABSTAIN", "DISCONTIGUOUS_TARGET_ALIGNMENT", null, 0, 0,
                        linkedArray, retainedArray);
            }
        }
        int start = targetTokens.get(retained.get(0)).start;
        int end = targetTokens.get(retained.get(retained.size() - 1)).end;
        String surface = Tokenizer.utf16Slice(targetText, start, end);
        if (surface.isEmpty()) throw new IllegalArgumentException("empty target span");
        return new Extraction("OK", null, surface, start, end, linkedArray, retainedArray);
    }

    @Override
    public void close() {
        try {
            session.close();
        } catch (Exception ignored) {
        }
    }
}
