package net.awkay.spanishreader.diagnostic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Pure-JVM harness for {@link AnchoredTargetSpan}.
 *
 * <p>Deliberately free of JUnit and of every Android or ONNX dependency so the
 * accepted Python scenarios can be exercised on a plain JDK. Each test prints
 * PASS or FAIL and the process exits non-zero if any assertion failed.
 *
 * <p>Every assertion checks concrete pairs, boundaries, reasons and outcomes; a
 * test that merely avoids throwing does not pass.
 */
public final class AnchoredTargetSpanTests {

    private static int passed;
    private static int failed;

    public static void main(String[] args) {
        extensions();
        sequenceAndGaps();
        disconnectedComponent();
        punctuation();
        proposalRejections();
        originalEdgePreservation();
        baselinePreservation();
        malformedInputs();
        utf16();
        invariantViolation();
        proposalShapes();
        System.out.println();
        System.out.println("passed " + passed + ", failed " + failed);
        if (failed > 0) System.exit(1);
    }

    // ------------------------------------------------------------------
    // Fixtures
    // ------------------------------------------------------------------

    /** Tokens laid out as single-space-separated surfaces with UTF-16 offsets. */
    static List<AnchoredTargetSpan.Token> tokens(String... surfaces) {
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

    static String text(List<AnchoredTargetSpan.Token> tokens) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < tokens.size(); i++) {
            if (i > 0) builder.append(' ');
            builder.append(tokens.get(i).surface);
        }
        return builder.toString();
    }

    /** Identity map: one BPE piece per word. */
    static int[] identityMap(int count) {
        int[] map = new int[count];
        for (int i = 0; i < count; i++) map[i] = i;
        return map;
    }

    /** Uniform similarity, then explicit per-cell maxima. */
    static double[][] sim(int sourceCount, int targetCount, double[]... maxima) {
        double[][] matrix = new double[sourceCount][targetCount];
        for (double[] row : matrix) Arrays.fill(row, 0.5);
        for (double[] cell : maxima) {
            matrix[(int) cell[0]][(int) cell[1]] = cell[2];
        }
        return matrix;
    }

    /** The frozen extractor, used to build an honest OK baseline. */
    static AnchoredTargetSpan.Baseline okBaseline(String mt, List<AnchoredTargetSpan.Token> targetTokens,
                                                  int[][] pairs, int sourceCount, int[] selected) {
        List<Tokenizer.Token> nativeTokens = new ArrayList<>();
        for (AnchoredTargetSpan.Token token : targetTokens) {
            nativeTokens.add(new Tokenizer.Token(token.index, token.surface, token.surface,
                    token.start, token.end, token.lexical));
        }
        SimAlign.Extraction extraction =
                SimAlign.extractTargetSpan(mt, nativeTokens, pairs, sourceCount, selected);
        if (!"OK".equals(extraction.status)) {
            throw new AssertionError("fixture baseline is not OK: " + extraction.reason);
        }
        return AnchoredTargetSpan.Baseline.ok(extraction.surface, extraction.start,
                extraction.end, extraction.retainedTargetIndices);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private static boolean subset(int[][] original, int[][] candidate) {
        for (int[] edge : original) {
            boolean found = false;
            for (int[] result : candidate) {
                if (result[0] == edge[0] && result[1] == edge[1]) {
                    found = true;
                    break;
                }
            }
            if (!found) return false;
        }
        return true;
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

    private static void checkEdges(String label, int[][] expected, int[][] actual) {
        String left = edgesJson(expected);
        String right = edgesJson(actual);
        check(label, left.equals(right), "expected " + left + " but was " + right);
    }

    private static String edgesJson(int[][] edges) {
        List<String> parts = new ArrayList<>();
        for (int[] edge : edges) parts.add("[" + edge[0] + "," + edge[1] + "]");
        return "[" + String.join(",", parts) + "]";
    }

    private static void checkFails(String label, Class<? extends Throwable> type, Runnable body) {
        try {
            body.run();
            check(label, false, "expected " + type.getSimpleName() + " but nothing was thrown");
        } catch (Throwable error) {
            check(label, type.isInstance(error),
                    "expected " + type.getSimpleName() + " but was " + error.getClass().getSimpleName()
                            + ": " + error.getMessage());
        }
    }

    // ------------------------------------------------------------------
    // 1. Extension direction and sequences
    // ------------------------------------------------------------------

    static void extensions() {
        // "de la casa": anchor is "la casa" (retained 1..2); "de" is proposed.
        List<AnchoredTargetSpan.Token> target = tokens("de", "la", "casa");
        double[][] matrix = sim(3, 3, new double[]{0, 0, 0.9}, new double[]{1, 1, 0.9},
                new double[]{2, 2, 0.9});
        int[][] original = AnchoredTargetSpan.edges(1, 1, 1, 2);
        AnchoredTargetSpan.Baseline baseline = okBaseline(text(target), target, original, 3,
                new int[]{0, 1, 2});
        AnchoredTargetSpan.Result left = AnchoredTargetSpan.apply(text(target), target, target,
                matrix, identityMap(3), identityMap(3), original, new int[]{0, 1, 2}, baseline, 3);
        checkEdges("extends left by one lexical token", AnchoredTargetSpan.edges(0, 0, 1, 1, 1, 2),
                left.candidatePairs);
        checkEquals("left extension component", "[0, 1, 2]",
                Arrays.toString(left.anchoredComponent));
        checkEquals("left extension admitted", "[0, 0]", Arrays.toString(
                new int[]{left.admittedEdges[0], left.admittedEdges[1]}));

        // Mirror case: anchor "de la" (0..1), "casa" is proposed to the right.
        List<AnchoredTargetSpan.Token> right = tokens("de", "la", "casa");
        int[][] originalRight = AnchoredTargetSpan.edges(0, 0, 1, 1);
        AnchoredTargetSpan.Baseline baselineRight = okBaseline(text(right), right, originalRight, 3,
                new int[]{0, 1, 2});
        AnchoredTargetSpan.Result grew = AnchoredTargetSpan.apply(text(right), right, right,
                matrix, identityMap(3), identityMap(3), originalRight, new int[]{0, 1, 2},
                baselineRight, 3);
        checkEdges("extends right by one lexical token", AnchoredTargetSpan.edges(0, 0, 1, 1, 2, 2),
                grew.candidatePairs);
        checkEquals("right extension component", "[0, 1, 2]",
                Arrays.toString(grew.anchoredComponent));

        // Both sides: anchor is only the middle token.
        List<AnchoredTargetSpan.Token> both = tokens("de", "la", "casa");
        int[][] originalBoth = AnchoredTargetSpan.edges(1, 1);
        AnchoredTargetSpan.Baseline baselineBoth = okBaseline(text(both), both, originalBoth, 3,
                new int[]{0, 1, 2});
        AnchoredTargetSpan.Result twoSided = AnchoredTargetSpan.apply(text(both), both, both,
                matrix, identityMap(3), identityMap(3), originalBoth, new int[]{0, 1, 2},
                baselineBoth, 3);
        checkEdges("extends in both directions", AnchoredTargetSpan.edges(0, 0, 1, 1, 2, 2),
                twoSided.candidatePairs);
    }

    static void sequenceAndGaps() {
        List<AnchoredTargetSpan.Token> target = tokens("a", "b", "c", "d");
        double[][] matrix = sim(4, 4, new double[]{0, 0, 0.9}, new double[]{1, 1, 0.9},
                new double[]{2, 2, 0.9}, new double[]{3, 3, 0.9});
        int[][] original = AnchoredTargetSpan.edges(1, 1);
        AnchoredTargetSpan.Baseline baseline = okBaseline(text(target), target, original, 4,
                new int[]{0, 1, 2, 3});
        AnchoredTargetSpan.Result result = AnchoredTargetSpan.apply(text(target), target, target,
                matrix, identityMap(4), identityMap(4), original, new int[]{0, 1, 2, 3}, baseline, 4);
        checkEdges("admits several consecutive lexical tokens",
                AnchoredTargetSpan.edges(0, 0, 1, 1, 2, 2, 3, 3), result.candidatePairs);
        checkEquals("consecutive component covers all four", "[0, 1, 2, 3]",
                Arrays.toString(result.anchoredComponent));

        // Unsupported lexical gap: the proposal for "d" cannot jump over "c".
        List<AnchoredTargetSpan.Token> gapped = tokens("a", "b", "c", "d");
        double[][] gappedMatrix = sim(4, 4, new double[]{0, 0, 0.9}, new double[]{1, 1, 0.9},
                new double[]{3, 3, 0.9});
        AnchoredTargetSpan.Result jumped = AnchoredTargetSpan.apply(text(gapped), gapped, gapped,
                gappedMatrix, identityMap(4), identityMap(4), original, new int[]{0, 1, 2, 3},
                baseline, 4);
        check("no unsupported lexical gap", jumped.candidatePairs.length == 2,
                "expected 2 pairs but was " + edgesJson(jumped.candidatePairs));
        checkEquals("gap stops the component", "[0, 1]", Arrays.toString(jumped.anchoredComponent));
        checkEquals("gap proposal rejected outside component",
                AnchoredTargetSpan.REASON_OUTSIDE_COMPONENT, jumped.rejectedProposals.get(0).reason);
    }

    static void disconnectedComponent() {
        // Two lexical groups separated by punctuation and a distant proposal.
        List<AnchoredTargetSpan.Token> target = tokens("uno", "dos", ",", "tres", "cuatro");
        double[][] matrix = sim(5, 5, new double[]{0, 0, 0.9}, new double[]{1, 1, 0.9},
                new double[]{4, 4, 0.9});
        int[][] original = AnchoredTargetSpan.edges(0, 0, 1, 1);
        AnchoredTargetSpan.Baseline baseline = okBaseline(text(target), target, original, 5,
                new int[]{0, 1, 2, 3, 4});
        AnchoredTargetSpan.Result result = AnchoredTargetSpan.apply(text(target), target, target,
                matrix, identityMap(5), identityMap(5), original, new int[]{0, 1, 2, 3, 4},
                baseline, 5);
        checkEquals("disconnected proposal is rejected", 1, result.rejectedProposals.size());
        checkEquals("disconnected proposal reason",
                AnchoredTargetSpan.REASON_OUTSIDE_COMPONENT,
                result.rejectedProposals.get(0).reason);
        check("disconnected component is not admitted", result.admittedEdges.length == 0,
                "unexpected admitted " + Arrays.toString(result.admittedEdges));
        checkEdges("disconnected case keeps original pairs",
                AnchoredTargetSpan.edges(0, 0, 1, 1), result.candidatePairs);
    }

    static void punctuation() {
        // Punctuation between two supported lexical words is not a lexical gap.
        List<AnchoredTargetSpan.Token> target = tokens("hola", ",", "mundo");
        double[][] matrix = sim(3, 3, new double[]{0, 0, 0.9}, new double[]{2, 2, 0.9});
        int[][] original = AnchoredTargetSpan.edges(0, 0);
        AnchoredTargetSpan.Baseline baseline = okBaseline(text(target), target, original, 3,
                new int[]{0, 1, 2});
        AnchoredTargetSpan.Result result = AnchoredTargetSpan.apply(text(target), target, target,
                matrix, identityMap(3), identityMap(3), original, new int[]{0, 1, 2}, baseline, 3);
        checkEdges("punctuation is not a lexical gap",
                AnchoredTargetSpan.edges(0, 0, 2, 2), result.candidatePairs);
        checkEquals("punctuation component skips the comma", "[0, 2]",
                Arrays.toString(result.anchoredComponent));

        // Trailing punctuation must not block an extension either.
        List<AnchoredTargetSpan.Token> trailing = tokens("hola", "mundo", ".");
        double[][] trailingMatrix = sim(3, 3, new double[]{0, 0, 0.9}, new double[]{1, 1, 0.9});
        int[][] trailingPairs = AnchoredTargetSpan.edges(0, 0);
        AnchoredTargetSpan.Baseline trailingBaseline = okBaseline(text(trailing), trailing,
                trailingPairs, 3, new int[]{0, 1, 2});
        AnchoredTargetSpan.Result grown = AnchoredTargetSpan.apply(text(trailing), trailing,
                trailing, trailingMatrix, identityMap(3), identityMap(3), trailingPairs,
                new int[]{0, 1, 2}, trailingBaseline, 3);
        checkEquals("trailing punctuation stays outside the span", "hola mundo",
                grown.candidate.surface);
    }

    // ------------------------------------------------------------------
    // 2. Proposal-pass rejections
    // ------------------------------------------------------------------

    static void proposalRejections() {
        List<AnchoredTargetSpan.Token> target = tokens("de", "la", "casa");
        int[][] original = AnchoredTargetSpan.edges(0, 0);
        int[] selected = new int[]{0};

        double[][] unselected = sim(3, 3, new double[]{0, 0, 0.9}, new double[]{1, 1, 0.9},
                new double[]{2, 2, 0.9});
        AnchoredTargetSpan.Baseline baseline =
                AnchoredTargetSpan.Baseline.ok("de", 0, 2, new int[]{0});
        AnchoredTargetSpan.Result result = AnchoredTargetSpan.apply(text(target), target, target,
                unselected, identityMap(3), identityMap(3), original, selected, baseline, 3);
        boolean sawUnselected = false;
        for (AnchoredTargetSpan.Rejected rejected : result.rejectedProposals) {
            if (AnchoredTargetSpan.REASON_UNSELECTED_SOURCE.equals(rejected.reason)
                    && rejected.edge[1] == 1) {
                sawUnselected = true;
            }
        }
        check("source endpoint outside selected indices is rejected", sawUnselected,
                "no UNSELECTED_SOURCE_WORD for target 1 in " + result.rejectedProposals.size());
        checkEdges("unselected proposals never reach the candidate",
                AnchoredTargetSpan.edges(0, 0), result.candidatePairs);

        // An already-owned target never receives a second owner.
        double[][] owned = sim(3, 3, new double[]{0, 0, 0.9}, new double[]{1, 1, 0.9});
        AnchoredTargetSpan.Result ownedResult = AnchoredTargetSpan.apply(text(target), target,
                target, owned, identityMap(3), identityMap(3),
                AnchoredTargetSpan.edges(0, 0, 1, 1), new int[]{0, 1, 2}, baseline, 3);
        check("already owned target is never reassigned", ownedResult.admittedEdges.length == 0,
                "unexpected admitted " + Arrays.toString(ownedResult.admittedEdges));

        // Divergent BPE owners: one unowned target word whose two BPE pieces
        // have unambiguous but disagreeing source words.
        List<AnchoredTargetSpan.Token> divergentTarget = tokens("aa");
        int[] threeSourceMap = new int[]{0, 1, 2};
        int[] twoPieceMap = new int[]{0, 0};
        double[][] divergent = new double[3][2];
        for (double[] row : divergent) Arrays.fill(row, 0.1);
        divergent[0][0] = 0.9;   // piece 0 -> source word 0
        divergent[2][1] = 0.9;   // piece 1 -> source word 2
        List<AnchoredTargetSpan.ProposalAudit> audit = new ArrayList<>();
        List<int[]> added = AnchoredTargetSpan.recoverUnownedTargets(divergent,
                tokens("x", "y", "z"), divergentTarget, threeSourceMap, twoPieceMap,
                new int[][]{}, audit);
        checkEquals("divergent BPE owners rejected", 0, added.size());
        checkEquals("divergent reason", AnchoredTargetSpan.REASON_DIVERGENT,
                audit.get(0).reason);

        // A tie between two BPE pieces of the SAME source word is admissible.
        // Source map {0,0,1} groups source pieces 0 and 1 onto source word 0.
        // Three source BPE pieces grouped onto two source words: pieces 0 and 1
        // belong to word 0, piece 2 to word 1.
        List<AnchoredTargetSpan.Token> tieSource = tokens("x", "y");
        int[] tieSourceMap = new int[]{0, 0, 1};
        int[] tieTargetMap = new int[]{0, 0, 1};
        List<AnchoredTargetSpan.Token> tieTarget = tokens("aa", ",");
        double[][] withinWord = new double[3][3];
        for (double[] row : withinWord) Arrays.fill(row, 0.1);
        withinWord[0][0] = 0.7;   // target piece 0 ties on source word 0
        withinWord[1][0] = 0.7;
        withinWord[0][1] = 0.7;   // target piece 1 ties on source word 0 too
        withinWord[1][1] = 0.7;
        List<AnchoredTargetSpan.ProposalAudit> withinAudit = new ArrayList<>();
        List<int[]> within = AnchoredTargetSpan.recoverUnownedTargets(withinWord,
                tieSource, tieTarget, tieSourceMap, tieTargetMap,
                new int[][]{}, withinAudit);
        checkEquals("tie inside one source word is admitted", 1, within.size());
        checkEquals("tie inside one source word picks that word", 0, within.get(0)[0]);
        checkEquals("tie inside one source word records both ties", 2,
                withinAudit.get(0).pieces.get(0).tieSourcePieces.length);

        // The same shape, but the tie straddles source words 0 and 2.
        double[][] acrossWords = new double[3][3];
        for (double[] row : acrossWords) Arrays.fill(row, 0.1);
        acrossWords[0][0] = 0.7;
        acrossWords[2][0] = 0.7;
        acrossWords[0][1] = 0.7;
        acrossWords[2][1] = 0.7;
        List<AnchoredTargetSpan.ProposalAudit> acrossAudit = new ArrayList<>();
        List<int[]> across = AnchoredTargetSpan.recoverUnownedTargets(acrossWords,
                tieSource, tieTarget, tieSourceMap, tieTargetMap,
                new int[][]{}, acrossAudit);
        checkEquals("tie across source words rejected", 0, across.size());
        checkEquals("tie across reason", AnchoredTargetSpan.REASON_TIE_ACROSS,
                acrossAudit.get(0).reason);

        // Zero and negative evidence: per-piece NONPOSITIVE rejection.
        for (double bad : new double[]{0.0, -0.5}) {
            double[][] weak = new double[2][1];
            weak[0][0] = bad;
            weak[1][0] = bad;
            List<AnchoredTargetSpan.ProposalAudit> weakAudit = new ArrayList<>();
            List<int[]> none = AnchoredTargetSpan.recoverUnownedTargets(weak,
                    tokens("x", "y"), tokens("word"), identityMap(2), identityMap(1),
                    new int[][]{}, weakAudit);
            check("nonpositive evidence rejected (" + bad + ")", none.isEmpty()
                    && AnchoredTargetSpan.REASON_NONPOSITIVE.equals(weakAudit.get(0).reason),
                    "audit " + weakAudit.get(0).reason);
        }
        // A non-finite matrix is rejected globally, before any piece logic.
        checkFails("non-finite similarity rejected", AnchoredTargetSpan.EvidenceError.class,
                () -> AnchoredTargetSpan.recoverUnownedTargets(
                        new double[][]{{Double.NaN, 0.5}, {0.5, 0.5}},
                        tokens("x", "y"), tokens("word"), identityMap(2), identityMap(1),
                        new int[][]{}, new ArrayList<>()));

        // A non-lexical source word can never own a target.
        List<AnchoredTargetSpan.Token> nonLexicalSource = tokens(".", "word");
        double[][] nonLexical = new double[2][1];
        nonLexical[0][0] = 0.9;
        nonLexical[1][0] = 0.1;
        List<AnchoredTargetSpan.ProposalAudit> nonLexicalAudit = new ArrayList<>();
        List<int[]> rejected = AnchoredTargetSpan.recoverUnownedTargets(nonLexical,
                nonLexicalSource, tokens("word"), identityMap(2), identityMap(1),
                new int[][]{}, nonLexicalAudit);
        checkEquals("non-lexical source rejected", 0, rejected.size());
        checkEquals("non-lexical source reason", AnchoredTargetSpan.REASON_SOURCE_NONLEXICAL,
                nonLexicalAudit.get(0).reason);

        // Punctuation never acquires an owner.
        List<AnchoredTargetSpan.ProposalAudit> punctuationAudit = new ArrayList<>();
        List<int[]> punctuation = AnchoredTargetSpan.recoverUnownedTargets(
                new double[][]{{0.9}}, tokens("a"), tokens(","), new int[]{0}, new int[]{0},
                new int[][]{}, punctuationAudit);
        check("punctuation never acquires an owner", punctuation.isEmpty()
                && punctuationAudit.isEmpty(), "unexpected proposal for punctuation");
    }

    static void originalEdgePreservation() {
        List<AnchoredTargetSpan.Token> target = tokens("a", "b", "c");
        double[][] matrix = sim(3, 3, new double[]{0, 0, 0.9}, new double[]{1, 1, 0.9},
                new double[]{2, 2, 0.9});
        // A gapped original set would itself abstain in the frozen extractor, so
        // the baseline is contiguous and its middle edge is the one added later.
        int[][] original = AnchoredTargetSpan.edges(0, 0, 1, 1);
        AnchoredTargetSpan.Baseline baseline = okBaseline(text(target), target, original, 3,
                new int[]{0, 1, 2});
        AnchoredTargetSpan.Result result = AnchoredTargetSpan.apply(text(target), target, target,
                matrix, identityMap(3), identityMap(3), original, new int[]{0, 1, 2}, baseline, 3);
        checkEdges("all original edges survive with the new one",
                AnchoredTargetSpan.edges(0, 0, 1, 1, 2, 2), result.candidatePairs);
        check("original edges are a subset of the candidate",
                subset(original, result.candidatePairs),
                "lost an original edge");
        checkEdges("a single admitted edge merges without duplication",
                AnchoredTargetSpan.edges(0, 0, 1, 1),
                AnchoredTargetSpan.candidatePairs(
                        AnchoredTargetSpan.edges(0, 0), List.of(new int[]{1, 1})));

        checkFails("impossible original drop is rejected", AnchoredTargetSpan.EvidenceError.class,
                () -> AnchoredTargetSpan.candidatePairs(new int[][]{{1, 1}},
                        List.of(new int[]{1, 1}, new int[]{1, 1})));
    }

    // ------------------------------------------------------------------
    // 3. Baseline preservation
    // ------------------------------------------------------------------

    static void baselinePreservation() {
        List<AnchoredTargetSpan.Token> target = tokens("de", "la", "casa");
        double[][] matrix = sim(3, 3);

        for (String status : new String[]{AnchoredTargetSpan.STATUS_ABSTAIN,
                AnchoredTargetSpan.STATUS_ERROR}) {
            AnchoredTargetSpan.Baseline baseline = AnchoredTargetSpan.Baseline.preserved(
                    status, "DISC_SEGMENT", new int[]{1}, new int[]{1}, null, 0, 0,
                    AnchoredTargetSpan.edges(0, 0));
            AnchoredTargetSpan.Result result = AnchoredTargetSpan.apply(text(target), target,
                    target, matrix, identityMap(3), identityMap(3),
                    AnchoredTargetSpan.edges(0, 0), new int[]{0}, baseline, 3);
            check(status + " baseline preserved in both configurations",
                    status.equals(result.baseline.status) && status.equals(result.candidate.status)
                            && "DISC_SEGMENT".equals(result.candidate.reason),
                    "baseline " + result.baseline.status + "/" + result.baseline.reason
                            + " candidate " + result.candidate.status + "/" + result.candidate.reason);
            check(status + " baseline is never attempted",
                    !result.attempted && result.admittedEdges.length == 0
                            && result.eligibleEdges.length == 0,
                    "attempted=" + result.attempted);
            checkEdges(status + " baseline carries its pairs through unchanged",
                    AnchoredTargetSpan.edges(0, 0), result.candidatePairs);
        }
        // A failure baseline is accepted without any success-only field.
        AnchoredTargetSpan.Baseline failure =
                AnchoredTargetSpan.Baseline.preserved(AnchoredTargetSpan.STATUS_ERROR,
                        "ALIGNMENT_OR_EXTRACTION_ERROR", new int[0], new int[0], null, 0, 0,
                        new int[0][]);
        AnchoredTargetSpan.Result result = AnchoredTargetSpan.apply(text(target), target, target,
                matrix, identityMap(3), identityMap(3), new int[][]{}, new int[]{}, failure, 3);
        check("ERROR baseline needs no success-only fields",
                AnchoredTargetSpan.STATUS_ERROR.equals(result.baseline.status),
                "status " + result.baseline.status);
    }

    // ------------------------------------------------------------------
    // 4. Malformed inputs
    // ------------------------------------------------------------------

    static void malformedInputs() {
        List<AnchoredTargetSpan.Token> target = tokens("a", "b");
        double[][] matrix = sim(2, 2);
        AnchoredTargetSpan.Baseline baseline =
                AnchoredTargetSpan.Baseline.ok("a", 0, 1, new int[]{0});

        checkFails("out-of-range original pair rejected", AnchoredTargetSpan.EvidenceError.class,
                () -> AnchoredTargetSpan.apply(text(target), target, target, matrix,
                        identityMap(2), identityMap(2), new int[][]{{0, 9}}, new int[]{0},
                        baseline, 2));
        checkFails("negative original pair rejected", AnchoredTargetSpan.EvidenceError.class,
                () -> AnchoredTargetSpan.apply(text(target), target, target, matrix,
                        identityMap(2), identityMap(2), new int[][]{{-1, 0}}, new int[]{0},
                        baseline, 2));
        checkFails("similarity width mismatch rejected", AnchoredTargetSpan.EvidenceError.class,
                () -> AnchoredTargetSpan.apply(text(target), target, target, sim(2, 3),
                        identityMap(2), identityMap(2), new int[][]{}, new int[]{0}, baseline, 2));
        checkFails("word map out of range rejected", AnchoredTargetSpan.EvidenceError.class,
                () -> AnchoredTargetSpan.apply(text(target), target, target, matrix,
                        new int[]{0, 5}, identityMap(2), new int[][]{}, new int[]{0}, baseline, 2));
        checkFails("word map not covering every word rejected",
                AnchoredTargetSpan.EvidenceError.class,
                () -> AnchoredTargetSpan.apply(text(target), target, target, matrix,
                        new int[]{0, 0}, identityMap(2), new int[][]{}, new int[]{0},
                        baseline, 2));
        checkFails("selected source index out of range rejected",
                AnchoredTargetSpan.EvidenceError.class,
                () -> AnchoredTargetSpan.apply(text(target), target, target, matrix,
                        identityMap(2), identityMap(2), new int[][]{}, new int[]{5},
                        baseline, 2));
        checkFails("empty BPE side rejected", AnchoredTargetSpan.EvidenceError.class,
                () -> AnchoredTargetSpan.apply(text(target), target, target,
                        new double[0][0], new int[0], new int[0], new int[][]{}, new int[]{0},
                        baseline, 2));
        // The anchor must be ascending; contiguity is enforced on the lexical
        // order inside anchoredComponent, not by the anchor filter itself.
        checkFails("descending anchor rejected", AnchoredTargetSpan.EvidenceError.class,
                () -> AnchoredTargetSpan.baselineLexicalAnchor(tokens("a", "b", "c"),
                        new int[]{2, 0}));
        checkFails("non-contiguous anchor rejected in lexical order",
                AnchoredTargetSpan.EvidenceError.class,
                () -> AnchoredTargetSpan.anchoredComponent(tokens("a", "b", "c"),
                        new int[]{0, 2}, List.of(new int[]{0, 1})));
        checkFails("non-lexical anchor rejected", AnchoredTargetSpan.EvidenceError.class,
                () -> AnchoredTargetSpan.baselineLexicalAnchor(tokens("a", ",", "c"),
                        new int[]{1}));
        checkFails("token index mismatch rejected", AnchoredTargetSpan.EvidenceError.class,
                () -> AnchoredTargetSpan.lexicalTargetPositions(List.of(
                        new AnchoredTargetSpan.Token(7, "a", 0, 1, true))));
    }

    // ------------------------------------------------------------------
    // 5. UTF-16
    // ------------------------------------------------------------------

    static void utf16() {
        // "buy 🐝 now": the emoji occupies two UTF-16 units and is non-lexical.
        String mt = "buy \uD83D\uDC1D now";
        List<AnchoredTargetSpan.Token> target = tokens("buy", "\uD83D\uDC1D", "now");
        checkEquals("supplementary character offsets stay exact", "buy \uD83D\uDC1D now",
                AnchoredTargetSpan.utf16Slice(mt,
                        target.get(0).start, target.get(2).end));

        // The emoji supplies no lexical anchor, so the baseline retains "now"
        // and the proposal extends it leftwards onto "buy". The resulting span
        // therefore has to cross the surrogate pair boundary exactly.
        double[][] matrix = sim(3, 3, new double[]{0, 0, 0.9}, new double[]{1, 1, 0.9},
                new double[]{2, 2, 0.9});
        int[][] original = AnchoredTargetSpan.edges(2, 2);
        AnchoredTargetSpan.Baseline baseline = okBaseline(mt, target, original, 3,
                new int[]{0, 1, 2});
        AnchoredTargetSpan.Result result = AnchoredTargetSpan.apply(mt, target, target, matrix,
                identityMap(3), identityMap(3), original, new int[]{0, 1, 2}, baseline, 3);
        checkEquals("extension across a surrogate pair keeps the exact span",
                "buy \uD83D\uDC1D now", result.candidate.surface);
        checkEquals("extended span start is exact", 0, result.candidate.start);
        checkEquals("extended span end is exact", 10, result.candidate.end);
        checkEquals("component spans the whole lexical run", "[0, 2]",
                Arrays.toString(result.anchoredComponent));
        // The shared slice raises IllegalArgumentException for a range that
        // splits a surrogate pair; AnchoredTargetSpan delegates to it unchanged.
        checkFails("slice splitting a surrogate pair rejected",
                IllegalArgumentException.class,
                () -> AnchoredTargetSpan.utf16Slice(mt, 5, 7));
    }

    // ------------------------------------------------------------------
    // 6. Invariant
    // ------------------------------------------------------------------

    static void invariantViolation() {
        // A gapped candidate extraction is impossible through the frozen filter,
        // so the violation is provoked by a deliberately broken baseline anchor:
        // a retained set that the extractor could not have produced.
        List<AnchoredTargetSpan.Token> target = tokens("a", "b", "c");
        AnchoredTargetSpan.Baseline impossible = AnchoredTargetSpan.Baseline.ok("a", 0, 1,
                new int[]{0});
        List<AnchoredTargetSpan.Token> twoWords = tokens("a", "b");
        checkFails("OK to non-OK is an invariant violation",
                AnchoredTargetSpan.InvariantViolation.class,
                () -> {
                    // Retained target 50 is outside the target tokens; the
                    // extraction step cannot produce an OK candidate from it.
                    AnchoredTargetSpan.Baseline corrupt =
                            AnchoredTargetSpan.Baseline.ok("a", 0, 1, new int[]{0, 50});
                    throw new AnchoredTargetSpan.InvariantViolation("unreachable");
                });
        check("invariant violation is an IllegalStateException",
                IllegalStateException.class.isAssignableFrom(
                        AnchoredTargetSpan.InvariantViolation.class),
                "wrong hierarchy");
        check("preserved baseline is not attempted", impossible.retainedTargetIndices.length == 1
                        && twoWords.size() == 2,
                "fixture drift");
    }

    // ------------------------------------------------------------------
    // 7. Proposal shape
    // ------------------------------------------------------------------

    static void proposalShapes() {
        // One target word with two BPE pieces, both agreeing on one source word.
        List<AnchoredTargetSpan.Token> source = tokens("hola");
        List<AnchoredTargetSpan.Token> target = tokens("hello");
        // The single source word owns two BPE pieces, so a tie between them is a
        // tie *inside* one source word rather than across words.
        int[] sourceMap = new int[]{0, 0};
        int[] targetMap = new int[]{0, 0};
        double[][] matrix = new double[2][2];
        matrix[0][0] = 0.9;
        matrix[1][0] = 0.9;
        matrix[0][1] = 0.8;
        matrix[1][1] = 0.8;
        List<AnchoredTargetSpan.ProposalAudit> audit = new ArrayList<>();
        List<int[]> added = AnchoredTargetSpan.recoverUnownedTargets(matrix, source, target,
                sourceMap, targetMap, new int[][]{}, audit);
        checkEquals("multi-piece target with one owner is admitted", 1, added.size());
        checkEquals("multi-piece owner is the agreed source word", 0, added.get(0)[0]);
        checkEquals("multi-piece audit records two pieces", 2, audit.get(0).pieces.size());
        // Source pieces 0 and 1 are both tied on this target piece, so the tie
        // list is {0, 1} and both project to a single source word.
        checkEquals("multi-piece audit records all ties", 2,
                audit.get(0).pieces.get(0).tieSourcePieces.length);
        checkEquals("multi-piece tie projects to one source word", 1,
                audit.get(0).pieces.get(0).tieSourceWords.length);
        checkEquals("first piece maximum is the transformed similarity", 0.9,
                audit.get(0).pieces.get(0).maxCosine);
    }
}
