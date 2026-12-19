package dev.odindeck.launcher.ui.jellyfin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.data.jellyfin.offline.LocalFolderScanStatus
import dev.odindeck.launcher.data.jellyfin.offline.LocalVideoFile
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTonalButton

@Composable
fun LocalMediaTabContent(
    downloadsState: JellyfinDownloadsUiState,
    gridColumns: Int,
    firstItemFocusRequester: FocusRequester,
    headerFocusRequester: FocusRequester?,
    onPlayLocalVideo: (LocalVideoFile) -> Unit,
    onOpenSettings: () -> Unit,
    onRefreshLocal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val videos = downloadsState.localVideos
    if (downloadsState.isScanning) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
    if (downloadsState.scanStatus != LocalFolderScanStatus.OK && videos.isEmpty()) {
        val title =
            when (downloadsState.scanStatus) {
                LocalFolderScanStatus.NO_FOLDER -> "No Local Video Folder selected"
                LocalFolderScanStatus.PERMISSION_REVOKED -> "Folder permission revoked"
                LocalFolderScanStatus.FOLDER_UNAVAILABLE -> "Local Video Folder unavailable"
                LocalFolderScanStatus.OK -> ""
            }
        ConsoleEmptyStateCard(
            icon = Icons.Rounded.FolderOff,
            title = title,
            message = downloadsState.scanMessage ?: "Pick a Local Video Folder in Settings → Jellyfin Media.",
            primaryActionLabel = "Open Jellyfin Settings",
            onPrimaryAction = onOpenSettings,
            modifier = modifier,
        )
        return
    }
    if (videos.isEmpty()) {
        ConsoleEmptyStateCard(
            icon = Icons.Rounded.Movie,
            title = "No local videos found",
            message = "Download items from Jellyfin or drop .mp4, .mkv, .webm, .m4v, .avi, or .mov files into your Local Video Folder.",
            primaryActionLabel = "Rescan Folder",
            onPrimaryAction = onRefreshLocal,
            modifier = modifier,
        )
        return
    }
    val clampedCols = gridColumns.coerceIn(2, 5)
    LazyVerticalGrid(
        columns = GridCells.Fixed(clampedCols),
        contentPadding =
            PaddingValues(
                horizontal = ConsoleScreenChrome.ScreenHorizontalPadding,
                vertical = 10.dp,
            ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        itemsIndexed(videos, key = { _, item -> item.id }) { index, video ->
            val cardModifier =
                Modifier
                    .let { if (index == 0) it.focusRequester(firstItemFocusRequester) else it }
                    .let {
                        if (index < clampedCols && headerFocusRequester != null) {
                            it.focusProperties { up = headerFocusRequester }
                        } else {
                            it
                        }
                    }
            LocalVideoCard(
                video = video,
                onClick = { onPlayLocalVideo(video) },
                modifier = cardModifier,
            )
        }
    }
}

@Composable
private fun LocalVideoCard(
    video: LocalVideoFile,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color =
                        if (video.isFromJellyfin) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                ) {
                    Text(
                        text = if (video.isFromJellyfin) "Jellyfin" else "Local File",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                video.formatLabel?.let { fmt ->
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = fmt,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = video.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            video.seriesName?.takeIf { it.isNotBlank() }?.let { series ->
                val ep =
                    if (video.seasonNumber != null && video.episodeNumber != null) {
                        " S${video.seasonNumber}E${video.episodeNumber}"
                    } else {
                        ""
                    }
                Text(
                    text = "$series$ep",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ConsoleTonalButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
                Text(if (video.resumePositionMs > 0L) "Resume Offline" else "Play Offline")
            }
        }
    }
}
