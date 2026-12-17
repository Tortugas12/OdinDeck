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
import kotlin.math.roundToInt

/** Returns true only when 50 ms IMU polling is needed for Anchor glance-down or live telemetry. */
internal fun shouldPollImu(
    threeDofMode: Xr3DofMode,
    glanceDownEnabled: Boolean,
    imuTelemetryEnabled: Boolean,
): Boolean = (threeDofMode == Xr3DofMode.ANCHOR && glanceDownEnabled) || imuTelemetryEnabled

/**
 * Hardware adapter backed by VITURE XR Glasses SDK v2.4.x via [VitureNativeBridge] when present,
 * delegating authoritative state tracking and zero-SDK fallback to [UsbStateFallbackAdapter].
 */
class NativeVitureSdkAdapter(
    private val context: Context,
    private val fallback: UsbStateFallbackAdapter = UsbStateFallbackAdapter(context),
    private val isGlanceDownEnabled: () -> Boolean = { true },
    private val isImuTelemetryEnabled: () -> Boolean = { false },
) : VitureHardwareAdapter by fallback {
    private val lock = Any()
    private val executor = Executors.newSingleThreadScheduledExecutor()
    private var usbConnection: UsbDeviceConnection? = null

    @Volatile
    private var nativeSessionOpen = false

    @Volatile
    private var backingStatus = "VITURE_SDK"

    @Volatile
    private var clientOnStateChanged: (() -> Unit)? = null

    private var imuPollTask: ScheduledFuture<*>? = null
    private var hardwareEventPollTask: ScheduledFuture<*>? = null
    private var pendingPermissionTask: ScheduledFuture<*>? = null
    private var firstMissingPermElapsedMs: Long = 0L
    private var permissionReceiverRegistered = false

    private val permissionReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                ctx: Context?,
                intent: Intent?,
            ) {
                when (intent?.action) {
                    ACTION_USB_PERMISSION -> {
                        synchronized(lock) {
                            pendingPermissionTask?.cancel(false)
                            pendingPermissionTask = null
                            firstMissingPermElapsedMs = 0L
                        }
                        val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                        if (granted) {
                            executor.execute { ensureNativeSession() }
                        }
                    }
                    UsbAttachTrampolineActivity.ACTION_USB_ATTACHED_PING -> {
                        synchronized(lock) {
                            pendingPermissionTask?.cancel(false)
                            pendingPermissionTask = null
                            firstMissingPermElapsedMs = 0L
                        }
                        executor.execute { ensureNativeSession() }
                    }
                }
            }
        }

    override var onStateChanged: (() -> Unit)?
        get() = clientOnStateChanged
        set(value) {
            clientOnStateChanged = value
            fallback.onStateChanged = {
                if (fallback.currentState().isConnected) {
                    executor.execute { ensureNativeSession() }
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
            executor.execute { ensureNativeSession() }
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
            sdkBackingMode = if (VitureNativeBridge.isAvailable) backingStatus else "ADAPTER_FALLBACK",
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
        refreshImuPolling()
    }

    override fun refreshImuPolling() {
        runCatching { executor.execute { synchronized(lock) { syncImuPollingLocked() } } }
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
        syncFilmVoltageAsync()
    }

    override fun setElectrochromicTransparent(transparent: Boolean) {
        fallback.setElectrochromicTransparent(transparent)
        syncFilmVoltageAsync()
    }

    override fun setManualTransparent(transparent: Boolean) {
        fallback.setManualTransparent(transparent)
        syncFilmVoltageAsync()
    }

    override fun recenterDof() {
        fallback.recenterDof()
        runNative { VitureNativeBridge.nativeRecenterDof() }
    }

    private fun syncFilmVoltageAsync() {
        val state = fallback.currentState()
        val voltage =
            if (state.isAutoTransparent || state.isManualTransparent) {
                0.0f
            } else {
                VitureBeastProtocolMapper.dimmingToFilmVoltage(state.dimmingLevel)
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

    private fun ensureNativeSession(allowFallbackPermission: Boolean = false) {
        if (!VitureNativeBridge.isAvailable) return
        synchronized(lock) {
            if (!nativeSessionOpen) {
                openNativeSessionLocked(allowFallbackPermission)
            }
        }
    }

    private fun openNativeSessionLocked(allowFallbackPermission: Boolean = false) {
        val manager = context.getSystemService(UsbManager::class.java) ?: return
        val device =
            runCatching {
                manager.deviceList.values.firstOrNull {
                    it.vendorId == VITURE_VENDOR_ID && it.productId in VITURE_PRODUCT_IDS
                }
            }.getOrNull() ?: return
        if (!manager.hasPermission(device)) {
            backingStatus = "VITURE_SDK_NO_USB_PERM"
            val nowMs = SystemClock.elapsedRealtime()
            if (firstMissingPermElapsedMs == 0L) {
                firstMissingPermElapsedMs = nowMs
            }
            if (
                allowFallbackPermission ||
                !VitureLifecyclePolicy.shouldDeferUsbPermissionRequest(nowMs, firstMissingPermElapsedMs)
            ) {
                pendingPermissionTask?.cancel(false)
                pendingPermissionTask = null
                requestUsbPermission(manager, device)
            } else if (pendingPermissionTask == null || pendingPermissionTask?.isDone == true) {
                pendingPermissionTask =
                    executor.schedule(
                        { ensureNativeSession(allowFallbackPermission = true) },
                        VitureLifecyclePolicy.USB_PERMISSION_ATTACH_DEBOUNCE_MS,
                        TimeUnit.MILLISECONDS,
                    )
            }
            clientOnStateChanged?.invoke()
            return
        }
        pendingPermissionTask?.cancel(false)
        pendingPermissionTask = null
        firstMissingPermElapsedMs = 0L
        val conn = manager.openDevice(device)
        if (conn == null) {
            backingStatus = "VITURE_SDK_OPEN_FAILED"
            clientOnStateChanged?.invoke()
            return
        }
        val opened = runCatching { VitureNativeBridge.nativeOpen(device.productId, conn.fileDescriptor) }.getOrDefault(false)
        if (opened) {
            usbConnection = conn
            backingStatus = "VITURE_SDK"
            nativeSessionOpen = true
            val v = runCatching { VitureNativeBridge.nativeGetFilmVoltage() }.getOrDefault(-1f)
            if (v in 0f..1f) {
                fallback.syncSavedDimmingFromHardware((v * DIMMING_MAX_FLOAT).roundToInt())
            }
            val hwDof = runCatching { VitureNativeBridge.nativeGetDof() }.getOrDefault(-1)
            VitureBeastProtocolMapper.decodeNativeDof(hwDof)?.let { mode ->
                fallback.set3DofMode(mode)
                fallback.onHardwareDofChanged?.invoke(mode)
            }
            val rawWear = runCatching { VitureNativeWearBridge.nativeGetWearStatus() }.getOrDefault(-1)
            fallback.syncWearStatusFromHardware(rawWear)
            hardwareEventPollTask?.cancel(false)
            hardwareEventPollTask =
                executor.scheduleWithFixedDelay(
                    {
                        if (shouldPollHardwareEvents(nativeSessionOpen)) {
                            drainHardwareStateEvents()
                        }
                    },
                    HARDWARE_EVENT_POLL_MS,
                    HARDWARE_EVENT_POLL_MS,
                    TimeUnit.MILLISECONDS,
                )
            syncImuPollingLocked()
            clientOnStateChanged?.invoke()
        } else {
            backingStatus = "VITURE_SDK_OPEN_FAILED"
            conn.close()
            clientOnStateChanged?.invoke()
        }
    }

    private fun closeNativeSession() {
        synchronized(lock) {
            pendingPermissionTask?.cancel(false)
            pendingPermissionTask = null
            firstMissingPermElapsedMs = 0L
            imuPollTask?.cancel(false)
            imuPollTask = null
            hardwareEventPollTask?.cancel(false)
            hardwareEventPollTask = null
            if (nativeSessionOpen && VitureNativeBridge.isAvailable) {
                runCatching { VitureNativeBridge.nativeClose() }
            }
            nativeSessionOpen = false
            runCatching { usbConnection?.close() }
            usbConnection = null
            fallback.syncWearStatusFromHardware(-1)
        }
    }

    private fun syncImuPollingLocked() {
        val active =
            nativeSessionOpen &&
                shouldPollImu(
                    threeDofMode = fallback.currentState().threeDofMode,
                    glanceDownEnabled = isGlanceDownEnabled(),
                    imuTelemetryEnabled = isImuTelemetryEnabled(),
                )
        if (!active) {
            imuPollTask?.cancel(false)
            imuPollTask = null
            return
        }
        if (imuPollTask != null && imuPollTask?.isCancelled == false) return
        imuPollTask =
            executor.scheduleWithFixedDelay(
                {
                    if (!nativeSessionOpen) return@scheduleWithFixedDelay
                    if (VitureNativeBridge.nativeHasPitchSample()) {
                        val axes = runCatching { VitureNativeBridge.nativeGetLatestImuAxes() }.getOrNull()
                        if (axes != null && axes.size >= AXIS_ARRAY_SIZE) {
                            fallback.emitPitch(
                                pitchDegrees = axes[0],
                                timestampMs = SystemClock.elapsedRealtime(),
                                accelX = axes[1],
                                accelY = axes[2],
                                accelZ = axes[AXIS_Z_INDEX],
                            )
                        } else {
                            fallback.emitPitch(VitureNativeBridge.nativeGetLatestPitchDegrees(), SystemClock.elapsedRealtime())
                        }
                    }
                },
                IMU_POLL_MS,
                IMU_POLL_MS,
                TimeUnit.MILLISECONDS,
            )
    }

    private fun drainHardwareStateEvents() {
        val hwDof = runCatching { VitureNativeBridge.nativeConsumeHardwareDof() }.getOrDefault(-1)
        VitureBeastProtocolMapper.decodeNativeDof(hwDof)?.let { mode ->
            fallback.set3DofMode(mode)
            synchronized(lock) { syncImuPollingLocked() }
            fallback.onHardwareDofChanged?.invoke(mode)
            clientOnStateChanged?.invoke()
        }
        val hwFilm = runCatching { VitureNativeBridge.nativeConsumeHardwareFilm() }.getOrDefault(-1)
        if (hwFilm in 0..DIMMING_MAX) {
            fallback.syncSavedDimmingFromHardware(hwFilm)
            clientOnStateChanged?.invoke()
        }
        val rawWear = runCatching { VitureNativeWearBridge.nativeGetWearStatus() }.getOrDefault(-1)
        if (fallback.syncWearStatusFromHardware(rawWear)) {
            clientOnStateChanged?.invoke()
        }
    }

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
        val filter =
            IntentFilter().apply {
                addAction(ACTION_USB_PERMISSION)
                addAction(UsbAttachTrampolineActivity.ACTION_USB_ATTACHED_PING)
            }
        ContextCompat.registerReceiver(
            context,
            permissionReceiver,
            filter,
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
        const val HARDWARE_EVENT_POLL_MS = 250L
        const val DIMMING_MAX = 8
        const val DIMMING_MAX_FLOAT = 8f
        const val AXIS_ARRAY_SIZE = 4
        const val AXIS_Z_INDEX = 3
    }
}
