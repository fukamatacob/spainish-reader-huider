package net.awkay.spanishreader.diagnostic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * R01 regression tests for the actual anchored error route.
 *
 * <p>{@link Pipeline} performs no anchored decision of its own: it builds
 * {@link AnchoredCandidateRouting.Inputs} from the single SimAlign pass and
 * copies the {@link AnchoredCandidateRouting.Outcome} into its candidate. These
 * tests drive exactly that production route, so a deviation in how the pipeline
 * preserves SimAlign ABSTAIN, SimAlign ERROR, a missing alignment, or an
 * anchored invariant violation cannot hide behind a test-only reimplementation.
 *
 * <p>Pure JVM: no Android API, no JNI, no ONNX Runtime, no model.
 */
final class AnchoredPipelineRouteTests {

    private static int passed;
    private static int failed;

    public static void main(String[] args) {
        simalignAbstainWithPairs();
        simalignErrorPreserved();
        missingAlignmentIsNotInventedAbstain();
        okNoProposalsIsStillAttempted();
        invariantViolationSurfaces();
        routingSelectsTheAnchoredCandidate();
        intermediatesReleasedAfterCase();
        // R07 export-contract preservation is verified from the device export:
        // the result carrier is nested inside the Android-only Pipeline and is
        // not re-implemented on the JVM just to be tested.
        System.out.println();
        System.out.println("passed " + passed + ", failed " + failed);
        if (failed > 0) System.exit(1);
    }

    // ------------------------------------------------------------------
    // Fixtures
    // ------------------------------------------------------------------

    private static List<AnchoredTargetSpan.Token> tokens(String... surfaces) {
        List<AnchoredTargetSpan.Token> out = new ArrayList<>();
        int offset = 0;
        for (int index = 0; index < surfaces.length; index++) {
            String surface = surfaces[index];
            int start = offset;
            offset += surface.length();
            out.add(new AnchoredTargetSpan.Token(index, surface, start, offset,
                    Tokenizer.isLexical(surface)));
            offset += 1;
        }
        return out;
    }

    private static String text(List<AnchoredTargetSpan.Token> tokens) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < tokens.size(); i++) {
            if (i > 0) builder.append(' ');
            builder.append(tokens.get(i).surface);
        }
        return builder.toString();
    }

    private static int[] identityMap(int count) {
        int[] map = new int[count];
        for (int i = 0; i < count; i++) map[i] = i;
        return map;
    }

    private static double[][] sim(int sourceCount, int targetCount, double[]... maxima) {
        double[][] matrix = new double[sourceCount][targetCount];
        for (double[] row : matrix) Arrays.fill(row, 0.5);
        for (double[] cell : maxima) matrix[(int) cell[0]][(int) cell[1]] = cell[2];
        return matrix;
    }

    /** A baseline produced through the production extraction method. */
    private static SimAlign.Extraction okBaseline(String mt,
                                                 List<AnchoredTargetSpan.Token> targetTokens,
                                                 int[][] pairs, int sourceCount,
                                                 int[] selected) {
        return SimAlign.extractTargetSpan(mt, nativeTokens(targetTokens), pairs, sourceCount,
                selected);
    }

    private static List<Tokenizer.Token> nativeTokens(List<AnchoredTargetSpan.Token> tokens) {
        List<Tokenizer.Token> out = new ArrayList<>(tokens.size());
        for (AnchoredTargetSpan.Token token : tokens) {
            out.add(new Tokenizer.Token(token.index, token.surface, token.surface,
                    token.start, token.end, token.lexical));
        }
        return out;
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

    private static void checkEquals(String label, Object expected, Object actual) {
        boolean equal = expected == null ? actual == null : expected.equals(actual);
        check(label, equal, "expected " + expected + " but was " + actual);
    }

    private static String edgesJson(int[][] edges) {
        if (edges == null) return "null";
        List<String> parts = new ArrayList<>();
        for (int[] edge : edges) parts.add("[" + edge[0] + "," + edge[1] + "]");
        return "[" + String.join(",", parts) + "]";
    }

    private static void checkEdges(String label, int[][] expected, int[][] actual) {
        String left = edgesJson(expected);
        String right = edgesJson(actual);
        check(label, left.equals(right), "expected " + left + " but was " + right);
    }

    // ------------------------------------------------------------------
    // R01.1 SimAlign ABSTAIN that still has pairs
    // ------------------------------------------------------------------

    /**
     * A SimAlign baseline can abstain on lexical grounds while its BPE pair set
     * is populated. The anchored candidate must carry that status, reason and pair
     * set through unchanged and must not be attempted.
     */
    static void simalignAbstainWithPairs() {
        List<AnchoredTargetSpan.Token> target = tokens("uno", "tres");
        List<String> surfaces = new ArrayList<>();
        for (AnchoredTargetSpan.Token token : target) surfaces.add(token.surface);
        // A gap: linked targets 0 and 2 over three words.
        List<AnchoredTargetSpan.Token> three = tokens("uno", "dos", "tres");
        int[][] pairs = {{0, 0}, {0, 2}};
        SimAlign.Extraction baseline = okBaseline(text(three), three, pairs, 1,
                new int[]{0});
        checkEquals("fixture baseline really abstains",
                TargetSpanExtraction.STATUS_ABSTAIN, baseline.status);
        checkEquals("fixture abstention is the gap reason",
                TargetSpanExtraction.REASON_DISCONTIGUOUS, baseline.reason);
        check("fixture still carries pairs", pairs.length == 2, "fixture drift");

        AnchoredCandidateRouting.Inputs inputs = new AnchoredCandidateRouting.Inputs(
                new int[]{0}, 1, pairs, baseline, sim(1, 3),
                identityMap(1), identityMap(3));
        AnchoredCandidateRouting.RecordedCandidate recorded =
                new AnchoredCandidateRouting.RecordedCandidate("ABSTAIN", baseline.reason,
                        null, null, 0, 0, pairs);
        AnchoredCandidateRouting.Outcome outcome = AnchoredCandidateRouting.compute(
                text(three), tokens("x"), three, inputs, recorded);

        checkEquals("ABSTAIN status preserved", "ABSTAIN", outcome.status);
        checkEquals("ABSTAIN reason preserved", baseline.reason, outcome.reason);
        checkEquals("ABSTAIN attempted flag is false", false, outcome.attempted);
        checkEdges("ABSTAIN pair set preserved", pairs, outcome.pairs);
        checkEquals("ABSTAIN produces no proposals", 0, outcome.proposed.length);
        checkEquals("ABSTAIN produces no eligible edges", 0, outcome.eligible.length);
        checkEquals("ABSTAIN produces no admitted edges", 0, outcome.admitted.length);
        check("no Recovery audit was produced for a non-OK baseline",
                outcome.rejected.isEmpty(), "unexpected rejected proposals");
    }

    // ------------------------------------------------------------------
    // R01.2 SimAlign ERROR
    // ------------------------------------------------------------------

    static void simalignErrorPreserved() {
        String message = "IllegalStateException: synthetic ONNX failure";
        List<AnchoredTargetSpan.Token> target = tokens("hola");
        AnchoredCandidateRouting.RecordedCandidate recorded =
                new AnchoredCandidateRouting.RecordedCandidate("ERROR", null, message,
                        null, 0, 0, new int[0][]);
        AnchoredCandidateRouting.Outcome outcome = AnchoredCandidateRouting.compute(
                text(target), tokens("x"), target, null, recorded);

        checkEquals("ERROR status preserved", "ERROR", outcome.status);
        checkEquals("ERROR message preserved", message, outcome.error);
        checkEquals("ERROR attempted flag is false", false, outcome.attempted);
        checkEquals("ERROR yields no pairs", 0, outcome.pairs.length);
        checkEquals("ERROR produces no proposals", 0, outcome.proposed.length);
    }

    // ------------------------------------------------------------------
    // R01.3 Missing alignment must not become an invented ABSTAIN
    // ------------------------------------------------------------------

    static void missingAlignmentIsNotInventedAbstain() {
        List<AnchoredTargetSpan.Token> target = tokens("hola", "mundo");

        // Case A: the baseline errored before aligning.
        AnchoredCandidateRouting.RecordedCandidate errored =
                new AnchoredCandidateRouting.RecordedCandidate("ERROR", null,
                        "OrtException: graph optimized away", null, 0, 0, new int[0][]);
        AnchoredCandidateRouting.Outcome fromError = AnchoredCandidateRouting.compute(
                text(target), tokens("x", "y"), target, null, errored);
        checkEquals("missing alignment keeps the ERROR status", "ERROR", fromError.status);
        checkEquals("missing alignment keeps the ERROR message",
                "OrtException: graph optimized away", fromError.error);

        // Case B: the baseline abstained for a source-selection reason.
        AnchoredCandidateRouting.RecordedCandidate abstained =
                new AnchoredCandidateRouting.RecordedCandidate("ABSTAIN",
                        "NO_SOURCE_TOKEN_OVERLAP", null, null, 0, 0, new int[0][]);
        AnchoredCandidateRouting.Outcome fromAbstain = AnchoredCandidateRouting.compute(
                text(target), tokens("x", "y"), target, null, abstained);
        checkEquals("missing alignment keeps the ABSTAIN reason",
                "NO_SOURCE_TOKEN_OVERLAP", fromAbstain.reason);
        check("missing alignment is not replaced by a generic abstention",
                !"NO_SIMILARITY_EVIDENCE".equals(fromAbstain.reason),
                "an invented reason replaced the recorded one");
        checkEquals("missing alignment is not attempted", false, fromAbstain.attempted);

        // Case C: no baseline candidate at all.
        AnchoredCandidateRouting.Outcome none = AnchoredCandidateRouting.compute(
                text(target), tokens("x", "y"), target, null, null);
        checkEquals("absent baseline is an explicit error", "ERROR", none.status);
    }

    // ------------------------------------------------------------------
    // R01.4 OK baseline with no proposals
    // ------------------------------------------------------------------

    static void okNoProposalsIsStillAttempted() {
        List<AnchoredTargetSpan.Token> target = tokens("hola");
        int[][] pairs = {{0, 0}};
        SimAlign.Extraction baseline = okBaseline(text(target), target, pairs, 1,
                new int[]{0});
        checkEquals("fixture baseline is OK", "OK", baseline.status);
        AnchoredCandidateRouting.Inputs inputs = new AnchoredCandidateRouting.Inputs(
                new int[]{0}, 1, pairs, baseline, sim(1, 1), identityMap(1), identityMap(1));
        AnchoredCandidateRouting.RecordedCandidate recorded =
                new AnchoredCandidateRouting.RecordedCandidate("OK", null, null,
                        baseline.surface, baseline.start, baseline.end, pairs);
        AnchoredCandidateRouting.Outcome outcome = AnchoredCandidateRouting.compute(
                text(target), tokens("x"), target, inputs, recorded);
        checkEquals("OK baseline is attempted", true, outcome.attempted);
        checkEquals("OK baseline candidate stays OK", "OK", outcome.status);
        checkEquals("OK baseline keeps its pair", 1, outcome.pairs.length);
    }

    // ------------------------------------------------------------------
    // R01.5 Anchored invariant violation
    // ------------------------------------------------------------------

    static void invariantViolationSurfaces() {
        // Under the frozen anchored filter a self-consistent OK baseline cannot
        // produce a non-OK candidate: the component is always consecutive in
        // lexical order and the original pairs already extract OK. The invariant
        // is therefore a defensive guard. What must be proved is that a degraded
        // outcome is *raised*, never silently returned as ABSTAIN.
        List<AnchoredTargetSpan.Token> target = tokens("a", "b", "c");
        // A forged OK baseline whose retained set is discontiguous. The real
        // extractor cannot emit this, which is exactly why the guard exists.
        AnchoredTargetSpan.Baseline forged = AnchoredTargetSpan.Baseline.ok("a c", 0, 5,
                new int[]{0, 2});
        boolean raised = false;
        String message = null;
        try {
            AnchoredTargetSpan.apply(text(target), tokens("x", "y", "z"), target,
                    sim(3, 3), identityMap(3), identityMap(3), new int[][]{{0, 0}, {0, 2}},
                    new int[]{0}, forged, 3);
        } catch (AnchoredTargetSpan.InvariantViolation violation) {
            raised = true;
            message = "InvariantViolation: " + violation.getMessage();
        } catch (AnchoredTargetSpan.EvidenceError rejected) {
            raised = true;
            message = "EvidenceError: " + rejected.getMessage();
        } catch (Throwable other) {
            message = other.getClass().getSimpleName() + ": " + other.getMessage();
        }
        check("a degraded OK baseline is rejected, never silently abstained",
                raised, "returned normally with " + message);
        check("the rejection is explicit and named",
                message != null && (message.contains("InvariantViolation")
                        || message.contains("EvidenceError")),
                "message was " + message);

        // The invariant type itself must remain a distinct, catchable blocker so
        // Pipeline can tell it apart from an ordinary malformed-input rejection.
        check("InvariantViolation is a distinct IllegalStateException",
                IllegalStateException.class.isAssignableFrom(
                        AnchoredTargetSpan.InvariantViolation.class)
                        && !AnchoredTargetSpan.EvidenceError.class
                                .isAssignableFrom(AnchoredTargetSpan.InvariantViolation.class),
                "wrong hierarchy");
    }

    // ------------------------------------------------------------------
    // R04 candidate routing
    // ------------------------------------------------------------------

    static void routingSelectsTheAnchoredCandidate() {
        // R04: the pure decision lives on Config; Pipeline maps it onto slots.
        checkEquals("A evaluates the native candidate",
                Config.EvaluatedCandidate.NATIVE, Config.A.evaluatedCandidate());
        checkEquals("B-INT8 evaluates the SimAlign baseline",
                Config.EvaluatedCandidate.SIMALIGN, Config.B_INT8.evaluatedCandidate());
        checkEquals("B-FP32 evaluates the SimAlign baseline",
                Config.EvaluatedCandidate.SIMALIGN, Config.B_FP32.evaluatedCandidate());
        checkEquals("B-INT8-ANCHORED evaluates the anchored candidate even when B is OK",
                Config.EvaluatedCandidate.ANCHORED,
                Config.B_INT8_ANCHORED.evaluatedCandidate());
        checkEquals("anchored label is distinct from the SimAlign baseline label",
                "B-ANCHORED", Config.B_INT8_ANCHORED.evaluatedCandidateLabel());
        check("the anchored and baseline labels differ",
                !Config.B_INT8_ANCHORED.evaluatedCandidateLabel()
                        .equals(Config.B_INT8.evaluatedCandidateLabel()),
                "labels collide");
        checkEquals("A label unchanged", "A", Config.A.evaluatedCandidateLabel());
        checkEquals("B-INT8 label unchanged", "B", Config.B_INT8.evaluatedCandidateLabel());
        checkEquals("B-FP32 label unchanged", "C", Config.B_FP32.evaluatedCandidateLabel());
        checkEquals("the experimental mode is flagged", true,
                Config.B_INT8_ANCHORED.experimental());
        checkEquals("accepted modes are not experimental", false,
                Config.B_INT8.experimental());
        checkEquals("the anchored mode shares the INT8 asset",
                Config.B_INT8.onnxAsset, Config.B_INT8_ANCHORED.onnxAsset);
        checkEquals("the anchored mode uses the accepted INT8 hash",
                "41c0e6ffd8386b746c900a971f04b172b64b922e503e6bfaf19d0a35ebc2594c",
                Config.B_INT8_ANCHORED.onnxSha256);
        checkEquals("the anchored mode is never the default",
                Config.A, Config.fromLabel("A"));
        checkEquals("an unknown label does not select the anchored mode",
                Config.A, Config.fromLabel("not-a-mode"));
        check("the accepted modes keep their frozen order",
                Arrays.equals(new Config[]{Config.A, Config.B_INT8, Config.B_FP32},
                        Config.accepted()),
                "order or membership changed: " + Arrays.toString(Config.accepted()));
    }

    // ------------------------------------------------------------------
    // R07 export contract and error isolation
    // ------------------------------------------------------------------

    // ------------------------------------------------------------------
    // R02 no heavy intermediate outlives the case
    // ------------------------------------------------------------------

    static void intermediatesReleasedAfterCase() {
        List<AnchoredTargetSpan.Token> target = tokens("hola");
        int[][] pairs = {{0, 0}};
        SimAlign.Extraction baseline = okBaseline(text(target), target, pairs, 1,
                new int[]{0});
        AnchoredCandidateRouting.Inputs inputs = new AnchoredCandidateRouting.Inputs(
                new int[]{0}, 1, pairs, baseline, sim(1, 1), identityMap(1), identityMap(1));
        checkEquals("intermediates are present before the case ends", false, inputs.released());
        AnchoredCandidateRouting.compute(text(target), tokens("x"), target, inputs, null);
        inputs.release();
        checkEquals("intermediates are released after the case", true, inputs.released());
        checkEquals("similarity is dropped", null, inputs.similarity);
        checkEquals("source map is dropped", null, inputs.sourceBpeToWord);
        checkEquals("target map is dropped", null, inputs.targetBpeToWord);
        check("the decision-bearing baseline survives the release",
                inputs.baseline == baseline, "baseline was released");
    }
}
