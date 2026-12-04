package net.awkay.spanishreader.diagnostic;

/**
 * The accepted SimAlign similarity arithmetic, in one pure-JVM implementation.
 *
 * <p>This is the production numerical path: {@link SimAlign} calls it for the
 * hidden-state cosine matrix it feeds to Mutual ArgMax, and
 * {@code AnchoredSemdev03Replay} calls the same method for the same-vector
 * comparison. The replay therefore measures the arithmetic the device actually
 * runs instead of a separate approximation of it.
 *
 * <p>The formula is the frozen one: cosine similarity scaled to
 * {@code (cosine + 1) / 2}. It is expressed with {@code double} accumulation,
 * exactly as the accepted Android implementation already computed it, so the
 * device result is unchanged by the extraction.
 */
final class SimilarityComputation {

    private SimilarityComputation() {
    }

    /**
     * The transformed similarity for one BPE pair of sequences.
     *
     * @param source {@code source[bpe][hidden]}
     * @param target {@code target[bpe][hidden]}
     */
    static double[][] transformedSimilarity(float[][] source, float[][] target) {
        if (source == null || target == null) {
            throw new IllegalArgumentException("vectors are null");
        }
        if (source.length == 0 || target.length == 0) {
            throw new IllegalArgumentException("empty vector side");
        }
        int hidden = source[0].length;
        if (hidden == 0) throw new IllegalArgumentException("zero hidden size");
        for (float[] row : source) {
            if (row == null || row.length != hidden) {
                throw new IllegalArgumentException("ragged source vector");
            }
        }
        for (float[] row : target) {
            if (row == null || row.length != hidden) {
                throw new IllegalArgumentException("ragged target vector");
            }
        }

        double[] sourceNorms = new double[source.length];
        for (int i = 0; i < source.length; i++) {
            double norm = 0.0;
            for (int d = 0; d < hidden; d++) {
                double value = source[i][d];
                norm += value * value;
            }
            sourceNorms[i] = Math.sqrt(norm);
        }
        double[] targetNorms = new double[target.length];
        for (int j = 0; j < target.length; j++) {
            double norm = 0.0;
            for (int d = 0; d < hidden; d++) {
                double value = target[j][d];
                norm += value * value;
            }
            targetNorms[j] = Math.sqrt(norm);
        }

        double[][] sim = new double[source.length][target.length];
        for (int i = 0; i < source.length; i++) {
            for (int j = 0; j < target.length; j++) {
                double dot = 0.0;
                for (int d = 0; d < hidden; d++) dot += source[i][d] * target[j][d];
                double cosine = dot / (sourceNorms[i] * targetNorms[j]);
                sim[i][j] = (cosine + 1.0) / 2.0;
            }
        }
        return sim;
    }

    static String pathDescription() {
        return "SimilarityComputation.transformedSimilarity (same method as SimAlign.align)";
    }
}
