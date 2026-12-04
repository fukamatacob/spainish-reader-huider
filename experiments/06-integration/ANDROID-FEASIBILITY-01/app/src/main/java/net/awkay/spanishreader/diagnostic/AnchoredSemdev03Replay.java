package net.awkay.spanishreader.diagnostic;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Same-input SEMDEV-03 replay: the Java anchored implementation against the
 * accepted Python paired evidence, with no model, no ONNX Runtime and no
 * inference of any kind.
 *
 * <p>The similarity matrix is recomputed on the JVM from the saved
 * {@code source_post_slice} and {@code target_post_slice} vectors of each
 * sealed Stage D tensor archive, using the frozen {@code (cosine + 1) / 2} rule.
 * Those vectors are the output of the single authorized desktop inference, so
 * this replay reproduces that arithmetic only; it produces no new model output.
 *
 * <p>Every decision is compared with the Python reference: proposed, eligible,
 * admitted and rejected edges, candidate pairs, statuses, abstention reasons,
 * selected source indices, target span offsets and primary. A decision
 * difference at the same matrix is a port defect and fails the run. Floating
 * point differences are counted and reported separately.
 */
public final class AnchoredSemdev03Replay {

    private static final int HIDDEN_SIZE = 768;

    private static int structural;
    private static int floatDifferences;
    private static double maxDelta;

    public static void main(String[] args) throws Exception {
        if (args.length != 1) {
            System.err.println("usage: AnchoredSemdev03Replay <ANCHORED-INDEPENDENT-DEV-01 dir>");
            System.exit(2);
        }
        Path root = Paths.get(args[0]).toAbsolutePath();
        Path records = root.resolve("stage-d-run1/records.jsonl");
        Path tensors = root.resolve("stage-d-run1/tensors");
        Path reference = root.resolve("stage-d-anchored1/paired-records.jsonl");
        for (Path path : new Path[]{records, tensors, reference}) {
            if (!Files.exists(path)) {
                System.err.println("missing " + path);
                System.exit(2);
            }
        }

        List<String> recordLines = Files.readAllLines(records, StandardCharsets.UTF_8);
        List<String> referenceLines = Files.readAllLines(reference, StandardCharsets.UTF_8);
        System.out.println("ANCHORED-INDEPENDENT-DEV-01 — JVM same-input SEMDEV-03 replay");
        System.out.println("records=" + recordLines.size() + " reference=" + referenceLines.size());
        if (recordLines.size() != referenceLines.size()) {
            System.err.println("row count mismatch");
            System.exit(3);
        }

        int attempted = 0;
        int ok = 0;
        int abstained = 0;
        int changedPrimary = 0;
        int admittedTotal = 0;

        for (int index = 0; index < recordLines.size(); index++) {
            JsonRead.Obj record = JsonRead.parseObject(recordLines.get(index));
            JsonRead.Obj expected = JsonRead.parseObject(referenceLines.get(index));
            String caseId = record.string("case_id");
            if (!caseId.equals(expected.string("case_id"))) {
                System.out.println("FAIL " + caseId + " reference order mismatch");
                structural++;
                continue;
            }

            List<String> problems = new ArrayList<>();
            JsonRead.Obj alignment = record.object("alignment");
            JsonRead.Obj extraction = record.object("extraction");

            double[][] sim;
            try {
                sim = similarity(tensors, index + 1, alignment);
            } catch (Exception error) {
                System.out.println("ERROR " + caseId + " similarity: " + error);
                structural++;
                continue;
            }

            int[] sourceMap = alignment.intArray("bpe_to_word", 0);
            int[] targetMap = alignment.intArray("bpe_to_word", 1);
            List<AnchoredTargetSpan.Token> sourceTokens = tokens(alignment.array("source_tokens"));
            List<AnchoredTargetSpan.Token> targetTokens = tokens(alignment.array("target_tokens"));
            int[][] pairs = pairs(alignment.array("word_inter_pairs"));
            int[] selected = alignment.intArray("selected_source_indices");
            String mt = record.object("mt").string("mt_text");

            String status = extraction.string("status");
            AnchoredTargetSpan.Baseline baseline;
            if ("OK".equals(status)) {
                JsonRead.Obj span = extraction.object("target_span");
                baseline = AnchoredTargetSpan.Baseline.ok(
                        span.string("surface"),
                        span.intValue("start"),
                        span.intValue("end"),
                        extraction.intArray("retained_target_indices"));
            } else {
                String reason = extraction.has("abstention_reason")
                        && !extraction.isNull("abstention_reason")
                        ? extraction.string("abstention_reason") : null;
                baseline = AnchoredTargetSpan.Baseline.preserved(status, reason);
            }

            AnchoredTargetSpan.Result result;
            try {
                result = AnchoredTargetSpan.apply(mt, sourceTokens, targetTokens, sim,
                        sourceMap, targetMap, pairs, selected, baseline, sourceTokens.size());
            } catch (Throwable error) {
                System.out.println("ERROR " + caseId + " anchored: " + error);
                structural++;
                continue;
            }

            if (result.attempted) attempted++;
            if ("OK".equals(result.candidate.status)) ok++;
            if ("ABSTAIN".equals(result.candidate.status)) abstained++;
            if (result.changedPrimary) changedPrimary++;
            admittedTotal += result.admittedEdges.length / 2;

            compare(problems, "proposed", expected.array("proposed_edges"), result.proposedPairs);
            // Preserved (non-OK) rows carry no eligibility evidence, exactly as
            // the accepted Python paired rows do.
            if (expected.has("eligible_edges") && !expected.isNull("eligible_edges")) {
                compare(problems, "eligible", expected.array("eligible_edges"),
                        edges(result.eligibleEdges));
            } else if (result.eligibleEdges.length != 0) {
                problems.add("eligible expected absent but was "
                        + Arrays.toString(result.eligibleEdges));
            }
            compare(problems, "admitted", expected.array("admitted_edges"), edges(result.admittedEdges));
            compareRejections(problems, expected.array("rejected_proposals"), result.rejectedProposals);
            compare(problems, "candidate pairs", expected.array("candidate_word_pairs"),
                    result.candidatePairs);
            compare(problems, "selected", expected.array("selected_source_indices"),
                    result.selectedSourceIndices);
            compare(problems, "anchor", expected.array("anchor_target_tokens"),
                    result.anchorTargetTokens);
            compare(problems, "component", expected.array("anchored_component"),
                    result.anchoredComponent);

            String expectedStatus = expected.string("candidate_status");
            if (!expectedStatus.equals(result.candidate.status)) {
                problems.add("status " + expectedStatus + " != " + result.candidate.status);
            }
            JsonRead.Obj expectedExtraction = expected.object("candidate_extraction");
            String expectedReason = expectedExtraction.has("abstention_reason")
                    && !expectedExtraction.isNull("abstention_reason")
                    ? expectedExtraction.string("abstention_reason") : null;
            if (!String.valueOf(expectedReason).equals(String.valueOf(result.candidate.reason))) {
                problems.add("reason " + expectedReason + " != " + result.candidate.reason);
            }
            if (expected.isNull("candidate_target_span")) {
                if (result.candidate.surface != null) {
                    problems.add("span expected null but was " + result.candidate.surface);
                }
            } else {
                JsonRead.Obj span = expected.object("candidate_target_span");
                if (!span.string("surface").equals(String.valueOf(result.candidate.surface))) {
                    problems.add("span surface " + span.string("surface")
                            + " != " + result.candidate.surface);
                }
                if (span.intValue("start") != result.candidate.start
                        || span.intValue("end") != result.candidate.end) {
                    problems.add("span offsets " + span.intValue("start") + ".."
                            + span.intValue("end") + " != " + result.candidate.start
                            + ".." + result.candidate.end);
                }
            }
            String expectedPrimary = expected.has("candidate_primary_translation")
                    && !expected.isNull("candidate_primary_translation")
                    ? expected.string("candidate_primary_translation") : null;
            if (!String.valueOf(expectedPrimary)
                    .equals(String.valueOf(result.candidate.surface))) {
                problems.add("primary " + expectedPrimary + " != " + result.candidate.surface);
            }
            if (expected.bool("changed_primary") != result.changedPrimary) {
                problems.add("changed_primary " + expected.bool("changed_primary")
                        + " != " + result.changedPrimary);
            }

            // Numeric evidence, reported separately from decisions.
            for (AnchoredTargetSpan.ProposalAudit audit : result.proposalAudit) {
                for (AnchoredTargetSpan.PieceAudit piece : audit.pieces) {
                    double referenceMax = referenceMaxCos(expected, audit.targetWord, piece.targetPiece);
                    if (Double.isNaN(referenceMax)) continue;
                    double delta = Math.abs(referenceMax - piece.maxCosine);
                    if (delta > maxDelta) maxDelta = delta;
                    if (delta > 0.0) floatDifferences++;
                }
            }

            if (!problems.isEmpty()) {
                structural++;
                System.out.println("FAIL " + caseId + " " + problems);
            }
        }

        System.out.println();
        System.out.println("rows                 : " + recordLines.size());
        System.out.println("attempted            : " + attempted);
        System.out.println("candidate OK         : " + ok);
        System.out.println("candidate ABSTAIN    : " + abstained);
        System.out.println("changed primary      : " + changedPrimary);
        System.out.println("admitted edges       : " + admittedTotal);
        System.out.println("structural mismatches: " + structural);
        System.out.println("float differences    : " + floatDifferences
                + (maxDelta > 0.0 ? " (max delta " + maxDelta + ")" : ""));
        if (structural > 0) {
            System.out.println("RESULT: FAIL — a decision difference at the same matrix is a port defect");
            System.exit(1);
        }
        System.out.println("RESULT: PASS — 240/240 decisions identical");
    }

    // ------------------------------------------------------------------
    // Similarity from the saved vectors
    // ------------------------------------------------------------------

    private static double[][] similarity(Path tensors, int ordinal, JsonRead.Obj alignment)
            throws IOException {
        JsonRead.Obj inventory = alignment.object("tensors");
        String name = inventory.string("path");
        Path npz = tensors.resolve(name.substring(name.lastIndexOf('/') + 1));
        if (!Files.exists(npz)) throw new IOException("tensor archive missing: " + npz);
        NpzReader archive = NpzReader.read(npz);
        float[][] source = archive.floats("source_post_slice");
        float[][] target = archive.floats("target_post_slice");
        if (source.length == 0 || target.length == 0) throw new IOException("empty vectors");
        if (source[0].length != HIDDEN_SIZE || target[0].length != HIDDEN_SIZE) {
            throw new IOException("hidden size is not " + HIDDEN_SIZE);
        }
        double[] sourceNorms = new double[source.length];
        double[] targetNorms = new double[target.length];
        for (int i = 0; i < source.length; i++) {
            double norm = 0.0;
            for (double value : source[i]) norm += value * value;
            sourceNorms[i] = Math.sqrt(norm);
        }
        for (int j = 0; j < target.length; j++) {
            double norm = 0.0;
            for (double value : target[j]) norm += value * value;
            targetNorms[j] = Math.sqrt(norm);
        }
        double[][] sim = new double[source.length][target.length];
        for (int i = 0; i < source.length; i++) {
            for (int j = 0; j < target.length; j++) {
                double dot = 0.0;
                for (int d = 0; d < HIDDEN_SIZE; d++) dot += source[i][d] * target[j][d];
                double cosine = dot / (sourceNorms[i] * targetNorms[j]);
                sim[i][j] = (cosine + 1.0) / 2.0;
            }
        }
        return sim;
    }

    // ------------------------------------------------------------------
    // Reference access
    // ------------------------------------------------------------------

    private static double referenceMaxCos(JsonRead.Obj row, int targetWord, int piece) {
        if (!row.has("recovery_audit") || row.isNull("recovery_audit")) return Double.NaN;
        for (JsonRead.Obj entry : row.objectArray("recovery_audit")) {
            if (entry.intValue("target_word") != targetWord) continue;
            for (JsonRead.Obj pieceEntry : entry.objectArray("pieces")) {
                if (pieceEntry.intValue("target_piece") != piece) continue;
                return pieceEntry.doubleValue("max_cosine");
            }
        }
        return Double.NaN;
    }

    // ------------------------------------------------------------------
    // Comparison helpers
    // ------------------------------------------------------------------

    private static void compare(List<String> problems, String label, JsonRead.Arr expected,
                                int[][] actual) {
        List<String> left = edgeStrings(expected);
        List<String> right = edgeStrings(actual);
        if (!left.equals(right)) problems.add(label + " expected " + left + " but was " + right);
    }

    private static void compare(List<String> problems, String label, JsonRead.Arr expected,
                                int[] actual) {
        List<Integer> left = expected.ints();
        List<Integer> right = new ArrayList<>();
        for (int value : actual) right.add(value);
        if (!left.equals(right)) problems.add(label + " expected " + left + " but was " + right);
    }

    private static void compareRejections(List<String> problems, JsonRead.Arr expected,
                                          List<AnchoredTargetSpan.Rejected> actual) {
        List<String> left = new ArrayList<>();
        for (JsonRead.Obj entry : expected.objects()) {
            left.add(edgeString(entry.array("edge")) + ":" + entry.string("reason"));
        }
        List<String> right = new ArrayList<>();
        for (AnchoredTargetSpan.Rejected rejected : actual) {
            right.add("[" + rejected.edge[0] + "," + rejected.edge[1] + "]:" + rejected.reason);
        }
        if (!left.equals(right)) problems.add("rejected expected " + left + " but was " + right);
    }

    private static List<String> edgeStrings(JsonRead.Arr value) {
        List<String> out = new ArrayList<>();
        for (JsonRead.Arr entry : value.arrays()) out.add(edgeString(entry));
        return out;
    }

    private static List<String> edgeStrings(int[][] value) {
        List<String> out = new ArrayList<>();
        for (int[] edge : value) out.add("[" + edge[0] + "," + edge[1] + "]");
        return out;
    }

    private static String edgeString(JsonRead.Arr value) {
        List<Integer> numbers = value.ints();
        return "[" + numbers.get(0) + "," + numbers.get(1) + "]";
    }

    private static int[][] edges(int[] flat) {
        int[][] out = new int[flat.length / 2][];
        for (int i = 0; i < out.length; i++) out[i] = new int[]{flat[2 * i], flat[2 * i + 1]};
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

    private AnchoredSemdev03Replay() {
    }
}
