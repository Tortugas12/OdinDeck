package dev.odindeck.launcher.ui.input

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GamepadPresenceHelperTest {
    @Test
    fun `resolveSystemBackAction always returns NAVIGATE_BACK across XR and gamepad states`() {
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
            SystemBackAction.NAVIGATE_BACK,
            resolveSystemBackAction(isXrAnchorActive = true, hasPhysicalGamepad = true, hasOpenModal = false),
        )
        assertEquals(
            SystemBackAction.NAVIGATE_BACK,
            resolveSystemBackAction(isXrAnchorActive = false, hasPhysicalGamepad = true, hasOpenModal = false),
        )
        assertEquals(
            SystemBackAction.NAVIGATE_BACK,
            resolveSystemBackAction(isXrAnchorActive = false, hasPhysicalGamepad = false, hasOpenModal = false),
        )
    }

    @Test
    fun `shouldShowGamepadHintBar shows only when gamepad connected and not hidden`() {
        assertFalse(shouldShowGamepadHintBar(hideWithGamepad = true, hasPhysicalGamepad = true))
        assertFalse(shouldShowGamepadHintBar(hideWithGamepad = true, hasPhysicalGamepad = false))
        assertTrue(shouldShowGamepadHintBar(hideWithGamepad = false, hasPhysicalGamepad = true))
        assertFalse(shouldShowGamepadHintBar(hideWithGamepad = false, hasPhysicalGamepad = false))
    }
}
