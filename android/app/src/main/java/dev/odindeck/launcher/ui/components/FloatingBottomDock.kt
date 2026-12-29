package dev.odindeck.launcher.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.ui.ActiveDrawer
import dev.odindeck.launcher.ui.input.InputModality
import dev.odindeck.launcher.ui.input.LocalInputModality
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing

internal const val FLOATING_DOCK_BOTTOM_MARGIN_DP = 10
internal const val FLOATING_DOCK_TOUCH_ITEM_HEIGHT_DP = 48
internal const val FLOATING_DOCK_GAMEPAD_ITEM_HEIGHT_DP = 42
internal const val FLOATING_DOCK_CLEARANCE_DP = 76

internal data class FloatingDockEntry(
    val drawer: ActiveDrawer,
    val label: String,
    val icon: ImageVector,
)

internal val FloatingDockEntries: List<FloatingDockEntry> =
    listOf(
        FloatingDockEntry(drawer = ActiveDrawer.MEDIA, label = "Media", icon = Icons.Rounded.MusicNote),
        FloatingDockEntry(drawer = ActiveDrawer.APPS, label = "Apps", icon = Icons.Rounded.Apps),
        FloatingDockEntry(drawer = ActiveDrawer.QUICK_CONSOLE, label = "Quick", icon = Icons.Rounded.Tune),
        FloatingDockEntry(drawer = ActiveDrawer.SETTINGS, label = "Settings", icon = Icons.Rounded.Settings),
    )

internal fun shouldShowFloatingBottomDock(
    showOnboarding: Boolean,
    isSettingsOpen: Boolean,
    isMediaPlayerActive: Boolean,
    isOskOpen: Boolean,
    hasBlockingDialog: Boolean,
    spatial3dActive: Boolean,
): Boolean =
    !showOnboarding &&
        !isSettingsOpen &&
        !isMediaPlayerActive &&
        !isOskOpen &&
        !hasBlockingDialog &&
        !spatial3dActive

internal fun resolveFloatingDockItemHeightDp(modality: InputModality): Int =
    when (modality) {
        InputModality.TOUCH -> FLOATING_DOCK_TOUCH_ITEM_HEIGHT_DP
        InputModality.GAMEPAD -> FLOATING_DOCK_GAMEPAD_ITEM_HEIGHT_DP
    }

/**
 * Floating glass bottom dock replacing all 4 directional edge-swipe menu gestures across
 * handhelds and tablets so nothing competes with Android Back/Home/Notification gestures.
 */
@Composable
internal fun FloatingBottomDock(
    visible: Boolean,
    activeDrawer: ActiveDrawer?,
    onSelectDrawer: (ActiveDrawer) -> Unit,
    modifier: Modifier = Modifier,
) {
    val modality = LocalInputModality.current
    val itemHeightDp = resolveFloatingDockItemHeightDp(modality)
    val isCompact = rememberIsCompactWidth()
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
        exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { it / 2 },
        modifier = modifier,
    ) {
        Box(
            modifier =
                Modifier
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = FLOATING_DOCK_BOTTOM_MARGIN_DP.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = ConsoleGlassTokens.surfaceColor().copy(alpha = 0.90f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                shadowElevation = 10.dp,
                modifier = Modifier.widthIn(max = 520.dp).focusGroup(),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(if (isCompact) 4.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    FloatingDockEntries.forEach { entry ->
                        FloatingDockButton(
                            entry = entry,
                            selected = activeDrawer == entry.drawer,
                            minHeightDp = itemHeightDp,
                            isCompact = isCompact,
                            onClick = { onSelectDrawer(entry.drawer) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingDockButton(
    entry: FloatingDockEntry,
    selected: Boolean,
    minHeightDp: Int,
    isCompact: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val containerColor =
        when {
            selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
            focused -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f)
            else -> Color.Transparent
        }
    val contentColor =
        when {
            selected || focused -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    val shape = RoundedCornerShape(22.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier =
            Modifier
                .heightIn(min = minHeightDp.dp)
                .widthIn(min = minHeightDp.dp)
                .clip(shape)
                .background(containerColor)
                .consoleFocusRing(
                    isFocused = focused,
                    cornerRadius = 22.dp,
                    primaryColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.secondary,
                ).consoleClickable(
                    interactionSource = interactionSource,
                    onClick = onClick,
                ).padding(horizontal = if (isCompact) 12.dp else 16.dp, vertical = 8.dp),
    ) {
        Icon(
            imageVector = entry.icon,
            contentDescription = entry.label,
            tint = contentColor,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = entry.label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
