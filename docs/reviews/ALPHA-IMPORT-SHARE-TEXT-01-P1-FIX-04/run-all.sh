#!/bin/sh
# ALPHA-IMPORT-SHARE-TEXT-01 / P1-FIX-04 — targeted evidence on a clean SHA.
#
# Uses ONLY the dedicated handoff emulator on adb server port 15372 (emulator-5566).
# The parallel task's emulator-5554 belongs to another adb server and is never touched.
# Fail-fast; the APK hash is read back from the device, so the log is bound to the bytes
# that ran. No full regression and no mutation series: the negative control for the
# replaced defect is kept as a separate raw artifact.
set -eu

ROOT="/Users/gregorymatasov/Open Code Projects/ReaderHuider"
WT="$ROOT/worktrees/alpha-import-share-text-01"
INT0="$WT/experiments/06-integration/INT0"
OUT="$ROOT/artifacts/ALPHA-IMPORT-SHARE-TEXT-01-P1-FIX-04/evidence"
ADB="$ROOT/artifacts/ALPHA-SDK/sdk/platform-tools/adb"
HOST_PORT=15372
SERIAL="emulator-5566"
PKG="net.awkay.spanishreader.integration"
RUNNER="$PKG.test/androidx.test.runner.AndroidJUnitRunner"

export JAVA_HOME="$ROOT/main/.cache/tools/jdk21/Contents/Home"
export ANDROID_HOME="$ROOT/artifacts/ALPHA-SDK/sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export GRADLE_USER_HOME="$ROOT/main/.cache/gradle-handoff-alpha"

mkdir -p "$OUT"
T() { "$ADB" -H 127.0.0.1 -P "$HOST_PORT" -s "$SERIAL" "$@"; }
installed_sha() {
  p=$(T shell pm path "$PKG" | tr -d '\r' | sed 's/package://')
  T exec-out "sha256sum $p" | awk '{print $1}'
}

echo "== provenance =="
cd "$WT"
echo "HEAD=$(git rev-parse HEAD)"
echo "TREE=$(git rev-parse 'HEAD^{tree}')"
echo "BRANCH=$(git rev-parse --abbrev-ref HEAD)"
echo "STATUS_BEGIN"; git status --porcelain; echo "STATUS_END"
echo "PRODUCT_DIFF_BEGIN"; git diff --stat; echo "PRODUCT_DIFF_END"

echo "== device =="
T get-state
T shell getprop ro.build.fingerprint
T shell wm size
T shell wm density
T shell settings get system font_scale

echo "== build =="
cd "$INT0"
./gradlew --offline :app:assembleDebug :app:assembleDebugAndroidTest
BUILD_SHA=$(shasum -a 256 app/build/outputs/apk/debug/app-debug.apk | awk '{print $1}')
TEST_SHA=$(shasum -a 256 app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk | awk '{print $1}')
echo "BUILD_APK_SHA=$BUILD_SHA"
echo "BUILD_TEST_APK_SHA=$TEST_SHA"

echo "== install =="
T install -r app/build/outputs/apk/debug/app-debug.apk
T install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
INSTALLED=$(installed_sha)
echo "INSTALLED_APK_SHA=$INSTALLED"
if [ "$BUILD_SHA" = "$INSTALLED" ]; then
  echo "BINDING=installed-apk-equals-build"
else
  echo "BINDING=MISMATCH"; exit 1
fi
T shell dumpsys package "$PKG" | grep -E "versionCode|lastUpdateTime" | head -2

echo "== Android suites =="
FAILED=0
run_suite() {
  name="$1"
  T shell pm clear "$PKG" >/dev/null 2>&1 || true
  T logcat -c 2>/dev/null || true
  T shell am instrument -w -r -e class "$PKG.$name" "$RUNNER" > "$OUT/$name.txt" 2>&1 || true
  verdict=$(grep -E "^OK \(|FAILURES" "$OUT/$name.txt" | tail -1 || true)
  echo "ANDROID_RESULT|$name|${verdict:-no-verdict}"
  grep -qE "^OK \(" "$OUT/$name.txt" || { echo "SUITE FAILURE: $name"; FAILED=$((FAILED+1)); }
}
run_suite FilePickerRegistryLifecycleTest
run_suite ShareTextDeliveryTest
run_suite ImportLifecycleTest
run_suite ImportEditorTest

echo "RESULT|failures=$FAILED"
[ "$FAILED" -eq 0 ] || exit 1
echo "DONE"
