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
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Test-only shim: the frozen target-span rule of simalign_core.py. */
final class SimAlign {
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
    }

    static Extraction extractTargetSpan(String targetText, List<Tokenizer.Token> targetTokens,
                                        int[][] pairs, int sourceCount,
                                        int[] selectedSourceIndices) {
        Set<Integer> selected = new HashSet<>();
        for (int index : selectedSourceIndices) {
            if (index < 0 || index >= sourceCount) {
                throw new IllegalArgumentException("source index out of range");
            }
            selected.add(index);
        }
        Set<Integer> linkedSet = new HashSet<>();
        for (int[] pair : pairs) {
            if (pair.length != 2) throw new IllegalArgumentException("alignment pair is not a pair");
            if (pair[0] < 0 || pair[0] >= sourceCount) {
                throw new IllegalArgumentException("source pair out of range");
            }
            if (pair[1] < 0 || pair[1] >= targetTokens.size()) {
                throw new IllegalArgumentException("target pair out of range");
            }
            if (selected.contains(pair[0])) linkedSet.add(pair[1]);
        }
        List<Integer> linked = new ArrayList<>(linkedSet);
        linked.sort(Integer::compareTo);
        List<Integer> retained = new ArrayList<>(linked);
        while (!retained.isEmpty() && !targetTokens.get(retained.get(0)).lexical) retained.remove(0);
        while (!retained.isEmpty()
                && !targetTokens.get(retained.get(retained.size() - 1)).lexical) {
            retained.remove(retained.size() - 1);
        }
        int[] linkedArray = new int[linked.size()]; for (int i = 0; i < linkedArray.length; i++) linkedArray[i] = linked.get(i);
        int[] retainedArray = new int[retained.size()]; for (int i = 0; i < retainedArray.length; i++) retainedArray[i] = retained.get(i);
        if (retained.isEmpty()) {
            return new Extraction("ABSTAIN", "NO_ALIGNED_TARGET_TOKEN", null, 0, 0,
                    linkedArray, retainedArray);
        }
        Set<Integer> retainedSet = new HashSet<>(retained);
        for (int index = retained.get(0); index <= retained.get(retained.size() - 1); index++) {
            if (!retainedSet.contains(index) && targetTokens.get(index).lexical) {
                return new Extraction("ABSTAIN", "DISCONTIGUOUS_TARGET_ALIGNMENT", null, 0, 0,
                        linkedArray, retainedArray);
            }
        }
        int start = targetTokens.get(retained.get(0)).start;
        int end = targetTokens.get(retained.get(retained.size() - 1)).end;
        String surface = targetText.substring(start, end);
        if (surface.isEmpty()) throw new IllegalArgumentException("empty target span");
        return new Extraction("OK", null, surface, start, end, linkedArray, retainedArray);
    }
}
EOF

echo "== compiling =="
"$JAVAC" -d "$OUT/classes" -encoding UTF-8 \
    "$SHIM/Tokenizer.java" "$SHIM/SimAlign.java" \
    "$SRC/AnchoredTargetSpan.java" "$SRC/AnchoredTargetSpanTests.java" \
    "$SRC/AnchoredSemdev03Replay.java" "$SRC/JsonRead.java" "$SRC/NpzReader.java" 2>&1

echo "== unit tests =="
"$JAVA" -cp "$OUT/classes" net.awkay.spanishreader.diagnostic.AnchoredTargetSpanTests

if [ "${1:-}" != "" ]; then
    echo "== SEMDEV-03 same-input replay =="
    "$JAVA" -cp "$OUT/classes" net.awkay.spanishreader.diagnostic.AnchoredSemdev03Replay "$1"
fi
