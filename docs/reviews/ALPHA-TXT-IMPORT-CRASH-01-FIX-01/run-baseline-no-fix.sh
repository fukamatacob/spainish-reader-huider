#!/bin/sh
# ALPHA-TXT-IMPORT-CRASH-01-FIX-01 — prove the regression fails WITHOUT the fix.
#
# The fix is reverted in a scratch checkout of the committed tree, the APK is rebuilt
# and installed, its hash is read back FROM THE DEVICE, and ImportLargeDraftTest is
# run. The fix is restored afterwards by the caller. Everything is one log so the
# failure cannot drift from the artifact that produced it.
#
# The product tree is never left modified: the revert happens in a temporary
# worktree, so a failure here cannot damage the branch.
set -eu

ROOT="/Users/gregorymatasov/Open Code Projects/ReaderHuider"
WT="$ROOT/worktrees/alpha-txt-import-crash-fix-01"
OUT="$ROOT/artifacts/ALPHA-TXT-IMPORT-CRASH-01-FIX-01/evidence/baseline"
TMPWT="$ROOT/worktrees/tmp-baseline-no-fix"
ADB="$ROOT/artifacts/ALPHA-SDK/sdk/platform-tools/adb"
PKG="net.awkay.spanishreader.integration"
RUNNER="$PKG.test/androidx.test.runner.AndroidJUnitRunner"

export JAVA_HOME="$ROOT/main/.cache/tools/jdk21/Contents/Home"
export ANDROID_HOME="$ROOT/artifacts/ALPHA-SDK/sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export GRADLE_USER_HOME="$ROOT/main/.cache/gradle-handoff-alpha"

mkdir -p "$OUT"
T() { "$ADB" -H 127.0.0.1 -P 15372 -s emulator-5566 "$@"; }
installed_sha() {
  p=$(T shell pm path "$PKG" | tr -d '\r' | sed 's/package://')
  T exec-out "sha256sum $p" | awk '{print $1}'
}
cleanup() {
  git -C "$WT" worktree remove --force "$TMPWT" >/dev/null 2>&1 || true
}
trap cleanup EXIT

echo "== provenance of the committed tree (fix present) =="
git -C "$WT" rev-parse HEAD
git -C "$WT" rev-parse 'HEAD^{tree}'
echo "FIX_IN_COMMITTED_TREE=$(git -C "$WT" show HEAD:experiments/06-integration/INT0/app/src/main/kotlin/net/awkay/spanishreader/integration/ImportScreen.kt | grep -c 'maxLines = 24')"

echo "== scratch worktree at the same commit, fix reverted =="
cleanup
git -C "$WT" worktree add --detach "$TMPWT" HEAD >/dev/null
SCREEN="$TMPWT/experiments/06-integration/INT0/app/src/main/kotlin/net/awkay/spanishreader/integration/ImportScreen.kt"
python3 - "$SCREEN" <<'PY'
import pathlib, sys
p = pathlib.Path(sys.argv[1])
s = p.read_text()
old = """                minLines = 12,
                // The field is laid out at its full text height. A draft past roughly
                // 1,600 rendered lines exceeds Compose's packed constraint limit
                // (2^18 - 1 px) and the measure pass throws, killing the process.
                // Capping the visible lines bounds the measured height while the whole
                // draft stays in `value`; the rest is reachable by scrolling the field.
                maxLines = 24,
"""
new = """                minLines = 12,
"""
assert old in s, "fix block not found"
p.write_text(s.replace(old, new, 1))
print("reverted: maxLines removed")
PY
echo "FIX_AFTER_REVERT=$(grep -c 'maxLines = 24' "$SCREEN" || true)"

# The dictionaries are gitignored and therefore absent from a fresh worktree. Copy
# them in so the only difference from the fixed build is the removed maxLines; an
# APK without assets would make the comparison incomparable.
ASSETS_SRC="$WT/experiments/06-integration/INT0/core/src/main/assets"
ASSETS_DST="$TMPWT/experiments/06-integration/INT0/core/src/main/assets"
cp "$ASSETS_SRC/int0-dictionary-v1.db" "$ASSETS_DST/"
cp "$ASSETS_SRC/int1-english-expressions.tsv" "$ASSETS_DST/"
cp "$ASSETS_SRC/int1-english-forms.tsv" "$ASSETS_DST/"
cp "$ASSETS_SRC/int1-english-pack.tsv" "$ASSETS_DST/"
echo "ASSETS_COPIED=$(ls "$ASSETS_DST" | wc -l | tr -d ' ') entries"
echo "SOURCE_ONLY_DIFF:"
git -C "$TMPWT" diff --stat

echo "== device =="
T shell getprop ro.build.fingerprint
T shell wm size
T shell wm density
T shell settings get system font_scale

echo "== build without the fix =="
cd "$TMPWT/experiments/06-integration/INT0"
./gradlew --offline :app:assembleDebug :app:assembleDebugAndroidTest >/dev/null
echo "BUILD_EXIT=$?"
BUILD_SHA=$(shasum -a 256 app/build/outputs/apk/debug/app-debug.apk | awk '{print $1}')
TEST_SHA=$(shasum -a 256 app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk | awk '{print $1}')
echo "NO_FIX_BUILD_APK_SHA=$BUILD_SHA"
echo "NO_FIX_BUILD_TEST_APK_SHA=$TEST_SHA"

echo "== install without the fix =="
T install -r app/build/outputs/apk/debug/app-debug.apk | tee /dev/stderr | grep -q Success || {
  echo "INSTALL FAILED"; exit 1; }
T install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk | tee /dev/stderr | grep -q Success || {
  echo "TEST APK INSTALL FAILED"; exit 1; }
INSTALLED=$(installed_sha)
echo "NO_FIX_INSTALLED_APK_SHA=$INSTALLED"
if [ "$BUILD_SHA" = "$INSTALLED" ]; then
  echo "BINDING=installed-apk-equals-build"
else
  echo "BINDING=MISMATCH"
  exit 1
fi
T shell dumpsys package "$PKG" | grep -E "versionCode|lastUpdateTime" | head -2

echo "== run ImportLargeDraftTest WITHOUT the fix (a failure is the expected result) =="
T shell pm clear "$PKG" >/dev/null 2>&1 || true
T logcat -c 2>/dev/null || true
# am instrument exits 0 even when assertions fail; the output is the authority.
T shell am instrument -w -r -e class "$PKG.ImportLargeDraftTest" "$RUNNER" \
  > "$OUT/ImportLargeDraftTest-no-fix.txt" 2>&1 || true
echo "--- verdict ---"
grep -E "^OK \(|FAILURES|Tests run" "$OUT/ImportLargeDraftTest-no-fix.txt" | tail -3 || true
echo "--- exceptions ---"
grep -m3 "Can't represent" "$OUT/ImportLargeDraftTest-no-fix.txt" || true
echo "--- per-test status (0 = passed, -1/-2 = failed) ---"
grep -E "INSTRUMENTATION_STATUS: test=|INSTRUMENTATION_STATUS_CODE:" "$OUT/ImportLargeDraftTest-no-fix.txt" |
  paste - - 2>/dev/null | head -20 || true

if grep -qE "^OK \(" "$OUT/ImportLargeDraftTest-no-fix.txt"; then
  echo "UNEXPECTED: the test passed without the fix"
  exit 1
fi
echo "EXPECTED_FAILURE_CONFIRMED"

echo "== restore the fixed build on the device =="
cd "$WT/experiments/06-integration/INT0"
./gradlew --offline :app:assembleDebug >/dev/null
T install -r app/build/outputs/apk/debug/app-debug.apk >/dev/null
echo "RESTORED_APK_SHA=$(installed_sha)"
echo "DONE"
