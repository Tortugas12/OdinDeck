package dev.odindeck.launcher.core.device

import android.app.Activity
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import kotlin.math.roundToInt

data class DeviceQuickControlState(
    val brightness: Float = 0.5f,
    val canWriteSystemSettings: Boolean = false,
    val volume: Float = 0.5f,
    val wifiConnected: Boolean = false,
    val bluetoothEnabled: Boolean = false,
    val dndEnabled: Boolean = false,
    val dndPolicyGranted: Boolean = false,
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
        )
    }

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
