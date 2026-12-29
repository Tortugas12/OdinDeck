package dev.odindeck.plugin.viturebeast

/**
 * Optional JNI bridge to VITURE XR Glasses SDK v2.4.x (`libviture_beast_jni.so`).
 * When the plugin is built without `vitureSdkDir` (CI / open-source builds), [isAvailable] is false
 * and the plugin runs cleanly in `ADAPTER_FALLBACK` mode.
 */
object VitureNativeBridge {
    val isAvailable: Boolean =
        runCatching {
            System.loadLibrary("viture_beast_jni")
            true
        }.getOrDefault(false)

    external fun nativeGetVersion(): String

    external fun nativeOpen(
        productId: Int,
        fd: Int,
    ): Boolean

    external fun nativeClose()

    external fun nativeHasPitchSample(): Boolean

    external fun nativeGetLatestPitchDegrees(): Float

    external fun nativeSetOperatingMode(mode: Int): Int

    external fun nativeSetDof(dof: Int): Int

    external fun nativeSetSideMode(sideMode: Int): Int

    external fun nativeSetDisplayMode(nativeMode: Int): Int

    external fun nativeSetBypassDisplayMode(bypassMode: Int): Int

    external fun nativeSetDisplaySize(sizePreset: Int): Int

    external fun nativeSetDisplayDistance(distance: Int): Int

    external fun nativeSetFilmVoltage(voltage: Float): Int

    external fun nativeRecenterDof(): Int

    external fun nativeGetLatestImuAxes(): FloatArray

    external fun nativeGetDof(): Int

    external fun nativeConsumeHardwareDof(): Int

    external fun nativeConsumeHardwareFilm(): Int

    external fun nativeGetFilmVoltage(): Float
}

/** Separate JNI holder for wear-status polling so each JNI object stays below detekt's function cap. */
internal object VitureNativeWearBridge {
    external fun nativeGetWearStatus(): Int
}
