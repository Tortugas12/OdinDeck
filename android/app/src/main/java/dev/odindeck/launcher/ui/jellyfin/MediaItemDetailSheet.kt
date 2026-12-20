package dev.odindeck.launcher.ui.jellyfin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaType
import dev.odindeck.launcher.data.jellyfin.offline.LocalVideoFile
import dev.odindeck.launcher.ui.components.ConsoleAlertDialog
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleFilterChip
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.components.rememberDialogInitialFocusRequester
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.KeyDispatchDecision
import dev.odindeck.launcher.ui.input.KeyDispatchHelper
import dev.odindeck.launcher.ui.input.LocalOverlayFocusRecoveryEpoch
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.input.shouldRecoverOverlayFocus
import dev.odindeck.launcher.ui.input.topmostFocusClamp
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
) {
    val swapButtons = LocalSwapNintendoButtons.current
    val inputModeManager = LocalInputModeManager.current
    val overlayRecoveryEpoch = LocalOverlayFocusRecoveryEpoch.current
    val initialFocus = remember(item.id) { FocusRequester() }
    var sheetHasFocus by remember(item.id) { mutableStateOf(false) }
    var pendingDelete by remember(item.id) { mutableStateOf<PendingLocalDelete?>(null) }
    val isStreaming = unifiedItem?.isStreaming ?: true
    val localFile = unifiedItem?.localFile
    val isLocal = unifiedItem?.isLocal ?: false

    BackHandler(enabled = pendingDelete == null) { onDismiss() }
    RequestInitialFocus(focusRequester = initialFocus, key = item.id, restoreWithStageEpoch = false)
    LaunchedEffect(overlayRecoveryEpoch) {
        if (pendingDelete == null && shouldRecoverOverlayFocus(true, true, overlayRecoveryEpoch, sheetHasFocus)) {
            acquireFocusWithRetry(initialFocus, inputModeManager)
        }
    }
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.72f))
                .pointerInput(Unit) { detectTapGestures { onDismiss() } }
                .onPreviewKeyEvent { keyEvent ->
                    val native = keyEvent.nativeKeyEvent
                    val decision = KeyDispatchHelper.decide(native.keyCode, native.action, native.repeatCount, swapButtons)
                    if (pendingDelete == null && decision is KeyDispatchDecision.EmitAndConsume && decision.action == GamepadAction.BACK) {
                        if (decision.shouldEmit) onDismiss()
                        true
                    } else {
                        false
                    }
                },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            modifier =
                Modifier
                    .padding(20.dp)
                    .widthIn(max = 780.dp)
                    .fillMaxWidth()
                    .heightIn(max = 620.dp)
                    .onFocusChanged { sheetHasFocus = it.hasFocus }
                    .topmostFocusClamp(pendingDelete == null)
                    .pointerInput(Unit) { detectTapGestures { /* consume */ } },
        ) {
            DetailSheetBody(
                item = item,
                isStreaming = isStreaming,
                isLocal = isLocal,
                unifiedItem = unifiedItem,
                seasons = seasons,
                episodes = episodes,
                isLoadingSeries = isLoadingSeries,
                initialFocus = initialFocus,
                callbacks =
                    DetailSheetCallbacks(
                        onPlay = onPlay,
                        onPlayLocal = onPlayLocal,
                        onOpenExternalPlayer = onOpenExternalPlayer,
                        onTogglePlayed = onTogglePlayed,
                        onDownloadOffline = onDownloadOffline,
                        onRequestDeleteLocal = { file, title -> pendingDelete = PendingLocalDelete(file, title) },
                        onDismiss = onDismiss,
                    ),
            )
        }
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
private fun DetailBackdropHeader(
    item: JellyfinMediaItem,
    isStreaming: Boolean,
    isLocal: Boolean,
    onDismiss: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxWidth().height(180.dp)) {
        val hero = item.backdropImageUrl ?: item.primaryImageUrl
        if (hero != null) {
            AsyncImage(model = hero, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Box(
            modifier =
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.25f), MaterialTheme.colorScheme.surfaceContainerHigh)),
                ),
        )
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            item.primaryImageUrl?.let { poster ->
                AsyncImage(
                    model = poster,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.width(74.dp).aspectRatio(0.68f).clip(RoundedCornerShape(10.dp)),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                item.seriesName?.let { series ->
                    Text(series, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                    if (isStreaming) MetaPill("Streaming")
                    if (isLocal) MetaPill("Local")
                }
            }
        }
        IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(48.dp)) {
            Icon(Icons.Rounded.Close, contentDescription = "Close")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailMetadataRow(item: JellyfinMediaItem) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item.year?.let { MetaPill(it.toString()) }
        if (item.runtimeMs > 0L) MetaPill(formatRuntimeMs(item.runtimeMs))
        item.communityRating?.let { MetaPill(String.format(Locale.US, "★ %.1f", it)) }
        item.genres.take(3).forEach { MetaPill(it) }
    }
}

@Composable
private fun MetaPill(text: String) {
    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Text(text, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailActionButtons(
    item: JellyfinMediaItem,
    isStreaming: Boolean,
    localFile: LocalVideoFile?,
    initialFocus: FocusRequester,
    onPlay: (JellyfinMediaItem, startOver: Boolean) -> Unit,
    onPlayLocal: ((LocalVideoFile, startOver: Boolean) -> Unit)?,
    onOpenExternalPlayer: (JellyfinMediaItem, startOver: Boolean) -> Unit,
    onTogglePlayed: (JellyfinMediaItem) -> Unit,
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
                    Text("Start Over")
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
                Text("Download Offline")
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
        if (isPlayable && isStreaming) {
            ConsoleOutlinedButton(onClick = { onOpenExternalPlayer(item, false) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("External Player")
            }
        }
        if (isStreaming) {
            ConsoleOutlinedButton(
                onClick = { onTogglePlayed(item) },
                focusRequester = if (!isPlayable) initialFocus else null,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (item.isPlayed) "Mark Unwatched" else "Mark Watched")
            }
        }
    }
}

@Composable
private fun SeriesEpisodesSection(
    seasons: List<JellyfinMediaItem>,
    episodes: List<UnifiedEpisodeEntry>,
    isLoading: Boolean,
    onPlayStreamEpisode: (JellyfinMediaItem) -> Unit,
    onPlayLocalEpisode: (LocalVideoFile) -> Unit,
    onExternalEpisode: (JellyfinMediaItem) -> Unit,
    onDownloadEpisode: ((JellyfinMediaItem) -> Unit)?,
    onRequestDeleteLocal: (LocalVideoFile, String) -> Unit,
) {
    var selectedSeason by remember(seasons) { mutableStateOf(seasons.firstOrNull()) }
    val visibleEpisodes =
        remember(episodes, selectedSeason) {
            val s = selectedSeason ?: return@remember episodes
            episodes.filter { ep ->
                ep.item.seasonId == s.id || (s.seasonNumber != null && ep.item.seasonNumber == s.seasonNumber)
            }
        }
    if (isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(3.dp))
    if (seasons.isNotEmpty()) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
            items(seasons, key = { it.id }) { season ->
                ConsoleFilterChip(
                    selected = season.id == selectedSeason?.id,
                    onClick = { selectedSeason = season },
                    label = { Text(season.title) },
                )
            }
        }
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp)) {
        items(visibleEpisodes, key = { it.item.id }) { entry ->
            EpisodeRow(
                entry = entry,
                onPlayStream = { onPlayStreamEpisode(entry.item) },
                onPlayLocal = { entry.localFile?.let(onPlayLocalEpisode) },
                onExternal = { onExternalEpisode(entry.item) },
                onDownload = onDownloadEpisode?.let { cb -> { cb(entry.item) } },
                onDeleteLocal = { file, label -> onRequestDeleteLocal(file, label) },
            )
        }
    }
}

@Composable
private fun EpisodeRow(
    entry: UnifiedEpisodeEntry,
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
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .consoleClickable(interactionSource = interaction, onClick = primaryAction)
                .consoleFocusRing(focused, 10.dp, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = MaterialTheme.colorScheme.primary)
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
                    Icon(Icons.Rounded.Download, contentDescription = "Download Offline", modifier = Modifier.size(18.dp))
                }
            }
            if (spec.deleteLocalLabel != null && entry.localFile != null) {
                IconButton(onClick = { onDeleteLocal(entry.localFile, spec.deleteLocalLabel) }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = spec.deleteLocalLabel, modifier = Modifier.size(18.dp))
                }
            }
            if (entry.isStreaming) {
                IconButton(onClick = onExternal, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "External Player", modifier = Modifier.size(18.dp))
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
                    text = "This permanently removes the local video file from your device storage.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "File: ${file.fileName}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Size: $sizeText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        dismissButton = {
            ConsoleOutlinedButton(onClick = onDismiss, focusRequester = cancelFocus) { Text("Cancel") }
        },
        confirmButton = {
            ConsoleButton(onClick = onConfirm) { Text("Delete") }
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
    val onDismiss: () -> Unit,
)

@Composable
private fun DetailSheetBody(
    item: JellyfinMediaItem,
    isStreaming: Boolean,
    isLocal: Boolean,
    unifiedItem: UnifiedMediaItem?,
    seasons: List<JellyfinMediaItem>,
    episodes: List<JellyfinMediaItem>,
    isLoadingSeries: Boolean,
    initialFocus: FocusRequester,
    callbacks: DetailSheetCallbacks,
) {
    Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        DetailBackdropHeader(item = item, isStreaming = isStreaming, isLocal = isLocal, onDismiss = callbacks.onDismiss)
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DetailMetadataRow(item)
            if (item.overview.isNotBlank()) {
                Text(
                    text = item.overview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            DetailActionButtons(
                item = item,
                isStreaming = isStreaming,
                localFile = unifiedItem?.localFile,
                initialFocus = initialFocus,
                onPlay = callbacks.onPlay,
                onPlayLocal = callbacks.onPlayLocal,
                onOpenExternalPlayer = callbacks.onOpenExternalPlayer,
                onTogglePlayed = callbacks.onTogglePlayed,
                onDownloadOffline = callbacks.onDownloadOffline,
                onRequestDeleteLocal = callbacks.onRequestDeleteLocal,
            )
            if (item.type == JellyfinMediaType.SERIES) {
                val localEpisodes = unifiedItem?.localEpisodes.orEmpty()
                val effectiveSeasons = if (seasons.isNotEmpty()) seasons else buildLocalSeasons(localEpisodes)
                val mergedEpisodes =
                    remember(episodes, localEpisodes, isStreaming) {
                        mergeSeriesEpisodes(if (isStreaming) episodes else emptyList(), localEpisodes)
                    }
                SeriesEpisodesSection(
                    seasons = effectiveSeasons,
                    episodes = mergedEpisodes,
                    isLoading = isLoadingSeries,
                    onPlayStreamEpisode = { ep -> callbacks.onPlay(ep, false) },
                    onPlayLocalEpisode = { file -> callbacks.onPlayLocal?.invoke(file, false) },
                    onExternalEpisode = { ep -> callbacks.onOpenExternalPlayer(ep, false) },
                    onDownloadEpisode = callbacks.onDownloadOffline,
                    onRequestDeleteLocal = callbacks.onRequestDeleteLocal,
                )
            }
        }
    }
}
