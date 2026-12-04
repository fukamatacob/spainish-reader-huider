#!/bin/sh
# ALPHA-VOCABULARY-VERIFY-01 — focused probe of one contract question.
#
# SPEC §11.2 asks the card to show the number of DISTINCT saved contexts
# ("различных сохранённых контекстов"). The implementation counts lookup events.
# This probe records the same sentence twice and reports what the read models say,
# so the difference is visible as data rather than as an opinion.
set -eu

ROOT="/Users/gregorymatasov/Open Code Projects/ReaderHuider"
WT="$ROOT/worktrees/alpha-vocabulary-verify-01"
OUT="$ROOT/artifacts/ALPHA-VOCABULARY-VERIFY-01/evidence"
ADB="$ROOT/artifacts/ALPHA-SDK/sdk/platform-tools/adb"
PKG="net.awkay.spanishreader.integration"
RUNNER="$PKG.test/androidx.test.runner.AndroidJUnitRunner"

mkdir -p "$OUT"
T() { "$ADB" -H 127.0.0.1 -P 15372 -s emulator-5566 "$@"; }

echo "== provenance =="
cd "$WT"
echo "HEAD=$(git rev-parse HEAD)"
echo "TREE=$(git rev-parse 'HEAD^{tree}')"
echo "PRODUCT_DIFF_BEGIN"; git diff --stat; echo "PRODUCT_DIFF_END"

echo "== device =="
T shell getprop ro.build.fingerprint

T shell pm clear "$PKG" >/dev/null 2>&1 || true
T logcat -c 2>/dev/null || true
T shell am instrument -w -r \
  -e class "$PKG.VocabularyDuplicateContextProbeTest" \
  "$RUNNER" > "$OUT/duplicate-context-probe.txt" 2>&1 || true
grep -E "^OK \(|FAILURES|Tests run|AssertionError" "$OUT/duplicate-context-probe.txt" | head -10
# The probe prints its measurement through System.out, so read it from logcat.
T logcat -d 2>/dev/null | grep "PROBE|" | tail -1 | sed 's/^.*PROBE|/PROBE|/' > "$OUT/duplicate-context-measurement.txt" || true
cat "$OUT/duplicate-context-measurement.txt"
