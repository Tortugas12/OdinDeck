package dev.odindeck.launcher.ui.components

import dev.odindeck.launcher.core.model.ParsingUtils
import dev.odindeck.launcher.ui.input.GamepadAction

private const val RIGHT_PINNED_WIDE_BREAKPOINT_DP = 1000
private const val COMPACT_PORTRAIT_HINT_BREAKPOINT_DP = 600
private const val LARGE_FONT_SCALE = 1.15f
private const val WIDE_CONTEXTUAL_BREAKPOINT_DP = 900
private const val COMPACT_PINNED_THRESHOLD = 5
private const val SECONDS_PER_HOUR = 3600L

/**
 * Filters right-pinned global hints for compact viewports (`< 1000dp`, including 1920x1080 @ 360dpi = 853dp)
 * or large font scales (`>= 1.2f`) so contextual hints (`A Open`, `X Actions`, `Y Filter`) never truncate.
 */
internal fun resolveRightPinnedHints(
    rightPinned: List<GamepadHint>,
    screenWidthDp: Int,
    fontScale: Float,
    hasActiveMedia: Boolean,
): List<GamepadHint> {
    if (screenWidthDp < COMPACT_PORTRAIT_HINT_BREAKPOINT_DP) {
        return emptyList()
    }
    if (screenWidthDp >= RIGHT_PINNED_WIDE_BREAKPOINT_DP && fontScale < LARGE_FONT_SCALE) {
        return rightPinned
    }
    val hideInactiveMedia = !hasActiveMedia && screenWidthDp < RIGHT_PINNED_WIDE_BREAKPOINT_DP
    return rightPinned.filterNot { hint ->
        hint.action == GamepadAction.GO_HOME ||
            hint.action == GamepadAction.GLOBAL_SEARCH ||
            (hint.action == GamepadAction.MEDIA_OVERLAY && hideInactiveMedia)
    }
}

/**
 * Computes the contextual hint budget accounting for remaining width after pinned left/right hints.
 */
internal fun resolveContextualHintBudgetForPinned(
    screenWidthDp: Int,
    fontScale: Float,
    pinnedCount: Int,
): Int {
    if (screenWidthDp < COMPACT_PORTRAIT_HINT_BREAKPOINT_DP) {
        return 2
    }
    val base =
        when {
            fontScale >= LARGE_FONT_SCALE -> 3
            screenWidthDp >= WIDE_CONTEXTUAL_BREAKPOINT_DP -> 6
            else -> 4
        }
    return if (pinnedCount >= COMPACT_PINNED_THRESHOLD && screenWidthDp < RIGHT_PINNED_WIDE_BREAKPOINT_DP) {
        (base - 1).coerceAtLeast(2)
    } else {
        base
    }
}

/**
 * Formats playtime for game tiles (`STY-06` / `IDEA-06`):
 * When compact & unfocused on dense grids (`< 160dp`), displays concise whole hours (`21h`)
 * instead of `21h 36m` so badges never elide mid-number (`21h 3...`).
 */
internal fun formatTilePlaytime(
    playtimeSeconds: Long,
    compact: Boolean,
): String {
    if (!compact || playtimeSeconds < SECONDS_PER_HOUR) {
        return ParsingUtils.formatPlaytime(playtimeSeconds)
    }
    val hours = playtimeSeconds / SECONDS_PER_HOUR
    return "${hours}h"
}
