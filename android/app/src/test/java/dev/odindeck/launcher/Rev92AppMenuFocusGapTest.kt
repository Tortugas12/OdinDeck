package dev.odindeck.launcher

import android.view.KeyEvent
import dev.odindeck.launcher.ui.input.shouldConsumeMainStageKeyEvent
import dev.odindeck.launcher.ui.shouldClearMainStageFocus
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev92AppMenuFocusGapTest {
    @Test
    fun `mainStageFocusBarrier blocks gamepad face start and shoulder keys while modal is open`() {
        val blockedGamepadKeys =
            listOf(
                KeyEvent.KEYCODE_BUTTON_A,
                KeyEvent.KEYCODE_BUTTON_X,
                KeyEvent.KEYCODE_BUTTON_Y,
                KeyEvent.KEYCODE_BUTTON_START,
                KeyEvent.KEYCODE_BUTTON_L1,
                KeyEvent.KEYCODE_BUTTON_R1,
                KeyEvent.KEYCODE_BUTTON_L2,
                KeyEvent.KEYCODE_BUTTON_R2,
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_NUMPAD_ENTER,
                KeyEvent.KEYCODE_SPACE,
            )
        blockedGamepadKeys.forEach { keyCode ->
            assertTrue(shouldConsumeMainStageKeyEvent(hasModalOpen = true, keyCode = keyCode))
            assertFalse(shouldConsumeMainStageKeyEvent(hasModalOpen = false, keyCode = keyCode))
        }
    }

    @Test
    fun `mainStageFocusBarrier always passes BACK and BUTTON_B through`() {
        assertFalse(shouldConsumeMainStageKeyEvent(hasModalOpen = true, keyCode = KeyEvent.KEYCODE_BACK))
        assertFalse(shouldConsumeMainStageKeyEvent(hasModalOpen = true, keyCode = KeyEvent.KEYCODE_BUTTON_B))
        assertFalse(shouldConsumeMainStageKeyEvent(hasModalOpen = false, keyCode = KeyEvent.KEYCODE_BACK))
        assertFalse(shouldConsumeMainStageKeyEvent(hasModalOpen = false, keyCode = KeyEvent.KEYCODE_BUTTON_B))
    }

    @Test
    fun `shouldClearMainStageFocus fires only when modal blocks main and main stage holds focus`() {
        assertTrue(shouldClearMainStageFocus(blockMain = true, mainStageHasFocus = true))
        assertFalse(shouldClearMainStageFocus(blockMain = true, mainStageHasFocus = false))
        assertFalse(shouldClearMainStageFocus(blockMain = false, mainStageHasFocus = true))
        assertFalse(shouldClearMainStageFocus(blockMain = false, mainStageHasFocus = false))
    }
}
