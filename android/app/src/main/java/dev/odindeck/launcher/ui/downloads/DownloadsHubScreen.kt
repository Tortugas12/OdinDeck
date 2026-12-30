package dev.odindeck.launcher.ui.downloads

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.odindeck.launcher.data.db.DownloadTaskEntity
import dev.odindeck.launcher.data.download.DEFAULT_MAX_CONCURRENT_ROMM_DOWNLOADS
import dev.odindeck.launcher.data.download.DownloadProgress
import dev.odindeck.launcher.data.download.DownloadTelemetrySnapshot
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadRecord
import dev.odindeck.launcher.data.redump.RedumpCatalogGameDto
import dev.odindeck.launcher.ui.discover.SeerrUiState
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.jellyfin.JellyfinDownloadsUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private const val REDUMP_LIVE_POLL_INTERVAL_MS = 5_000L
private const val SEERR_LIVE_POLL_INTERVAL_MS = 10_000L

data class RedumpHubCallbacks(
    val onRefreshSession: () -> Unit = {},
    val onRefreshLive: (Boolean) -> Unit = {},
    val onUpdateBrowseFilters: (query: String, system: String, status: String, letter: String) -> Unit = { _, _, _, _ -> },
    val onSetBrowsePage: (Int) -> Unit = {},
    val onRefreshBrowse: () -> Unit = {},
    val onQueueGame: (RedumpCatalogGameDto) -> Unit = {},
    val onCancelPriority: (RedumpLiveQueueItemUi) -> Unit = {},
    val onStopTorrent: (String) -> Unit = {},
    val onRefreshTrash: () -> Unit = {},
    val onRestoreTrash: (String) -> Unit = {},
    val onEmptyTrash: () -> Unit = {},
)

data class SeerrDownloadsCallbacks(
    val onRefreshSession: () -> Unit = {},
    val onRefreshActiveDownloads: (Boolean) -> Unit = {},
    val onCancelRequest: (requestId: Int, title: String) -> Unit = { _, _ -> },
)

data class JellyfinDownloadsCallbacks(
    val onPause: (String) -> Unit = {},
    val onResume: (String) -> Unit = {},
    val onCancel: (String) -> Unit = {},
    val onRemove: (String) -> Unit = {},
    val onPlayOffline: (JellyfinOfflineDownloadRecord) -> Unit = {},
    val onClearFinished: () -> Unit = {},
)

/**
 * Config-driven Downloads Hub.
 * When neither Redump Importer nor Seerr is active, hides the sub-tab bar and renders unified [DownloadQueueScreen] directly.
 */
@Composable
fun DownloadsHubScreen(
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
    isRedumpActive: Boolean = false,
    redumpState: RedumpImporterUiState = RedumpImporterUiState(),
    redumpCallbacks: RedumpHubCallbacks = RedumpHubCallbacks(),
    isSeerrActive: Boolean = false,
    seerrState: SeerrUiState = SeerrUiState(),
    seerrCallbacks: SeerrDownloadsCallbacks = SeerrDownloadsCallbacks(),
    isRommEnabled: Boolean = true,
    isJellyfinEnabled: Boolean = true,
    jellyfinDownloadsState: JellyfinDownloadsUiState = JellyfinDownloadsUiState(),
    jellyfinCallbacks: JellyfinDownloadsCallbacks = JellyfinDownloadsCallbacks(),
    maxConcurrentRommDownloads: Int = DEFAULT_MAX_CONCURRENT_ROMM_DOWNLOADS,
    onMaxConcurrentRommDownloadsChange: ((Int) -> Unit)? = null,
    selectedSubTabOverride: DownloadsSubTab? = null,
    subTabTransitionForward: Boolean = true,
) {
    val visibleTabs =
        remember(isRedumpActive, isSeerrActive, isRommEnabled, isJellyfinEnabled, redumpState.permissions.canViewTrash) {
            resolveVisibleDownloadsSubTabs(
                isRedumpActive = isRedumpActive,
                isSeerrActive = isSeerrActive,
                isRommEnabled = isRommEnabled,
                isJellyfinEnabled = isJellyfinEnabled,
                canViewTrash = redumpState.permissions.canViewTrash,
            )
        }
    val visibleTasks = remember(tasks, isRommEnabled) { if (isRommEnabled) tasks else emptyList() }
    val visibleLiveProgress = remember(liveProgress, isRommEnabled) { if (isRommEnabled) liveProgress else emptyMap() }
    val visibleTelemetry = remember(telemetry, isRommEnabled) { if (isRommEnabled) telemetry else DownloadTelemetrySnapshot() }
    val visibleJellyfinDownloads =
        remember(jellyfinDownloadsState.downloads, isJellyfinEnabled) {
            if (isJellyfinEnabled) jellyfinDownloadsState.downloads else emptyList()
        }
    val deviceBundle =
        DeviceDownloadsBundle(
            tasks = visibleTasks,
            liveProgress = visibleLiveProgress,
            freeStorageBytes = freeStorageBytes,
            telemetry = visibleTelemetry,
            onPause = onPause,
            onResume = onResume,
            onPrioritize = onPrioritize,
            onCancel = onCancel,
            onClearFinished = onClearFinished,
            onRemove = onRemove,
            jellyfinDownloads = visibleJellyfinDownloads,
            jellyfinCallbacks = jellyfinCallbacks,
            maxConcurrentRommDownloads = maxConcurrentRommDownloads,
            onMaxConcurrentRommDownloadsChange = if (isRommEnabled) onMaxConcurrentRommDownloadsChange else null,
        )
    if (visibleTabs == listOf(DownloadsSubTab.DEVICE)) {
        DownloadQueueScreen(
            tasks = deviceBundle.tasks,
            liveProgress = deviceBundle.liveProgress,
            freeStorageBytes = deviceBundle.freeStorageBytes,
            onPause = deviceBundle.onPause,
            onResume = deviceBundle.onResume,
            onPrioritize = deviceBundle.onPrioritize,
            onCancel = deviceBundle.onCancel,
            modifier = modifier,
            telemetry = deviceBundle.telemetry,
            onClearFinished = deviceBundle.onClearFinished,
            onRemove = deviceBundle.onRemove,
            jellyfinDownloads = deviceBundle.jellyfinDownloads,
            jellyfinCallbacks = deviceBundle.jellyfinCallbacks,
            maxConcurrentRommDownloads = deviceBundle.maxConcurrentRommDownloads,
            onMaxConcurrentRommDownloadsChange = deviceBundle.onMaxConcurrentRommDownloadsChange,
        )
        return
    }
    DownloadsHubTabbedContent(
        visibleTabs = visibleTabs,
        device = deviceBundle,
        server =
            ServerDownloadsBundle(
                isRedumpActive = isRedumpActive,
                redumpState = redumpState,
                redumpCallbacks = redumpCallbacks,
                isSeerrActive = isSeerrActive,
                seerrState = seerrState,
                seerrCallbacks = seerrCallbacks,
            ),
        jellyfinDownloadsState = jellyfinDownloadsState,
        selectedSubTabOverride = selectedSubTabOverride,
        subTabTransitionForward = subTabTransitionForward,
        modifier = modifier,
    )
}

@Composable
private fun DownloadsHubTabbedContent(
    visibleTabs: List<DownloadsSubTab>,
    device: DeviceDownloadsBundle,
    server: ServerDownloadsBundle,
    jellyfinDownloadsState: JellyfinDownloadsUiState,
    selectedSubTabOverride: DownloadsSubTab? = null,
    subTabTransitionForward: Boolean = true,
    modifier: Modifier = Modifier,
) {
    var localSubTabName by rememberSaveable { mutableStateOf(DownloadsSubTab.DEVICE.name) }
    val selectedSubTab =
        remember(selectedSubTabOverride, localSubTabName, visibleTabs) {
            val parsed =
                selectedSubTabOverride
                    ?: DownloadsSubTab.entries.firstOrNull { it.name == localSubTabName }
                    ?: DownloadsSubTab.DEVICE
            sanitizeSelectedDownloadsSubTab(parsed, visibleTabs)
        }
    LaunchedEffect(selectedSubTab, selectedSubTabOverride) {
        if (selectedSubTabOverride == null && localSubTabName != selectedSubTab.name) {
            localSubTabName = selectedSubTab.name
        }
    }

    ServerQueueLifecycleEffects(
        selectedSubTab = selectedSubTab,
        isRedumpActive = server.isRedumpActive,
        isRedumpConnected = server.redumpState.isConnected,
        redumpCallbacks = server.redumpCallbacks,
        isSeerrActive = server.isSeerrActive,
        isSeerrConnected = server.seerrState.isConnected,
        seerrCallbacks = server.seerrCallbacks,
    )

    val headerFirstFocus = remember(selectedSubTab) { FocusRequester() }
    val contentFirstFocus = remember(selectedSubTab) { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    val hasFocusableContent = hasSubTabFocusableContent(selectedSubTab, device.tasks, jellyfinDownloadsState)
    LaunchedEffect(selectedSubTab, contentFirstFocus, hasFocusableContent) {
        if (hasFocusableContent) {
            withFrameNanos { }
            acquireFocusWithRetry(contentFirstFocus, inputMode)
        }
    }

    AnimatedContent(
        targetState = selectedSubTab,
        transitionSpec = {
            val sign = if (subTabTransitionForward) 1 else -1
            (
                slideInHorizontally(tween(190, easing = FastOutSlowInEasing)) { sign * (it / 8) } +
                    fadeIn(tween(170))
            ) togetherWith (
                slideOutHorizontally(tween(150, easing = FastOutSlowInEasing)) { -sign * (it / 8) } +
                    fadeOut(tween(120))
            )
        },
        modifier = modifier,
        label = "downloads_subtab_body",
    ) { activeTab ->
        DownloadsHubActiveBody(
            selectedSubTab = activeTab,
            device = device,
            server = server,
            headerContent = {},
            headerFirstFocus = headerFirstFocus,
            contentFirstFocus = contentFirstFocus,
        )
    }
}

private data class DeviceDownloadsBundle(
    val tasks: List<DownloadTaskEntity>,
    val liveProgress: Map<String, DownloadProgress>,
    val freeStorageBytes: Long,
    val telemetry: DownloadTelemetrySnapshot,
    val onPause: (String) -> Unit,
    val onResume: (String) -> Unit,
    val onPrioritize: (String) -> Unit,
    val onCancel: (String) -> Unit,
    val onClearFinished: () -> Unit,
    val onRemove: (String) -> Unit,
    val jellyfinDownloads: List<JellyfinOfflineDownloadRecord>,
    val jellyfinCallbacks: JellyfinDownloadsCallbacks,
    val maxConcurrentRommDownloads: Int,
    val onMaxConcurrentRommDownloadsChange: ((Int) -> Unit)?,
)

private data class ServerDownloadsBundle(
    val isRedumpActive: Boolean,
    val redumpState: RedumpImporterUiState,
    val redumpCallbacks: RedumpHubCallbacks,
    val isSeerrActive: Boolean,
    val seerrState: SeerrUiState,
    val seerrCallbacks: SeerrDownloadsCallbacks,
)

@Composable
private fun DownloadsHubActiveBody(
    selectedSubTab: DownloadsSubTab,
    device: DeviceDownloadsBundle,
    server: ServerDownloadsBundle,
    headerContent: @Composable () -> Unit,
    headerFirstFocus: FocusRequester,
    contentFirstFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    when (selectedSubTab) {
        DownloadsSubTab.DEVICE ->
            DownloadQueueScreen(
                tasks = device.tasks,
                liveProgress = device.liveProgress,
                freeStorageBytes = device.freeStorageBytes,
                onPause = device.onPause,
                onResume = device.onResume,
                onPrioritize = device.onPrioritize,
                onCancel = device.onCancel,
                modifier = modifier,
                telemetry = device.telemetry,
                onClearFinished = device.onClearFinished,
                onRemove = device.onRemove,
                jellyfinDownloads = device.jellyfinDownloads,
                jellyfinCallbacks = device.jellyfinCallbacks,
                headerContent = headerContent,
                headerFirstFocus = headerFirstFocus,
                contentFirstFocus = contentFirstFocus,
                maxConcurrentRommDownloads = device.maxConcurrentRommDownloads,
                onMaxConcurrentRommDownloadsChange = device.onMaxConcurrentRommDownloadsChange,
            )
        DownloadsSubTab.QBITTORRENT ->
            RedumpQueueTabContent(
                state = server.redumpState,
                isRedumpActive = server.isRedumpActive,
                seerrState = server.seerrState,
                isSeerrActive = server.isSeerrActive,
                headerFirstFocus = headerFirstFocus,
                contentFirstFocus = contentFirstFocus,
                onRefresh = {
                    if (server.isRedumpActive) server.redumpCallbacks.onRefreshLive(false)
                    if (server.isSeerrActive) server.seerrCallbacks.onRefreshActiveDownloads(false)
                },
                onCancelPriority = server.redumpCallbacks.onCancelPriority,
                onStopTorrent = server.redumpCallbacks.onStopTorrent,
                onCancelSeerrRequest = server.seerrCallbacks.onCancelRequest,
                headerContent = headerContent,
                modifier = modifier,
            )
        DownloadsSubTab.TRASH ->
            RedumpTrashTabContent(
                state = server.redumpState,
                headerFirstFocus = headerFirstFocus,
                contentFirstFocus = contentFirstFocus,
                onRefresh = server.redumpCallbacks.onRefreshTrash,
                onRestoreItem = server.redumpCallbacks.onRestoreTrash,
                onEmptyTrash = server.redumpCallbacks.onEmptyTrash,
                modifier = modifier,
            )
    }
}

internal fun shouldRestoreSubTabHeaderFocus(
    shouldFocusHeader: Boolean,
    isHeaderRequesterMounted: Boolean,
): Boolean = shouldFocusHeader && isHeaderRequesterMounted

@Composable
private fun ServerQueueLifecycleEffects(
    selectedSubTab: DownloadsSubTab,
    isRedumpActive: Boolean,
    isRedumpConnected: Boolean,
    redumpCallbacks: RedumpHubCallbacks,
    isSeerrActive: Boolean,
    isSeerrConnected: Boolean,
    seerrCallbacks: SeerrDownloadsCallbacks,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    // The account decides whether there is a Trash tab, so ask who is signed in as soon as Downloads opens.
    LaunchedEffect(isRedumpActive) { if (isRedumpActive && !isRedumpConnected) redumpCallbacks.onRefreshSession() }
    LaunchedEffect(lifecycleOwner, isRedumpActive, isSeerrActive, selectedSubTab) {
        if (selectedSubTab == DownloadsSubTab.TRASH) redumpCallbacks.onRefreshTrash()
        if (selectedSubTab != DownloadsSubTab.QBITTORRENT) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (isRedumpActive) {
                launch {
                    if (!isRedumpConnected) redumpCallbacks.onRefreshSession()
                    redumpCallbacks.onRefreshLive(false)
                    while (true) {
                        delay(REDUMP_LIVE_POLL_INTERVAL_MS)
                        redumpCallbacks.onRefreshLive(true)
                    }
                }
            }
            if (isSeerrActive) {
                launch {
                    if (!isSeerrConnected) seerrCallbacks.onRefreshSession()
                    seerrCallbacks.onRefreshActiveDownloads(false)
                    while (true) {
                        delay(SEERR_LIVE_POLL_INTERVAL_MS)
                        seerrCallbacks.onRefreshActiveDownloads(true)
                    }
                }
            }
        }
    }
}

private fun hasSubTabFocusableContent(
    selectedSubTab: DownloadsSubTab,
    rommTasks: List<DownloadTaskEntity>,
    jellyfinState: JellyfinDownloadsUiState,
): Boolean =
    when (selectedSubTab) {
        DownloadsSubTab.DEVICE -> rommTasks.isNotEmpty() || jellyfinState.downloads.isNotEmpty()
        DownloadsSubTab.QBITTORRENT,
        DownloadsSubTab.TRASH,
        -> true
    }

internal fun formatRedumpBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
        bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}

internal fun formatRedumpSpeed(bytesPerSec: Long): String = "${formatRedumpBytes(bytesPerSec)}/s"
