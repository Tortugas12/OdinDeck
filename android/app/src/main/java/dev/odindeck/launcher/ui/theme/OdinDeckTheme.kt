package dev.odindeck.launcher.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import dev.odindeck.launcher.data.theme.ThemePack

val LocalThemePack = staticCompositionLocalOf { ThemePack(id = "default", name = "Default") }

val OdinAmberAccent = Color(0xFFF5B041)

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

fun buildOdinDeckColorScheme(themePack: ThemePack): ColorScheme {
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
            primaryContainer = Color(0xFF1A355B),
            onPrimaryContainer = Color(0xFFEAF3FF),
            secondary = secondary,
            onSecondary = Color(0xFF041A22),
            secondaryContainer = Color(0xFF153847),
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
            surfaceContainerLowest = Color(0xFF080C14),
            surfaceContainerLow = Color(0xFF101827),
            surfaceContainer = surface,
            surfaceContainerHigh = surfaceVariant,
            surfaceContainerHighest = Color(0xFF243452),
            outline = accent.copy(alpha = 0.65f),
            outlineVariant = Color(0xFF314466),
            error = Color(0xFFFF6B7A),
            onError = Color(0xFF2B0007),
            errorContainer = Color(0xFF5C1520),
            onErrorContainer = Color(0xFFFFDAD9),
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = Color.White,
            primaryContainer = Color(0xFFD8E6FF),
            onPrimaryContainer = Color(0xFF0B2552),
            secondary = secondary,
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFC8F1FA),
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
fun OdinDeckTheme(
    themePack: ThemePack,
    content: @Composable () -> Unit,
) {
    val colorScheme = buildOdinDeckColorScheme(themePack)
    CompositionLocalProvider(LocalThemePack provides themePack) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography(),
            content = content,
        )
    }
}
