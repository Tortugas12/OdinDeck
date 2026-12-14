package dev.odindeck.launcher.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.unit.em

private val DefaultTypography = Typography()
private const val TABULAR_NUMERALS = "tnum"

/**
 * OdinDeck flagship typography (`IDEA-04`):
 * - Slightly tighter display/headline letter tracking (`-0.02em`) for console-grade presence.
 * - Tabular numerals (`tnum`) on label styles so clocks, battery percentages, playtime badges,
 *   achievement counts, and download speeds never jitter horizontally.
 */
val OdinDeckTypography: Typography =
    DefaultTypography.copy(
        displayLarge = DefaultTypography.displayLarge.copy(letterSpacing = (-0.02).em),
        displayMedium = DefaultTypography.displayMedium.copy(letterSpacing = (-0.02).em),
        displaySmall = DefaultTypography.displaySmall.copy(letterSpacing = (-0.02).em),
        headlineLarge = DefaultTypography.headlineLarge.copy(letterSpacing = (-0.02).em),
        headlineMedium = DefaultTypography.headlineMedium.copy(letterSpacing = (-0.02).em),
        headlineSmall = DefaultTypography.headlineSmall.copy(letterSpacing = (-0.02).em),
        labelLarge = DefaultTypography.labelLarge.copy(fontFeatureSettings = TABULAR_NUMERALS),
        labelMedium = DefaultTypography.labelMedium.copy(fontFeatureSettings = TABULAR_NUMERALS),
        labelSmall = DefaultTypography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMERALS),
    )
