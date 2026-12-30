package dev.odindeck.launcher

import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.geometry.Offset
import dev.odindeck.launcher.ui.home.spotlightLabel
import dev.odindeck.launcher.ui.motion.highlightAlpha
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HomeSpotlightLabelTest {
    @Test
    fun `a game that is not on the device is never called ready`() {
        assertEquals("NOT DOWNLOADED", spotlightLabel(isInstalled = false, wasPlayed = false))
        assertEquals("NOT DOWNLOADED", spotlightLabel(isInstalled = false, wasPlayed = true))
        assertEquals("QUICK RESUME", spotlightLabel(isInstalled = true, wasPlayed = true))
        assertEquals("READY TO PLAY", spotlightLabel(isInstalled = true, wasPlayed = false))
    }

    @Test
    fun `a press stands out from focus, and an idle item is not lit`() {
        val focus = FocusInteraction.Focus()
        assertEquals(0f, highlightAlpha(emptyList()))
        assertTrue(highlightAlpha(listOf(focus, PressInteraction.Press(Offset.Zero))) > highlightAlpha(listOf(focus)))
    }
}
