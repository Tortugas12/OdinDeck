package dev.odindeck.launcher.ui.input

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GamepadPresenceHelperTest {
    @Test
    fun `resolveSystemBackAction prioritizes open modals before XR anchor recenter and gamepad ignore`() {
        assertEquals(
            SystemBackAction.NAVIGATE_BACK,
            resolveSystemBackAction(isXrAnchorActive = false, hasPhysicalGamepad = true, hasOpenModal = true),
        )
        assertEquals(
            SystemBackAction.NAVIGATE_BACK,
            resolveSystemBackAction(isXrAnchorActive = true, hasPhysicalGamepad = true, hasOpenModal = true),
        )
        assertEquals(
            SystemBackAction.NAVIGATE_BACK,
            resolveSystemBackAction(isXrAnchorActive = false, hasPhysicalGamepad = false, hasOpenModal = true),
        )
        assertEquals(
            SystemBackAction.RECENTER_XR_ANCHOR,
            resolveSystemBackAction(isXrAnchorActive = true, hasPhysicalGamepad = true, hasOpenModal = false),
        )
        assertEquals(
            SystemBackAction.IGNORE,
            resolveSystemBackAction(isXrAnchorActive = false, hasPhysicalGamepad = true, hasOpenModal = false),
        )
        assertEquals(
            SystemBackAction.NAVIGATE_BACK,
            resolveSystemBackAction(isXrAnchorActive = false, hasPhysicalGamepad = false, hasOpenModal = false),
        )
    }

    @Test
    fun `shouldShowGamepadHintBar hides only when both hideWithGamepad and hasPhysicalGamepad are true`() {
        assertFalse(shouldShowGamepadHintBar(hideWithGamepad = true, hasPhysicalGamepad = true))
        assertTrue(shouldShowGamepadHintBar(hideWithGamepad = true, hasPhysicalGamepad = false))
        assertTrue(shouldShowGamepadHintBar(hideWithGamepad = false, hasPhysicalGamepad = true))
        assertTrue(shouldShowGamepadHintBar(hideWithGamepad = false, hasPhysicalGamepad = false))
    }
}
