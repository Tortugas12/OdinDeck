package dev.odindeck.launcher

import dev.odindeck.launcher.ui.components.ConsoleOskReducer
import dev.odindeck.launcher.ui.components.OskMode
import dev.odindeck.launcher.ui.components.OskState
import dev.odindeck.launcher.ui.components.shouldAutoOpenGamepadOsk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConsoleVirtualKeyboardTest {
    @Test
    fun `smart auto-mode opens OSK in 3D SBS or gamepad mode and uses touch IME on 2D tap`() {
        assertTrue(shouldAutoOpenGamepadOsk(sbsStereoActive = true, isTouchMode = true))
        assertTrue(shouldAutoOpenGamepadOsk(sbsStereoActive = true, isTouchMode = false))
        assertTrue(shouldAutoOpenGamepadOsk(sbsStereoActive = false, isTouchMode = false))
        assertFalse(shouldAutoOpenGamepadOsk(sbsStereoActive = false, isTouchMode = true))
    }

    @Test
    fun `OSK reducer handles insert, shift, cursor movement, space, backspace, symbols and clear`() {
        var state = OskState()
        state = ConsoleOskReducer.toggleShift(state)
        assertTrue(state.shift)
        val upperRows = ConsoleOskReducer.rowsFor(state.mode, state.shift)
        assertEquals("Q", upperRows[1][0])

        state = ConsoleOskReducer.insertText(state, "Z")
        assertEquals("Z", state.text)
        assertFalse(state.shift)

        state = ConsoleOskReducer.insertText(state, "elda")
        state = ConsoleOskReducer.insertSpace(state)
        state = ConsoleOskReducer.insertText(state, "2")
        assertEquals("Zelda 2", state.text)
        assertEquals(7, state.cursor)

        state = ConsoleOskReducer.moveCursor(state, -2)
        assertEquals(5, state.cursor)
        state = ConsoleOskReducer.backspace(state)
        assertEquals("Zeld 2", state.text)

        state = ConsoleOskReducer.toggleMode(state)
        assertEquals(OskMode.SYMBOLS, state.mode)
        assertTrue(ConsoleOskReducer.rowsFor(state.mode, state.shift).flatten().contains("https://"))

        state = ConsoleOskReducer.clear(state)
        assertEquals("", state.text)
        assertEquals(0, state.cursor)
    }
}
