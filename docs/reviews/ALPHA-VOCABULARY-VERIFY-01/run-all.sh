#!/bin/sh
# ALPHA-VOCABULARY-VERIFY-01 — build, install and run the relevant JVM and Android suites.
#
# Fail-fast: a failed build or install stops the run before any test executes, so a
# stale APK can never produce a green result. The APK hash is read back FROM THE
# DEVICE, binding the evidence to the bytes that ran. Every suite's actual status is
# recorded, including a failure or a skip.
set -eu

ROOT="/Users/gregorymatasov/Open Code Projects/ReaderHuider"
WT="$ROOT/worktrees/alpha-vocabulary-verify-01"
INT0="$WT/experiments/06-integration/INT0"
OUT="$ROOT/artifacts/ALPHA-VOCABULARY-VERIFY-01/evidence"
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

echo "== JVM suites =="
./gradlew --offline :app:testDebugUnitTest \
  --tests "$PKG.VocabularyProjectionTest" \
  --tests "$PKG.VocabularyLoaderTest" > "$OUT/jvm.txt" 2>&1
echo "JVM_EXIT=$?"
python3 - "$INT0" <<'PY'
import glob, os, sys, xml.etree.ElementTree as ET
base = os.path.join(sys.argv[1], "app/build/test-results/testDebugUnitTest")
for f in sorted(glob.glob(os.path.join(base, "*Vocabulary*.xml"))):
    r = ET.parse(f).getroot()
    print(f"JVM_RESULT|{r.get('name')}|tests={r.get('tests')}|failures={r.get('failures')}"
          f"|errors={r.get('errors')}|skipped={r.get('skipped')}")
PY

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
  echo "BINDING=MISMATCH"; exit 1
fi
T shell dumpsys package "$PKG" | grep -E "versionCode|lastUpdateTime" | head -2

echo "== Android suites =="
run_suite() {
  name="$1"; classes="$2"
  T shell pm clear "$PKG" >/dev/null 2>&1 || true
  T logcat -c 2>/dev/null || true
  T shell am instrument -w -r -e class "$classes" "$RUNNER" > "$OUT/$name.txt" 2>&1 || true
  # `am instrument` exits 0 even when assertions fail; the output is the authority.
  verdict=$(grep -E "^OK \(|FAILURES" "$OUT/$name.txt" | tail -1 || true)
  counts=$(grep -E "Tests run" "$OUT/$name.txt" | tail -1 || true)
  echo "ANDROID_RESULT|$name|${verdict:-no-verdict}|${counts:-no-counts}"
  grep -qE "^OK \(" "$OUT/$name.txt" || { echo "SUITE FAILURE: $name"; return 1; }
}

run_suite VocabularyRepositoryTest "$PKG.VocabularyRepositoryTest"
run_suite VocabularyNavigationTest "$PKG.VocabularyNavigationTest"

echo "DONE"
