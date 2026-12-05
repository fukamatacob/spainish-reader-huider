package net.awkay.spanishreader.integration.lcengine;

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

        // Mirrors the original SimAlign loop exactly. Both operands are widened
        // to double *before* the multiplication; multiplying as float and widening
        // the product afterwards rounds differently and was the R06 defect.
        double[][] sim = new double[source.length][target.length];
        for (int i = 0; i < source.length; i++) {
            double sourceNorm = 0.0;
            for (int d = 0; d < hidden; d++) {
                double value = source[i][d];
                sourceNorm += value * value;
            }
            sourceNorm = Math.sqrt(sourceNorm);
            for (int j = 0; j < target.length; j++) {
                double dot = 0.0;
                double targetNorm = 0.0;
                for (int d = 0; d < hidden; d++) {
                    double s = source[i][d];
                    double t = target[j][d];
                    dot += s * t;
                    targetNorm += t * t;
                }
                double cosine = dot / (sourceNorm * Math.sqrt(targetNorm));
                sim[i][j] = (cosine + 1.0) / 2.0;
            }
        }
        return sim;
    }

    static String pathDescription() {
        return "SimilarityComputation.transformedSimilarity (same method as SimAlign.align)";
    }
}
