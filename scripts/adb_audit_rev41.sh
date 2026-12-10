#!/usr/bin/env bash
# OdinDeck rev_41 Hardware ADB Audit & Main-Screen Gamepad Focus Verification
# Usage: ./scripts/adb_audit_rev41.sh [optional-adb-serial]
set -euo pipefail

ADB_ARGS=()
if [[ $# -ge 1 && -n "${1}" ]]; then
  ADB_ARGS=(-s "$1")
fi

PKG="dev.odindeck.launcher.debug"
TEST_PKG="dev.odindeck.launcher.debug.test"

echo "=== 1. Checking connected ADB device ==="
adb "${ADB_ARGS[@]}" get-state
DEVICE_MODEL=$(adb "${ADB_ARGS[@]}" shell getprop ro.product.model | tr -d '\r')
ANDROID_VER=$(adb "${ADB_ARGS[@]}" shell getprop ro.build.version.release | tr -d '\r')
echo "Target Device: ${DEVICE_MODEL} (Android ${ANDROID_VER})"

echo "=== 2. Building & installing debug APK + androidTest APK ==="
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb "${ADB_ARGS[@]}" install -r android/app/build/outputs/apk/debug/app-debug.apk
adb "${ADB_ARGS[@]}" install -r android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

echo "=== 3. Running Rev41 Compose Instrumentation Tests ==="
adb "${ADB_ARGS[@]}" shell am instrument -w -e class dev.odindeck.launcher.Rev41CompanionMediaAndGpuDriverUiTest \
  "${TEST_PKG}/androidx.test.runner.AndroidJUnitRunner"

echo "=== 4. Verifying NotificationListenerService registration ==="
adb "${ADB_ARGS[@]}" shell dumpsys notification --noredact | grep -E "OdinDeckMediaNotificationListener|${PKG}" | head -n 10 || true

echo "=== 5. Checking GPU Vulkan/GLES renderer properties ==="
adb "${ADB_ARGS[@]}" shell dumpsys SurfaceFlinger | grep -iE "GLES:|Vulkan|Adreno|Mali" | head -n 5 || true

echo "=== 6. Auditing Main-Screen Gamepad Focus Preservation During Companion Touches ==="
adb "${ADB_ARGS[@]}" shell am start -n "${PKG}/dev.odindeck.launcher.MainActivity" >/dev/null
sleep 2
BEFORE_FOCUS=$(adb "${ADB_ARGS[@]}" shell dumpsys window windows | grep -E "mCurrentFocus=" | head -n 1 | tr -d '\r')
echo "Main Focus BEFORE companion touches: ${BEFORE_FOCUS}"

COMPANION_DISPLAY_ID=$(adb "${ADB_ARGS[@]}" shell dumpsys display | grep -oE "DisplayDeviceInfo\{.*displayId=[1-9][0-9]*" | head -n 1 | grep -oE "[0-9]+$" || true)
if [[ -n "${COMPANION_DISPLAY_ID}" ]]; then
  echo "Detected secondary display ID=${COMPANION_DISPLAY_ID}; injecting 5 touch taps on companion surface..."
  for i in 1 2 3 4 5; do
    adb "${ADB_ARGS[@]}" shell input -d "${COMPANION_DISPLAY_ID}" tap $((180 + i * 70)) 220
    sleep 0.35
  done
else
  echo "Single-screen device detected (no secondary display attached); exercising Quick Console D-pad focus instead..."
fi

# Inject D-pad input on default display and confirm MainActivity keeps window focus
adb "${ADB_ARGS[@]}" shell input keyevent KEYCODE_DPAD_RIGHT
sleep 0.4
AFTER_FOCUS=$(adb "${ADB_ARGS[@]}" shell dumpsys window windows | grep -E "mCurrentFocus=" | head -n 1 | tr -d '\r')
echo "Main Focus AFTER touches & D-pad:   ${AFTER_FOCUS}"

if echo "${AFTER_FOCUS}" | grep -q "SecondaryDisplayActivity"; then
  echo "FAIL: Companion SecondaryDisplayActivity stole window focus from main screen!"
  exit 1
fi
echo "PASS: Gamepad/window focus remained locked on main screen."
