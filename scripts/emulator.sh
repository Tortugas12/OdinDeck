#!/usr/bin/env bash
# Instrumented tests plus an audit of the log. Usage: scripts/emulator.sh [fully.qualified.TestClass]
set -euo pipefail
cd "$(dirname "$0")/.."
test_class="${1:-}"
out="test_artifacts/${PROFILE:-local}"

adb get-state >/dev/null 2>&1 || { echo "ERROR: no emulator or device. Run the GitHub workflow instead."; exit 1; }
mkdir -p "$out"
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1 || true
adb logcat -c || true

# Memory and the log are recorded while the tests run, because nothing can be asked of an emulator that has died.
(while sleep 5; do
  echo "$(date +%T) free MB $(free -m | awk '/^Mem/ {print $7}'), emulator KB $(ps -eo rss=,comm= | awk '/qemu/ {print $1}')"
done) >"$out/memory.txt" 2>&1 </dev/null &
memory_pid=$!
adb logcat >"$out/logcat.txt" 2>&1 </dev/null &
log_pid=$!
trap 'kill "$memory_pid" "$log_pid" 2>/dev/null || true' EXIT

args=()
if [ -n "$test_class" ]; then args+=("-Pandroid.testInstrumentationRunnerArguments.class=$test_class"); fi
status=0
./gradlew connectedDebugAndroidTest "${args[@]}" --stacktrace || status=$?

# The tests uninstall the app, so open it once more for a screenshot of the real thing.
app=dev.odindeck.launcher
if ./gradlew :app:installDebug -q && adb shell am start -W -n "$app.debug/$app.MainActivity"; then sleep 5; fi
timeout 30 adb exec-out screencap -p >"$out/screen.png" || true
timeout 30 adb shell dumpsys window | grep mCurrentFocus || true

# Emulator system apps freeze now and then. They are listed, and only this app's crashes and freezes fail the run.
grep -E "ANR in |FATAL EXCEPTION" "$out/logcat.txt" || true
ours="${app//./\\.}"
if grep -E "ANR in $ours|Process: $ours|>>> $ours" "$out/logcat.txt"; then
  echo "AUDIT FAILED: this app crashed or froze."
  status=1
fi
if [ "$status" -ne 0 ]; then
  echo "--- memory"; tail -n 30 "$out/memory.txt"
  echo "--- host"; sudo -n dmesg 2>/dev/null | tail -n 25 || true
  echo "--- app"
  grep -E "TestRunner|AndroidRuntime|lowmemorykiller|OutOfMemory|libc +:|DEBUG +:" "$out/logcat.txt" | tail -n 80 || true
  echo "--- last lines"; tail -n 40 "$out/logcat.txt"
fi
echo "Review the screenshot and log in $out before calling this clean."
exit "$status"
