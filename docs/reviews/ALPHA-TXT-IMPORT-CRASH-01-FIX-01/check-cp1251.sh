#!/bin/sh
# Focused check: the Windows-1251 fixture must not crash, and the editor must state
# the encoding explicitly (either its decoded kind plus the ambiguity warning, or a
# clean refusal). Prints PASS/FAIL lines and the raw provenance text it saw.
set -u

ROOT="/Users/gregorymatasov/Open Code Projects/ReaderHuider"
OUT="$ROOT/artifacts/ALPHA-TXT-IMPORT-CRASH-01-FIX-01"
ADB="$ROOT/artifacts/ALPHA-SDK/sdk/platform-tools/adb"
PKG="net.awkay.spanishreader.integration"
FILE="04_sinteticheskij_windows1251.txt"
FAILED=0

T() { "$ADB" -H 127.0.0.1 -P 15372 -s emulator-5566 "$@"; }
ui() { T shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; T shell cat /sdcard/ui.xml; }
center() { echo "$1" | tr '<' '\n<' | grep -E "$2" | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | head -1 |
  sed -E 's/.*\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\].*/\1 \2 \3 \4/' | awk '{print int(($1+$3)/2), int(($2+$4)/2)}'; }

pass() { echo "PASS|$1"; }
fail() { echo "FAIL|$1"; FAILED=$((FAILED+1)); }

# Get to Library regardless of where the picker currently is.
for _ in 1 2 3 4 5 6; do
  X=$(ui)
  echo "$X" | grep -q 'text="Load TXT"' && break
  R=$(center "$X" 'text="Replace"'); [ -n "$R" ] && { T shell input tap $R; sleep 3; continue; }
  C=$(center "$X" 'text="Cancel"');  [ -n "$C" ] && { T shell input tap $C; sleep 2; continue; }
  B=$(center "$X" 'content-desc="Back"'); [ -n "$B" ] && { T shell input tap $B; sleep 3; continue; }
  T shell input keyevent KEYCODE_BACK; sleep 2
done

T logcat -c 2>/dev/null || true
X=$(ui); L=$(center "$X" 'text="Load TXT"')
if [ -z "$L" ]; then fail "Load TXT not found"; echo "RESULT|failures=$FAILED"; exit 1; fi
T shell input tap $L; sleep 6

# The picker remembers its scroll position, so scroll to the top first.
for _ in 1 2 3 4 5; do T shell input swipe 540 900 540 1900 300; sleep 1; done
sleep 2

P=""
for _ in 1 2 3 4 5 6; do
  X=$(ui); P=$(center "$X" "text=\"$FILE\"")
  [ -n "$P" ] && break
  T shell input swipe 540 1800 540 900 300; sleep 2
done

if [ -z "$P" ]; then
  fail "$FILE not found in picker"
  T shell input keyevent KEYCODE_BACK
  echo "RESULT|failures=$FAILED"; exit 1
fi

T shell input tap $P; sleep 9
X=$(ui); R=$(center "$X" 'text="Replace"')
[ -n "$R" ] && { T shell input tap $R; sleep 11; }

if T logcat -d -b crash 2>/dev/null | grep -q "FATAL EXCEPTION"; then
  fail "c2 crashed: $(T logcat -d -b crash 2>/dev/null | grep -m1 -oE 'height of [0-9]+')"
elif ! T shell "ps -A | grep spanishreader | grep -v test >/dev/null" 2>/dev/null; then
  fail "c2 process gone"
else
  X=$(ui)
  NOTE=$(echo "$X" | tr '<' '\n<' | grep -oE "text=\"$FILE[^\"]*\"" | head -1)
  echo "INFO|provenance=$NOTE"
  # Either a decoded view with an explicit encoding/warning, or a clean refusal
  # (error text, no editor). Both are acceptable per TASK; a silent mojibake
  # editor with no note would not be.
  case "$NOTE" in
    *WINDOWS*|*1252*|*ambiguous*|*Encoding*|*encoding*)
      pass "c2 no crash, encoding stated explicitly" ;;
    "")
      if echo "$X" | grep -qiE 'text="[^"]*(not valid|unsupported|encoding|decode)[^"]*"'; then
        pass "c2 no crash, clean refusal shown"
      else
        fail "c2 no crash but no encoding note and no refusal"
      fi ;;
    *)
      fail "c2 no crash but provenance lacks an encoding note: $NOTE" ;;
  esac
fi

echo "RESULT|failures=$FAILED"
[ "$FAILED" -eq 0 ] || exit 1
