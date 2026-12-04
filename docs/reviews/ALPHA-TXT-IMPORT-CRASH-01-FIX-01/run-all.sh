#!/bin/sh
# ALPHA-TXT-IMPORT-CRASH-01-FIX-01 — build, install and run every acceptance check.
#
# Fail-fast: a failed build or install stops the run before any test executes, so a
# stale APK can never produce a green result. The APK hash is printed AND read back
# from the device, binding the evidence to the bytes that ran.
set -eu

ROOT="/Users/gregorymatasov/Open Code Projects/ReaderHuider"
WT="$ROOT/worktrees/alpha-txt-import-crash-fix-01"
INT0="$WT/experiments/06-integration/INT0"
OUT="$ROOT/artifacts/ALPHA-TXT-IMPORT-CRASH-01-FIX-01/evidence"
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

echo "== provenance =="
cd "$WT"
echo "HEAD=$(git rev-parse HEAD)"
echo "TREE=$(git rev-parse 'HEAD^{tree}')"
echo "BRANCH=$(git rev-parse --abbrev-ref HEAD)"
echo "PRODUCT_DIFF_BEGIN"; git diff --stat; echo "PRODUCT_DIFF_END"
echo "UNTRACKED_BEGIN"; git status --porcelain; echo "UNTRACKED_END"

echo "== device =="
T shell getprop ro.build.fingerprint
T shell wm size
T shell wm density
T shell settings get system font_scale

echo "== build =="
cd "$INT0"
./gradlew --offline :app:assembleDebug :app:assembleDebugAndroidTest
echo "BUILD_EXIT=$?"
BUILD_SHA=$(shasum -a 256 app/build/outputs/apk/debug/app-debug.apk | awk '{print $1}')
TEST_SHA=$(shasum -a 256 app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk | awk '{print $1}')
echo "BUILD_APK_SHA=$BUILD_SHA"
echo "BUILD_TEST_APK_SHA=$TEST_SHA"

echo "== install =="
T install -r app/build/outputs/apk/debug/app-debug.apk | tee /dev/stderr | grep -q Success || {
  echo "INSTALL FAILED"; exit 1; }
T install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk | tee /dev/stderr | grep -q Success || {
  echo "TEST APK INSTALL FAILED"; exit 1; }
INSTALLED=$(installed_sha)
echo "INSTALLED_APK_SHA=$INSTALLED"
if [ "$BUILD_SHA" = "$INSTALLED" ]; then
  echo "BINDING=installed-apk-equals-build"
else
  echo "BINDING=MISMATCH"
  exit 1
fi
T shell dumpsys package "$PKG" | grep -E "versionCode|lastUpdateTime" | head -2

echo "== instrumentation: ImportLargeDraftTest (fix applied) =="
T shell pm clear "$PKG" >/dev/null 2>&1 || true
T logcat -c 2>/dev/null || true
T shell am instrument -w -r -e class "$PKG.ImportLargeDraftTest" "$RUNNER" \
  > "$OUT/ImportLargeDraftTest.txt" 2>&1 || true
grep -E "^OK \(|FAILURES|Tests run" "$OUT/ImportLargeDraftTest.txt" | tail -3 || true
if ! grep -qE "^OK \(" "$OUT/ImportLargeDraftTest.txt"; then
  echo "TEST FAILURE — see $OUT/ImportLargeDraftTest.txt"
  exit 1
fi

echo "== instrumentation: existing import suites (no regression) =="
T shell pm clear "$PKG" >/dev/null 2>&1 || true
T shell am instrument -w -r \
  -e class "$PKG.ImportEditorTest,$PKG.ImportLifecycleTest,$PKG.ImportPreviewLifecycleTest,$PKG.ImportDraftPersistenceUiTest" \
  "$RUNNER" > "$OUT/import-suites.txt" 2>&1 || true
grep -E "^OK \(|FAILURES|Tests run" "$OUT/import-suites.txt" | tail -3 || true
if ! grep -qE "^OK \(" "$OUT/import-suites.txt"; then
  echo "IMPORT SUITE FAILURE — see $OUT/import-suites.txt"
  exit 1
fi

echo "== manual acceptance (all eight criteria) =="
# Reset app data so the manual run starts from a clean install state.
T shell pm clear "$PKG" >/dev/null 2>&1 || true
T shell am start -W -n "$PKG/.MainActivity" >/dev/null 2>&1
sleep 7
if "$WT/docs/reviews/ALPHA-TXT-IMPORT-CRASH-01-FIX-01/run-acceptance.sh" \
     > "$OUT/manual-acceptance.txt" 2>&1; then
  echo "MANUAL_ACCEPTANCE=pass"
else
  echo "MANUAL_ACCEPTANCE=fail — see $OUT/manual-acceptance.txt"
  cat "$OUT/manual-acceptance.txt"
  exit 1
fi
grep -E "^(PASS|FAIL|RESULT)\|" "$OUT/manual-acceptance.txt" || true

# The focused Windows-1251 check needs its own picker scroll, so it runs separately.
if "$WT/docs/reviews/ALPHA-TXT-IMPORT-CRASH-01-FIX-01/check-cp1251.sh" \
     > "$OUT/cp1251.txt" 2>&1; then
  echo "CP1251_CHECK=pass"
else
  echo "CP1251_CHECK=fail — see $OUT/cp1251.txt"
  cat "$OUT/cp1251.txt"
  exit 1
fi
grep -E "^(PASS|FAIL|INFO|RESULT)\|" "$OUT/cp1251.txt" || true

echo
echo "ALL CHECKS PASSED"
echo "FINAL_INSTALLED_APK_SHA=$(installed_sha)"
