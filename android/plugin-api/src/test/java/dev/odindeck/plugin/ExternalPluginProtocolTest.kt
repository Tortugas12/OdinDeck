package dev.odindeck.plugin

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ExternalPluginProtocolTest {
    private val json = ExternalPluginJson.json

    @Test
    fun `action and protocol version are canonical`() {
        assertEquals("dev.odindeck.PLUGIN", ExternalPluginProtocol.ACTION_ODINDECK_PLUGIN)
        assertEquals(1, ExternalPluginProtocol.PROTOCOL_VERSION)
    }

    @Test
    fun `manifest round trips`() {
        val manifest =
            ExternalPluginManifestDto(
                id = "viture_beast_xr",
                name = "VITURE Beast XR",
                versionName = "1.0.0",
                summary = "XR",
                category = "Display",
                capabilities = setOf("XR_DISPLAY"),
                supportsXrDisplay = true,
                usbVendorIds = listOf(0x35CA),
                usbProductIds = listOf(0x1201, 0x1211, 0x1221),
            )
        val serializer = ExternalPluginManifestDto.serializer()
        val decoded = json.decodeFromString(serializer, json.encodeToString(serializer, manifest))
        assertEquals(manifest, decoded)
    }

    @Test
    fun `xr state round trips and ignores unknown keys`() {
        val state = XrDeviceStateDto(isConnected = true, deviceName = "Beast", is3dSbsActive = true, threeDofMode = Xr3DofMode.ANCHOR)
        val encoded = json.encodeToString(XrDeviceStateDto.serializer(), state)
        assertEquals(state, json.decodeFromString(XrDeviceStateDto.serializer(), encoded))
        val withExtra = encoded.dropLast(1) + ""","futureField":42}"""
        assertEquals(state, json.decodeFromString(XrDeviceStateDto.serializer(), withExtra))
    }

    @Test
    fun `command and lifecycle defaults are safe`() {
        val cmd = XrCommandDto(XrCommandDto.SET_3D_SBS, boolValue = true)
        val serializer = XrCommandDto.serializer()
        assertEquals(cmd, json.decodeFromString(serializer, json.encodeToString(serializer, cmd)))
        val event = PluginLifecycleEventDto(PluginLifecycleEventDto.GAME_EXITED)
        assertFalse(event.launchIn3dSbs)
        assertFalse(event.ultraWideRequested)
        assertTrue(PluginCommandResultDto(ok = true).message.isEmpty())
    }

    @Test
    fun `legacy xr state defaults wear fields and explicit wear fields round trip`() {
        val legacyJson = """{"isConnected":true,"deviceName":"Beast"}"""
        val decodedLegacy = json.decodeFromString(XrDeviceStateDto.serializer(), legacyJson)
        assertTrue(decodedLegacy.isWorn)
        assertFalse(decodedLegacy.wearStatusSupported)

        val explicit = XrDeviceStateDto(isConnected = true, isWorn = false, wearStatusSupported = true)
        val encoded = json.encodeToString(XrDeviceStateDto.serializer(), explicit)
        val decodedExplicit = json.decodeFromString(XrDeviceStateDto.serializer(), encoded)
        assertEquals(explicit, decodedExplicit)
        assertFalse(decodedExplicit.isWorn)
        assertTrue(decodedExplicit.wearStatusSupported)
    }

    @Test
    fun `imu telemetry gate command round trips under protocol version 1`() {
        assertEquals(1, ExternalPluginProtocol.PROTOCOL_VERSION)
        val serializer = XrCommandDto.serializer()
        val enableCmd = XrCommandDto(XrCommandDto.SET_IMU_TELEMETRY_ENABLED, boolValue = true)
        val disableCmd = XrCommandDto(XrCommandDto.SET_IMU_TELEMETRY_ENABLED, boolValue = false)
        assertEquals(enableCmd, json.decodeFromString(serializer, json.encodeToString(serializer, enableCmd)))
        assertEquals(disableCmd, json.decodeFromString(serializer, json.encodeToString(serializer, disableCmd)))
    }
}
