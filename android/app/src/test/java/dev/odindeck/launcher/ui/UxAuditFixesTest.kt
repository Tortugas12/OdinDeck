package dev.odindeck.launcher.ui

import dev.odindeck.launcher.core.storage.SaveAccessTier
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.settings.SettingsFocusReducer
import dev.odindeck.launcher.ui.settings.SettingsFocusState
import dev.odindeck.launcher.ui.settings.SettingsFocusZone
import dev.odindeck.launcher.ui.settings.formatSaveAccessTierLabel
import dev.odindeck.launcher.ui.stats.formatStatsDashboardSubtitle
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UxAuditFixesTest {
    @Test
    fun `syncSettingsFocus preserves detail pane activation when selectSettingsSection runs after onCategoryActivated`() {
        val home = ConsoleNavReducer.initial(onboardingCompleted = true, defaultStartupTab = "HOME")
        val settingsOpen = ConsoleNavReducer.openSettings(home, ConsoleNavState.SECTION_STORAGE)

        // Case 1: Activating the currently selected category (DPAD_RIGHT / BUTTON_A on STORAGE)
        val activatedSame = SettingsFocusReducer.onCategoryActivated(SettingsFocusReducer.initial("STORAGE"), "STORAGE")
        val navSame = ConsoleNavReducer.selectSettingsSection(settingsOpen, "STORAGE")
        val syncedSame = HostNavCoordinator.syncSettingsFocus(settingsOpen, navSame, activatedSame)
        assertEquals(SettingsFocusZone.DETAIL_PANE, syncedSame.zone)
        assertEquals("STORAGE", syncedSame.selectedCategoryName)
        assertTrue(syncedSame.focusFirstDetailControl)

        // Case 2: Activating a different category (touch tap on EMULATORS while STORAGE was selected)
        val activatedOther = SettingsFocusReducer.onCategoryActivated(SettingsFocusReducer.initial("STORAGE"), "EMULATORS")
        val navOther = ConsoleNavReducer.selectSettingsSection(settingsOpen, "EMULATORS")
        val syncedOther = HostNavCoordinator.syncSettingsFocus(settingsOpen, navOther, activatedOther)
        assertEquals(SettingsFocusZone.DETAIL_PANE, syncedOther.zone)
        assertEquals("EMULATORS", syncedOther.selectedCategoryName)
        assertTrue(syncedOther.focusFirstDetailControl)

        // Case 3: Cycling section via L1/R1 while on rail keeps rail zone and updates category
        val railState = SettingsFocusReducer.initial("STORAGE")
        val navCycled = ConsoleNavReducer.selectSettingsSection(settingsOpen, "APPEARANCE")
        val syncedCycled = HostNavCoordinator.syncSettingsFocus(settingsOpen, navCycled, railState)
        assertEquals(SettingsFocusZone.CATEGORY_RAIL, syncedCycled.zone)
        assertEquals("APPEARANCE", syncedCycled.selectedCategoryName)
        assertFalse(syncedCycled.focusFirstDetailControl)
    }

    @Test
    fun `formatStatsDashboardSubtitle omits redundant played suffix when playtime is zero`() {
        assertEquals("0 games tracked • No playtime yet", formatStatsDashboardSubtitle(0, 0L))
        assertEquals("12 games tracked • No playtime yet", formatStatsDashboardSubtitle(12, 0L))
        assertEquals("5 games tracked • 1h 30m played", formatStatsDashboardSubtitle(5, 5_400L))
    }

    @Test
    fun `resolveHintBarLayout handles StatsDashboard, empty and non-empty Downloads, BIOS, and Home label`() {
        val home = ConsoleNavReducer.initial(onboardingCompleted = true, defaultStartupTab = "HOME")
        val railFocus = SettingsFocusState(zone = SettingsFocusZone.CATEGORY_RAIL)

        // Stats Dashboard shows Back and Select, omits L1/R1 Tabs and X Quick Actions
        val statsNav = ConsoleNavReducer.openStatsDashboard(home)
        val statsLayout = resolveHintBarLayout(statsNav, railFocus, null)
        assertEquals(listOf("BACK"), statsLayout.leftPinned.map { it.button })
        assertEquals(GamepadAction.BACK, statsLayout.leftPinned.single().action)
        assertEquals(listOf("CONFIRM"), statsLayout.contextual.map { it.button })
        assertTrue(statsLayout.allHints.none { it.button == "L1" || it.button == "X" })

        // Empty Downloads suppresses A Select and X Quick Actions
        val downloadsNav = ConsoleNavReducer.selectTab(home, ConsoleTab.DOWNLOADS)
        val emptyDownloadsLayout = resolveHintBarLayout(downloadsNav, railFocus, null, hasDownloads = false)
        assertTrue(emptyDownloadsLayout.contextual.isEmpty())
        assertTrue(emptyDownloadsLayout.allHints.none { it.button == "CONFIRM" || it.button == "X" })

        // Non-empty Downloads shows A Select but no X Quick Actions
        val populatedDownloadsLayout = resolveHintBarLayout(downloadsNav, railFocus, null, hasDownloads = true)
        assertEquals(listOf("CONFIRM"), populatedDownloadsLayout.contextual.map { it.button })
        assertTrue(populatedDownloadsLayout.allHints.none { it.button == "X" })

        // BIOS shows A Select but no X Quick Actions
        val biosNav = ConsoleNavReducer.selectTab(home, ConsoleTab.BIOS)
        val biosLayout = resolveHintBarLayout(biosNav, railFocus, null)
        assertEquals(listOf("CONFIRM"), biosLayout.contextual.map { it.button })
        assertTrue(biosLayout.allHints.none { it.button == "X" })

        // Home keycap uses distinct non-duplicated label
        val homeHint = HintBarAnchors.globalRight.first { it.button == "Home" }
        assertEquals("Dashboard", homeHint.label)
        assertEquals(GamepadAction.GO_HOME, homeHint.action)
    }

    @Test
    fun `formatSaveAccessTierLabel maps every SaveAccessTier to a human-readable label`() {
        assertEquals("Direct Storage (POSIX)", formatSaveAccessTierLabel(SaveAccessTier.DIRECT_POSIX))
        assertEquals("Root (libsu)", formatSaveAccessTierLabel(SaveAccessTier.ROOT_LIBSU))
        assertEquals("Shizuku", formatSaveAccessTierLabel(SaveAccessTier.SHIZUKU))
        assertEquals("Unavailable (Locked)", formatSaveAccessTierLabel(SaveAccessTier.LOCKED_UNAVAILABLE))
    }
}
