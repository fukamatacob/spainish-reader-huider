package net.awkay.spanishreader.diagnostic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Anchored Target Span: exact port of the frozen research candidate.
 *
 * <p>This class is deliberately free of every Android, JNI and ONNX Runtime
 * dependency. It is a pure function of already-computed inputs, so it can be
 * compiled and exercised on a plain JVM and unit-tested without a device.
 *
 * <p>The port follows {@code anchored-target-span-01/anchored_span.py} and the
 * immutable proposal pass {@code recover_unowned_targets} of
 * {@code semdev-unowned-target-recovery-01/adapter.py}, and the frozen target
 * extraction rule of {@code simalign-desktop-01/simalign_core.py}.
 *
 * <p>Fixed behaviour, no parameters:
 * <ol>
 *   <li>Propose an edge for a target word only when it is globally unowned, is
 *       lexical, every one of its BPE pieces has a finite strictly positive
 *       maximum over the transformed similarity, every tied maximum projects to
 *       one lexical source word, and all pieces agree on that word.</li>
 *   <li>Keep only proposals whose source endpoint is in the original selected
 *       source indices.</li>
 *   <li>Let B be the lexical target tokens retained by the baseline extraction
 *       and P the eligible proposal targets. In B union P take the maximal
 *       consecutive lexical component that contains B.</li>
 *   <li>Admit only proposals whose target lies in that component, merge with the
 *       complete original pair set, and extract with the original selected
 *       source indices.</li>
 * </ol>
 *
 * <p>Punctuation never forms a lexical gap. An ABSTAIN or ERROR baseline is
 * preserved verbatim and is never retried. An OK baseline that would become
 * non-OK raises {@link InvariantViolation}; it is never silently restored.
 */
final class AnchoredTargetSpan {

    /** Rejection reasons, identical to the accepted Python constants. */
    static final String REASON_UNSELECTED_SOURCE = "UNSELECTED_SOURCE_WORD";
    static final String REASON_OUTSIDE_COMPONENT = "OUTSIDE_ANCHORED_COMPONENT";
    static final String REASON_NONPOSITIVE = "NONPOSITIVE_EVIDENCE";
    static final String REASON_TIE_ACROSS = "TIE_ACROSS_SOURCE_WORDS";
    static final String REASON_SOURCE_NONLEXICAL = "SOURCE_NOT_LEXICAL";
    static final String REASON_DIVERGENT = "DIVERGENT_PIECE_OWNERS";

    static final String STATUS_OK = "OK";
    static final String STATUS_ABSTAIN = "ABSTAIN";
    static final String STATUS_ERROR = "ERROR";

    private AnchoredTargetSpan() {
    }

    /** One word token with its frozen lexical classification and UTF-16 range. */
    static final class Token {
        final int index;
        final String surface;
        final int start;
        final int end;
        final boolean lexical;

        Token(int index, String surface, int start, int end, boolean lexical) {
            this.index = index;
            this.surface = surface;
            this.start = start;
            this.end = end;
            this.lexical = lexical;
        }
    }

    /** A baseline extraction, reduced to the fields Anchored needs. */
    static final class Baseline {
        final String status;
        final String abstentionReason;
        final int[] retainedTargetIndices;
        final String surface;
        final int start;
        final int end;

        private Baseline(String status, String abstentionReason, int[] retainedTargetIndices,
                         String surface, int start, int end) {
            this.status = status;
            this.abstentionReason = abstentionReason;
            this.retainedTargetIndices = retainedTargetIndices;
            this.surface = surface;
            this.start = start;
            this.end = end;
        }

        /** A baseline that must be preserved unchanged; it is never re-attempted. */
        static Baseline preserved(String status, String reason) {
            return new Baseline(status, reason, new int[0], null, 0, 0);
        }

        /** An OK baseline. The retained indices must be the frozen extractor's. */
        static Baseline ok(String surface, int start, int end, int[] retainedTargetIndices) {
            return new Baseline(STATUS_OK, null, retainedTargetIndices.clone(),
                    surface, start, end);
        }
    }

    /** The frozen extraction outcome. */
    static final class Extraction {
        final String status;
        final String reason;
        final String surface;
        final int start;
        final int end;
        final int[] linkedTargetIndices;
        final int[] retainedTargetIndices;

        Extraction(String status, String reason, String surface, int start, int end,
                   int[] linkedTargetIndices, int[] retainedTargetIndices) {
            this.status = status;
            this.reason = reason;
            this.surface = surface;
            this.start = start;
            this.end = end;
            this.linkedTargetIndices = linkedTargetIndices;
            this.retainedTargetIndices = retainedTargetIndices;
        }

        boolean ok() {
            return STATUS_OK.equals(status);
        }
    }

    /** One proposal classification, retained for evidence. */
    static final class Rejected {
        final int[] edge;
        final String reason;

        Rejected(int[] edge, String reason) {
            this.edge = new int[]{edge[0], edge[1]};
            this.reason = reason;
        }
    }

    /** One proposal-pass audit row, mirroring the Python audit structure. */
    static final class ProposalAudit {
        final int targetWord;
        final String status;
        final String reason;
        final int sourceWord;
        final List<String> reasonsAll;
        final List<PieceAudit> pieces;

        ProposalAudit(int targetWord, String status, String reason, int sourceWord,
                      List<String> reasonsAll, List<PieceAudit> pieces) {
            this.targetWord = targetWord;
            this.status = status;
            this.reason = reason;
            this.sourceWord = sourceWord;
            this.reasonsAll = Collections.unmodifiableList(new ArrayList<>(reasonsAll));
            this.pieces = Collections.unmodifiableList(new ArrayList<>(pieces));
        }
    }

    /** Per-piece evidence of the proposal pass. */
    static final class PieceAudit {
        final int targetPiece;
        final double maxCosine;
        final int[] tieSourcePieces;
        final int[] tieSourceWords;
        final String status;

        PieceAudit(int targetPiece, double maxCosine, int[] tieSourcePieces,
                   int[] tieSourceWords, String status) {
            this.targetPiece = targetPiece;
            this.maxCosine = maxCosine;
            this.tieSourcePieces = tieSourcePieces.clone();
            this.tieSourceWords = tieSourceWords.clone();
            this.status = status;
        }
    }

    /** The complete anchored outcome for one case. */
    static final class Result {
        final Extraction baseline;
        final Extraction candidate;
        final int[] selectedSourceIndices;
        final int[] anchorTargetTokens;
        final int[] anchoredComponent;
        final int[] eligibleEdges;
        final int[] admittedEdges;
        final List<Rejected> rejectedProposals;
        final List<ProposalAudit> proposalAudit;
        final int[][] proposedPairs;
        final int[][] candidatePairs;
        final boolean attempted;
        final boolean changedPrimary;

        Result(Extraction baseline, Extraction candidate, int[] selectedSourceIndices,
               int[] anchorTargetTokens, int[] anchoredComponent, int[] eligibleEdges,
               int[] admittedEdges, List<Rejected> rejectedProposals,
               List<ProposalAudit> proposalAudit, int[][] proposedPairs,
               int[][] candidatePairs, boolean attempted, boolean changedPrimary) {
            this.baseline = baseline;
            this.candidate = candidate;
            this.selectedSourceIndices = selectedSourceIndices.clone();
            this.anchorTargetTokens = anchorTargetTokens.clone();
            this.anchoredComponent = anchoredComponent.clone();
            this.eligibleEdges = eligibleEdges.clone();
            this.admittedEdges = admittedEdges.clone();
            this.rejectedProposals = Collections.unmodifiableList(new ArrayList<>(rejectedProposals));
            this.proposalAudit = Collections.unmodifiableList(new ArrayList<>(proposalAudit));
            this.proposedPairs = copyPairs(proposedPairs);
            this.candidatePairs = copyPairs(candidatePairs);
            this.attempted = attempted;
            this.changedPrimary = changedPrimary;
        }

        private static int[][] copyPairs(int[][] pairs) {
            int[][] copy = new int[pairs.length][];
            for (int i = 0; i < pairs.length; i++) copy[i] = new int[]{pairs[i][0], pairs[i][1]};
            return copy;
        }
    }

    /** An OK baseline became non-OK: a blocker, never a reason to fall back. */
    static final class InvariantViolation extends IllegalStateException {
        InvariantViolation(String message) {
            super(message);
        }
    }

    /** Malformed inputs are rejected before any indexing. */
    static final class EvidenceError extends IllegalArgumentException {
        EvidenceError(String message) {
            super(message);
        }
    }

    // ------------------------------------------------------------------
    // Entry point
    // ------------------------------------------------------------------

    /**
     * Run the frozen anchored candidate for one case.
     *
     * @param targetText            the MT target text (UTF-16 indexing)
     * @param sourceTokens          source words with offsets and lexical flags
     * @param targetTokens          target words with offsets and lexical flags
     * @param sim                   transformed SimAlign similarity, [sourceBpe, targetBpe]
     * @param sourceMap             source BPE piece to source word
     * @param targetMap             target BPE piece to target word
     * @param originalPairs         the complete baseline Mutual ArgMax word pairs
     * @param selectedSourceIndices the original selected source word indices
     * @param baseline              the baseline extraction
     * @param sourceCount           source word count for pair validation
     */
    static Result apply(String targetText,
                        List<Token> sourceTokens,
                        List<Token> targetTokens,
                        double[][] sim,
                        int[] sourceMap,
                        int[] targetMap,
                        int[][] originalPairs,
                        int[] selectedSourceIndices,
                        Baseline baseline,
                        int sourceCount) {
        require(targetText != null, "targetText is null");
        require(sourceTokens != null && targetTokens != null, "tokens are null");
        require(baseline != null, "baseline is null");
        require(selectedSourceIndices != null, "selected source indices are null");

        if (!STATUS_OK.equals(baseline.status)) {
            // ABSTAIN and ERROR are preserved verbatim: no proposals, no
            // extraction, no retry. The baseline pair set is carried through
            // unchanged, exactly as the accepted Python paired rows do.
            Extraction preserved = new Extraction(baseline.status, baseline.abstentionReason,
                    null, 0, 0, new int[0], new int[0]);
            return new Result(preserved, preserved, selectedSourceIndices,
                    new int[0], new int[0], new int[0], new int[0],
                    Collections.emptyList(), Collections.emptyList(),
                    new int[0][],
                    originalPairs == null ? new int[0][] : originalPairs, false, false);
        }

        List<ProposalAudit> audit = new ArrayList<>();
        List<int[]> proposed = recoverUnownedTargets(
                sim, sourceTokens, targetTokens, sourceMap, targetMap, originalPairs, audit);

        int[] selected = validateSelected(selectedSourceIndices, sourceCount);
        Set<Integer> selectedSet = new HashSet<>();
        for (int index : selected) selectedSet.add(index);

        List<int[]> eligible = new ArrayList<>();
        List<Rejected> rejected = new ArrayList<>();
        for (int[] edge : proposed) {
            if (!selectedSet.contains(edge[0])) {
                rejected.add(new Rejected(edge, REASON_UNSELECTED_SOURCE));
                continue;
            }
            eligible.add(new int[]{edge[0], edge[1]});
        }

        int[] anchor = baselineLexicalAnchor(targetTokens, baseline.retainedTargetIndices);
        int[] component = anchoredComponent(targetTokens, anchor, eligible);

        Set<Integer> componentSet = new HashSet<>();
        for (int token : component) componentSet.add(token);

        List<int[]> admitted = new ArrayList<>();
        for (int[] edge : eligible) {
            if (componentSet.contains(edge[1])) {
                admitted.add(new int[]{edge[0], edge[1]});
            } else {
                rejected.add(new Rejected(edge, REASON_OUTSIDE_COMPONENT));
            }
        }
        admitted.sort(AnchoredTargetSpan::compareEdge);
        rejected.sort((left, right) -> {
            int byEdge = compareEdge(left.edge, right.edge);
            return byEdge != 0 ? byEdge : left.reason.compareTo(right.reason);
        });

        int[][] merged = candidatePairs(originalPairs, admitted);

        Extraction candidate = extractTargetSpan(targetText, targetTokens, merged,
                sourceCount, selected);
        if (!candidate.ok()) {
            throw new InvariantViolation(
                    "OK baseline became " + candidate.status + " (" + candidate.reason
                            + "); the anchored extension must not create gaps or empty spans");
        }

        // The baseline extraction object is the authority for the baseline
        // primary. Using it directly (rather than re-deriving it) guarantees the
        // baseline outcome of this component can never drift from the accepted
        // pipeline that produced it.
        boolean changedPrimary = !equalNullable(baseline.surface, candidate.surface);

        return new Result(preservedExtraction(baseline), candidate, selected, anchor, component,
                flatten(eligible), flatten(admitted), rejected, audit,
                proposed.toArray(new int[0][]), merged, true, changedPrimary);
    }

    /** Project the caller's baseline record onto the frozen extraction shape. */
    private static Extraction preservedExtraction(Baseline baseline) {
        return new Extraction(baseline.status, baseline.abstentionReason,
                baseline.surface, baseline.start, baseline.end,
                new int[0], baseline.retainedTargetIndices.clone());
    }

    // ------------------------------------------------------------------
    // 1. The immutable proposal pass
    // ------------------------------------------------------------------

    /**
     * Exact port of {@code recover_unowned_targets}.
     *
     * <p>A target word is eligible only when it has no incoming original word
     * pair and is lexical. Every one of its BPE pieces must have a finite,
     * strictly positive maximum over all source BPE pieces, all tied maximizing
     * source positions must project to one lexical source word, and every piece
     * must agree on that word. Existing edges are never reassigned and no chains
     * are followed.
     */
    static List<int[]> recoverUnownedTargets(double[][] sim,
                                             List<Token> sourceTokens,
                                             List<Token> targetTokens,
                                             int[] sourceMap,
                                             int[] targetMap,
                                             int[][] originalPairs,
                                             List<ProposalAudit> auditOut) {
        require(sim != null, "similarity is null");
        require(sourceMap != null && targetMap != null, "word maps are null");
        require(originalPairs != null, "original pairs are null");

        validatePairs(originalPairs, sourceTokens.size(), targetTokens.size(), "original pairs");
        validateWordMap(sourceMap, sourceTokens.size(), "source map");
        validateWordMap(targetMap, targetTokens.size(), "target map");
        require(sourceMap.length > 0 && targetMap.length > 0, "alignment side has no BPE pieces");
        require(sim.length == sourceMap.length && (sim.length == 0 || sim[0].length == targetMap.length),
                "similarity shape does not match maps");

        boolean anyNonFinite = false;
        for (double[] row : sim) {
            require(row != null && row.length == targetMap.length, "similarity row width mismatch");
            for (double value : row) {
                if (!Double.isFinite(value)) {
                    anyNonFinite = true;
                    break;
                }
            }
            if (anyNonFinite) break;
        }
        require(!anyNonFinite, "similarity contains non-finite values");

        Map<Integer, List<Integer>> pieces = targetPieces(targetMap, targetTokens.size());
        Set<Integer> owned = new HashSet<>();
        for (int[] pair : originalPairs) owned.add(pair[1]);

        List<int[]> added = new ArrayList<>();
        for (int targetWord = 0; targetWord < targetTokens.size(); targetWord++) {
            if (owned.contains(targetWord)) continue;
            if (!targetTokens.get(targetWord).lexical) continue;

            Set<Integer> owners = new LinkedHashSet<>();
            List<PieceAudit> pieceRows = new ArrayList<>();
            List<String> reasons = new ArrayList<>();

            for (int position : pieces.get(targetWord)) {
                double maximum = Double.NEGATIVE_INFINITY;
                for (int i = 0; i < sim.length; i++) {
                    if (sim[i][position] > maximum) maximum = sim[i][position];
                }
                List<Integer> ties = new ArrayList<>();
                for (int i = 0; i < sim.length; i++) {
                    if (sim[i][position] == maximum) ties.add(i);
                }
                TreeSet<Integer> words = new TreeSet<>();
                for (int tie : ties) words.add(sourceMap[tie]);

                if (!Double.isFinite(maximum) || maximum <= 0.0) {
                    pieceRows.add(new PieceAudit(position, maximum,
                            toArray(ties), toArray(new ArrayList<>(words)), REASON_NONPOSITIVE));
                    reasons.add(REASON_NONPOSITIVE);
                    continue;
                }
                if (words.size() != 1) {
                    pieceRows.add(new PieceAudit(position, maximum,
                            toArray(ties), toArray(new ArrayList<>(words)), REASON_TIE_ACROSS));
                    reasons.add(REASON_TIE_ACROSS);
                    continue;
                }
                int owner = words.first();
                if (!sourceTokens.get(owner).lexical) {
                    pieceRows.add(new PieceAudit(position, maximum,
                            toArray(ties), toArray(new ArrayList<>(words)), REASON_SOURCE_NONLEXICAL));
                    reasons.add(REASON_SOURCE_NONLEXICAL);
                    continue;
                }
                pieceRows.add(new PieceAudit(position, maximum,
                        toArray(ties), toArray(new ArrayList<>(words)), "ELIGIBLE"));
                owners.add(owner);
            }

            if (reasons.isEmpty() && owners.size() != 1) reasons.add(REASON_DIVERGENT);
            if (!reasons.isEmpty()) {
                auditOut.add(new ProposalAudit(targetWord, "REJECTED", reasons.get(0),
                        -1, reasons, pieceRows));
                continue;
            }
            int owner = owners.iterator().next();
            added.add(new int[]{owner, targetWord});
            auditOut.add(new ProposalAudit(targetWord, "ADDED", null, owner,
                    Collections.emptyList(), pieceRows));
        }
        return added;
    }

    // ------------------------------------------------------------------
    // 2. The anchored filter
    // ------------------------------------------------------------------

    /** Token positions of lexical target words, in ascending token order. */
    static int[] lexicalTargetPositions(List<Token> targetTokens) {
        List<Integer> positions = new ArrayList<>();
        for (int position = 0; position < targetTokens.size(); position++) {
            Token token = targetTokens.get(position);
            require(token.index == position,
                    "target token index " + token.index + " != position " + position);
            if (token.lexical) positions.add(position);
        }
        return toArray(positions);
    }

    /** B: the lexical target tokens retained by the baseline extraction. */
    static int[] baselineLexicalAnchor(List<Token> targetTokens, int[] retainedTargetIndices) {
        require(retainedTargetIndices != null && retainedTargetIndices.length > 0,
                "OK baseline has no retained target indices");
        Set<Integer> lexical = new HashSet<>();
        for (int position : lexicalTargetPositions(targetTokens)) lexical.add(position);
        List<Integer> anchor = new ArrayList<>();
        for (int position : retainedTargetIndices) {
            if (lexical.contains(position)) anchor.add(position);
        }
        require(!anchor.isEmpty(), "OK baseline retains no lexical target token");
        for (int i = 1; i < anchor.size(); i++) {
            require(anchor.get(i - 1) < anchor.get(i), "baseline retained indices are not ascending");
        }
        return toArray(anchor);
    }

    /**
     * Maximal consecutive lexical component containing the anchor.
     *
     * <p>The component is computed in lexical-target order, so punctuation can
     * never form a lexical gap. It is grown as far as the eligible proposal
     * targets allow on each side.
     */
    static int[] anchoredComponent(List<Token> targetTokens, int[] anchor, List<int[]> proposalTargets) {
        int[] lexical = lexicalTargetPositions(targetTokens);
        Map<Integer, Integer> orderOf = new LinkedHashMap<>();
        for (int order = 0; order < lexical.length; order++) orderOf.put(lexical[order], order);

        int[] anchorOrders = new int[anchor.length];
        for (int i = 0; i < anchor.length; i++) {
            Integer order = orderOf.get(anchor[i]);
            require(order != null, "anchor token " + anchor[i] + " is not lexical");
            anchorOrders[i] = order;
        }
        for (int i = 1; i < anchorOrders.length; i++) {
            require(anchorOrders[i] == anchorOrders[i - 1] + 1,
                    "baseline anchor is not contiguous in lexical-target order");
        }

        Set<Integer> members = new HashSet<>();
        for (int[] edge : proposalTargets) {
            Integer rank = orderOf.get(edge[1]);
            if (rank != null) members.add(rank);
        }

        int low = anchorOrders[0];
        int high = anchorOrders[anchorOrders.length - 1];
        while (low - 1 >= 0 && members.contains(low - 1)) low--;
        while (high + 1 < lexical.length && members.contains(high + 1)) high++;

        int[] component = new int[high - low + 1];
        for (int i = low; i <= high; i++) component[i - low] = lexical[i];
        return component;
    }

    // ------------------------------------------------------------------
    // 3. Merge and extract
    // ------------------------------------------------------------------

    /** Union of original and admitted edges, sorted, originals preserved. */
    static int[][] candidatePairs(int[][] originalPairs, List<int[]> admitted) {
        TreeSet<Long> merged = new TreeSet<>();
        for (int[] pair : originalPairs) merged.add(key(pair[0], pair[1]));
        for (int[] pair : admitted) merged.add(key(pair[0], pair[1]));
        int[][] pairs = new int[merged.size()][];
        int index = 0;
        for (long key : merged) {
            pairs[index++] = new int[]{(int) (key >>> 32), (int) key};
        }
        for (int[] original : originalPairs) {
            boolean present = false;
            for (int[] pair : pairs) {
                if (pair[0] == original[0] && pair[1] == original[1]) {
                    present = true;
                    break;
                }
            }
            require(present, "original edges were dropped");
        }
        require(pairs.length == originalPairs.length + admitted.size(),
                "an admitted edge duplicated an existing edge");
        return pairs;
    }

    /**
     * The frozen lexical extraction rule.
     *
     * <p>Identical to {@code extract_target_span} in {@code simalign_core.py}:
     * link targets of selected sources, trim leading and trailing punctuation,
     * abstain when nothing remains or a lexical gap exists, otherwise return the
     * exact UTF-16 span from the first to the last retained token.
     */
    static Extraction extractTargetSpan(String targetText, List<Token> targetTokens,
                                        int[][] pairs, int sourceCount,
                                        int[] selectedSourceIndices) {
        int[] selected = validateSelected(selectedSourceIndices, sourceCount);
        Set<Integer> selectedSet = new HashSet<>();
        for (int index : selected) selectedSet.add(index);

        require(pairs != null, "pairs are null");
        TreeSet<Integer> linkedSet = new TreeSet<>();
        for (int[] pair : pairs) {
            require(pair != null && pair.length == 2, "alignment pair is not a pair");
            require(pair[0] >= 0 && pair[0] < sourceCount, "source pair out of range");
            require(pair[1] >= 0 && pair[1] < targetTokens.size(), "target pair out of range");
            if (selectedSet.contains(pair[0])) linkedSet.add(pair[1]);
        }
        List<Integer> linked = new ArrayList<>(linkedSet);
        int[] linkedArray = toArray(linked);

        List<Integer> retained = new ArrayList<>(linked);
        while (!retained.isEmpty() && !targetTokens.get(retained.get(0)).lexical) retained.remove(0);
        while (!retained.isEmpty()
                && !targetTokens.get(retained.get(retained.size() - 1)).lexical) {
            retained.remove(retained.size() - 1);
        }
        int[] retainedArray = toArray(retained);

        if (retained.isEmpty()) {
            return new Extraction(STATUS_ABSTAIN, "NO_ALIGNED_TARGET_TOKEN",
                    null, 0, 0, linkedArray, retainedArray);
        }
        Set<Integer> retainedSet = new HashSet<>(retained);
        for (int index = retained.get(0); index <= retained.get(retained.size() - 1); index++) {
            if (!retainedSet.contains(index) && targetTokens.get(index).lexical) {
                return new Extraction(STATUS_ABSTAIN, "DISCONTIGUOUS_TARGET_ALIGNMENT",
                        null, 0, 0, linkedArray, retainedArray);
            }
        }
        int start = targetTokens.get(retained.get(0)).start;
        int end = targetTokens.get(retained.get(retained.size() - 1)).end;
        String surface = utf16Slice(targetText, start, end);
        if (surface.isEmpty()) throw new EvidenceError("empty target span");
        return new Extraction(STATUS_OK, null, surface, start, end, linkedArray, retainedArray);
    }

    /** Exact UTF-16 slice with surrogate-pair boundary checks. */
    static String utf16Slice(String text, int start, int end) {
        require(start >= 0 && end >= start && end <= text.length(),
                "UTF-16 range out of bounds");
        require(!(start > 0 && Character.isLowSurrogate(text.charAt(start))
                        && Character.isHighSurrogate(text.charAt(start - 1))),
                "UTF-16 range splits a surrogate pair");
        require(!(end < text.length() && Character.isLowSurrogate(text.charAt(end))
                        && Character.isHighSurrogate(text.charAt(end - 1))),
                "UTF-16 range splits a surrogate pair");
        return text.substring(start, end);
    }

    // ------------------------------------------------------------------
    // Validation helpers
    // ------------------------------------------------------------------

    private static void validatePairs(int[][] pairs, int sourceCount, int targetCount, String label) {
        require(sourceCount >= 0 && targetCount >= 0, label + " negative count");
        for (int[] pair : pairs) {
            require(pair != null && pair.length == 2, label + ": pair is not a 2-item sequence");
            require(pair[0] >= 0 && pair[0] < sourceCount,
                    label + ": source index " + pair[0] + " out of range");
            require(pair[1] >= 0 && pair[1] < targetCount,
                    label + ": target index " + pair[1] + " out of range");
        }
    }

    private static void validateWordMap(int[] mapping, int tokenCount, String label) {
        require(tokenCount > 0, label + ": token_count must be positive");
        require(mapping.length > 0, label + ": map is empty");
        Set<Integer> covered = new HashSet<>();
        for (int position = 0; position < mapping.length; position++) {
            int word = mapping[position];
            require(word >= 0 && word < tokenCount,
                    label + ": word index " + word + " at position " + position + " out of range");
            covered.add(word);
        }
        require(covered.size() == tokenCount, label + " does not cover every word");
    }

    /** Group target BPE positions by target word, in ascending position order. */
    private static Map<Integer, List<Integer>> targetPieces(int[] targetMap, int targetCount) {
        Map<Integer, List<Integer>> pieces = new LinkedHashMap<>();
        for (int position = 0; position < targetMap.length; position++) {
            int word = targetMap[position];
            require(word >= 0 && word < targetCount,
                    "target BPE map index " + word + " out of range");
            pieces.computeIfAbsent(word, ignored -> new ArrayList<>()).add(position);
        }
        for (int word = 0; word < targetCount; word++) {
            require(pieces.containsKey(word), "target BPE map does not cover every target word");
        }
        return pieces;
    }

    private static int[] validateSelected(int[] selected, int sourceCount) {
        require(selected != null, "selected source indices are null");
        int[] copy = selected.clone();
        for (int index : copy) {
            require(index >= 0 && index < sourceCount,
                    "selected source index " + index + " out of range");
        }
        return copy;
    }

    // ------------------------------------------------------------------
    // Small utilities
    // ------------------------------------------------------------------

    private static void require(boolean condition, String message) {
        if (!condition) throw new EvidenceError(message);
    }

    private static int compareEdge(int[] left, int[] right) {
        if (left[0] != right[0]) return Integer.compare(left[0], right[0]);
        return Integer.compare(left[1], right[1]);
    }

    private static long key(int source, int target) {
        return ((long) source << 32) | (target & 0xffffffffL);
    }

    private static int[] toArray(List<Integer> values) {
        int[] out = new int[values.size()];
        for (int i = 0; i < out.length; i++) out[i] = values.get(i);
        return out;
    }

    private static int[] flatten(List<int[]> edges) {
        int[] out = new int[edges.size() * 2];
        for (int i = 0; i < edges.size(); i++) {
            out[2 * i] = edges.get(i)[0];
            out[2 * i + 1] = edges.get(i)[1];
        }
        return out;
    }

    private static boolean equalNullable(String left, String right) {
        return left == null ? right == null : left.equals(right);
    }

    /** Convenience for tests and evidence: a copy of a two-column edge list. */
    static int[][] edges(int... flat) {
        require(flat.length % 2 == 0, "edge list must contain pairs");
        int[][] edges = new int[flat.length / 2][];
        for (int i = 0; i < edges.length; i++) {
            edges[i] = new int[]{flat[2 * i], flat[2 * i + 1]};
        }
        return edges;
    }

    /** Sorted, de-duplicated copy of an edge list; handy in assertions. */
    static List<int[]> sortedEdges(int[][] edges) {
        List<int[]> copy = new ArrayList<>();
        for (int[] edge : edges) copy.add(new int[]{edge[0], edge[1]});
        copy.sort(AnchoredTargetSpan::compareEdge);
        return copy;
    }

    static List<String> describe(int[][] edges) {
        List<String> out = new ArrayList<>();
        for (int[] edge : edges) out.add(edge[0] + ":" + edge[1]);
        return out;
    }

    static String describe(int[] values) {
        return Arrays.toString(values);
    }
}
