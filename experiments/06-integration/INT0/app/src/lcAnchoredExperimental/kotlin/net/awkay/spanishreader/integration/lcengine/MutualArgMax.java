package net.awkay.spanishreader.integration.lcengine;

import java.util.ArrayList;
import java.util.List;

/**
 * The frozen mutual ArgMax tie-breaking, in one pure-JVM implementation.
 *
 * <p>{@link SimAlign} calls this for the BPE links it collapses into word pairs,
 * and {@code AnchoredSemdev03Replay} calls the same method when it compares the
 * JVM similarity arithmetic against the links the accepted Python run recorded.
 * There is one implementation of the rule, so the comparison is a genuine
 * cross-implementation check rather than a tautology.
 *
 * <p>Pure: no Android API, no JNI, no ONNX Runtime.
 */
final class MutualArgMax {

    private MutualArgMax() {
    }

    /**
     * The mutual ArgMax BPE links for an already-computed similarity.
     *
     * <p>Forward ArgMax takes the first maximal target per source row and
     * backward ArgMax the first maximal source per target column; a link survives
     * only where the two agree. Strict {@code >} keeps the accepted tie-breaking.
     */
    static int[][] links(double[][] sim) {
        if (sim == null || sim.length == 0) throw new IllegalArgumentException("empty similarity");
        int sourceCount = sim.length;
        int targetCount = sim[0].length;
        if (targetCount == 0) throw new IllegalArgumentException("empty target side");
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
        pairs.sort((a, b) -> a[0] != b[0] ? Integer.compare(a[0], b[0])
                : Integer.compare(a[1], b[1]));
        return pairs.toArray(new int[0][]);
    }
}
