package dev.odindeck.launcher.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.ui.companion.SbsDepthPlane
import dev.odindeck.launcher.ui.companion.sbsDepthPlane
import dev.odindeck.launcher.ui.systems.SystemIconBadge

internal data class SubTabPillEntry(
    val id: String,
    val label: String,
    val badgeCount: Int = 0,
    val selected: Boolean = false,
    val onSelect: () -> Unit = {},
)

internal data class DockedSubBarAction(
    val label: String,
    val icon: ImageVector,
    val active: Boolean = false,
    val enabled: Boolean = true,
    val onClick: () -> Unit = {},
)

internal sealed interface DockedSubBarModel {
    data object None : DockedSubBarModel

    data class SubTabs(
        val items: List<SubTabPillEntry>,
        val onPrevSubTab: () -> Unit,
        val onNextSubTab: () -> Unit,
        val trailingAction: DockedSubBarAction? = null,
        val onRefresh: (() -> Unit)? = null,
        val isRefreshing: Boolean = false,
        val trailingSubtitle: String? = null,
    ) : DockedSubBarModel

    data class Breadcrumb(
        val parentLabel: String,
        val currentLabel: String,
        val platformSlug: String? = null,
        val customIconPath: String? = null,
        val itemCountLabel: String? = null,
        val onBack: () -> Unit,
    ) : DockedSubBarModel
}

/**
 * Unified floating sub-bar docked directly beneath [ConsoleHudBar] (2D) or `XrSpatialHudPill` (XR 3D).
 * Smoothly slides in/out for sub-tabs (with L2/R2 keycaps, badges, and compact trailing actions)
 * or nested depth breadcrumbs (e.g. `Systems › PS2`).
 */
@Composable
internal fun DockedSubBar(
    model: DockedSubBarModel,
    spatial3dActive: Boolean,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = model !is DockedSubBarModel.None,
        enter =
            slideInVertically(
                animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
                initialOffsetY = { -it / 2 },
            ) + fadeIn(tween(150)),
        exit =
            slideOutVertically(
                animationSpec = tween(130),
                targetOffsetY = { -it / 2 },
            ) + fadeOut(tween(110)),
        modifier =
            modifier
                .fillMaxWidth()
                .focusProperties {
                    canFocus = false
                    onEnter = { cancelFocusChange() }
                }.focusGroup(),
    ) {
        val planeModifier =
            if (spatial3dActive) Modifier.sbsDepthPlane(SbsDepthPlane.FOCUSED_ROW) else Modifier
        val isCompactPortrait = rememberIsCompactPortrait()
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (isCompactPortrait) 10.dp else 18.dp, vertical = 4.dp)
                    .then(planeModifier),
        ) {
            when (model) {
                is DockedSubBarModel.SubTabs ->
                    DockedSubTabsContent(model = model, isCompactPortrait = isCompactPortrait)
                is DockedSubBarModel.Breadcrumb ->
                    DockedBreadcrumbPill(model = model)
                DockedSubBarModel.None -> Unit
            }
        }
    }
}

@Composable
private fun DockedSubTabsContent(
    model: DockedSubBarModel.SubTabs,
    isCompactPortrait: Boolean,
) {
    val hasTrailingActions = model.trailingAction != null || model.onRefresh != null
    val hasTrailing =
        hasTrailingActions || (!isCompactPortrait && !model.trailingSubtitle.isNullOrBlank())
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement =
            if (isCompactPortrait) {
                Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
            } else if (hasTrailing) {
                Arrangement.SpaceBetween
            } else {
                Arrangement.Center
            },
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (!isCompactPortrait && hasTrailing) Spacer(Modifier.weight(1f))
        Surface(
            shape = ConsoleGlassTokens.PillShape,
            color = ConsoleGlassTokens.surfaceColor(),
            border = BorderStroke(1.dp, ConsoleGlassTokens.borderBrush()),
            modifier = Modifier.focusProperties { canFocus = false },
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (isCompactPortrait) 4.dp else 6.dp),
                modifier = Modifier.padding(horizontal = if (isCompactPortrait) 8.dp else 10.dp, vertical = 4.dp),
            ) {
                val showTriggerKeycaps = !isCompactPortrait && model.items.size > 1
                if (showTriggerKeycaps) {
                    SubBarKeycapChip(label = "L2", onClick = model.onPrevSubTab)
                }
                model.items.forEach { entry ->
                    SubBarTabPill(entry = entry, isCompactPortrait = isCompactPortrait)
                }
                if (showTriggerKeycaps) {
                    SubBarKeycapChip(label = "R2", onClick = model.onNextSubTab)
                }
            }
        }
        if (hasTrailing) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
                modifier = if (isCompactPortrait) Modifier else Modifier.weight(1f),
            ) {
                DockedTrailingActions(model = model, compactIconOnly = isCompactPortrait)
            }
        }
    }
}

@Composable
private fun DockedTrailingActions(
    model: DockedSubBarModel.SubTabs,
    compactIconOnly: Boolean = false,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val hasControls = model.trailingAction != null || model.onRefresh != null
        if (!compactIconOnly && !hasControls && !model.trailingSubtitle.isNullOrBlank()) {
            Text(
                text = model.trailingSubtitle,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        model.trailingAction?.let { action -> DockedActionPill(action, iconOnly = compactIconOnly) }
        model.onRefresh?.let { onRefresh -> DockedRefreshButton(model.isRefreshing, onRefresh) }
    }
}

@Composable
private fun DockedActionPill(
    action: DockedSubBarAction,
    iconOnly: Boolean = false,
) {
    val active = action.active
    val shape = if (iconOnly) CircleShape else ConsoleGlassTokens.PillShape
    Surface(
        shape = shape,
        color = if (active) ConsoleGlassTokens.selectedPillSurfaceColor() else ConsoleGlassTokens.pillSurfaceColor(),
        border =
            BorderStroke(
                1.dp,
                if (active) {
                    ConsoleGlassTokens.primaryAccent().copy(alpha = 0.65f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                },
            ),
        modifier =
            Modifier
                .let { if (iconOnly) it.size(28.dp) else it }
                .clip(shape)
                .focusProperties { canFocus = false }
                .pointerInput(action.enabled, action.onClick) {
                    detectTapGestures { if (action.enabled) action.onClick() }
                },
    ) {
        if (iconOnly) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = action.icon,
                    contentDescription = action.label,
                    tint = if (active) ConsoleGlassTokens.primaryAccent() else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp),
                )
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Icon(
                    imageVector = action.icon,
                    contentDescription = action.label,
                    tint = if (active) ConsoleGlassTokens.primaryAccent() else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = if (active) "${action.label} •" else action.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun DockedRefreshButton(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = ConsoleGlassTokens.pillSurfaceColor(),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier =
            Modifier
                .size(28.dp)
                .clip(CircleShape)
                .focusProperties { canFocus = false }
                .pointerInput(isRefreshing, onRefresh) {
                    detectTapGestures { if (!isRefreshing) onRefresh() }
                },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = stringResource(R.string.ui_refresh),
                tint =
                    if (isRefreshing) {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

@Composable
private fun SubBarTabPill(
    entry: SubTabPillEntry,
    isCompactPortrait: Boolean,
) {
    val bgColor by animateColorAsState(
        targetValue =
            if (entry.selected) {
                ConsoleGlassTokens.primaryAccent().copy(alpha = 0.22f)
            } else {
                Color.Transparent
            },
        animationSpec = tween(160),
        label = "subtab_bg",
    )
    val textColor by animateColorAsState(
        targetValue =
            if (entry.selected) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        animationSpec = tween(160),
        label = "subtab_text",
    )
    val label = if (entry.badgeCount > 0) "${entry.label} (${entry.badgeCount})" else entry.label
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .clip(ConsoleGlassTokens.PillShape)
                .background(bgColor)
                .let { mod ->
                    if (entry.selected) {
                        mod.border(
                            BorderStroke(1.dp, ConsoleGlassTokens.primaryAccent().copy(alpha = 0.52f)),
                            ConsoleGlassTokens.PillShape,
                        )
                    } else {
                        mod
                    }
                }.focusProperties { canFocus = false }
                .pointerInput(entry.id, entry.onSelect) { detectTapGestures { entry.onSelect() } }
                .padding(horizontal = if (isCompactPortrait) 9.dp else 12.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (entry.selected) FontWeight.Bold else FontWeight.Medium,
            color = textColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SubBarKeycapChip(
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = ConsoleGlassTokens.primaryAccent().copy(alpha = 0.12f),
        border = BorderStroke(1.dp, ConsoleGlassTokens.primaryAccent().copy(alpha = 0.40f)),
        modifier =
            Modifier
                .clip(RoundedCornerShape(6.dp))
                .focusProperties { canFocus = false }
                .pointerInput(label, onClick) { detectTapGestures { onClick() } },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = ConsoleGlassTokens.primaryAccent(),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun DockedBreadcrumbPill(model: DockedSubBarModel.Breadcrumb) {
    Surface(
        shape = ConsoleGlassTokens.PillShape,
        color = ConsoleGlassTokens.surfaceColor(),
        border = BorderStroke(1.dp, ConsoleGlassTokens.borderBrush()),
        modifier =
            Modifier
                .height(34.dp)
                .clip(ConsoleGlassTokens.PillShape)
                .focusProperties { canFocus = false }
                .pointerInput(model.onBack) { detectTapGestures { model.onBack() } },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.ui_back_to, model.parentLabel),
                tint = ConsoleGlassTokens.primaryAccent(),
                modifier = Modifier.size(15.dp),
            )
            if (!model.platformSlug.isNullOrBlank()) {
                SystemIconBadge(
                    slug = model.platformSlug,
                    customIconPath = model.customIconPath,
                    size = 18.dp,
                )
            }
            Text(
                text = model.currentLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!model.itemCountLabel.isNullOrBlank()) {
                Spacer(Modifier.width(2.dp))
                Text(
                    text = "• ${model.itemCountLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
