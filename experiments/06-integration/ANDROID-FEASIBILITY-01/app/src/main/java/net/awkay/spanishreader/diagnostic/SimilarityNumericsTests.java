package net.awkay.spanishreader.diagnostic;

import java.util.Random;

/**
 * R06 numerical-preservation tests.
 *
 * <p>The original SimAlign accumulated the cosine matrix with both operands
 * widened to {@code double} before the multiplication. The R1 extraction
 * multiplied as {@code float} and widened the product, which rounds differently.
 * These tests pin the restored order against an independent transcription of the
 * original loop and against the ArgMax it feeds.
 *
 * <p>Pure JVM; no Android, JNI or ONNX.
 */
final class SimilarityNumericsTests {

    private static int passed;
    private static int failed;

    public static void main(String[] args) {
        matchesOriginalLoop();
        wideningOrderMatters();
        argMaxStable();
        rejectsMalformedInput();
        System.out.println();
        System.out.println("passed " + passed + ", failed " + failed);
        if (failed > 0) System.exit(1);
    }

    private static void check(String label, boolean condition, String detail) {
        if (condition) {
            passed++;
            System.out.println("PASS " + label);
        } else {
            failed++;
            System.out.println("FAIL " + label + " -> " + detail);
        }
    }

    /** The original SimAlign loop, transcribed independently for comparison. */
    private static double[][] originalLoop(float[][] source, float[][] target) {
        int sourceCount = source.length;
        int targetCount = target.length;
        double[][] sim = new double[sourceCount][targetCount];
        for (int i = 0; i < sourceCount; i++) {
            double sourceNorm = 0.0;
            for (int d = 0; d < source[0].length; d++) {
                double value = source[i][d];
                sourceNorm += value * value;
            }
            sourceNorm = Math.sqrt(sourceNorm);
            for (int j = 0; j < targetCount; j++) {
                double dot = 0.0;
                double targetNorm = 0.0;
                for (int d = 0; d < source[0].length; d++) {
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

    private static float[][] randomVectors(int rows, int hidden, Random random) {
        float[][] out = new float[rows][hidden];
        for (float[] row : out) {
            for (int d = 0; d < hidden; d++) {
                row[d] = (float) ((random.nextDouble() - 0.5) * 4.0);
            }
        }
        return out;
    }

    /** Bit-for-bit equality with the original accumulation over random inputs. */
    static void matchesOriginalLoop() {
        Random random = new Random(20261204L);
        int mismatches = 0;
        for (int trial = 0; trial < 40; trial++) {
            int hidden = 1 + random.nextInt(96);
            float[][] source = randomVectors(1 + random.nextInt(12), hidden, random);
            float[][] target = randomVectors(1 + random.nextInt(12), hidden, random);
            double[][] expected = originalLoop(source, target);
            double[][] actual = SimilarityComputation.transformedSimilarity(source, target);
            for (int i = 0; i < expected.length; i++) {
                for (int j = 0; j < expected[i].length; j++) {
                    // Exact, not approximately equal: any bit of drift fails.
                    if (Double.doubleToRawLongBits(expected[i][j])
                            != Double.doubleToRawLongBits(actual[i][j])) {
                        mismatches++;
                    }
                }
            }
        }
        check("similarity is bit-identical to the original SimAlign loop", mismatches == 0,
                mismatches + " differing values");
    }

    /** A float-first multiplication really does round differently. */
    static void wideningOrderMatters() {
        Random random = new Random(11L);
        int differing = 0;
        for (int trial = 0; trial < 40; trial++) {
            int hidden = 1 + random.nextInt(96);
            float[][] source = randomVectors(1, hidden, random);
            float[][] target = randomVectors(1, hidden, random);
            double[][] correct = originalLoop(source, target);

            double sourceNorm = 0.0;
            for (int d = 0; d < hidden; d++) {
                double value = source[0][d];
                sourceNorm += value * value;
            }
            sourceNorm = Math.sqrt(sourceNorm);
            double dot = 0.0;
            double targetNorm = 0.0;
            for (int d = 0; d < hidden; d++) {
                // The R1 defect: multiply as float, widen afterwards.
                float product = source[0][d] * target[0][d];
                float squared = target[0][d] * target[0][d];
                dot += product;
                targetNorm += squared;
            }
            double cosine = dot / (sourceNorm * Math.sqrt(targetNorm));
            double floatFirst = (cosine + 1.0) / 2.0;
            if (Double.doubleToRawLongBits(floatFirst)
                    != Double.doubleToRawLongBits(correct[0][0])) {
                differing++;
            }
        }
        check("the float-first order is measurably different (guards against regression)",
                differing > 0, "the two orders agreed on every trial, so the test cannot detect the defect");
    }

    /** The restored order must not perturb the ArgMax it feeds. */
    static void argMaxStable() {
        Random random = new Random(5L);
        int unstable = 0;
        for (int trial = 0; trial < 40; trial++) {
            int hidden = 8 + random.nextInt(32);
            float[][] source = randomVectors(3 + random.nextInt(8), hidden, random);
            float[][] target = randomVectors(3 + random.nextInt(8), hidden, random);
            int[][] correct = MutualArgMax.links(originalLoop(source, target));
            int[][] actual = MutualArgMax.links(
                    SimilarityComputation.transformedSimilarity(source, target));
            if (!java.util.Arrays.deepEquals(correct, actual)) unstable++;
        }
        check("mutual ArgMax links are unchanged by the restoration", unstable == 0,
                unstable + " differing link sets");
    }

    /** Malformed vectors stay rejected. */
    static void rejectsMalformedInput() {
        checkRejected("ragged source vector", () -> SimilarityComputation.transformedSimilarity(
                new float[][]{{1f, 2f}, {3f}}, new float[][]{{1f, 2f}}));
        checkRejected("ragged target vector", () -> SimilarityComputation.transformedSimilarity(
                new float[][]{{1f, 2f}}, new float[][]{{1f, 2f}, {3f}}));
        checkRejected("empty source side", () -> SimilarityComputation.transformedSimilarity(
                new float[0][], new float[][]{{1f}}));
        checkRejected("null operand", () -> SimilarityComputation.transformedSimilarity(
                null, new float[][]{{1f}}));
    }

    private static void checkRejected(String label, Runnable body) {
        try {
            body.run();
            check("rejects " + label, false, "nothing was thrown");
        } catch (IllegalArgumentException expected) {
            check("rejects " + label, true, "");
        }
    }
}
