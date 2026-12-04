package net.awkay.spanishreader.integration.lcengine;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Frozen word tokenizer and the BERT WordPiece tokenizer used by the accepted
 * SimAlign pipeline. The word tokenizer is the same Unicode regex as
 * simalign_core.py / mwe_core.py.
 */
public final class Tokenizer {
    private static final String UNICODE_SPACE =
            "\\u0009-\\u000D\\u0020\\u0085\\u00A0\\u1680\\u2000-\\u200A"
                    + "\\u2028\\u2029\\u202F\\u205F\\u3000";
    private static final Pattern TOKEN_RE = Pattern.compile(
            "[\\p{L}\\p{M}\\p{N}]+(?:['\u2019][\\p{L}\\p{M}\\p{N}]+)*|[^" + UNICODE_SPACE + "]");
    private static final Pattern LEXICAL_RE = Pattern.compile("[\\p{L}\\p{M}\\p{N}]");

    private final Set<String> vocab = new HashSet<>();
    private final Map<String, Integer> vocabIndex = new HashMap<>();

    public static final class Token {
        public final int index;
        public final String surface;
        public final String normalized;
        public final int start;
        public final int end;
        public final boolean lexical;

        public Token(int index, String surface, String normalized, int start, int end, boolean lexical) {
            this.index = index;
            this.surface = surface;
            this.normalized = normalized;
            this.start = start;
            this.end = end;
            this.lexical = lexical;
        }
    }

    void loadVocab(InputStream in) throws IOException {
        vocab.clear();
        vocabIndex.clear();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            int index = 0;
            while ((line = reader.readLine()) != null) {
                String token = line.strip();
                if (token.isEmpty()) continue;
                vocab.add(token);
                vocabIndex.put(token, index++);
            }
        }
        if (vocab.isEmpty()) throw new IOException("empty WordPiece vocabulary");
    }

    int vocabSize() {
        return vocab.size();
    }

    int vocabId(String piece) {
        Integer id = vocabIndex.get(piece);
        if (id != null) return id;
        Integer unknown = vocabIndex.get("[UNK]");
        return unknown == null ? 100 : unknown;
    }

    public static boolean isLexical(String surface) {
        return LEXICAL_RE.matcher(surface).find();
    }

    public static String normalizeToken(String surface) {
        // Accepted Python contract: NFC normalization followed by full Unicode
        // casefold(). Android ICU implements the same Unicode case-folding
        // mapping; do not substitute locale lowercasing or language-specific
        // replacements.
        String normalized = Normalizer.normalize(surface, Normalizer.Form.NFC);
        return android.icu.lang.UCharacter.foldCase(normalized,
                android.icu.lang.UCharacter.FOLD_CASE_DEFAULT);
    }

    public static List<Token> tokenize(String text) {
        List<Token> tokens = new ArrayList<>();
        Matcher matcher = TOKEN_RE.matcher(text);
        int index = 0;
        while (matcher.find()) {
            String surface = matcher.group();
            tokens.add(new Token(index++, surface, normalizeToken(surface),
                    matcher.start(), matcher.end(), isLexical(surface)));
        }
        return tokens;
    }

    public static String utf16Slice(String text, int start, int end) {
        if (start < 0 || end < start || end > text.length()) {
            throw new IllegalArgumentException("UTF-16 range out of bounds");
        }
        if (start > 0 && Character.isLowSurrogate(text.charAt(start))
                && Character.isHighSurrogate(text.charAt(start - 1))) {
            throw new IllegalArgumentException("UTF-16 range splits a surrogate pair");
        }
        if (end < text.length() && Character.isLowSurrogate(text.charAt(end))
                && Character.isHighSurrogate(text.charAt(end - 1))) {
            throw new IllegalArgumentException("UTF-16 range splits a surrogate pair");
        }
        return text.substring(start, end);
    }

    List<String> wordPiece(String word) {
        String cleaned = cleanText(word);
        List<String> pieces = new ArrayList<>();
        for (String preToken : preTokenize(cleaned)) {
            wordPieceSingle(preToken, pieces);
        }
        return pieces;
    }

    private void wordPieceSingle(String word, List<String> out) {
        int codePoints = word.codePointCount(0, word.length());
        if (codePoints > 100) {
            out.add("[UNK]");
            return;
        }
        int start = 0;
        List<String> subTokens = new ArrayList<>();
        while (start < word.length()) {
            int end = word.length();
            String current = null;
            while (start < end) {
                String piece = word.substring(start, end);
                if (start > 0) piece = "##" + piece;
                if (vocab.contains(piece)) {
                    current = piece;
                    break;
                }
                end -= Character.charCount(word.codePointBefore(end));
            }
            if (current == null) {
                out.add("[UNK]");
                return;
            }
            subTokens.add(current);
            start = end;
        }
        out.addAll(subTokens);
    }

    private static String cleanText(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            int count = Character.charCount(cp);
            if (cp == 0 || cp == 0xfffd || isControl(cp)) {
                i += count;
                continue;
            }
            if (isWhitespace(cp)) {
                out.append(' ');
            } else if (isChinese(cp)) {
                out.append(' ').appendCodePoint(cp).append(' ');
            } else {
                out.appendCodePoint(cp);
            }
            i += count;
        }
        return out.toString();
    }

    private static List<String> preTokenize(String text) {
        List<String> out = new ArrayList<>();
        for (String word : text.trim().split("\\s+")) {
            if (word.isEmpty()) continue;
            StringBuilder current = new StringBuilder();
            for (int i = 0; i < word.length(); ) {
                int cp = word.codePointAt(i);
                int count = Character.charCount(cp);
                if (isPunctuation(cp)) {
                    if (current.length() > 0) {
                        out.add(current.toString());
                        current.setLength(0);
                    }
                    out.add(new String(Character.toChars(cp)));
                } else {
                    current.appendCodePoint(cp);
                }
                i += count;
            }
            if (current.length() > 0) out.add(current.toString());
        }
        return out;
    }

    private static boolean isPunctuation(int cp) {
        if ((cp >= 33 && cp <= 47) || (cp >= 58 && cp <= 64)
                || (cp >= 91 && cp <= 96) || (cp >= 123 && cp <= 126)) {
            return true;
        }
        int type = Character.getType(cp);
        return type == Character.CONNECTOR_PUNCTUATION || type == Character.DASH_PUNCTUATION
                || type == Character.START_PUNCTUATION || type == Character.END_PUNCTUATION
                || type == Character.INITIAL_QUOTE_PUNCTUATION || type == Character.FINAL_QUOTE_PUNCTUATION
                || type == Character.OTHER_PUNCTUATION;
    }

    private static boolean isWhitespace(int cp) {
        if (cp == ' ' || cp == '\t' || cp == '\n' || cp == '\r') return true;
        return Character.getType(cp) == Character.SPACE_SEPARATOR;
    }

    private static boolean isControl(int cp) {
        int type = Character.getType(cp);
        if (type != Character.CONTROL && type != Character.FORMAT) return false;
        return cp != '\t' && cp != '\n' && cp != '\r';
    }

    private static boolean isChinese(int cp) {
        return (cp >= 0x4E00 && cp <= 0x9FFF) || (cp >= 0x3400 && cp <= 0x4DBF)
                || (cp >= 0x20000 && cp <= 0x2A6DF) || (cp >= 0x2A700 && cp <= 0x2B73F)
                || (cp >= 0x2B740 && cp <= 0x2B81F) || (cp >= 0x2B820 && cp <= 0x2CEAF)
                || (cp >= 0xF900 && cp <= 0xFAFF) || (cp >= 0x2F800 && cp <= 0x2FA1F);
    }
}
