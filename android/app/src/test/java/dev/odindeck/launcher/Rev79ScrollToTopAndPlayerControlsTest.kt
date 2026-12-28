package dev.odindeck.launcher

import android.view.KeyEvent
import dev.odindeck.launcher.ui.downloads.PaginationButton
import dev.odindeck.launcher.ui.downloads.PaginationFocusTarget
import dev.odindeck.launcher.ui.downloads.resolvePaginationFocusTarget
import dev.odindeck.launcher.ui.input.shouldScrollToHeaderOnUp
import dev.odindeck.launcher.ui.input.shouldScrollToTopOnFocus
import dev.odindeck.launcher.ui.jellyfin.AnalogTriggerHysteresis
import dev.odindeck.launcher.ui.jellyfin.DirectSeekKeyAction
import dev.odindeck.launcher.ui.jellyfin.JellyfinPlayerLogic
import dev.odindeck.launcher.ui.jellyfin.PlayerTrigger
import dev.odindeck.launcher.ui.jellyfin.PlayerTriggerEvent
import dev.odindeck.launcher.ui.jellyfin.TRIGGER_SCRUB_REPEAT_MS
import dev.odindeck.launcher.ui.jellyfin.TRIGGER_SCRUB_STEP_MS
import dev.odindeck.launcher.ui.jellyfin.TriggerScrubState
import dev.odindeck.launcher.ui.jellyfin.resolveHiddenHudKeyAction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev79ScrollToTopAndPlayerControlsTest {
    @Test
    fun `player skip constants are symmetric 30 seconds and scrub constants are configured`() {
        assertEquals(-30_000L, JellyfinPlayerLogic.SEEK_BACKWARD_MS)
        assertEquals(30_000L, JellyfinPlayerLogic.SEEK_FORWARD_MS)
        assertEquals(10_000L, TRIGGER_SCRUB_STEP_MS)
        assertEquals(250L, TRIGGER_SCRUB_REPEAT_MS)
    }

    @Test
    fun `hidden HUD routes all dpad directions to SHOW_HUD without seeking and confirm to TOGGLE_PLAY_PAUSE`() {
        listOf(
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
        ).forEach { keyCode ->
            assertEquals(DirectSeekKeyAction.SHOW_HUD, resolveHiddenHudKeyAction(keyCode, isDown = true, repeatCount = 0))
            assertEquals(DirectSeekKeyAction.PASS_THROUGH, resolveHiddenHudKeyAction(keyCode, isDown = true, repeatCount = 1))
            assertEquals(DirectSeekKeyAction.PASS_THROUGH, resolveHiddenHudKeyAction(keyCode, isDown = false, repeatCount = 0))
        }
        listOf(
            KeyEvent.KEYCODE_BUTTON_A,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
        ).forEach { keyCode ->
            assertEquals(DirectSeekKeyAction.TOGGLE_PLAY_PAUSE, resolveHiddenHudKeyAction(keyCode, isDown = true, repeatCount = 0))
            assertEquals(DirectSeekKeyAction.PASS_THROUGH, resolveHiddenHudKeyAction(keyCode, isDown = true, repeatCount = 1))
        }
    }

    @Test
    fun `analog trigger hysteresis enforces 0_5 press and 0_25 release thresholds with dead zone`() {
        val h = AnalogTriggerHysteresis()
        assertFalse(h.isPressed)
        assertNull(h.update(0.0f))
        assertNull(h.update(0.49f))
        assertNull(h.update(0.50f))
        assertFalse(h.isPressed)

        assertEquals(true, h.update(0.51f))
        assertTrue(h.isPressed)
        assertNull(h.update(0.8f))
        assertNull(h.update(0.35f))
        assertNull(h.update(0.25f))
        assertTrue(h.isPressed)

        assertEquals(false, h.update(0.24f))
        assertFalse(h.isPressed)

        assertEquals(true, h.update(0.9f))
        h.reset()
        assertFalse(h.isPressed)
    }

    @Test
    fun `TriggerScrubState deduplicates digital and analog trigger pulls cleanly`() {
        val state = TriggerScrubState()
        assertEquals(PlayerTrigger.R2, state.onEvent(PlayerTriggerEvent(PlayerTrigger.R2, isPressed = true, isAnalog = false)))
        assertTrue(state.isR2Held)

        // Analog crossing 0.5f on same trigger stays R2 without clearing or toggling
        assertEquals(PlayerTrigger.R2, state.onEvent(PlayerTriggerEvent(PlayerTrigger.R2, isPressed = true, isAnalog = true)))
        // Releasing digital while analog is still held keeps R2 scrubbing
        assertEquals(PlayerTrigger.R2, state.onEvent(PlayerTriggerEvent(PlayerTrigger.R2, isPressed = false, isAnalog = false)))
        // Releasing analog stops scrubbing
        assertNull(state.onEvent(PlayerTriggerEvent(PlayerTrigger.R2, isPressed = false, isAnalog = true)))
        assertFalse(state.isR2Held)

        // Holding both sides falls back to the remaining held side when one releases
        assertEquals(PlayerTrigger.L2, state.onEvent(PlayerTriggerEvent(PlayerTrigger.L2, isPressed = true, isAnalog = true)))
        assertEquals(PlayerTrigger.R2, state.onEvent(PlayerTriggerEvent(PlayerTrigger.R2, isPressed = true, isAnalog = false)))
        assertEquals(PlayerTrigger.L2, state.onEvent(PlayerTriggerEvent(PlayerTrigger.R2, isPressed = false, isAnalog = false)))
        state.reset()
        assertFalse(state.isL2Held)
        assertFalse(state.isR2Held)
    }

    @Test
    fun `shouldScrollToHeaderOnUp intercepts only when scrolled past item 0 offset 0`() {
        assertFalse(shouldScrollToHeaderOnUp(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 0))
        assertTrue(shouldScrollToHeaderOnUp(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 1))
        assertTrue(shouldScrollToHeaderOnUp(firstVisibleItemIndex = 1, firstVisibleItemScrollOffset = 0))
        assertTrue(shouldScrollToHeaderOnUp(firstVisibleItemIndex = 4, firstVisibleItemScrollOffset = 120))
    }

    @Test
    fun `shouldScrollToTopOnFocus triggers only when focused and scrolled past item 0 offset 0`() {
        assertFalse(shouldScrollToTopOnFocus(hasFocus = false, firstVisibleItemIndex = 2, firstVisibleItemScrollOffset = 50))
        assertFalse(shouldScrollToTopOnFocus(hasFocus = true, firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 0))
        assertTrue(shouldScrollToTopOnFocus(hasFocus = true, firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 1))
        assertTrue(shouldScrollToTopOnFocus(hasFocus = true, firstVisibleItemIndex = 1, firstVisibleItemScrollOffset = 0))
    }

    @Test
    fun `resolvePaginationFocusTarget keeps focus on enabled button or falls back cleanly`() {
        // Middle page keeps focus on clicked button
        assertEquals(PaginationFocusTarget.PREV, resolvePaginationFocusTarget(PaginationButton.PREV, page = 3, totalPages = 5))
        assertEquals(PaginationFocusTarget.NEXT, resolvePaginationFocusTarget(PaginationButton.NEXT, page = 3, totalPages = 5))

        // Reaching page 1 shifts PREV -> NEXT
        assertEquals(PaginationFocusTarget.NEXT, resolvePaginationFocusTarget(PaginationButton.PREV, page = 1, totalPages = 5))
        // Reaching last page shifts NEXT -> PREV
        assertEquals(PaginationFocusTarget.PREV, resolvePaginationFocusTarget(PaginationButton.NEXT, page = 5, totalPages = 5))

        // Error/empty reset (totalPages <= 1) falls back to FILTER
        assertEquals(PaginationFocusTarget.FILTER, resolvePaginationFocusTarget(PaginationButton.PREV, page = 1, totalPages = 1))
        assertEquals(PaginationFocusTarget.FILTER, resolvePaginationFocusTarget(PaginationButton.NEXT, page = 1, totalPages = 0))
    }
}
