package dev.odindeck.launcher

import android.view.KeyEvent
import dev.odindeck.launcher.ui.input.isDirectionalNavigationKey
import dev.odindeck.launcher.ui.input.shouldAttemptFocusAcquire
import dev.odindeck.launcher.ui.input.shouldTriggerStageFocusRecovery
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev17ColdStartAndDualScreenFocusTest {
    @Test
    fun `shouldAttemptFocusAcquire waits for window focus and acquires once per epoch`() {
        assertFalse(
            shouldAttemptFocusAcquire(
                acquiredForEpoch = -1,
                currentEpoch = 0,
                enabled = true,
                isWindowFocused = false,
            ),
        )
        assertTrue(
            shouldAttemptFocusAcquire(
                acquiredForEpoch = -1,
                currentEpoch = 0,
                enabled = true,
                isWindowFocused = true,
            ),
        )
        assertFalse(
            shouldAttemptFocusAcquire(
                acquiredForEpoch = 0,
                currentEpoch = 0,
                enabled = true,
                isWindowFocused = true,
            ),
        )
        assertTrue(
            shouldAttemptFocusAcquire(
                acquiredForEpoch = 0,
                currentEpoch = 1,
                enabled = true,
                isWindowFocused = true,
            ),
        )
        assertFalse(
            shouldAttemptFocusAcquire(
                acquiredForEpoch = 0,
                currentEpoch = 1,
                enabled = false,
                isWindowFocused = true,
            ),
        )
    }

    @Test
    fun `shouldTriggerStageFocusRecovery triggers only when stage lacks focus without overlay or external game`() {
        assertTrue(
            shouldTriggerStageFocusRecovery(
                hasOverlayOpen = false,
                mainStageHasFocus = false,
                isInGameOnExternalDisplay = false,
            ),
        )
        assertFalse(
            shouldTriggerStageFocusRecovery(
                hasOverlayOpen = false,
                mainStageHasFocus = true,
                isInGameOnExternalDisplay = false,
            ),
        )
        assertFalse(
            shouldTriggerStageFocusRecovery(
                hasOverlayOpen = true,
                mainStageHasFocus = false,
                isInGameOnExternalDisplay = false,
            ),
        )
        assertFalse(
            shouldTriggerStageFocusRecovery(
                hasOverlayOpen = false,
                mainStageHasFocus = false,
                isInGameOnExternalDisplay = true,
            ),
        )
    }

    @Test
    fun `isDirectionalNavigationKey matches only directional dpad keys`() {
        assertTrue(isDirectionalNavigationKey(KeyEvent.KEYCODE_DPAD_UP))
        assertTrue(isDirectionalNavigationKey(KeyEvent.KEYCODE_DPAD_DOWN))
        assertTrue(isDirectionalNavigationKey(KeyEvent.KEYCODE_DPAD_LEFT))
        assertTrue(isDirectionalNavigationKey(KeyEvent.KEYCODE_DPAD_RIGHT))

        assertFalse(isDirectionalNavigationKey(KeyEvent.KEYCODE_BUTTON_A))
        assertFalse(isDirectionalNavigationKey(KeyEvent.KEYCODE_BUTTON_B))
        assertFalse(isDirectionalNavigationKey(KeyEvent.KEYCODE_BUTTON_L1))
        assertFalse(isDirectionalNavigationKey(KeyEvent.KEYCODE_BUTTON_R1))
        assertFalse(isDirectionalNavigationKey(KeyEvent.KEYCODE_BUTTON_START))
        assertFalse(isDirectionalNavigationKey(KeyEvent.KEYCODE_BUTTON_SELECT))
    }
}
