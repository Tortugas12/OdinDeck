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
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleFilterChip
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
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
) {
    val swapButtons = LocalSwapNintendoButtons.current
    val inputModeManager = LocalInputModeManager.current
    val overlayRecoveryEpoch = LocalOverlayFocusRecoveryEpoch.current
    val initialFocus = remember(item.id) { FocusRequester() }
    var sheetHasFocus by remember(item.id) { mutableStateOf(false) }
    BackHandler(enabled = true) { onDismiss() }
    RequestInitialFocus(focusRequester = initialFocus, key = item.id, restoreWithStageEpoch = false)
    LaunchedEffect(overlayRecoveryEpoch) {
        if (shouldRecoverOverlayFocus(isVisible = true, isActiveLayer = true, overlayRecoveryEpoch, sheetHasFocus)) {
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
                    if (decision is KeyDispatchDecision.EmitAndConsume && decision.action == GamepadAction.BACK) {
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
                    .topmostFocusClamp(true)
                    .pointerInput(Unit) { detectTapGestures { /* consume */ } },
        ) {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                DetailBackdropHeader(item = item, onDismiss = onDismiss)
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
                        initialFocus = initialFocus,
                        onPlay = onPlay,
                        onOpenExternalPlayer = onOpenExternalPlayer,
                        onTogglePlayed = onTogglePlayed,
                        onDownloadOffline = onDownloadOffline,
                    )
                    if (item.type == JellyfinMediaType.SERIES) {
                        SeriesEpisodesSection(
                            seasons = seasons,
                            episodes = episodes,
                            isLoading = isLoadingSeries,
                            onPlayEpisode = { ep -> onPlay(ep, false) },
                            onExternalEpisode = { ep -> onOpenExternalPlayer(ep, false) },
                            onDownloadEpisode = onDownloadOffline,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailBackdropHeader(
    item: JellyfinMediaItem,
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
    initialFocus: FocusRequester,
    onPlay: (JellyfinMediaItem, startOver: Boolean) -> Unit,
    onOpenExternalPlayer: (JellyfinMediaItem, startOver: Boolean) -> Unit,
    onTogglePlayed: (JellyfinMediaItem) -> Unit,
    onDownloadOffline: ((JellyfinMediaItem) -> Unit)? = null,
) {
    val isPlayable = item.type != JellyfinMediaType.SERIES
    val hasResume = item.resumePositionMs > 0L
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (isPlayable) {
            ConsoleButton(
                onClick = { onPlay(item, false) },
                focusRequester = initialFocus,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (hasResume) "Resume" else "Play")
            }
            if (hasResume) {
                ConsoleTonalButton(onClick = { onPlay(item, true) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Start Over")
                }
            }
            if (onDownloadOffline != null) {
                ConsoleTonalButton(onClick = { onDownloadOffline(item) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Download Offline")
                }
            }
            ConsoleOutlinedButton(onClick = { onOpenExternalPlayer(item, false) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Open in External Player")
            }
        }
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

@Composable
private fun SeriesEpisodesSection(
    seasons: List<JellyfinMediaItem>,
    episodes: List<JellyfinMediaItem>,
    isLoading: Boolean,
    onPlayEpisode: (JellyfinMediaItem) -> Unit,
    onExternalEpisode: (JellyfinMediaItem) -> Unit,
    onDownloadEpisode: ((JellyfinMediaItem) -> Unit)? = null,
) {
    var selectedSeasonId by remember(seasons) { mutableStateOf(seasons.firstOrNull()?.id) }
    val visibleEpisodes =
        remember(episodes, selectedSeasonId) {
            if (selectedSeasonId == null) episodes else episodes.filter { it.seasonId == selectedSeasonId }
        }
    if (isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(3.dp))
    if (seasons.isNotEmpty()) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
            items(seasons, key = { it.id }) { season ->
                ConsoleFilterChip(
                    selected = season.id == selectedSeasonId,
                    onClick = { selectedSeasonId = season.id },
                    label = { Text(season.title) },
                )
            }
        }
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp)) {
        items(visibleEpisodes, key = { it.id }) { ep ->
            EpisodeRow(
                episode = ep,
                onPlay = { onPlayEpisode(ep) },
                onExternal = { onExternalEpisode(ep) },
                onDownload = onDownloadEpisode?.let { cb -> { cb(ep) } },
            )
        }
    }
}

@Composable
private fun EpisodeRow(
    episode: JellyfinMediaItem,
    onPlay: () -> Unit,
    onExternal: () -> Unit,
    onDownload: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .consoleClickable(interactionSource = interaction, onClick = onPlay)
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
                if (episode.runtimeMs > 0L) {
                    Text(
                        text = formatRuntimeMs(episode.runtimeMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (episode.isPlayed) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Watched",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            if (onDownload != null) {
                IconButton(onClick = onDownload, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Download, contentDescription = "Download Offline", modifier = Modifier.size(18.dp))
                }
            }
            IconButton(onClick = onExternal, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "External Player", modifier = Modifier.size(18.dp))
            }
        }
    }
}

private fun formatRuntimeMs(runtimeMs: Long): String {
    val totalMinutes = (runtimeMs / 60_000L).coerceAtLeast(1L)
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return if (hours > 0L) "${hours}h ${mins}m" else "${mins}m"
}
