#!/bin/sh
# ALPHA-TXT-IMPORT-CRASH-01 — bind the crash evidence to one installed artifact.
#
# The APK hash is read back FROM THE DEVICE (`pm path` -> sha256sum), so the log
# proves which bytes actually produced the crash below it. The build hash is also
# printed for contrast; they are equal whenever the install is the fresh build.
set -eu

ROOT="/Users/gregorymatasov/Open Code Projects/ReaderHuider"
WT="$ROOT/worktrees/alpha-txt-import-crash-01"
INT0="$WT/experiments/06-integration/INT0"
OUT="$ROOT/artifacts/ALPHA-TXT-IMPORT-CRASH-01/evidence"
FIX="$ROOT/artifacts/ALPHA-TXT-IMPORT-CRASH-01/fixtures"
ADB="$ROOT/artifacts/ALPHA-SDK/sdk/platform-tools/adb"
PKG="net.awkay.spanishreader.integration"

export JAVA_HOME="$ROOT/main/.cache/tools/jdk21/Contents/Home"
export ANDROID_HOME="$ROOT/artifacts/ALPHA-SDK/sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export GRADLE_USER_HOME="$ROOT/main/.cache/gradle-handoff-alpha"

mkdir -p "$OUT"
T() { "$ADB" -H 127.0.0.1 -P 15372 -s emulator-5566 "$@"; }

ui() { T shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; T shell cat /sdcard/ui.xml; }
center() { echo "$1" | tr '<' '\n<' | grep -E "$2" | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | head -1 |
  sed -E 's/.*\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\].*/\1 \2 \3 \4/' | awk '{print int(($1+$3)/2), int(($2+$4)/2)}'; }
alive() { T shell "ps -A | grep spanishreader | grep -v test >/dev/null" 2>/dev/null; }
installed_apk_sha() {
  p=$(T shell pm path "$PKG" | tr -d '\r' | sed 's/package://')
  T exec-out "sha256sum $p" | awk '{print $1}'
}
crash_height() { T logcat -d -b crash 2>/dev/null | grep -m1 -oE "height of [0-9]+" || true; }

to_library() {
  for _ in 1 2 3 4 5 6; do
    alive || { T shell am start -W -n "$PKG/.MainActivity" >/dev/null 2>&1; sleep 6; }
    local X; X=$(ui)
    echo "$X" | grep -q 'text="Load TXT"' && return 0
    local C; C=$(center "$X" 'text="Cancel"');  [ -n "$C" ] && { T shell input tap $C; sleep 2; continue; }
    local R; R=$(center "$X" 'text="Replace"'); [ -n "$R" ] && { T shell input tap $R; sleep 3; continue; }
    local B; B=$(center "$X" 'content-desc="Back"'); [ -n "$B" ] && { T shell input tap $B; sleep 3; continue; }
    T shell input keyevent KEYCODE_BACK; sleep 2
  done
  return 1
}

# Walks the picker list until the named file is on screen. The list is sorted, so one
# fixed swipe is not enough for every fixture.
find_file() {
  local f="$1" X P i
  X=$(ui); P=$(center "$X" "text=\"$f\"")
  [ -n "$P" ] && { echo "$P"; return 0; }
  for i in 1 2 3 4 5 6; do
    T shell input swipe 540 1800 540 800 300; sleep 2
    X=$(ui); P=$(center "$X" "text=\"$f\"")
    [ -n "$P" ] && { echo "$P"; return 0; }
  done
  return 1
}

probe() {
  local f="$1"
  to_library || { echo "$f VERDICT=NAV_FAIL"; return; }
  T logcat -c 2>/dev/null
  local X L; X=$(ui); L=$(center "$X" 'text="Load TXT"')
  T shell input tap $L; sleep 5
  local P; if ! P=$(find_file "$f"); then
    echo "$f VERDICT=FILE_NOT_VISIBLE"; T shell input keyevent KEYCODE_BACK; sleep 2; return
  fi
  T shell input tap $P; sleep 8
  X=$(ui); local R; R=$(center "$X" 'text="Replace"')
  [ -n "$R" ] && { T shell input tap $R; }
  # A crash is proven by the crash buffer record, not by `ps`: the process can linger
  # briefly while being torn down, which produced a false ALIVE before.
  local i h=""
  for i in $(seq 1 20); do
    h=$(crash_height || true)
    [ -n "$h" ] && break
    alive || break
    sleep 1
  done
  if [ -n "$h" ]; then
    local rec; rec=$(T logcat -d -b crash 2>/dev/null | grep -m1 "FATAL EXCEPTION")
    echo "$f VERDICT=CRASH $h"
    echo "$f CRASH_RECORD=$rec"
    sleep 3
  else
    X=$(ui)
    local note; note=$(echo "$X" | tr '<' '\n<' | grep -oE "text=\"$f[^\"]*\"" | head -1)
    if [ -n "$note" ]; then echo "$f VERDICT=LOADED provenance=$note"
    else echo "$f VERDICT=NO_CRASH_NO_PROVENANCE"; fi
  fi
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

echo "== build baseline =="
cd "$INT0"
./gradlew --offline :app:assembleDebug >/dev/null
BUILD_APK_SHA=$(shasum -a 256 app/build/outputs/apk/debug/app-debug.apk | awk '{print $1}')
echo "BUILD_APK_SHA=$BUILD_APK_SHA"

echo "== install =="
T install -r app/build/outputs/apk/debug/app-debug.apk | tee /dev/stderr | grep -q Success || { echo "INSTALL FAILED"; exit 1; }
INSTALLED_SHA=$(installed_apk_sha)
echo "INSTALLED_APK_SHA=$INSTALLED_SHA"
if [ "$BUILD_APK_SHA" = "$INSTALLED_SHA" ]; then
  echo "BINDING=installed-apk-equals-build"
else
  echo "BINDING=MISMATCH"
fi
T shell dumpsys package "$PKG" | grep -E "versionCode|lastUpdateTime" | head -2

echo "== fixture hashes (owner fixtures) =="
shasum -a 256 "$FIX/02_espanol_largo_utf8.txt" "$FIX/04_sinteticheskij_windows1251.txt" "$FIX/short.txt"

echo "== crash matrix on INSTALLED_APK_SHA=$INSTALLED_SHA =="
T shell pm clear "$PKG" >/dev/null 2>&1
T shell am start -W -n "$PKG/.MainActivity" >/dev/null 2>&1
sleep 6
probe 02_espanol_largo_utf8.txt
probe 04_sinteticheskij_windows1251.txt
probe short.txt
probe mid-70k.txt
probe mid-75k.txt
probe one-paragraph-700k.txt

echo "== crash buffer copy after the matrix =="
T logcat -d -b crash > "$OUT/crash-buffer-after-matrix.txt" 2>/dev/null || true
wc -l "$OUT/crash-buffer-after-matrix.txt"

echo "DONE"
