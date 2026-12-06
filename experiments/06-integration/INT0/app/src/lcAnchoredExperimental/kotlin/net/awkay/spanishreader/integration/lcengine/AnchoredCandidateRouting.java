package net.awkay.spanishreader.integration.lcengine;

import java.util.List;

/**
 * The anchored candidate's routing decision, isolated from Android.
 *
 * <p>{@link Pipeline} does not contain any anchored logic of its own: it builds
 * {@link Inputs} from the single SimAlign pass and copies the {@link Outcome}
 * into its candidate. That makes the real error route — preserved ABSTAIN, ERROR,
 * missing alignment, OK with no proposals, and the invariant violation — directly
 * executable on a plain JVM instead of only observable on a device.
 *
 * <p>R02: the inputs are handed over already computed. Nothing here tokenizes,
 * runs a model or holds the similarity beyond the call.
 */
final class AnchoredCandidateRouting {

    private AnchoredCandidateRouting() {
    }

    /**
     * Everything the anchored step receives from the SimAlign pass.
     *
     * <p>R02: this is a short-lived value object. {@link #release()} drops the
     * similarity matrix so it cannot outlive the case.
     */
    static final class Inputs {
        final int[] selectedSourceIndices;
        final int sourceWordCount;
        final int[][] baselinePairs;
        final SimAlign.Extraction baseline;
        double[][] similarity;
        int[] sourceBpeToWord;
        int[] targetBpeToWord;

        Inputs(int[] selectedSourceIndices, int sourceWordCount, int[][] baselinePairs,
               SimAlign.Extraction baseline, double[][] similarity,
               int[] sourceBpeToWord, int[] targetBpeToWord) {
            this.selectedSourceIndices = selectedSourceIndices;
            this.sourceWordCount = sourceWordCount;
            this.baselinePairs = baselinePairs;
            this.baseline = baseline;
            this.similarity = similarity;
            this.sourceBpeToWord = sourceBpeToWord;
            this.targetBpeToWord = targetBpeToWord;
        }

        void release() {
            similarity = null;
            sourceBpeToWord = null;
            targetBpeToWord = null;
        }

        boolean released() {
            return similarity == null;
        }
    }

    /** What {@link Pipeline} copies into its anchored candidate. */
    static final class Outcome {
        final String status;
        final String reason;
        final String error;
        final String surface;
        final int start;
        final int end;
        final int[][] pairs;
        final boolean attempted;
        final boolean changedPrimary;
        final int[][] proposed;
        final int[] eligible;
        final int[] admitted;
        final int[] component;
        final List<AnchoredTargetSpan.Rejected> rejected;

        Outcome(String status, String reason, String error, String surface, int start, int end,
                int[][] pairs, boolean attempted, boolean changedPrimary, int[][] proposed,
                int[] eligible, int[] admitted, int[] component,
                List<AnchoredTargetSpan.Rejected> rejected) {
            this.status = status;
            this.reason = reason;
            this.error = error;
            this.surface = surface;
            this.start = start;
            this.end = end;
            this.pairs = pairs;
            this.attempted = attempted;
            this.changedPrimary = changedPrimary;
            this.proposed = proposed;
            this.eligible = eligible;
            this.admitted = admitted;
            this.component = component;
            this.rejected = rejected;
        }
    }

    /** A baseline candidate's recorded outcome, as the pipeline observed it. */
    static final class RecordedCandidate {
        final String status;
        final String reason;
        final String error;
        final String surface;
        final int start;
        final int end;
        final int[][] pairs;

        RecordedCandidate(String status, String reason, String error, String surface,
                          int start, int end, int[][] pairs) {
            this.status = status;
            this.reason = reason;
            this.error = error;
            this.surface = surface;
            this.start = start;
            this.end = end;
            this.pairs = pairs;
        }
    }

    /**
     * Compute the anchored outcome for one case.
     *
     * @param mt          the MT target text
     * @param sourceTokens source words with offsets and lexical flags
     * @param targetTokens target words with offsets and lexical flags
     * @param inputs      the SimAlign intermediates, or null when the baseline
     *                    never produced an alignment
     * @param recorded    what the SimAlign baseline candidate recorded
     */
    static Outcome compute(String mt, List<AnchoredTargetSpan.Token> sourceTokens,
                           List<AnchoredTargetSpan.Token> targetTokens, Inputs inputs,
                           RecordedCandidate recorded) {
        if (recorded == null) {
            return new Outcome("ERROR", null,
                    "SimAlign baseline is unavailable", null, 0, 0,
                    null, false, false, new int[0][], new int[0], new int[0], new int[0],
                    java.util.Collections.emptyList());
        }
        if (inputs == null) {
            // R01: the baseline never reached an alignment. Preserve exactly what
            // it recorded — status, reason, span, pairs and error. This is never
            // converted into a freshly invented ABSTAIN.
            return new Outcome(recorded.status, recorded.reason, recorded.error,
                    recorded.surface, recorded.start, recorded.end, recorded.pairs,
                    false, false, new int[0][], new int[0], new int[0], new int[0],
                    java.util.Collections.emptyList());
        }

        SimAlign.Extraction baseline = inputs.baseline;
        AnchoredTargetSpan.Baseline baselineInput;
        if (baseline != null && baseline.ok()) {
            baselineInput = AnchoredTargetSpan.Baseline.ok(baseline.surface, baseline.start,
                    baseline.end, baseline.retainedTargetIndices);
        } else if (baseline != null) {
            baselineInput = AnchoredTargetSpan.Baseline.preserved(baseline.status,
                    baseline.reason, baseline.linkedTargetIndices,
                    baseline.retainedTargetIndices, baseline.surface, baseline.start,
                    baseline.end, inputs.baselinePairs);
        } else {
            baselineInput = AnchoredTargetSpan.Baseline.preserved(recorded.status,
                    recorded.reason, new int[0], new int[0], recorded.surface,
                    recorded.start, recorded.end, recorded.pairs);
        }

        AnchoredTargetSpan.Result anchored = AnchoredTargetSpan.apply(mt, sourceTokens,
                targetTokens, inputs.similarity, inputs.sourceBpeToWord,
                inputs.targetBpeToWord, inputs.baselinePairs,
                inputs.selectedSourceIndices, baselineInput, inputs.sourceWordCount);

        boolean ok = "OK".equals(anchored.candidate.status);
        return new Outcome(anchored.candidate.status, anchored.candidate.reason, null,
                ok ? anchored.candidate.surface : null,
                ok ? anchored.candidate.start : 0,
                ok ? anchored.candidate.end : 0,
                anchored.candidatePairs, anchored.attempted, anchored.changedPrimary,
                anchored.proposedPairs, anchored.eligibleEdges, anchored.admittedEdges,
                anchored.anchoredComponent, anchored.rejectedProposals);
    }
}
