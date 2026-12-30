@file:Suppress("MatchingDeclarationName")

package dev.odindeck.launcher.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePack
import dev.odindeck.launcher.ui.components.PrepareListItemsWhole

@Immutable
data class OdinSemanticColors(
    val trophyGold: Color,
    val statusCompleted: Color,
    val statusPlaying: Color,
    val statusBacklog: Color,
    val statusOnline: Color,
)

val DarkOdinSemanticColors =
    OdinSemanticColors(
        trophyGold = Color(0xFFFFD54F),
        statusCompleted = Color(0xFF34D399),
        statusPlaying = Color(0xFF38BDF8),
        statusBacklog = Color(0xFFF59E0B),
        statusOnline = Color(0xFF4ADE80),
    )

val LightOdinSemanticColors =
    OdinSemanticColors(
        trophyGold = Color(0xFF9A6700),
        statusCompleted = Color(0xFF047857),
        statusPlaying = Color(0xFF0369A1),
        statusBacklog = Color(0xFFB45309),
        statusOnline = Color(0xFF15803D),
    )

val LocalOdinSemanticColors = staticCompositionLocalOf { DarkOdinSemanticColors }

val LocalThemePack = staticCompositionLocalOf { ThemePack(id = "default", name = "Default") }

val OdinAmberAccent = Color(0xFFF5B041)

private const val DYNAMIC_THEME_ANIM_MS = 260

fun parseHexColor(
    hex: String,
    fallback: Color,
): Color {
    val clean = hex.trim().removePrefix("#")
    return runCatching {
        val value = clean.toLong(16)
        when (clean.length) {
            6 -> Color(0xFF000000L or value)
            8 -> Color(value)
            else -> fallback
        }
    }.getOrDefault(fallback)
}

fun buildDynamicConsoleColorScheme(palette: ConsolePalette): ColorScheme {
    val primaryContainer = lerp(Color(0xFF141D2E), palette.primary, 0.28f)
    val secondaryContainer = lerp(Color(0xFF12232D), palette.secondary, 0.24f)
    val surfaceLowest = lerp(Color(0xFF080C14), palette.primary, 0.05f)
    val surfaceLow = lerp(Color(0xFF101827), palette.primary, 0.08f)
    val surfaceHighest = lerp(Color(0xFF243452), palette.primary, 0.18f)
    val outlineVariant = lerp(Color(0xFF314466), palette.primary, 0.22f)
    return darkColorScheme(
        primary = palette.primary,
        onPrimary = Color(0xFF061326),
        primaryContainer = primaryContainer,
        onPrimaryContainer = Color(0xFFF8FAFC),
        secondary = palette.secondary,
        onSecondary = Color(0xFF041A22),
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = Color(0xFFF0FDFF),
        tertiary = OdinAmberAccent,
        onTertiary = Color(0xFF261800),
        tertiaryContainer = Color(0xFF473009),
        onTertiaryContainer = Color(0xFFFFE5B4),
        background = palette.backgroundTint,
        onBackground = Color(0xFFF8FAFC),
        surface = palette.surfaceTint,
        onSurface = Color(0xFFF8FAFC),
        surfaceVariant = palette.surfaceVariantTint,
        onSurfaceVariant = Color(0xFFC5D2E8),
        surfaceContainerLowest = surfaceLowest,
        surfaceContainerLow = surfaceLow,
        surfaceContainer = palette.surfaceTint,
        surfaceContainerHigh = palette.surfaceVariantTint,
        surfaceContainerHighest = surfaceHighest,
        outline = palette.primary.copy(alpha = 0.65f),
        outlineVariant = outlineVariant,
        error = Color(0xFFFF6B7A),
        onError = Color(0xFF2B0007),
        errorContainer = Color(0xFF5C1520),
        onErrorContainer = Color(0xFFFFDAD9),
    )
}

private fun buildOledColorScheme(themePack: ThemePack): ColorScheme {
    val accent = parseHexColor(themePack.accentHex, Color(0xFF38BDF8))
    val secondary = parseHexColor(themePack.secondaryAccentHex, Color(0xFFA78BFA))
    val surface = parseHexColor(themePack.surfaceHex, Color(0xFF06080C))
    val surfaceVariant = parseHexColor(themePack.surfaceVariantHex, Color(0xFF10151F))
    val muted = parseHexColor(themePack.mutedTextHex, Color(0xFF94A3B8))
    return darkColorScheme(
        primary = accent,
        onPrimary = Color(0xFF041320),
        primaryContainer = lerp(surface, accent, 0.22f),
        onPrimaryContainer = Color(0xFFEAF7FF),
        secondary = secondary,
        onSecondary = Color(0xFF140B29),
        secondaryContainer = lerp(surface, secondary, 0.22f),
        onSecondaryContainer = Color(0xFFF3EEFF),
        tertiary = OdinAmberAccent,
        onTertiary = Color(0xFF261800),
        tertiaryContainer = Color(0xFF3B2806),
        onTertiaryContainer = Color(0xFFFFE5B4),
        background = Color.Black,
        onBackground = Color.White,
        surface = surface,
        onSurface = Color.White,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = muted,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = lerp(Color.Black, surface, 0.72f),
        surfaceContainer = surface,
        surfaceContainerHigh = surfaceVariant,
        surfaceContainerHighest = lerp(surfaceVariant, accent, 0.14f),
        outline = accent.copy(alpha = 0.72f),
        outlineVariant = lerp(surfaceVariant, muted, 0.28f),
        error = Color(0xFFFF6B7A),
        onError = Color(0xFF2B0007),
        errorContainer = Color(0xFF5C1520),
        onErrorContainer = Color(0xFFFFDAD9),
    )
}

fun buildOdinDeckColorScheme(
    themePack: ThemePack,
    activeConsoleSlug: String? = null,
): ColorScheme {
    if (themePack.id == LauncherPreferences.BUILTIN_DYNAMIC_CONSOLE_ID) {
        return buildDynamicConsoleColorScheme(ConsoleColorPalettes.resolve(activeConsoleSlug))
    }
    if (
        themePack.id == LauncherPreferences.BUILTIN_OLED_ID ||
        themePack.id == LauncherPreferences.BUILTIN_OBSIDIAN_STEALTH_ID
    ) {
        return buildOledColorScheme(themePack)
    }
    val accent = parseHexColor(themePack.accentHex, Color(0xFF5CA8FF))
    val secondary = parseHexColor(themePack.secondaryAccentHex, Color(0xFF7CE8FF))
    val background = parseHexColor(themePack.backgroundHex, Color(0xFF0B101A))
    val surface = parseHexColor(themePack.surfaceHex, Color(0xFF131C2E))
    val surfaceVariant = parseHexColor(themePack.surfaceVariantHex, Color(0xFF1B2840))
    val onSurface = parseHexColor(themePack.onSurfaceHex, Color(0xFFF8FAFC))
    val muted = parseHexColor(themePack.mutedTextHex, Color(0xFFC5D2E8))

    return if (themePack.isDark) {
        darkColorScheme(
            primary = accent,
            onPrimary = Color(0xFF061326),
            primaryContainer = lerp(surface, accent, 0.28f),
            onPrimaryContainer = Color(0xFFEAF3FF),
            secondary = secondary,
            onSecondary = Color(0xFF041A22),
            secondaryContainer = lerp(surface, secondary, 0.24f),
            onSecondaryContainer = Color(0xFFE3FAFF),
            tertiary = OdinAmberAccent,
            onTertiary = Color(0xFF261800),
            tertiaryContainer = Color(0xFF473009),
            onTertiaryContainer = Color(0xFFFFE5B4),
            background = background,
            onBackground = onSurface,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = muted,
            surfaceContainerLowest = lerp(background, Color.Black, 0.30f),
            surfaceContainerLow = lerp(background, surface, 0.55f),
            surfaceContainer = surface,
            surfaceContainerHigh = surfaceVariant,
            surfaceContainerHighest = lerp(surfaceVariant, accent, 0.18f),
            outline = accent.copy(alpha = 0.65f),
            outlineVariant = lerp(surfaceVariant, muted, 0.30f),
            error = Color(0xFFFF6B7A),
            onError = Color(0xFF2B0007),
            errorContainer = Color(0xFF5C1520),
            onErrorContainer = Color(0xFFFFDAD9),
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = Color.White,
            primaryContainer = lerp(surface, accent, 0.18f),
            onPrimaryContainer = Color(0xFF0B2552),
            secondary = secondary,
            onSecondary = Color.White,
            secondaryContainer = lerp(surface, secondary, 0.18f),
            onSecondaryContainer = Color(0xFF00323D),
            tertiary = Color(0xFFC77D0A),
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFFFFE7BE),
            onTertiaryContainer = Color(0xFF331E00),
            background = background,
            onBackground = onSurface,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = muted,
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFF6F9FE),
            surfaceContainer = surface,
            surfaceContainerHigh = surfaceVariant,
            surfaceContainerHighest = Color(0xFFD5E1F2),
            outline = accent.copy(alpha = 0.6f),
            outlineVariant = Color(0xFFBCCAE0),
            error = Color(0xFFC62828),
            onError = Color.White,
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002),
        )
    }
}

@Composable
private fun animateDynamicColorScheme(target: ColorScheme): ColorScheme {
    val spec = tween<Color>(durationMillis = DYNAMIC_THEME_ANIM_MS)
    val primary by animateColorAsState(target.primary, spec, label = "dyn_primary")
    val secondary by animateColorAsState(target.secondary, spec, label = "dyn_secondary")
    val primaryContainer by animateColorAsState(target.primaryContainer, spec, label = "dyn_primary_container")
    val secondaryContainer by animateColorAsState(target.secondaryContainer, spec, label = "dyn_secondary_container")
    val background by animateColorAsState(target.background, spec, label = "dyn_bg")
    val surface by animateColorAsState(target.surface, spec, label = "dyn_surface")
    val surfaceVariant by animateColorAsState(target.surfaceVariant, spec, label = "dyn_surface_variant")
    val surfaceContainer by animateColorAsState(target.surfaceContainer, spec, label = "dyn_surface_container")
    val surfaceContainerHigh by animateColorAsState(target.surfaceContainerHigh, spec, label = "dyn_surface_high")
    val outline by animateColorAsState(target.outline, spec, label = "dyn_outline")
    return target.copy(
        primary = primary,
        secondary = secondary,
        primaryContainer = primaryContainer,
        secondaryContainer = secondaryContainer,
        background = background,
        surface = surface,
        surfaceVariant = surfaceVariant,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        outline = outline,
    )
}

@Composable
fun OdinDeckTheme(
    themePack: ThemePack,
    activeConsoleSlug: String? = null,
    content: @Composable () -> Unit,
) {
    PrepareListItemsWhole()
    val targetScheme = buildOdinDeckColorScheme(themePack, activeConsoleSlug)
    val colorScheme =
        if (themePack.id == LauncherPreferences.BUILTIN_DYNAMIC_CONSOLE_ID) {
            animateDynamicColorScheme(targetScheme)
        } else {
            targetScheme
        }
    val baseDensity = LocalDensity.current
    val density =
        if (themePack.fontScale == 1f) {
            baseDensity
        } else {
            Density(baseDensity.density, baseDensity.fontScale * themePack.fontScale)
        }
    val semanticColors = if (themePack.isDark) DarkOdinSemanticColors else LightOdinSemanticColors
    val systemOverscroll = LocalOverscrollFactory.current
    val overscroll = remember(systemOverscroll) { systemOverscroll?.let(::ReleasingOverscrollFactory) }
    CompositionLocalProvider(
        LocalThemePack provides themePack,
        LocalOverscrollFactory provides overscroll,
        LocalDensity provides density,
        LocalOdinSemanticColors provides semanticColors,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = OdinDeckTypography,
            content = content,
        )
    }
}
