package dev.odindeck.launcher.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.ui.companion.SbsDepthPlane
import dev.odindeck.launcher.ui.companion.sbsDepthPlane
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import dev.odindeck.launcher.ui.input.topmostFocusClamp

/**
 * Reusable top-anchored slide-down filter popup overlay.
 * Renders over a dimmed scrim on [SbsDepthPlane.OVERLAY_SCRIM] / [SbsDepthPlane.OVERLAY],
 * showing a header with live match count, quick Reset chip, and Done hint.
 */
@Composable
fun FilterPopupOverlay(
    visible: Boolean,
    title: String,
    matchCountLabel: String?,
    hasActiveFilters: Boolean,
    onResetFilters: (() -> Unit)?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val backGlyph = resolveHintButtonLabel("BACK", LocalSwapNintendoButtons.current)
    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(120)),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .sbsDepthPlane(SbsDepthPlane.OVERLAY_SCRIM)
                        .background(ConsoleGlassTokens.PopupScrimColor)
                        .pointerInput(onDismiss) { detectTapGestures { onDismiss() } }
                        .focusProperties { canFocus = false },
            )
        }
        AnimatedVisibility(
            visible = visible,
            enter =
                slideInVertically(
                    animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow),
                    initialOffsetY = { -it },
                ) + fadeIn(tween(160)),
            exit =
                slideOutVertically(
                    animationSpec = tween(150),
                    targetOffsetY = { -it },
                ) + fadeOut(tween(120)),
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .sbsDepthPlane(SbsDepthPlane.OVERLAY)
                    .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding, vertical = 10.dp)
                    .pointerInput(Unit) { detectTapGestures { } },
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().topmostFocusClamp(visible),
            ) {
                FilterPopupHeaderRow(
                    title = title,
                    matchCountLabel = matchCountLabel,
                    hasActiveFilters = hasActiveFilters,
                    backGlyph = backGlyph,
                    onResetFilters = onResetFilters,
                    onDismiss = onDismiss,
                )
                content()
            }
        }
    }
}

@Composable
private fun FilterPopupHeaderRow(
    title: String,
    matchCountLabel: String?,
    hasActiveFilters: Boolean,
    backGlyph: String,
    onResetFilters: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ConsoleGlassTokens.popupSurfaceColor(),
        border = BorderStroke(1.dp, ConsoleGlassTokens.elevatedBorderBrush()),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = null,
                tint = ConsoleGlassTokens.primaryAccent(),
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
            )
            if (!matchCountLabel.isNullOrBlank()) {
                Surface(
                    shape = ConsoleGlassTokens.PillShape,
                    color = ConsoleGlassTokens.primaryAccent().copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, ConsoleGlassTokens.primaryAccent().copy(alpha = 0.42f)),
                ) {
                    Text(
                        text = matchCountLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = ConsoleGlassTokens.primaryAccent(),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            if (hasActiveFilters && onResetFilters != null) {
                ConsoleFilterChip(
                    selected = false,
                    onClick = onResetFilters,
                    leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(14.dp)) },
                    label = { Text(stringResource(R.string.ui_reset), maxLines = 1, softWrap = false) },
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = ConsoleGlassTokens.pillSurfaceColor(),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                modifier = Modifier.pointerInput(onDismiss) { detectTapGestures { onDismiss() } },
            ) {
                Text(
                    text = stringResource(R.string.ui_y_done, backGlyph),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}
