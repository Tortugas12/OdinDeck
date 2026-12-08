package dev.odindeck.launcher

import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.ui.ConsoleNavState
import dev.odindeck.launcher.ui.components.CYCLABLE_3DOF_MODES
import dev.odindeck.launcher.ui.components.threeDofLabel
import dev.odindeck.launcher.ui.settings.SettingsFocusReducer
import dev.odindeck.plugin.Xr3DofMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Rev32SettingsAndQuickConsoleTest {
    @Test
    fun `settings sections have 14 entries starting with STORAGE ending with EXTERNAL_PLUGINS and separating DUAL_SCREEN and XR_DISPLAY`() {
        val sections = ConsoleNavState.SETTINGS_SECTIONS
        assertEquals(14, sections.size)
        assertEquals(ConsoleNavState.SECTION_STORAGE, sections.first())
        assertEquals(ConsoleNavState.SECTION_EXTERNAL_PLUGINS, sections.last())
        assertTrue(ConsoleNavState.SECTION_DUAL_SCREEN in sections)
        assertTrue(ConsoleNavState.SECTION_XR_DISPLAY in sections)
        assertTrue(ConsoleNavState.SECTION_DUAL_SCREEN != ConsoleNavState.SECTION_XR_DISPLAY)
    }

    @Test
    fun `visibleSettingsSections keeps all 14 rail items visible even when plugins are disabled`() {
        val visible = PluginRegistry.visibleSettingsSections(emptySet())
        assertEquals(14, visible.size)
        assertEquals(ConsoleNavState.SETTINGS_SECTIONS, visible)
    }

    @Test
    fun `normalizeCategory maps PLUGINS alias to EXTERNAL_PLUGINS and initial defaults to STORAGE`() {
        assertEquals(
            ConsoleNavState.SECTION_EXTERNAL_PLUGINS,
            SettingsFocusReducer.normalizeCategory("PLUGINS"),
        )
        assertEquals(
            ConsoleNavState.SECTION_STORAGE,
            SettingsFocusReducer.initial().selectedCategoryName,
        )
    }

    @Test
    fun `pluginIdForSettingsSection maps 6 toggleable integrations and returns null for core sections`() {
        assertEquals(PluginId.ROMM, PluginRegistry.pluginIdForSettingsSection(ConsoleNavState.SECTION_ROMM))
        assertEquals(PluginId.PC_STREAMING, PluginRegistry.pluginIdForSettingsSection(ConsoleNavState.SECTION_PC_STREAMING))
        assertEquals(
            PluginId.STREAMING_HUB,
            PluginRegistry.pluginIdForSettingsSection(ConsoleNavState.SECTION_STREAMING_SERVICES),
        )
        assertEquals(PluginId.TAILSCALE, PluginRegistry.pluginIdForSettingsSection(ConsoleNavState.SECTION_TAILSCALE))
        assertEquals(
            PluginId.RETROACHIEVEMENTS,
            PluginRegistry.pluginIdForSettingsSection(ConsoleNavState.SECTION_RETROACHIEVEMENTS),
        )
        assertEquals(
            PluginId.DUAL_SCREEN_COMPANION,
            PluginRegistry.pluginIdForSettingsSection(ConsoleNavState.SECTION_DUAL_SCREEN),
        )

        val coreSections =
            listOf(
                ConsoleNavState.SECTION_STORAGE,
                ConsoleNavState.SECTION_EMULATORS,
                ConsoleNavState.SECTION_SCRAPERS,
                ConsoleNavState.SECTION_XR_DISPLAY,
                ConsoleNavState.SECTION_APPEARANCE,
                ConsoleNavState.SECTION_ROOT_SHIZUKU,
                ConsoleNavState.SECTION_SYSTEM,
                ConsoleNavState.SECTION_EXTERNAL_PLUGINS,
            )
        coreSections.forEach { section ->
            assertNull("Expected null pluginId for $section", PluginRegistry.pluginIdForSettingsSection(section))
        }
    }

    @Test
    fun `cyclable 3DoF modes expose strictly 0DoF Anchor and Smooth Follow without duplicate float mode`() {
        assertEquals(
            listOf(Xr3DofMode.ZERO_DOF, Xr3DofMode.ANCHOR, Xr3DofMode.SMOOTH_FOLLOW),
            CYCLABLE_3DOF_MODES,
        )
        assertEquals("0DoF", threeDofLabel(Xr3DofMode.ZERO_DOF))
        assertEquals("Anchor", threeDofLabel(Xr3DofMode.ANCHOR))
        assertEquals("Smooth Follow", threeDofLabel(Xr3DofMode.SMOOTH_FOLLOW))
    }
}
