package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.ClassifiedDisplay
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.display.DisplayDescriptor
import dev.odindeck.launcher.core.display.DisplayInventorySnapshot
import dev.odindeck.launcher.core.display.DisplayRole
import dev.odindeck.launcher.core.display.applyDisconnectedCompanionState
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.components.resolveHintButtonLabel
import dev.odindeck.launcher.ui.components.resolveUltraWideMaxWidthDp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave3AuditFixesTest {
    @Test
    fun `GF-09 resolveHintButtonLabel swaps CONFIRM and BACK glyphs for Nintendo layout`() {
        assertEquals("A", resolveHintButtonLabel("CONFIRM", swapNintendoButtons = false))
        assertEquals("B", resolveHintButtonLabel("BACK", swapNintendoButtons = false))
        assertEquals("B", resolveHintButtonLabel("CONFIRM", swapNintendoButtons = true))
        assertEquals("A", resolveHintButtonLabel("BACK", swapNintendoButtons = true))
    }

    @Test
    fun `UI-12 resolveUltraWideMaxWidthDp centers 32-9 non-SBS displays at 1360dp and skips SBS or 16-9`() {
        assertEquals(1360, resolveUltraWideMaxWidthDp(screenWidthDp = 1920, screenHeightDp = 540, isSbsActive = false))
        assertNull(resolveUltraWideMaxWidthDp(screenWidthDp = 1920, screenHeightDp = 540, isSbsActive = true))
        assertNull(resolveUltraWideMaxWidthDp(screenWidthDp = 960, screenHeightDp = 540, isSbsActive = false))
    }

    @Test
    fun `MD-07 applyDisconnectedCompanionState preserves isDimmed while external display is active`() {
        val bus = CompanionSessionBus()
        bus.updateState { it.copy(isDimmed = true) }
        val ext =
            ClassifiedDisplay(
                DisplayDescriptor(2, "XREAL Air 2", 1920, 1080, 120f, 8, null, true),
                DisplayRole.EXTERNAL_DISPLAY,
            )
        applyDisconnectedCompanionState(
            sessionBus = bus,
            inventory = DisplayInventorySnapshot(displays = listOf(ext), selectedExternal = ext),
            prefs = LauncherPreferences(),
            cachedElevatedReady = false,
        )
        assertTrue("isDimmed should stay preserved while external display is connected", bus.state.value.isDimmed)

        applyDisconnectedCompanionState(
            sessionBus = bus,
            inventory = DisplayInventorySnapshot(displays = emptyList(), selectedExternal = null),
            prefs = LauncherPreferences(),
            cachedElevatedReady = false,
        )
        assertFalse("isDimmed should reset when external display disconnects", bus.state.value.isDimmed)
    }
}
