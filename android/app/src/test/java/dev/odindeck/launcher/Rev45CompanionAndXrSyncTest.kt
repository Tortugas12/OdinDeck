package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.display.reconcileSession3dSbsActive
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.ui.companion.browsingCompanionLabelsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Rev45CompanionAndXrSyncTest {
    @Test
    fun `reconcileSession3dSbsActive clears 3D on physical exit to 2D external display`() {
        assertFalse(
            reconcileSession3dSbsActive(
                plugin3dSbsActive = true,
                hasExternalDisplay = true,
                isExternalDisplaySbsWide = false,
            ),
        )
    }

    @Test
    fun `reconcileSession3dSbsActive stays true when both plugin and external display are 3D SBS`() {
        assertTrue(
            reconcileSession3dSbsActive(
                plugin3dSbsActive = true,
                hasExternalDisplay = true,
                isExternalDisplaySbsWide = true,
            ),
        )
    }

    @Test
    fun `reconcileSession3dSbsActive mirrors plugin state when no external display is active`() {
        assertTrue(
            reconcileSession3dSbsActive(
                plugin3dSbsActive = true,
                hasExternalDisplay = false,
                isExternalDisplaySbsWide = false,
            ),
        )
        assertFalse(
            reconcileSession3dSbsActive(
                plugin3dSbsActive = false,
                hasExternalDisplay = false,
                isExternalDisplaySbsWide = true,
            ),
        )
    }

    @Test
    fun `CompanionSessionBus retains focusedGame across unrelated state updates`() {
        val bus = CompanionSessionBus()
        val game =
            GameItem(
                id = "game-1",
                remoteId = "local:game-1",
                title = "Chrono Trigger",
                sortTitle = "chrono trigger",
                platformId = "snes",
                platformSlug = "snes",
                sourceType = SourceType.LOCAL_ROM,
                isInstalled = true,
            )

        bus.updateFocusedGame(game)
        bus.updateState { it.copy(isDimmed = true, activeExternalDisplayId = 2) }

        assertEquals(game, bus.state.value.focusedGame)
        assertTrue(bus.state.value.isDimmed)
        assertEquals(2, bus.state.value.activeExternalDisplayId)
    }

    @Test
    fun `browsingCompanionLabelsFor preserves XR Beast and standalone Inspector tabs`() {
        assertEquals(listOf("VITURE Beast", "Inspector"), browsingCompanionLabelsFor(hasXrBeast = true))
        assertEquals(listOf("Inspector"), browsingCompanionLabelsFor(hasXrBeast = false))
    }
}
