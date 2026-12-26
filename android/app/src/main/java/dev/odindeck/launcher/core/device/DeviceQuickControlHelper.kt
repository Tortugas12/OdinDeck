package dev.odindeck.launcher.core.device

import android.app.Activity
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import kotlin.math.roundToInt

enum class SystemRotationMode(
    val shortLabel: String,
) {
    AUTO("Auto"),
    LANDSCAPE("Land"),
    PORTRAIT("Port"),
}

internal fun isNaturalLandscape(
    displayRotation: Int,
    configOrientation: Int,
): Boolean {
    val isDefaultAxis = displayRotation == Surface.ROTATION_0 || displayRotation == Surface.ROTATION_180
    val isRotatedAxis = displayRotation == Surface.ROTATION_90 || displayRotation == Surface.ROTATION_270
    return (isDefaultAxis && configOrientation == Configuration.ORIENTATION_LANDSCAPE) ||
        (isRotatedAxis && configOrientation == Configuration.ORIENTATION_PORTRAIT)
}

internal fun resolveNaturalLandscapeForDefaultDisplay(
    defaultRotation: Int,
    defaultConfigOrientation: Int,
    physicalWidth: Int = 0,
    physicalHeight: Int = 0,
): Boolean =
    when (defaultConfigOrientation) {
        Configuration.ORIENTATION_LANDSCAPE,
        Configuration.ORIENTATION_PORTRAIT,
        -> isNaturalLandscape(defaultRotation, defaultConfigOrientation)
        else -> physicalWidth > physicalHeight
    }

internal fun resolveRotationModeFromSystem(
    accelerometerRotation: Int,
    userRotation: Int,
    naturalLandscape: Boolean,
): SystemRotationMode {
    if (accelerometerRotation == 1) return SystemRotationMode.AUTO
    val isDefaultAxis = userRotation == Surface.ROTATION_0 || userRotation == Surface.ROTATION_180
    val isLandscape = if (naturalLandscape) isDefaultAxis else !isDefaultAxis
    return if (isLandscape) SystemRotationMode.LANDSCAPE else SystemRotationMode.PORTRAIT
}

internal fun nextSystemRotationMode(current: SystemRotationMode): SystemRotationMode =
    when (current) {
        SystemRotationMode.AUTO -> SystemRotationMode.LANDSCAPE
        SystemRotationMode.LANDSCAPE -> SystemRotationMode.PORTRAIT
        SystemRotationMode.PORTRAIT -> SystemRotationMode.AUTO
    }

internal fun targetUserRotation(
    mode: SystemRotationMode,
    naturalLandscape: Boolean,
): Int =
    when (mode) {
        SystemRotationMode.LANDSCAPE -> if (naturalLandscape) Surface.ROTATION_0 else Surface.ROTATION_90
        SystemRotationMode.PORTRAIT -> if (naturalLandscape) Surface.ROTATION_90 else Surface.ROTATION_0
        SystemRotationMode.AUTO -> Surface.ROTATION_0
    }

data class DeviceQuickControlState(
    val brightness: Float = 0.5f,
    val canWriteSystemSettings: Boolean = false,
    val volume: Float = 0.5f,
    val wifiConnected: Boolean = false,
    val bluetoothEnabled: Boolean = false,
    val dndEnabled: Boolean = false,
    val dndPolicyGranted: Boolean = false,
    val rotationMode: SystemRotationMode = SystemRotationMode.AUTO,
    val tailscaleInstalled: Boolean = false,
    val vpnActive: Boolean = false,
    val castActive: Boolean = false,
)

object DeviceQuickControlHelper {
    private const val MIN_BRIGHTNESS = 0.05f
    private const val MAX_SYSTEM_BRIGHTNESS = 255f

    fun readState(context: Context): DeviceQuickControlState {
        val canWrite = runCatching { Settings.System.canWrite(context) }.getOrDefault(false)
        return DeviceQuickControlState(
            brightness = readBrightness(context),
            canWriteSystemSettings = canWrite,
            volume = readMediaVolume(context),
            wifiConnected = isWifiConnected(context),
            bluetoothEnabled = isBluetoothEnabled(context),
            dndEnabled = isDndEnabled(context),
            dndPolicyGranted = isDndPolicyGranted(context),
            rotationMode = readRotationMode(context),
            tailscaleInstalled = isTailscaleAppInstalled(context),
            vpnActive = isAnyVpnActive(context),
            castActive = isCastRouteActive(context),
        )
    }

    @Suppress("DEPRECATION")
    private fun isCastRouteActive(context: Context): Boolean =
        runCatching {
            val router = context.getSystemService(Context.MEDIA_ROUTER_SERVICE) as? android.media.MediaRouter
            val route = router?.getSelectedRoute(android.media.MediaRouter.ROUTE_TYPE_LIVE_VIDEO)
            val presentation = route?.presentationDisplay
            presentation != null && presentation.displayId != android.view.Display.DEFAULT_DISPLAY
        }.getOrDefault(false)

    fun setBrightness(
        context: Context,
        fraction: Float,
    ): DeviceQuickControlState {
        val clamped = fraction.coerceIn(MIN_BRIGHTNESS, 1f)
        val canWrite = runCatching { Settings.System.canWrite(context) }.getOrDefault(false)
        val activity = findActivity(context)
        if (canWrite) {
            runCatching {
                val value = (clamped * MAX_SYSTEM_BRIGHTNESS).roundToInt().coerceIn(1, 255)
                Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, value)
                activity?.window?.let { win ->
                    win.attributes =
                        win.attributes.apply {
                            screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                        }
                }
            }
        } else {
            runCatching {
                activity?.window?.let { win ->
                    win.attributes = win.attributes.apply { screenBrightness = clamped }
                }
            }
        }
        return readState(context).copy(brightness = clamped)
    }

    fun openWriteSettingsGrant(context: Context) {
        val intent =
            Intent(
                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun setMediaVolume(
        context: Context,
        fraction: Float,
    ): DeviceQuickControlState {
        val clamped = fraction.coerceIn(0f, 1f)
        runCatching {
            val audio = context.getSystemService(AudioManager::class.java) ?: return@runCatching
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val target = (clamped * max).roundToInt().coerceIn(0, max)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        }
        return readState(context)
    }

    fun openWifiPanel(context: Context) {
        val panelIntent =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
            } else {
                Intent(Settings.ACTION_WIFI_SETTINGS)
            }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val fallback = Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(panelIntent) }
            .onFailure { runCatching { context.startActivity(fallback) } }
    }

    fun openBluetoothSettings(context: Context) {
        val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun toggleDnd(context: Context): DeviceQuickControlState {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm != null && nm.isNotificationPolicyAccessGranted) {
            runCatching {
                val nextFilter =
                    if (nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL) {
                        NotificationManager.INTERRUPTION_FILTER_PRIORITY
                    } else {
                        NotificationManager.INTERRUPTION_FILTER_ALL
                    }
                nm.setInterruptionFilter(nextFilter)
            }
        } else {
            val intent =
                Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
        }
        return readState(context)
    }

    fun cycleSystemRotation(context: Context): Pair<DeviceQuickControlState, String?> {
        val canWrite = runCatching { Settings.System.canWrite(context) }.getOrDefault(false)
        if (!canWrite) {
            val writeGrantIntent =
                Intent(
                    Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    Uri.parse("package:${context.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(writeGrantIntent) }
                .onFailure { openDisplaySettings(context) }
            return readState(context) to
                "Grant Modify System Settings to toggle rotation, or adjust in Android Display Settings."
        }
        val next = nextSystemRotationMode(readRotationMode(context))
        runCatching {
            val resolver = context.contentResolver
            if (next == SystemRotationMode.AUTO) {
                Settings.System.putInt(resolver, Settings.System.ACCELEROMETER_ROTATION, 1)
            } else {
                Settings.System.putInt(resolver, Settings.System.ACCELEROMETER_ROTATION, 0)
                val target = targetUserRotation(next, isDeviceNaturalLandscape(context))
                Settings.System.putInt(resolver, Settings.System.USER_ROTATION, target)
            }
        }
        return readState(context).copy(rotationMode = next) to null
    }

    fun openDisplaySettings(context: Context) {
        val intent = Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    private fun readRotationMode(context: Context): SystemRotationMode =
        runCatching {
            val resolver = context.contentResolver
            val accel = Settings.System.getInt(resolver, Settings.System.ACCELEROMETER_ROTATION, 1)
            val userRot = Settings.System.getInt(resolver, Settings.System.USER_ROTATION, Surface.ROTATION_0)
            resolveRotationModeFromSystem(accel, userRot, isDeviceNaturalLandscape(context))
        }.getOrDefault(SystemRotationMode.AUTO)

    private fun isDeviceNaturalLandscape(context: Context): Boolean {
        val defaultDisplay =
            runCatching {
                context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
            }.getOrNull()
        if (defaultDisplay != null) {
            val defaultRotation = runCatching { defaultDisplay.rotation }.getOrDefault(Surface.ROTATION_0)
            val defaultOrientation =
                runCatching {
                    (context.applicationContext ?: context)
                        .createDisplayContext(defaultDisplay)
                        .resources.configuration.orientation
                }.getOrDefault(Configuration.ORIENTATION_UNDEFINED)
            val mode = runCatching { defaultDisplay.mode }.getOrNull()
            return resolveNaturalLandscapeForDefaultDisplay(
                defaultRotation = defaultRotation,
                defaultConfigOrientation = defaultOrientation,
                physicalWidth = mode?.physicalWidth ?: 0,
                physicalHeight = mode?.physicalHeight ?: 0,
            )
        }

        val activityDisplayRotation =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching { findActivity(context)?.display?.rotation ?: context.display.rotation }.getOrNull()
            } else {
                null
            }

        @Suppress("DEPRECATION")
        val displayRotation =
            activityDisplayRotation
                ?: context.getSystemService(WindowManager::class.java)?.defaultDisplay?.rotation
                ?: Surface.ROTATION_0
        return isNaturalLandscape(displayRotation, context.resources.configuration.orientation)
    }

    private fun readBrightness(context: Context): Float {
        val winBrightness = findActivity(context)?.window?.attributes?.screenBrightness ?: -1f
        if (winBrightness in 0f..1f) return winBrightness.coerceIn(MIN_BRIGHTNESS, 1f)
        val sysVal =
            runCatching {
                Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
            }.getOrDefault(128)
        return (sysVal / MAX_SYSTEM_BRIGHTNESS).coerceIn(MIN_BRIGHTNESS, 1f)
    }

    private fun readMediaVolume(context: Context): Float =
        runCatching {
            val audio = context.getSystemService(AudioManager::class.java) ?: return 0.5f
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val current = audio.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
            current.toFloat() / max.toFloat()
        }.getOrDefault(0.5f)

    private fun isWifiConnected(context: Context): Boolean =
        runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
            val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        }.getOrDefault(false)

    private fun isBluetoothEnabled(context: Context): Boolean =
        runCatching {
            val bm = context.getSystemService(BluetoothManager::class.java)
            bm?.adapter?.isEnabled == true
        }.getOrDefault(false)

    private fun isDndPolicyGranted(context: Context): Boolean =
        runCatching {
            context.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted == true
        }.getOrDefault(false)

    private fun isDndEnabled(context: Context): Boolean =
        runCatching {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return false
            nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
        }.getOrDefault(false)

    private fun findActivity(context: Context): Activity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }
}
