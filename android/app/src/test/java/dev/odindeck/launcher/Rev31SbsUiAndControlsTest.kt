package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.CompanionDisplayState
import dev.odindeck.launcher.ui.companion.resolveSbsParallaxDp
import dev.odindeck.launcher.ui.companion.resolveSbsViewportActive
import dev.odindeck.launcher.ui.companion.sbsDepthLabel
import dev.odindeck.launcher.ui.companion.shouldFinishExternalMainActivity
import dev.odindeck.launcher.ui.companion.stepSbsDepth
import dev.odindeck.launcher.ui.components.isFloating3DofActive
import dev.odindeck.launcher.ui.components.toggleFloating3DofTarget
import dev.odindeck.launcher.ui.settings.formatWearStatusText
import dev.odindeck.plugin.Xr3DofMode
import dev.odindeck.plugin.XrDeviceStateDto
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev31SbsUiAndControlsTest {
    @Test
    fun `resolveSbsViewportActive requires both active 3D SBS session and wide external display`() {
        assertTrue(resolveSbsViewportActive(is3dSbsActive = true, isExternalDisplaySbsWide = true))
        assertFalse(resolveSbsViewportActive(is3dSbsActive = true, isExternalDisplaySbsWide = false))
        assertFalse(resolveSbsViewportActive(is3dSbsActive = false, isExternalDisplaySbsWide = true))
        assertFalse(resolveSbsViewportActive(is3dSbsActive = false, isExternalDisplaySbsWide = false))
    }

    @Test
    fun `sbs depth helpers clamp steps and map labels and parallax`() {
        assertEquals(0, stepSbsDepth(0, -1))
        assertEquals(1, stepSbsDepth(0, 1))
        assertEquals(2, stepSbsDepth(3, -1))
        assertEquals(3, stepSbsDepth(3, 1))

        assertEquals("Off", sbsDepthLabel(0))
        assertEquals("Low", sbsDepthLabel(1))
        assertEquals("Med", sbsDepthLabel(2))
        assertEquals("High", sbsDepthLabel(3))
        assertEquals("Off", sbsDepthLabel(-5))
        assertEquals("High", sbsDepthLabel(99))

        assertEquals(0f, resolveSbsParallaxDp(0))
        assertEquals(4f, resolveSbsParallaxDp(1))
        assertEquals(8f, resolveSbsParallaxDp(2))
        assertEquals(14f, resolveSbsParallaxDp(3))
        assertEquals(0f, resolveSbsParallaxDp(-1))
        assertEquals(14f, resolveSbsParallaxDp(10))
    }

    @Test
    fun `floating 3DoF helpers cover ZERO_DOF ANCHOR and SMOOTH_FOLLOW`() {
        assertFalse(isFloating3DofActive(Xr3DofMode.ZERO_DOF))
        assertTrue(isFloating3DofActive(Xr3DofMode.ANCHOR))
        assertTrue(isFloating3DofActive(Xr3DofMode.SMOOTH_FOLLOW))

        assertEquals(Xr3DofMode.ANCHOR, toggleFloating3DofTarget(Xr3DofMode.ZERO_DOF))
        assertEquals(Xr3DofMode.ZERO_DOF, toggleFloating3DofTarget(Xr3DofMode.ANCHOR))
        assertEquals(Xr3DofMode.ZERO_DOF, toggleFloating3DofTarget(Xr3DofMode.SMOOTH_FOLLOW))
    }

    @Test
    fun `shouldFinishExternalMainActivity finishes when glasses are not worn and stays open while worn`() {
        val wornBrowsing =
            CompanionDisplayState(
                activeExternalDisplayId = 2,
                activeGame = null,
                isGlassesWornDebounced = true,
            )
        assertFalse(
            shouldFinishExternalMainActivity(
                state = wornBrowsing,
                hostedDisplayId = 2,
                autoRouteEnabled = true,
            ),
        )
        assertTrue(
            shouldFinishExternalMainActivity(
                state = wornBrowsing.copy(isGlassesWornDebounced = false),
                hostedDisplayId = 2,
                autoRouteEnabled = true,
            ),
        )
    }

    @Test
    fun `formatWearStatusText covers worn off-head unsupported and disconnected states`() {
        assertEquals(
            "Wear Detection: Active (Glasses worn)",
            formatWearStatusText(
                XrDeviceStateDto(isConnected = true, wearStatusSupported = true, isWorn = true),
            ),
        )
        assertEquals(
            "Wear Detection: Off-head (Routed to handheld)",
            formatWearStatusText(
                XrDeviceStateDto(isConnected = true, wearStatusSupported = true, isWorn = false),
            ),
        )
        assertEquals(
            "Wear Detection: Requires Beast firmware & SDK update",
            formatWearStatusText(
                XrDeviceStateDto(isConnected = true, wearStatusSupported = false, isWorn = true),
            ),
        )
        assertEquals(
            "Wear Detection: Flips launcher to handheld when glasses are removed (running games stay untouched).",
            formatWearStatusText(null),
        )
        assertEquals(
            "Wear Detection: Flips launcher to handheld when glasses are removed (running games stay untouched).",
            formatWearStatusText(XrDeviceStateDto(isConnected = false)),
        )
    }
}
