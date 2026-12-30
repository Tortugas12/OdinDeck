package dev.odindeck.launcher.ui.discover

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.R
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.seerr.SeerrMediaStatus
import dev.odindeck.launcher.data.seerr.SeerrMediaType
import dev.odindeck.launcher.data.seerr.SeerrRequestStatus
import dev.odindeck.launcher.ui.components.ConsoleAlertDialog
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleSelectableButton
import dev.odindeck.launcher.ui.components.ConsoleTabHeader
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.components.rememberDialogInitialFocusRequester
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import java.util.Locale

@Composable
fun SeerrDetailSheet(
    detail: SeerrDetailUi,
    permissions: SeerrPermissionsUi,
    isLoading: Boolean,
    errorMessage: String?,
    isBusy: Boolean,
    matchedJellyfinItem: JellyfinMediaItem?,
    actions: SeerrDetailActions,
    dismissDialogEpoch: Int = 0,
    modifier: Modifier = Modifier,
) {
    val initialFocus = remember(detail.tmdbId, detail.mediaType) { FocusRequester() }
    var showSeasonPicker by remember(detail.tmdbId, detail.mediaType) { mutableStateOf(false) }
    var request4k by remember(detail.tmdbId, detail.mediaType) { mutableStateOf(false) }

    LaunchedEffect(showSeasonPicker) { actions.onDialogOpenChanged(showSeasonPicker) }
    LaunchedEffect(dismissDialogEpoch) { if (dismissDialogEpoch > 0) showSeasonPicker = false }
    DisposableEffect(Unit) { onDispose { actions.onDialogOpenChanged(false) } }

    BackHandler(enabled = !showSeasonPicker) { actions.onDismiss() }
    RequestInitialFocus(focusRequester = initialFocus, key = "seerr_detail:${detail.mediaType}:${detail.tmdbId}")

    Surface(color = MaterialTheme.colorScheme.background, modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            SeerrDetailBackdrop(detail.backdropUrl)
            SeerrDetailBody(
                detail = detail,
                permissions = permissions,
                isLoading = isLoading,
                errorMessage = errorMessage,
                isBusy = isBusy,
                matchedJellyfinItem = matchedJellyfinItem,
                initialFocus = initialFocus,
                request4k = request4k,
                onToggle4k = { request4k = it },
                onOpenSeasonPicker = { showSeasonPicker = true },
                actions = actions,
            )
        }
    }

    if (showSeasonPicker && detail.mediaType == SeerrMediaType.TV) {
        SeerrSeasonPickerDialog(
            title = detail.title,
            seasons = detail.seasons,
            onDismiss = { showSeasonPicker = false },
            onConfirm = { selected ->
                showSeasonPicker = false
                actions.onRequestTvSeasons(detail.tmdbId, detail.title, selected, request4k)
            },
        )
    }
}

@Composable
private fun SeerrDetailBackdrop(backdropUrl: String?) {
    if (backdropUrl == null) return
    AsyncImage(
        model = backdropUrl,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alpha = 0.25f,
        modifier = Modifier.fillMaxSize(),
    )
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors =
                            listOf(
                                MaterialTheme.colorScheme.background.copy(alpha = 0.45f),
                                MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
                            ),
                    ),
                ),
    )
}

@Composable
private fun SeerrDetailBody(
    detail: SeerrDetailUi,
    permissions: SeerrPermissionsUi,
    isLoading: Boolean,
    errorMessage: String?,
    isBusy: Boolean,
    matchedJellyfinItem: JellyfinMediaItem?,
    initialFocus: FocusRequester,
    request4k: Boolean,
    onToggle4k: (Boolean) -> Unit,
    onOpenSeasonPicker: () -> Unit,
    actions: SeerrDetailActions,
) {
    LazyColumn(
        contentPadding =
            PaddingValues(
                horizontal = ConsoleScreenChrome.ScreenHorizontalPadding,
                vertical = ConsoleScreenChrome.ScreenTopPadding,
            ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "seerr_detail_header") {
            ConsoleTabHeader(title = detail.title, subtitle = buildDetailSubtitle(detail), onBack = actions.onDismiss)
        }
        if (isLoading) {
            item(key = "seerr_detail_loading") { LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(3.dp)) }
        }
        errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
            item(key = "seerr_detail_error") {
                Text(text = err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        item(key = "seerr_detail_hero") {
            SeerrDetailHeroRow(
                detail = detail,
                permissions = permissions,
                isBusy = isBusy,
                matchedJellyfinItem = matchedJellyfinItem,
                initialFocus = initialFocus,
                request4k = request4k,
                onToggle4k = onToggle4k,
                onOpenSeasonPicker = onOpenSeasonPicker,
                actions = actions,
            )
        }
        if (detail.seasons.isNotEmpty()) {
            item(key = "seerr_detail_seasons_title") {
                Text(
                    stringResource(R.string.ui_seasons, detail.seasons.size),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            items(detail.seasons, key = { "season:${it.seasonNumber}" }) { season -> SeerrSeasonRow(season) }
        }
        val activeRequests = filterActiveDetailRequests(detail.requests)
        if (activeRequests.isNotEmpty()) {
            item(key = "seerr_detail_requests_title") {
                Text(
                    text = stringResource(R.string.ui_active_requests, activeRequests.size),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            items(activeRequests, key = { "detail_req:${it.id}" }) { req ->
                SeerrDetailRequestRow(
                    request = req,
                    title = detail.title,
                    canManage = permissions.canManageRequests || permissions.isAdmin,
                    isBusy = isBusy,
                    actions = actions,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeerrDetailHeroRow(
    detail: SeerrDetailUi,
    permissions: SeerrPermissionsUi,
    isBusy: Boolean,
    matchedJellyfinItem: JellyfinMediaItem?,
    initialFocus: FocusRequester,
    request4k: Boolean,
    onToggle4k: (Boolean) -> Unit,
    onOpenSeasonPicker: () -> Unit,
    actions: SeerrDetailActions,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(18.dp), modifier = Modifier.fillMaxWidth()) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.width(150.dp).aspectRatio(0.68f),
        ) {
            if (detail.posterUrl != null) {
                AsyncImage(
                    model = detail.posterUrl,
                    contentDescription = detail.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(Icons.Rounded.Movie, contentDescription = null, modifier = Modifier.size(40.dp))
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (detail.mediaStatus != SeerrMediaStatus.UNKNOWN) {
                    SeerrStatusCornerPill(status = detail.mediaStatus)
                }
                if (detail.genres.isNotEmpty()) {
                    Text(
                        text = detail.genres.take(4).joinToString(" • "),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (detail.tagline.isNotBlank()) {
                Text(
                    text = detail.tagline,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (detail.overview.isNotBlank()) {
                Text(
                    text = detail.overview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            SeerrDetailActionButtons(
                detail = detail,
                permissions = permissions,
                isBusy = isBusy,
                matchedJellyfinItem = matchedJellyfinItem,
                initialFocus = initialFocus,
                request4k = request4k,
                onToggle4k = onToggle4k,
                onOpenSeasonPicker = onOpenSeasonPicker,
                actions = actions,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeerrDetailActionButtons(
    detail: SeerrDetailUi,
    permissions: SeerrPermissionsUi,
    isBusy: Boolean,
    matchedJellyfinItem: JellyfinMediaItem?,
    initialFocus: FocusRequester,
    request4k: Boolean,
    onToggle4k: (Boolean) -> Unit,
    onOpenSeasonPicker: () -> Unit,
    actions: SeerrDetailActions,
) {
    val canOpenInJellyfin =
        detail.mediaStatus.isAvailableOrPartial && matchedJellyfinItem != null && actions.onOpenInJellyfin != null
    val canRequest = canRequestSeerrDetail(detail, permissions)
    val canChoose4k =
        canRequest &&
            if (detail.mediaType == SeerrMediaType.MOVIE) permissions.canRequest4kMovie else permissions.canRequest4kTv
    var assignedFocus = false

    fun nextRequester(): FocusRequester? =
        if (!assignedFocus) {
            assignedFocus = true
            initialFocus
        } else {
            null
        }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (canOpenInJellyfin) {
            ConsoleButton(
                onClick = { actions.onOpenInJellyfin.invoke(matchedJellyfinItem) },
                focusRequester = nextRequester(),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.ui_open_in_media))
            }
        }
        if (canRequest) {
            ConsoleButton(
                onClick = { if (!isBusy) dispatchSeerrRequestAction(detail, request4k, onOpenSeasonPicker, actions) },
                focusRequester = nextRequester(),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                val qualityTag = if (request4k) " (4K)" else ""
                Text(
                    if (detail.mediaType ==
                        SeerrMediaType.MOVIE
                    ) {
                        stringResource(R.string.ui_request_movie, qualityTag)
                    } else {
                        stringResource(R.string.ui_request_seasons, qualityTag)
                    },
                )
            }
        }
        if (canChoose4k) {
            ConsoleSelectableButton(
                selected = request4k,
                onClick = { onToggle4k(!request4k) },
            ) {
                Text(if (request4k) stringResource(R.string.ui_quality_4k_uhd) else stringResource(R.string.ui_quality_1080p))
            }
        }
        if (!canOpenInJellyfin && !canRequest) {
            ConsoleOutlinedButton(
                onClick = actions.onDismiss,
                focusRequester = nextRequester(),
            ) { Text(stringResource(R.string.ui_back)) }
        }
    }
}

private fun canRequestSeerrDetail(
    detail: SeerrDetailUi,
    permissions: SeerrPermissionsUi,
): Boolean =
    when (detail.mediaType) {
        SeerrMediaType.MOVIE -> permissions.canRequestMovie && detail.mediaStatus == SeerrMediaStatus.UNKNOWN
        SeerrMediaType.TV ->
            permissions.canRequestTv &&
                (detail.seasons.any { it.isRequestable } || detail.mediaStatus == SeerrMediaStatus.UNKNOWN)
    }

private fun dispatchSeerrRequestAction(
    detail: SeerrDetailUi,
    request4k: Boolean,
    onOpenSeasonPicker: () -> Unit,
    actions: SeerrDetailActions,
) {
    when {
        detail.mediaType == SeerrMediaType.MOVIE -> actions.onRequestMovie(detail.tmdbId, detail.title, request4k)
        detail.seasons.isNotEmpty() -> onOpenSeasonPicker()
        else -> actions.onRequestTvSeasons(detail.tmdbId, detail.title, listOf(1), request4k)
    }
}

@Composable
private fun SeerrSeasonRow(season: SeerrSeasonUi) {
    Surface(
        shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = season.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    text = stringResource(R.string.ui_episodes, season.episodeCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (season.status != SeerrMediaStatus.UNKNOWN) {
                SeerrStatusCornerPill(status = season.status)
            } else {
                Text(
                    text = stringResource(R.string.ui_not_requested),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeerrDetailRequestRow(
    request: SeerrDetailRequestUi,
    title: String,
    canManage: Boolean,
    isBusy: Boolean,
    actions: SeerrDetailActions,
) {
    Surface(
        shape = RoundedCornerShape(ConsoleScreenChrome.CardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                val desc =
                    buildList {
                        add(request.status.label)
                        if (request.seasons.isNotEmpty()) add("Seasons ${request.seasons.joinToString(", ")}")
                        if (request.requestedBy.isNotBlank()) add("by ${request.requestedBy}")
                    }.joinToString(" • ")
                Text(text = desc, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canManage && request.status == SeerrRequestStatus.PENDING_APPROVAL) {
                    ConsoleTonalButton(onClick = { actions.onApproveRequest(request.id, title) }, enabled = !isBusy) {
                        Text(stringResource(R.string.ui_approve))
                    }
                    ConsoleOutlinedButton(onClick = { actions.onDeclineRequest(request.id, title) }, enabled = !isBusy) {
                        Text(stringResource(R.string.ui_decline))
                    }
                }
                if (request.status != SeerrRequestStatus.DECLINED && request.status != SeerrRequestStatus.COMPLETED) {
                    ConsoleOutlinedButton(
                        onClick = { if (!isBusy) actions.onCancelRequest(request.id, title) },
                    ) {
                        Text(stringResource(R.string.ui_cancel))
                    }
                }
            }
        }
    }
}

@Composable
private fun SeerrSeasonPickerDialog(
    title: String,
    seasons: List<SeerrSeasonUi>,
    onDismiss: () -> Unit,
    onConfirm: (List<Int>) -> Unit,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val initialFocus = rememberDialogInitialFocusRequester("seerr_season_picker")
    val requestable = remember(seasons) { seasons.filter { it.isRequestable }.map { it.seasonNumber } }
    var selected by remember(requestable) { mutableStateOf(requestable.toSet()) }
    val allSelected = requestable.isNotEmpty() && selected.containsAll(requestable)

    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.consoleDialogKeys(swapNintendo, onDismiss),
        title = { Text(stringResource(R.string.ui_request_seasons_2, title), maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
            ) {
                ConsoleSelectableButton(
                    selected = allSelected,
                    onClick = { selected = if (allSelected) emptySet() else requestable.toSet() },
                    focusRequester = initialFocus,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.ui_all_available_seasons, requestable.size))
                        if (allSelected) Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }
                seasons.forEach { season ->
                    val isChecked = season.seasonNumber in selected
                    ConsoleSelectableButton(
                        selected = isChecked,
                        enabled = season.isRequestable,
                        onClick = {
                            selected =
                                if (isChecked) selected - season.seasonNumber else selected + season.seasonNumber
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(R.string.ui_ep, season.name, season.episodeCount),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            val badge =
                                when {
                                    !season.isRequestable -> season.status.label
                                    season.status == SeerrMediaStatus.PARTIALLY_AVAILABLE && isChecked -> "Partial • Selected"
                                    season.status == SeerrMediaStatus.PARTIALLY_AVAILABLE -> "Partial • Missing"
                                    isChecked -> "Selected"
                                    else -> ""
                                }
                            if (badge.isNotBlank()) {
                                Text(text = badge, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            ConsoleButton(
                onClick = { onConfirm(selected.sorted()) },
                enabled = selected.isNotEmpty(),
            ) { Text(stringResource(R.string.ui_request, selected.size)) }
        },
        dismissButton = {
            ConsoleOutlinedButton(onClick = onDismiss) { Text(stringResource(R.string.ui_cancel)) }
        },
    )
}

private fun buildDetailSubtitle(detail: SeerrDetailUi): String =
    buildList {
        add(detail.mediaType.label)
        detail.year?.let { add(it.toString()) }
        detail.runtimeMinutes?.let { add("${it}m") }
        detail.voteAverage?.let { add(String.format(Locale.US, "★ %.1f", it)) }
    }.joinToString(" • ")
