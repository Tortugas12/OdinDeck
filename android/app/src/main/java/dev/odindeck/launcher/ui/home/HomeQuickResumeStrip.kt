package dev.odindeck.launcher.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing

@Composable
internal fun QuickResumeStrip(
    lastArtemisHostLabel: String?,
    latestMediaItem: JellyfinMediaItem?,
    onWakePc: () -> Unit,
    onOpenMediaItem: (JellyfinMediaItem) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!lastArtemisHostLabel.isNullOrBlank()) {
            QuickResumeCard(
                icon = Icons.Rounded.Computer,
                label = stringResource(R.string.pc_streaming_host),
                title = lastArtemisHostLabel,
                onClick = onWakePc,
                modifier = Modifier.weight(1f),
            )
        }
        if (latestMediaItem != null) {
            val mediaTitle =
                latestMediaItem.seriesName?.takeIf { it.isNotBlank() }?.let { "$it · ${latestMediaItem.title}" }
                    ?: latestMediaItem.title
            QuickResumeCard(
                icon = Icons.Rounded.LiveTv,
                label = stringResource(R.string.ui_continue_watching_2),
                title = mediaTitle,
                onClick = { onOpenMediaItem(latestMediaItem) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun QuickResumeCard(
    icon: ImageVector,
    label: String,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(16.dp)
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier =
            modifier
                .heightIn(min = 52.dp)
                .consoleFocusRing(
                    isFocused = focused,
                    cornerRadius = 16.dp,
                    primaryColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.secondary,
                ).consoleClickable(cornerRadius = 16.dp, interactionSource = interactionSource, onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = stringResource(R.string.ui_resume),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

internal fun homeScreenContentPadding(bottomDockClearanceDp: Int = 0): PaddingValues =
    PaddingValues(
        start = ConsoleScreenChrome.ScreenHorizontalPadding,
        end = ConsoleScreenChrome.ScreenHorizontalPadding,
        top = ConsoleScreenChrome.ScreenTopPadding,
        bottom = ConsoleScreenChrome.ScreenBottomClearance + bottomDockClearanceDp.dp,
    )
