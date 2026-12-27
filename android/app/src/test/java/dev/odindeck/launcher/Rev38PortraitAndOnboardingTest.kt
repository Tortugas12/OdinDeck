package dev.odindeck.launcher

import dev.odindeck.launcher.ui.components.isCompactPortraitWidth
import dev.odindeck.launcher.ui.components.resolveEffectiveGridColumns
import dev.odindeck.launcher.ui.onboarding.OnboardingChecklistStatus
import dev.odindeck.launcher.ui.settings.SettingsBackOutcome
import dev.odindeck.launcher.ui.settings.SettingsFocusReducer
import dev.odindeck.launcher.ui.settings.SettingsFocusZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Rev38PortraitAndOnboardingTest {
    @Test
    fun `isCompactPortraitWidth matches phones in portrait and rejects landscape and tablets`() {
        assertTrue(isCompactPortraitWidth(screenWidthDp = 360, screenHeightDp = 800))
        assertTrue(isCompactPortraitWidth(screenWidthDp = 412, screenHeightDp = 915))
        assertTrue(isCompactPortraitWidth(screenWidthDp = 599, screenHeightDp = 900))

        assertFalse(isCompactPortraitWidth(screenWidthDp = 800, screenHeightDp = 360))
        assertFalse(isCompactPortraitWidth(screenWidthDp = 960, screenHeightDp = 540))
        assertFalse(isCompactPortraitWidth(screenWidthDp = 1280, screenHeightDp = 720))
        assertFalse(isCompactPortraitWidth(screenWidthDp = 720, screenHeightDp = 1024))
    }

    @Test
    fun `resolveEffectiveGridColumns clamps portrait grids and preserves landscape grids`() {
        // Portrait games: 2-3 columns (3 when >= DEFAULT_GRID_COLUMNS = 6)
        assertEquals(2, resolveEffectiveGridColumns(gridColumns = 4, isSystemsScreen = false, isCompactPortrait = true))
        assertEquals(2, resolveEffectiveGridColumns(gridColumns = 5, isSystemsScreen = false, isCompactPortrait = true))
        assertEquals(3, resolveEffectiveGridColumns(gridColumns = 6, isSystemsScreen = false, isCompactPortrait = true))
        assertEquals(3, resolveEffectiveGridColumns(gridColumns = 8, isSystemsScreen = false, isCompactPortrait = true))

        // Portrait systems: 2 columns
        assertEquals(2, resolveEffectiveGridColumns(gridColumns = 4, isSystemsScreen = true, isCompactPortrait = true))
        assertEquals(2, resolveEffectiveGridColumns(gridColumns = 6, isSystemsScreen = true, isCompactPortrait = true))

        // Landscape games: 4-8 columns preserved
        assertEquals(4, resolveEffectiveGridColumns(gridColumns = 4, isSystemsScreen = false, isCompactPortrait = false))
        assertEquals(8, resolveEffectiveGridColumns(gridColumns = 8, isSystemsScreen = false, isCompactPortrait = false))

        // Landscape systems: 4-6 columns preserved
        assertEquals(4, resolveEffectiveGridColumns(gridColumns = 4, isSystemsScreen = true, isCompactPortrait = false))
        assertEquals(6, resolveEffectiveGridColumns(gridColumns = 8, isSystemsScreen = true, isCompactPortrait = false))
    }

    @Test
    fun `OnboardingChecklistStatus tracks completedStepsCount and canScanLocalRoms accurately`() {
        val empty = OnboardingChecklistStatus()
        assertEquals(0, empty.completedStepsCount)
        assertFalse(empty.canScanLocalRoms)

        val folderPicked =
            OnboardingChecklistStatus(
                hasRomFolder = true,
                selectedRomFolder = "ROMs",
            )
        assertEquals(1, folderPicked.completedStepsCount)
        assertTrue(folderPicked.canScanLocalRoms)

        val scanning = folderPicked.copy(isScanningLocalRoms = true)
        assertEquals(1, scanning.completedStepsCount)
        assertFalse(scanning.canScanLocalRoms)

        val fullyConfigured =
            OnboardingChecklistStatus(
                isDefaultHome = true,
                hasRomFolder = true,
                selectedRomFolder = "ROMs",
                isServerPaired = true,
                serverSummary = "RomM connected",
                isScanningLocalRoms = false,
                localGamesCount = 42,
            )
        assertEquals(3, fullyConfigured.completedStepsCount)
        assertTrue(fullyConfigured.canScanLocalRoms)
    }

    @Test
    fun `SettingsFocusReducer portrait flow navigates rail to detail and back to rail then exit`() {
        val initial = SettingsFocusReducer.initial()
        assertEquals(SettingsFocusZone.CATEGORY_RAIL, initial.zone)

        val detail = SettingsFocusReducer.onCategoryActivated(initial, "APPEARANCE")
        assertEquals(SettingsFocusZone.DETAIL_PANE, detail.zone)
        assertEquals("APPEARANCE", detail.selectedCategoryName)

        val backToRail = SettingsFocusReducer.onBack(detail)
        assertEquals(SettingsBackOutcome.RETURNED_TO_CATEGORY_RAIL, backToRail.outcome)
        assertEquals(SettingsFocusZone.CATEGORY_RAIL, backToRail.state.zone)

        val exitSettings = SettingsFocusReducer.onBack(backToRail.state)
        assertEquals(SettingsBackOutcome.EXIT_SETTINGS, exitSettings.outcome)
    }
}
