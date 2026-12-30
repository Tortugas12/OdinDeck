package dev.odindeck.launcher

import dev.odindeck.launcher.ui.components.ConsoleOskController
import dev.odindeck.launcher.ui.components.ConsoleOskReducer
import dev.odindeck.launcher.ui.components.ConsoleOskRequest
import dev.odindeck.launcher.ui.components.OskActionOutcome
import dev.odindeck.launcher.ui.components.OskMode
import dev.odindeck.launcher.ui.components.OskState
import dev.odindeck.launcher.ui.components.applyOskGamepadAction
import dev.odindeck.launcher.ui.components.describeTextField
import dev.odindeck.launcher.ui.components.shouldAutoOpenGamepadOsk
import dev.odindeck.launcher.ui.input.GamepadAction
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

    @Test
    fun `gamepad actions map X backspace, Y space, L1 R1 cursor, L2 shift, R2 symbols, Start submit, Back cancel`() {
        var state = OskState(text = "spider", cursor = 6)

        val (afterX, xOutcome) = applyOskGamepadAction(GamepadAction.QUICK_ACTIONS, state)
        assertEquals(OskActionOutcome.HANDLED, xOutcome)
        assertEquals("spide", afterX.text)
        assertEquals(5, afterX.cursor)
        state = afterX

        val (afterY, yOutcome) = applyOskGamepadAction(GamepadAction.FILTER_BAR, state)
        assertEquals(OskActionOutcome.HANDLED, yOutcome)
        assertEquals("spide ", afterY.text)
        state = afterY

        val (afterL1, _) = applyOskGamepadAction(GamepadAction.PREV_TAB, state)
        assertEquals(5, afterL1.cursor)
        val (afterR1, _) = applyOskGamepadAction(GamepadAction.NEXT_TAB, afterL1)
        assertEquals(6, afterR1.cursor)
        state = afterR1

        val (afterL2, _) = applyOskGamepadAction(GamepadAction.PREV_SUB_TAB, state)
        assertTrue(afterL2.shift)
        val (afterR2, _) = applyOskGamepadAction(GamepadAction.NEXT_SUB_TAB, afterL2)
        assertEquals(OskMode.SYMBOLS, afterR2.mode)
        assertFalse(afterR2.shift)

        assertEquals(OskActionOutcome.SUBMIT, applyOskGamepadAction(GamepadAction.QUICK_MENU, afterR2).second)
        assertEquals(OskActionOutcome.CANCEL, applyOskGamepadAction(GamepadAction.BACK, afterR2).second)
        assertEquals(OskActionOutcome.HANDLED, applyOskGamepadAction(GamepadAction.APP_DRAWER, afterR2).second)
    }

    @Test
    fun `OSK controller preserves original value on same-field reopen and reverts on dismissActive`() {
        val controller = ConsoleOskController()
        var currentText = "initial"
        var cancelled = false
        controller.open(
            ConsoleOskRequest(
                fieldKey = "search",
                initialValue = currentText,
                label = "Search",
                allowSystemImeSwitch = true,
                onValueChange = { currentText = it },
                onSubmit = {},
                onSwitchToSystemIme = {},
                onCancel = { cancelled = true },
            ),
        )
        assertTrue(controller.isOpen)
        currentText = "initial edited"
        controller.open(
            ConsoleOskRequest(
                fieldKey = "search",
                initialValue = currentText,
                label = "Search",
                allowSystemImeSwitch = true,
                onValueChange = { currentText = it },
                onSubmit = {},
                onSwitchToSystemIme = {},
                onCancel = { cancelled = true },
            ),
        )
        assertTrue(controller.dismissActive())
        assertFalse(controller.isOpen)
        assertTrue(cancelled)
        assertEquals("initial", currentText)
    }

    @Test
    fun `text fields describe their label and value, but never a secret`() {
        assertEquals("Username: sam", describeTextField("Username", "sam", isSecret = false))
        assertEquals("Username", describeTextField("Username", "", isSecret = false))
        assertEquals("sam", describeTextField(null, "sam", isSecret = false))
        assertEquals("API Key: hidden, 6 characters", describeTextField("API Key", "abc123", isSecret = true))
        assertEquals("API Key", describeTextField("API Key", "", isSecret = true))
    }
}
