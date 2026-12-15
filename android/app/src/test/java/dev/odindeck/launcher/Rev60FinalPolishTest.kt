package dev.odindeck.launcher

import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePack
import dev.odindeck.launcher.data.theme.ThemePackRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class Rev60FinalPolishTest {
    @Test
    fun `resolveOledCompanionFallback maps light theme to high-contrast dark OLED pack preserving user accents and scale`() {
        val lightTheme =
            ThemePack(
                id = LauncherPreferences.BUILTIN_LIGHT_ID,
                name = "OdinDeck Light",
                isDark = false,
                accentHex = "#246BFD",
                secondaryAccentHex = "#00A3C4",
                backgroundHex = "#EEF3FA",
                surfaceHex = "#FFFFFF",
                surfaceVariantHex = "#E2EAF6",
                onSurfaceHex = "#101828",
                mutedTextHex = "#475467",
                cardCornerRadiusDp = 16,
                platformCardRadiusDp = 22,
                gridColumns = 5,
                fontScale = 1.15f,
            )

        val resolved = ThemePackRepository.resolveOledCompanionFallback(lightTheme)

        assertTrue(resolved.isDark)
        assertEquals(LauncherPreferences.BUILTIN_OLED_ID, resolved.id)
        assertEquals("#000000", resolved.backgroundHex)
        assertEquals("#FFFFFF", resolved.onSurfaceHex)
        assertEquals(lightTheme.accentHex, resolved.accentHex)
        assertEquals(lightTheme.secondaryAccentHex, resolved.secondaryAccentHex)
        assertEquals(lightTheme.cardCornerRadiusDp, resolved.cardCornerRadiusDp)
        assertEquals(lightTheme.platformCardRadiusDp, resolved.platformCardRadiusDp)
        assertEquals(lightTheme.gridColumns, resolved.gridColumns)
        assertEquals(lightTheme.fontScale, resolved.fontScale, 0.0001f)
    }

    @Test
    fun `resolveOledCompanionFallback preserves dark themes unchanged`() {
        val darkTheme =
            ThemePack(
                id = LauncherPreferences.BUILTIN_SYNTHWAVE_NEON_ID,
                name = "Synthwave Neon",
                isDark = true,
                accentHex = "#FF2E97",
                secondaryAccentHex = "#00E5FF",
                backgroundHex = "#0E081C",
                surfaceHex = "#1A0F30",
                surfaceVariantHex = "#261645",
                onSurfaceHex = "#F8F4FF",
                mutedTextHex = "#B8A8D8",
            )

        val resolved = ThemePackRepository.resolveOledCompanionFallback(darkTheme)

        assertSame(darkTheme, resolved)
        assertEquals(darkTheme, resolved)
    }
}
