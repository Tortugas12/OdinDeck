package dev.odindeck.plugin.viturebeast

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import androidx.core.content.ContextCompat
import dev.odindeck.plugin.Xr3DofMode
import dev.odindeck.plugin.XrDeviceStateDto
import dev.odindeck.plugin.XrDisplayAspectMode
import dev.odindeck.plugin.XrLiveImuSample
import java.util.concurrent.atomic.AtomicReference

/** Hardware boundary for VITURE Beast glasses. Implementations must never throw into the service. */
interface VitureHardwareAdapter {
    fun connect()

    fun disconnect()

    fun set3dSbs(enabled: Boolean)

    fun set3DofMode(mode: Xr3DofMode)

    fun setAspectMode(mode: XrDisplayAspectMode)

    fun setDisplaySize(percent: Int)

    fun setDisplayDistance(level: Int)

    fun setDimmingLevel(level: Int)

    fun setElectrochromicTransparent(transparent: Boolean)

    fun setManualTransparent(transparent: Boolean)

    fun setAnchorBaselinePitch(pitchDegrees: Float)

    fun recenterDof()

    fun setImuListener(listener: ((XrLiveImuSample) -> Unit)?)

    /** Re-evaluates IMU polling task scheduling when glance-down or telemetry gates change. */
    fun refreshImuPolling() = Unit

    fun currentState(): XrDeviceStateDto

    /** Invoked whenever connection or device state changes outside of an explicit command. */
    var onStateChanged: (() -> Unit)?

    /** Invoked whenever the glasses hardware buttons change 3DoF mode. */
    var onHardwareDofChanged: ((Xr3DofMode) -> Unit)?
}

internal const val VITURE_VENDOR_ID = 0x35CA
internal val VITURE_PRODUCT_IDS = setOf(0x1201, 0x1211, 0x1221)

internal fun decodeHardwareWearStatus(rawStatus: Int): Pair<Boolean, Boolean> =
    when (rawStatus) {
        0 -> true to false
        1 -> true to true
        else -> false to true
    }

/** Hardware events (DoF button, dimming button, wear sensor) drain whenever the native session is open. */
internal fun shouldPollHardwareEvents(nativeSessionOpen: Boolean): Boolean = nativeSessionOpen

/** Tracks connection via [UsbManager] and keeps a coherent XR state without any proprietary SDK. */
class UsbStateFallbackAdapter(
    private val context: Context,
) : VitureHardwareAdapter {
    @Volatile
    override var onStateChanged: (() -> Unit)? = null

    @Volatile
    override var onHardwareDofChanged: ((Xr3DofMode) -> Unit)? = null
    private val stateRef = AtomicReference(XrDeviceStateDto(isConnected = false, sdkBackingMode = "ADAPTER_FALLBACK"))

    @Volatile
    private var savedDimming = stateRef.get().dimmingLevel

    @Volatile
    private var imuListener: ((XrLiveImuSample) -> Unit)? = null

    @Volatile
    private var registered = false

    private fun updateState(transform: (XrDeviceStateDto) -> XrDeviceStateDto) {
        stateRef.updateAndGet(transform)
    }

    private val receiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                ctx: Context?,
                intent: Intent?,
            ) {
                refreshConnection()
                onStateChanged?.invoke()
            }
        }

    override fun connect() {
        if (!registered) {
            val filter =
                IntentFilter().apply {
                    addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
                    addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
                }
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            registered = true
        }
        refreshConnection()
    }

    override fun disconnect() {
        if (registered) {
            runCatching { context.unregisterReceiver(receiver) }
            registered = false
        }
    }

    private fun refreshConnection() {
        val manager = context.getSystemService(UsbManager::class.java)
        val device =
            runCatching {
                manager?.deviceList?.values?.firstOrNull {
                    it.vendorId == VITURE_VENDOR_ID && it.productId in VITURE_PRODUCT_IDS
                }
            }.getOrNull()
        updateState { current ->
            if (device != null) {
                current.copy(
                    isConnected = true,
                    deviceName = "VITURE Beast",
                )
            } else {
                current.copy(
                    isConnected = false,
                    deviceName = "",
                    isAutoTransparent = false,
                    isManualTransparent = false,
                    imuSampleReceived = false,
                    lastPitchDegrees = 0f,
                    anchorBaselinePitchDeg = 0f,
                    dimmingLevel = savedDimming,
                    isWorn = true,
                    wearStatusSupported = false,
                )
            }
        }
    }

    override fun set3dSbs(enabled: Boolean) {
        updateState { it.copy(is3dSbsActive = enabled) }
    }

    override fun set3DofMode(mode: Xr3DofMode) {
        updateState { it.copy(threeDofMode = mode) }
    }

    override fun setAspectMode(mode: XrDisplayAspectMode) {
        updateState { it.copy(aspectMode = mode) }
    }

    override fun setDisplaySize(percent: Int) {
        updateState { it.copy(displaySizePercent = percent.coerceIn(DISPLAY_SIZE_MIN, DISPLAY_SIZE_MAX)) }
    }

    override fun setDisplayDistance(level: Int) {
        updateState { it.copy(displayDistanceLevel = level.coerceIn(1, DISTANCE_MAX)) }
    }

    override fun setDimmingLevel(level: Int) {
        savedDimming = level.coerceIn(0, DIMMING_MAX)
        updateState { it.copy(dimmingLevel = savedDimming, isManualTransparent = false) }
    }

    override fun setElectrochromicTransparent(transparent: Boolean) {
        updateState { it.copy(isAutoTransparent = transparent, dimmingLevel = savedDimming) }
    }

    override fun setManualTransparent(transparent: Boolean) {
        updateState { it.copy(isManualTransparent = transparent, dimmingLevel = savedDimming) }
    }

    override fun setAnchorBaselinePitch(pitchDegrees: Float) {
        updateState { it.copy(anchorBaselinePitchDeg = pitchDegrees) }
    }

    override fun recenterDof() = Unit

    internal fun syncSavedDimmingFromHardware(level: Int) {
        savedDimming = level.coerceIn(0, DIMMING_MAX)
        updateState { it.copy(dimmingLevel = savedDimming) }
    }

    internal fun syncWearStatusFromHardware(rawStatus: Int): Boolean {
        val (supported, worn) = decodeHardwareWearStatus(rawStatus)
        val prev = stateRef.get()
        if (prev.wearStatusSupported == supported && prev.isWorn == worn) return false
        updateState { it.copy(wearStatusSupported = supported, isWorn = worn) }
        return true
    }

    override fun setImuListener(listener: ((XrLiveImuSample) -> Unit)?) {
        imuListener = listener
    }

    override fun currentState(): XrDeviceStateDto = stateRef.get()

    /** Feeds a pitch + raw accelerometer axes sample to the registered IMU listener. */
    fun emitPitch(
        pitchDegrees: Float,
        timestampMs: Long,
        accelX: Float = 0f,
        accelY: Float = 0f,
        accelZ: Float = 0f,
    ) {
        updateState { it.copy(lastPitchDegrees = pitchDegrees, imuSampleReceived = true) }
        imuListener?.invoke(
            XrLiveImuSample(
                pitchDegrees = pitchDegrees,
                accelX = accelX,
                accelY = accelY,
                accelZ = accelZ,
                timestampMs = timestampMs,
            ),
        )
    }

    private companion object {
        const val DISPLAY_SIZE_MIN = 70
        const val DISPLAY_SIZE_MAX = 120
        const val DISTANCE_MAX = 10
        const val DIMMING_MAX = 8
    }
}
