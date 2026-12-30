package dev.odindeck.launcher.ui.components

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.display.CompanionDisplayState
import dev.odindeck.launcher.core.display.CompanionMode
import dev.odindeck.launcher.ui.ActiveDrawer
import dev.odindeck.launcher.ui.input.InputModality

internal const val FLOATING_DOCK_BOTTOM_MARGIN_DP = 10
internal const val FLOATING_DOCK_TOUCH_ITEM_HEIGHT_DP = 48
internal const val FLOATING_DOCK_GAMEPAD_ITEM_HEIGHT_DP = 42
internal const val FLOATING_DOCK_CLEARANCE_DP = 76
internal const val GAMEPAD_HINT_BAR_HEIGHT_DP = 44
private const val BANNER_MIN_BOTTOM_PADDING_DP = 48

internal data class FloatingDockEntry(
    val drawer: ActiveDrawer,
    val label: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
)

internal enum class DrawerSlideEdge {
    LEFT,
    BOTTOM,
    TOP,
    RIGHT,
}

internal fun resolveDrawerSlideEdge(drawer: ActiveDrawer): DrawerSlideEdge =
    when (drawer) {
        ActiveDrawer.SETTINGS -> DrawerSlideEdge.LEFT
        ActiveDrawer.APPS -> DrawerSlideEdge.BOTTOM
        ActiveDrawer.QUICK_CONSOLE -> DrawerSlideEdge.TOP
        ActiveDrawer.MEDIA -> DrawerSlideEdge.RIGHT
    }

internal val FloatingDockEntries: List<FloatingDockEntry> =
    listOf(
        FloatingDockEntry(
            drawer = ActiveDrawer.SETTINGS,
            label = "Settings",
            labelRes = R.string.hud_dock_settings,
            icon = Icons.Rounded.Settings,
        ),
        FloatingDockEntry(
            drawer = ActiveDrawer.APPS,
            label = "Apps",
            labelRes = R.string.hud_dock_apps,
            icon = Icons.Rounded.Apps,
        ),
        FloatingDockEntry(
            drawer = ActiveDrawer.QUICK_CONSOLE,
            label = "Menu",
            labelRes = R.string.hud_dock_menu,
            icon = Icons.Rounded.Tune,
        ),
        FloatingDockEntry(
            drawer = ActiveDrawer.MEDIA,
            label = "Audio",
            labelRes = R.string.hud_dock_audio,
            icon = Icons.Rounded.MusicNote,
        ),
    )

internal fun shouldShowFloatingBottomDock(
    showOnboarding: Boolean,
    isSettingsOpen: Boolean,
    isMediaPlayerActive: Boolean,
    isOskOpen: Boolean,
    hasBlockingDialog: Boolean,
    spatial3dActive: Boolean,
    hasActiveDrawer: Boolean = false,
): Boolean =
    !showOnboarding &&
        !isSettingsOpen &&
        !isMediaPlayerActive &&
        !isOskOpen &&
        !hasBlockingDialog &&
        !spatial3dActive &&
        !hasActiveDrawer

internal fun shouldShowDockOnMainDisplay(
    baseVisible: Boolean,
    dockEnabled: Boolean,
    hasCompanionDisplay: Boolean,
): Boolean = baseVisible && dockEnabled && !hasCompanionDisplay

/**
 * The companion screen carries the dock only while OdinDeck itself is on a TV or glasses, which
 * can't be touched. On a handheld with a second screen, the dock stays on the main screen.
 */
internal fun isCompanionHostingDock(state: CompanionDisplayState): Boolean =
    state.isExternalMainActive && state.mode == CompanionMode.BROWSING

internal fun resolveFloatingDockBottomOffsetDp(showHintBar: Boolean): Int = if (showHintBar) GAMEPAD_HINT_BAR_HEIGHT_DP else 0

internal fun resolveFloatingDockClearanceDp(
    showDockOnMain: Boolean,
    showHintBar: Boolean,
): Int = if (showDockOnMain) FLOATING_DOCK_CLEARANCE_DP + resolveFloatingDockBottomOffsetDp(showHintBar) else 0

/** Messages sit above the dock, or above the hint bar while the dock is hidden. */
internal fun resolveBannerBottomPaddingDp(dockClearanceDp: Int): Int = maxOf(BANNER_MIN_BOTTOM_PADDING_DP, dockClearanceDp)

internal fun resolveFloatingDockItemHeightDp(modality: InputModality): Int =
    when (modality) {
        InputModality.TOUCH -> FLOATING_DOCK_TOUCH_ITEM_HEIGHT_DP
        InputModality.GAMEPAD -> FLOATING_DOCK_GAMEPAD_ITEM_HEIGHT_DP
    }

/**
 * Touch-only, non-focusable floating glass bottom dock replacing all 4 directional
 * edge-swipe menu gestures across handhelds and tablets so gamepad D-pad scrolling
 * never gets hijacked and Android Back/Home gestures never conflict.
 */
@Composable
internal fun FloatingBottomDock(
    visible: Boolean,
    activeDrawer: ActiveDrawer?,
    onSelectDrawer: (ActiveDrawer) -> Unit,
    modifier: Modifier = Modifier,
    bottomOffsetDp: Int = 0,
) {
    val isCompact = rememberIsCompactWidth()
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
        exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { it / 2 },
        modifier = modifier.focusProperties { canFocus = false },
    ) {
        BoxWithConstraints(
            modifier =
                Modifier
                    .navigationBarsPadding()
                    .padding(bottom = bottomOffsetDp.dp)
                    .padding(horizontal = 12.dp, vertical = FLOATING_DOCK_BOTTOM_MARGIN_DP.dp)
                    .focusProperties { canFocus = false },
            contentAlignment = Alignment.Center,
        ) {
            val roomBesideText = dockItemPaddingWithLabels(minOf(maxWidth, DockMaxWidth), isCompact)
            val showLabels = roomBesideText >= DockMinItemPadding
            val itemPadding = if (showLabels) minOf(roomBesideText, dockItemPadding(isCompact)) else dockItemPadding(isCompact)
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = ConsoleGlassTokens.surfaceColor().copy(alpha = 0.90f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                shadowElevation = 10.dp,
                modifier = Modifier.widthIn(max = DockMaxWidth).focusProperties { canFocus = false },
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(dockItemGap(isCompact)),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = DockSidePadding, vertical = 6.dp).focusProperties { canFocus = false },
                ) {
                    FloatingDockEntries.forEach { entry ->
                        FloatingDockButton(
                            entry = entry,
                            selected = activeDrawer == entry.drawer,
                            itemPadding = itemPadding,
                            showLabel = showLabels,
                            onClick = { onSelectDrawer(entry.drawer) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * How much padding each button can have on either side when all labels are shown in full. Large text can leave
 * too little, and icons alone are better than a missing button.
 */
@Composable
private fun dockItemPaddingWithLabels(
    available: Dp,
    isCompact: Boolean,
): Dp {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
    val density = LocalDensity.current
    val labels = FloatingDockEntries.map { stringResource(it.labelRes) }
    val content =
        remember(style, density, isCompact, labels) {
            val text = labels.sumOf { measurer.measure(it, style, maxLines = 1).size.width }
            with(density) { text.toDp() } + (DockIconSize + DockIconGap) * FloatingDockEntries.size +
                dockItemGap(isCompact) * (FloatingDockEntries.size - 1) + DockSidePadding * 2 + DockRoundingSlack
        }
    return (available - content) / (FloatingDockEntries.size * 2)
}

private val DockMaxWidth = 520.dp
private val DockSidePadding = 8.dp
private val DockMinItemPadding = 4.dp

/** Every size is rounded to whole pixels, which can add up to a clipped last label. */
private val DockRoundingSlack = 8.dp
private val DockIconSize = 20.dp
private val DockIconGap = 6.dp

private fun dockItemGap(isCompact: Boolean): Dp = if (isCompact) 4.dp else 8.dp

private fun dockItemPadding(isCompact: Boolean): Dp = if (isCompact) 12.dp else 16.dp

@Composable
private fun FloatingDockButton(
    entry: FloatingDockEntry,
    selected: Boolean,
    itemPadding: Dp,
    showLabel: Boolean,
    onClick: () -> Unit,
) {
    val labelText = stringResource(entry.labelRes)
    val interactionSource = remember { MutableInteractionSource() }
    val containerColor = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.24f) else Color.Transparent
    val contentColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val shape = RoundedCornerShape(22.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier =
            Modifier
                .heightIn(min = FLOATING_DOCK_TOUCH_ITEM_HEIGHT_DP.dp)
                .widthIn(min = FLOATING_DOCK_TOUCH_ITEM_HEIGHT_DP.dp)
                .clip(shape)
                .background(containerColor)
                .focusProperties { canFocus = false }
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(bounded = true, color = Color.White.copy(alpha = 0.22f)),
                    onClick = onClick,
                ).padding(horizontal = itemPadding, vertical = 8.dp),
    ) {
        Icon(
            imageVector = entry.icon,
            contentDescription = labelText,
            tint = contentColor,
            modifier = Modifier.size(DockIconSize),
        )
        if (showLabel) {
            Spacer(Modifier.width(DockIconGap))
            Text(
                text = labelText,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
