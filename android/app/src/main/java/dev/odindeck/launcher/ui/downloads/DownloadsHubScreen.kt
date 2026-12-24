package dev.odindeck.launcher.ui.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.odindeck.launcher.data.db.DownloadTaskEntity
import dev.odindeck.launcher.data.download.DEFAULT_MAX_CONCURRENT_ROMM_DOWNLOADS
import dev.odindeck.launcher.data.download.DownloadProgress
import dev.odindeck.launcher.data.download.DownloadTelemetrySnapshot
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadRecord
import dev.odindeck.launcher.data.redump.RedumpCatalogGameDto
import dev.odindeck.launcher.ui.components.ConsoleFilterChip
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.jellyfin.JellyfinDownloadsUiState
import kotlinx.coroutines.delay
import java.util.Locale

private const val LIVE_POLL_INTERVAL_MS = 5_000L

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
 * When Redump Importer is not configured, hides the sub-tab bar and renders unified [DownloadQueueScreen] directly.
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
    redumpState: RedumpImporterUiState = RedumpImporterUiState(),
    redumpCallbacks: RedumpHubCallbacks = RedumpHubCallbacks(),
    jellyfinDownloadsState: JellyfinDownloadsUiState = JellyfinDownloadsUiState(),
    jellyfinCallbacks: JellyfinDownloadsCallbacks = JellyfinDownloadsCallbacks(),
    showBrowseFilterBar: Boolean = false,
    onToggleBrowseFilterBar: () -> Unit = {},
    activeBrowseEditingFieldKey: String? = null,
    onBrowseEditingFieldChange: ((String?) -> Unit)? = null,
    isActiveLayer: Boolean = true,
    onSelectedSubTabChanged: (DownloadsSubTab) -> Unit = {},
    maxConcurrentRommDownloads: Int = DEFAULT_MAX_CONCURRENT_ROMM_DOWNLOADS,
    onMaxConcurrentRommDownloadsChange: ((Int) -> Unit)? = null,
) {
    val visibleTabs = remember(redumpState.isConfigured) { resolveVisibleDownloadsSubTabs(redumpState.isConfigured) }
    if (visibleTabs.size <= 1) {
        LaunchedEffect(Unit) { onSelectedSubTabChanged(DownloadsSubTab.DEVICE) }
        DownloadQueueScreen(
            tasks = tasks,
            liveProgress = liveProgress,
            freeStorageBytes = freeStorageBytes,
            onPause = onPause,
            onResume = onResume,
            onPrioritize = onPrioritize,
            onCancel = onCancel,
            modifier = modifier,
            telemetry = telemetry,
            onClearFinished = onClearFinished,
            onRemove = onRemove,
            jellyfinDownloads = jellyfinDownloadsState.downloads,
            jellyfinCallbacks = jellyfinCallbacks,
            maxConcurrentRommDownloads = maxConcurrentRommDownloads,
            onMaxConcurrentRommDownloadsChange = onMaxConcurrentRommDownloadsChange,
        )
        return
    }
    var selectedSubTabName by rememberSaveable { mutableStateOf(DownloadsSubTab.DEVICE.name) }
    val selectedSubTab =
        remember(selectedSubTabName, visibleTabs) {
            val parsed = DownloadsSubTab.entries.firstOrNull { it.name == selectedSubTabName } ?: DownloadsSubTab.DEVICE
            sanitizeSelectedDownloadsSubTab(parsed, visibleTabs)
        }
    LaunchedEffect(selectedSubTab) {
        if (selectedSubTabName != selectedSubTab.name) {
            selectedSubTabName = selectedSubTab.name
        }
        onSelectedSubTabChanged(selectedSubTab)
    }

    RedumpHubLifecycleEffects(selectedSubTab, redumpState.isConfigured, redumpState.isConnected, redumpCallbacks)

    var focusHeaderOnTabSwitch by remember { mutableStateOf(false) }
    val headerFirstFocus = remember(selectedSubTab) { FocusRequester() }
    val contentFirstFocus = remember(selectedSubTab) { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    val hasFocusableContent = hasSubTabFocusableContent(selectedSubTab, tasks, jellyfinDownloadsState)
    RequestInitialFocus(focusRequester = headerFirstFocus, key = "downloads_hub:$selectedSubTab", enabled = !hasFocusableContent)
    TabSwitchHeaderFocusEffect(selectedSubTab, focusHeaderOnTabSwitch, headerFirstFocus, inputMode) { focusHeaderOnTabSwitch = false }

    val deviceActiveCount = tasks.count { it.status == "DOWNLOADING" } + jellyfinDownloadsState.activeDownloadCount
    val onSelectTab: (DownloadsSubTab) -> Unit = {
        if (it.name != selectedSubTabName) {
            focusHeaderOnTabSwitch = true
            selectedSubTabName = it.name
        }
    }
    val subTabHeader: @Composable () -> Unit = {
        DownloadsSubTabBar(visibleTabs, selectedSubTab, deviceActiveCount, redumpState, headerFirstFocus, hasFocusableContent, onSelectTab)
    }

    DownloadsHubActiveTabContent(
        selectedSubTab = selectedSubTab,
        device =
            DeviceDownloadsBundle(
                tasks = tasks,
                liveProgress = liveProgress,
                freeStorageBytes = freeStorageBytes,
                telemetry = telemetry,
                onPause = onPause,
                onResume = onResume,
                onPrioritize = onPrioritize,
                onCancel = onCancel,
                onClearFinished = onClearFinished,
                onRemove = onRemove,
                jellyfinDownloads = jellyfinDownloadsState.downloads,
                jellyfinCallbacks = jellyfinCallbacks,
                maxConcurrentRommDownloads = maxConcurrentRommDownloads,
                onMaxConcurrentRommDownloadsChange = onMaxConcurrentRommDownloadsChange,
            ),
        redumpState = redumpState,
        redumpCallbacks = redumpCallbacks,
        browseFilter =
            BrowseFilterUiState(
                showFilterBar = showBrowseFilterBar,
                onToggleFilterBar = onToggleBrowseFilterBar,
                activeEditingFieldKey = activeBrowseEditingFieldKey,
                onEditingFieldChange = onBrowseEditingFieldChange,
                isActiveLayer = isActiveLayer,
            ),
        headerContent = subTabHeader,
        headerFirstFocus = headerFirstFocus,
        contentFirstFocus = contentFirstFocus,
        modifier = modifier,
    )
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

private data class BrowseFilterUiState(
    val showFilterBar: Boolean,
    val onToggleFilterBar: () -> Unit,
    val activeEditingFieldKey: String?,
    val onEditingFieldChange: ((String?) -> Unit)?,
    val isActiveLayer: Boolean,
)

@Composable
private fun DownloadsHubActiveTabContent(
    selectedSubTab: DownloadsSubTab,
    device: DeviceDownloadsBundle,
    redumpState: RedumpImporterUiState,
    redumpCallbacks: RedumpHubCallbacks,
    browseFilter: BrowseFilterUiState,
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
                state = redumpState,
                headerFirstFocus = headerFirstFocus,
                contentFirstFocus = contentFirstFocus,
                onRefresh = { redumpCallbacks.onRefreshLive(false) },
                onCancelPriority = redumpCallbacks.onCancelPriority,
                onStopTorrent = redumpCallbacks.onStopTorrent,
                headerContent = headerContent,
                modifier = modifier,
            )
        DownloadsSubTab.BROWSE ->
            RedumpBrowseTabContent(
                state = redumpState,
                headerFirstFocus = headerFirstFocus,
                contentFirstFocus = contentFirstFocus,
                onUpdateFilters = redumpCallbacks.onUpdateBrowseFilters,
                onSetPage = redumpCallbacks.onSetBrowsePage,
                onQueueGame = redumpCallbacks.onQueueGame,
                showFilterBar = browseFilter.showFilterBar,
                onToggleFilterBar = browseFilter.onToggleFilterBar,
                activeEditingFieldKey = browseFilter.activeEditingFieldKey,
                onEditingFieldChange = browseFilter.onEditingFieldChange,
                isActiveLayer = browseFilter.isActiveLayer,
                headerContent = headerContent,
                modifier = modifier,
            )
    }
}

internal fun shouldRestoreSubTabHeaderFocus(
    shouldFocusHeader: Boolean,
    isHeaderRequesterMounted: Boolean,
): Boolean = shouldFocusHeader && isHeaderRequesterMounted

@Composable
private fun TabSwitchHeaderFocusEffect(
    selectedSubTab: DownloadsSubTab,
    shouldFocusHeader: Boolean,
    headerFirstFocus: FocusRequester,
    inputModeManager: InputModeManager,
    onConsumed: () -> Unit,
) {
    LaunchedEffect(selectedSubTab, shouldFocusHeader, headerFirstFocus) {
        if (shouldRestoreSubTabHeaderFocus(shouldFocusHeader, isHeaderRequesterMounted = true)) {
            withFrameNanos { }
            acquireFocusWithRetry(headerFirstFocus, inputModeManager)
            onConsumed()
        }
    }
}

@Composable
private fun RedumpHubLifecycleEffects(
    selectedSubTab: DownloadsSubTab,
    isConfigured: Boolean,
    isConnected: Boolean,
    callbacks: RedumpHubCallbacks,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, isConfigured, selectedSubTab) {
        if (!isConfigured) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (!isConnected) {
                callbacks.onRefreshSession()
            }
            when (selectedSubTab) {
                DownloadsSubTab.QBITTORRENT -> {
                    callbacks.onRefreshLive(false)
                    while (true) {
                        delay(LIVE_POLL_INTERVAL_MS)
                        callbacks.onRefreshLive(true)
                    }
                }
                DownloadsSubTab.BROWSE -> callbacks.onRefreshBrowse()
                DownloadsSubTab.DEVICE -> Unit
            }
        }
    }
}

@Composable
private fun DownloadsSubTabBar(
    visibleTabs: List<DownloadsSubTab>,
    selectedSubTab: DownloadsSubTab,
    deviceActiveCount: Int,
    redumpState: RedumpImporterUiState,
    headerFirstFocus: FocusRequester,
    hasFocusableContent: Boolean,
    onSelectTab: (DownloadsSubTab) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = ConsoleScreenChrome.ScreenTopPadding),
    ) {
        visibleTabs.forEachIndexed { index, tab ->
            val isSelected = tab == selectedSubTab
            val chipRequester = if (isSelected || (index == 0 && selectedSubTab !in visibleTabs)) headerFirstFocus else null
            val badge =
                when (tab) {
                    DownloadsSubTab.DEVICE -> if (deviceActiveCount > 0) " ($deviceActiveCount)" else ""
                    DownloadsSubTab.QBITTORRENT -> if (redumpState.activeDownloadCount > 0) " (${redumpState.activeDownloadCount})" else ""
                    DownloadsSubTab.BROWSE -> ""
                }
            ConsoleFilterChip(
                selected = isSelected,
                onClick = { onSelectTab(tab) },
                focusRequester = chipRequester,
                modifier =
                    if (!hasFocusableContent) {
                        Modifier.focusProperties {
                            down = headerFirstFocus
                        }
                    } else {
                        Modifier
                    },
                label = { Text("${tab.label}$badge") },
            )
        }
        Spacer(Modifier.weight(1f))
        Text(
            text = selectedSubTab.subtitle,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun hasSubTabFocusableContent(
    selectedSubTab: DownloadsSubTab,
    rommTasks: List<DownloadTaskEntity>,
    jellyfinState: JellyfinDownloadsUiState,
): Boolean =
    when (selectedSubTab) {
        DownloadsSubTab.DEVICE -> rommTasks.isNotEmpty() || jellyfinState.downloads.isNotEmpty()
        DownloadsSubTab.QBITTORRENT -> true
        DownloadsSubTab.BROWSE -> true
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
