package dev.odindeck.launcher

import android.view.KeyEvent
import dev.odindeck.launcher.ui.components.shouldRequestAppDrawerFocus
import dev.odindeck.launcher.ui.input.shouldConsumeMainStageKeyEvent
import dev.odindeck.launcher.ui.input.shouldRecoverOverlayFocus
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev91AppMenuFocusBarrierTest {
    @Test
    fun `mainStageFocusBarrier consumes directional and confirm keys when modal is open`() {
        val blockedKeys =
            listOf(
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_NUMPAD_ENTER,
                KeyEvent.KEYCODE_SPACE,
            )
        blockedKeys.forEach { keyCode ->
            assertTrue(shouldConsumeMainStageKeyEvent(hasModalOpen = true, keyCode = keyCode))
            assertFalse(shouldConsumeMainStageKeyEvent(hasModalOpen = false, keyCode = keyCode))
        }

        assertFalse(shouldConsumeMainStageKeyEvent(hasModalOpen = true, keyCode = KeyEvent.KEYCODE_BACK))
        assertFalse(shouldConsumeMainStageKeyEvent(hasModalOpen = true, keyCode = KeyEvent.KEYCODE_VOLUME_UP))
    }

    @Test
    fun `app drawer requests focus only when visible active and unfocused`() {
        assertTrue(shouldRequestAppDrawerFocus(visible = true, isActiveDrawer = true, hasFocus = false))
        assertFalse(shouldRequestAppDrawerFocus(visible = true, isActiveDrawer = true, hasFocus = true))
        assertFalse(shouldRequestAppDrawerFocus(visible = true, isActiveDrawer = false, hasFocus = false))
        assertFalse(shouldRequestAppDrawerFocus(visible = false, isActiveDrawer = false, hasFocus = false))
    }

    @Test
    fun `app drawer recovers focus on overlay recovery epoch when unfocused`() {
        assertTrue(shouldRecoverOverlayFocus(isVisible = true, isActiveLayer = true, recoveryEpoch = 1, layerHasFocus = false))
        assertFalse(shouldRecoverOverlayFocus(isVisible = true, isActiveLayer = true, recoveryEpoch = 1, layerHasFocus = true))
        assertFalse(shouldRecoverOverlayFocus(isVisible = true, isActiveLayer = false, recoveryEpoch = 1, layerHasFocus = false))
        assertFalse(shouldRecoverOverlayFocus(isVisible = true, isActiveLayer = true, recoveryEpoch = 0, layerHasFocus = false))
    }
}
