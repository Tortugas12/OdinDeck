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
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.ui.components.ConsoleAlertDialog
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.components.rememberDialogInitialFocusRequester
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import dev.odindeck.launcher.ui.input.launchScrollToHeader
import dev.odindeck.launcher.ui.input.scrollToTopOnUp
import dev.odindeck.launcher.ui.input.shouldScrollToHeaderOnUp
import java.util.Locale

@Composable
internal fun RedumpQueueTabContent(
    state: RedumpImporterUiState,
    headerFirstFocus: FocusRequester,
    contentFirstFocus: FocusRequester,
    onRefresh: () -> Unit,
    onCancelPriority: (RedumpLiveQueueItemUi) -> Unit,
    onStopTorrent: (String) -> Unit,
    modifier: Modifier = Modifier,
    headerContent: (@Composable () -> Unit)? = null,
) {
    var pendingCancelItem by remember { mutableStateOf<RedumpLiveQueueItemUi?>(null) }
    var pendingStopItem by remember { mutableStateOf<RedumpLiveQueueItemUi?>(null) }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val isScrolledPastTop = {
        shouldScrollToHeaderOnUp(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
    }
    val scrollToHeader: () -> Unit = {
        coroutineScope.launchScrollToHeader({ listState.animateScrollToItem(0) }, headerFirstFocus)
    }
    val scrollUpModifier =
        Modifier.scrollToTopOnUp(isScrolledPastTop = isScrolledPastTop, onScrollToTop = scrollToHeader)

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
            item(key = "qbittorrent_sub_tab_header") {
                headerContent()
            }
        }
        item(key = "qbittorrent_summary_row") {
            RedumpQueueSummaryRow(
                state = state,
                refreshFocus = if (state.liveItems.isEmpty()) contentFirstFocus else null,
                upModifier = scrollUpModifier,
                onRefresh = onRefresh,
            )
        }
        state.liveError?.takeIf { it.isNotBlank() }?.let { err ->
            item(key = "qbittorrent_live_error") {
                Text(text = err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        if (state.liveItems.isEmpty()) {
            item(key = "qbittorrent_empty_state") {
                ConsoleEmptyStateCard(
                    icon = Icons.Rounded.CloudDownload,
                    title = if (state.isLiveLoading) "Loading qBittorrent Status..." else "No Active or Seeding Torrents",
                    message = "Queue games from the Browse tab to start selective mega-torrent downloads on your server.",
                )
            }
        } else {
            itemsIndexed(
                items = state.liveItems,
                key = { index, item -> "${item.infoHash}:${item.title}:$index" },
            ) { index, item ->
                RedumpLiveQueueCard(
                    item = item,
                    canDownload = state.permissions.canDownload,
                    isBusy = state.busyActionKey != null,
                    primaryFocus = if (index == 0) contentFirstFocus else null,
                    upModifier = if (index == 0) scrollUpModifier else Modifier,
                    onRequestCancel = { pendingCancelItem = item },
                    onRequestStop = { pendingStopItem = item },
                )
            }
        }
    }

    pendingCancelItem?.let { item ->
        CancelPriorityConfirmDialog(
            item = item,
            onDismiss = { pendingCancelItem = null },
            onConfirm = {
                pendingCancelItem = null
                onCancelPriority(item)
            },
        )
    }

    pendingStopItem?.let { item ->
        StopSeedingConfirmDialog(
            item = item,
            onDismiss = { pendingStopItem = null },
            onConfirm = {
                pendingStopItem = null
                onStopTorrent(item.infoHash)
            },
        )
    }
}

@Composable
private fun RedumpQueueSummaryRow(
    state: RedumpImporterUiState,
    refreshFocus: FocusRequester?,
    upModifier: Modifier,
    onRefresh: () -> Unit,
) {
    val totalDown = state.liveItems.sumOf { it.downloadSpeed }
    val totalUp = state.liveItems.sumOf { it.uploadSpeed }
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text =
                "Active: ${state.activeDownloadCount}  •  Seeding: ${state.seedingCount}" +
                    "  •  ↓ ${formatRedumpSpeed(totalDown)}  •  ↑ ${formatRedumpSpeed(totalUp)}",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ConsoleTonalButton(
            onClick = onRefresh,
            focusRequester = refreshFocus,
            modifier = upModifier,
        ) { Text(if (state.isLiveLoading) "Refreshing..." else "Refresh") }
    }
}

@Composable
private fun RedumpLiveQueueCard(
    item: RedumpLiveQueueItemUi,
    canDownload: Boolean,
    isBusy: Boolean,
    primaryFocus: FocusRequester?,
    upModifier: Modifier,
    onRequestCancel: () -> Unit,
    onRequestStop: () -> Unit,
) {
    val fraction = (item.progressPct / 100.0).toFloat().coerceIn(0f, 1f)
    val statusBadge =
        when (item.kind) {
            RedumpLiveItemKind.IMPORTING -> "Importing… (100%)"
            RedumpLiveItemKind.ACTIVE_DOWNLOAD ->
                String.format(Locale.US, "Downloading • %.1f%%", item.progressPct)
            RedumpLiveItemKind.SEEDING ->
                String.format(Locale.US, "Seeding • Ratio %.2f • %s", item.ratio, item.seedTimeText)
        }
    Surface(
        shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (item.systemSlug.isNotBlank()) {
                    Text(
                        text = item.systemSlug.uppercase(Locale.US),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            Text(
                text =
                    "$statusBadge  •  ↓ ${formatRedumpSpeed(item.downloadSpeed)}" +
                        "  •  ↑ ${formatRedumpSpeed(item.uploadSpeed)}" +
                        "  •  S:${item.seeds} P:${item.peers}  •  ETA ${item.etaText}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (canDownload) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (item.kind != RedumpLiveItemKind.SEEDING && item.canCancelPriority) {
                        ConsoleOutlinedButton(
                            onClick = onRequestCancel,
                            enabled = !isBusy,
                            focusRequester = primaryFocus,
                            modifier = upModifier,
                        ) { Text("Cancel Priority") }
                    }
                    if (item.kind == RedumpLiveItemKind.SEEDING) {
                        ConsoleOutlinedButton(
                            onClick = onRequestStop,
                            enabled = !isBusy,
                            focusRequester = primaryFocus,
                            modifier = upModifier,
                        ) { Text("Stop Seeding") }
                    }
                }
            }
        }
    }
}

@Composable
private fun CancelPriorityConfirmDialog(
    item: RedumpLiveQueueItemUi,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val initialFocus = rememberDialogInitialFocusRequester("redump_cancel_priority:${item.infoHash}")
    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.consoleDialogKeys(swapNintendo, onDismiss),
        stackButtons = true,
        title = { Text("Cancel Priority?") },
        text = {
            Text(
                "Reset file priority for \"${item.title}\" to Do Not Download? " +
                    "The underlying mega-torrent and other games in it are preserved.",
            )
        },
        confirmButton = {
            ConsoleButton(
                onClick = onConfirm,
                focusRequester = initialFocus,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Cancel Priority", maxLines = 1, softWrap = false) }
        },
        dismissButton = {
            ConsoleOutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Keep Downloading", maxLines = 1, softWrap = false) }
        },
    )
}

@Composable
private fun StopSeedingConfirmDialog(
    item: RedumpLiveQueueItemUi,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val initialFocus = rememberDialogInitialFocusRequester("redump_stop_seeding:${item.infoHash}")
    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.consoleDialogKeys(swapNintendo, onDismiss),
        stackButtons = true,
        title = { Text("Stop Seeding?") },
        text = {
            Text(
                "Stop seeding \"${item.title}\" in qBittorrent? " +
                    "Already imported ROMs in your library remain untouched.",
            )
        },
        confirmButton = {
            ConsoleButton(
                onClick = onConfirm,
                focusRequester = initialFocus,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Stop Seeding", maxLines = 1, softWrap = false) }
        },
        dismissButton = {
            ConsoleOutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Keep Seeding", maxLines = 1, softWrap = false) }
        },
    )
}
