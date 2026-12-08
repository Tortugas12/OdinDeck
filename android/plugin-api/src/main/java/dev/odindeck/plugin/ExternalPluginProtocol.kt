package dev.odindeck.plugin

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

object ExternalPluginProtocol {
    const val ACTION_ODINDECK_PLUGIN = "dev.odindeck.PLUGIN"
    const val PROTOCOL_VERSION = 1
    const val META_PLUGIN_ID = "dev.odindeck.plugin.id"
}

/** Shared JSON configuration for every AIDL payload (versioned, forward compatible). */
object ExternalPluginJson {
    val json: Json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
}

@Serializable
data class ExternalPluginManifestDto(
    val id: String,
    val name: String,
    val versionName: String,
    val summary: String,
    val category: String,
    val capabilities: Set<String>,
    val supportsXrDisplay: Boolean = false,
    val usbVendorIds: List<Int> = emptyList(),
    val usbProductIds: List<Int> = emptyList(),
)

@Serializable
enum class Xr3DofMode { ZERO_DOF, ANCHOR, SMOOTH_FOLLOW, ULTRAWIDE, SIDE }

@Serializable
enum class XrDisplayAspectMode { STANDARD, ULTRAWIDE_32_9 }

@Serializable
data class XrDeviceStateDto(
    val isConnected: Boolean,
    val deviceName: String = "",
    val is3dSbsActive: Boolean = false,
    val threeDofMode: Xr3DofMode = Xr3DofMode.ZERO_DOF,
    val aspectMode: XrDisplayAspectMode = XrDisplayAspectMode.STANDARD,
    val displaySizePercent: Int = 100,
    val displayDistanceLevel: Int = 2,
    val dimmingLevel: Int = 6,
    val isAutoTransparent: Boolean = false,
    val isManualTransparent: Boolean = false,
    val lastPitchDegrees: Float = 0f,
    val anchorBaselinePitchDeg: Float = 0f,
    val imuSampleReceived: Boolean = false,
    val sdkBackingMode: String = "ADAPTER_FALLBACK",
    val isWorn: Boolean = true,
    val wearStatusSupported: Boolean = false,
)

@Serializable
data class XrCommandDto(
    val type: String,
    val boolValue: Boolean? = null,
    val intValue: Int? = null,
    val stringValue: String? = null,
) {
    companion object {
        const val SET_3D_SBS = "SET_3D_SBS"
        const val SET_3DOF_MODE = "SET_3DOF_MODE"
        const val SET_ASPECT_MODE = "SET_ASPECT_MODE"
        const val SET_DISPLAY_SIZE = "SET_DISPLAY_SIZE"
        const val SET_DISPLAY_DISTANCE = "SET_DISPLAY_DISTANCE"
        const val SET_DIMMING_LEVEL = "SET_DIMMING_LEVEL"
        const val SET_GLANCE_DOWN_CONFIG = "SET_GLANCE_DOWN_CONFIG"
        const val SET_MANUAL_TRANSPARENT = "SET_MANUAL_TRANSPARENT"
        const val SET_IMU_TELEMETRY_ENABLED = "SET_IMU_TELEMETRY_ENABLED"
        const val RECENTER_DOF = "RECENTER_DOF"
        const val GET_XR_STATE = "GET_XR_STATE"
    }
}

@Serializable
data class PluginCommandResultDto(
    val ok: Boolean,
    val message: String = "",
    val xrState: XrDeviceStateDto? = null,
)

@Serializable
data class PluginLifecycleEventDto(
    val eventType: String,
    val gameId: String? = null,
    val platformSlug: String? = null,
    val packageName: String? = null,
    val launchIn3dSbs: Boolean = false,
    val ultraWideRequested: Boolean = false,
) {
    companion object {
        const val GAME_LAUNCHED = "GAME_LAUNCHED"
        const val GAME_EXITED = "GAME_EXITED"
    }
}

/** Live 20 Hz IMU pitch + filtered raw accelerometer axes (`X`, `Y`, `Z`) for Settings diagnostics. */
data class XrLiveImuSample(
    val pitchDegrees: Float,
    val accelX: Float = 0f,
    val accelY: Float = 0f,
    val accelZ: Float = 0f,
    val timestampMs: Long = 0L,
)
