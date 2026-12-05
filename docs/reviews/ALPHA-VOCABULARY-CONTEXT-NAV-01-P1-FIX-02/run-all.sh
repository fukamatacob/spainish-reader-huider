#!/bin/sh
# ALPHA-VOCABULARY-CONTEXT-NAV-01 / P1-FIX-02 — targeted evidence on a clean SHA.
#
# Fail-fast. The APK hash is read back from the device, so the log is bound to the
# exact bytes that ran. Every suite prints its actual status.
set -eu

ROOT="/Users/gregorymatasov/Open Code Projects/ReaderHuider"
WT="$ROOT/worktrees/alpha-vocabulary-context-nav-01"
INT0="$WT/experiments/06-integration/INT0"
OUT="$ROOT/artifacts/ALPHA-VOCABULARY-CONTEXT-NAV-01-P1-FIX-02/evidence"
ADB="$ROOT/artifacts/ALPHA-SDK/sdk/platform-tools/adb"
SERIAL="emulator-5554"
PKG="net.awkay.spanishreader.integration"
RUNNER="$PKG.test/androidx.test.runner.AndroidJUnitRunner"

export JAVA_HOME="$ROOT/main/.cache/tools/jdk21/Contents/Home"
export ANDROID_HOME="$ROOT/artifacts/ALPHA-SDK/sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export GRADLE_USER_HOME="$ROOT/main/.cache/gradle-handoff-alpha"

mkdir -p "$OUT"
T() { "$ADB" -s "$SERIAL" "$@"; }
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
T shell getprop ro.build.fingerprint
T shell wm size
T shell wm density
T shell settings get system font_scale
# The shared emulator may still hold another task's heavy diagnostic app. It is not
# part of this product or evidence; free it so PixelCopy and instrumentation are not
# starved of memory or focus.
T shell am force-stop net.awkay.spanishreader.diagnostic || true
T shell input keyevent KEYCODE_WAKEUP || true
T shell wm dismiss-keyguard || true

echo "== build =="
cd "$INT0"
./gradlew --offline :app:assembleDebug :app:assembleDebugAndroidTest
BUILD_SHA=$(shasum -a 256 app/build/outputs/apk/debug/app-debug.apk | awk '{print $1}')
TEST_SHA=$(shasum -a 256 app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk | awk '{print $1}')
echo "BUILD_APK_SHA=$BUILD_SHA"
echo "BUILD_TEST_APK_SHA=$TEST_SHA"

echo "== JVM suites =="
./gradlew --offline :app:testDebugUnitTest \
  --tests "$PKG.VocabularyProjectionTest" \
  --tests "$PKG.VocabularyLoaderTest" > "$OUT/jvm.txt" 2>&1
python3 - "$INT0" "$OUT/jvm-status.txt" <<'PY'
import glob, os, sys, xml.etree.ElementTree as ET
base = os.path.join(sys.argv[1], "app/build/test-results/testDebugUnitTest")
lines = []
for f in sorted(glob.glob(os.path.join(base, "*Vocabulary*.xml"))):
    r = ET.parse(f).getroot()
    lines.append(f"JVM_RESULT|{r.get('name')}|tests={r.get('tests')}|failures={r.get('failures')}"
                 f"|errors={r.get('errors')}|skipped={r.get('skipped')}")
print("\n".join(lines))
open(sys.argv[2], "w").write("\n".join(lines) + "\n")
PY
cat "$OUT/jvm-status.txt"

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
  counts=$(grep -E "Tests run" "$OUT/$name.txt" | tail -1 || true)
  echo "ANDROID_RESULT|$name|${verdict:-no-verdict}|${counts:-no-counts}"
  grep -qE "^OK \(" "$OUT/$name.txt" || { echo "SUITE FAILURE: $name"; FAILED=$((FAILED+1)); }
}
run_suite VocabularyContextNavigationTest
run_suite VocabularyRepositoryTest
run_suite VocabularyNavigationTest
run_suite VocabularyDuplicateContextProbeTest
run_suite ReaderControllerTest
run_suite ReaderResumeTest
run_suite EncounterReaderTest
run_suite ReaderControllerCancellationTest

echo "RESULT|failures=$FAILED"
[ "$FAILED" -eq 0 ] || exit 1
echo "DONE"
