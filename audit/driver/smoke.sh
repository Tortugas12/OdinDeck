#!/usr/bin/env bash
# Proves the setup: install, launch, screenshot, UI tree, and that a crash is detected.
set -euo pipefail
OUT=${OUT:-audit-out}; PKG=dev.odindeck.launcher.debug
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
adb logcat -c
adb shell am start -W -n $PKG/dev.odindeck.launcher.MainActivity | tee "$OUT/start.txt"
sleep 12
adb exec-out screencap -p > "$OUT/launch.png"
adb shell uiautomator dump /sdcard/ui.xml | tee "$OUT/uidump.txt"
adb pull /sdcard/ui.xml "$OUT/ui.xml" || echo "UI_DUMP_FAILED"
adb logcat -d > "$OUT/logcat.txt"
adb shell dumpsys gfxinfo $PKG > "$OUT/gfxinfo.txt"
adb shell dumpsys meminfo $PKG > "$OUT/meminfo.txt"
adb shell pidof $PKG
# Only this app's crash counts. Android names the crashed process on the line or two after "FATAL EXCEPTION".
if grep -A 2 "FATAL EXCEPTION" "$OUT/logcat.txt" | grep -q "Process: ${PKG//./\\.},"; then echo "APP CRASHED ON LAUNCH"; exit 1; fi
# Self-test of crash detection
adb shell am crash $PKG; sleep 3
adb logcat -b crash -d > "$OUT/crash-selftest.txt"
grep -q "$PKG" "$OUT/crash-selftest.txt" && echo "CRASH_DETECTION_OK"
grep -oE 'text="[^"]+"' "$OUT/ui.xml" | head -40
