package dev.odindeck.launcher.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.ui.companion.SbsDepthPlane
import dev.odindeck.launcher.ui.companion.sbsDepthPlane
import kotlinx.coroutines.delay

private const val XR_RECENTER_TOAST_DURATION_MS = 1_800L

/**
 * Spatial-safe, non-focusable confirmation pill shown briefly whenever the user recenters
 * the XR 3DoF Anchor (e.g. via the L3+R3 chord or Quick Console).
 */
@Composable
fun XrRecenterToastOverlay(
    recenterEpoch: Int,
    modifier: Modifier = Modifier,
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(recenterEpoch) {
        if (recenterEpoch > 0) {
            visible = true
            delay(XR_RECENTER_TOAST_DURATION_MS)
            visible = false
        }
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(initialScale = 0.92f),
        exit = fadeOut() + scaleOut(targetScale = 0.94f),
        modifier =
            modifier
                .sbsDepthPlane(SbsDepthPlane.OVERLAY)
                .focusProperties { canFocus = false },
    ) {
        Surface(
            shape = ConsoleGlassTokens.PillShape,
            color = ConsoleGlassTokens.surfaceColor().copy(alpha = 0.94f),
            border = BorderStroke(1.5.dp, ConsoleGlassTokens.primaryAccent().copy(alpha = 0.65f)),
            shadowElevation = 8.dp,
            modifier = Modifier.focusProperties { canFocus = false },
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CenterFocusStrong,
                    contentDescription = null,
                    tint = ConsoleGlassTokens.primaryAccent(),
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.ui_xr_anchor_recentered),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
