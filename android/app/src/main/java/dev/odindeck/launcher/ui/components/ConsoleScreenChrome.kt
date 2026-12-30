package dev.odindeck.launcher.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.config.LocalBottomDockClearanceDp
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.input.RequestInitialFocus

internal const val COMPACT_PORTRAIT_BREAKPOINT_DP = 600

object ConsoleScreenChrome {
    val ScreenHorizontalPadding = 24.dp
    val ScreenTopPadding = 10.dp
    val ScreenBottomClearance = 72.dp
    val GridSpacing = 12.dp
    val CardCornerRadius = 16.dp
    val TileCornerRadius = 18.dp
    val EmptyCardCornerRadius = 22.dp
    val ListBottomPadding = PaddingValues(bottom = 24.dp)
    val GridContentPadding = PaddingValues(top = 8.dp, bottom = 24.dp, start = 6.dp, end = 6.dp)
    val ListContentPadding = PaddingValues(top = 6.dp, bottom = 24.dp, start = 4.dp, end = 4.dp)
    val RowContentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
}

@Composable
internal fun rememberGridContentPaddingWithDock(): PaddingValues {
    val dockClearanceDp = LocalBottomDockClearanceDp.current
    return remember(dockClearanceDp) {
        PaddingValues(top = 8.dp, bottom = 24.dp + dockClearanceDp.dp, start = 6.dp, end = 6.dp)
    }
}

@Composable
internal fun rememberListContentPaddingWithDock(): PaddingValues {
    val dockClearanceDp = LocalBottomDockClearanceDp.current
    return remember(dockClearanceDp) {
        PaddingValues(top = 6.dp, bottom = 24.dp + dockClearanceDp.dp, start = 4.dp, end = 4.dp)
    }
}

internal fun isCompactWidth(screenWidthDp: Int): Boolean = screenWidthDp < COMPACT_PORTRAIT_BREAKPOINT_DP

internal fun isCompactPortraitWidth(
    screenWidthDp: Int,
    screenHeightDp: Int,
): Boolean = screenWidthDp < COMPACT_PORTRAIT_BREAKPOINT_DP && screenHeightDp > screenWidthDp

@Composable
internal fun rememberIsCompactWidth(): Boolean = isCompactWidth(LocalConfiguration.current.screenWidthDp)

@Composable
internal fun rememberIsCompactPortrait(): Boolean {
    val config = LocalConfiguration.current
    return isCompactPortraitWidth(config.screenWidthDp, config.screenHeightDp)
}

internal fun resolveDisplaySafeZonePaddingDp(
    couchModeActive: Boolean,
    isXr2dActive: Boolean,
): Pair<Int, Int> =
    when {
        couchModeActive -> 32 to 20
        isXr2dActive -> 24 to 16
        else -> 0 to 0
    }

internal fun resolveUltraWideMaxWidthDp(
    screenWidthDp: Int,
    screenHeightDp: Int,
    isSbsActive: Boolean,
): Int? {
    if (isSbsActive || screenHeightDp <= 0) return null
    return if (screenWidthDp.toFloat() / screenHeightDp.toFloat() > 2.4f) 1360 else null
}

internal fun resolveEffectiveGridColumns(
    gridColumns: Int,
    isSystemsScreen: Boolean = false,
    isCompactPortrait: Boolean = false,
): Int {
    if (isCompactPortrait) {
        return if (isSystemsScreen) {
            2
        } else {
            if (gridColumns >= LauncherPreferences.DEFAULT_GRID_COLUMNS) 3 else 2
        }
    }
    return if (isSystemsScreen) {
        gridColumns.coerceIn(LauncherPreferences.MIN_GRID_COLUMNS, 6)
    } else {
        gridColumns.coerceIn(LauncherPreferences.MIN_GRID_COLUMNS, LauncherPreferences.MAX_GRID_COLUMNS)
    }
}

internal fun shouldEnableEmptyStateScroll(
    hasBoundedHeight: Boolean,
    scrollable: Boolean,
): Boolean = hasBoundedHeight && scrollable

@Composable
fun ConsoleTabHeader(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    leadingBadge: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable RowScope.() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f),
        ) {
            if (onBack != null) {
                ConsoleHeaderIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.ui_back),
                    onClick = onBack,
                )
            }
            if (leadingBadge != null) {
                leadingBadge()
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (trailingContent != null) {
            Spacer(Modifier.width(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = trailingContent,
            )
        }
    }
}

@Composable
fun ConsoleHeaderIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
) {
    Surface(
        shape = CircleShape,
        color = ConsoleGlassTokens.pillSurfaceColor(),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier =
            modifier
                .size(40.dp)
                .clip(CircleShape)
                .focusProperties {
                    canFocus = false
                    onEnter = { cancelFocusChange() }
                }.focusGroup()
                .pointerInput(onClick) { detectTapGestures { onClick() } },
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (tint == Color.Unspecified) ConsoleGlassTokens.primaryAccent() else tint,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
fun ConsoleEmptyStateCard(
    icon: ImageVector,
    title: String,
    message: String,
    primaryActionLabel: String? = null,
    onPrimaryAction: (() -> Unit)? = null,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    autoFocusPrimary: Boolean = true,
    scrollable: Boolean = true,
    fillViewport: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val primaryFocus = remember { FocusRequester() }
    if (autoFocusPrimary && primaryActionLabel != null && onPrimaryAction != null) {
        RequestInitialFocus(focusRequester = primaryFocus, key = title)
    }
    val containerModifier =
        if (fillViewport) {
            modifier.fillMaxSize().padding(vertical = 4.dp)
        } else {
            modifier.fillMaxWidth().padding(vertical = 4.dp)
        }

    BoxWithConstraints(
        modifier = containerModifier,
        contentAlignment = Alignment.Center,
    ) {
        val enableScroll = shouldEnableEmptyStateScroll(constraints.hasBoundedHeight, scrollable)
        val isCompactHeight = constraints.hasBoundedHeight && maxHeight < 210.dp
        val verticalPadding = if (isCompactHeight) 8.dp else 16.dp
        val scrollModifier = if (enableScroll) Modifier.verticalScroll(rememberScrollState()) else Modifier
        val contentModifier = scrollModifier.padding(horizontal = 16.dp, vertical = verticalPadding)
        Surface(
            shape = RoundedCornerShape(ConsoleScreenChrome.EmptyCardCornerRadius),
            color = ConsoleGlassTokens.surfaceColor(),
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, ConsoleGlassTokens.borderBrush()),
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
        ) {
            Column(
                modifier = contentModifier,
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 4.dp else 8.dp),
            ) {
                if (!isCompactHeight) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp),
                    )
                }
                Text(
                    text = title,
                    style = if (isCompactHeight) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = message,
                    style = if (isCompactHeight) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (primaryActionLabel != null && onPrimaryAction != null) {
                    if (!isCompactHeight) {
                        Spacer(Modifier.height(2.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ConsoleButton(onClick = onPrimaryAction, focusRequester = primaryFocus) {
                            Text(primaryActionLabel)
                        }
                        if (secondaryActionLabel != null && onSecondaryAction != null) {
                            ConsoleTonalButton(onClick = onSecondaryAction) {
                                Text(secondaryActionLabel)
                            }
                        }
                    }
                }
            }
        }
    }
}
