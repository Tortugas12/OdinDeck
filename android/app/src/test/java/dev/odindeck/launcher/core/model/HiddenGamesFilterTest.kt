package dev.odindeck.launcher.core.model

import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.ui.ConsoleNavState
import dev.odindeck.launcher.ui.input.ConsoleFeedbackManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HiddenGamesFilterTest {
    private val visibleGame =
        GameItem(
            id = "g1",
            remoteId = "1",
            platformId = "snes",
            platformSlug = "snes",
            sourceType = SourceType.LOCAL,
            title = "Super Mario World",
            sortTitle = "Super Mario World",
            isInstalled = true,
            isHidden = false,
        )

    private val hiddenGame =
        GameItem(
            id = "g2",
            remoteId = "2",
            platformId = "snes",
            platformSlug = "snes",
            sourceType = SourceType.LOCAL,
            title = "Secret Prototype",
            sortTitle = "Secret Prototype",
            isInstalled = true,
            isHidden = true,
        )

    @Test
    fun `default filter hides hidden games and showHidden reveals them`() {
        val defaultFilter = FilterState()
        assertFalse(defaultFilter.hasActiveFilters)
        assertEquals(listOf("g1"), ParsingUtils.applyFilterAndSort(listOf(visibleGame, hiddenGame), defaultFilter).map { it.id })

        val showHiddenFilter = defaultFilter.copy(showHidden = true)
        assertTrue(showHiddenFilter.hasActiveFilters)
        assertEquals(
            setOf("g1", "g2"),
            ParsingUtils.applyFilterAndSort(listOf(visibleGame, hiddenGame), showHiddenFilter).map { it.id }.toSet(),
        )
    }

    @Test
    fun `visibleSettingsSections preserves all permanent rail sections`() {
        val withoutRomm = PluginId.DEFAULT_UPGRADE_ENABLED - PluginId.ROMM - PluginId.JELLYFIN
        val sections = PluginRegistry.visibleSettingsSections(withoutRomm)
        assertEquals(ConsoleNavState.SETTINGS_SECTIONS, sections)
        assertTrue(ConsoleNavState.SECTION_PLUGINS in sections)
        assertTrue(ConsoleNavState.SECTION_APPEARANCE in sections)
    }

    @Test
    fun `onFocusMovedDebounced suppresses ticks within 35ms window`() {
        val feedback = ConsoleFeedbackManager()
        assertTrue(feedback.onFocusMovedDebounced(view = null, hapticsEnabled = true, sfxEnabled = false, nowMs = 100L))
        assertFalse(feedback.onFocusMovedDebounced(view = null, hapticsEnabled = true, sfxEnabled = false, nowMs = 120L))
        assertTrue(feedback.onFocusMovedDebounced(view = null, hapticsEnabled = true, sfxEnabled = false, nowMs = 140L))
    }
}
