package dev.odindeck.launcher.ui

import dev.odindeck.launcher.ui.components.GamepadHint
import dev.odindeck.launcher.ui.components.resolveHintButtonLabel
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.settings.SettingsFocusState
import dev.odindeck.launcher.ui.settings.SettingsFocusZone
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev11TouchNavAndHintsTest {
    @Test
    fun `resolveHintButtonLabel swaps CONFIRM and BACK for Nintendo layout and preserves other labels`() {
        assertEquals("A", resolveHintButtonLabel("CONFIRM", swapNintendoButtons = false))
        assertEquals("B", resolveHintButtonLabel("BACK", swapNintendoButtons = false))

        assertEquals("B", resolveHintButtonLabel("CONFIRM", swapNintendoButtons = true))
        assertEquals("A", resolveHintButtonLabel("BACK", swapNintendoButtons = true))

        listOf("X", "Y", "L1", "R1", "Select", "Start", "Home").forEach { raw ->
            assertEquals(raw, resolveHintButtonLabel(raw, swapNintendoButtons = false))
            assertEquals(raw, resolveHintButtonLabel(raw, swapNintendoButtons = true))
        }
    }

    @Test
    fun `resolveHintsForState maps settings editing, detail pane, and category rail states cleanly`() {
        val base = ConsoleNavReducer.initial(onboardingCompleted = true, defaultStartupTab = "HOME")
        val settingsOpen = ConsoleNavReducer.openSettings(base, ConsoleNavState.SECTION_ROMM)

        val editingHints =
            resolveHintsForState(
                navState = settingsOpen,
                settingsFocusState = SettingsFocusState(zone = SettingsFocusZone.DETAIL_PANE, editingFieldKey = "romm_url"),
                filterEditingFieldKey = null,
            )
        assertEquals(listOf(GamepadHint("BACK", "Done", GamepadAction.BACK)), editingHints)

        val detailHints =
            resolveHintsForState(
                navState = settingsOpen,
                settingsFocusState = SettingsFocusState(zone = SettingsFocusZone.DETAIL_PANE),
                filterEditingFieldKey = null,
            )
        assertEquals(3, detailHints.size)
        assertEquals(GamepadAction.PREV_TAB, detailHints[0].action)
        assertEquals(GamepadAction.NEXT_TAB, detailHints[0].secondaryAction)
        assertNull(detailHints[1].action)
        assertEquals(GamepadAction.BACK, detailHints[2].action)
        assertEquals("Categories", detailHints[2].label)

        val railHints =
            resolveHintsForState(
                navState = settingsOpen,
                settingsFocusState = SettingsFocusState(zone = SettingsFocusZone.CATEGORY_RAIL),
                filterEditingFieldKey = null,
            )
        assertEquals(3, railHints.size)
        assertEquals(GamepadAction.PREV_TAB, railHints[0].action)
        assertEquals(GamepadAction.NEXT_TAB, railHints[0].secondaryAction)
        assertNull(railHints[1].action)
        assertEquals(GamepadAction.BACK, railHints[2].action)
        assertEquals("Close Settings", railHints[2].label)
    }

    @Test
    fun `resolveHintsForState maps filter editing, GameDetail, SYSTEMS, STREAMING, ALL_GAMES, and HOME`() {
        val home = ConsoleNavReducer.initial(onboardingCompleted = true, defaultStartupTab = "HOME")
        val railFocus = SettingsFocusState(zone = SettingsFocusZone.CATEGORY_RAIL)

        // Filter bar text-editing
        val allGamesWithFilter = ConsoleNavReducer.toggleFilterBar(ConsoleNavReducer.selectTab(home, ConsoleTab.ALL_GAMES))
        val filterEditHints = resolveHintsForState(allGamesWithFilter, railFocus, filterEditingFieldKey = "filter_query")
        assertEquals(listOf(GamepadHint("BACK", "Done", GamepadAction.BACK)), filterEditHints)

        // GameDetail
        val detail = ConsoleNavReducer.openGameDetail(home, "game_42")
        val detailHints = resolveHintsForState(detail, railFocus, null)
        assertNull(detailHints.first { it.button == "CONFIRM" }.action)
        assertEquals(GamepadAction.BACK, detailHints.first { it.button == "BACK" }.action)
        assertEquals(GamepadAction.APP_DRAWER, detailHints.first { it.button == "Select" }.action)
        assertEquals(GamepadAction.QUICK_MENU, detailHints.first { it.button == "Start" }.action)
        assertEquals(GamepadAction.GO_HOME, detailHints.first { it.button == "Home" }.action)

        // SYSTEMS root
        val systems = ConsoleNavReducer.selectTab(home, ConsoleTab.SYSTEMS)
        val systemsHints = resolveHintsForState(systems, railFocus, null)
        assertEquals(GamepadAction.PREV_TAB, systemsHints.first { it.button == "L1" }.action)
        assertEquals(GamepadAction.NEXT_TAB, systemsHints.first { it.button == "L1" }.secondaryAction)
        assertEquals(GamepadAction.QUICK_ACTIONS, systemsHints.first { it.button == "X" }.action)
        assertEquals(GamepadAction.APP_DRAWER, systemsHints.first { it.button == "Select" }.action)
        assertEquals(GamepadAction.QUICK_MENU, systemsHints.first { it.button == "Start" }.action)
        assertEquals(GamepadAction.GO_HOME, systemsHints.first { it.button == "Home" }.action)

        // STREAMING root (no X or Y)
        val streaming = ConsoleNavReducer.selectTab(home, ConsoleTab.STREAMING)
        val streamingHints = resolveHintsForState(streaming, railFocus, null)
        assertTrue(streamingHints.none { it.button == "X" || it.button == "Y" })
        assertEquals(GamepadAction.PREV_TAB, streamingHints.first { it.button == "L1" }.action)
        assertEquals(GamepadAction.APP_DRAWER, streamingHints.first { it.button == "Select" }.action)
        assertEquals(GamepadAction.QUICK_MENU, streamingHints.first { it.button == "Start" }.action)
        assertEquals(GamepadAction.GO_HOME, streamingHints.first { it.button == "Home" }.action)

        // ALL_GAMES (supportsFilterBar)
        val allGames = ConsoleNavReducer.selectTab(home, ConsoleTab.ALL_GAMES)
        val allGamesHints = resolveHintsForState(allGames, railFocus, null)
        assertTrue(allGamesHints.none { it.button == "BACK" })
        assertEquals(GamepadAction.BACK, resolveHintsForState(allGamesWithFilter, railFocus, null).first { it.button == "BACK" }.action)
        assertEquals(GamepadAction.FILTER_BAR, allGamesHints.first { it.button == "Y" }.action)
        assertEquals(GamepadAction.QUICK_ACTIONS, allGamesHints.first { it.button == "X" }.action)

        // HOME root
        val homeHints = resolveHintsForState(home, railFocus, null)
        assertEquals(GamepadAction.QUICK_ACTIONS, homeHints.first { it.button == "X" }.action)
        assertEquals(GamepadAction.APP_DRAWER, homeHints.first { it.button == "Select" }.action)
        assertEquals(GamepadAction.QUICK_MENU, homeHints.first { it.button == "Start" }.action)
        assertEquals(GamepadAction.GO_HOME, homeHints.first { it.button == "Home" }.action)
    }

    @Test
    fun `every non-CONFIRM hint across all navigation states has a non-null GamepadAction`() {
        val home = ConsoleNavReducer.initial(onboardingCompleted = true, defaultStartupTab = "HOME")
        val settings = ConsoleNavReducer.openSettings(home, ConsoleNavState.SECTION_ROMM)
        val allGamesFilter = ConsoleNavReducer.toggleFilterBar(ConsoleNavReducer.selectTab(home, ConsoleTab.ALL_GAMES))
        val states =
            listOf(
                Triple(settings, SettingsFocusState(zone = SettingsFocusZone.DETAIL_PANE, editingFieldKey = "romm_url"), null),
                Triple(settings, SettingsFocusState(zone = SettingsFocusZone.DETAIL_PANE), null),
                Triple(settings, SettingsFocusState(zone = SettingsFocusZone.CATEGORY_RAIL), null),
                Triple(allGamesFilter, SettingsFocusState(), "filter_query"),
                Triple(ConsoleNavReducer.openGameDetail(home, "g1"), SettingsFocusState(), null),
                Triple(ConsoleNavReducer.selectTab(home, ConsoleTab.SYSTEMS), SettingsFocusState(), null),
                Triple(ConsoleNavReducer.selectTab(home, ConsoleTab.STREAMING), SettingsFocusState(), null),
                Triple(ConsoleNavReducer.selectTab(home, ConsoleTab.ALL_GAMES), SettingsFocusState(), null),
                Triple(home, SettingsFocusState(), null),
                Triple(ConsoleNavReducer.selectTab(home, ConsoleTab.BIOS), SettingsFocusState(), null),
                Triple(ConsoleNavReducer.selectTab(home, ConsoleTab.DOWNLOADS), SettingsFocusState(), null),
            )

        states.forEach { (nav, settingsFocus, filterKey) ->
            val hints = resolveHintsForState(nav, settingsFocus, filterKey)
            hints
                .filter { it.button != "CONFIRM" }
                .forEach { hint ->
                    assertNotNull(hint.action, "Expected non-null action for hint $hint in state $nav")
                    if (hint.secondaryButton != null) {
                        assertNotNull(hint.secondaryAction, "Expected non-null secondaryAction for hint $hint")
                    }
                }
        }
    }
}
