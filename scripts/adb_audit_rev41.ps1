# OdinDeck rev_41 Hardware ADB Audit & Main-Screen Gamepad Focus Verification (Windows PowerShell)
# Usage: .\scripts\adb_audit_rev41.ps1 [-Serial <adb-serial>]
param(
    [string]$Serial = ""
)
$ErrorActionPreference = "Stop"

$adbArgs = @()
if ($Serial -ne "") { $adbArgs = @("-s", $Serial) }

$pkg = "dev.odindeck.launcher.debug"
$testPkg = "dev.odindeck.launcher.debug.test"

Write-Host "=== 1. Checking connected ADB device ==="
& adb @adbArgs get-state
$model = (& adb @adbArgs shell getprop ro.product.model).Trim()
$ver = (& adb @adbArgs shell getprop ro.build.version.release).Trim()
Write-Host "Target Device: $model (Android $ver)"

Write-Host "=== 2. Building & installing debug APK + androidTest APK ==="
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest
& adb @adbArgs install -r android\app\build\outputs\apk\debug\app-debug.apk
& adb @adbArgs install -r android\app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk

Write-Host "=== 3. Running Rev41 Compose Instrumentation Tests ==="
& adb @adbArgs shell am instrument -w -e class dev.odindeck.launcher.Rev41CompanionMediaAndGpuDriverUiTest "$testPkg/androidx.test.runner.AndroidJUnitRunner"

Write-Host "=== 4. Verifying NotificationListenerService registration ==="
& adb @adbArgs shell dumpsys notification --noredact | Select-String -Pattern "OdinDeckMediaNotificationListener|$pkg" | Select-Object -First 10

Write-Host "=== 5. Checking GPU Vulkan/GLES renderer properties ==="
& adb @adbArgs shell dumpsys SurfaceFlinger | Select-String -Pattern "GLES:|Vulkan|Adreno|Mali" | Select-Object -First 5

Write-Host "=== 6. Auditing Main-Screen Gamepad Focus Preservation During Companion Touches ==="
& adb @adbArgs shell am start -n "$pkg/dev.odindeck.launcher.MainActivity" | Out-Null
Start-Sleep -Seconds 2
$beforeFocus = (& adb @adbArgs shell dumpsys window windows | Select-String -Pattern "mCurrentFocus=" | Select-Object -First 1).ToString().Trim()
Write-Host "Main Focus BEFORE companion touches: $beforeFocus"

$displayDump = & adb @adbArgs shell dumpsys display | Select-String -Pattern "displayId=([1-9]\d*)" | Select-Object -First 1
if ($displayDump) {
    $compId = $displayDump.Matches[0].Groups[1].Value
    Write-Host "Detected secondary display ID=$compId; injecting 5 touch taps on companion surface..."
    for ($i = 1; $i -le 5; $i++) {
        $x = 180 + ($i * 70)
        & adb @adbArgs shell input -d $compId tap $x 220
        Start-Sleep -Milliseconds 350
    }
} else {
    Write-Host "Single-screen device detected (no secondary display attached); exercising D-pad focus on main display..."
}

& adb @adbArgs shell input keyevent KEYCODE_DPAD_RIGHT
Start-Sleep -Milliseconds 400
$afterFocus = (& adb @adbArgs shell dumpsys window windows | Select-String -Pattern "mCurrentFocus=" | Select-Object -First 1).ToString().Trim()
Write-Host "Main Focus AFTER touches & D-pad:   $afterFocus"

if ($afterFocus -match "SecondaryDisplayActivity") {
    Write-Error "FAIL: Companion SecondaryDisplayActivity stole window focus from main screen!"
    exit 1
}
Write-Host "PASS: Gamepad/window focus remained locked on main screen."
