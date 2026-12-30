package dev.odindeck.launcher.ui.discover

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.R
import dev.odindeck.launcher.data.seerr.SeerrMediaStatus
import dev.odindeck.launcher.data.seerr.SeerrRequestStatus
import dev.odindeck.launcher.ui.components.ConsoleAlertDialog
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleFilterChip
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.components.rememberDialogInitialFocusRequester
import dev.odindeck.launcher.ui.downloads.RedumpImporterUiState
import dev.odindeck.launcher.ui.downloads.RedumpLiveQueueItemUi
import dev.odindeck.launcher.ui.downloads.formatRedumpSpeed
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.launchScrollToHeader
import dev.odindeck.launcher.ui.input.scrollToTopFromFirstRow
import dev.odindeck.launcher.ui.input.shouldScrollToHeaderOnUp
import kotlinx.coroutines.launch
import java.util.Locale

internal data class DiscoverRequestsUiInputs(
    val isSeerrActive: Boolean,
    val isRedumpActive: Boolean,
    val seerrState: SeerrUiState,
    val redumpState: RedumpImporterUiState,
    val redumpRequestedRoms: List<RedumpRequestedRomUi>,
)

internal data class DiscoverRequestsCallbacks(
    val seerrCallbacks: SeerrHubCallbacks,
    val onCancelRomPriority: (RedumpLiveQueueItemUi) -> Unit,
    val onBrowseMoviesTv: (() -> Unit)?,
    val onBrowseRoms: (() -> Unit)?,
)

@Composable
internal fun DiscoverRequestsContent(
    inputs: DiscoverRequestsUiInputs,
    callbacks: DiscoverRequestsCallbacks,
    headerContent: (@Composable () -> Unit)?,
    focusRequesters: Pair<FocusRequester, FocusRequester>,
    modifier: Modifier = Modifier,
) {
    val (headerFocusRequester, firstItemFocusRequester) = focusRequesters
    var pendingCancelRom by remember { mutableStateOf<RedumpLiveQueueItemUi?>(null) }
    val displayedSeerrRequests =
        remember(inputs.isSeerrActive, inputs.seerrState.requests, inputs.seerrState.requestFilter) {
            if (inputs.isSeerrActive) {
                filterDisplayedSeerrRequests(inputs.seerrState.requests, inputs.seerrState.requestFilter)
            } else {
                emptyList()
            }
        }
    val hasRomCancelFocus =
        inputs.isRedumpActive && inputs.redumpRequestedRoms.any { it.liveItem?.canCancelPriority == true }
    val hasFocusableCard = displayedSeerrRequests.isNotEmpty() || hasRomCancelFocus
    RequestInitialFocus(
        focusRequester = if (hasFocusableCard) firstItemFocusRequester else headerFocusRequester,
        key = Triple(inputs.seerrState.requestFilter, displayedSeerrRequests.isNotEmpty(), inputs.redumpRequestedRoms.isNotEmpty()),
    )

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val scrollUpModifier =
        Modifier.scrollToTopFromFirstRow(
            isScrolledPastTop = { shouldScrollToHeaderOnUp(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset) },
            onScrollToTop = { scope.launch { listState.animateScrollToItem(0) } },
            onScrollToHeaderOnUp = { scope.launchScrollToHeader({ listState.animateScrollToItem(0) }, headerFocusRequester) },
        )
    val isLoading =
        (inputs.isSeerrActive && inputs.seerrState.isRequestsLoading) ||
            (inputs.isRedumpActive && inputs.redumpState.isLiveLoading)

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
        item(key = "discover_requests_header") {
            DiscoverRequestsHeaderBlock(
                inputs = inputs,
                isLoading = isLoading,
                callbacks = callbacks.seerrCallbacks,
                headerContent = headerContent,
            )
        }
        if (inputs.isRedumpActive && inputs.redumpRequestedRoms.isNotEmpty()) {
            redumpRequestedRomItems(
                items = inputs.redumpRequestedRoms,
                canDownload = inputs.redumpState.permissions.canDownload,
                isBusy = inputs.redumpState.busyActionKey != null,
                firstItemFocus = firstItemFocusRequester,
                scrollUpModifier = scrollUpModifier,
                onRequestCancel = { pendingCancelRom = it },
            )
        }
        if (inputs.isSeerrActive) {
            seerrRequestedMediaItems(
                state = inputs.seerrState,
                displayedRequests = displayedSeerrRequests,
                showSectionHeader = inputs.isRedumpActive,
                callbacks = callbacks.seerrCallbacks,
                firstItemFocus = if (hasRomCancelFocus) null else firstItemFocusRequester,
                scrollUpModifier = scrollUpModifier,
            )
        }
        if (displayedSeerrRequests.isEmpty() && inputs.redumpRequestedRoms.isEmpty() && !isLoading) {
            item(key = "discover_requests_empty") {
                DiscoverRequestsEmptyState(
                    onBrowseMoviesTv = callbacks.onBrowseMoviesTv,
                    onBrowseRoms = callbacks.onBrowseRoms,
                )
            }
        }
    }

    pendingCancelRom?.let { target ->
        CancelRequestedRomDialog(
            item = target,
            onDismiss = { pendingCancelRom = null },
            onConfirm = {
                pendingCancelRom = null
                callbacks.onCancelRomPriority(target)
            },
        )
    }
}

@Composable
private fun DiscoverRequestsHeaderBlock(
    inputs: DiscoverRequestsUiInputs,
    isLoading: Boolean,
    callbacks: SeerrHubCallbacks,
    headerContent: (@Composable () -> Unit)?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        headerContent?.invoke()
        if (isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(3.dp))
        inputs.seerrState.requestsError?.takeIf { inputs.isSeerrActive && it.isNotBlank() }?.let { err ->
            SeerrErrorBanner(err, callbacks.onRefreshRequests, callbacks.onOpenSettings)
        }
        inputs.redumpState.liveError?.takeIf { inputs.isRedumpActive && it.isNotBlank() }?.let { err ->
            Text(
                text = stringResource(R.string.ui_redump, err),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

private fun LazyListScope.redumpRequestedRomItems(
    items: List<RedumpRequestedRomUi>,
    canDownload: Boolean,
    isBusy: Boolean,
    firstItemFocus: FocusRequester,
    scrollUpModifier: Modifier,
    onRequestCancel: (RedumpLiveQueueItemUi) -> Unit,
) {
    item(key = "discover_requests_roms_header") {
        Text(
            text = stringResource(R.string.ui_roms_downloading_queued, items.size),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
    var assignedFirstFocus = false
    itemsIndexed(items, key = { _, item -> item.key }) { _, rom ->
        val showCancel = canDownload && rom.liveItem?.canCancelPriority == true
        val focusReq =
            if (showCancel && !assignedFirstFocus) {
                assignedFirstFocus = true
                firstItemFocus
            } else {
                null
            }
        RedumpRequestedRomCard(
            item = rom,
            showCancel = showCancel,
            isBusy = isBusy,
            primaryFocus = focusReq,
            upModifier = if (focusReq != null) scrollUpModifier else Modifier,
            onCancelPriority = { rom.liveItem?.let(onRequestCancel) },
        )
    }
}

private fun LazyListScope.seerrRequestedMediaItems(
    state: SeerrUiState,
    displayedRequests: List<SeerrRequestItemUi>,
    showSectionHeader: Boolean,
    callbacks: SeerrHubCallbacks,
    firstItemFocus: FocusRequester?,
    scrollUpModifier: Modifier,
) {
    if (showSectionHeader) {
        item(key = "discover_requests_seerr_header") {
            Text(
                text = stringResource(R.string.ui_movies_tv_requests, displayedRequests.size),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
    item(key = "seerr_requests_filter_row") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(SeerrRequestFilter.entries, key = { it.name }) { filter ->
                ConsoleFilterChip(
                    selected = state.requestFilter == filter,
                    onClick = { callbacks.onSetRequestFilter(filter) },
                    label = { Text(filter.label, maxLines = 1, softWrap = false) },
                )
            }
        }
    }
    itemsIndexed(displayedRequests, key = { _, req -> "req:${req.requestId}" }) { index, item ->
        SeerrRequestCard(
            item = item,
            canManage = state.permissions.canManageRequests || state.permissions.isAdmin,
            isBusy = state.busyActionKey != null,
            primaryFocus = if (index == 0) firstItemFocus else null,
            upModifier = if (index == 0 && firstItemFocus != null) scrollUpModifier else Modifier,
            onOpenDetail = {
                callbacks.onOpenDetail(
                    item.mediaType,
                    item.tmdbId,
                    SeerrMediaCardUi(
                        tmdbId = item.tmdbId,
                        mediaType = item.mediaType,
                        title = item.title,
                        year = item.year,
                        posterUrl = item.posterUrl,
                        mediaStatus = item.mediaStatus,
                    ),
                )
            },
            onApprove = { callbacks.onApproveRequest(item.requestId, item.title) },
            onDecline = { callbacks.onDeclineRequest(item.requestId, item.title) },
            onCancel = { callbacks.onCancelRequest(item.requestId, item.title) },
        )
    }
    if (state.requestsHasMore) {
        item(key = "seerr_requests_load_more") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                ConsoleTonalButton(
                    onClick = { callbacks.onLoadMoreRequests(state.requestsPage + 1) },
                    enabled = !state.isRequestsLoading,
                ) {
                    Text(stringResource(R.string.ui_load_more_requests_page, state.requestsPage + 1))
                }
            }
        }
    }
}

@Composable
private fun DiscoverRequestsEmptyState(
    onBrowseMoviesTv: (() -> Unit)?,
    onBrowseRoms: (() -> Unit)?,
) {
    val label =
        when {
            onBrowseMoviesTv != null -> "Browse Movies/TV"
            onBrowseRoms != null -> "Browse ROMs"
            else -> null
        }
    ConsoleEmptyStateCard(
        icon = Icons.Rounded.Inbox,
        title = stringResource(R.string.ui_no_active_requests),
        message = stringResource(R.string.ui_requested_movies_tv_shows_and_downloading_roms_appear),
        primaryActionLabel = label,
        onPrimaryAction = onBrowseMoviesTv ?: onBrowseRoms,
    )
}

@Composable
private fun RedumpRequestedRomCard(
    item: RedumpRequestedRomUi,
    showCancel: Boolean,
    isBusy: Boolean,
    primaryFocus: FocusRequester?,
    upModifier: Modifier,
    onCancelPriority: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(14.dp),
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
                val badge =
                    if (item.systemSlug.isNotBlank()) {
                        "REDUMP • ${item.systemSlug.uppercase(Locale.US)}"
                    } else {
                        "REDUMP • ROM"
                    }
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (item.progressPct != null) {
                LinearProgressIndicator(
                    progress = { (item.progressPct / 100.0).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            val meta =
                buildList {
                    add(item.statusText)
                    if (item.sizeText.isNotBlank()) add(item.sizeText)
                    if (item.downloadSpeed > 0L) add("↓ ${formatRedumpSpeed(item.downloadSpeed)}")
                    if (item.etaText != "--") add("ETA ${item.etaText}")
                }.joinToString("  •  ")
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (showCancel) {
                ConsoleOutlinedButton(
                    onClick = { if (!isBusy) onCancelPriority() },
                    focusRequester = primaryFocus,
                    modifier = upModifier,
                ) { Text(stringResource(R.string.ui_cancel_priority)) }
            }
        }
    }
}

@Composable
private fun CancelRequestedRomDialog(
    item: RedumpLiveQueueItemUi,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val initialFocus = rememberDialogInitialFocusRequester("discover_cancel_rom:${item.infoHash}")
    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.consoleDialogKeys(swapNintendo, onDismiss),
        stackButtons = true,
        title = { Text(stringResource(R.string.ui_cancel_rom_download)) },
        text = { Text(stringResource(R.string.ui_reset_file_priority_for_in_qbittorrent, item.title)) },
        confirmButton = {
            ConsoleButton(onClick = onConfirm, focusRequester = initialFocus, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.ui_cancel_priority), maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            ConsoleOutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.ui_keep_downloading), maxLines = 1, softWrap = false)
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeerrRequestCard(
    item: SeerrRequestItemUi,
    canManage: Boolean,
    isBusy: Boolean,
    primaryFocus: FocusRequester?,
    upModifier: Modifier,
    onOpenDetail: () -> Unit,
    onApprove: () -> Unit,
    onDecline: () -> Unit,
    onCancel: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(12.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .width(56.dp)
                        .aspectRatio(0.68f)
                        .clip(RoundedCornerShape(8.dp)),
            ) {
                if (item.posterUrl != null) {
                    AsyncImage(
                        model = item.posterUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(Icons.Rounded.Movie, contentDescription = null, modifier = Modifier.size(24.dp))
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta =
                    buildList {
                        add(item.mediaType.label)
                        item.year?.let { add(it.toString()) }
                        if (item.seasons.isNotEmpty()) add("Seasons: ${item.seasons.joinToString(", ")}")
                        if (item.requestedBy.isNotBlank()) add("by ${item.requestedBy}")
                    }.joinToString(" • ")
                Text(text = meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SeerrRequestStatusPill(item.requestStatus, item.mediaStatus)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    ConsoleTonalButton(
                        onClick = onOpenDetail,
                        focusRequester = primaryFocus,
                        modifier = upModifier,
                    ) { Text(stringResource(R.string.ui_details)) }
                    if (canManage && item.requestStatus == SeerrRequestStatus.PENDING_APPROVAL) {
                        ConsoleButton(onClick = { if (!isBusy) onApprove() }) { Text(stringResource(R.string.ui_approve)) }
                        ConsoleOutlinedButton(onClick = { if (!isBusy) onDecline() }) { Text(stringResource(R.string.ui_decline)) }
                    }
                    if (item.requestStatus != SeerrRequestStatus.DECLINED && item.requestStatus != SeerrRequestStatus.COMPLETED) {
                        ConsoleOutlinedButton(onClick = { if (!isBusy) onCancel() }) { Text(stringResource(R.string.ui_cancel)) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SeerrRequestStatusPill(
    requestStatus: SeerrRequestStatus,
    mediaStatus: SeerrMediaStatus,
) {
    val (color, text) =
        when {
            mediaStatus == SeerrMediaStatus.AVAILABLE -> Color(0xFF10B981) to "Available"
            mediaStatus == SeerrMediaStatus.PARTIALLY_AVAILABLE -> Color(0xFF0EA5E9) to "Partially Available"
            requestStatus == SeerrRequestStatus.PENDING_APPROVAL -> Color(0xFFF59E0B) to "Pending Approval"
            requestStatus == SeerrRequestStatus.DECLINED -> MaterialTheme.colorScheme.error to "Declined"
            requestStatus == SeerrRequestStatus.FAILED -> MaterialTheme.colorScheme.error to "Failed"
            mediaStatus == SeerrMediaStatus.PROCESSING -> Color(0xFF6366F1) to "Processing"
            else -> MaterialTheme.colorScheme.primary to requestStatus.label
        }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.16f),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}
