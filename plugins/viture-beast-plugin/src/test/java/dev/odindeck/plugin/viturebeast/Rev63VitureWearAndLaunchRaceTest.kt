package dev.odindeck.plugin.viturebeast

import dev.odindeck.plugin.PluginLifecycleEventDto
import dev.odindeck.plugin.Xr3DofMode
import dev.odindeck.plugin.XrDeviceStateDto
import dev.odindeck.plugin.XrDisplayAspectMode
import dev.odindeck.plugin.XrLiveImuSample
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev63VitureWearAndLaunchRaceTest {
    private class RecordingHardwareAdapter(
        initialState: XrDeviceStateDto,
    ) : VitureHardwareAdapter {
        private var state = initialState
        val sbsCalls = mutableListOf<Boolean>()
        val aspectCalls = mutableListOf<XrDisplayAspectMode>()

        override var onStateChanged: (() -> Unit)? = null
        override var onHardwareDofChanged: ((Xr3DofMode) -> Unit)? = null

        override fun connect() = Unit

        override fun disconnect() = Unit

        override fun set3dSbs(enabled: Boolean) {
            sbsCalls += enabled
            state = state.copy(is3dSbsActive = enabled)
        }

        override fun set3DofMode(mode: Xr3DofMode) {
            state = state.copy(threeDofMode = mode)
        }

        override fun setAspectMode(mode: XrDisplayAspectMode) {
            aspectCalls += mode
            state = state.copy(aspectMode = mode)
        }

        override fun setDisplaySize(percent: Int) = Unit

        override fun setDisplayDistance(level: Int) = Unit

        override fun setDimmingLevel(level: Int) = Unit

        override fun setElectrochromicTransparent(transparent: Boolean) = Unit

        override fun setManualTransparent(transparent: Boolean) = Unit

        override fun setAnchorBaselinePitch(pitchDegrees: Float) = Unit

        override fun recenterDof() = Unit

        override fun setImuListener(listener: ((XrLiveImuSample) -> Unit)?) = Unit

        override fun currentState(): XrDeviceStateDto = state
    }

    @Test
    fun `GAME_LAUNCHED records sbsStateBeforeGame without asynchronously calling set3dSbs`() {
        val hardware =
            RecordingHardwareAdapter(
                XrDeviceStateDto(
                    isConnected = true,
                    is3dSbsActive = true,
                    aspectMode = XrDisplayAspectMode.STANDARD,
                ),
            )
        val event =
            PluginLifecycleEventDto(
                eventType = PluginLifecycleEventDto.GAME_LAUNCHED,
                launchIn3dSbs = false,
                ultraWideRequested = false,
            )

        val result = VitureLifecyclePolicy.onGameLaunched(hardware, event, existingSbsStateBeforeGame = null)

        assertTrue(result.sbsStateBeforeGame)
        assertFalse(result.revertAspectOnExit)
        assertTrue(hardware.sbsCalls.isEmpty(), "Plugin GAME_LAUNCHED must never call set3dSbs asynchronously")
        assertTrue(hardware.aspectCalls.isEmpty())
    }

    @Test
    fun `GAME_LAUNCHED preserves existing sbsStateBeforeGame and still applies ultrawide when requested`() {
        val hardware =
            RecordingHardwareAdapter(
                XrDeviceStateDto(
                    isConnected = true,
                    is3dSbsActive = false,
                    aspectMode = XrDisplayAspectMode.STANDARD,
                ),
            )
        val event =
            PluginLifecycleEventDto(
                eventType = PluginLifecycleEventDto.GAME_LAUNCHED,
                launchIn3dSbs = false,
                ultraWideRequested = true,
            )

        val result = VitureLifecyclePolicy.onGameLaunched(hardware, event, existingSbsStateBeforeGame = true)

        assertTrue(result.sbsStateBeforeGame)
        assertTrue(result.revertAspectOnExit)
        assertTrue(hardware.sbsCalls.isEmpty())
        assertEquals(listOf(XrDisplayAspectMode.ULTRAWIDE_32_9), hardware.aspectCalls)
    }

    @Test
    fun `unverified wear status sentinel -1 keeps wearStatusSupported false and isWorn true`() {
        assertEquals(false to true, decodeHardwareWearStatus(-1))
    }
}
