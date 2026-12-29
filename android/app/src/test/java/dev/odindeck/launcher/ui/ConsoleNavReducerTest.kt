package dev.odindeck.launcher.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ConsoleNavReducerTest {
    @Test
    fun `6-tab L1 and R1 cycling wraps cleanly and never stacks tabs on each other`() {
        var state = ConsoleNavReducer.initial(onboardingCompleted = true, defaultStartupTab = "HOME")
        val visited = mutableListOf(state.activeTab)

        repeat(ConsoleTab.entries.size) {
            state = ConsoleNavReducer.cycleTab(state, forward = true)
            visited.add(state.activeTab)
            assertEquals(1, state.currentTabStack.size)
            assertEquals(TabDestination.Root(state.activeTab), state.currentDestination)
        }

        assertEquals(
            listOf(
                ConsoleTab.HOME,
                ConsoleTab.ALL_GAMES,
                ConsoleTab.SYSTEMS,
                ConsoleTab.STREAMING,
                ConsoleTab.MEDIA,
                ConsoleTab.DISCOVER,
                ConsoleTab.BIOS,
                ConsoleTab.DOWNLOADS,
                ConsoleTab.HOME,
            ),
            visited,
        )

        // Reverse wrap from HOME -> DOWNLOADS -> BIOS
        state = ConsoleNavReducer.cycleTab(state, forward = false)
        assertEquals(ConsoleTab.DOWNLOADS, state.activeTab)
        state = ConsoleNavReducer.cycleTab(state, forward = false)
        assertEquals(ConsoleTab.BIOS, state.activeTab)
    }

    @Test
    fun `pressing B 6 times from Systems to SystemCatalog to GameDetail stops at Root SYSTEMS and never jumps to Home`() {
        var state = ConsoleNavReducer.initial(onboardingCompleted = true, defaultStartupTab = "HOME")
        // Visit several tabs first to prove zero cross-tab stacking
        state = ConsoleNavReducer.selectTab(state, ConsoleTab.ALL_GAMES)
        state = ConsoleNavReducer.selectTab(state, ConsoleTab.STREAMING)
        state = ConsoleNavReducer.selectTab(state, ConsoleTab.SYSTEMS)
        state = ConsoleNavReducer.openSystemCatalog(state, "romm_ps2")
        state = ConsoleNavReducer.openGameDetail(state, "romm_101")

        assertEquals(ConsoleTab.SYSTEMS, state.activeTab)
        assertEquals(3, state.currentTabStack.size)

        // 1st Back: pops GameDetail -> SystemCatalog("romm_ps2")
        val r1 = ConsoleNavReducer.onBack(state, hasModalOpen = false)
        assertEquals(BackEffect.POPPED_SUBSCREEN, r1.effect)
        assertEquals(TabDestination.SystemCatalog("romm_ps2"), r1.state.currentDestination)

        // 2nd Back: pops SystemCatalog -> Root(SYSTEMS)
        val r2 = ConsoleNavReducer.onBack(r1.state, hasModalOpen = false)
        assertEquals(BackEffect.POPPED_SUBSCREEN, r2.effect)
        assertEquals(TabDestination.Root(ConsoleTab.SYSTEMS), r2.state.currentDestination)

        // 3rd..6th Back: consumed at Root(SYSTEMS), NEVER leaves SYSTEMS or jumps to HOME/ALL_GAMES
        var current = r2.state
        repeat(4) {
            val res = ConsoleNavReducer.onBack(current, hasModalOpen = false)
            assertEquals(BackEffect.CONSUMED_AT_TAB_ROOT, res.effect)
            assertEquals(ConsoleTab.SYSTEMS, res.state.activeTab)
            assertEquals(TabDestination.Root(ConsoleTab.SYSTEMS), res.state.currentDestination)
            current = res.state
        }
    }

    @Test
    fun `back enforces exact 5-level priority modal then filter then settings then subscreen then tab root`() {
        var state = ConsoleNavReducer.initial(onboardingCompleted = true, defaultStartupTab = "ALL_GAMES")
        state = ConsoleNavReducer.toggleFilterBar(state)
        assertTrue(state.showFilterBar)

        // 1. Modal beats filter bar
        val modalRes = ConsoleNavReducer.onBack(state, hasModalOpen = true)
        assertEquals(BackEffect.DISMISS_MODAL, modalRes.effect)
        assertTrue(modalRes.state.showFilterBar)

        // 2. Filter bar closes without leaving screen
        val filterRes = ConsoleNavReducer.onBack(state, hasModalOpen = false)
        assertEquals(BackEffect.CLOSED_FILTER, filterRes.effect)
        assertFalse(filterRes.state.showFilterBar)
        assertEquals(ConsoleTab.ALL_GAMES, filterRes.state.activeTab)

        // 3. Settings returns directly to activeTab (ALL_GAMES); legacy PC_STREAMING normalizes to STREAMING_SERVICES
        val withSettings = ConsoleNavReducer.openSettings(filterRes.state, ConsoleNavState.SECTION_PC_STREAMING)
        assertEquals(ConsoleNavState.SECTION_STREAMING_SERVICES, withSettings.settingsSection)
        assertFalse(withSettings.isHudVisible)

        val settingsRes = ConsoleNavReducer.onBack(withSettings, hasModalOpen = false)
        assertEquals(BackEffect.CLOSED_SETTINGS, settingsRes.effect)
        assertNull(settingsRes.state.settingsSection)
        assertEquals(ConsoleTab.ALL_GAMES, settingsRes.state.activeTab)
        assertTrue(settingsRes.state.isHudVisible)

        // 4. Tab root consumes Back
        val rootRes = ConsoleNavReducer.onBack(settingsRes.state, hasModalOpen = false)
        assertEquals(BackEffect.CONSUMED_AT_TAB_ROOT, rootRes.effect)
        assertEquals(ConsoleTab.ALL_GAMES, rootRes.state.activeTab)
    }

    @Test
    fun `L1 and R1 cycle all 14 settings categories cleanly with wrap-around and legacy alias support`() {
        assertEquals(14, ConsoleNavState.SETTINGS_SECTIONS.size)
        assertFalse(ConsoleNavState.SECTION_PC_STREAMING in ConsoleNavState.SETTINGS_SECTIONS)
        assertTrue(ConsoleNavState.SECTION_JELLYFIN in ConsoleNavState.SETTINGS_SECTIONS)
        assertTrue(ConsoleNavState.SECTION_DUAL_SCREEN in ConsoleNavState.SETTINGS_SECTIONS)
        assertTrue(ConsoleNavState.SECTION_XR_DISPLAY in ConsoleNavState.SETTINGS_SECTIONS)
        assertTrue(ConsoleNavState.SECTION_ROOT_SHIZUKU in ConsoleNavState.SETTINGS_SECTIONS)
        assertEquals(ConsoleNavState.SECTION_STORAGE, ConsoleNavState.SETTINGS_SECTIONS.first())
        assertEquals(ConsoleNavState.SECTION_EXTERNAL_PLUGINS, ConsoleNavState.SETTINGS_SECTIONS.last())
        var state = ConsoleNavReducer.initial(onboardingCompleted = true, defaultStartupTab = "HOME")
        state = ConsoleNavReducer.openSettings(state, "ROMM_BIOS")
        assertEquals("ROMM", state.settingsSection)

        val rommStartIndex = ConsoleNavState.SETTINGS_SECTIONS.indexOf("ROMM")
        val expectedOrder =
            ConsoleNavState.SETTINGS_SECTIONS.drop(rommStartIndex) +
                ConsoleNavState.SETTINGS_SECTIONS.take(rommStartIndex) +
                "ROMM"
        val visited = mutableListOf(state.settingsSection)
        repeat(ConsoleNavState.SETTINGS_SECTIONS.size) {
            state = ConsoleNavReducer.cycleSettingsSection(state, forward = true)
            visited.add(state.settingsSection)
        }
        assertEquals(expectedOrder, visited)

        // Wrap backwards from first category (STORAGE) to last (EXTERNAL_PLUGINS)
        state = ConsoleNavReducer.openSettings(state)
        assertEquals(ConsoleNavState.SECTION_STORAGE, state.settingsSection)
        state = ConsoleNavReducer.cycleSettingsSection(state, forward = false)
        assertEquals(ConsoleNavState.SECTION_EXTERNAL_PLUGINS, state.settingsSection)

        // Wrap forwards from last category (EXTERNAL_PLUGINS) to first (STORAGE)
        state = ConsoleNavReducer.cycleSettingsSection(state, forward = true)
        assertEquals(ConsoleNavState.SECTION_STORAGE, state.settingsSection)

        // Legacy SCRAPERS_RA and PLUGINS aliases resolve cleanly
        val legacyScrapers = ConsoleNavReducer.openSettings(state, "SCRAPERS_RA")
        assertEquals("SCRAPERS", legacyScrapers.settingsSection)
        val legacyPlugins = ConsoleNavReducer.openSettings(state, "PLUGINS")
        assertEquals(ConsoleNavState.SECTION_EXTERNAL_PLUGINS, legacyPlugins.settingsSection)
    }

    @Test
    fun `switching tabs resets outgoing and incoming stacks back to root`() {
        var state = ConsoleNavReducer.initial(onboardingCompleted = true, defaultStartupTab = "HOME")
        state = ConsoleNavReducer.openSystemCatalog(state, "romm_ngc")
        assertEquals(TabDestination.SystemCatalog("romm_ngc"), state.currentDestination)

        // Switch to STREAMING -> at STREAMING root
        state = ConsoleNavReducer.selectTab(state, ConsoleTab.STREAMING)
        assertEquals(TabDestination.Root(ConsoleTab.STREAMING), state.currentDestination)

        // Switch back to SYSTEMS -> reset to SYSTEMS root
        state = ConsoleNavReducer.selectTab(state, ConsoleTab.SYSTEMS)
        assertEquals(TabDestination.Root(ConsoleTab.SYSTEMS), state.currentDestination)
    }

    @Test
    fun `supportsFilterBar is false on STREAMING hub and true on ALL_GAMES and SystemCatalog pc_artemis`() {
        val base = ConsoleNavReducer.initial(onboardingCompleted = true, defaultStartupTab = "HOME")
        val streamingTab = ConsoleNavReducer.selectTab(base, ConsoleTab.STREAMING)
        assertFalse(streamingTab.supportsFilterBar)
        assertFalse(ConsoleNavReducer.toggleFilterBar(streamingTab).showFilterBar)

        val allGamesTab = ConsoleNavReducer.selectTab(base, ConsoleTab.ALL_GAMES)
        assertTrue(allGamesTab.supportsFilterBar)

        val pcSystemCatalog = ConsoleNavReducer.openSystemCatalog(base, "pc_artemis")
        assertTrue(pcSystemCatalog.supportsFilterBar)
    }

    @Test
    fun `legacy APPS startup tab resolves to HOME and goHome resets settings, filter, and returns to HOME root`() {
        assertEquals(ConsoleTab.HOME, ConsoleNavReducer.resolveTab("APPS"))
        val legacyInitial = ConsoleNavReducer.initial(onboardingCompleted = true, defaultStartupTab = "APPS")
        assertEquals(ConsoleTab.HOME, legacyInitial.activeTab)

        var deep = ConsoleNavReducer.openSystemCatalog(legacyInitial, "romm_ps2")
        deep = ConsoleNavReducer.openGameDetail(deep, "game_99")
        deep = ConsoleNavReducer.openSettings(deep, ConsoleNavState.SECTION_SYSTEM)
        val homeState = ConsoleNavReducer.goHome(deep)

        assertEquals(ConsoleTab.HOME, homeState.activeTab)
        assertEquals(TabDestination.Root(ConsoleTab.HOME), homeState.currentDestination)
        assertNull(homeState.settingsSection)
        assertFalse(homeState.showFilterBar)
        assertTrue(homeState.isHudVisible)
    }
}
