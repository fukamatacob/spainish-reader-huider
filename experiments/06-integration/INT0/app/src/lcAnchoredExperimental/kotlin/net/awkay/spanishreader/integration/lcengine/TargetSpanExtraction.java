package net.awkay.spanishreader.integration.lcengine;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The frozen target-span extraction rule, in one pure-JVM implementation.
 *
 * <p>The baseline SimAlign candidate and the anchored candidate both go through
 * this class, so the two paths cannot drift apart. It is a direct port of
 * {@code extract_target_span} in {@code simalign-desktop-01/simalign_core.py}:
 * link targets of selected sources, trim leading and trailing punctuation,
 * abstain when nothing remains or when a lexical gap exists, otherwise return
 * the exact UTF-16 span from the first to the last retained token.
 *
 * <p>No Android API, no JNI, no ONNX Runtime.
 */
final class TargetSpanExtraction {

    static final String STATUS_OK = "OK";
    static final String STATUS_ABSTAIN = "ABSTAIN";
    static final String REASON_NO_ALIGNED = "NO_ALIGNED_TARGET_TOKEN";
    static final String REASON_DISCONTIGUOUS = "DISCONTIGUOUS_TARGET_ALIGNMENT";

    private TargetSpanExtraction() {
    }

    /** The frozen outcome. Immutable; safe to read after the case completes. */
    static final class Result {
        final String status;
        final String reason;
        final String surface;
        final int start;
        final int end;
        final int[] linkedTargetIndices;
        final int[] retainedTargetIndices;

        Result(String status, String reason, String surface, int start, int end,
               int[] linkedTargetIndices, int[] retainedTargetIndices) {
            this.status = status;
            this.reason = reason;
            this.surface = surface;
            this.start = start;
            this.end = end;
            this.linkedTargetIndices = linkedTargetIndices;
            this.retainedTargetIndices = retainedTargetIndices;
        }

        boolean ok() {
            return STATUS_OK.equals(status);
        }
    }

    /**
     * Extract the target span.
     *
     * @param targetText            the MT text, indexed by UTF-16 units
     * @param targetTokens          target words with lexical flags and offsets
     * @param pairs                 the complete word pair set
     * @param sourceCount           number of source words
     * @param selectedSourceIndices the selected source word indices
     */
    static Result extract(String targetText, List<Tokenizer.Token> targetTokens,
                           int[][] pairs, int sourceCount, int[] selectedSourceIndices) {
        if (targetText == null) throw new IllegalArgumentException("target text is null");
        if (targetTokens == null) throw new IllegalArgumentException("target tokens are null");
        if (pairs == null) throw new IllegalArgumentException("pairs are null");
        Set<Integer> selected = new HashSet<>();
        for (int index : selectedSourceIndices) {
            if (index < 0 || index >= sourceCount) {
                throw new IllegalArgumentException("source index out of range");
            }
            selected.add(index);
        }
        Set<Integer> linkedSet = new HashSet<>();
        for (int[] pair : pairs) {
            if (pair == null || pair.length != 2) {
                throw new IllegalArgumentException("alignment pair is not a pair");
            }
            if (pair[0] < 0 || pair[0] >= sourceCount) {
                throw new IllegalArgumentException("source pair out of range");
            }
            if (pair[1] < 0 || pair[1] >= targetTokens.size()) {
                throw new IllegalArgumentException("target pair out of range");
            }
            if (selected.contains(pair[0])) linkedSet.add(pair[1]);
        }
        List<Integer> linked = new ArrayList<>(linkedSet);
        linked.sort(Integer::compareTo);

        List<Integer> retained = new ArrayList<>(linked);
        while (!retained.isEmpty() && !targetTokens.get(retained.get(0)).lexical) {
            retained.remove(0);
        }
        while (!retained.isEmpty()
                && !targetTokens.get(retained.get(retained.size() - 1)).lexical) {
            retained.remove(retained.size() - 1);
        }

        int[] linkedArray = toArray(linked);
        int[] retainedArray = toArray(retained);

        if (retained.isEmpty()) {
            return new Result(STATUS_ABSTAIN, REASON_NO_ALIGNED, null, 0, 0,
                    linkedArray, retainedArray);
        }
        Set<Integer> retainedSet = new HashSet<>(retained);
        for (int index = retained.get(0); index <= retained.get(retained.size() - 1); index++) {
            if (!retainedSet.contains(index) && targetTokens.get(index).lexical) {
                return new Result(STATUS_ABSTAIN, REASON_DISCONTIGUOUS, null, 0, 0,
                        linkedArray, retainedArray);
            }
        }
        int start = targetTokens.get(retained.get(0)).start;
        int end = targetTokens.get(retained.get(retained.size() - 1)).end;
        String surface = utf16Slice(targetText, start, end);
        if (surface.isEmpty()) throw new IllegalArgumentException("empty target span");
        return new Result(STATUS_OK, null, surface, start, end, linkedArray, retainedArray);
    }

    /** Exact UTF-16 slice with surrogate-pair boundary checks. */
    static String utf16Slice(String text, int start, int end) {
        if (start < 0 || end < start || end > text.length()) {
            throw new IllegalArgumentException("UTF-16 range out of bounds");
        }
        if (start > 0 && Character.isLowSurrogate(text.charAt(start))
                && Character.isHighSurrogate(text.charAt(start - 1))) {
            throw new IllegalArgumentException("UTF-16 range splits a surrogate pair");
        }
        if (end < text.length() && Character.isLowSurrogate(text.charAt(end))
                && Character.isHighSurrogate(text.charAt(end - 1))) {
            throw new IllegalArgumentException("UTF-16 range splits a surrogate pair");
        }
        return text.substring(start, end);
    }

    private static int[] toArray(List<Integer> values) {
        int[] out = new int[values.size()];
        for (int i = 0; i < out.length; i++) out[i] = values.get(i);
        return out;
    }
}
