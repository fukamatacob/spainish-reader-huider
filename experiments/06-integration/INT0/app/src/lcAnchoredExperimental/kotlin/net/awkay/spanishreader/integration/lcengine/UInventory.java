package net.awkay.spanishreader.integration.lcengine;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Exact port of the frozen U-LONGEST selection rule (mwe_core.py):
 * generate every inventory sequence covering the tap, keep the candidate with
 * the highest lexical-token count, and use the tap span when that choice is
 * ambiguous.
 *
 * <p>Ported from the accepted #131 {@code net.awkay.spanishreader.diagnostic.UInventory};
 * the body is unchanged. Only the package and the visibility needed by the
 * engine in another package were adapted.
 */
public final class UInventory {
    private final Set<String> sequences = new HashSet<>();
    private int maxTokens = 0;

    public static final class Selection {
        public final String status;
        public final String surface;
        public final int start;
        public final int end;
        public final boolean selectedIsTap;
        public final String candidateStatus;
        public final int candidateCount;

        Selection(String status, String surface, int start, int end, boolean selectedIsTap,
                  String candidateStatus, int candidateCount) {
            this.status = status;
            this.surface = surface;
            this.start = start;
            this.end = end;
            this.selectedIsTap = selectedIsTap;
            this.candidateStatus = candidateStatus;
            this.candidateCount = candidateCount;
        }
    }

    public void load(InputStream in) throws IOException {
        sequences.clear();
        maxTokens = 0;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty()) continue;
                sequences.add(line);
                int count = 1;
                for (int i = 0; i < line.length(); i++) if (line.charAt(i) == ' ') count++;
                if (count > maxTokens) maxTokens = count;
            }
        }
        if (sequences.isEmpty()) throw new IOException("empty U inventory");
    }

    public int sequenceCount() {
        return sequences.size();
    }

    public int maxTokens() {
        return maxTokens;
    }

    public Selection select(String sentence, List<Tokenizer.Token> tokens, int tapStart, int tapEnd) {
        int tapStartToken = -1;
        int tapEndToken = -1;
        for (Tokenizer.Token token : tokens) {
            if (token.start < tapEnd && token.end > tapStart) {
                if (tapStartToken < 0) tapStartToken = token.index;
                tapEndToken = token.index;
            }
        }
        if (tapStartToken < 0) {
            throw new IllegalArgumentException("tap overlaps no source token");
        }

        Map<String, int[]> candidates = new LinkedHashMap<>();
        StringBuilder key = new StringBuilder();
        for (int start = 0; start <= tapStartToken; start++) {
            key.setLength(0);
            for (int end = start; end < tokens.size() && end < start + maxTokens; end++) {
                if (end > start) key.append(' ');
                key.append(tokens.get(end).normalized);
                if (start <= tapStartToken && end >= tapEndToken && sequences.contains(key.toString())) {
                    String spanKey = start + ":" + end;
                    if (!candidates.containsKey(spanKey)) candidates.put(spanKey, new int[]{start, end});
                }
            }
        }

        String candidateStatus;
        if (candidates.isEmpty()) {
            candidateStatus = "NO_CANDIDATE";
        } else {
            candidateStatus = candidates.size() == 1 ? "UNIQUE" : "MULTIPLE";
        }

        if (candidates.isEmpty()) {
            return new Selection("TAP_ONLY", utf16Slice(sentence, tapStart, tapEnd),
                    tapStart, tapEnd, true, candidateStatus, 0);
        }

        int maximum = -1;
        List<int[]> top = new ArrayList<>();
        for (int[] span : candidates.values()) {
            int lexical = 0;
            for (int i = span[0]; i <= span[1]; i++) if (tokens.get(i).lexical) lexical++;
            if (lexical > maximum) {
                maximum = lexical;
                top.clear();
                top.add(span);
            } else if (lexical == maximum) {
                top.add(span);
            }
        }
        if (top.size() == 1) {
            int[] span = top.get(0);
            int start = tokens.get(span[0]).start;
            int end = tokens.get(span[1]).end;
            return new Selection("EXPRESSION_SELECTED", utf16Slice(sentence, start, end),
                    start, end, false, candidateStatus, candidates.size());
        }
        return new Selection("AMBIGUOUS", utf16Slice(sentence, tapStart, tapEnd),
                tapStart, tapEnd, true, candidateStatus, candidates.size());
    }

    private static String utf16Slice(String text, int start, int end) {
        return text.substring(start, end);
    }
}
