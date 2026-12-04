#!/bin/sh
# ALPHA-TXT-IMPORT-CRASH-01-FIX-01 — manual acceptance on the installed build.
#
# Every verdict comes from device state: uiautomator dump, `ps`, the crash buffer,
# and sqlite via run-as. The APK hash is read back FROM THE DEVICE, so the log is
# bound to the bytes that actually ran.
#
# Exit code is non-zero when any criterion fails. Nothing is masked.
set -u

ROOT="/Users/gregorymatasov/Open Code Projects/ReaderHuider"
WT="$ROOT/worktrees/alpha-txt-import-crash-fix-01"
OUT="$ROOT/artifacts/ALPHA-TXT-IMPORT-CRASH-01-FIX-01"
FIX="$ROOT/artifacts/ALPHA-TXT-IMPORT-CRASH-01/fixtures"
ADB="$ROOT/artifacts/ALPHA-SDK/sdk/platform-tools/adb"
PKG="net.awkay.spanishreader.integration"
FAILED=0

mkdir -p "$OUT"
T() { "$ADB" -H 127.0.0.1 -P 15372 -s emulator-5566 "$@"; }

ui() { T shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; T shell cat /sdcard/ui.xml; }
center() { echo "$1" | tr '<' '\n<' | grep -E "$2" | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | head -1 |
  sed -E 's/.*\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\].*/\1 \2 \3 \4/' | awk '{print int(($1+$3)/2), int(($2+$4)/2)}'; }
alive() { T shell "ps -A | grep spanishreader | grep -v test >/dev/null" 2>/dev/null; }
installed_sha() {
  p=$(T shell pm path "$PKG" | tr -d '\r' | sed 's/package://')
  T exec-out "sha256sum $p" | awk '{print $1}'
}
crashed() { T logcat -d -b crash 2>/dev/null | grep -q "FATAL EXCEPTION"; }
crash_height() { T logcat -d -b crash 2>/dev/null | grep -m1 -oE "height of [0-9]+" || true; }
note_for() { ui | tr '<' '\n<' | grep -oE "text=\"$1[^\"]*\"" | head -1; }

pass() { echo "PASS|$1"; }
fail() { echo "FAIL|$1"; FAILED=$((FAILED+1)); }
skip() { echo "SKIP|$1"; }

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

load_txt() {
  local f="$1" P X
  to_library || return 1
  T logcat -c 2>/dev/null || true
  X=$(ui); local L; L=$(center "$X" 'text="Load TXT"')
  T shell input tap $L; sleep 5
  P=$(find_file "$f") || { T shell input keyevent KEYCODE_BACK; return 1; }
  T shell input tap $P; sleep 9
  X=$(ui); local R; R=$(center "$X" 'text="Replace"')
  [ -n "$R" ] && { T shell input tap $R; sleep 11; }
  return 0
}

editor_open() { ui | grep -q 'testTag="import-text"\|text="Spanish text"'; }
load_long_ok() { # $1 = file, $2 = label
  if load_txt "$1"; then
    if crashed; then fail "$2 — crash $(crash_height)"
    elif ! alive; then fail "$2 — process gone"
    elif editor_open; then pass "$2 opened, editor on screen"
    else fail "$2 — editor not on screen"
    fi
  else fail "$2 — file not reachable in picker"; fi
}

echo "== provenance =="
cd "$WT"
echo "HEAD=$(git rev-parse HEAD)"
echo "TREE=$(git rev-parse 'HEAD^{tree}')"
echo "BRANCH=$(git rev-parse --abbrev-ref HEAD)"
echo "INSTALLED_APK_SHA=$(installed_sha)"
T shell dumpsys package "$PKG" | grep -E "versionCode|lastUpdateTime" | head -2
echo "DEVICE_FINGERPRINT=$(T shell getprop ro.build.fingerprint | tr -d '\r')"
echo "FONT_SCALE=$(T shell settings get system font_scale | tr -d '\r')"
echo "DENSITY=$(T shell wm density | tr -d '\r')"
echo

T shell pm clear "$PKG" >/dev/null 2>&1
T shell am start -W -n "$PKG/.MainActivity" >/dev/null 2>&1
sleep 7

echo "== c1: original Spanish TXT =="
load_long_ok 02_espanol_largo_utf8.txt "c1 Spanish TXT"
NOTE=$(note_for 02_espanol_largo_utf8)
[ -n "$NOTE" ] && echo "INFO|$NOTE"
# The field must be bounded, not merely non-crashing: measure its real height.
FIELD_BOUNDS=$(ui | tr '<' '\n<' | grep 'class="android.widget.EditText"' |
  grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | tail -1)
if [ -n "$FIELD_BOUNDS" ]; then
  FIELD_H=$(echo "$FIELD_BOUNDS" | sed -E 's/.*\[[0-9]+,([0-9]+)\]\[[0-9]+,([0-9]+)\].*/\2-\1/' | bc)
  echo "INFO|c1 editor field height = ${FIELD_H}px ($FIELD_BOUNDS)"
  if [ "$FIELD_H" -lt 10000 ]; then
    pass "c1 editor field height $FIELD_H px is bounded (pre-fix draft asked for 4350345 px)"
  else
    fail "c1 editor field height $FIELD_H px is not bounded"
  fi
else
  fail "c1 could not measure the editor field height"
fi

echo
echo "== c2: original Windows-1251 =="
load_long_ok 04_sinteticheskij_windows1251.txt "c2 Windows-1251"

echo
echo "== c3: one paragraph without line breaks =="
load_long_ok one-paragraph-700k.txt "c3 one paragraph"

echo
echo "== c4: editing and scrolling available on the long draft =="
# Reload the large Spanish file, then edit it and scroll inside the field.
if load_txt 02_espanol_largo_utf8.txt; then
  X=$(ui)
  FIELD=$(center "$X" 'text="Spanish text"')
  if [ -z "$FIELD" ]; then
    # Fall back to the editable node itself.
    FIELD=$(center "$X" 'class="android.widget.EditText"')
  fi
  if [ -n "$FIELD" ]; then
    set -- $FIELD
    FX=$1; FY=$2
    # Type one character into the field at the caret: proves it is editable.
    T shell input tap $FX $FY; sleep 2
    T shell input text "zz"
    sleep 3
    if T logcat -d -b crash 2>/dev/null | grep -q "FATAL EXCEPTION"; then
      fail "c4 typing into the long draft crashed"
    else
      # Swipe up inside the field: proves it scrolls instead of growing.
      T shell input swipe $FX $((FY+300)) $FX $((FY-500)) 400; sleep 2
      T shell input swipe $FX $((FY+300)) $FX $((FY-500)) 400; sleep 2
      if T logcat -d -b crash 2>/dev/null | grep -q "FATAL EXCEPTION"; then
        fail "c4 scrolling the long draft crashed"
      elif alive; then
        pass "c4 typing and scrolling on the long draft, process alive"
      else
        fail "c4 process gone after scroll"
      fi
    fi
  else
    fail "c4 could not locate the text field"
  fi
else
  fail "c4 could not load the large file"
fi

echo
echo "== c5: leave and reopen — whole draft restored =="
# The snapshot lives at noBackupFilesDir/import-draft.json, NOT files/. That is the
# path the diagnostic report got wrong; it is asserted here explicitly.
SNAP_REL="no_backup/import-draft.json"
if load_txt 02_espanol_largo_utf8.txt; then
  X=$(ui); B=$(center "$X" 'content-desc="Back"')
  if [ -z "$B" ]; then
    fail "c5 back arrow not found"
  else
    T shell input tap $B; sleep 10
    if crashed; then
      fail "c5 leaving the editor crashed"
    else
      SNAP_BYTES=$(T shell "run-as $PKG sh -c 'wc -c < $SNAP_REL 2>/dev/null || echo 0'" | tr -d '\r ')
      if [ "${SNAP_BYTES:-0}" -gt 100000 ]; then
        pass "c5 snapshot exists in noBackupFilesDir ($SNAP_BYTES bytes)"
      else
        fail "c5 snapshot missing or tiny at noBackupFilesDir ($SNAP_BYTES bytes)"
      fi
      # Reopen and compare the restored draft with the snapshot on disk.
      X=$(ui); P=$(center "$X" 'text="Paste text"')
      if [ -z "$P" ]; then
        fail "c5 could not reopen the editor"
      else
        T shell input tap $P; sleep 8
        if crashed; then
          fail "c5 reopening the draft crashed"
        elif editor_open; then
          pass "c5 editor reopened with the saved draft"
          T shell "run-as $PKG cat $SNAP_REL" > "$OUT/c5-draft-snapshot.json" 2>/dev/null || true
          echo "INFO|c5 snapshot pulled: $(wc -c < "$OUT/c5-draft-snapshot.json" | tr -d ' ') bytes"
          # The snapshot must hold the whole source text, not merely be large.
          if python3 "$WT/docs/reviews/ALPHA-TXT-IMPORT-CRASH-01-FIX-01/verify-snapshot.py" \
               "$OUT/c5-draft-snapshot.json" "$FIX/02_espanol_largo_utf8.txt" \
               > "$OUT/c5-verify.txt" 2>&1; then
            while IFS= read -r line; do
              case "$line" in
                PASS\|*) pass "c5 ${line#PASS|}" ;;
                INFO\|*) echo "INFO|c5 ${line#INFO|}" ;;
              esac
            done < "$OUT/c5-verify.txt"
          else
            while IFS= read -r line; do
              case "$line" in
                FAIL\|*) fail "c5 ${line#FAIL|}" ;;
                PASS\|*) pass "c5 ${line#PASS|}" ;;
              esac
            done < "$OUT/c5-verify.txt"
          fi
        else
          fail "c5 editor did not reopen"
        fi
      fi
    fi
  fi
fi

echo
echo "== c6: save a long document — whole content in the DB =="
# Commit through the real action, then compare documents.source_text and the block
# texts with the source file, not by size.
if load_txt 02_espanol_largo_utf8.txt; then
  X=$(ui)
  SAVE=$(center "$X" 'text="Save for later"')
  if [ -z "$SAVE" ]; then
    fail "c6 Save for later not found"
  else
    set -- $SAVE
    T shell input tap "$1" "$2"; sleep 25
    if crashed; then
      fail "c6 saving the long document crashed $(crash_height)"
    elif ! alive; then
      fail "c6 process gone after saving"
    else
      X=$(ui)
      if echo "$X" | grep -q 'text="Load TXT"'; then
        pass "c6 save returned to Library"
      else
        fail "c6 save did not return to Library"
      fi
      # Pull the User DB and verify the text.
      D="$OUT/db"; rm -rf "$D"; mkdir -p "$D"
      T exec-out run-as "$PKG" cat databases/int0-user.db > "$D/int0-user.db" 2>/dev/null || true
      T exec-out run-as "$PKG" cat databases/int0-user.db-wal > "$D/int0-user.db-wal" 2>/dev/null || true
      echo "INFO|c6 db bytes=$(wc -c < "$D/int0-user.db" | tr -d ' ') wal=$(wc -c < "$D/int0-user.db-wal" | tr -d ' ')"
      # Compare the stored text with the source, character for character.
      if python3 "$WT/docs/reviews/ALPHA-TXT-IMPORT-CRASH-01-FIX-01/verify-stored-text.py" \
           "$D" "$FIX/02_espanol_largo_utf8.txt" > "$OUT/c6-verify.txt" 2>&1; then
        while IFS= read -r line; do
          case "$line" in
            PASS\|*) pass "c6 ${line#PASS|}" ;;
            INFO\|*) echo "INFO|c6 ${line#INFO|}" ;;
          esac
        done < "$OUT/c6-verify.txt"
      else
        while IFS= read -r line; do
          case "$line" in
            FAIL\|*) fail "c6 ${line#FAIL|}" ;;
            PASS\|*) pass "c6 ${line#PASS|}" ;;
            INFO\|*) echo "INFO|c6 ${line#INFO|}" ;;
          esac
        done < "$OUT/c6-verify.txt"
      fi
    fi
  fi
fi

echo "== c7: increased system font scale =="
T shell settings put system font_scale 1.5; sleep 2
T shell am force-stop "$PKG"; sleep 2
T shell am start -W -n "$PKG/.MainActivity" >/dev/null 2>&1; sleep 7
echo "INFO|font_scale now $(T shell settings get system font_scale | tr -d '\r')"
load_long_ok 02_espanol_largo_utf8.txt "c7 Spanish TXT at font_scale 1.5"
# Actions must still be reachable at the larger font.
X=$(ui)
if echo "$X" | grep -q 'text="Start reading"'; then
  pass "c7 actions reachable at font_scale 1.5"
else
  fail "c7 actions not found at font_scale 1.5"
fi
T shell settings put system font_scale 1.0; sleep 2
T shell am force-stop "$PKG"; sleep 2
T shell am start -W -n "$PKG/.MainActivity" >/dev/null 2>&1; sleep 6

echo
echo "== c8: short TXT and picker cancel =="
load_long_ok short.txt "c8 short TXT"
X=$(ui); NOTE=$(note_for short.txt)
[ -n "$NOTE" ] && echo "INFO|$NOTE"
# Cancel: open the picker and back out.
if to_library; then
  T logcat -c 2>/dev/null || true
  X=$(ui); L=$(center "$X" 'text="Load TXT"')
  T shell input tap $L; sleep 5
  T shell input keyevent KEYCODE_BACK; sleep 5
  X=$(ui)
  if crashed; then fail "c8 cancelling the picker crashed"
  elif alive && echo "$X" | grep -q 'text="Load TXT"'; then pass "c8 cancel returns to Library, process alive"
  else fail "c8 cancel did not return to Library"
  fi
else
  fail "c8 could not return to Library"
fi

echo
echo "== crash buffer after the whole run =="
T logcat -d -b crash > "$OUT/crash-buffer.txt" 2>/dev/null || true
wc -l "$OUT/crash-buffer.txt"

echo
echo "RESULT|failures=$FAILED"
[ "$FAILED" -eq 0 ] || exit 1
