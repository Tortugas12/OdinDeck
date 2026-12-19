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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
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
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadRecord
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadStatus
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.jellyfin.JellyfinDownloadsUiState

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
    val hasFinished =
        downloads.any {
            it.status == JellyfinOfflineDownloadStatus.COMPLETED ||
                it.status == JellyfinOfflineDownloadStatus.FAILED ||
                it.status == JellyfinOfflineDownloadStatus.CANCELLED
        }
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding, vertical = 4.dp),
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
                    modifier = Modifier.focusRequester(contentFirstFocus).focusProperties { up = headerFirstFocus },
                ) {
                    Text("Clear Finished")
                }
            }
        }
        LazyColumn(
            contentPadding =
                PaddingValues(
                    horizontal = ConsoleScreenChrome.ScreenHorizontalPadding,
                    vertical = 8.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(downloads, key = { _, item -> item.id }) { index, record ->
                val isFirstInteractive = !hasFinished && index == 0
                JellyfinDownloadRowCard(
                    record = record,
                    callbacks = callbacks,
                    firstActionFocus = if (isFirstInteractive) contentFirstFocus else null,
                    upFocus = if (isFirstInteractive) headerFirstFocus else null,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JellyfinDownloadRowCard(
    record: JellyfinOfflineDownloadRecord,
    callbacks: JellyfinDownloadsCallbacks,
    firstActionFocus: FocusRequester?,
    upFocus: FocusRequester?,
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
                FormatPill(record.format.displayLabel)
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
                upFocus = upFocus,
            )
        }
    }
}

@Composable
private fun FormatPill(label: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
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
    val speedText = if (record.speedBytesPerSec > 0L) " • ${formatRedumpSpeed(record.speedBytesPerSec)}" else ""
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "${record.status.name} • $sizeText$speedText",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        if (record.format.supportsRangeResume) {
            Text(
                text = "Resumable",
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
    upFocus: FocusRequester?,
) {
    val firstModifier =
        Modifier
            .let { if (firstActionFocus != null) it.focusRequester(firstActionFocus) else it }
            .let { if (upFocus != null) it.focusProperties { up = upFocus } else it }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        when (record.status) {
            JellyfinOfflineDownloadStatus.DOWNLOADING,
            JellyfinOfflineDownloadStatus.QUEUED,
            -> {
                ConsoleTonalButton(onClick = { callbacks.onPause(record.id) }, modifier = firstModifier) {
                    Text("Pause")
                }
                ConsoleOutlinedButton(onClick = { callbacks.onCancel(record.id) }) {
                    Text("Cancel")
                }
            }
            JellyfinOfflineDownloadStatus.PAUSED,
            JellyfinOfflineDownloadStatus.FAILED,
            -> {
                ConsoleTonalButton(onClick = { callbacks.onResume(record.id) }, modifier = firstModifier) {
                    Text("Resume")
                }
                ConsoleOutlinedButton(onClick = { callbacks.onCancel(record.id) }) {
                    Text("Cancel")
                }
                ConsoleOutlinedButton(onClick = { callbacks.onRemove(record.id) }) {
                    Text("Remove")
                }
            }
            JellyfinOfflineDownloadStatus.COMPLETED -> {
                ConsoleTonalButton(onClick = { callbacks.onPlayOffline(record) }, modifier = firstModifier) {
                    Text("Play Offline")
                }
                ConsoleOutlinedButton(onClick = { callbacks.onRemove(record.id) }) {
                    Text("Remove")
                }
            }
            JellyfinOfflineDownloadStatus.CANCELLED -> {
                ConsoleOutlinedButton(onClick = { callbacks.onRemove(record.id) }, modifier = firstModifier) {
                    Text("Remove")
                }
            }
        }
    }
}
