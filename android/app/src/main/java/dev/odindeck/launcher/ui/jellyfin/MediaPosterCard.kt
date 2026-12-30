package dev.odindeck.launcher.ui.jellyfin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.R
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.ui.components.resolveEffectiveGridColumns
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing

internal const val MEDIA_POSTER_GRID_SPACING_DP = 12

internal fun resolveMediaPosterCardWidth(
    availableWidth: Dp,
    gridColumns: Int,
    isCompactPortrait: Boolean,
): Dp {
    val cols = resolveEffectiveGridColumns(gridColumns, isCompactPortrait = isCompactPortrait).coerceIn(2, 7)
    val totalSpacing = (MEDIA_POSTER_GRID_SPACING_DP * (cols - 1)).dp
    return ((availableWidth - totalSpacing) / cols).coerceIn(112.dp, 220.dp)
}

@Composable
internal fun MediaPosterCard(
    item: JellyfinMediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isStreaming: Boolean = true,
    isLocal: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onFocused: (() -> Unit)? = null,
) {
    val pack = dev.odindeck.launcher.ui.theme.LocalThemePack.current
    val onFocusTick = dev.odindeck.launcher.ui.input.LocalConsoleFocusTick.current
    val cornerRadius = pack.cardCornerRadiusDp.dp
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(focused) {
        if (focused) {
            onFocusTick()
            onFocused?.invoke()
        }
    }
    val subtitle = remember(item) { buildMediaCardSubtitle(item) }
    Column(
        modifier =
            modifier.consoleClickable(
                cornerRadius = cornerRadius,
                interactionSource = interactionSource,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        Surface(
            shape = RoundedCornerShape(cornerRadius),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = if (!focused) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.68f)
                    .consoleFocusRing(focused, cornerRadius, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary),
        ) {
            MediaPosterCardArtwork(item = item, isStreaming = isStreaming, isLocal = isLocal)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MediaPosterCardArtwork(
    item: JellyfinMediaItem,
    isStreaming: Boolean,
    isLocal: Boolean,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        if (item.primaryImageUrl != null) {
            AsyncImage(
                model = item.primaryImageUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Movie,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(36.dp).align(Alignment.Center),
            )
        }
        if (isStreaming || isLocal) {
            MediaSourceBadgesRow(
                isStreaming = isStreaming,
                isLocal = isLocal,
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
            )
        }
        if (item.isPlayed) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = stringResource(R.string.ui_watched),
                tint = MaterialTheme.colorScheme.primary,
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(20.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.6f)),
            )
        }
        if (item.playedPercentage > 0f && !item.isPlayed) {
            LinearProgressIndicator(
                progress = { (item.playedPercentage / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp),
            )
        }
    }
}

@Composable
private fun MediaSourceBadgesRow(
    isStreaming: Boolean,
    isLocal: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = modifier) {
        if (isStreaming) {
            MediaSourceBadge("Streaming", Color.Black.copy(alpha = 0.68f), Color.White)
        }
        if (isLocal) {
            MediaSourceBadge(
                "Local",
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
                MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun MediaSourceBadge(
    label: String,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = containerColor,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
        )
    }
}

internal fun buildMediaCardSubtitle(item: JellyfinMediaItem): String =
    when {
        item.seriesName != null && item.seasonNumber != null && item.episodeNumber != null ->
            "${item.seriesName} · S${item.seasonNumber}E${item.episodeNumber}"
        item.year != null -> item.year.toString()
        else -> ""
    }
