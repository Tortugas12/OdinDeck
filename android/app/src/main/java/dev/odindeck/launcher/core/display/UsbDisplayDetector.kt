package dev.odindeck.launcher.core.display

import android.content.Context
import android.hardware.usb.UsbManager
import android.util.Log
import dev.odindeck.launcher.core.model.runCatchingCancellable

private const val TAG = "UsbDisplayDetector"

/** Pure VID/PID + display-name detector for VITURE Beast XR glasses, TVs and generic USB-C monitors. */
object UsbDisplayDetector {
    const val VITURE_USB_VENDOR_ID = 0x35CA
    val VITURE_BEAST_PRODUCT_IDS: Set<Int> = setOf(0x1201, 0x1211, 0x1221)

    private val VITURE_NAME_TOKENS = listOf("viture", "beast")
    private val TV_NAME_TOKENS = setOf("tv", "lg", "samsung", "sony", "hisense", "tcl")
    private const val TV_4K_MIN_WIDTH_PX = 3840
    private const val ASPECT_TOLERANCE = 0.02f

    fun detectExternalDisplayKind(
        descriptor: DisplayDescriptor,
        attachedUsbVidPids: Set<Pair<Int, Int>>,
    ): ExternalDisplayKind {
        val lowerName = descriptor.name.lowercase()
        val vitureAttached =
            attachedUsbVidPids.any { (vid, pid) -> vid == VITURE_USB_VENDOR_ID && pid in VITURE_BEAST_PRODUCT_IDS }
        return when {
            vitureAttached || VITURE_NAME_TOKENS.any { lowerName.contains(it) } -> ExternalDisplayKind.VITURE_BEAST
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
