#!/bin/sh
# ALPHA-DATA-RECOVERY-01 force-stop recovery check.
# Usage: run-force-stop-check.sh <adb-port> <serial> <label>
# Each step is a separate process; the stop in step 3 interrupts a live holder.
set -u
PORT="${1:-15372}"
SERIAL="${2:-emulator-5566}"
LABEL="${3:-api36}"
ROOT="/Users/gregorymatasov/Open Code Projects/ReaderHuider"
ADB="$ROOT/artifacts/ALPHA-SDK/sdk/platform-tools/adb"
OUT="$ROOT/artifacts/ALPHA-DATA-RECOVERY-01"
PKG="net.awkay.spanishreader.integration"
RUNNER="$PKG.test/androidx.test.runner.AndroidJUnitRunner"
CLASS="net.awkay.spanishreader.integration.ForceStopRecoveryTest"
APK="/Users/gregorymatasov/Open Code Projects/ReaderHuider/worktrees/alpha-data-recovery-01/experiments/06-integration/INT0/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
T() { "$ADB" -H 127.0.0.1 -P "$PORT" -s "$SERIAL" "$@"; }
mkdir -p "$OUT"

echo "== device ($LABEL) =="
T shell getprop ro.build.version.sdk
T shell getprop ro.build.version.release
T shell getprop ro.product.cpu.abi

T install -r -t "$APK" >/dev/null 2>&1 || { echo "INSTALL FAILED"; exit 1; }

# Each phase is inert unless this argument names it, so the class cannot disturb an
# ordinary suite run: it neither clears the shared preference file nor blocks for 120 s.
PHASE="-e forceStopRecoveryPhase"

echo "== step 1: seed synthetic state =="
T shell am instrument -w -r $PHASE seed -e class "$CLASS#phase1SeedSyntheticUserState" "$RUNNER" \
  > "$OUT/force-stop-$LABEL-phase1.txt" 2>&1
STEP1=$(grep -cE "^OK \(1 test\)" "$OUT/force-stop-$LABEL-phase1.txt")
echo "seed_ok=$STEP1"

echo "== step 2: hold the database open in a live process =="
T logcat -c 2>/dev/null
T shell am instrument -w -r $PHASE hold -e class "$CLASS#phase2HoldTheDatabaseOpenToBeForceStopped" "$RUNNER" \
  > "$OUT/force-stop-$LABEL-holder.txt" 2>&1 &
for _ in $(seq 1 30); do
  T logcat -d -b all 2>/dev/null | grep -q RECOVERY_HOLD && break
  sleep 2
done
HOLD=$(T logcat -d -b all 2>/dev/null | grep -o "RECOVERY_HOLD .*" | tail -1)
PID_BEFORE=$(T shell "pidof $PKG" | tr -d '\r')
echo "holder_pid_before=$PID_BEFORE $HOLD"

echo "== step 3: force-stop the LIVE process =="
T shell am force-stop "$PKG"
echo "force_stop_exit=$?"
sleep 2
PID_AFTER=$(T shell "pidof $PKG" | tr -d '\r')
echo "pid_after_force_stop=${PID_AFTER:-none}"
grep -E "Process crashed|INSTRUMENTATION_STATUS_CODE" "$OUT/force-stop-$LABEL-holder.txt" | tail -2

echo "== step 4: start the real app, then stop it =="
T shell am start -W -n "$PKG/.MainActivity" 2>&1 | grep -E "TotalTime|Complete"
sleep 3
echo "app_pid=$(T shell "pidof $PKG" | tr -d '\r')"
T shell am force-stop "$PKG"
echo "second_stop_exit=$?"

echo "== step 5: verify in a brand-new process =="
T logcat -c 2>/dev/null
T shell am instrument -w -r $PHASE verify -e class "$CLASS#phase3EverythingSurvivedTheForceStop" "$RUNNER" \
  > "$OUT/force-stop-$LABEL-phase3.txt" 2>&1
grep -E "^OK \(|^Tests run|FAILURES" "$OUT/force-stop-$LABEL-phase3.txt" | tail -2
T logcat -d -b all 2>/dev/null | grep -o "RECOVERY_PHASE3 ok.*" | tail -1
