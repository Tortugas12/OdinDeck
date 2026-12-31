#!/usr/bin/env bash
# Create and boot an AVD, then run the given command against it.
# Env: API, WIDTH, HEIGHT, DPI, RAM
set -euo pipefail
API=${API:-35} WIDTH=${WIDTH:-1920} HEIGHT=${HEIGHT:-1080} DPI=${DPI:-320} RAM=${RAM:-4096}
OUT=${OUT:-audit-out}; mkdir -p "$OUT"
BIN=$(dirname "$(find "$ANDROID_HOME/cmdline-tools" -name sdkmanager -type f | head -n 1)")
IMG="system-images;android-$API;google_apis;x86_64"
# A download that breaks off once must not cost a whole suite.
for try in 1 2 3 4; do
  (yes || true) | "$BIN/sdkmanager" --install "$IMG" emulator platform-tools >>"$OUT/sdkmanager.log" 2>&1 && break
  echo "sdkmanager attempt $try failed"; [ "$try" -lt 4 ]; sleep 15
done
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
export ANDROID_AVD_HOME="$HOME/.android/avd"; mkdir -p "$ANDROID_AVD_HOME"
echo no | "$BIN/avdmanager" create avd --force -n audit -k "$IMG" >/dev/null
cat >> "$ANDROID_AVD_HOME/audit.avd/config.ini" <<CFG
hw.lcd.width=$WIDTH
hw.lcd.height=$HEIGHT
hw.lcd.density=$DPI
hw.ramSize=$RAM
hw.cpu.ncore=4
hw.keyboard=yes
hw.mainKeys=no
disk.dataPartition.size=6G
CFG
emulator -accel-check
emulator -avd audit -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect >"$OUT/emulator.log" 2>&1 &
EMU=$!
trap 'adb emu kill >/dev/null 2>&1 || kill $EMU || true' EXIT
timeout 300 adb wait-for-device
timeout 300 bash -c 'until [ "$(adb shell getprop sys.boot_completed | tr -d "\r")" = 1 ]; do sleep 2; done'
for i in 1 2 3 4 5; do
  adb root >/dev/null 2>&1 || true; sleep 2; timeout 60 adb wait-for-device || true
  [ "$(adb shell id -u 2>/dev/null | tr -d '\r')" = 0 ] && break
  echo "adb root attempt $i failed"; sleep 3
done
[ "$(adb shell id -u | tr -d '\r')" = 0 ]
adb shell settings put global hide_error_dialogs 1
adb shell input keyevent 82
"$@"
