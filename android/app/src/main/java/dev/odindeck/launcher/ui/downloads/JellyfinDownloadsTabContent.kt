package dev.odindeck.launcher.ui.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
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
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadRecord
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadStatus
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.input.launchScrollToHeader
import dev.odindeck.launcher.ui.input.scrollToTopFromFirstRow
import dev.odindeck.launcher.ui.input.shouldScrollToHeaderOnUp
import dev.odindeck.launcher.ui.jellyfin.JellyfinDownloadsUiState
import kotlinx.coroutines.launch

internal fun JellyfinOfflineDownloadRecord.isFinishedStatus(): Boolean =
    status == JellyfinOfflineDownloadStatus.COMPLETED ||
        status == JellyfinOfflineDownloadStatus.FAILED ||
        status == JellyfinOfflineDownloadStatus.CANCELLED

@Composable
internal fun DeviceSourceBadge(
    label: String,
    isJellyfin: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color =
            if (isJellyfin) {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f)
            } else {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
            },
        modifier = modifier,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color =
                if (isJellyfin) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onPrimaryContainer
                },
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun JellyfinDownloadsTabContent(
    state: JellyfinDownloadsUiState,
    callbacks: JellyfinDownloadsCallbacks,
    headerFirstFocus: FocusRequester,
    contentFirstFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val downloads = state.downloads
    if (downloads.isEmpty()) {
        ConsoleEmptyStateCard(
            icon = Icons.Rounded.Download,
            title = "No Jellyfin offline downloads",
            message = "Open any movie or episode in Media and choose Download Offline to watch without Wi-Fi.",
            modifier = modifier,
        )
        return
    }
    val hasFinished = downloads.any { it.isFinishedStatus() }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val isScrolledPastTop = {
        shouldScrollToHeaderOnUp(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
    }
    val scrollToHeader: () -> Unit = {
        coroutineScope.launchScrollToHeader({ listState.animateScrollToItem(0) }, headerFirstFocus)
    }
    val scrollUpModifier =
        Modifier.scrollToTopFromFirstRow(
            isScrolledPastTop = isScrolledPastTop,
            onScrollToTop = { coroutineScope.launch { listState.animateScrollToItem(0) } },
            onScrollToHeaderOnUp = scrollToHeader,
        )
    LazyColumn(
        state = listState,
        contentPadding =
            PaddingValues(
                horizontal = ConsoleScreenChrome.ScreenHorizontalPadding,
                vertical = 8.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        item(key = "jellyfin_downloads_summary") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            ) {
                Text(
                    text = "${downloads.size} item(s) • ${if (state.wifiOnly) "Wi-Fi Only" else "Any Network"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (hasFinished) {
                    ConsoleOutlinedButton(
                        onClick = callbacks.onClearFinished,
                        modifier = Modifier.focusRequester(contentFirstFocus).then(scrollUpModifier),
                    ) {
                        Text(stringResource(R.string.ui_clear_completed))
                    }
                }
            }
        }
        itemsIndexed(downloads, key = { _, item -> item.id }) { index, record ->
            val isFirstInteractive = !hasFinished && index == 0
            JellyfinDownloadRowCard(
                record = record,
                callbacks = callbacks,
                firstActionFocus = if (isFirstInteractive) contentFirstFocus else null,
                upModifier = if (index == 0) scrollUpModifier else Modifier,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun JellyfinDownloadRowCard(
    record: JellyfinOfflineDownloadRecord,
    callbacks: JellyfinDownloadsCallbacks,
    firstActionFocus: FocusRequester?,
    upModifier: Modifier = Modifier,
    onFocused: () -> Unit = {},
) {
    Surface(
        shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    record.seriesName?.takeIf { it.isNotBlank() }?.let { series ->
                        val ep =
                            if (record.seasonNumber != null && record.episodeNumber != null) {
                                " • S${record.seasonNumber}E${record.episodeNumber}"
                            } else {
                                ""
                            }
                        Text(
                            text = "$series$ep",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = record.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                DeviceSourceBadge(label = "Jellyfin • ${record.format.displayLabel}", isJellyfin = true)
            }
            if (record.isActiveOrQueued || record.status == JellyfinOfflineDownloadStatus.PAUSED) {
                if (record.totalBytes > 0L || record.estimatedTotalBytes > 0L) {
                    LinearProgressIndicator(
                        progress = { record.progressFraction },
                        modifier = Modifier.fillMaxWidth().height(5.dp),
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(5.dp),
                    )
                }
            }
            DownloadMetaLine(record)
            record.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            DownloadActionButtons(
                record = record,
                callbacks = callbacks,
                firstActionFocus = firstActionFocus,
                upModifier = upModifier,
                onFocused = onFocused,
            )
        }
    }
}

@Composable
private fun DownloadMetaLine(record: JellyfinOfflineDownloadRecord) {
    val sizeText =
        when {
            record.totalBytes > 0L ->
                "${formatRedumpBytes(record.bytesDownloaded)} / ${formatRedumpBytes(record.totalBytes)}"
            record.estimatedTotalBytes > 0L -> {
                val pct = (record.progressFraction * 100f).toInt().coerceIn(0, 99)
                "${formatRedumpBytes(record.bytesDownloaded)} / ~${formatRedumpBytes(record.estimatedTotalBytes)} • $pct% (estimated)"
            }
            else -> formatRedumpBytes(record.bytesDownloaded)
        }
    val effectiveTotal = if (record.totalBytes > 0L) record.totalBytes else record.estimatedTotalBytes
    val speedText = if (record.speedBytesPerSec > 0L) " • ${formatRedumpSpeed(record.speedBytesPerSec)}" else ""
    val etaText =
        if (record.status == JellyfinOfflineDownloadStatus.DOWNLOADING && effectiveTotal > record.bytesDownloaded) {
            formatEtaSeconds(
                remainingBytes = effectiveTotal - record.bytesDownloaded,
                bytesPerSec = record.speedBytesPerSec,
            )?.let { " • $it left" }.orEmpty()
        } else {
            ""
        }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "${record.status.name} • $sizeText$speedText$etaText",
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
        )
        Spacer(Modifier.weight(1f))
        if (record.format.supportsRangeResume) {
            Text(
                text = stringResource(R.string.ui_resumable),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DownloadActionButtons(
    record: JellyfinOfflineDownloadRecord,
    callbacks: JellyfinDownloadsCallbacks,
    firstActionFocus: FocusRequester?,
    upModifier: Modifier,
    onFocused: () -> Unit,
) {
    val firstModifier =
        Modifier
            .let { if (firstActionFocus != null) it.focusRequester(firstActionFocus) else it }
            .then(upModifier)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val isPausable =
            record.status == JellyfinOfflineDownloadStatus.DOWNLOADING ||
                record.status == JellyfinOfflineDownloadStatus.QUEUED
        val isResumable =
            record.status == JellyfinOfflineDownloadStatus.PAUSED ||
                record.status == JellyfinOfflineDownloadStatus.FAILED
        if (isPausable || isResumable) {
            ConsoleTonalButton(
                onClick = { if (isPausable) callbacks.onPause(record.id) else callbacks.onResume(record.id) },
                modifier = firstModifier,
                onFocused = onFocused,
            ) {
                Text(if (isPausable) stringResource(R.string.ui_pause) else stringResource(R.string.ui_resume))
            }
            ConsoleOutlinedButton(onClick = { callbacks.onCancel(record.id) }, onFocused = onFocused) {
                Text(stringResource(R.string.ui_cancel))
            }
            if (isResumable) {
                ConsoleOutlinedButton(onClick = { callbacks.onRemove(record.id) }, onFocused = onFocused) {
                    Text(stringResource(R.string.ui_remove))
                }
            }
            return@FlowRow
        }
        when (record.status) {
            JellyfinOfflineDownloadStatus.COMPLETED -> {
                ConsoleTonalButton(
                    onClick = { callbacks.onPlayOffline(record) },
                    modifier = firstModifier,
                    onFocused = onFocused,
                ) {
                    Text(stringResource(R.string.ui_play_offline))
                }
                ConsoleOutlinedButton(onClick = { callbacks.onRemove(record.id) }, onFocused = onFocused) {
                    Text(stringResource(R.string.ui_remove))
                }
            }
            JellyfinOfflineDownloadStatus.CANCELLED -> {
                ConsoleOutlinedButton(
                    onClick = { callbacks.onRemove(record.id) },
                    modifier = firstModifier,
                    onFocused = onFocused,
                ) {
                    Text(stringResource(R.string.ui_remove))
                }
            }
            JellyfinOfflineDownloadStatus.QUEUED,
            JellyfinOfflineDownloadStatus.DOWNLOADING,
            JellyfinOfflineDownloadStatus.PAUSED,
            JellyfinOfflineDownloadStatus.FAILED,
            -> Unit
        }
    }
}
