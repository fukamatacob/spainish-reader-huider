#!/bin/sh
# ALPHA-IMPORT-DRAFT-PERSISTENCE-01-P1-FIX-02: build, install and test with fail-fast.
#
# Every step is checked. If the build fails, nothing is installed and nothing is tested,
# so a stale APK can never produce a green result. The SHA and the APK hashes are printed
# so the log is bound to exactly one source revision.
set -eu

ROOT="/Users/gregorymatasov/Open Code Projects/ReaderHuider"
WT="$ROOT/worktrees/alpha-import-draft-persistence-01"
INT0="$WT/experiments/06-integration/INT0"
OUT="$ROOT/artifacts/ALPHA-IMPORT-DRAFT-PERSISTENCE-01-P1-FIX-02"
ADB="$ROOT/artifacts/ALPHA-SDK/sdk/platform-tools/adb"
PKG="net.awkay.spanishreader.integration"

export JAVA_HOME="$ROOT/main/.cache/tools/jdk21/Contents/Home"
export ANDROID_HOME="$ROOT/artifacts/ALPHA-SDK/sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export GRADLE_USER_HOME="$ROOT/main/.cache/gradle-handoff-alpha"

mkdir -p "$OUT"
T() { "$ADB" -H 127.0.0.1 -P 15372 -s emulator-5566 "$@"; }

echo "== provenance =="
cd "$WT"
echo "HEAD=$(git rev-parse HEAD)"
echo "TREE=$(git rev-parse 'HEAD^{tree}')"
echo "BRANCH=$(git rev-parse --abbrev-ref HEAD)"
echo "STATUS:"
git status --short

echo "== build (fail-fast) =="
cd "$INT0"
./gradlew --offline :app:assembleDebug :app:assembleDebugAndroidTest
BUILD_EXIT=$?
echo "BUILD_EXIT=$BUILD_EXIT"
if [ "$BUILD_EXIT" -ne 0 ]; then
  echo "BUILD FAILED — refusing to install or test"
  exit "$BUILD_EXIT"
fi

echo "== artifact hashes =="
shasum -a 256 app/build/outputs/apk/debug/app-debug.apk \
             app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

echo "== install (fail-fast) =="
"$ADB" -H 127.0.0.1 -P 15372 start-server >/dev/null 2>&1 || true
T devices
T uninstall "$PKG" >/dev/null 2>&1 || true
T uninstall "$PKG.test" >/dev/null 2>&1 || true
T install app/build/outputs/apk/debug/app-debug.apk | tee /dev/stderr | grep -q "Success" || {
  echo "INSTALL FAILED"; exit 1; }
T install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk | tee /dev/stderr | grep -q "Success" || {
  echo "TEST APK INSTALL FAILED"; exit 1; }

echo "== installed package identity =="
T shell dumpsys package "$PKG" | grep -E "versionCode|lastUpdateTime" | head -2

echo "== tests =="
# A test run must fail the script when it fails. `am instrument` exits 0 even when
# assertions fail, so the "OK (" line is the authority; grep failing to find it is a
# failure too, not a silent pass.
run_suite() {
  name="$1"; classes="$2"
  T shell am instrument -w -r \
    -e class "$classes" \
    "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > "$OUT/$name.txt" 2>&1 || {
    echo "INSTRUMENTATION ERROR for $name"
    cat "$OUT/$name.txt"
    exit 1
  }
  if ! grep -qE "^OK \(" "$OUT/$name.txt"; then
    echo "TEST FAILURE in $name"
    grep -E "^[0-9]+\) |^Tests run|FAILURES" "$OUT/$name.txt" | head -40
    exit 1
  fi
  grep -E "^OK \(" "$OUT/$name.txt" | tail -1
}

run_suite store-and-ui "$PKG.ImportDraftStoreTest,$PKG.ImportDraftPersistenceUiTest"
run_suite affected-import "$PKG.ImportEditorTest,$PKG.ImportLifecycleTest,$PKG.ImportPreviewLifecycleTest"

echo "DONE"
