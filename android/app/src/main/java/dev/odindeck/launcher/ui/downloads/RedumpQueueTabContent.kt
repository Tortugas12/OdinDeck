package dev.odindeck.launcher.ui.downloads

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.ui.components.ConsoleAlertDialog
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.components.rememberDialogInitialFocusRequester
import dev.odindeck.launcher.ui.discover.SeerrLiveDownloadUi
import dev.odindeck.launcher.ui.discover.SeerrUiState
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import dev.odindeck.launcher.ui.input.launchScrollToHeader
import dev.odindeck.launcher.ui.input.scrollToTopFromFirstRow
import dev.odindeck.launcher.ui.input.shouldScrollToHeaderOnUp
import kotlinx.coroutines.launch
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
    isRedumpActive: Boolean = true,
    seerrState: SeerrUiState = SeerrUiState(),
    isSeerrActive: Boolean = false,
    onCancelSeerrRequest: (requestId: Int, title: String) -> Unit = { _, _ -> },
    headerContent: (@Composable () -> Unit)? = null,
) {
    var pendingCancelItem by remember { mutableStateOf<RedumpLiveQueueItemUi?>(null) }
    var pendingStopItem by remember { mutableStateOf<RedumpLiveQueueItemUi?>(null) }
    var pendingCancelSeerr by remember { mutableStateOf<SeerrLiveDownloadUi?>(null) }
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

    val redumpItems = if (isRedumpActive) state.liveItems else emptyList()
    val seerrItems = if (isSeerrActive) seerrState.liveDownloads else emptyList()
    val hasAnyItems = seerrItems.isNotEmpty() || redumpItems.isNotEmpty()
    val isLoading = (isRedumpActive && state.isLiveLoading) || (isSeerrActive && seerrState.isLiveDownloadsLoading)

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
            item(key = "qbittorrent_sub_tab_header") { headerContent() }
        }
        item(key = "qbittorrent_summary_row") {
            ServerQueueSummaryRow(
                redumpState = state,
                isRedumpActive = isRedumpActive,
                seerrState = seerrState,
                isSeerrActive = isSeerrActive,
                isLoading = isLoading,
                refreshFocus = if (!hasAnyItems) contentFirstFocus else null,
                upModifier = scrollUpModifier,
                onRefresh = onRefresh,
            )
        }
        serverQueueErrorItems(isSeerrActive, seerrState.liveDownloadsError, isRedumpActive, state.liveError)
        serverQueueBodyItems(
            seerrItems = seerrItems,
            redumpItems = redumpItems,
            seerrBusy = seerrState.busyActionKey != null,
            redumpBusy = state.busyActionKey != null,
            canDownloadRedump = state.permissions.canDownload,
            isLoading = isLoading,
            contentFirstFocus = contentFirstFocus,
            scrollUpModifier = scrollUpModifier,
            onRequestCancelSeerr = { pendingCancelSeerr = it },
            onRequestCancelRedump = { pendingCancelItem = it },
            onRequestStopRedump = { pendingStopItem = it },
        )
    }

    ServerQueueConfirmDialogs(
        pendingCancelSeerr = pendingCancelSeerr,
        pendingCancelItem = pendingCancelItem,
        pendingStopItem = pendingStopItem,
        onDismissSeerr = { pendingCancelSeerr = null },
        onConfirmSeerr = { item ->
            pendingCancelSeerr = null
            item.requestId?.let { id -> onCancelSeerrRequest(id, item.title) }
        },
        onDismissCancel = { pendingCancelItem = null },
        onConfirmCancel = { item ->
            pendingCancelItem = null
            onCancelPriority(item)
        },
        onDismissStop = { pendingStopItem = null },
        onConfirmStop = { item ->
            pendingStopItem = null
            onStopTorrent(item.infoHash)
        },
    )
}

private fun LazyListScope.serverQueueErrorItems(
    isSeerrActive: Boolean,
    seerrError: String?,
    isRedumpActive: Boolean,
    redumpError: String?,
) {
    if (isSeerrActive && !seerrError.isNullOrBlank()) {
        item(key = "seerr_live_error") {
            Text(
                text = stringResource(R.string.ui_seerr, seerrError),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
    if (isRedumpActive && !redumpError.isNullOrBlank()) {
        item(key = "qbittorrent_live_error") {
            Text(
                text = stringResource(R.string.ui_redump, redumpError),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

private fun LazyListScope.serverQueueBodyItems(
    seerrItems: List<SeerrLiveDownloadUi>,
    redumpItems: List<RedumpLiveQueueItemUi>,
    seerrBusy: Boolean,
    redumpBusy: Boolean,
    canDownloadRedump: Boolean,
    isLoading: Boolean,
    contentFirstFocus: FocusRequester,
    scrollUpModifier: Modifier,
    onRequestCancelSeerr: (SeerrLiveDownloadUi) -> Unit,
    onRequestCancelRedump: (RedumpLiveQueueItemUi) -> Unit,
    onRequestStopRedump: (RedumpLiveQueueItemUi) -> Unit,
) {
    if (seerrItems.isEmpty() && redumpItems.isEmpty()) {
        item(key = "qbittorrent_empty_state") {
            ConsoleEmptyStateCard(
                icon = Icons.Rounded.CloudDownload,
                title =
                    if (isLoading) {
                        stringResource(
                            R.string.ui_loading_server_downloads,
                        )
                    } else {
                        stringResource(R.string.ui_no_active_server_downloads)
                    },
                message = stringResource(R.string.ui_request_movies_tv_or_queue_roms_in_the),
            )
        }
        return
    }
    itemsIndexed(items = seerrItems, key = { _, item -> item.key }) { index, item ->
        SeerrLiveDownloadCard(
            item = item,
            isBusy = seerrBusy,
            primaryFocus = if (index == 0) contentFirstFocus else null,
            upModifier = if (index == 0) scrollUpModifier else Modifier,
            onRequestCancel = { onRequestCancelSeerr(item) },
        )
    }
    itemsIndexed(items = redumpItems, key = { index, item -> "${item.infoHash}:${item.title}:$index" }) { index, item ->
        val isFirstOverall = seerrItems.isEmpty() && index == 0
        RedumpLiveQueueCard(
            item = item,
            canDownload = canDownloadRedump,
            isBusy = redumpBusy,
            primaryFocus = if (isFirstOverall) contentFirstFocus else null,
            upModifier = if (isFirstOverall) scrollUpModifier else Modifier,
            onRequestCancel = { onRequestCancelRedump(item) },
            onRequestStop = { onRequestStopRedump(item) },
        )
    }
}

@Composable
private fun ServerQueueConfirmDialogs(
    pendingCancelSeerr: SeerrLiveDownloadUi?,
    pendingCancelItem: RedumpLiveQueueItemUi?,
    pendingStopItem: RedumpLiveQueueItemUi?,
    onDismissSeerr: () -> Unit,
    onConfirmSeerr: (SeerrLiveDownloadUi) -> Unit,
    onDismissCancel: () -> Unit,
    onConfirmCancel: (RedumpLiveQueueItemUi) -> Unit,
    onDismissStop: () -> Unit,
    onConfirmStop: (RedumpLiveQueueItemUi) -> Unit,
) {
    pendingCancelSeerr?.let { item ->
        CancelSeerrDownloadConfirmDialog(item = item, onDismiss = onDismissSeerr, onConfirm = { onConfirmSeerr(item) })
    }
    pendingCancelItem?.let { item ->
        CancelPriorityConfirmDialog(item = item, onDismiss = onDismissCancel, onConfirm = { onConfirmCancel(item) })
    }
    pendingStopItem?.let { item ->
        StopSeedingConfirmDialog(item = item, onDismiss = onDismissStop, onConfirm = { onConfirmStop(item) })
    }
}

@Composable
private fun ServerQueueSummaryRow(
    redumpState: RedumpImporterUiState,
    isRedumpActive: Boolean,
    seerrState: SeerrUiState,
    isSeerrActive: Boolean,
    isLoading: Boolean,
    refreshFocus: FocusRequester?,
    upModifier: Modifier,
    onRefresh: () -> Unit,
) {
    val activeCount =
        (if (isRedumpActive) redumpState.activeDownloadCount else 0) +
            (if (isSeerrActive) seerrState.activeDownloadCount else 0)
    val summary =
        buildList {
            add("Active: $activeCount")
            if (isRedumpActive) {
                val totalDown = redumpState.liveItems.sumOf { it.downloadSpeed }
                val totalUp = redumpState.liveItems.sumOf { it.uploadSpeed }
                add("Seeding: ${redumpState.seedingCount}")
                add("↓ ${formatRedumpSpeed(totalDown)}")
                add("↑ ${formatRedumpSpeed(totalUp)}")
            }
        }.joinToString("  •  ")
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = summary,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ConsoleTonalButton(
            onClick = onRefresh,
            focusRequester = refreshFocus,
            modifier = upModifier,
        ) { Text(stringResource(if (isLoading) R.string.ui_refreshing else R.string.ui_refresh)) }
    }
}

@Composable
private fun SeerrLiveDownloadCard(
    item: SeerrLiveDownloadUi,
    isBusy: Boolean,
    primaryFocus: FocusRequester?,
    upModifier: Modifier,
    onRequestCancel: () -> Unit,
) {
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
                Text(
                    text = stringResource(R.string.ui_seerr_2, item.mediaType.label.uppercase(Locale.US)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (item.releaseTitle.isNotBlank() && !item.releaseTitle.equals(item.title, ignoreCase = true)) {
                Text(
                    text = item.releaseTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (item.progressPct != null) {
                LinearProgressIndicator(
                    progress = { (item.progressPct / 100.0).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            val meta =
                buildList {
                    if (item.progressPct != null) {
                        add(String.format(Locale.US, "%s • %.1f%%", item.statusText, item.progressPct))
                    } else {
                        add(item.statusText)
                    }
                    if (item.sizeBytes > 0L) {
                        add("${formatRedumpBytes(item.sizeLeftBytes)} left / ${formatRedumpBytes(item.sizeBytes)}")
                    }
                    if (item.timeLeftText != "--") {
                        add("ETA ${item.timeLeftText}")
                    }
                }.joinToString("  •  ")
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (item.canCancel && item.requestId != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ConsoleOutlinedButton(
                        onClick = onRequestCancel,
                        enabled = !isBusy,
                        focusRequester = primaryFocus,
                        modifier = upModifier,
                    ) { Text(stringResource(R.string.ui_cancel_request)) }
                }
            }
        }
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
                        ) { Text(stringResource(R.string.ui_cancel_priority)) }
                    }
                    if (item.kind == RedumpLiveItemKind.SEEDING) {
                        ConsoleOutlinedButton(
                            onClick = onRequestStop,
                            enabled = !isBusy,
                            focusRequester = primaryFocus,
                            modifier = upModifier,
                        ) { Text(stringResource(R.string.ui_stop_seeding)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CancelSeerrDownloadConfirmDialog(
    item: SeerrLiveDownloadUi,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val initialFocus = rememberDialogInitialFocusRequester("seerr_cancel_dl:${item.key}")
    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.consoleDialogKeys(swapNintendo, onDismiss),
        stackButtons = true,
        title = { Text(stringResource(R.string.ui_cancel_seerr_request)) },
        text = { Text(stringResource(R.string.ui_remove_the_seerr_request_for, item.title)) },
        confirmButton = {
            ConsoleButton(
                onClick = onConfirm,
                focusRequester = initialFocus,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.ui_cancel_request), maxLines = 1, softWrap = false) }
        },
        dismissButton = {
            ConsoleOutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.ui_keep_request), maxLines = 1, softWrap = false) }
        },
    )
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
        title = { Text(stringResource(R.string.ui_cancel_priority_2)) },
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
            ) { Text(stringResource(R.string.ui_cancel_priority), maxLines = 1, softWrap = false) }
        },
        dismissButton = {
            ConsoleOutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.ui_keep_downloading), maxLines = 1, softWrap = false) }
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
        title = { Text(stringResource(R.string.ui_stop_seeding_2)) },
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
            ) { Text(stringResource(R.string.ui_stop_seeding), maxLines = 1, softWrap = false) }
        },
        dismissButton = {
            ConsoleOutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.ui_keep_seeding), maxLines = 1, softWrap = false) }
        },
    )
}
