package dev.odindeck.launcher.ui.input

import android.view.KeyEvent.ACTION_DOWN
import android.view.KeyEvent.ACTION_UP
import android.view.KeyEvent.KEYCODE_BUTTON_B
import android.view.KeyEvent.KEYCODE_BUTTON_X
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpeningDialogGateTest {
    private var time = 0L
    private val gate = OpeningDialogGate { time }

    @Test
    fun `keys are held back until the dialog is ready`() {
        assertFalse(gate.holdsBack(KEYCODE_BUTTON_X, ACTION_DOWN))
        gate.onOpening("dialog")
        // The button that opened the dialog is let go.
        assertFalse(gate.holdsBack(KEYCODE_BUTTON_X, ACTION_UP))
        assertTrue(gate.holdsBack(KEYCODE_BUTTON_B, ACTION_DOWN))
        gate.onReady("dialog")
        // The other half of a held key must not reach the screen on its own.
        assertTrue(gate.holdsBack(KEYCODE_BUTTON_B, ACTION_DOWN, repeatCount = 1))
        assertTrue(gate.holdsBack(KEYCODE_BUTTON_B, ACTION_UP))
        assertFalse(gate.holdsBack(KEYCODE_BUTTON_B, ACTION_DOWN))
        assertFalse(gate.holdsBack(KEYCODE_BUTTON_B, ACTION_UP))
    }

    @Test
    fun `a dialog that never gets the focus does not block the buttons for ever`() {
        gate.onOpening("dialog")
        time = OpeningDialogGate.MAX_WAIT_MS
        assertFalse(gate.holdsBack(KEYCODE_BUTTON_B, ACTION_DOWN))
    }
}
