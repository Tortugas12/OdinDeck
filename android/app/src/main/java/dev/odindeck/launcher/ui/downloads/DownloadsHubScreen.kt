package dev.odindeck.launcher.ui.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.odindeck.launcher.data.db.DownloadTaskEntity
import dev.odindeck.launcher.data.download.DownloadProgress
import dev.odindeck.launcher.data.download.DownloadTelemetrySnapshot
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadRecord
import dev.odindeck.launcher.data.redump.RedumpCatalogGameDto
import dev.odindeck.launcher.ui.components.ConsoleFilterChip
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.input.RequestInitialFocus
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
 * When Redump Importer is not configured, renders [DownloadQueueScreen] directly with zero extra chrome.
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
    telemetry: DownloadTelemetrySnapshot = DownloadTelemetrySnapshot(),
    onClearFinished: () -> Unit = {},
    onRemove: (String) -> Unit = {},
    redumpState: RedumpImporterUiState = RedumpImporterUiState(),
    redumpCallbacks: RedumpHubCallbacks = RedumpHubCallbacks(),
    jellyfinDownloadsState: JellyfinDownloadsUiState = JellyfinDownloadsUiState(),
    jellyfinCallbacks: JellyfinDownloadsCallbacks = JellyfinDownloadsCallbacks(),
) {
    val showJellyfinTab = jellyfinDownloadsState.hasAnyDownloadsOrLocalFolder
    val visibleTabs =
        remember(redumpState.isConfigured, redumpState.permissions.canViewTrash, showJellyfinTab) {
            resolveVisibleDownloadsSubTabs(redumpState.isConfigured, redumpState.permissions.canViewTrash, showJellyfinTab)
        }
    val rommContent: @Composable (Modifier) -> Unit = { tabMod ->
        DownloadQueueScreen(
            tasks,
            liveProgress,
            freeStorageBytes,
            onPause,
            onResume,
            onCancel,
            tabMod,
            telemetry,
            onClearFinished,
            onRemove,
        )
    }
    if (visibleTabs.size <= 1) {
        rommContent(modifier)
        return
    }
    var selectedSubTabName by rememberSaveable { mutableStateOf(DownloadsSubTab.ROMM.name) }
    val selectedSubTab =
        remember(selectedSubTabName, visibleTabs) {
            val parsed = DownloadsSubTab.entries.firstOrNull { it.name == selectedSubTabName } ?: DownloadsSubTab.ROMM
            sanitizeSelectedDownloadsSubTab(parsed, visibleTabs)
        }
    LaunchedEffect(selectedSubTab) {
        if (selectedSubTabName != selectedSubTab.name) {
            selectedSubTabName = selectedSubTab.name
        }
    }

    RedumpHubLifecycleEffects(
        selectedSubTab = selectedSubTab,
        isConfigured = redumpState.isConfigured,
        isConnected = redumpState.isConnected,
        callbacks = redumpCallbacks,
    )

    val headerFirstFocus = remember { FocusRequester() }
    val contentFirstFocus = remember { FocusRequester() }
    val hasFocusableContent =
        hasSubTabFocusableContent(
            selectedSubTab = selectedSubTab,
            rommTasks = tasks,
            redumpState = redumpState,
            jellyfinState = jellyfinDownloadsState,
        )
    RequestInitialFocus(focusRequester = headerFirstFocus, key = "downloads_hub:$selectedSubTab", enabled = !hasFocusableContent)

    Column(modifier = modifier.fillMaxSize()) {
        DownloadsSubTabBar(
            visibleTabs = visibleTabs,
            selectedSubTab = selectedSubTab,
            redumpState = redumpState,
            jellyfinState = jellyfinDownloadsState,
            headerFirstFocus = headerFirstFocus,
            contentFirstFocus = contentFirstFocus,
            hasFocusableContent = hasFocusableContent,
            onSelectTab = { selectedSubTabName = it.name },
        )
        Spacer(Modifier.height(6.dp))
        DownloadsHubActiveTabContent(
            selectedSubTab = selectedSubTab,
            redumpState = redumpState,
            redumpCallbacks = redumpCallbacks,
            jellyfinState = jellyfinDownloadsState,
            jellyfinCallbacks = jellyfinCallbacks,
            headerFirstFocus = headerFirstFocus,
            contentFirstFocus = contentFirstFocus,
            modifier = Modifier.weight(1f),
            rommContent = rommContent,
        )
    }
}

@Composable
private fun DownloadsHubActiveTabContent(
    selectedSubTab: DownloadsSubTab,
    redumpState: RedumpImporterUiState,
    redumpCallbacks: RedumpHubCallbacks,
    jellyfinState: JellyfinDownloadsUiState,
    jellyfinCallbacks: JellyfinDownloadsCallbacks,
    headerFirstFocus: FocusRequester,
    contentFirstFocus: FocusRequester,
    rommContent: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (selectedSubTab) {
        DownloadsSubTab.ROMM -> rommContent(modifier)
        DownloadsSubTab.QBITTORRENT ->
            RedumpQueueTabContent(
                state = redumpState,
                headerFirstFocus = headerFirstFocus,
                contentFirstFocus = contentFirstFocus,
                onRefresh = { redumpCallbacks.onRefreshLive(false) },
                onCancelPriority = redumpCallbacks.onCancelPriority,
                onStopTorrent = redumpCallbacks.onStopTorrent,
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
                modifier = modifier,
            )
        DownloadsSubTab.TRASH ->
            RedumpTrashTabContent(
                state = redumpState,
                headerFirstFocus = headerFirstFocus,
                contentFirstFocus = contentFirstFocus,
                onRefresh = redumpCallbacks.onRefreshTrash,
                onRestoreItem = redumpCallbacks.onRestoreTrash,
                onEmptyTrash = redumpCallbacks.onEmptyTrash,
                modifier = modifier,
            )
        DownloadsSubTab.JELLYFIN ->
            JellyfinDownloadsTabContent(
                state = jellyfinState,
                callbacks = jellyfinCallbacks,
                headerFirstFocus = headerFirstFocus,
                contentFirstFocus = contentFirstFocus,
                modifier = modifier,
            )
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
                DownloadsSubTab.TRASH -> callbacks.onRefreshTrash()
                DownloadsSubTab.ROMM, DownloadsSubTab.JELLYFIN -> Unit
            }
        }
    }
}

@Composable
private fun DownloadsSubTabBar(
    visibleTabs: List<DownloadsSubTab>,
    selectedSubTab: DownloadsSubTab,
    redumpState: RedumpImporterUiState,
    jellyfinState: JellyfinDownloadsUiState,
    headerFirstFocus: FocusRequester,
    contentFirstFocus: FocusRequester,
    hasFocusableContent: Boolean,
    onSelectTab: (DownloadsSubTab) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding)
                .padding(top = ConsoleScreenChrome.ScreenTopPadding),
    ) {
        visibleTabs.forEachIndexed { index, tab ->
            val isSelected = tab == selectedSubTab
            val chipRequester = if (isSelected || (index == 0 && selectedSubTab !in visibleTabs)) headerFirstFocus else null
            val badge =
                when (tab) {
                    DownloadsSubTab.QBITTORRENT -> if (redumpState.activeDownloadCount > 0) " (${redumpState.activeDownloadCount})" else ""
                    DownloadsSubTab.TRASH -> if (redumpState.trashItems.isNotEmpty()) " (${redumpState.trashItems.size})" else ""
                    DownloadsSubTab.JELLYFIN -> if (jellyfinState.activeDownloadCount > 0) " (${jellyfinState.activeDownloadCount})" else ""
                    else -> ""
                }
            ConsoleFilterChip(
                selected = isSelected,
                onClick = { onSelectTab(tab) },
                focusRequester = chipRequester,
                modifier =
                    Modifier.focusProperties {
                        down = if (hasFocusableContent) contentFirstFocus else headerFirstFocus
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
    redumpState: RedumpImporterUiState,
    jellyfinState: JellyfinDownloadsUiState,
): Boolean =
    when (selectedSubTab) {
        DownloadsSubTab.ROMM -> rommTasks.isNotEmpty()
        DownloadsSubTab.QBITTORRENT -> redumpState.liveItems.isNotEmpty()
        DownloadsSubTab.BROWSE -> true
        DownloadsSubTab.TRASH -> redumpState.trashItems.isNotEmpty() || redumpState.permissions.canEmptyTrash
        DownloadsSubTab.JELLYFIN -> jellyfinState.downloads.isNotEmpty()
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
