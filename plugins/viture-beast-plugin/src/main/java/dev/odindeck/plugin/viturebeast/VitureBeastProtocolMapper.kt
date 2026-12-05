package dev.odindeck.plugin.viturebeast

import dev.odindeck.plugin.Xr3DofMode
import dev.odindeck.plugin.XrDisplayAspectMode

/** Pure JVM-testable mapper from OdinDeck XR state values to VITURE XR Glasses SDK v2.4.3 constants. */
object VitureBeastProtocolMapper {
    const val MODE_BYPASS = 0
    const val MODE_NATIVE = 1

    const val NATIVE_DOF_0 = 0x00
    const val NATIVE_DOF_3 = 0x01
    const val NATIVE_DOF_SMOOTH_FOLLOW = 0x02

    const val BYPASS_2D_1200P_60HZ = 0x41
    const val BYPASS_3D_SBS_1080P_60HZ = 0x32

    const val NATIVE_2D_1200P_60HZ = 0x34
    const val NATIVE_3D_SBS_1080P_60HZ = 0x37
    const val NATIVE_ULTRAWIDE_1080P_60HZ = 0x3D

    const val DISPLAY_SIZE_SMALL = 0x00
    const val DISPLAY_SIZE_MEDIUM = 0x01
    const val DISPLAY_SIZE_LARGE = 0x02
    const val DISPLAY_SIZE_EXTRA = 0x03
    const val DISPLAY_SIZE_ULTRA = 0x04

    /** Maps OdinDeck display size percent (`70..120`) to Beast's 5 native size presets (`0..4`). */
    fun percentToDisplaySizePreset(percent: Int): Int =
        when {
            percent <= 75 -> DISPLAY_SIZE_SMALL
            percent <= 85 -> DISPLAY_SIZE_MEDIUM
            percent <= 100 -> DISPLAY_SIZE_LARGE
            percent <= 110 -> DISPLAY_SIZE_EXTRA
            else -> DISPLAY_SIZE_ULTRA
        }

    /** Maps OdinDeck distance level (`1..9`) to Beast native distance (`1..10`). */
    fun clampDisplayDistance(level: Int): Int = level.coerceIn(1, 10)

    /** Maps OdinDeck dimming level (`0..9`) to Beast Gen2 electrochromic voltage (`0.0f..1.0f`, 9 steps 0..8). */
    fun dimmingToFilmVoltage(level: Int): Float = level.coerceIn(0, 8) / 8.0f

    fun isNativeOperatingMode(
        threeDofMode: Xr3DofMode,
        aspectMode: XrDisplayAspectMode,
    ): Boolean =
        when (aspectMode) {
            XrDisplayAspectMode.ULTRAWIDE_32_9 -> true
            XrDisplayAspectMode.STANDARD ->
                when (threeDofMode) {
                    Xr3DofMode.ZERO_DOF,
                    Xr3DofMode.ANCHOR,
                    Xr3DofMode.SMOOTH_FOLLOW,
                    Xr3DofMode.ULTRAWIDE,
                    Xr3DofMode.SIDE,
                    -> true
                }
        }

    fun resolveNativeDof(mode: Xr3DofMode): Int =
        when (mode) {
            Xr3DofMode.ZERO_DOF -> NATIVE_DOF_0
            Xr3DofMode.ANCHOR,
            Xr3DofMode.ULTRAWIDE,
            Xr3DofMode.SIDE,
            -> NATIVE_DOF_3
            Xr3DofMode.SMOOTH_FOLLOW -> NATIVE_DOF_SMOOTH_FOLLOW
        }

    fun decodeNativeDof(rawDof: Int): Xr3DofMode? =
        when (rawDof) {
            NATIVE_DOF_0 -> Xr3DofMode.ZERO_DOF
            NATIVE_DOF_3 -> Xr3DofMode.ANCHOR
            NATIVE_DOF_SMOOTH_FOLLOW -> Xr3DofMode.SMOOTH_FOLLOW
            else -> null
        }

    fun resolveNativeDisplayMode(
        is3dSbs: Boolean,
        aspectMode: XrDisplayAspectMode,
        threeDofMode: Xr3DofMode,
    ): Int =
        when {
            is3dSbs -> NATIVE_3D_SBS_1080P_60HZ
            aspectMode == XrDisplayAspectMode.ULTRAWIDE_32_9 || threeDofMode == Xr3DofMode.ULTRAWIDE ->
                NATIVE_ULTRAWIDE_1080P_60HZ
            else -> NATIVE_2D_1200P_60HZ
        }

    fun resolveBypassDisplayMode(is3dSbs: Boolean): Int = if (is3dSbs) BYPASS_3D_SBS_1080P_60HZ else BYPASS_2D_1200P_60HZ
}
