<#
.SYNOPSIS
    Simulates plugging, switching, and unplugging VITURE Beast XR glasses on an Android Emulator.

.DESCRIPTION
    Wraps `adb emu multidisplay` for the Odin3_XR emulator so you or Antigravity CLI (`agy`)
    can toggle between 2D (1920x1200), 3D SBS (3840x1080 / 3840x1200), and unplugged states
    during multi-display and XR UI testing.

.EXAMPLE
    .\xr-sim.ps1 -Mode 2d
    .\xr-sim.ps1 -Mode sbs
    .\xr-sim.ps1 -Mode sbs1200
    .\xr-sim.ps1 -Mode off
    .\xr-sim.ps1 -Mode status
    .\xr-sim.ps1 -Mode sbs -Serial emulator-5554 -Dpi 240
#>
[CmdletBinding()]
param(
    [Parameter(Position = 0)]
    [ValidateSet('2d', 'sbs', 'sbs1200', 'off', 'status')]
    [string]$Mode = 'status',

    [string]$Serial = '',

    [ValidateRange(120, 640)]
    [int]$Dpi = 240,

    [ValidateRange(1, 3)]
    [int]$DisplayId = 1
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

function Resolve-Adb {
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    if ($env:ANDROID_HOME) {
        $candidate = Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'
        if (Test-Path $candidate) { return $candidate }
    }
    throw "adb not found on PATH or under ANDROID_HOME\platform-tools."
}

function Resolve-EmulatorSerial {
    param([string]$AdbPath, [string]$RequestedSerial)

    if (-not [string]::IsNullOrWhiteSpace($RequestedSerial)) {
        return $RequestedSerial
    }

    $lines = & $AdbPath devices | Where-Object { $_ -match '^emulator-\d+\s+device$' }
    $serials = @($lines | ForEach-Object { ($_ -split '\s+')[0] })

    if ($serials.Count -eq 0) {
        throw "No running Android emulator found. Start one first (e.g. 'android emulator start Odin3_XR')."
    }
    if ($serials.Count -gt 1) {
        Write-Warning "Multiple emulators detected ($($serials -join ', ')); targeting $($serials[0]). Pass -Serial to override."
    }
    return $serials[0]
}

function Set-XrSimKindProp {
    param(
        [string]$AdbPath,
        [string]$TargetSerial,
        [string]$Kind
    )
    & $AdbPath -s $TargetSerial shell setprop debug.odindeck.xr_sim_kind $Kind 2>$null | Out-Null
}

function Show-ActiveDisplays {
    param([string]$AdbPath, [string]$TargetSerial)

    $simKind = (& $AdbPath -s $TargetSerial shell getprop debug.odindeck.xr_sim_kind 2>$null | Out-String).Trim()
    if (-not [string]::IsNullOrWhiteSpace($simKind)) {
        Write-Host "debug.odindeck.xr_sim_kind=$simKind"
    }
    $dump = & $AdbPath -s $TargetSerial shell dumpsys display
    $matches = $dump | Select-String -Pattern 'DisplayDeviceInfo\{[^}]+\}'
    if (-not $matches) {
        Write-Host "No display info returned for $TargetSerial."
        return
    }
    Write-Host "Active displays on ${TargetSerial}:"
    foreach ($m in $matches) {
        if ($m.Line -match 'DisplayDeviceInfo\{"([^"]+)": uniqueId="([^"]+)", (\d+ x \d+)') {
            Write-Host "  - $($Matches[1]) ($($Matches[2])): $($Matches[3])"
        }
    }
}

function Invoke-AdbEmu {
    param(
        [string]$AdbPath,
        [string]$TargetSerial,
        [string[]]$EmuArgs
    )

    $output = & $AdbPath -s $TargetSerial emu @EmuArgs 2>&1
    $exitCode = $LASTEXITCODE
    $text = ($output | ForEach-Object { $_.ToString() }) -join [Environment]::NewLine
    if (-not [string]::IsNullOrWhiteSpace($text)) {
        Write-Host $text
    }
    if ($exitCode -ne 0) {
        exit $exitCode
    }
    if ($text -match '(?m)^KO:') {
        $isUnsupported = $text -match 'KO:\s*setMultiDisplay not supported'
        $isInvalidDelId = $text -match 'KO:\s*invalid display id' -and $EmuArgs.Count -ge 2 -and $EmuArgs[1] -eq 'del'
        if (($isUnsupported -or $isInvalidDelId) -and $EmuArgs.Count -ge 2 -and $EmuArgs[0] -eq 'multidisplay') {
            if ($EmuArgs[1] -eq 'add' -and $EmuArgs.Count -ge 6) {
                $overlaySpec = "$($EmuArgs[3])x$($EmuArgs[4])/$($EmuArgs[5])"
                Write-Host "Notice: 'adb emu multidisplay' is unsupported on this emulator; falling back to overlay_display_devices ($overlaySpec)."
                & $AdbPath -s $TargetSerial shell settings put global overlay_display_devices $overlaySpec
                if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
                return
            }
            if ($EmuArgs[1] -eq 'del') {
                Write-Host "Notice: 'adb emu multidisplay del' fell back to clearing overlay_display_devices."
                & $AdbPath -s $TargetSerial shell settings put global overlay_display_devices null | Out-Null
                if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
                return
            }
        }
        Write-Error "adb emu command failed: $text"
        exit 1
    }
}

$adb = Resolve-Adb
$target = Resolve-EmulatorSerial -AdbPath $adb -RequestedSerial $Serial

switch ($Mode) {
    '2d' {
        Write-Host "Attaching simulated VITURE Beast (2D 1920x1200 @ ${Dpi}dpi) on $target (display $DisplayId)..."
        Set-XrSimKindProp -AdbPath $adb -TargetSerial $target -Kind 'viture_beast'
        Invoke-AdbEmu -AdbPath $adb -TargetSerial $target -EmuArgs @('multidisplay', 'add', "$DisplayId", '1920', '1200', "$Dpi", '0')
        Start-Sleep -Milliseconds 500
        Show-ActiveDisplays -AdbPath $adb -TargetSerial $target
    }
    'sbs' {
        Write-Host "Attaching simulated VITURE Beast (3D SBS 3840x1080 @ ${Dpi}dpi) on $target (display $DisplayId)..."
        Set-XrSimKindProp -AdbPath $adb -TargetSerial $target -Kind 'viture_beast'
        Invoke-AdbEmu -AdbPath $adb -TargetSerial $target -EmuArgs @('multidisplay', 'add', "$DisplayId", '3840', '1080', "$Dpi", '0')
        Start-Sleep -Milliseconds 500
        Show-ActiveDisplays -AdbPath $adb -TargetSerial $target
    }
    'sbs1200' {
        Write-Host "Attaching simulated VITURE Beast (3D SBS 3840x1200 @ ${Dpi}dpi) on $target (display $DisplayId)..."
        Set-XrSimKindProp -AdbPath $adb -TargetSerial $target -Kind 'viture_beast'
        Invoke-AdbEmu -AdbPath $adb -TargetSerial $target -EmuArgs @('multidisplay', 'add', "$DisplayId", '3840', '1200', "$Dpi", '0')
        Start-Sleep -Milliseconds 500
        Show-ActiveDisplays -AdbPath $adb -TargetSerial $target
    }
    'off' {
        Write-Host "Detaching simulated XR display (display $DisplayId) on $target..."
        Set-XrSimKindProp -AdbPath $adb -TargetSerial $target -Kind 'none'
        Invoke-AdbEmu -AdbPath $adb -TargetSerial $target -EmuArgs @('multidisplay', 'del', "$DisplayId")
        Start-Sleep -Milliseconds 500
        Show-ActiveDisplays -AdbPath $adb -TargetSerial $target
    }
    'status' {
        Show-ActiveDisplays -AdbPath $adb -TargetSerial $target
    }
}
