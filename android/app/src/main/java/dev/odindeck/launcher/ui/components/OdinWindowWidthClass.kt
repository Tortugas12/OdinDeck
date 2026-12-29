package dev.odindeck.launcher.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.input.InputModality
import dev.odindeck.launcher.ui.input.resolveMinInteractiveTargetDp

enum class OdinWindowWidthClass {
    COMPACT,
    MEDIUM,
    EXPANDED,
    LARGE,
}

internal const val WIDTH_CLASS_MEDIUM_DP = 600
internal const val WIDTH_CLASS_EXPANDED_DP = 840
internal const val WIDTH_CLASS_LARGE_DP = 1200

internal fun resolveAdaptiveWindowWidthClass(screenWidthDp: Int): OdinWindowWidthClass =
    when {
        screenWidthDp >= WIDTH_CLASS_LARGE_DP -> OdinWindowWidthClass.LARGE
        screenWidthDp >= WIDTH_CLASS_EXPANDED_DP -> OdinWindowWidthClass.EXPANDED
        screenWidthDp >= WIDTH_CLASS_MEDIUM_DP -> OdinWindowWidthClass.MEDIUM
        else -> OdinWindowWidthClass.COMPACT
    }

/**
 * Computes width-based grid columns for handhelds, portrait/split-screen tablets,
 * and wide landscape tablets without fixed handheld-only density assumptions.
 */
internal fun resolveAdaptiveGridColumns(
    screenWidthDp: Int,
    isLandscape: Boolean,
    preferredColumns: Int,
    isSystemsScreen: Boolean = false,
): Int {
    val widthClass = resolveAdaptiveWindowWidthClass(screenWidthDp)
    val clampedPref =
        preferredColumns.coerceIn(
            LauncherPreferences.MIN_GRID_COLUMNS,
            LauncherPreferences.MAX_GRID_COLUMNS,
        )
    return when (widthClass) {
        OdinWindowWidthClass.COMPACT ->
            if (isLandscape) {
                if (isSystemsScreen) clampedPref.coerceIn(3, 5) else clampedPref.coerceIn(4, 6)
            } else {
                if (isSystemsScreen) {
                    2
                } else if (clampedPref >= LauncherPreferences.DEFAULT_GRID_COLUMNS) {
                    3
                } else {
                    2
                }
            }
        OdinWindowWidthClass.MEDIUM ->
            if (isSystemsScreen) {
                if (isLandscape) 4 else 3
            } else {
                if (isLandscape) maxOf(clampedPref, 4).coerceAtMost(6) else 3
            }
        OdinWindowWidthClass.EXPANDED ->
            if (isSystemsScreen) {
                maxOf(clampedPref.coerceAtMost(5), 4)
            } else {
                maxOf(clampedPref, 5).coerceAtMost(7)
            }
        OdinWindowWidthClass.LARGE ->
            if (isSystemsScreen) {
                maxOf(clampedPref.coerceAtMost(6), 5)
            } else {
                maxOf(clampedPref, 6).coerceAtMost(8)
            }
    }
}

internal fun resolveAdaptiveHorizontalPaddingDp(widthClass: OdinWindowWidthClass): Int =
    when (widthClass) {
        OdinWindowWidthClass.COMPACT -> 14
        OdinWindowWidthClass.MEDIUM -> 20
        OdinWindowWidthClass.EXPANDED -> 24
        OdinWindowWidthClass.LARGE -> 32
    }

internal fun resolveAdaptiveMaxContentWidthDp(widthClass: OdinWindowWidthClass): Int? =
    when (widthClass) {
        OdinWindowWidthClass.LARGE -> 1360
        else -> null
    }

internal fun resolveAdaptiveHitTargetDp(modality: InputModality): Int = resolveMinInteractiveTargetDp(modality)

@Composable
internal fun rememberOdinWindowWidthClass(): OdinWindowWidthClass {
    val config = LocalConfiguration.current
    return resolveAdaptiveWindowWidthClass(config.screenWidthDp)
}
