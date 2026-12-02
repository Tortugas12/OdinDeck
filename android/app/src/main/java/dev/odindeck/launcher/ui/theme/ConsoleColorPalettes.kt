package dev.odindeck.launcher.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import dev.odindeck.launcher.core.model.PlatformCanonicalizer

data class ConsolePalette(
    val primary: Color,
    val secondary: Color,
    val backgroundTint: Color,
    val surfaceTint: Color,
    val surfaceVariantTint: Color,
)

/**
 * Curated high-contrast dark palettes for all 29 canonical consoles/platforms used by the
 * built-in `OdinDeck Dynamic Console` theme.
 */
object ConsoleColorPalettes {
    private val baseBackground = Color(0xFF0B101A)
    private val baseSurface = Color(0xFF131C2E)
    private val baseSurfaceVariant = Color(0xFF1B2840)

    val defaultPalette: ConsolePalette =
        ConsolePalette(
            primary = Color(0xFF5CA8FF),
            secondary = Color(0xFF7CE8FF),
            backgroundTint = baseBackground,
            surfaceTint = baseSurface,
            surfaceVariantTint = baseSurfaceVariant,
        )

    private val palettesBySlug: Map<String, ConsolePalette> =
        mapOf(
            "nes" to tintedPalette(Color(0xFFE63946), Color(0xFFCBD5E1)),
            "snes" to tintedPalette(Color(0xFF8B7AE8), Color(0xFFC4B5FD)),
            "n64" to tintedPalette(Color(0xFF3B82F6), Color(0xFFFACC15)),
            "ngc" to tintedPalette(Color(0xFF7C6CF6), Color(0xFF22D3EE)),
            "wii" to tintedPalette(Color(0xFF38BDF8), Color(0xFFE0F2FE)),
            "wiiu" to tintedPalette(Color(0xFF00B4D8), Color(0xFF60A5FA)),
            "switch" to tintedPalette(Color(0xFFFF4554), Color(0xFF00C3E3)),
            "gb" to tintedPalette(Color(0xFF9BBC0F), Color(0xFF8BAC0F)),
            "gbc" to tintedPalette(Color(0xFFEC4899), Color(0xFF2DD4BF)),
            "gba" to tintedPalette(Color(0xFF6366F1), Color(0xFFA5B4FC)),
            "nds" to tintedPalette(Color(0xFF60A5FA), Color(0xFFBAE6FD)),
            "3ds" to tintedPalette(Color(0xFF14B8A6), Color(0xFFFB7185)),
            "psx" to tintedPalette(Color(0xFF38BDF8), Color(0xFFF97316)),
            "ps2" to tintedPalette(Color(0xFF3B82F6), Color(0xFF06B6D4)),
            "ps3" to tintedPalette(Color(0xFF6366F1), Color(0xFFCBD5E1)),
            "psp" to tintedPalette(Color(0xFF0EA5E9), Color(0xFF818CF8)),
            "psvita" to tintedPalette(Color(0xFF22D3EE), Color(0xFF3B82F6)),
            "xbox" to tintedPalette(Color(0xFF22C55E), Color(0xFF86EFAC)),
            "xbox360" to tintedPalette(Color(0xFF4ADE80), Color(0xFFA3E635)),
            "genesis" to tintedPalette(Color(0xFF60A5FA), Color(0xFFF43F5E)),
            "sms" to tintedPalette(Color(0xFFEF4444), Color(0xFF60A5FA)),
            "gg" to tintedPalette(Color(0xFF3B82F6), Color(0xFFF472B6)),
            "saturn" to tintedPalette(Color(0xFF38BDF8), Color(0xFFFBBF24)),
            "dreamcast" to tintedPalette(Color(0xFFFF7A1A), Color(0xFF38BDF8)),
            "pc" to tintedPalette(Color(0xFF38BDF8), Color(0xFF34D399)),
            "pc_streaming" to tintedPalette(Color(0xFF34D399), Color(0xFF38BDF8)),
            "arcade" to tintedPalette(Color(0xFFF59E0B), Color(0xFFEC4899)),
            "pce" to tintedPalette(Color(0xFFFB923C), Color(0xFF38BDF8)),
            "atari2600" to tintedPalette(Color(0xFFD97706), Color(0xFFF97316)),
        )

    val allCanonicalSlugs: Set<String> = palettesBySlug.keys

    fun resolve(rawSlug: String?): ConsolePalette {
        if (rawSlug.isNullOrBlank()) return defaultPalette
        val canonical = PlatformCanonicalizer.canonicalSlug(rawSlug)
        return palettesBySlug[canonical] ?: defaultPalette
    }

    private fun tintedPalette(
        primary: Color,
        secondary: Color,
    ): ConsolePalette =
        ConsolePalette(
            primary = primary,
            secondary = secondary,
            backgroundTint = lerp(baseBackground, primary, 0.08f),
            surfaceTint = lerp(baseSurface, primary, 0.11f),
            surfaceVariantTint = lerp(baseSurfaceVariant, primary, 0.15f),
        )
}
