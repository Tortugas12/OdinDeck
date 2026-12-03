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
    @Volatile
    override var onStateChanged: (() -> Unit)? = null
    private val stateRef = AtomicReference(XrDeviceStateDto(isConnected = false, sdkBackingMode = "ADAPTER_FALLBACK"))

    @Volatile
    private var savedDimming = stateRef.get().dimmingLevel

    @Volatile
    private var imuListener: ((Float, Long) -> Unit)? = null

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
            current.copy(
                isConnected = device != null,
                deviceName = if (device != null) "VITURE Beast" else "",
            )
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
        updateState { current ->
            if (current.isAutoTransparent) current else current.copy(dimmingLevel = savedDimming)
        }
    }

    override fun setElectrochromicTransparent(transparent: Boolean) {
        updateState { current ->
            current.copy(
                isAutoTransparent = transparent,
                dimmingLevel = if (transparent) 0 else savedDimming,
            )
        }
    }

    override fun setImuListener(listener: ((Float, Long) -> Unit)?) {
        imuListener = listener
    }

    override fun currentState(): XrDeviceStateDto = stateRef.get()

    /** Feeds a pitch sample (e.g. from tests or a sensor source) to the registered IMU listener. */
    fun emitPitch(
        pitchDegrees: Float,
        timestampMs: Long,
    ) {
        updateState { it.copy(lastPitchDegrees = pitchDegrees) }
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

    override fun set3DofMode(mode: Xr3DofMode) {
        fallback.set3DofMode(mode)
        invokeStatic("set3DofMode", Int::class.javaPrimitiveType, mode.ordinal)
    }

    override fun setAspectMode(mode: XrDisplayAspectMode) {
        fallback.setAspectMode(mode)
        invokeStatic("setAspectMode", Int::class.javaPrimitiveType, mode.ordinal)
    }

    override fun setDisplaySize(percent: Int) {
        fallback.setDisplaySize(percent)
        invokeStatic("setDisplaySize", Int::class.javaPrimitiveType, percent)
    }

    override fun setDisplayDistance(level: Int) {
        fallback.setDisplayDistance(level)
        invokeStatic("setDisplayDistance", Int::class.javaPrimitiveType, level)
    }

    override fun setDimmingLevel(level: Int) {
        fallback.setDimmingLevel(level)
        invokeStatic("setDimmingLevel", Int::class.javaPrimitiveType, level)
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
