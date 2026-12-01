package dev.odindeck.launcher.ui.theme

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

@Composable
fun OdinDeckTheme(
    themePack: ThemePack,
    content: @Composable () -> Unit,
) {
    val accent = parseHexColor(themePack.accentHex, Color(0xFF4F9EFF))
    val secondary = parseHexColor(themePack.secondaryAccentHex, Color(0xFF7CE8FF))
    val background = parseHexColor(themePack.backgroundHex, Color(0xFF0B101A))
    val surface = parseHexColor(themePack.surfaceHex, Color(0xFF141D2E))
    val surfaceVariant = parseHexColor(themePack.surfaceVariantHex, Color(0xFF1F2B42))
    val onSurface = parseHexColor(themePack.onSurfaceHex, Color(0xFFF3F7FD))
    val muted = parseHexColor(themePack.mutedTextHex, Color(0xFF95A5C2))

    val colorScheme =
        if (themePack.isDark) {
            darkColorScheme(
                primary = accent,
                onPrimary = Color(0xFF06111F),
                secondary = secondary,
                onSecondary = Color(0xFF04171D),
                background = background,
                onBackground = onSurface,
                surface = surface,
                onSurface = onSurface,
                surfaceVariant = surfaceVariant,
                onSurfaceVariant = muted,
                outline = accent.copy(alpha = 0.55f),
            )
        } else {
            lightColorScheme(
                primary = accent,
                onPrimary = Color.White,
                secondary = secondary,
                onSecondary = Color.White,
                background = background,
                onBackground = onSurface,
                surface = surface,
                onSurface = onSurface,
                surfaceVariant = surfaceVariant,
                onSurfaceVariant = muted,
                outline = accent.copy(alpha = 0.55f),
            )
        }

    CompositionLocalProvider(LocalThemePack provides themePack) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography(),
            content = content,
        )
    }
}
