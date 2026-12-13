package dev.odindeck.launcher

import android.view.KeyEvent
import dev.odindeck.launcher.ui.HintBarAnchors
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.GamepadKeyMapper
import dev.odindeck.launcher.ui.input.KeyDispatchDecision
import dev.odindeck.launcher.ui.input.KeyDispatchHelper
import dev.odindeck.launcher.ui.input.SystemBackAction
import dev.odindeck.launcher.ui.input.resolveSystemBackAction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class Rev53FocusAndButtonSwapTest {
    @Test
    fun `L3 maps to APP_DRAWER and Select maps to SETTINGS_DRAWER in mapper and dispatch helper`() {
        assertEquals(GamepadAction.APP_DRAWER, GamepadKeyMapper.mapKeyDown(KeyEvent.KEYCODE_BUTTON_THUMBL, false))
        assertEquals(GamepadAction.SETTINGS_DRAWER, GamepadKeyMapper.mapKeyDown(KeyEvent.KEYCODE_BUTTON_SELECT, false))

        assertEquals(
            KeyDispatchDecision.EmitAndConsume(GamepadAction.APP_DRAWER, shouldEmit = true),
            KeyDispatchHelper.decide(KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.ACTION_DOWN, 0, false),
        )
        assertEquals(
            KeyDispatchDecision.EmitAndConsume(GamepadAction.SETTINGS_DRAWER, shouldEmit = true),
            KeyDispatchHelper.decide(KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.ACTION_DOWN, 0, false),
        )
    }

    @Test
    fun `HintBarAnchors globalRight displays swapped L3 Apps and Select Settings labels`() {
        val hintsByButton = HintBarAnchors.globalRight.associateBy { it.button }
        val l3Hint = hintsByButton.getValue("L3")
        val selectHint = hintsByButton.getValue("Select")

        assertEquals("Apps", l3Hint.label)
        assertEquals(GamepadAction.APP_DRAWER, l3Hint.action)
        assertEquals("Settings", selectHint.label)
        assertEquals(GamepadAction.SETTINGS_DRAWER, selectHint.action)
    }

    @Test
    fun `resolveSystemBackAction returns NAVIGATE_BACK when modal or detail sheet is open even with physical gamepad`() {
        assertEquals(
            SystemBackAction.NAVIGATE_BACK,
            resolveSystemBackAction(
                isXrAnchorActive = true,
                hasPhysicalGamepad = true,
                hasOpenModal = true,
            ),
        )
        assertEquals(
            SystemBackAction.RECENTER_XR_ANCHOR,
            resolveSystemBackAction(
                isXrAnchorActive = true,
                hasPhysicalGamepad = true,
                hasOpenModal = false,
            ),
        )
    }
}
