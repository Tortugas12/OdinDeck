package dev.odindeck.launcher.ui.theme

import androidx.compose.ui.graphics.Color
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import io.mockk.mockk
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev55StandoutThemesTest {
    private val repo = ThemePackRepository(mockk(relaxed = true), Json { ignoreUnknownKeys = true })

    @Test
    fun `builtinThemePacks contains all 11 unique built-in themes with valid hex palettes`() {
        val packs = repo.builtinThemePacks
        assertEquals(11, packs.size)
        assertEquals(11, packs.map { it.id }.distinct().size)

        val expectedIds =
            setOf(
                LauncherPreferences.BUILTIN_DARK_ID,
                LauncherPreferences.BUILTIN_OLED_ID,
                LauncherPreferences.BUILTIN_DYNAMIC_CONSOLE_ID,
                LauncherPreferences.BUILTIN_SYNTHWAVE_NEON_ID,
                LauncherPreferences.BUILTIN_CRIMSON_SAMURAI_ID,
                LauncherPreferences.BUILTIN_EMERALD_DECK_ID,
                LauncherPreferences.BUILTIN_SOLAR_FORGE_ID,
                LauncherPreferences.BUILTIN_NORD_AURORA_ID,
                LauncherPreferences.BUILTIN_FAMICOM_CLASSIC_ID,
                LauncherPreferences.BUILTIN_OBSIDIAN_STEALTH_ID,
                LauncherPreferences.BUILTIN_LIGHT_ID,
            )
        assertEquals(expectedIds, packs.map { it.id }.toSet())

        val sentinel = Color(0xFF123456)
        for (pack in packs) {
            assertNotEquals(sentinel, parseHexColor(pack.accentHex, sentinel), "Invalid accentHex for ${pack.id}")
            assertNotEquals(sentinel, parseHexColor(pack.secondaryAccentHex, sentinel), "Invalid secondaryAccentHex for ${pack.id}")
            assertNotEquals(sentinel, parseHexColor(pack.backgroundHex, sentinel), "Invalid backgroundHex for ${pack.id}")
            assertNotEquals(sentinel, parseHexColor(pack.surfaceHex, sentinel), "Invalid surfaceHex for ${pack.id}")
            assertNotEquals(sentinel, parseHexColor(pack.surfaceVariantHex, sentinel), "Invalid surfaceVariantHex for ${pack.id}")
            assertNotEquals(sentinel, parseHexColor(pack.onSurfaceHex, sentinel), "Invalid onSurfaceHex for ${pack.id}")
            assertNotEquals(sentinel, parseHexColor(pack.mutedTextHex, sentinel), "Invalid mutedTextHex for ${pack.id}")
        }
    }

    @Test
    fun `buildOdinDeckColorScheme derives primary secondary and background from each standout theme`() {
        val standoutIds =
            listOf(
                LauncherPreferences.BUILTIN_SYNTHWAVE_NEON_ID,
                LauncherPreferences.BUILTIN_CRIMSON_SAMURAI_ID,
                LauncherPreferences.BUILTIN_EMERALD_DECK_ID,
                LauncherPreferences.BUILTIN_SOLAR_FORGE_ID,
                LauncherPreferences.BUILTIN_NORD_AURORA_ID,
                LauncherPreferences.BUILTIN_FAMICOM_CLASSIC_ID,
                LauncherPreferences.BUILTIN_OBSIDIAN_STEALTH_ID,
            )

        for (id in standoutIds) {
            val pack = repo.resolveThemePack(LauncherPreferences(activeThemeId = id))
            assertEquals(id, pack.id)
            val scheme = buildOdinDeckColorScheme(pack)
            assertEquals(parseHexColor(pack.accentHex, Color.Unspecified), scheme.primary)
            assertEquals(parseHexColor(pack.secondaryAccentHex, Color.Unspecified), scheme.secondary)
            assertEquals(parseHexColor(pack.backgroundHex, Color.Unspecified), scheme.background)
            assertNotEquals(Color(0xFF1A355B), scheme.primaryContainer)
            assertNotEquals(Color(0xFF153847), scheme.secondaryContainer)
        }
    }

    @Test
    fun `obsidian stealth routes to true black OLED color scheme`() {
        val obsidian = repo.resolveThemePack(LauncherPreferences(activeThemeId = LauncherPreferences.BUILTIN_OBSIDIAN_STEALTH_ID))
        val scheme = buildOdinDeckColorScheme(obsidian)
        assertEquals(Color.Black, scheme.background)
        assertEquals(Color.Black, scheme.surfaceContainerLowest)
        assertEquals(Color.White, scheme.onBackground)
        assertEquals(parseHexColor(obsidian.surfaceHex, Color.Unspecified), scheme.surface)
    }

    @Test
    fun `scanExternalThemePacks returns all 11 built-in themes when no SAF URI is provided`() {
        val scanned = repo.scanExternalThemePacks(themesTreeUri = null)
        assertEquals(11, scanned.size)
        assertTrue(scanned.any { it.id == LauncherPreferences.BUILTIN_SYNTHWAVE_NEON_ID })
        assertTrue(scanned.any { it.id == LauncherPreferences.BUILTIN_OBSIDIAN_STEALTH_ID })
    }
}
