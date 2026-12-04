package dev.odindeck.plugin.viturebeast

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import dev.odindeck.plugin.Xr3DofMode
import dev.odindeck.plugin.XrDeviceStateDto
import dev.odindeck.plugin.XrDisplayAspectMode
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Hardware adapter backed by VITURE XR Glasses SDK v2.4.x via [VitureNativeBridge] when present,
 * delegating authoritative state tracking and zero-SDK fallback to [UsbStateFallbackAdapter].
 */
class NativeVitureSdkAdapter(
    private val context: Context,
    private val fallback: UsbStateFallbackAdapter = UsbStateFallbackAdapter(context),
) : VitureHardwareAdapter by fallback {
    private val lock = Any()
    private val executor = Executors.newSingleThreadScheduledExecutor()
    private var usbConnection: UsbDeviceConnection? = null
    private var nativeSessionOpen = false
    private var imuPollTask: ScheduledFuture<*>? = null
    private var permissionReceiverRegistered = false

    private val permissionReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                ctx: Context?,
                intent: Intent?,
            ) {
                if (intent?.action != ACTION_USB_PERMISSION) return
                val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                if (granted) {
                    executor.execute(::ensureNativeSession)
                }
            }
        }

    override var onStateChanged: (() -> Unit)?
        get() = fallback.onStateChanged
        set(value) {
            fallback.onStateChanged = {
                if (fallback.currentState().isConnected) {
                    executor.execute(::ensureNativeSession)
                } else {
                    executor.execute(::closeNativeSession)
                }
                value?.invoke()
            }
        }

    override fun connect() {
        registerPermissionReceiver()
        fallback.connect()
        if (VitureNativeBridge.isAvailable) {
            executor.execute(::ensureNativeSession)
        }
    }

    override fun disconnect() {
        unregisterPermissionReceiver()
        fallback.disconnect()
        closeNativeSession()
        executor.shutdownNow()
    }

    override fun currentState(): XrDeviceStateDto =
        fallback.currentState().copy(
            sdkBackingMode = if (VitureNativeBridge.isAvailable) "VITURE_SDK" else "ADAPTER_FALLBACK",
        )

    override fun set3dSbs(enabled: Boolean) {
        fallback.set3dSbs(enabled)
        if (enabled && fallback.currentState().aspectMode == XrDisplayAspectMode.ULTRAWIDE_32_9) {
            fallback.setAspectMode(XrDisplayAspectMode.STANDARD)
        }
        syncDisplayStateAsync()
    }

    override fun set3DofMode(mode: Xr3DofMode) {
        fallback.set3DofMode(mode)
        syncDisplayStateAsync()
    }

    override fun setAspectMode(mode: XrDisplayAspectMode) {
        fallback.setAspectMode(mode)
        if (mode == XrDisplayAspectMode.ULTRAWIDE_32_9 && fallback.currentState().is3dSbsActive) {
            fallback.set3dSbs(false)
        }
        syncDisplayStateAsync()
    }

    override fun setDisplaySize(percent: Int) {
        fallback.setDisplaySize(percent)
        val preset = VitureBeastProtocolMapper.percentToDisplaySizePreset(percent)
        runNative { VitureNativeBridge.nativeSetDisplaySize(preset) }
    }

    override fun setDisplayDistance(level: Int) {
        fallback.setDisplayDistance(level)
        val distance = VitureBeastProtocolMapper.clampDisplayDistance(level)
        runNative { VitureNativeBridge.nativeSetDisplayDistance(distance) }
    }

    override fun setDimmingLevel(level: Int) {
        fallback.setDimmingLevel(level)
        val effective = fallback.currentState().dimmingLevel
        val voltage = VitureBeastProtocolMapper.dimmingToFilmVoltage(effective)
        runNative { VitureNativeBridge.nativeSetFilmVoltage(voltage) }
    }

    override fun setElectrochromicTransparent(transparent: Boolean) {
        fallback.setElectrochromicTransparent(transparent)
        val voltage =
            if (transparent) {
                0.0f
            } else {
                VitureBeastProtocolMapper.dimmingToFilmVoltage(fallback.currentState().dimmingLevel)
            }
        runNative { VitureNativeBridge.nativeSetFilmVoltage(voltage) }
    }

    private fun syncDisplayStateAsync() {
        val state = fallback.currentState()
        runNative {
            val useNative = VitureBeastProtocolMapper.isNativeOperatingMode(state.threeDofMode, state.aspectMode)
            if (useNative) {
                VitureNativeBridge.nativeSetOperatingMode(VitureBeastProtocolMapper.MODE_NATIVE)
                VitureNativeBridge.nativeSetDisplayMode(
                    VitureBeastProtocolMapper.resolveNativeDisplayMode(
                        is3dSbs = state.is3dSbsActive,
                        aspectMode = state.aspectMode,
                        threeDofMode = state.threeDofMode,
                    ),
                )
                VitureNativeBridge.nativeSetDof(VitureBeastProtocolMapper.resolveNativeDof(state.threeDofMode))
                VitureNativeBridge.nativeSetSideMode(if (state.threeDofMode == Xr3DofMode.SIDE) 1 else 0)
            } else {
                VitureNativeBridge.nativeSetOperatingMode(VitureBeastProtocolMapper.MODE_BYPASS)
                VitureNativeBridge.nativeSetBypassDisplayMode(
                    VitureBeastProtocolMapper.resolveBypassDisplayMode(state.is3dSbsActive),
                )
            }
        }
    }

    private fun runNative(action: () -> Unit) {
        if (!VitureNativeBridge.isAvailable) return
        runCatching {
            executor.execute {
                ensureNativeSession()
                if (nativeSessionOpen) {
                    runCatching(action)
                }
            }
        }
    }

    private fun ensureNativeSession() {
        if (!VitureNativeBridge.isAvailable) return
        synchronized(lock) {
            if (!nativeSessionOpen) {
                openNativeSessionLocked()
            }
        }
    }

    private fun openNativeSessionLocked() {
        val manager = context.getSystemService(UsbManager::class.java) ?: return
        val device = findBeastUsbDevice(manager) ?: return
        if (!manager.hasPermission(device)) {
            requestUsbPermission(manager, device)
            return
        }
        val conn = manager.openDevice(device) ?: return
        val opened = runCatching { VitureNativeBridge.nativeOpen(device.productId, conn.fileDescriptor) }.getOrDefault(false)
        if (opened) {
            usbConnection = conn
            nativeSessionOpen = true
            startImuPollingLocked()
            executor.execute(::syncDisplayStateAsync)
        } else {
            conn.close()
        }
    }

    private fun closeNativeSession() {
        synchronized(lock) {
            imuPollTask?.cancel(false)
            imuPollTask = null
            if (nativeSessionOpen && VitureNativeBridge.isAvailable) {
                runCatching { VitureNativeBridge.nativeClose() }
            }
            nativeSessionOpen = false
            runCatching { usbConnection?.close() }
            usbConnection = null
        }
    }

    private fun startImuPollingLocked() {
        imuPollTask?.cancel(false)
        imuPollTask =
            executor.scheduleWithFixedDelay(
                {
                    if (nativeSessionOpen && VitureNativeBridge.nativeHasPitchSample()) {
                        val pitch = VitureNativeBridge.nativeGetLatestPitchDegrees()
                        fallback.emitPitch(pitch, SystemClock.elapsedRealtime())
                    }
                },
                IMU_POLL_MS,
                IMU_POLL_MS,
                TimeUnit.MILLISECONDS,
            )
    }

    private fun findBeastUsbDevice(manager: UsbManager): UsbDevice? =
        runCatching {
            manager.deviceList.values.firstOrNull {
                it.vendorId == VITURE_VENDOR_ID && it.productId in VITURE_PRODUCT_IDS
            }
        }.getOrNull()

    private fun requestUsbPermission(
        manager: UsbManager,
        device: UsbDevice,
    ) {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val intent = Intent(ACTION_USB_PERMISSION).apply { setPackage(context.packageName) }
        val pending = PendingIntent.getBroadcast(context, 0, intent, flags)
        runCatching { manager.requestPermission(device, pending) }
    }

    private fun registerPermissionReceiver() {
        if (permissionReceiverRegistered) return
        ContextCompat.registerReceiver(
            context,
            permissionReceiver,
            IntentFilter(ACTION_USB_PERMISSION),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        permissionReceiverRegistered = true
    }

    private fun unregisterPermissionReceiver() {
        if (!permissionReceiverRegistered) return
        runCatching { context.unregisterReceiver(permissionReceiver) }
        permissionReceiverRegistered = false
    }

    private companion object {
        const val ACTION_USB_PERMISSION = "dev.odindeck.plugin.viturebeast.USB_PERMISSION"
        const val IMU_POLL_MS = 50L
    }
}
