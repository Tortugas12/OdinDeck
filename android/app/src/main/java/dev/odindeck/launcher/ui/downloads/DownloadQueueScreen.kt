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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.db.DownloadTaskEntity
import dev.odindeck.launcher.data.download.DEFAULT_MAX_CONCURRENT_ROMM_DOWNLOADS
import dev.odindeck.launcher.data.download.DownloadProgress
import dev.odindeck.launcher.data.download.DownloadTelemetrySnapshot
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadRecord
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.rememberListContentPaddingWithDock
import dev.odindeck.launcher.ui.input.LocalFocusMemoryStore
import dev.odindeck.launcher.ui.input.LocalStageFocusRestoreEpoch
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.launchScrollToHeader
import dev.odindeck.launcher.ui.input.scrollToTopFromFirstRow
import dev.odindeck.launcher.ui.input.shouldScrollToHeaderOnUp
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import dev.odindeck.launcher.ui.theme.LocalThemePack
import kotlinx.coroutines.launch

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
    onPrioritize: (String) -> Unit = {},
    telemetry: DownloadTelemetrySnapshot = DownloadTelemetrySnapshot(),
    onClearFinished: () -> Unit = {},
    onRemove: (String) -> Unit = {},
    jellyfinDownloads: List<JellyfinOfflineDownloadRecord> = emptyList(),
    jellyfinCallbacks: JellyfinDownloadsCallbacks = JellyfinDownloadsCallbacks(),
    headerContent: (@Composable () -> Unit)? = null,
    headerFirstFocus: FocusRequester? = null,
    contentFirstFocus: FocusRequester? = null,
    maxConcurrentRommDownloads: Int = DEFAULT_MAX_CONCURRENT_ROMM_DOWNLOADS,
    onMaxConcurrentRommDownloadsChange: ((Int) -> Unit)? = null,
) {
    val unifiedItems =
        remember(tasks, liveProgress, jellyfinDownloads) {
            mergeDeviceDownloads(tasks, liveProgress, jellyfinDownloads)
        }
    val combinedTelemetry = remember(telemetry, jellyfinDownloads) { combineDeviceDownloadTelemetry(telemetry, jellyfinDownloads) }
    val hasFinishedTasks =
        remember(tasks, jellyfinDownloads) { tasks.any { it.isFinishedStatus() } || jellyfinDownloads.any { it.isFinishedStatus() } }
    val focusMemory = LocalFocusMemoryStore.current
    val saved = remember { focusMemory.get(DOWNLOADS_SCREEN_KEY) }
    val listState =
        rememberDownloadQueueListState(
            focusMemory = focusMemory,
            initialIndex = saved?.firstVisibleItemIndex ?: 0,
            initialOffset = saved?.firstVisibleItemScrollOffset ?: 0,
        )
    val stageRestoreEpoch = LocalStageFocusRestoreEpoch.current
    val targetIndex =
        remember(unifiedItems, stageRestoreEpoch) {
            focusMemory.resolveTargetIndex(DOWNLOADS_SCREEN_KEY, unifiedItems.map { it.key })
        }
    val coroutineScope = rememberCoroutineScope()
    val clearCompletedFocus = remember { FocusRequester() }
    val (clearUpMod, firstCardUpMod) =
        rememberDownloadUpModifiers(listState, coroutineScope, headerFirstFocus, clearCompletedFocus, hasFinishedTasks)
    val initialFocus = contentFirstFocus ?: remember { FocusRequester() }
    RequestVisibleDownloadItemFocus(listState, unifiedItems.getOrNull(targetIndex)?.key, initialFocus)
    val completionAnchor =
        rememberCompletionFocusAnchor(
            unifiedItems = unifiedItems,
            listState = listState,
            focusMemory = focusMemory,
            initialFocusedKey = saved?.lastFocusedItemId,
        )

    LazyColumn(
        state = listState,
        contentPadding = rememberListContentPaddingWithDock(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize().padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding),
    ) {
        if (headerContent != null) item(key = "downloads_sub_tab_header") { headerContent() }
        item(key = "device_downloads_stats_header") {
            SteamDownloadStatsHeader(
                telemetry = combinedTelemetry,
                freeStorageBytes = freeStorageBytes,
                hasFinishedTasks = hasFinishedTasks,
                onClearFinished = {
                    onClearFinished()
                    jellyfinCallbacks.onClearFinished()
                },
                clearCompletedFocus = clearCompletedFocus,
                clearCompletedModifier = clearUpMod,
                maxConcurrentRommDownloads = maxConcurrentRommDownloads,
                onMaxConcurrentRommDownloadsChange = onMaxConcurrentRommDownloadsChange,
                modifier = if (headerContent == null) Modifier.padding(top = ConsoleScreenChrome.ScreenTopPadding) else Modifier,
            )
        }
        if (unifiedItems.isEmpty()) {
            item(key = "device_downloads_empty") {
                ConsoleEmptyStateCard(
                    icon = Icons.Rounded.Download,
                    title = stringResource(R.string.ui_no_active_downloads),
                    message = stringResource(R.string.ui_download_roms_from_romm_or_offline_movies_episodes),
                )
            }
        } else {
            itemsIndexed(unifiedItems, key = { _, item -> item.key }) { index, item ->
                DeviceDownloadRow(
                    item = item,
                    onPause = onPause,
                    onResume = onResume,
                    onPrioritize = onPrioritize,
                    onCancel = onCancel,
                    onRemove = onRemove,
                    jellyfinCallbacks = jellyfinCallbacks,
                    primaryFocus = resolveDownloadRowPrimaryFocus(item.key, index, targetIndex, completionAnchor, initialFocus),
                    upModifier = if (index == 0) firstCardUpMod else Modifier,
                    onFocused = { completionAnchor.onFocused(item.key) },
                )
            }
        }
    }
}

private fun resolveDownloadRowPrimaryFocus(
    itemKey: String,
    index: Int,
    targetIndex: Int,
    completionAnchor: CompletionFocusAnchorState,
    initialFocus: FocusRequester,
): FocusRequester? =
    when {
        completionAnchor.pendingTransferKey == itemKey -> completionAnchor.requester
        index == targetIndex -> initialFocus
        else -> null
    }

@Composable
private fun DeviceDownloadRow(
    item: DeviceDownloadItem,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onPrioritize: (String) -> Unit,
    onCancel: (String) -> Unit,
    onRemove: (String) -> Unit,
    jellyfinCallbacks: JellyfinDownloadsCallbacks,
    primaryFocus: FocusRequester?,
    upModifier: Modifier,
    onFocused: () -> Unit,
) {
    when (item) {
        is DeviceDownloadItem.Romm -> {
            val downloaded = item.progress?.bytesDownloaded ?: item.task.bytesDownloaded
            val total = item.progress?.totalBytes ?: item.task.totalBytes
            val fraction = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
            val speed = item.progress?.bytesPerSec ?: 0L
            val statusLabel = buildRommStatusLabel(item.task.status, downloaded, total, speed)
            DownloadTaskCard(
                task = item.task,
                fraction = fraction,
                statusLabel = statusLabel,
                onPause = onPause,
                onResume = onResume,
                onPrioritize = onPrioritize,
                onCancel = onCancel,
                onRemove = onRemove,
                onFocused = onFocused,
                primaryFocus = primaryFocus,
                upModifier = upModifier,
            )
        }
        is DeviceDownloadItem.Jellyfin ->
            JellyfinDownloadRowCard(
                record = item.record,
                callbacks = jellyfinCallbacks,
                firstActionFocus = primaryFocus,
                upModifier = upModifier,
                onFocused = onFocused,
            )
    }
}

private fun buildRommStatusLabel(
    status: String,
    downloaded: Long,
    total: Long,
    bytesPerSec: Long,
): String {
    if (status != DownloadStatus.DOWNLOADING.name || bytesPerSec <= 0L) return status
    val speed = formatDownloadSpeed(bytesPerSec)
    val eta =
        if (total > downloaded) {
            formatEtaSeconds(remainingBytes = total - downloaded, bytesPerSec = bytesPerSec)
        } else {
            null
        }
    return if (eta != null) "$status • $speed • $eta left" else "$status • $speed"
}

@Composable
private fun DownloadTaskCard(
    task: DownloadTaskEntity,
    fraction: Float,
    statusLabel: String,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onPrioritize: (String) -> Unit,
    onCancel: (String) -> Unit,
    onRemove: (String) -> Unit,
    onFocused: () -> Unit,
    primaryFocus: FocusRequester?,
    upModifier: Modifier,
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
                DeviceSourceBadge(label = stringResource(R.string.ui_romm), isJellyfin = false)
            }
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                softWrap = false,
            )
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            task.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            DownloadTaskActionsRow(
                task = task,
                onPause = onPause,
                onResume = onResume,
                onPrioritize = onPrioritize,
                onCancel = onCancel,
                onRemove = onRemove,
                primaryFocus = primaryFocus,
                upModifier = upModifier,
            )
        }
    }
}

@Composable
private fun rememberDownloadQueueListState(
    focusMemory: dev.odindeck.launcher.ui.input.FocusMemoryStore,
    initialIndex: Int,
    initialOffset: Int,
): androidx.compose.foundation.lazy.LazyListState {
    val listState = rememberLazyListState(initialIndex, initialOffset)
    DisposableEffect(listState) {
        onDispose {
            focusMemory.recordScroll(DOWNLOADS_SCREEN_KEY, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        }
    }
    return listState
}

@Composable
private fun RequestVisibleDownloadItemFocus(
    listState: androidx.compose.foundation.lazy.LazyListState,
    targetItemKey: String?,
    initialFocus: FocusRequester,
) {
    val isTargetItemVisible by
        remember(listState, targetItemKey) {
            derivedStateOf {
                targetItemKey != null && listState.layoutInfo.visibleItemsInfo.any { it.key == targetItemKey }
            }
        }
    RequestInitialFocus(focusRequester = initialFocus, key = DOWNLOADS_SCREEN_KEY, enabled = isTargetItemVisible)
}

@Composable
private fun DownloadTaskActionsRow(
    task: DownloadTaskEntity,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onPrioritize: (String) -> Unit,
    onCancel: (String) -> Unit,
    onRemove: (String) -> Unit,
    primaryFocus: FocusRequester?,
    upModifier: Modifier,
) {
    val canStartNow = task.status == DownloadStatus.QUEUED.name
    val canPause = task.status == DownloadStatus.DOWNLOADING.name || canStartNow
    val canResume = task.status == DownloadStatus.PAUSED.name || task.status == DownloadStatus.FAILED.name
    val canCancel = task.status != DownloadStatus.COMPLETED.name && task.status != DownloadStatus.CANCELLED.name
    val canRemove = task.isFinishedStatus()
    val hasPrimaryAction = canStartNow || canPause || canResume

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (canStartNow) {
            ConsoleTonalButton(
                onClick = { onPrioritize(task.taskId) },
                focusRequester = primaryFocus,
                modifier = upModifier,
            ) { Text(stringResource(R.string.ui_start_now)) }
        }
        DownloadPauseOrResumeButton(
            canStartNow = canStartNow,
            canPause = canPause,
            canResume = canResume,
            primaryFocus = primaryFocus,
            upModifier = upModifier,
            onPause = { onPause(task.taskId) },
            onResume = { onResume(task.taskId) },
        )
        if (canCancel) {
            ConsoleOutlinedButton(
                onClick = { onCancel(task.taskId) },
                focusRequester = if (!hasPrimaryAction) primaryFocus else null,
                modifier = upModifier,
            ) { Text(stringResource(R.string.ui_cancel)) }
        }
        if (canRemove) {
            ConsoleOutlinedButton(
                onClick = { onRemove(task.taskId) },
                focusRequester = if (!hasPrimaryAction && !canCancel) primaryFocus else null,
                modifier = upModifier,
            ) { Text(stringResource(R.string.ui_remove)) }
        }
    }
}

@Composable
private fun DownloadPauseOrResumeButton(
    canStartNow: Boolean,
    canPause: Boolean,
    canResume: Boolean,
    primaryFocus: FocusRequester?,
    upModifier: Modifier,
    onPause: () -> Unit,
    onResume: () -> Unit,
) {
    if (!canPause && !canResume) return
    val buttonFocus = if (!canStartNow) primaryFocus else null
    if (canStartNow) {
        ConsoleOutlinedButton(
            onClick = onPause,
            focusRequester = buttonFocus,
            modifier = upModifier,
        ) { Text(stringResource(R.string.ui_pause)) }
    } else {
        ConsoleTonalButton(
            onClick = if (canPause) onPause else onResume,
            focusRequester = buttonFocus,
            modifier = upModifier,
        ) { Text(stringResource(if (canPause) R.string.ui_pause else R.string.ui_resume)) }
    }
}

@Composable
private fun rememberDownloadUpModifiers(
    listState: androidx.compose.foundation.lazy.LazyListState,
    coroutineScope: kotlinx.coroutines.CoroutineScope,
    headerFirstFocus: FocusRequester?,
    clearCompletedFocus: FocusRequester,
    hasFinishedTasks: Boolean,
): Pair<Modifier, Modifier> {
    val isScrolledPastTop = {
        shouldScrollToHeaderOnUp(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
    }
    val scrollTo: (FocusRequester?) -> Unit = { target ->
        coroutineScope.launchScrollToHeader({ listState.animateScrollToItem(0) }, target)
    }
    val scrollToTop: () -> Unit = { coroutineScope.launch { listState.animateScrollToItem(0) } }
    val clearMod =
        Modifier.scrollToTopFromFirstRow(
            isScrolledPastTop = isScrolledPastTop,
            onScrollToTop = scrollToTop,
            onScrollToHeaderOnUp = { scrollTo(headerFirstFocus) },
        )
    val firstCardMod =
        Modifier.scrollToTopFromFirstRow(
            isScrolledPastTop = isScrolledPastTop,
            onScrollToTop = scrollToTop,
            onScrollToHeaderOnUp = {
                scrollTo(if (hasFinishedTasks) clearCompletedFocus else headerFirstFocus)
            },
        )
    return clearMod to firstCardMod
}

private class CompletionFocusAnchorState(
    val requester: FocusRequester,
    val pendingTransferKey: String?,
    val onFocused: (String) -> Unit,
)

@Composable
private fun rememberCompletionFocusAnchor(
    unifiedItems: List<DeviceDownloadItem>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    focusMemory: dev.odindeck.launcher.ui.input.FocusMemoryStore,
    initialFocusedKey: String?,
): CompletionFocusAnchorState {
    val previousItemsRef = remember { mutableStateOf<List<DeviceDownloadItem>>(emptyList()) }
    var focusedItemKey by remember { mutableStateOf(initialFocusedKey) }
    var pendingFocusTransferKey by remember { mutableStateOf<String?>(null) }
    var pendingScrollAnchor by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val focusTransferRequester = remember { FocusRequester() }
    LaunchedEffect(unifiedItems) {
        val transferKey =
            resolveFocusTransferKeyOnCompletion(
                previousItems = previousItemsRef.value,
                currentItems = unifiedItems,
                focusedKey = focusedItemKey,
            )
        val anchor = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        previousItemsRef.value = unifiedItems
        if (transferKey != null) {
            focusedItemKey = transferKey
            focusMemory.recordFocus(DOWNLOADS_SCREEN_KEY, transferKey)
            pendingScrollAnchor = anchor
            pendingFocusTransferKey = transferKey
        }
    }
    LaunchedEffect(pendingFocusTransferKey) {
        val key = pendingFocusTransferKey ?: return@LaunchedEffect
        val anchor = pendingScrollAnchor
        withFrameNanos { }
        if (anchor != null && !listState.isScrollInProgress) {
            listState.scrollToItem(anchor.first, anchor.second)
        }
        runCatching { focusTransferRequester.requestFocus() }
        if (pendingFocusTransferKey == key) {
            pendingFocusTransferKey = null
            pendingScrollAnchor = null
        }
    }
    return CompletionFocusAnchorState(
        requester = focusTransferRequester,
        pendingTransferKey = pendingFocusTransferKey,
        onFocused = { key ->
            focusedItemKey = key
            focusMemory.recordFocus(DOWNLOADS_SCREEN_KEY, key)
        },
    )
}
