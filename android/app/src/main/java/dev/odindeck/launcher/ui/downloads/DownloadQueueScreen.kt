package dev.odindeck.launcher.ui.downloads

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.db.DownloadTaskEntity
import dev.odindeck.launcher.data.download.DownloadProgress
import dev.odindeck.launcher.data.download.DownloadTelemetrySnapshot
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadRecord
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.input.LocalFocusMemoryStore
import dev.odindeck.launcher.ui.input.LocalStageFocusRestoreEpoch
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import dev.odindeck.launcher.ui.theme.LocalThemePack

private const val DOWNLOADS_SCREEN_KEY = "tab:DOWNLOADS"

private fun DownloadTaskEntity.isFinishedStatus(): Boolean =
    status == DownloadStatus.COMPLETED.name ||
        status == DownloadStatus.FAILED.name ||
        status == DownloadStatus.CANCELLED.name

@Composable
fun DownloadQueueScreen(
    tasks: List<DownloadTaskEntity>,
    liveProgress: Map<String, DownloadProgress>,
    freeStorageBytes: Long,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onCancel: (String) -> Unit,
    modifier: Modifier = Modifier,
    telemetry: DownloadTelemetrySnapshot = DownloadTelemetrySnapshot(),
    onClearFinished: () -> Unit = {},
    onRemove: (String) -> Unit = {},
    jellyfinDownloads: List<JellyfinOfflineDownloadRecord> = emptyList(),
    jellyfinCallbacks: JellyfinDownloadsCallbacks = JellyfinDownloadsCallbacks(),
    headerContent: (@Composable () -> Unit)? = null,
    headerFirstFocus: FocusRequester? = null,
    contentFirstFocus: FocusRequester? = null,
) {
    val unifiedItems =
        remember(tasks, liveProgress, jellyfinDownloads) {
            mergeDeviceDownloads(tasks, liveProgress, jellyfinDownloads)
        }
    val combinedTelemetry =
        remember(telemetry, jellyfinDownloads) {
            combineDeviceDownloadTelemetry(telemetry, jellyfinDownloads)
        }
    val hasFinishedTasks =
        remember(tasks, jellyfinDownloads) {
            tasks.any { it.isFinishedStatus() } || jellyfinDownloads.any { it.isFinishedStatus() }
        }
    val focusMemory = LocalFocusMemoryStore.current
    val saved = remember { focusMemory.get(DOWNLOADS_SCREEN_KEY) }
    val listState =
        rememberLazyListState(
            initialFirstVisibleItemIndex = saved?.firstVisibleItemIndex ?: 0,
            initialFirstVisibleItemScrollOffset = saved?.firstVisibleItemScrollOffset ?: 0,
        )
    DisposableEffect(listState) {
        onDispose {
            focusMemory.recordScroll(
                DOWNLOADS_SCREEN_KEY,
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
            )
        }
    }
    val stageRestoreEpoch = LocalStageFocusRestoreEpoch.current
    val targetIndex =
        remember(unifiedItems, stageRestoreEpoch) {
            focusMemory.resolveTargetIndex(DOWNLOADS_SCREEN_KEY, unifiedItems.map { it.key })
        }
    val initialFocus = contentFirstFocus ?: remember { FocusRequester() }
    RequestInitialFocus(focusRequester = initialFocus, key = "tab:DOWNLOADS", enabled = unifiedItems.isNotEmpty())

    LazyColumn(
        state = listState,
        contentPadding = ConsoleScreenChrome.ListContentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding),
    ) {
        if (headerContent != null) {
            item(key = "downloads_sub_tab_header") {
                headerContent()
            }
        }
        item(key = "device_downloads_stats_header") {
            SteamDownloadStatsHeader(
                telemetry = combinedTelemetry,
                freeStorageBytes = freeStorageBytes,
                hasFinishedTasks = hasFinishedTasks,
                onClearFinished = {
                    onClearFinished()
                    jellyfinCallbacks.onClearFinished()
                },
                modifier = if (headerContent == null) Modifier.padding(top = ConsoleScreenChrome.ScreenTopPadding) else Modifier,
            )
        }
        if (unifiedItems.isEmpty()) {
            item(key = "device_downloads_empty") {
                ConsoleEmptyStateCard(
                    icon = Icons.Rounded.Download,
                    title = "No Active Downloads",
                    message = "Download ROMs from RomM or offline movies/episodes from Jellyfin to track progress here.",
                )
            }
        } else {
            itemsIndexed(unifiedItems, key = { _, item -> item.key }) { index, item ->
                val isTarget = index == targetIndex
                val upFocus = if (index == 0) headerFirstFocus else null
                DeviceDownloadRow(
                    item = item,
                    onPause = onPause,
                    onResume = onResume,
                    onCancel = onCancel,
                    onRemove = onRemove,
                    jellyfinCallbacks = jellyfinCallbacks,
                    primaryFocus = if (isTarget) initialFocus else null,
                    upFocus = upFocus,
                    onFocused = { focusMemory.recordFocus(DOWNLOADS_SCREEN_KEY, item.key) },
                )
            }
        }
    }
}

@Composable
private fun DeviceDownloadRow(
    item: DeviceDownloadItem,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onCancel: (String) -> Unit,
    onRemove: (String) -> Unit,
    jellyfinCallbacks: JellyfinDownloadsCallbacks,
    primaryFocus: FocusRequester?,
    upFocus: FocusRequester?,
    onFocused: () -> Unit,
) {
    when (item) {
        is DeviceDownloadItem.Romm -> {
            val downloaded = item.progress?.bytesDownloaded ?: item.task.bytesDownloaded
            val total = item.progress?.totalBytes ?: item.task.totalBytes
            val fraction = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
            DownloadTaskCard(
                task = item.task,
                fraction = fraction,
                bytesPerSec = item.progress?.bytesPerSec ?: 0L,
                onPause = onPause,
                onResume = onResume,
                onCancel = onCancel,
                onRemove = onRemove,
                onFocused = onFocused,
                primaryFocus = primaryFocus,
                upFocus = upFocus,
            )
        }
        is DeviceDownloadItem.Jellyfin ->
            JellyfinDownloadRowCard(
                record = item.record,
                callbacks = jellyfinCallbacks,
                firstActionFocus = primaryFocus,
                upFocus = upFocus,
                onFocused = onFocused,
            )
    }
}

@Composable
private fun DownloadTaskCard(
    task: DownloadTaskEntity,
    fraction: Float,
    bytesPerSec: Long,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onCancel: (String) -> Unit,
    onRemove: (String) -> Unit,
    onFocused: () -> Unit,
    primaryFocus: FocusRequester?,
    upFocus: FocusRequester?,
) {
    val pack = LocalThemePack.current
    var cardHasFocus by remember { mutableStateOf(false) }
    val cornerRadius = ConsoleScreenChrome.CardCornerRadius

    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = pack.surfaceOpacity),
        border = if (!cardHasFocus) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
        modifier =
            Modifier
                .fillMaxWidth()
                .consoleFocusRing(
                    isFocused = cardHasFocus,
                    cornerRadius = cornerRadius,
                    primaryColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.secondary,
                ).onFocusChanged {
                    cardHasFocus = it.hasFocus
                    if (it.hasFocus) onFocused()
                },
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = task.gameTitle,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                DeviceSourceBadge(label = "RomM", isJellyfin = false)
            }
            val statusLabel =
                if (task.status == DownloadStatus.DOWNLOADING.name && bytesPerSec > 0L) {
                    "${task.status} • ${formatDownloadSpeed(bytesPerSec)}"
                } else {
                    task.status
                }
            Text(statusLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            task.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            DownloadTaskActionsRow(
                task = task,
                onPause = onPause,
                onResume = onResume,
                onCancel = onCancel,
                onRemove = onRemove,
                primaryFocus = primaryFocus,
                upFocus = upFocus,
            )
        }
    }
}

@Composable
private fun DownloadTaskActionsRow(
    task: DownloadTaskEntity,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onCancel: (String) -> Unit,
    onRemove: (String) -> Unit,
    primaryFocus: FocusRequester?,
    upFocus: FocusRequester?,
) {
    val upMod = if (upFocus != null) Modifier.focusProperties { up = upFocus } else Modifier
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val canPause = task.status == DownloadStatus.DOWNLOADING.name || task.status == DownloadStatus.QUEUED.name
        val canResume = task.status == DownloadStatus.PAUSED.name || task.status == DownloadStatus.FAILED.name
        val canCancel = task.status != DownloadStatus.COMPLETED.name && task.status != DownloadStatus.CANCELLED.name
        val canRemove = task.isFinishedStatus()
        if (canPause) {
            ConsoleTonalButton(
                onClick = { onPause(task.taskId) },
                focusRequester = primaryFocus,
                modifier = upMod,
            ) { Text("Pause") }
        }
        if (canResume) {
            ConsoleTonalButton(
                onClick = { onResume(task.taskId) },
                focusRequester = if (!canPause) primaryFocus else null,
                modifier = upMod,
            ) { Text("Resume") }
        }
        if (canCancel) {
            ConsoleOutlinedButton(
                onClick = { onCancel(task.taskId) },
                focusRequester = if (!canPause && !canResume) primaryFocus else null,
                modifier = upMod,
            ) { Text("Cancel") }
        }
        if (canRemove) {
            ConsoleOutlinedButton(
                onClick = { onRemove(task.taskId) },
                focusRequester = if (!canPause && !canResume && !canCancel) primaryFocus else null,
                modifier = upMod,
            ) { Text("Remove") }
        }
    }
}
