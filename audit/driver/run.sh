#!/usr/bin/env bash
# Install everything, start the mock, run one suite.  Usage: run.sh SUITE [LIBRARY_SIZE]
set -uo pipefail
export PKG=${PKG:-dev.odindeck.launcher.debug}
OUT=${OUT:-audit-out}; mkdir -p "$OUT"; SUITE=$1; SIZE=${2:-50}; APKS=${APKS:-apks}; export SIZE
ffmpeg -loglevel error -y -f lavfi -i testsrc2=size=1280x720:rate=30 -f lavfi -i sine=frequency=440 -t 60 \
  -c:v libx264 -preset veryfast -b:v 1M -pix_fmt yuv420p -c:a aac -movflags +faststart /tmp/clip.mp4
python3 audit/mock/server.py --size "$SIZE" --media /tmp/clip.mp4 >"$OUT/mock.txt" 2>&1 &
MOCK=$!
adb logcat -G 16M
adb install -r -g "$APKS/${APP:-app-debug.apk}"
for a in "$APKS"/stubs/*.apk; do adb install -r "$a" >/dev/null || echo "stub failed: $a"; done
adb shell locksettings set-disabled true >/dev/null
adb logcat -c
timeout "${LIMIT:-2700}" python3 "audit/driver/$SUITE.py"; rc=$?
adb logcat -d >"$OUT/logcat.txt"; adb logcat -b crash -d >"$OUT/crash.txt"
adb shell dumpsys meminfo $PKG >"$OUT/meminfo.txt"
kill $MOCK
exit $rc
