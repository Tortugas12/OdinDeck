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
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.data.jellyfin.offline.LocalFolderScanStatus
import dev.odindeck.launcher.data.jellyfin.offline.LocalVideoFile
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.input.launchScrollToHeader
import dev.odindeck.launcher.ui.input.scrollToTopFromFirstRow
import dev.odindeck.launcher.ui.input.shouldScrollToHeaderOnUp
import kotlinx.coroutines.launch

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
    headerContent: (@Composable () -> Unit)? = null,
) {
    val videos = downloadsState.localVideos
    if (videos.isEmpty()) {
        LocalMediaEmptyState(
            downloadsState = downloadsState,
            onOpenSettings = onOpenSettings,
            onRefreshLocal = onRefreshLocal,
            headerContent = headerContent,
            modifier = modifier,
        )
        return
    }
    val clampedCols = gridColumns.coerceIn(2, 5)
    val gridState = rememberLazyGridState()
    val coroutineScope = rememberCoroutineScope()
    val isScrolledPastTop = {
        shouldScrollToHeaderOnUp(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset)
    }
    val scrollUpModifier =
        Modifier.scrollToTopFromFirstRow(
            isScrolledPastTop = isScrolledPastTop,
            onScrollToTop = { coroutineScope.launch { gridState.animateScrollToItem(0) } },
            onScrollToHeaderOnUp = {
                coroutineScope.launchScrollToHeader({ gridState.animateScrollToItem(0) }, headerFocusRequester)
            },
        )
    LazyVerticalGrid(
        state = gridState,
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
        if (headerContent != null) {
            item(key = "local_media_header", span = { GridItemSpan(maxLineSpan) }) {
                headerContent()
            }
        }
        if (downloadsState.isScanning) {
            item(key = "local_media_scanning", span = { GridItemSpan(maxLineSpan) }) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
        itemsIndexed(videos, key = { _, item -> item.id }) { index, video ->
            val cardModifier =
                Modifier
                    .let { if (index == 0) it.focusRequester(firstItemFocusRequester) else it }
                    .let { if (index < clampedCols) it.then(scrollUpModifier) else it }
            LocalVideoCard(
                video = video,
                onClick = { onPlayLocalVideo(video) },
                modifier = cardModifier,
            )
        }
    }
}

@Composable
private fun LocalMediaEmptyState(
    downloadsState: JellyfinDownloadsUiState,
    onOpenSettings: () -> Unit,
    onRefreshLocal: () -> Unit,
    headerContent: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val isScanError = downloadsState.scanStatus != LocalFolderScanStatus.OK
    val title =
        when (downloadsState.scanStatus) {
            LocalFolderScanStatus.NO_FOLDER -> "No Local Video Folder selected"
            LocalFolderScanStatus.PERMISSION_REVOKED -> "Folder permission revoked"
            LocalFolderScanStatus.FOLDER_UNAVAILABLE -> "Local Video Folder unavailable"
            LocalFolderScanStatus.OK -> "No local videos found"
        }
    val message =
        if (isScanError) {
            downloadsState.scanMessage ?: "Pick a Local Video Folder in Settings → Jellyfin Media."
        } else {
            "Download items from Jellyfin or drop .mp4, .mkv, .webm, .m4v, .avi, or .mov files into your Local Video Folder."
        }
    Column(modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        headerContent?.invoke()
        if (downloadsState.isScanning) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        ConsoleEmptyStateCard(
            icon = if (isScanError) Icons.Rounded.FolderOff else Icons.Rounded.Movie,
            title = title,
            message = message,
            primaryActionLabel =
                if (isScanError) {
                    stringResource(
                        R.string.ui_open_jellyfin_settings,
                    )
                } else {
                    stringResource(R.string.ui_rescan_folder)
                },
            onPrimaryAction = if (isScanError) onOpenSettings else onRefreshLocal,
        )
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
                        text = stringResource(if (video.isFromJellyfin) R.string.ui_jellyfin else R.string.ui_local_file),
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
                Text(
                    if (video.resumePositionMs >
                        0L
                    ) {
                        stringResource(R.string.ui_resume_offline)
                    } else {
                        stringResource(R.string.ui_play_offline)
                    },
                )
            }
        }
    }
}
