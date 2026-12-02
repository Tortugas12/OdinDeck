package dev.odindeck.launcher.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import io.mockk.mockk
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DynamicConsoleThemeTest {
    @Test
    fun `provides curated dark palette for every canonical console slug and maintains WCAG text contrast`() {
        assertEquals(29, ConsoleColorPalettes.allCanonicalSlugs.size)
        val lightText = Color(0xFFF8FAFC)

        for (slug in PlatformCanonicalizer.CANONICAL_SLUGS) {
            assertTrue(slug in ConsoleColorPalettes.allCanonicalSlugs, "Missing palette for canonical slug '$slug'")
            val palette = ConsoleColorPalettes.resolve(slug)
            assertNotEquals(
                ConsoleColorPalettes.defaultPalette,
                palette,
                "Expected distinct curated palette for '$slug'",
            )
            val bgContrast = contrastRatio(lightText, palette.backgroundTint)
            val surfaceContrast = contrastRatio(lightText, palette.surfaceTint)
            assertTrue(bgContrast >= 4.5, "Low contrast ($bgContrast) on backgroundTint for '$slug'")
            assertTrue(surfaceContrast >= 4.5, "Low contrast ($surfaceContrast) on surfaceTint for '$slug'")
        }
    }

    @Test
    fun `resolves aliases and prefixes to canonical console palettes and falls back cleanly`() {
        assertEquals(ConsoleColorPalettes.resolve("ngc"), ConsoleColorPalettes.resolve("gc"))
        assertEquals(ConsoleColorPalettes.resolve("ngc"), ConsoleColorPalettes.resolve("local_gamecube"))
        assertEquals(ConsoleColorPalettes.resolve("psx"), ConsoleColorPalettes.resolve("ps1"))
        assertEquals(ConsoleColorPalettes.resolve("genesis"), ConsoleColorPalettes.resolve("md"))
        assertEquals(ConsoleColorPalettes.resolve("dreamcast"), ConsoleColorPalettes.resolve("dc"))
        assertEquals(ConsoleColorPalettes.resolve("xbox360"), ConsoleColorPalettes.resolve("x360"))
        assertEquals(ConsoleColorPalettes.resolve("pc_streaming"), ConsoleColorPalettes.resolve("pc_artemis"))
        assertEquals(Color(0xFF34D399), ConsoleColorPalettes.resolve("pc_streaming").primary)
        assertNotEquals(ConsoleColorPalettes.resolve("pc"), ConsoleColorPalettes.resolve("pc_streaming"))

        assertEquals(ConsoleColorPalettes.defaultPalette, ConsoleColorPalettes.resolve(null))
        assertEquals(ConsoleColorPalettes.defaultPalette, ConsoleColorPalettes.resolve(""))
        assertEquals(ConsoleColorPalettes.defaultPalette, ConsoleColorPalettes.resolve("unknown_console_xyz"))
    }

    @Test
    fun `registers builtinDynamicConsole in ThemePackRepository and shifts ColorScheme by active console`() {
        val repo = ThemePackRepository(mockk(relaxed = true), Json { ignoreUnknownKeys = true })
        val resolved = repo.resolveThemePack(LauncherPreferences(activeThemeId = LauncherPreferences.BUILTIN_DYNAMIC_CONSOLE_ID))
        assertEquals(LauncherPreferences.BUILTIN_DYNAMIC_CONSOLE_ID, resolved.id)
        assertTrue(resolved.name.contains("Dynamic Console"))

        val xboxScheme = buildOdinDeckColorScheme(resolved, activeConsoleSlug = "xbox")
        val switchScheme = buildOdinDeckColorScheme(resolved, activeConsoleSlug = "switch")
        assertNotEquals(xboxScheme.primary, switchScheme.primary)
        assertNotEquals(xboxScheme.background, switchScheme.background)
        assertEquals(ConsoleColorPalettes.resolve("xbox").primary, xboxScheme.primary)
        assertEquals(ConsoleColorPalettes.resolve("switch").primary, switchScheme.primary)
    }

    private fun contrastRatio(
        foreground: Color,
        background: Color,
    ): Double {
        val l1 = maxOf(foreground.luminance(), background.luminance()).toDouble()
        val l2 = minOf(foreground.luminance(), background.luminance()).toDouble()
        return (l1 + 0.05) / (l2 + 0.05)
    }
}
