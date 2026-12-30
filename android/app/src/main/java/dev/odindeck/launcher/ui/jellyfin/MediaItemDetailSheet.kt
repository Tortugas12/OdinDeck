package dev.odindeck.launcher.ui.jellyfin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.R
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaType
import dev.odindeck.launcher.data.jellyfin.offline.LocalVideoFile
import dev.odindeck.launcher.ui.components.ConsoleAlertDialog
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleFilterChip
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTabHeader
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.HeroBackdrop
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.components.rememberDialogInitialFocusRequester
import dev.odindeck.launcher.ui.components.rememberIsCompactPortrait
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.KeyDispatchDecision
import dev.odindeck.launcher.ui.input.KeyDispatchHelper
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.motion.consoleClickable
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import java.util.Locale

private data class PendingLocalDelete(
    val file: LocalVideoFile,
    val title: String,
)

@Composable
fun MediaItemDetailSheet(
    item: JellyfinMediaItem,
    seasons: List<JellyfinMediaItem>,
    episodes: List<JellyfinMediaItem>,
    isLoadingSeries: Boolean,
    onPlay: (JellyfinMediaItem, startOver: Boolean) -> Unit,
    onOpenExternalPlayer: (JellyfinMediaItem, startOver: Boolean) -> Unit,
    onTogglePlayed: (JellyfinMediaItem) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onDownloadOffline: ((JellyfinMediaItem) -> Unit)? = null,
    unifiedItem: UnifiedMediaItem? = null,
    onPlayLocal: ((LocalVideoFile, startOver: Boolean) -> Unit)? = null,
    onDeleteLocal: ((LocalVideoFile) -> Unit)? = null,
    onFocusedEpisodeChanged: ((JellyfinMediaItem?) -> Unit)? = null,
    onDeleteDialogOpenChanged: ((Boolean) -> Unit)? = null,
    dismissDialogEpoch: Int = 0,
) {
    val swapButtons = LocalSwapNintendoButtons.current
    val initialFocus = remember(item.id) { FocusRequester() }
    var pendingDelete by remember(item.id) { mutableStateOf<PendingLocalDelete?>(null) }
    val isStreaming = unifiedItem?.isStreaming ?: true
    val localFile = unifiedItem?.localFile
    val isLocal = unifiedItem?.isLocal ?: false

    MediaDetailLifecycleEffects(
        hasPendingDelete = pendingDelete != null,
        dismissDialogEpoch = dismissDialogEpoch,
        onClearPendingDelete = { pendingDelete = null },
        onDeleteDialogOpenChanged = onDeleteDialogOpenChanged,
        onFocusedEpisodeChanged = onFocusedEpisodeChanged,
    )

    BackHandler(enabled = pendingDelete == null) { onDismiss() }
    RequestInitialFocus(focusRequester = initialFocus, key = "media_detail:${item.id}")

    val localEpisodes = unifiedItem?.localEpisodes.orEmpty()
    val effectiveSeasons =
        remember(seasons, localEpisodes) {
            if (seasons.isNotEmpty()) seasons else buildLocalSeasons(localEpisodes)
        }
    val mergedEpisodes =
        remember(episodes, localEpisodes, isStreaming) {
            mergeSeriesEpisodes(if (isStreaming) episodes else emptyList(), localEpisodes)
        }
    var selectedSeason by remember(effectiveSeasons) { mutableStateOf(effectiveSeasons.firstOrNull()) }
    val visibleEpisodes =
        remember(mergedEpisodes, selectedSeason) {
            val s = selectedSeason ?: return@remember mergedEpisodes
            mergedEpisodes.filter { ep ->
                ep.item.seasonId == s.id || (s.seasonNumber != null && ep.item.seasonNumber == s.seasonNumber)
            }
        }

    val callbacks =
        DetailSheetCallbacks(
            onPlay = onPlay,
            onPlayLocal = onPlayLocal,
            onOpenExternalPlayer = onOpenExternalPlayer,
            onTogglePlayed = onTogglePlayed,
            onDownloadOffline = onDownloadOffline,
            onRequestDeleteLocal = { file, title -> pendingDelete = PendingLocalDelete(file, title) },
            onFocusedEpisodeChanged = onFocusedEpisodeChanged,
            onDismiss = onDismiss,
        )

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .onPreviewKeyEvent { keyEvent ->
                    handleMediaDetailBackKey(keyEvent.nativeKeyEvent, swapButtons, pendingDelete == null, onDismiss)
                },
    ) {
        HeroBackdrop(heroUrl = item.backdropImageUrl ?: item.primaryImageUrl)
        MediaDetailPageContent(
            item = item,
            isStreaming = isStreaming,
            isLocal = isLocal,
            localFile = localFile,
            effectiveSeasons = effectiveSeasons,
            selectedSeason = selectedSeason,
            visibleEpisodes = visibleEpisodes,
            isLoadingSeries = isLoadingSeries,
            initialFocus = initialFocus,
            callbacks = callbacks,
            onSelectSeason = { selectedSeason = it },
        )
    }
    pendingDelete?.let { target ->
        LocalFileDeleteConfirmDialog(
            title = target.title,
            file = target.file,
            onDismiss = { pendingDelete = null },
            onConfirm = {
                pendingDelete = null
                onDeleteLocal?.invoke(target.file)
                if (!isStreaming && item.type != JellyfinMediaType.SERIES) {
                    onDismiss()
                }
            },
        )
    }
}

@Composable
private fun MediaDetailLifecycleEffects(
    hasPendingDelete: Boolean,
    dismissDialogEpoch: Int,
    onClearPendingDelete: () -> Unit,
    onDeleteDialogOpenChanged: ((Boolean) -> Unit)?,
    onFocusedEpisodeChanged: ((JellyfinMediaItem?) -> Unit)?,
) {
    LaunchedEffect(hasPendingDelete) { onDeleteDialogOpenChanged?.invoke(hasPendingDelete) }
    LaunchedEffect(dismissDialogEpoch) {
        if (dismissDialogEpoch > 0 && hasPendingDelete) onClearPendingDelete()
    }
    DisposableEffect(Unit) {
        onDispose {
            onDeleteDialogOpenChanged?.invoke(false)
            onFocusedEpisodeChanged?.invoke(null)
        }
    }
}

private fun handleMediaDetailBackKey(
    native: android.view.KeyEvent,
    swapButtons: Boolean,
    canDismiss: Boolean,
    onDismiss: () -> Unit,
): Boolean {
    if (!canDismiss) return false
    val decision = KeyDispatchHelper.decide(native.keyCode, native.action, native.repeatCount, swapButtons)
    return if (decision is KeyDispatchDecision.EmitAndConsume && decision.action == GamepadAction.BACK) {
        if (decision.shouldEmit) onDismiss()
        true
    } else {
        false
    }
}

internal fun buildMediaDetailSubtitle(
    item: JellyfinMediaItem,
    isStreaming: Boolean,
    isLocal: Boolean,
): String {
    val typeLabel =
        when (item.type) {
            JellyfinMediaType.SERIES -> "TV Series"
            JellyfinMediaType.EPISODE -> "Episode"
            else -> "Movie"
        }
    val sources =
        buildList {
            if (isStreaming) add("Jellyfin")
            if (isLocal) add("Local")
        }.joinToString(" · ")
    return listOfNotNull(
        item.seriesName?.takeIf { it.isNotBlank() },
        typeLabel,
        sources.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
}

@Composable
private fun MediaDetailHeroSection(
    item: JellyfinMediaItem,
    isStreaming: Boolean,
    isLocal: Boolean,
    localFile: LocalVideoFile?,
    initialFocus: FocusRequester,
    callbacks: DetailSheetCallbacks,
) {
    val isCompactPortrait = rememberIsCompactPortrait()
    if (isCompactPortrait) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                MediaDetailPosterArt(item)
            }
            MediaDetailMetadataColumn(
                item = item,
                isStreaming = isStreaming,
                isLocal = isLocal,
                localFile = localFile,
                initialFocus = initialFocus,
                callbacks = callbacks,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    } else {
        Row(
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.Top,
            modifier = Modifier.fillMaxWidth(),
        ) {
            MediaDetailPosterArt(item)
            MediaDetailMetadataColumn(
                item = item,
                isStreaming = isStreaming,
                isLocal = isLocal,
                localFile = localFile,
                initialFocus = initialFocus,
                callbacks = callbacks,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MediaDetailPosterArt(item: JellyfinMediaItem) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.width(160.dp).aspectRatio(0.68f),
    ) {
        val poster = item.primaryImageUrl ?: item.backdropImageUrl
        if (!poster.isNullOrBlank()) {
            AsyncImage(
                model = poster,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun MediaDetailMetadataColumn(
    item: JellyfinMediaItem,
    isStreaming: Boolean,
    isLocal: Boolean,
    localFile: LocalVideoFile?,
    initialFocus: FocusRequester,
    callbacks: DetailSheetCallbacks,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        DetailMetadataRow(item = item, isStreaming = isStreaming, isLocal = isLocal)
        if (item.overview.isNotBlank()) {
            Text(
                text = item.overview,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DetailPrimaryActionRow(
            item = item,
            isStreaming = isStreaming,
            localFile = localFile,
            initialFocus = initialFocus,
            onPlay = callbacks.onPlay,
            onPlayLocal = callbacks.onPlayLocal,
            onDownloadOffline = callbacks.onDownloadOffline,
            onRequestDeleteLocal = callbacks.onRequestDeleteLocal,
        )
        DetailSecondaryActionRow(
            item = item,
            isStreaming = isStreaming,
            hasPrimaryButton =
                (item.type != JellyfinMediaType.SERIES && (isStreaming || localFile != null)) ||
                    (item.type != JellyfinMediaType.SERIES && isStreaming && callbacks.onDownloadOffline != null),
            initialFocus = initialFocus,
            onOpenExternalPlayer = callbacks.onOpenExternalPlayer,
            onTogglePlayed = callbacks.onTogglePlayed,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailMetadataRow(
    item: JellyfinMediaItem,
    isStreaming: Boolean,
    isLocal: Boolean,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item.year?.let { MetaPill(it.toString()) }
        if (item.runtimeMs > 0L) MetaPill(formatRuntimeMs(item.runtimeMs))
        item.communityRating?.let { MetaPill(String.format(Locale.US, "★ %.1f", it)) }
        item.genres.take(3).forEach { MetaPill(it) }
        if (isStreaming) MetaPill("Streaming")
        if (isLocal) MetaPill("Local")
    }
}

@Composable
private fun MetaPill(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f),
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailPrimaryActionRow(
    item: JellyfinMediaItem,
    isStreaming: Boolean,
    localFile: LocalVideoFile?,
    initialFocus: FocusRequester,
    onPlay: (JellyfinMediaItem, startOver: Boolean) -> Unit,
    onPlayLocal: ((LocalVideoFile, startOver: Boolean) -> Unit)?,
    onDownloadOffline: ((JellyfinMediaItem) -> Unit)?,
    onRequestDeleteLocal: (LocalVideoFile, String) -> Unit,
) {
    val isPlayable = item.type != JellyfinMediaType.SERIES
    val spec =
        resolveMediaDetailActions(
            isStreaming = isStreaming,
            isLocal = localFile != null,
            isPlayable = isPlayable,
            streamResumeMs = item.resumePositionMs,
            localResumeMs = localFile?.resumePositionMs ?: 0L,
        )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (spec.showStreamButton) {
            ConsoleButton(
                onClick = { onPlay(item, false) },
                focusRequester = initialFocus,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(spec.streamLabel)
            }
            if (item.resumePositionMs > 0L) {
                ConsoleTonalButton(onClick = { onPlay(item, true) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.ui_start_over))
                }
            }
        }
        if (spec.showPlayLocalButton && localFile != null && onPlayLocal != null) {
            val localRequester = if (!spec.showStreamButton) initialFocus else null
            ConsoleTonalButton(
                onClick = { onPlayLocal(localFile, false) },
                focusRequester = localRequester,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(spec.localLabel)
            }
        }
        if (spec.showDownloadOfflineButton && onDownloadOffline != null) {
            ConsoleTonalButton(onClick = { onDownloadOffline(item) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.ui_download_offline))
            }
        }
        if (spec.deleteLocalLabel != null && localFile != null) {
            ConsoleOutlinedButton(
                onClick = { onRequestDeleteLocal(localFile, spec.deleteLocalLabel) },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(spec.deleteLocalLabel)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailSecondaryActionRow(
    item: JellyfinMediaItem,
    isStreaming: Boolean,
    hasPrimaryButton: Boolean,
    initialFocus: FocusRequester,
    onOpenExternalPlayer: (JellyfinMediaItem, startOver: Boolean) -> Unit,
    onTogglePlayed: (JellyfinMediaItem) -> Unit,
) {
    val isPlayable = item.type != JellyfinMediaType.SERIES
    if (!isStreaming) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ConsoleFilterChip(
            selected = item.isPlayed,
            onClick = { onTogglePlayed(item) },
            focusRequester = if (!hasPrimaryButton) initialFocus else null,
            leadingIcon = {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
            },
            label = { Text(if (item.isPlayed) stringResource(R.string.ui_watched) else stringResource(R.string.ui_unwatched)) },
        )
        if (isPlayable) {
            ConsoleOutlinedButton(
                onClick = { onOpenExternalPlayer(item, false) },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.ui_external_player))
            }
        }
    }
}

@Composable
private fun EpisodeRow(
    entry: UnifiedEpisodeEntry,
    onFocused: () -> Unit,
    onPlayStream: () -> Unit,
    onPlayLocal: () -> Unit,
    onExternal: () -> Unit,
    onDownload: (() -> Unit)?,
    onDeleteLocal: (LocalVideoFile, String) -> Unit,
) {
    val episode = entry.item
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val spec =
        resolveMediaDetailActions(
            isStreaming = entry.isStreaming,
            isLocal = entry.localFile != null,
            isPlayable = true,
            streamResumeMs = episode.resumePositionMs,
            localResumeMs = entry.localFile?.resumePositionMs ?: 0L,
        )
    val primaryAction: () -> Unit = if (spec.showStreamButton) onPlayStream else onPlayLocal
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f),
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .onFocusChanged { if (it.hasFocus) onFocused() }
                .consoleClickable(cornerRadius = 10.dp, interactionSource = interaction, onClick = primaryAction)
                .consoleFocusRing(focused, 10.dp, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.ui_play), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                val epLabel = episode.episodeNumber?.let { "E$it · " }.orEmpty()
                Text(
                    text = "$epLabel${episode.title}",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (episode.runtimeMs > 0L) {
                        Text(
                            text = formatRuntimeMs(episode.runtimeMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (entry.isStreaming) MetaPill("Streaming")
                    if (entry.isLocal) MetaPill("Local")
                }
            }
            if (spec.showStreamButton && spec.showPlayLocalButton && entry.localFile != null) {
                ConsoleTonalButton(onClick = onPlayLocal, modifier = Modifier.padding(end = 6.dp)) {
                    Text(spec.localLabel, maxLines = 1)
                }
            }
            if (spec.showDownloadOfflineButton && onDownload != null) {
                IconButton(onClick = onDownload, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.Rounded.Download,
                        contentDescription = stringResource(R.string.ui_download_offline),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (spec.deleteLocalLabel != null && entry.localFile != null) {
                IconButton(onClick = { onDeleteLocal(entry.localFile, spec.deleteLocalLabel) }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = spec.deleteLocalLabel, modifier = Modifier.size(18.dp))
                }
            }
            if (entry.isStreaming) {
                IconButton(onClick = onExternal, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = stringResource(R.string.ui_external_player),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LocalFileDeleteConfirmDialog(
    title: String,
    file: LocalVideoFile,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val cancelFocus = rememberDialogInitialFocusRequester("delete_local_file")
    val sizeText = remember(file.sizeBytes) { formatLocalFileSize(file.sizeBytes) }
    ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.consoleDialogKeys(swapNintendo, onDismiss),
        title = { Text("$title?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.ui_this_permanently_removes_the_local_video),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.ui_file, file.fileName),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.ui_size, sizeText),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        dismissButton = {
            ConsoleOutlinedButton(onClick = onDismiss, focusRequester = cancelFocus) { Text(stringResource(R.string.ui_cancel)) }
        },
        confirmButton = {
            ConsoleButton(onClick = onConfirm) { Text(stringResource(R.string.ui_delete)) }
        },
    )
}

private fun formatRuntimeMs(runtimeMs: Long): String {
    val totalMinutes = (runtimeMs / 60_000L).coerceAtLeast(1L)
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return if (hours > 0L) "${hours}h ${mins}m" else "${mins}m"
}

private data class DetailSheetCallbacks(
    val onPlay: (JellyfinMediaItem, startOver: Boolean) -> Unit,
    val onPlayLocal: ((LocalVideoFile, startOver: Boolean) -> Unit)?,
    val onOpenExternalPlayer: (JellyfinMediaItem, startOver: Boolean) -> Unit,
    val onTogglePlayed: (JellyfinMediaItem) -> Unit,
    val onDownloadOffline: ((JellyfinMediaItem) -> Unit)?,
    val onRequestDeleteLocal: (LocalVideoFile, String) -> Unit,
    val onFocusedEpisodeChanged: ((JellyfinMediaItem?) -> Unit)?,
    val onDismiss: () -> Unit,
)

@Composable
private fun MediaDetailPageContent(
    item: JellyfinMediaItem,
    isStreaming: Boolean,
    isLocal: Boolean,
    localFile: LocalVideoFile?,
    effectiveSeasons: List<JellyfinMediaItem>,
    selectedSeason: JellyfinMediaItem?,
    visibleEpisodes: List<UnifiedEpisodeEntry>,
    isLoadingSeries: Boolean,
    initialFocus: FocusRequester,
    callbacks: DetailSheetCallbacks,
    onSelectSeason: (JellyfinMediaItem) -> Unit,
) {
    LazyColumn(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding)
                .padding(top = ConsoleScreenChrome.ScreenTopPadding),
        contentPadding = ConsoleScreenChrome.ListContentPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "media_detail_header", contentType = "detail_header") {
            ConsoleTabHeader(
                title = item.title,
                subtitle = buildMediaDetailSubtitle(item, isStreaming, isLocal),
                onBack = callbacks.onDismiss,
            )
        }
        item(key = "media_detail_hero", contentType = "detail_hero") {
            MediaDetailHeroSection(
                item = item,
                isStreaming = isStreaming,
                isLocal = isLocal,
                localFile = localFile,
                initialFocus = initialFocus,
                callbacks = callbacks,
            )
        }
        if (item.type == JellyfinMediaType.SERIES) {
            if (isLoadingSeries) {
                item(key = "media_detail_loading", contentType = "loading") {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(3.dp))
                }
            }
            if (effectiveSeasons.isNotEmpty()) {
                item(key = "media_detail_seasons", contentType = "seasons") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 4.dp),
                    ) {
                        items(effectiveSeasons, key = { it.id }) { season ->
                            ConsoleFilterChip(
                                selected = season.id == selectedSeason?.id,
                                onClick = { onSelectSeason(season) },
                                label = { Text(season.title) },
                            )
                        }
                    }
                }
            }
            if (visibleEpisodes.isNotEmpty()) {
                item(key = "media_detail_episodes_header", contentType = "section_header") {
                    Text(
                        text = stringResource(R.string.ui_episodes_2, visibleEpisodes.size),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
                items(visibleEpisodes, key = { it.item.id }, contentType = { "episode_row" }) { entry ->
                    EpisodeRow(
                        entry = entry,
                        onFocused = { callbacks.onFocusedEpisodeChanged?.invoke(entry.item) },
                        onPlayStream = { callbacks.onPlay(entry.item, false) },
                        onPlayLocal = { entry.localFile?.let { callbacks.onPlayLocal?.invoke(it, false) } },
                        onExternal = { callbacks.onOpenExternalPlayer(entry.item, false) },
                        onDownload = callbacks.onDownloadOffline?.let { cb -> { cb(entry.item) } },
                        onDeleteLocal = callbacks.onRequestDeleteLocal,
                    )
                }
            }
        }
    }
}
