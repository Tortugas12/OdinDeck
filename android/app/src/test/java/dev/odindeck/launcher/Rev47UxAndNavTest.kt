package dev.odindeck.launcher

import dev.odindeck.launcher.ui.BackEffect
import dev.odindeck.launcher.ui.ConsoleNavReducer
import dev.odindeck.launcher.ui.ConsoleNavState
import dev.odindeck.launcher.ui.ConsoleTab
import dev.odindeck.launcher.ui.TabDestination
import dev.odindeck.launcher.ui.components.formatSbsResolutionLabel
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class Rev47UxAndNavTest {
    @Test
    fun `openGpuDriverManager from settings restores originating settings section on back`() {
        val initial =
            ConsoleNavReducer.openSettings(
                state = ConsoleNavState(activeTab = ConsoleTab.HOME),
                section = ConsoleNavState.SECTION_EMULATORS,
            )
        val inDrivers =
            ConsoleNavReducer.openGpuDriverManager(
                state = initial,
                returnToSettingsSection = initial.settingsSection,
            )
        assertNull(inDrivers.settingsSection)
        assertEquals(ConsoleNavState.SECTION_EMULATORS, inDrivers.returnToSettingsSection)
        assertEquals(TabDestination.GpuDriverManager, inDrivers.currentDestination)

        val back = ConsoleNavReducer.onBack(inDrivers, hasModalOpen = false)
        assertEquals(BackEffect.POPPED_SUBSCREEN, back.effect)
        assertEquals(ConsoleNavState.SECTION_EMULATORS, back.state.settingsSection)
        assertNull(back.state.returnToSettingsSection)
    }

    @Test
    fun `openBiosBrowser from settings restores originating settings section on back`() {
        val initial =
            ConsoleNavReducer.openSettings(
                state = ConsoleNavState(activeTab = ConsoleTab.SYSTEMS),
                section = ConsoleNavState.SECTION_STORAGE,
            )
        val inBios =
            ConsoleNavReducer.openBiosBrowser(
                state = initial,
                returnToSettingsSection = initial.settingsSection,
            )
        assertNull(inBios.settingsSection)
        assertEquals(ConsoleNavState.SECTION_STORAGE, inBios.returnToSettingsSection)
        assertEquals(TabDestination.BiosBrowser, inBios.currentDestination)

        val back = ConsoleNavReducer.onBack(inBios, hasModalOpen = false)
        assertEquals(BackEffect.POPPED_SUBSCREEN, back.effect)
        assertEquals(ConsoleNavState.SECTION_STORAGE, back.state.settingsSection)
        assertNull(back.state.returnToSettingsSection)
    }

    @Test
    fun `openGpuDriverManager outside settings leaves settingsSection null on back`() {
        val initial = ConsoleNavState(activeTab = ConsoleTab.HOME)
        val inDrivers = ConsoleNavReducer.openGpuDriverManager(initial)
        assertNull(inDrivers.returnToSettingsSection)

        val back = ConsoleNavReducer.onBack(inDrivers, hasModalOpen = false)
        assertEquals(BackEffect.POPPED_SUBSCREEN, back.effect)
        assertNull(back.state.settingsSection)
    }

    @Test
    fun `formatSbsResolutionLabel formats explicit dimensions and falls back to 3840x1200`() {
        assertEquals("3840×1080", formatSbsResolutionLabel(3840, 1080))
        assertEquals("3840×1200", formatSbsResolutionLabel(3840, 1200))
        assertEquals("3840×1200", formatSbsResolutionLabel(0, 1080))
        assertEquals("3840×1200", formatSbsResolutionLabel(3840, -1))
    }
}
