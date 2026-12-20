package dev.odindeck.launcher.ui.jellyfin

import dev.odindeck.launcher.ui.input.shouldRecoverOverlayFocus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev85PlayerAndTrackPickerFocusTest {
    @Test
    fun `shouldAcquirePlayerFocusOnLaunch recovers whenever player lacks focus and modal is closed`() {
        assertTrue(shouldAcquirePlayerFocusOnLaunch(showTrackPicker = false, playerHasFocus = false))
        assertFalse(shouldAcquirePlayerFocusOnLaunch(showTrackPicker = false, playerHasFocus = true))
        assertFalse(shouldAcquirePlayerFocusOnLaunch(showTrackPicker = true, playerHasFocus = false))
        assertFalse(shouldAcquirePlayerFocusOnLaunch(showTrackPicker = true, playerHasFocus = true))
    }

    @Test
    fun `resolveTrackPickerInitialTargetKey prioritizes selected audio then first audio then subtitles then done`() {
        val audio0 = PlayerTrackItem(id = "a0", groupIndex = 0, trackIndex = 0, label = "English", isSelected = false)
        val audio1 = PlayerTrackItem(id = "a1", groupIndex = 0, trackIndex = 1, label = "Japanese", isSelected = true)
        val sub0 = PlayerTrackItem(id = "s0", groupIndex = 1, trackIndex = 0, label = "English", isSelected = false)
        val sub1 = PlayerTrackItem(id = "s1", groupIndex = 1, trackIndex = 1, label = "Spanish", isSelected = true)

        assertEquals(
            "audio_1",
            resolveTrackPickerInitialTargetKey(listOf(audio0, audio1), listOf(sub0, sub1), subtitlesDisabled = false),
        )
        assertEquals(
            "audio_0",
            resolveTrackPickerInitialTargetKey(listOf(audio0), listOf(sub0, sub1), subtitlesDisabled = true),
        )
        assertEquals(
            "subtitle_off",
            resolveTrackPickerInitialTargetKey(emptyList(), listOf(sub0, sub1), subtitlesDisabled = true),
        )
        assertEquals(
            "subtitle_1",
            resolveTrackPickerInitialTargetKey(emptyList(), listOf(sub0, sub1), subtitlesDisabled = false),
        )
        assertEquals(
            "done",
            resolveTrackPickerInitialTargetKey(emptyList(), listOf(sub0), subtitlesDisabled = false),
        )
    }

    @Test
    fun `track picker overlay recovers focus on D-pad epoch only when modal does not hold focus`() {
        assertTrue(
            shouldRecoverOverlayFocus(
                isVisible = true,
                isActiveLayer = true,
                recoveryEpoch = 1,
                layerHasFocus = false,
            ),
        )
        assertFalse(
            shouldRecoverOverlayFocus(
                isVisible = true,
                isActiveLayer = true,
                recoveryEpoch = 1,
                layerHasFocus = true,
            ),
        )
        assertFalse(
            shouldRecoverOverlayFocus(
                isVisible = true,
                isActiveLayer = true,
                recoveryEpoch = 0,
                layerHasFocus = false,
            ),
        )
    }
}
