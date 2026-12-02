package dev.odindeck.launcher.ui.systems

import androidx.compose.ui.graphics.Color
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.theme.ConsoleColorPalettes
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev07Phase1TileBadgeAndPrefsTest {
    @Test
    fun `installed game mini badge uses console primary color at full alpha`() {
        val gcStyle = resolveSystemMiniBadgeStyle("gc", isInstalled = true)
        assertEquals(ConsoleColorPalettes.resolve("ngc").primary, gcStyle.primaryColor)
        assertEquals(1f, gcStyle.alpha)

        val switchStyle = resolveSystemMiniBadgeStyle("switch", isInstalled = true)
        assertEquals(ConsoleColorPalettes.resolve("switch").primary, switchStyle.primaryColor)
        assertEquals(1f, switchStyle.alpha)

        val psxStyle = resolveSystemMiniBadgeStyle("ps1", isInstalled = true)
        assertEquals(ConsoleColorPalettes.resolve("psx").primary, psxStyle.primaryColor)
        assertEquals(1f, psxStyle.alpha)
    }

    @Test
    fun `uninstalled game mini badge uses muted gray at 0_48 alpha`() {
        val style = resolveSystemMiniBadgeStyle("snes", isInstalled = false)
        assertEquals(Color(0xFF94A3B8), style.primaryColor)
        assertEquals(0.48f, style.alpha)
    }

    @Test
    fun `launcher preferences expose expected defaults for rev07 fields`() {
        val prefs = LauncherPreferences()
        assertTrue(prefs.showSystemBadgeOnTiles)
        assertEquals(
            setOf("artemis", "pxplay", "xbxplay", "xbox_cloud", "steam_link"),
            prefs.enabledStreamingServiceIds,
        )
        assertEquals(
            setOf("steamgriddb", "screenscraper", "igdb", "libretro"),
            prefs.enabledScraperIds,
        )
    }
}
