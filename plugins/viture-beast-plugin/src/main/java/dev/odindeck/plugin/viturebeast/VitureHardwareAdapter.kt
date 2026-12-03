package dev.odindeck.plugin.viturebeast

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import dev.odindeck.plugin.Xr3DofMode
import dev.odindeck.plugin.XrDeviceStateDto
import dev.odindeck.plugin.XrDisplayAspectMode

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

    fun setImuListener(listener: ((Float, Long) -> Unit)?)

    fun currentState(): XrDeviceStateDto

    /** Invoked whenever connection or device state changes outside of an explicit command. */
    var onStateChanged: (() -> Unit)?
}

internal const val VITURE_VENDOR_ID = 0x35CA
internal val VITURE_PRODUCT_IDS = setOf(0x1201, 0x1211, 0x1221)

/** Tracks connection via [UsbManager] and keeps a coherent XR state without any proprietary SDK. */
class UsbStateFallbackAdapter(
    private val context: Context,
) : VitureHardwareAdapter {
    override var onStateChanged: (() -> Unit)? = null
    private var state = XrDeviceStateDto(isConnected = false, sdkBackingMode = "ADAPTER_FALLBACK")
    private var savedDimming = state.dimmingLevel
    private var imuListener: ((Float, Long) -> Unit)? = null
    private var registered = false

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
            context.registerReceiver(receiver, filter)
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
        state =
            state.copy(
                isConnected = device != null,
                deviceName = if (device != null) "VITURE Beast" else "",
            )
    }

    override fun set3dSbs(enabled: Boolean) {
        state = state.copy(is3dSbsActive = enabled)
    }

    override fun set3DofMode(mode: Xr3DofMode) {
        state = state.copy(threeDofMode = mode)
    }

    override fun setAspectMode(mode: XrDisplayAspectMode) {
        state = state.copy(aspectMode = mode)
    }

    override fun setDisplaySize(percent: Int) {
        state = state.copy(displaySizePercent = percent.coerceIn(DISPLAY_SIZE_MIN, DISPLAY_SIZE_MAX))
    }

    override fun setDisplayDistance(level: Int) {
        state = state.copy(displayDistanceLevel = level.coerceIn(1, DISTANCE_MAX))
    }

    override fun setDimmingLevel(level: Int) {
        savedDimming = level.coerceIn(0, DIMMING_MAX)
        if (!state.isAutoTransparent) state = state.copy(dimmingLevel = savedDimming)
    }

    override fun setElectrochromicTransparent(transparent: Boolean) {
        state =
            state.copy(
                isAutoTransparent = transparent,
                dimmingLevel = if (transparent) 0 else savedDimming,
            )
    }

    override fun setImuListener(listener: ((Float, Long) -> Unit)?) {
        imuListener = listener
    }

    override fun currentState(): XrDeviceStateDto = state

    /** Feeds a pitch sample (e.g. from tests or a sensor source) to the registered IMU listener. */
    fun emitPitch(
        pitchDegrees: Float,
        timestampMs: Long,
    ) {
        state = state.copy(lastPitchDegrees = pitchDegrees)
        imuListener?.invoke(pitchDegrees, timestampMs)
    }

    private companion object {
        const val DISPLAY_SIZE_MIN = 70
        const val DISPLAY_SIZE_MAX = 120
        const val DISTANCE_MAX = 9
        const val DIMMING_MAX = 9
    }
}

/**
 * Probes at runtime for a user-supplied VITURE SDK packaged under `libs/`. When present, [sdkPresent] is true and
 * calls are forwarded best-effort via reflection; the fallback adapter always keeps the authoritative XR state, so
 * a missing or incompatible SDK can never crash the service.
 */
class ReflectiveVitureSdkAdapter(
    context: Context,
    private val fallback: UsbStateFallbackAdapter = UsbStateFallbackAdapter(context),
    private val sdkClassNames: List<String> = DEFAULT_SDK_CLASSES,
) : VitureHardwareAdapter by fallback {
    private val sdkClass: Class<*>? =
        sdkClassNames.firstNotNullOfOrNull { name -> runCatching { Class.forName(name) }.getOrNull() }
    val sdkPresent: Boolean get() = sdkClass != null

    override fun currentState(): XrDeviceStateDto =
        fallback.currentState().copy(sdkBackingMode = if (sdkPresent) "VITURE_SDK" else "ADAPTER_FALLBACK")

    override fun set3dSbs(enabled: Boolean) {
        fallback.set3dSbs(enabled)
        invokeStatic("set3DMode", Boolean::class.javaPrimitiveType, enabled)
    }

    override fun setElectrochromicTransparent(transparent: Boolean) {
        fallback.setElectrochromicTransparent(transparent)
        invokeStatic("setElectrochromicTransparent", Boolean::class.javaPrimitiveType, transparent)
    }

    private fun invokeStatic(
        method: String,
        paramType: Class<*>?,
        arg: Any,
    ) {
        val cls = sdkClass ?: return
        if (paramType == null) return
        runCatching { cls.getMethod(method, paramType).invoke(null, arg) }
    }

    private companion object {
        val DEFAULT_SDK_CLASSES = listOf("com.viture.sdk.VitureSdk", "com.viture.glasses.VitureManager")
    }
}
