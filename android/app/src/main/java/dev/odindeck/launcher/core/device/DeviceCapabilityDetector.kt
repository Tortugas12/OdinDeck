package dev.odindeck.launcher.core.device

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Build
import android.provider.Settings
import android.view.Display
import androidx.compose.runtime.Immutable
import com.topjohnwu.superuser.Shell
import rikka.shizuku.Shizuku
import kotlin.math.roundToInt

enum class PowerAction(
    val label: String,
    val description: String,
) {
    SLEEP_LOCK("Sleep / Lock", "Turn off the display and lock the handheld"),
    REBOOT("Reboot", "Restart the Android handheld"),
    POWER_OFF("Power Off", "Shut down the device cleanly"),
}

@Immutable
data class DeviceCapabilities(
    val hasRoot: Boolean = false,
    val hasShizuku: Boolean = false,
    val hasAynHardware: Boolean = false,
    val hasScreenLockAccessibility: Boolean = false,
    val supportedRefreshRatesHz: List<Int> = emptyList(),
    val activeRefreshRateHz: Int = 60,
) {
    val supportsRefreshRateSwitch: Boolean
        get() = supportedRefreshRatesHz.size > 1
}

object DeviceCapabilityDetector {
    fun resolveAvailablePowerActions(caps: DeviceCapabilities): List<PowerAction> =
        buildList {
            if (caps.hasRoot || caps.hasShizuku || caps.hasScreenLockAccessibility) {
                add(PowerAction.SLEEP_LOCK)
            }
            if (caps.hasRoot) {
                add(PowerAction.REBOOT)
                add(PowerAction.POWER_OFF)
            }
        }

    fun resolveNextRefreshRateHz(
        supportedRatesHz: List<Int>,
        currentHz: Int,
    ): Int? {
        val sorted = supportedRatesHz.filter { it >= 30 }.distinct().sorted()
        if (sorted.size < 2) return null
        val idx = sorted.indexOfFirst { it >= currentHz }
        return if (idx < 0 || idx == sorted.lastIndex) sorted.first() else sorted[idx + 1]
    }

    suspend fun detect(
        context: Context,
        allowRoot: Boolean,
        allowShizuku: Boolean,
    ): DeviceCapabilities {
        val hasRoot =
            allowRoot &&
                runCatching { Shell.isAppGrantedRoot() == true || Shell.getShell().isRoot }.getOrDefault(false)
        val hasShizuku =
            allowShizuku &&
                runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val hasAyn = runCatching { AynHardwareController.readState(allowRoot).isSupported }.getOrDefault(false)
        val (rates, activeRate) = readDisplayRefreshRates(context)
        return DeviceCapabilities(
            hasRoot = hasRoot,
            hasShizuku = hasShizuku,
            hasAynHardware = hasAyn,
            hasScreenLockAccessibility = false,
            supportedRefreshRatesHz = rates,
            activeRefreshRateHz = activeRate,
        )
    }

    fun executePowerAction(
        action: PowerAction,
        caps: DeviceCapabilities,
    ): Result<String> {
        if (action !in resolveAvailablePowerActions(caps)) {
            return Result.failure(IllegalStateException("${action.label} requires elevated device permissions."))
        }
        return runCatching {
            val cmd =
                when (action) {
                    PowerAction.SLEEP_LOCK -> "input keyevent 26"
                    PowerAction.REBOOT -> "svc power reboot"
                    PowerAction.POWER_OFF -> "svc power shutdown"
                }
            val result = Shell.cmd(cmd).exec()
            if (!result.isSuccess) {
                error("Command failed with exit code ${result.code}")
            }
            "${action.label} triggered"
        }
    }

    fun openAudioOutputSwitcher(context: Context) {
        val mediaOutputIntent =
            Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG")
                .putExtra("package_name", context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val soundSettingsFallback =
            Intent(Settings.ACTION_SOUND_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(mediaOutputIntent) }
            .onFailure { runCatching { context.startActivity(soundSettingsFallback) } }
    }

    fun setPreferredRefreshRate(
        context: Context,
        targetHz: Int,
    ): Boolean {
        val activity = findActivity(context) ?: return false
        val display =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching { activity.display }.getOrNull()
            } else {
                @Suppress("DEPRECATION")
                activity.windowManager.defaultDisplay
            } ?: return false
        val match =
            display.supportedModes
                .filter { it.physicalWidth == display.mode.physicalWidth && it.physicalHeight == display.mode.physicalHeight }
                .minByOrNull { kotlin.math.abs(it.refreshRate.roundToInt() - targetHz) }
                ?: return false
        return runCatching {
            activity.window.attributes =
                activity.window.attributes.apply {
                    preferredDisplayModeId = match.modeId
                }
            true
        }.getOrDefault(false)
    }

    private fun readDisplayRefreshRates(context: Context): Pair<List<Int>, Int> {
        val display =
            runCatching {
                context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
            }.getOrNull() ?: return listOf(60) to 60
        val currentMode = runCatching { display.mode }.getOrNull()
        val activeHz = currentMode?.refreshRate?.roundToInt()?.coerceAtLeast(30) ?: 60
        val rates =
            runCatching {
                display.supportedModes
                    .filter { mode ->
                        currentMode == null ||
                            (
                                mode.physicalWidth == currentMode.physicalWidth &&
                                    mode.physicalHeight == currentMode.physicalHeight
                            )
                    }.map { it.refreshRate.roundToInt() }
                    .filter { it >= 30 }
                    .distinct()
                    .sorted()
            }.getOrDefault(listOf(activeHz))
        return (rates.ifEmpty { listOf(activeHz) }) to activeHz
    }

    private fun findActivity(context: Context): Activity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }
}
