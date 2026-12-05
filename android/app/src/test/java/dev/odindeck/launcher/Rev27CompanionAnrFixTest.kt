package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.CompanionDisplayState
import dev.odindeck.launcher.core.display.RESUME_REFOCUS_FOLLOWUP_DELAY_MS
import dev.odindeck.launcher.core.display.buildRootDisplayFocusCommand
import dev.odindeck.launcher.core.display.shouldRefocusExternalGameOnHostResume
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.theme.LauncherPreferences
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev27CompanionAnrFixTest {
    private val sampleGame =
        GameItem(
            id = "ps2_1",
            title = "Gran Turismo 4",
            sortTitle = "Gran Turismo 4",
            platformId = "ps2",
            platformSlug = "ps2",
            sourceType = SourceType.LOCAL,
            remoteId = "",
            isInstalled = true,
        )

    @Test
    fun `shouldRefocusExternalGameOnHostResume returns true only when external game and package are active`() {
        val activeState =
            CompanionDisplayState(
                activeExternalDisplayId = 15,
                activeGame = sampleGame,
                activeEmulatorPackage = "com.armsx2",
            )
        assertTrue(shouldRefocusExternalGameOnHostResume(activeState))
        assertFalse(shouldRefocusExternalGameOnHostResume(activeState.copy(activeEmulatorPackage = null)))
        assertFalse(shouldRefocusExternalGameOnHostResume(activeState.copy(activeExternalDisplayId = null)))
        assertFalse(shouldRefocusExternalGameOnHostResume(activeState.copy(activeGame = null)))
        assertEquals(200L, RESUME_REFOCUS_FOLLOWUP_DELAY_MS)
    }

    @Test
    fun `buildRootDisplayFocusCommand uses click-free bottom-center DOWN and CANCEL`() {
        assertEquals(
            "input -d 15 motionevent DOWN 960 1199 && input -d 15 motionevent CANCEL 960 1199",
            buildRootDisplayFocusCommand(15, 1920, 1200),
        )
        assertEquals(
            "input -d 2 motionevent DOWN 1920 2159 && input -d 2 motionevent CANCEL 1920 2159",
            buildRootDisplayFocusCommand(2, 3840, 2160),
        )
        assertEquals(350, LauncherPreferences().companionAutoRefocusDelayMs)
    }
}
