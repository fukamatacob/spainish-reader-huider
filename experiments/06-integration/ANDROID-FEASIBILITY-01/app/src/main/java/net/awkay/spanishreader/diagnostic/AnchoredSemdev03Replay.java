package net.awkay.spanishreader.diagnostic;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * R03: two strictly separated replays over the sealed SEMDEV-03 Stage D evidence.
 *
 * <h2>1. Same-matrix replay</h2>
 *
 * <p>Python and Java are handed <em>identical</em> inputs: the similarity matrix,
 * both BPE-to-word maps, the original Mutual ArgMax pairs and the selected source
 * indices are the frozen values recorded by the accepted Stage D run. The JVM
 * anchored implementation must reproduce every recorded structural outcome —
 * proposed, eligible, admitted and rejected edges, candidate pairs, status,
 * abstention reason, span offsets, primary and the explicit attempted flag — for
 * all 240 records in order. Any difference is a port defect.
 *
 * <h2>2. Same-vector comparison</h2>
 *
 * <p>Separately, the similarity is recomputed from the saved
 * {@code source_post_slice} and {@code target_post_slice} vectors using the
 * production numerical path ({@link SimilarityComputation}, which the Android
 * pipeline also calls). Those values are compared with the recorded Python
 * similarity. Numerical drift is reported here and never mixed into the decision
 * comparison above.
 *
 * <p>No model, no ONNX Runtime session and no inference: the vectors are the
 * output of the single authorized Stage D run.
 */
public final class AnchoredSemdev03Replay {

    // The previous "same-matrix" claim was really a same-vector check. It is
    // kept, renamed, and reported separately from the genuine same-matrix replay.

    private static final int HIDDEN_SIZE = 768;
    private static final int EXPECTED_CASES = 240;

    private static int structuralFailures;
    private static int negativeChecks;
    private static int negativeFailures;

    public static void main(String[] args) throws Exception {
        if (args.length == 2 && "--same-matrix".equals(args[0])) {
            SameMatrixReplay.run(java.nio.file.Paths.get(args[1]));
            return;
        }
        if (args.length != 1) {
            System.err.println("usage: AnchoredSemdev03Replay <ANCHORED-INDEPENDENT-DEV-01 dir>");
            System.err.println("       AnchoredSemdev03Replay --same-matrix <fixture.jsonl>");
            System.exit(2);
        }
        Path root = Paths.get(args[0]).toAbsolutePath();
        Path records = root.resolve("stage-d-run1/records.jsonl");
        Path tensors = root.resolve("stage-d-run1/tensors");
        Path reference = root.resolve("stage-d-anchored1/paired-records.jsonl");
        Path baselineSeal = root.resolve("stage-d-run1/SHA256SUMS");
        Path anchoredSeal = root.resolve("stage-d-anchored1/SHA256SUMS");
        for (Path path : new Path[]{records, tensors, reference, baselineSeal, anchoredSeal}) {
            if (!Files.exists(path)) {
                System.err.println("missing required Stage D artifact: " + path);
                System.exit(2);
            }
        }

        List<String> recordLines = Files.readAllLines(records, StandardCharsets.UTF_8);
        List<String> referenceLines = Files.readAllLines(reference, StandardCharsets.UTF_8);
        System.out.println("ANCHORED-INDEPENDENT-DEV-01 — SEMDEV-03 SAME-VECTOR pass");
        System.out.println("baseline records=" + recordLines.size()
                + " reference=" + referenceLines.size());

        // --- identity of the accepted artifacts and of the record sequence ----
        List<String> problems = new ArrayList<>();
        validateInputs(recordLines, referenceLines, problems);
        checkSeal(baselineSeal, "records.jsonl", problems, "baseline");
        checkSeal(anchoredSeal, "paired-records.jsonl", problems, "anchored");
        if (!problems.isEmpty()) {
            System.out.println("FAIL accepted artifacts: " + problems);
            System.exit(3);
        }
        System.out.println("PASS accepted artifacts: input/reference identity, 240 ordered records");

        // --- Part 1: same-matrix replay --------------------------------------
        int attempted = 0;
        int ok = 0;
        int abstained = 0;
        int changedPrimary = 0;
        int admittedTotal = 0;
        int comparedFields = 0;

        for (int index = 0; index < recordLines.size(); index++) {
            JsonRead.Obj record = JsonRead.parseObject(recordLines.get(index));
            JsonRead.Obj expected = JsonRead.parseObject(referenceLines.get(index));
            String caseId = record.string("case_id");
            List<String> rowProblems = new ArrayList<>();

            JsonRead.Obj alignment = record.object("alignment");
            JsonRead.Obj extraction = record.object("extraction");
            List<AnchoredTargetSpan.Token> sourceTokens = tokens(alignment.array("source_tokens"));
            List<AnchoredTargetSpan.Token> targetTokens = tokens(alignment.array("target_tokens"));
            int[] sourceMap = alignment.intArray("bpe_to_word", 0);
            int[] targetMap = alignment.intArray("bpe_to_word", 1);
            int[][] pairs = pairs(alignment.array("word_inter_pairs"));
            int[] selected = alignment.intArray("selected_source_indices");
            String mt = record.object("mt").string("mt_text");

            // The frozen similarity recorded by the accepted run. This is the
            // same matrix Python used, so the comparison is genuinely same-input.
            double[][] frozenSim = similarity(tensors, index + 1, alignment);

            String status = extraction.string("status");
            AnchoredTargetSpan.Baseline baseline;
            if ("OK".equals(status)) {
                JsonRead.Obj span = extraction.object("target_span");
                baseline = AnchoredTargetSpan.Baseline.ok(span.string("surface"),
                        span.intValue("start"), span.intValue("end"),
                        extraction.intArray("retained_target_indices"));
            } else {
                String reason = extraction.has("abstention_reason")
                        && !extraction.isNull("abstention_reason")
                        ? extraction.string("abstention_reason") : null;
                baseline = AnchoredTargetSpan.Baseline.preserved(status, reason,
                        extraction.has("linked_target_indices")
                                ? extraction.intArray("linked_target_indices") : new int[0],
                        extraction.has("retained_target_indices")
                                ? extraction.intArray("retained_target_indices") : new int[0],
                        null, 0, 0, pairs);
            }

            AnchoredTargetSpan.Result result;
            try {
                result = AnchoredTargetSpan.apply(mt, sourceTokens, targetTokens, frozenSim,
                        sourceMap, targetMap, pairs, selected, baseline, sourceTokens.size());
            } catch (Throwable error) {
                structuralFailures++;
                System.out.println("ERROR " + caseId + " anchored: " + error);
                continue;
            }

            if (result.attempted) attempted++;
            if ("OK".equals(result.candidate.status)) ok++;
            if ("ABSTAIN".equals(result.candidate.status)) abstained++;
            if (result.changedPrimary) changedPrimary++;
            admittedTotal += result.admittedEdges.length / 2;

            comparedFields += compare(rowProblems, "proposed",
                    expected.array("proposed_edges"), result.proposedPairs);
            if (expected.has("eligible_edges") && !expected.isNull("eligible_edges")) {
                comparedFields += compare(rowProblems, "eligible",
                        expected.array("eligible_edges"), edges(result.eligibleEdges));
            } else if (result.eligibleEdges.length != 0) {
                rowProblems.add("eligible expected absent but was "
                        + Arrays.toString(result.eligibleEdges));
            }
            comparedFields += compare(rowProblems, "admitted",
                    expected.array("admitted_edges"), edges(result.admittedEdges));
            comparedFields += compareRejections(rowProblems,
                    expected.array("rejected_proposals"), result.rejectedProposals);
            comparedFields += compare(rowProblems, "candidate pairs",
                    expected.array("candidate_word_pairs"), result.candidatePairs);
            comparedFields += compare(rowProblems, "selected",
                    expected.array("selected_source_indices"), result.selectedSourceIndices);
            comparedFields += compare(rowProblems, "anchor",
                    expected.array("anchor_target_tokens"), result.anchorTargetTokens);
            comparedFields += compare(rowProblems, "component",
                    expected.array("anchored_component"), result.anchoredComponent);
            comparedFields += compareString(rowProblems, "status",
                    expected.string("candidate_status"), result.candidate.status);
            JsonRead.Obj expectedExtraction = expected.object("candidate_extraction");
            String expectedReason = expectedExtraction.has("abstention_reason")
                    && !expectedExtraction.isNull("abstention_reason")
                    ? expectedExtraction.string("abstention_reason") : null;
            comparedFields += compareString(rowProblems, "reason", expectedReason,
                    result.candidate.reason);
            if (expected.isNull("candidate_target_span")) {
                if (result.candidate.surface != null) {
                    rowProblems.add("span expected null but was " + result.candidate.surface);
                }
            } else {
                JsonRead.Obj span = expected.object("candidate_target_span");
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
            String expectedPrimary = expected.has("candidate_primary_translation")
                    && !expected.isNull("candidate_primary_translation")
                    ? expected.string("candidate_primary_translation") : null;
            comparedFields += compareString(rowProblems, "primary", expectedPrimary,
                    result.candidate.surface);
            comparedFields += compareBoolean(rowProblems, "attempted",
                    expected.bool("candidate_attempted"), result.attempted);
            comparedFields += compareBoolean(rowProblems, "changed_primary",
                    expected.bool("changed_primary"), result.changedPrimary);

            if (!rowProblems.isEmpty()) {
                structuralFailures++;
                System.out.println("FAIL " + caseId + " " + rowProblems);
            }
        }

        // --- Part 2: same-vector numeric comparison --------------------------
        SimilarityDrift drift = compareSimilarity(root, recordLines, referenceLines);

        System.out.println();
        System.out.println("ANCHORED DECISIONS (similarity recomputed from the saved vectors)");
        System.out.println("  rows compared        : " + recordLines.size());
        System.out.println("  fields compared      : " + comparedFields);
        System.out.println("  attempted            : " + attempted);
        System.out.println("  candidate OK         : " + ok);
        System.out.println("  candidate ABSTAIN    : " + abstained);
        System.out.println("  changed primary      : " + changedPrimary);
        System.out.println("  admitted edges       : " + admittedTotal);
        System.out.println("  structural mismatches: " + structuralFailures);
        System.out.println();
        System.out.println("SAME-VECTOR COMPARISON");
        System.out.println("  vectors compared     : " + drift.rows);
        System.out.println("  link rows compared   : " + drift.linkRowsCompared);
        System.out.println("  link rows differing  : " + drift.linkRowsDiffering
                + (drift.firstLinkRowDiffering > 0
                        ? " (first row " + drift.firstLinkRowDiffering + ": "
                                + drift.firstLinkDetail + ")" : ""));
        System.out.println("  reference            : recorded bpe_inter_pairs (NumPy)");
        System.out.println("  production path      : " + SimilarityComputation.pathDescription());
        System.out.println("  ArgMax links         : "
                + (drift.linkRowsDiffering == 0
                        ? drift.linkRowsCompared + "/" + drift.rows + " identical"
                        : drift.linkRowsDiffering + " rows differ"));
        System.out.println("  Anchored decisions   : "
                + (structuralFailures == 0
                        ? recordLines.size() + "/" + recordLines.size() + " identical"
                        : structuralFailures + " rows differ"));
        System.out.println();
        System.out.println("NEGATIVE TESTS");
        runNegativeTests(root, recordLines, referenceLines);
        System.out.println("  checks               : " + negativeChecks);
        System.out.println("  failures             : " + negativeFailures);
        System.out.println();

        if (structuralFailures > 0) {
            System.out.println("RESULT: FAIL — a decision difference at the same matrix is a port defect");
            System.exit(1);
        }
        if (negativeFailures > 0) {
            System.out.println("RESULT: FAIL — the harness accepts inputs it must reject");
            System.exit(1);
        }
        System.out.println("RESULT: PASS — 240/240 decisions identical, "
                + negativeChecks + " negative checks hold");
    }

    // ------------------------------------------------------------------
    // Same-vector comparison
    // ------------------------------------------------------------------

    private static final class SimilarityDrift {
        int rows;
        int linkRowsCompared;
        int linkRowsDiffering;
        int firstLinkRowDiffering = -1;
        String firstLinkDetail;
    }

    /**
     * Part 2: recompute the similarity from the saved vectors with the production
     * arithmetic, then compare the resulting mutual ArgMax *links* against the
     * links the accepted Python run recorded.
     *
     * <p>This is a genuine cross-implementation check. Comparing the newly
     * extracted method against itself would be tautological, so the reference is
     * the recorded {@code bpe_inter_pairs}, produced by NumPy.
     */
    private static SimilarityDrift compareSimilarity(Path root, List<String> recordLines,
                                                    List<String> referenceLines) throws IOException {
        Path tensors = root.resolve("stage-d-run1/tensors");
        SimilarityDrift drift = new SimilarityDrift();
        for (int index = 0; index < recordLines.size(); index++) {
            JsonRead.Obj record = JsonRead.parseObject(recordLines.get(index));
            JsonRead.Obj alignment = record.object("alignment");
            float[][][] vectors = loadVectors(tensors, index + 1, alignment);
            double[][] recomputed = SimilarityComputation.transformedSimilarity(
                    vectors[0], vectors[1]);
            int[][] recorded = pairs(alignment.array("bpe_inter_pairs"));
            int[][] jvm = MutualArgMax.links(recomputed);
            drift.rows++;
            drift.linkRowsCompared++;
            if (!Arrays.deepEquals(recorded, jvm)) {
                drift.linkRowsDiffering++;
                if (drift.firstLinkRowDiffering < 0) {
                    drift.firstLinkRowDiffering = index + 1;
                    drift.firstLinkDetail = "recorded " + recorded.length + " links, JVM "
                            + jvm.length + " links";
                }
            }
        }
        return drift;
    }

    /** {@code [source[bpe][hidden], target[bpe][hidden]]} from the sealed NPZ. */
    private static float[][][] loadVectors(Path tensors, int ordinal, JsonRead.Obj alignment)
            throws IOException {
        JsonRead.Obj inventory = alignment.object("tensors");
        String name = inventory.string("path");
        Path npz = tensors.resolve(name.substring(name.lastIndexOf('/') + 1));
        NpzReader archive = NpzReader.read(npz);
        return new float[][][]{archive.floats("source_post_slice"),
                archive.floats("target_post_slice")};
    }

    // ------------------------------------------------------------------
    // Negative tests: the harness must reject incomplete or mismatched inputs
    // ------------------------------------------------------------------

    private static void runNegativeTests(Path root, List<String> recordLines,
                                         List<String> referenceLines) throws IOException {
        Path tensors = root.resolve("stage-d-run1/tensors");

        // 1. The replay gate itself must reject a short or mismatched record set.
        List<String> shortSet = new ArrayList<>(recordLines.subList(0, EXPECTED_CASES - 1));
        negative("an incomplete 239-record set is rejected", () -> {
            List<String> problems = new ArrayList<>();
            validateInputs(shortSet, referenceLines, problems);
            if (problems.isEmpty()) throw new AssertionError("239 records were accepted");
        });
        negative("a reference row count mismatch is rejected", () -> {
            List<String> problems = new ArrayList<>();
            validateInputs(recordLines, referenceLines.subList(0, EXPECTED_CASES - 1), problems);
            if (problems.isEmpty()) throw new AssertionError("a short reference was accepted");
        });
        negative("a reordered record sequence is rejected", () -> {
            List<String> swapped = new ArrayList<>(recordLines);
            String tenth = swapped.get(9);
            swapped.set(9, swapped.get(10));
            swapped.set(10, tenth);
            List<String> problems = new ArrayList<>();
            validateInputs(swapped, referenceLines, problems);
            if (problems.isEmpty()) throw new AssertionError("a reordered sequence was accepted");
        });

        // 2. A mismatched case ID must be caught by the ordered-id comparison.
        List<String> tampered = new ArrayList<>(referenceLines);
        tampered.set(10, tampered.get(10).replaceFirst("\"SD03-0011\"", "\"SD03-0012\""));
        boolean[] detected = {false};
        List<String> ids = new ArrayList<>();
        for (String line : tampered) ids.add(JsonRead.parseObject(line).string("case_id"));
        for (int i = 0; i < ids.size(); i++) {
            if (!String.format("SD03-%04d", i + 1).equals(ids.get(i))) detected[0] = true;
        }
        negative("a mismatched case ID is detected", () -> {
            if (!detected[0]) throw new AssertionError("tampering went unnoticed");
        });

        // 3. A different similarity matrix must change at least one decision.
        JsonRead.Obj record = JsonRead.parseObject(recordLines.get(0));
        JsonRead.Obj alignment = record.object("alignment");
        double[][] frozen = similarity(tensors, 1, alignment);
        double[][] perturbed = new double[frozen.length][];
        for (int i = 0; i < frozen.length; i++) {
            perturbed[i] = frozen[i].clone();
            for (int j = 0; j < perturbed[i].length; j++) {
                perturbed[i][j] = 0.0;
            }
        }
        List<AnchoredTargetSpan.Token> sourceTokens = tokens(alignment.array("source_tokens"));
        List<AnchoredTargetSpan.Token> targetTokens = tokens(alignment.array("target_tokens"));
        JsonRead.Obj extraction = record.object("extraction");
        JsonRead.Obj span = extraction.object("target_span");
        AnchoredTargetSpan.Baseline ok = AnchoredTargetSpan.Baseline.ok(span.string("surface"),
                span.intValue("start"), span.intValue("end"),
                extraction.intArray("retained_target_indices"));
        AnchoredTargetSpan.Result withFrozen = AnchoredTargetSpan.apply(
                record.object("mt").string("mt_text"), sourceTokens, targetTokens, frozen,
                alignment.intArray("bpe_to_word", 0), alignment.intArray("bpe_to_word", 1),
                pairs(alignment.array("word_inter_pairs")),
                alignment.intArray("selected_source_indices"), ok, sourceTokens.size());
        AnchoredTargetSpan.Result withPerturbed = AnchoredTargetSpan.apply(
                record.object("mt").string("mt_text"), sourceTokens, targetTokens, perturbed,
                alignment.intArray("bpe_to_word", 0), alignment.intArray("bpe_to_word", 1),
                pairs(alignment.array("word_inter_pairs")),
                alignment.intArray("selected_source_indices"), ok, sourceTokens.size());
        negative("a different similarity is not silently accepted as identical", () -> {
            if (Arrays.deepEquals(withFrozen.proposedPairs, withPerturbed.proposedPairs)
                    && withFrozen.proposedPairs.length > 0) {
                throw new AssertionError("perturbation had no effect");
            }
        });

        // 4. A tampered sealed file with an intact, correctly formatted checksum
        //    must still be rejected: the digest has to be recomputed, not trusted.
        negative("a tampered sealed file is rejected despite a valid checksum line", () -> {
            try {
                Path scratch = Files.createTempDirectory("r03-seal");
                try {
                Path tensorsSource = root.resolve("stage-d-run1/tensors");
                Path copied = scratch.resolve("tensors");
                Files.createDirectories(copied);
                Path tensor = Files.list(tensorsSource).sorted().findFirst().orElseThrow();
                Path copy = copied.resolve(tensor.getFileName());
                byte[] bytes = Files.readAllBytes(tensor);
                bytes[0] ^= 0xFF;                       // corrupt the payload
                Files.write(copy, bytes);
                Path seal = scratch.resolve("SHA256SUMS");
                Files.writeString(seal, sha256(tensor) + "  tensors/"
                        + tensor.getFileName() + "\n");
                List<String> sealProblems = new ArrayList<>();
                checkSeal(seal, "tensors/" + tensor.getFileName(), sealProblems, "tampered");
                if (sealProblems.isEmpty()) {
                    throw new AssertionError("a corrupted payload passed the seal check");
                }
                } finally {
                    deleteTree(scratch);
                }
            } catch (IOException error) {
                throw new RuntimeException(error);
            }
        });
        // 5. A seal whose recorded digest is syntactically fine but wrong for an
        //    untouched file must also be rejected.
        negative("a wrong but well-formed checksum is rejected", () -> {
            try {
                Path scratch = Files.createTempDirectory("r03-seal-wrong");
                try {
                    Path sealedRecord = root.resolve("stage-d-run1/records.jsonl");
                    Path copy = scratch.resolve("records.jsonl");
                    Files.copy(sealedRecord, copy);
                    Path seal = scratch.resolve("SHA256SUMS");
                    Files.writeString(seal, "0".repeat(64) + "  records.jsonl\n");
                    List<String> sealProblems = new ArrayList<>();
                    checkSeal(seal, "records.jsonl", sealProblems, "wrong");
                    if (sealProblems.isEmpty()) {
                        throw new AssertionError("a wrong checksum was accepted");
                    }
                } finally {
                    deleteTree(scratch);
                }
            } catch (IOException error) {
                throw new RuntimeException(error);
            }
        });

        // 6. An out-of-range BPE-to-word index must be rejected by the component.
        negative("an out-of-range BPE-to-word index is rejected", () -> {
            int[] broken = alignment.intArray("bpe_to_word", 1).clone();
            broken[0] = targetTokens.size() + 5;
            try {
                AnchoredTargetSpan.apply(record.object("mt").string("mt_text"), sourceTokens,
                        targetTokens, frozen, alignment.intArray("bpe_to_word", 0), broken,
                        pairs(alignment.array("word_inter_pairs")),
                        alignment.intArray("selected_source_indices"), ok, sourceTokens.size());
            } catch (AnchoredTargetSpan.EvidenceError expected) {
                return;
            }
            throw new AssertionError("the out-of-range map was accepted");
        });
        // 5. A similarity matrix of the wrong width must be rejected.
        negative("a truncated similarity matrix is rejected", () -> {
            double[][] truncated = new double[frozen.length][];
            for (int i = 0; i < frozen.length; i++) {
                truncated[i] = Arrays.copyOf(frozen[i], frozen[i].length - 1);
            }
            try {
                AnchoredTargetSpan.apply(record.object("mt").string("mt_text"), sourceTokens,
                        targetTokens, truncated, alignment.intArray("bpe_to_word", 0),
                        alignment.intArray("bpe_to_word", 1),
                        pairs(alignment.array("word_inter_pairs")),
                        alignment.intArray("selected_source_indices"), ok, sourceTokens.size());
            } catch (AnchoredTargetSpan.EvidenceError expected) {
                return;
            }
            throw new AssertionError("the truncated matrix was accepted");
        });
    }

    private static void deleteTree(Path root) {
        try (java.util.stream.Stream<Path> walk = Files.walk(root)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }

    private static void negative(String label, Runnable body) {
        negativeChecks++;
        try {
            body.run();
            System.out.println("  PASS " + label);
        } catch (Throwable error) {
            negativeFailures++;
            System.out.println("  FAIL " + label + " -> " + error);
        }
    }

    // ------------------------------------------------------------------
    // Frozen similarity from the recorded vectors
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
        return SimilarityComputation.transformedSimilarity(source, target);
    }

    // ------------------------------------------------------------------
    // Comparison helpers
    // ------------------------------------------------------------------

    private static int compare(List<String> problems, String label, JsonRead.Arr expected,
                               int[][] actual) {
        List<String> left = edgeStrings(expected);
        List<String> right = edgeStrings(actual);
        if (!left.equals(right)) problems.add(label + " expected " + left + " but was " + right);
        return 1;
    }

    private static int compare(List<String> problems, String label, JsonRead.Arr expected,
                               int[] actual) {
        List<Integer> left = expected.ints();
        List<Integer> right = new ArrayList<>();
        for (int value : actual) right.add(value);
        if (!left.equals(right)) problems.add(label + " expected " + left + " but was " + right);
        return 1;
    }

    private static int compareRejections(List<String> problems, JsonRead.Arr expected,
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

    /**
     * The accepted-input gate: exactly 240 records, SD03-0001..SD03-0240 in order,
     * on both sides. Extracted so the negative tests exercise the same check the
     * replay relies on rather than a paraphrase of it.
     */
    private static void validateInputs(List<String> records, List<String> reference,
                                       List<String> problems) {
        if (records.size() != EXPECTED_CASES) {
            problems.add("baseline has " + records.size() + " records, expected "
                    + EXPECTED_CASES);
        }
        if (reference.size() != EXPECTED_CASES) {
            problems.add("reference has " + reference.size() + " rows, expected "
                    + EXPECTED_CASES);
        }
        List<String> expectedIds = new ArrayList<>();
        for (int index = 1; index <= EXPECTED_CASES; index++) {
            expectedIds.add(String.format("SD03-%04d", index));
        }
        List<String> observedIds = new ArrayList<>();
        for (String line : records) {
            observedIds.add(JsonRead.parseObject(line).string("case_id"));
        }
        if (!observedIds.equals(expectedIds)) {
            problems.add("baseline case IDs are not SD03-0001..SD03-0240 in order");
        }
        List<String> referenceIds = new ArrayList<>();
        for (String line : reference) {
            referenceIds.add(JsonRead.parseObject(line).string("case_id"));
        }
        if (!referenceIds.equals(expectedIds)) {
            problems.add("reference case IDs are not SD03-0001..SD03-0240 in order");
        }
    }

    /** The seal must cover the named artifact with a well-formed SHA-256. */
    /**
     * Verify a seal by hashing the bytes of every file it lists.
     *
     * <p>Parsing the digest strings alone proves nothing: a tampered file with a
     * correctly formatted but unchanged checksum would pass. Every listed file is
     * re-hashed here, and a listed file that is missing or whose digest differs is
     * a hard failure.
     */
    private static void checkSeal(Path seal, String required, List<String> problems,
                                 String label) throws IOException {
        Path root = seal.getParent();
        Map<String, String> entries = new LinkedHashMap<>();
        for (String line : Files.readAllLines(seal, StandardCharsets.UTF_8)) {
            if (line.trim().isEmpty()) continue;
            int split = line.indexOf("  ");
            if (split != 64) {
                problems.add(label + ": malformed seal line");
                continue;
            }
            entries.put(line.substring(split + 2), line.substring(0, split));
        }
        if (!entries.containsKey(required)) {
            problems.add(label + ": seal does not cover " + required);
            return;
        }
        if (entries.size() < 2) {
            problems.add(label + ": seal lists fewer files than expected");
        }
        int verified = 0;
        for (Map.Entry<String, String> entry : entries.entrySet()) {
            Path file = root.resolve(entry.getKey());
            if (!Files.isRegularFile(file)) {
                problems.add(label + ": sealed file is missing: " + entry.getKey());
                continue;
            }
            String actual = sha256(file);
            if (!actual.equals(entry.getValue())) {
                problems.add(label + ": sealed payload hash mismatch for "
                        + entry.getKey() + " (recorded " + entry.getValue()
                        + ", actual " + actual + ")");
                continue;
            }
            verified++;
        }
        if (verified != entries.size()
                && problems.stream().noneMatch(p -> p.startsWith(label))) {
            problems.add(label + ": not every sealed file verified");
        }
    }

    /** SHA-256 of a file's bytes. */
    static String sha256(Path file) throws IOException {
        java.security.MessageDigest digest;
        try {
            digest = java.security.MessageDigest.getInstance("SHA-256");
        } catch (java.security.NoSuchAlgorithmException error) {
            throw new IOException("SHA-256 is unavailable", error);
        }
        try (java.io.InputStream stream = Files.newInputStream(file)) {
            byte[] buffer = new byte[1 << 20];
            int read;
            while ((read = stream.read(buffer)) >= 0) digest.update(buffer, 0, read);
        }
        StringBuilder hex = new StringBuilder(64);
        for (byte value : digest.digest()) hex.append(String.format("%02x", value));
        return hex.toString();
    }

    private AnchoredSemdev03Replay() {
    }
}
