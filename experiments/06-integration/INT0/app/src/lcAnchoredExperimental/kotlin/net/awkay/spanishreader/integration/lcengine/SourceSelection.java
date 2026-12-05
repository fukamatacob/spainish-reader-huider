package net.awkay.spanishreader.integration.lcengine;

import java.util.ArrayList;
import java.util.List;

/**
 * The accepted source-selection sequence, isolated from Android.
 *
 * <p>Exactly the frozen order:
 *
 * <ol>
 *   <li>tokenize the exact context;</li>
 *   <li>{@link UInventory#select} over the tap span;</li>
 *   <li>the overlapping source token indices of the selected U-LONGEST span;</li>
 *   <li>the preserved {@code NO_SOURCE_TOKEN_OVERLAP} and
 *       {@code NO_LEXICAL_SOURCE_TOKEN} conditions.</li>
 * </ol>
 *
 * <p>It carries no model, no JNI and no Android type, so the sequence the Reader
 * runs is directly executable on a plain JVM.
 */
public final class SourceSelection {

    public static final String NO_SOURCE_TOKEN_OVERLAP = "NO_SOURCE_TOKEN_OVERLAP";
    public static final String NO_LEXICAL_SOURCE_TOKEN = "NO_LEXICAL_SOURCE_TOKEN";

    /** The selection plus the gate result that decides whether inference runs. */
    public static final class Selection {
        public final List<Tokenizer.Token> tokens;
        public final UInventory.Selection selected;
        /** Overlapping source indices; empty when the gate rejected the span. */
        public final int[] sourceIndices;
        /** Null when the span is lexical; otherwise the preserved abstention reason. */
        public final String gate;

        Selection(List<Tokenizer.Token> tokens, UInventory.Selection selected,
                  int[] sourceIndices, String gate) {
            this.tokens = tokens;
            this.selected = selected;
            this.sourceIndices = sourceIndices;
            this.gate = gate;
        }

        public boolean lexical() {
            return gate == null;
        }

        /** The exact source form; a substring of the context, never a token join. */
        public String surface(String contextText) {
            return contextText.substring(selected.start, selected.end);
        }

        /** True when more than one source word is covered by the selected span. */
        public boolean multiword() {
            return sourceIndices.length > 1;
        }

        /** Context-relative spans of the source words in the selected unit. */
        public List<int[]> segments() {
            List<int[]> out = new ArrayList<>(sourceIndices.length);
            for (int index : sourceIndices) {
                Tokenizer.Token token = tokens.get(index);
                out.add(new int[]{token.start, token.end});
            }
            return out;
        }
    }

    private SourceSelection() {
    }

    /**
     * Run the accepted sequence for one tap.
     *
     * @throws IllegalArgumentException when the tap overlaps no source token, which
     *     is the accepted rejection rather than a silent TAP_ONLY fallback.
     */
    public static Selection select(UInventory inventory, String contextText,
                                   int tapStart, int tapEnd) {
        return select(inventory, contextText, Tokenizer.tokenize(contextText), tapStart, tapEnd);
    }

    /**
     * The same sequence over an already tokenized context.
     *
     * <p>It exists so the accepted selection and its gates can be executed on a
     * plain JVM, where the Android ICU normalizer behind [Tokenizer] is not
     * available. The tokens must be the frozen tokenizer's output; production
     * always uses the overload above.
     */
    public static Selection select(UInventory inventory, String contextText,
                                   List<Tokenizer.Token> tokens, int tapStart, int tapEnd) {
        UInventory.Selection selected = inventory.select(contextText, tokens, tapStart, tapEnd);
        int[] indices = SimAlign.overlappingSourceIndices(tokens, selected.start, selected.end);
        if (indices.length == 0) {
            return new Selection(tokens, selected, indices, NO_SOURCE_TOKEN_OVERLAP);
        }
        boolean anyLexical = false;
        for (int index : indices) anyLexical |= tokens.get(index).lexical;
        if (!anyLexical) {
            return new Selection(tokens, selected, indices, NO_LEXICAL_SOURCE_TOKEN);
        }
        return new Selection(tokens, selected, indices, null);
    }
}
