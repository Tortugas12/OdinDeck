package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.OUTSIDE_TOUCH_REFOCUS_DEBOUNCE_MS
import dev.odindeck.launcher.core.display.buildRootDisplayFocusCommand
import dev.odindeck.launcher.core.display.shouldShowExternalMainPresentation
import dev.odindeck.launcher.data.theme.LauncherPreferences
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev26CompanionDisplayFocusTest {
    @Test
    fun `buildRootDisplayFocusCommand targets non-negative display ids including Thor Pro display 0`() {
        assertEquals(
            "input -d 13 motionevent DOWN 960 1079 && input -d 13 motionevent CANCEL 960 1079",
            buildRootDisplayFocusCommand(13),
        )
        assertEquals(
            "input -d 0 motionevent DOWN 960 1079 && input -d 0 motionevent CANCEL 960 1079",
            buildRootDisplayFocusCommand(0),
        )
        assertNull(buildRootDisplayFocusCommand(-1))
    }

    @Test
    fun `shouldShowExternalMainPresentation stays false while a companion app is active`() {
        assertTrue(
            shouldShowExternalMainPresentation(
                externalDisplayId = 13,
                autoRouteEnabled = true,
                hasActiveGame = false,
                hasActiveCompanionApp = false,
            ),
        )
        assertFalse(
            shouldShowExternalMainPresentation(
                externalDisplayId = 13,
                autoRouteEnabled = true,
                hasActiveGame = false,
                hasActiveCompanionApp = true,
            ),
        )
        assertFalse(
            shouldShowExternalMainPresentation(
                externalDisplayId = 13,
                autoRouteEnabled = true,
                hasActiveGame = true,
                hasActiveCompanionApp = false,
            ),
        )
    }

    @Test
    fun `companionAutoRefocusGame defaults to false with 350ms debounce`() {
        assertFalse(LauncherPreferences().companionAutoRefocusGame)
        assertEquals(350L, OUTSIDE_TOUCH_REFOCUS_DEBOUNCE_MS)
    }
}
