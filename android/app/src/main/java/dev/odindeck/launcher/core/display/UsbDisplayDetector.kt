package dev.odindeck.launcher.core.display

import android.content.Context
import android.hardware.usb.UsbManager
import android.util.Log
import dev.odindeck.launcher.BuildConfig
import dev.odindeck.launcher.core.model.runCatchingCancellable

private const val TAG = "UsbDisplayDetector"

/** Pure VID/PID + display-name detector for VITURE Beast XR glasses, TVs and generic USB-C monitors. */
object UsbDisplayDetector {
    const val VITURE_USB_VENDOR_ID = 0x35CA
    const val XREAL_USB_VENDOR_ID = 0x3318
    const val ROKID_USB_VENDOR_ID = 0x04D2
    const val RAYNEO_USB_VENDOR_ID = 0x1BBB
    val VITURE_BEAST_PRODUCT_IDS: Set<Int> = setOf(0x1201, 0x1211, 0x1221)

    private val VITURE_NAME_TOKENS = listOf("viture", "beast")
    private val GENERIC_XR_USB_VENDOR_IDS = setOf(XREAL_USB_VENDOR_ID, ROKID_USB_VENDOR_ID, RAYNEO_USB_VENDOR_ID)
    private val GENERIC_XR_NAME_TOKENS = listOf("xreal", "nreal", "rokid", "rayneo")
    private val TV_NAME_TOKENS = setOf("tv", "lg", "samsung", "sony", "hisense", "tcl")
    private const val TV_4K_MIN_WIDTH_PX = 3840
    private const val ASPECT_TOLERANCE = 0.02f
    const val DEBUG_XR_SIM_KIND_PROP = "debug.odindeck.xr_sim_kind"

    internal fun parseDebugXrSimKindOverride(rawValue: String?): ExternalDisplayKind? =
        when (rawValue?.trim()?.lowercase()) {
            "viture_beast", "viture", "beast" -> ExternalDisplayKind.VITURE_BEAST
            "xr_glasses", "xr", "xreal", "rokid", "rayneo" -> ExternalDisplayKind.XR_GLASSES
            "tv_couch", "tv", "couch" -> ExternalDisplayKind.TV_COUCH
            "monitor" -> ExternalDisplayKind.MONITOR
            else -> null
        }

    internal fun readDebugXrSimKindOverride(
        allowDebugOverride: Boolean = BuildConfig.DEBUG,
        propertyReader: (String) -> String? = ::readSystemProperty,
    ): ExternalDisplayKind? {
        if (!allowDebugOverride) return null
        return parseDebugXrSimKindOverride(propertyReader(DEBUG_XR_SIM_KIND_PROP))
    }

    private fun readSystemProperty(key: String): String? =
        runCatching {
            val clazz = Class.forName("android.os.SystemProperties")
            val getMethod = clazz.getMethod("get", String::class.java, String::class.java)
            (getMethod.invoke(null, key, "") as? String)?.takeIf { it.isNotBlank() }
        }.getOrNull()

    fun detectExternalDisplayKind(
        descriptor: DisplayDescriptor,
        attachedUsbVidPids: Set<Pair<Int, Int>>,
        debugOverrideKind: ExternalDisplayKind? = readDebugXrSimKindOverride(),
    ): ExternalDisplayKind {
        if (debugOverrideKind != null && debugOverrideKind != ExternalDisplayKind.NONE) {
            return debugOverrideKind
        }
        val lowerName = descriptor.name.lowercase()
        val vitureBeastAttached =
            attachedUsbVidPids.any { (vid, pid) -> vid == VITURE_USB_VENDOR_ID && pid in VITURE_BEAST_PRODUCT_IDS }
        val genericXrAttached =
            attachedUsbVidPids.any { (vid, pid) ->
                vid in GENERIC_XR_USB_VENDOR_IDS ||
                    (vid == VITURE_USB_VENDOR_ID && pid !in VITURE_BEAST_PRODUCT_IDS)
            }
        return when {
            vitureBeastAttached || VITURE_NAME_TOKENS.any { lowerName.contains(it) } -> ExternalDisplayKind.VITURE_BEAST
            genericXrAttached || GENERIC_XR_NAME_TOKENS.any { lowerName.contains(it) } -> ExternalDisplayKind.XR_GLASSES
            isTvLike(descriptor, lowerName) -> ExternalDisplayKind.TV_COUCH
            else -> ExternalDisplayKind.MONITOR
        }
    }

    private fun isTvLike(
        descriptor: DisplayDescriptor,
        lowerName: String,
    ): Boolean {
        val tokens = lowerName.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }.toSet()
        if (tokens.any { it in TV_NAME_TOKENS }) return true
        if (descriptor.widthPx < TV_4K_MIN_WIDTH_PX || descriptor.heightPx <= 0) return false
        val aspect = descriptor.widthPx.toFloat() / descriptor.heightPx
        return kotlin.math.abs(aspect - SIXTEEN_NINE) <= ASPECT_TOLERANCE * SIXTEEN_NINE
    }

    private const val SIXTEEN_NINE = 16f / 9f

    /** Reads attached USB VID/PIDs. Requires no runtime permission. */
    fun queryAttachedUsbVidPids(context: Context): Set<Pair<Int, Int>> {
        val manager = context.getSystemService(UsbManager::class.java) ?: return emptySet()
        return runCatchingCancellable {
            manager.deviceList.values
                .map { it.vendorId to it.productId }
                .toSet()
        }.onFailure { err -> Log.w(TAG, "queryAttachedUsbVidPids failed", err) }
            .getOrDefault(emptySet())
    }
}
