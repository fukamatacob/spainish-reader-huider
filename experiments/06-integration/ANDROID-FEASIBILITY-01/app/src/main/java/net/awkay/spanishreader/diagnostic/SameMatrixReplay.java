package net.awkay.spanishreader.diagnostic;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * R03: the genuine same-matrix replay.
 *
 * <p>The fixture is produced by
 * {@code tests/jvm/export_same_matrix_fixture.py}, which runs the frozen Python
 * research functions ({@code adapter.similarity_matrix}) over the accepted saved
 * vectors and then the frozen {@code anchored_span} pipeline. For every case the
 * fixture carries the exact similarity matrix, both BPE-to-word maps, the
 * original pairs, the selected source indices and the Python structural
 * decisions.
 *
 * <p>This harness parses that fixture and hands those identical values to
 * {@link AnchoredTargetSpan}. Nothing is recomputed on the Java side, so a
 * difference can only be a port defect. The fixture is a temporary artefact
 * passed on the command line and is never committed.
 */
final class SameMatrixReplay {

    private static final int EXPECTED_CASES = 240;

    private SameMatrixReplay() {
    }

    static void run(Path fixture) throws IOException {
        List<String> lines = Files.readAllLines(fixture, StandardCharsets.UTF_8);
        System.out.println("ANCHORED-INDEPENDENT-DEV-01 — SEMDEV-03 SAME-MATRIX replay");
        System.out.println("fixture=" + fixture);
        System.out.println("cases=" + lines.size());

        List<String> problems = new ArrayList<>();
        gate(lines, problems);
        if (!problems.isEmpty()) {
            System.out.println("FAIL fixture gate: " + problems);
            System.exit(3);
        }
        System.out.println("PASS fixture gate: 240 cases, SD03-0001..SD03-0240 in order");

        int comparedFields = 0;
        int attempted = 0;
        int ok = 0;
        int abstained = 0;
        int changedPrimary = 0;
        int admittedTotal = 0;
        int failures = 0;
        List<String> failureDetails = new ArrayList<>();

        for (int index = 0; index < lines.size(); index++) {
            JsonRead.Obj fixtureCase = JsonRead.parseObject(lines.get(index));
            String caseId = fixtureCase.string("case_id");
            List<String> rowProblems = new ArrayList<>();

            double[][] similarity = matrix(fixtureCase.array("similarity"));
            int[] sourceMap = fixtureCase.intArray("source_map");
            int[] targetMap = fixtureCase.intArray("target_map");
            int[][] originalPairs = pairs(fixtureCase.array("original_pairs"));
            int[] selected = fixtureCase.intArray("selected_source_indices");
            List<AnchoredTargetSpan.Token> sourceTokens =
                    tokens(fixtureCase.array("source_tokens"));
            List<AnchoredTargetSpan.Token> targetTokens =
                    tokens(fixtureCase.array("target_tokens"));
            String mt = fixtureCase.string("mt_text");
            AnchoredTargetSpan.Baseline baseline =
                    baseline(fixtureCase.object("baseline"), originalPairs);

            AnchoredTargetSpan.Result result = AnchoredTargetSpan.apply(mt, sourceTokens,
                    targetTokens, similarity, sourceMap, targetMap, originalPairs, selected,
                    baseline, sourceTokens.size());

            JsonRead.Obj expected = fixtureCase.object("expected");
            if (result.attempted) attempted++;
            if ("OK".equals(result.candidate.status)) ok++;
            if ("ABSTAIN".equals(result.candidate.status)) abstained++;
            if (result.changedPrimary) changedPrimary++;
            admittedTotal += result.admittedEdges.length / 2;

            comparedFields += compareEdges(rowProblems, "proposed",
                    expected.array("proposed_edges"), result.proposedPairs);
            comparedFields += compareEdges(rowProblems, "eligible",
                    expected.array("eligible_edges"), edges(result.eligibleEdges));
            comparedFields += compareEdges(rowProblems, "admitted",
                    expected.array("admitted_edges"), edges(result.admittedEdges));
            comparedFields += compareRejections(rowProblems,
                    expected.array("rejected_proposals"), result.rejectedProposals);
            comparedFields += compareEdges(rowProblems, "candidate pairs",
                    expected.array("candidate_word_pairs"), result.candidatePairs);
            comparedFields += compareInts(rowProblems, "anchor",
                    expected.array("anchor_target_tokens"), result.anchorTargetTokens);
            comparedFields += compareInts(rowProblems, "component",
                    expected.array("anchored_component"), result.anchoredComponent);
            comparedFields += compareString(rowProblems, "status",
                    expected.string("candidate_status"), result.candidate.status);
            String expectedReason = expected.isNull("candidate_reason")
                    ? null : expected.string("candidate_reason");
            comparedFields += compareString(rowProblems, "reason", expectedReason,
                    result.candidate.reason);
            if (expected.isNull("candidate_span")) {
                if (result.candidate.surface != null) {
                    rowProblems.add("span expected null but was " + result.candidate.surface);
                }
            } else {
                JsonRead.Obj span = expected.object("candidate_span");
                comparedFields += compareString(rowProblems, "span surface",
                        span.string("surface"), result.candidate.surface);
                if (span.intValue("start") != result.candidate.start
                        || span.intValue("end") != result.candidate.end) {
                    rowProblems.add("span offsets expected " + span.intValue("start") + ".."
                            + span.intValue("end") + " but was " + result.candidate.start
                            + ".." + result.candidate.end);
                }
                comparedFields++;
            }
            String expectedPrimary = expected.isNull("candidate_primary")
                    ? null : expected.string("candidate_primary");
            comparedFields += compareString(rowProblems, "primary", expectedPrimary,
                    result.candidate.surface);
            comparedFields += compareBoolean(rowProblems, "attempted",
                    expected.bool("candidate_attempted"), result.attempted);
            comparedFields += compareBoolean(rowProblems, "changed_primary",
                    expected.bool("changed_primary"), result.changedPrimary);

            if (!rowProblems.isEmpty()) {
                failures++;
                if (failureDetails.size() < 10) {
                    failureDetails.add(caseId + " " + rowProblems);
                }
            }
        }

        System.out.println();
        System.out.println("SAME-MATRIX DECISIONS");
        System.out.println("  cases compared       : " + lines.size());
        System.out.println("  fields compared      : " + comparedFields);
        System.out.println("  attempted            : " + attempted);
        System.out.println("  candidate OK         : " + ok);
        System.out.println("  candidate ABSTAIN    : " + abstained);
        System.out.println("  changed primary      : " + changedPrimary);
        System.out.println("  admitted edges       : " + admittedTotal);
        System.out.println("  structural mismatches: " + failures);
        for (String detail : failureDetails) System.out.println("  FAIL " + detail);
        System.out.println();
        if (failures > 0) {
            System.out.println("RESULT: FAIL — identical inputs produced different decisions");
            System.exit(1);
        }
        System.out.println("RESULT: PASS — same-matrix " + lines.size() + "/"
                + EXPECTED_CASES + " identical");
    }

    // ------------------------------------------------------------------
    // Fixture gate
    // ------------------------------------------------------------------

    private static void gate(List<String> lines, List<String> problems) {
        if (lines.size() != EXPECTED_CASES) {
            problems.add("fixture has " + lines.size() + " cases, expected "
                    + EXPECTED_CASES);
            return;
        }
        Set<String> seen = new HashSet<>();
        List<String> failures = new ArrayList<>();
        for (int index = 0; index < lines.size(); index++) {
            String expected = String.format("SD03-%04d", index + 1);
            String actual = JsonRead.parseObject(lines.get(index)).string("case_id");
            if (!expected.equals(actual)) failures.add(expected + " != " + actual);
            if (!seen.add(actual)) failures.add("duplicate " + actual);
        }
        if (!failures.isEmpty()) {
            problems.add("case IDs are not the frozen 240 in order: " + failures.subList(0,
                    Math.min(5, failures.size())));
        }
    }

    // ------------------------------------------------------------------
    // Fixture decoding
    // ------------------------------------------------------------------

    private static double[][] matrix(JsonRead.Arr rows) {
        // Read via the original tokens so no precision is lost in the parser.
        double[][] out = new double[rows.size()][];
        for (int i = 0; i < out.length; i++) out[i] = rows.doubles(i);
        return out;
    }

    private static List<AnchoredTargetSpan.Token> tokens(JsonRead.Arr value) {
        List<AnchoredTargetSpan.Token> out = new ArrayList<>();
        for (JsonRead.Obj token : value.objects()) {
            String surface = token.string("surface");
            out.add(new AnchoredTargetSpan.Token(token.intValue("index"), surface,
                    token.intValue("start_utf16"), token.intValue("end_utf16"),
                    Tokenizer.isLexical(surface)));
        }
        return out;
    }

    private static int[][] pairs(JsonRead.Arr value) {
        List<int[]> out = new ArrayList<>();
        for (JsonRead.Arr entry : value.arrays()) {
            List<Integer> numbers = entry.ints();
            out.add(new int[]{numbers.get(0), numbers.get(1)});
        }
        return out.toArray(new int[0][]);
    }

    private static AnchoredTargetSpan.Baseline baseline(JsonRead.Obj value,
                                                        int[][] originalPairs) {
        String status = value.string("status");
        if ("OK".equals(status)) {
            return AnchoredTargetSpan.Baseline.ok(value.string("surface"),
                    value.intValue("start"), value.intValue("end"),
                    value.intArray("retained"));
        }
        String reason = value.has("reason") && !value.isNull("reason")
                ? value.string("reason") : null;
        // A preserved row keeps the baseline pair set; the accepted paired rows
        // record candidate_word_pairs == baseline_word_pairs for it.
        return AnchoredTargetSpan.Baseline.preserved(status, reason,
                value.has("linked") ? value.intArray("linked") : new int[0],
                value.has("retained") ? value.intArray("retained") : new int[0],
                null, 0, 0, originalPairs);
    }

    // ------------------------------------------------------------------
    // Comparison
    // ------------------------------------------------------------------

    private static int compareEdges(List<String> problems, String label, JsonRead.Arr expected,
                                    int[][] actual) {
        List<String> left = new ArrayList<>();
        for (JsonRead.Arr entry : expected.arrays()) {
            List<Integer> numbers = entry.ints();
            left.add("[" + numbers.get(0) + "," + numbers.get(1) + "]");
        }
        List<String> right = new ArrayList<>();
        for (int[] edge : actual) right.add("[" + edge[0] + "," + edge[1] + "]");
        if (!left.equals(right)) {
            problems.add(label + " expected " + left + " but was " + right);
        }
        return 1;
    }

    private static int compareRejections(List<String> problems, JsonRead.Arr expected,
                                         List<AnchoredTargetSpan.Rejected> actual) {
        List<String> left = new ArrayList<>();
        for (JsonRead.Obj entry : expected.objects()) {
            JsonRead.Arr edge = entry.array("edge");
            List<Integer> numbers = edge.ints();
            left.add("[" + numbers.get(0) + "," + numbers.get(1) + "]:"
                    + entry.string("reason"));
        }
        List<String> right = new ArrayList<>();
        for (AnchoredTargetSpan.Rejected rejected : actual) {
            right.add("[" + rejected.edge[0] + "," + rejected.edge[1] + "]:"
                    + rejected.reason);
        }
        if (!left.equals(right)) {
            problems.add("rejected expected " + left + " but was " + right);
        }
        return 1;
    }

    private static int compareInts(List<String> problems, String label, JsonRead.Arr expected,
                                   int[] actual) {
        List<Integer> left = expected.ints();
        List<Integer> right = new ArrayList<>();
        for (int value : actual) right.add(value);
        if (!left.equals(right)) {
            problems.add(label + " expected " + left + " but was " + right);
        }
        return 1;
    }

    private static int compareString(List<String> problems, String label, String expected,
                                      String actual) {
        if (!String.valueOf(expected).equals(String.valueOf(actual))) {
            problems.add(label + " expected " + expected + " but was " + actual);
        }
        return 1;
    }

    private static int compareBoolean(List<String> problems, String label, boolean expected,
                                       boolean actual) {
        if (expected != actual) {
            problems.add(label + " expected " + expected + " but was " + actual);
        }
        return 1;
    }

    private static int[][] edges(int[] flat) {
        int[][] out = new int[flat.length / 2][];
        for (int i = 0; i < out.length; i++) out[i] = new int[]{flat[2 * i], flat[2 * i + 1]};
        return out;
    }
}
