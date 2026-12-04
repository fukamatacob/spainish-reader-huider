#!/bin/sh
# Compile and run the pure-JVM Anchored tests and the SEMDEV-03 replay.
#
# Only classes with no Android, JNI or ONNX Runtime dependency are involved:
#   AnchoredTargetSpan, AnchoredTargetSpanTests, AnchoredSemdev03Replay
# plus the frozen lexical regex, which is reproduced here because the Android
# Tokenizer calls android.icu for case folding.
#
# Usage: tests/jvm/run-anchored-jvm-tests.sh [replay-artifacts-dir]
set -eu

HERE=$(cd "$(dirname "$0")" && pwd)
APP=$(cd "$HERE/../.." && pwd)
SRC="$APP/app/src/main/java/net/awkay/spanishreader/diagnostic"
OUT="$APP/build/jvm-tests"
TOOLS="/Users/gregorymatasov/Open Code Projects/ReaderHuider/main/.cache/tools"
JAVA_HOME="${JAVA_HOME:-$TOOLS/jdk21/Contents/Home}"
JAVAC="$JAVA_HOME/bin/javac"
JAVA="$JAVA_HOME/bin/java"

mkdir -p "$OUT"
rm -rf "$OUT"/*

# A minimal Tokenizer shim: the frozen lexical regex and nothing else, so the
# tests never touch android.icu. It is compiled first and shadows nothing.
SHIM="$OUT/shim/net/awkay/spanishreader/diagnostic"
mkdir -p "$SHIM"
cat > "$SHIM/Tokenizer.java" <<'EOF'
package net.awkay.spanishreader.diagnostic;

import java.util.regex.Pattern;

/** Test-only shim: the frozen lexical predicate and token record. */
final class Tokenizer {
    private static final Pattern LEXICAL_RE = Pattern.compile("[\\p{L}\\p{M}\\p{N}]");

    static final class Token {
        final int index;
        final String surface;
        final String normalized;
        final int start;
        final int end;
        final boolean lexical;

        Token(int index, String surface, String normalized, int start, int end, boolean lexical) {
            this.index = index;
            this.surface = surface;
            this.normalized = normalized;
            this.start = start;
            this.end = end;
            this.lexical = lexical;
        }
    }

    static boolean isLexical(String surface) {
        return LEXICAL_RE.matcher(surface).find();
    }
}
EOF

# The Android SimAlign class is ONNX-bound; its extraction rule is reproduced
# verbatim in a shim so the fixtures build honest baselines on a plain JVM.
cat > "$SHIM/SimAlign.java" <<'EOF'
package net.awkay.spanishreader.diagnostic;

import java.util.ArrayList;
import java.util.List;

/**
 * Test-only shim: the SimAlign surface the pure-JVM classes reference.
 *
 * <p>The extraction rule is deliberately NOT reimplemented here. It delegates to
 * the shared TargetSpanExtraction that the production diagnostic app also uses,
 * so a passing JVM test measures the production rule rather than a copy of it.
 */
final class SimAlign {
    static final class Extraction {
        final String status;
        final String reason;
        final String surface;
        final int start;
        final int end;
        final int[] linkedTargetIndices;
        final int[] retainedTargetIndices;

        boolean ok() {
            return "OK".equals(status);
        }

        Extraction(TargetSpanExtraction.Result result) {
            this.status = result.status;
            this.reason = result.reason;
            this.surface = result.surface;
            this.start = result.start;
            this.end = result.end;
            this.linkedTargetIndices = result.linkedTargetIndices;
            this.retainedTargetIndices = result.retainedTargetIndices;
        }
    }

    static Extraction extractTargetSpan(String targetText, List<Tokenizer.Token> targetTokens,
                                        int[][] pairs, int sourceCount,
                                        int[] selectedSourceIndices) {
        return new Extraction(TargetSpanExtraction.extract(
                targetText, targetTokens, pairs, sourceCount, selectedSourceIndices));
    }

    static int[][] mutualArgMaxLinks(double[][] sim) {
        return MutualArgMax.links(sim);
    }

    static int[] overlappingSourceIndices(List<Tokenizer.Token> tokens, int start, int end) {
        List<Integer> indices = new ArrayList<>();
        for (Tokenizer.Token token : tokens) {
            if (token.start < end && token.end > start) indices.add(token.index);
        }
        int[] out = new int[indices.size()];
        for (int i = 0; i < out.length; i++) out[i] = indices.get(i);
        return out;
    }
}
EOF

echo "== compiling =="
"$JAVAC" -d "$OUT/classes" -encoding UTF-8 \
    "$SHIM/Tokenizer.java" "$SHIM/SimAlign.java" \
    "$SRC/Config.java" "$SRC/TargetSpanExtraction.java" "$SRC/SimilarityComputation.java" \
    "$SRC/MutualArgMax.java" \
    "$SRC/AnchoredTargetSpan.java" "$SRC/AnchoredCandidateRouting.java" \
    "$SRC/AnchoredTargetSpanTests.java" "$SRC/AnchoredPipelineRouteTests.java" \
    "$SRC/AnchoredSemdev03Replay.java" "$SRC/SameMatrixReplay.java" \
    "$SRC/SimilarityNumericsTests.java" "$SRC/JsonRead.java" "$SRC/NpzReader.java" 2>&1

echo "== component unit tests =="
"$JAVA" -cp "$OUT/classes" net.awkay.spanishreader.diagnostic.AnchoredTargetSpanTests

echo "== pipeline route regression tests (R01/R02/R04/R07) =="
"$JAVA" -cp "$OUT/classes" net.awkay.spanishreader.diagnostic.AnchoredPipelineRouteTests

echo "== similarity numerics regression tests (R06) =="
"$JAVA" -cp "$OUT/classes" net.awkay.spanishreader.diagnostic.SimilarityNumericsTests

if [ "${1:-}" != "" ]; then
    echo "== SEMDEV-03 same-input replay =="
    "$JAVA" -cp "$OUT/classes" net.awkay.spanishreader.diagnostic.AnchoredSemdev03Replay "$1"
fi
