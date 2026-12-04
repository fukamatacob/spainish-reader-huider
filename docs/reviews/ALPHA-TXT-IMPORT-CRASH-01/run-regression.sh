#!/bin/sh
# ALPHA-TXT-IMPORT-CRASH-01 — rebuild, install and prove the regression in both directions.
#
# Every step is checked. The log is bound to one source revision and one artifact:
# the SHA of the APK that ends up installed on the device is read back FROM the
# device, so the binding cannot drift from what actually ran.
set -eu

ROOT="/Users/gregorymatasov/Open Code Projects/ReaderHuider"
WT="$ROOT/worktrees/alpha-txt-import-crash-01"
INT0="$WT/experiments/06-integration/INT0"
OUT="$ROOT/artifacts/ALPHA-TXT-IMPORT-CRASH-01/evidence"
ADB="$ROOT/artifacts/ALPHA-SDK/sdk/platform-tools/adb"
PKG="net.awkay.spanishreader.integration"
RUNNER="$PKG.test/androidx.test.runner.AndroidJUnitRunner"
TEST="$PKG.ImportLargeDraftTest"

export JAVA_HOME="$ROOT/main/.cache/tools/jdk21/Contents/Home"
export ANDROID_HOME="$ROOT/artifacts/ALPHA-SDK/sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export GRADLE_USER_HOME="$ROOT/main/.cache/gradle-handoff-alpha"

mkdir -p "$OUT"
T() { "$ADB" -H 127.0.0.1 -P 15372 -s emulator-5566 "$@"; }

installed_apk_sha() {
  p=$(T shell pm path "$PKG" | tr -d '\r' | sed 's/package://')
  T exec-out "sha256sum $p" | awk '{print $1}'
}

echo "== provenance =="
cd "$WT"
echo "HEAD=$(git rev-parse HEAD)"
echo "TREE=$(git rev-parse 'HEAD^{tree}')"
echo "BRANCH=$(git rev-parse --abbrev-ref HEAD)"
echo "PRODUCT_DIFF_BEGIN"
git diff --stat
echo "PRODUCT_DIFF_END"
echo "STATUS_BEGIN"
git status --porcelain
echo "STATUS_END"

echo "== device =="
T shell getprop ro.build.fingerprint
T shell wm size
T shell wm density
T shell settings get system font_scale

echo "== stage the regression test (not committed) =="
# The test lives in docs/reviews as evidence; it is copied in only for this run and
# removed afterwards, so the product tree never carries it.
cp "$WT/docs/reviews/ALPHA-TXT-IMPORT-CRASH-01/source/ImportLargeDraftTest.kt" \
   "$INT0/app/src/androidTest/kotlin/net/awkay/spanishreader/integration/ImportLargeDraftTest.kt"
trap 'rm -f "$INT0/app/src/androidTest/kotlin/net/awkay/spanishreader/integration/ImportLargeDraftTest.kt"' EXIT

echo "== build baseline (fail-fast) =="
cd "$INT0"
./gradlew --offline :app:assembleDebug :app:assembleDebugAndroidTest
echo "BUILD_EXIT=$?"
shasum -a 256 app/build/outputs/apk/debug/app-debug.apk \
             app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

echo "== install baseline =="
T install -r app/build/outputs/apk/debug/app-debug.apk | tee /dev/stderr | grep -q Success || { echo "INSTALL FAILED"; exit 1; }
T install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk | tee /dev/stderr | grep -q Success || { echo "TEST APK INSTALL FAILED"; exit 1; }
echo "INSTALLED_APK_SHA=$(installed_apk_sha)"
T shell dumpsys package "$PKG" | grep -E "versionCode|lastUpdateTime" | head -2

echo "== run 1: baseline, expected FAIL =="
T logcat -c 2>/dev/null || true
T shell am instrument -w -r -e class "$TEST" "$RUNNER" > "$OUT/regression-baseline.txt" 2>&1 || true
echo "--- verdict ---"
grep -E "^OK \(|FAILURES|Tests run|IllegalArgumentException|Can't represent" "$OUT/regression-baseline.txt" | head -5 || true

echo "== apply maxLines, rebuild =="
python3 - "$INT0/app/src/main/kotlin/net/awkay/spanishreader/integration/ImportScreen.kt" <<'PY'
import sys, pathlib
p = pathlib.Path(sys.argv[1]); s = p.read_text()
old = """                enabled = !frozen && !preparing,
                minLines = 12,
                modifier = Modifier.fillMaxWidth().testTag("import-text"),"""
new = """                enabled = !frozen && !preparing,
                minLines = 12,
                maxLines = 24,
                modifier = Modifier.fillMaxWidth().testTag("import-text"),"""
assert old in s, "anchor not found"
p.write_text(s.replace(old, new))
print("patched: maxLines = 24")
PY
./gradlew --offline :app:assembleDebug :app:assembleDebugAndroidTest >/dev/null
echo "MAXLINES_APK_SHA=$(shasum -a 256 app/build/outputs/apk/debug/app-debug.apk | awk '{print $1}')"
T install -r app/build/outputs/apk/debug/app-debug.apk >/dev/null
echo "MAXLINES_INSTALLED_APK_SHA=$(installed_apk_sha)"
T logcat -c 2>/dev/null || true
T shell am instrument -w -r -e class "$TEST" "$RUNNER" > "$OUT/regression-maxlines.txt" 2>&1 || true
echo "--- verdict ---"
grep -E "^OK \(|FAILURES|Tests run" "$OUT/regression-maxlines.txt" | head -3 || true

echo "== revert to baseline source, apply heightIn, rebuild =="
cd "$WT" && git checkout -- "$INT0/app/src/main/kotlin/net/awkay/spanishreader/integration/ImportScreen.kt"
python3 - "$INT0/app/src/main/kotlin/net/awkay/spanishreader/integration/ImportScreen.kt" <<'PY'
import sys, pathlib
p = pathlib.Path(sys.argv[1]); s = p.read_text()
old = """                minLines = 12,
                modifier = Modifier.fillMaxWidth().testTag("import-text"),"""
new = """                minLines = 12,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .testTag("import-text"),"""
assert old in s, "anchor not found"
p.write_text(s.replace(old, new))
print("patched: heightIn(max = 480.dp)")
PY
cd "$INT0"
./gradlew --offline :app:assembleDebug :app:assembleDebugAndroidTest >/dev/null
echo "HEIGHTIN_APK_SHA=$(shasum -a 256 app/build/outputs/apk/debug/app-debug.apk | awk '{print $1}')"
T install -r app/build/outputs/apk/debug/app-debug.apk >/dev/null
echo "HEIGHTIN_INSTALLED_APK_SHA=$(installed_apk_sha)"
T logcat -c 2>/dev/null || true
T shell am instrument -w -r -e class "$TEST" "$RUNNER" > "$OUT/regression-heightin.txt" 2>&1 || true
echo "--- verdict ---"
grep -E "^OK \(|FAILURES|Tests run" "$OUT/regression-heightin.txt" | head -3 || true

echo "== restore the product tree =="
cd "$WT" && git checkout -- "$INT0/app/src/main/kotlin/net/awkay/spanishreader/integration/ImportScreen.kt"
echo "PRODUCT_DIFF_AFTER_BEGIN"
git diff --stat
echo "PRODUCT_DIFF_AFTER_END"

echo "DONE"
