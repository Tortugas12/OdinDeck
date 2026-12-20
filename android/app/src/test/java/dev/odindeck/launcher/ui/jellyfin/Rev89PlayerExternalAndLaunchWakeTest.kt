package dev.odindeck.launcher.ui.jellyfin

import android.view.KeyEvent
import dev.odindeck.launcher.ui.input.KeyDispatchDecision
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev89PlayerExternalAndLaunchWakeTest {
    @Test
    fun `resolveMediaPlayerFallbackKeyCode shares exact gating between MainActivity and ExternalMainActivity`() {
        // Player closed -> never emit
        assertNull(
            resolveMediaPlayerFallbackKeyCode(
                isMediaPlayerOpen = false,
                eventAction = KeyEvent.ACTION_DOWN,
                repeatCount = 0,
                eventKeyCode = KeyEvent.KEYCODE_DPAD_DOWN,
                decision = KeyDispatchDecision.PassThrough,
            ),
        )
        // ACTION_UP or repeated key -> never emit
        assertNull(
            resolveMediaPlayerFallbackKeyCode(
                isMediaPlayerOpen = true,
                eventAction = KeyEvent.ACTION_UP,
                repeatCount = 0,
                eventKeyCode = KeyEvent.KEYCODE_DPAD_DOWN,
                decision = KeyDispatchDecision.PassThrough,
            ),
        )
        assertNull(
            resolveMediaPlayerFallbackKeyCode(
                isMediaPlayerOpen = true,
                eventAction = KeyEvent.ACTION_DOWN,
                repeatCount = 1,
                eventKeyCode = KeyEvent.KEYCODE_DPAD_DOWN,
                decision = KeyDispatchDecision.PassThrough,
            ),
        )
        // Confirm button remapped -> emits KEYCODE_DPAD_CENTER
        assertEquals(
            KeyEvent.KEYCODE_DPAD_CENTER,
            resolveMediaPlayerFallbackKeyCode(
                isMediaPlayerOpen = true,
                eventAction = KeyEvent.ACTION_DOWN,
                repeatCount = 0,
                eventKeyCode = KeyEvent.KEYCODE_BUTTON_A,
                decision = KeyDispatchDecision.RemapToDpadCenter,
            ),
        )
        // All 4 D-pad keys emit directly
        assertEquals(
            KeyEvent.KEYCODE_DPAD_LEFT,
            resolveMediaPlayerFallbackKeyCode(
                isMediaPlayerOpen = true,
                eventAction = KeyEvent.ACTION_DOWN,
                repeatCount = 0,
                eventKeyCode = KeyEvent.KEYCODE_DPAD_LEFT,
                decision = KeyDispatchDecision.PassThrough,
            ),
        )
        // Non-fallback key (B / Back) -> null
        assertNull(
            resolveMediaPlayerFallbackKeyCode(
                isMediaPlayerOpen = true,
                eventAction = KeyEvent.ACTION_DOWN,
                repeatCount = 0,
                eventKeyCode = KeyEvent.KEYCODE_BUTTON_B,
                decision = KeyDispatchDecision.PassThrough,
            ),
        )
    }

    @Test
    fun `resolveMediaPlayerTrigger returns L2 and R2 only while player is active`() {
        assertNull(resolveMediaPlayerTrigger(isMediaPlayerOpen = false, keyCode = KeyEvent.KEYCODE_BUTTON_L2))
        assertNull(resolveMediaPlayerTrigger(isMediaPlayerOpen = false, keyCode = KeyEvent.KEYCODE_BUTTON_R2))
        assertEquals(
            PlayerTrigger.L2,
            resolveMediaPlayerTrigger(isMediaPlayerOpen = true, keyCode = KeyEvent.KEYCODE_BUTTON_L2),
        )
        assertEquals(
            PlayerTrigger.R2,
            resolveMediaPlayerTrigger(isMediaPlayerOpen = true, keyCode = KeyEvent.KEYCODE_BUTTON_R2),
        )
        assertNull(resolveMediaPlayerTrigger(isMediaPlayerOpen = true, keyCode = KeyEvent.KEYCODE_BUTTON_L1))
    }

    @Test
    fun `shouldBumpWakeEpochOnHudFocusPulse triggers strictly when HUD is visible, unfocused, and track picker is closed`() {
        assertTrue(shouldBumpWakeEpochOnHudFocusPulse(hudVisible = true, showTrackPicker = false, playerHasFocus = false))
        assertFalse(shouldBumpWakeEpochOnHudFocusPulse(hudVisible = false, showTrackPicker = false, playerHasFocus = false))
        assertFalse(shouldBumpWakeEpochOnHudFocusPulse(hudVisible = true, showTrackPicker = true, playerHasFocus = false))
        assertFalse(shouldBumpWakeEpochOnHudFocusPulse(hudVisible = true, showTrackPicker = false, playerHasFocus = true))
    }
}
