package dev.odindeck.launcher.ui.jellyfin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.input.LocalOverlayFocusRecoveryEpoch
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.topmostFocusClamp
import java.util.Locale

@Composable
fun JellyfinPlayerHud(
    item: JellyfinMediaItem?,
    uiState: JellyfinPlayerUiState,
    hasPrevEpisode: Boolean,
    hasNextEpisode: Boolean,
    callbacks: JellyfinPlayerHudCallbacks,
    modifier: Modifier = Modifier,
    hudWakeEpoch: Int = 0,
) {
    val playPauseFocus = remember { FocusRequester() }
    val overlayRecoveryEpoch = LocalOverlayFocusRecoveryEpoch.current
    RequestInitialFocus(
        focusRequester = playPauseFocus,
        key = item?.id ?: "player_hud",
        restoreWithStageEpoch = false,
        extraRestoreEpoch = hudWakeEpoch + overlayRecoveryEpoch * 32,
    )
    Box(modifier = modifier.fillMaxSize().topmostFocusClamp(true)) {
        PlayerTopBar(
            item = item,
            isHlsFallback = uiState.isHlsFallbackActive,
            onOpenExternalPlayer = callbacks.onOpenExternalPlayer,
            onExit = callbacks.onExit,
            modifier = Modifier.align(Alignment.TopCenter),
        )
        if (uiState.isBuffering && uiState.errorMessage == null) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.Center).size(48.dp),
            )
        }
        uiState.errorMessage?.let { error ->
            PlayerErrorCard(
                message = error,
                onRetry = callbacks.onRetry,
                onOpenExternalPlayer = callbacks.onOpenExternalPlayer,
                onExit = callbacks.onExit,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        PlayerBottomBar(
            uiState = uiState,
            hasPrevEpisode = hasPrevEpisode,
            hasNextEpisode = hasNextEpisode,
            playPauseFocus = playPauseFocus,
            callbacks = callbacks,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun PlayerTopBar(
    item: JellyfinMediaItem?,
    isHlsFallback: Boolean,
    onOpenExternalPlayer: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val subtitle =
        remember(item) {
            buildList {
                item?.seriesName?.takeIf { it.isNotBlank() }?.let(::add)
                val s = item?.seasonNumber
                val e = item?.episodeNumber
                if (s != null && e != null) add(String.format(Locale.US, "S%02dE%02d", s, e))
                add(if (isHlsFallback) "HLS Transcode" else "Direct Play")
            }.joinToString(" · ")
        }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.82f), Color.Transparent)))
                .padding(horizontal = 24.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
            Text(
                text = item?.title.orEmpty().ifBlank { "Now Playing" },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ConsoleOutlinedButton(onClick = onOpenExternalPlayer) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text("External Player")
            }
            ConsoleOutlinedButton(onClick = onExit) {
                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text("Exit")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerSeekBarRow(
    duration: Long,
    clampedPos: Long,
    remaining: Long,
    onSeekTo: (Long) -> Unit,
) {
    val sliderState =
        remember(duration) {
            SliderState(
                value = clampedPos.toFloat() / duration.toFloat(),
                trackRange = 0f..1f,
            )
        }
    LaunchedEffect(clampedPos, duration, sliderState.isDragging) {
        if (!sliderState.isDragging) {
            sliderState.value = clampedPos.toFloat() / duration.toFloat()
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(JellyfinPlayerLogic.formatTimeMs(clampedPos), style = MaterialTheme.typography.labelMedium, color = Color.White)
        Slider(
            state = sliderState,
            onValueChange = { fraction -> sliderState.value = fraction },
            onValueChangeFinished = { onSeekTo((sliderState.value * duration).toLong()) },
            colors =
                SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                ),
            modifier = Modifier.weight(1f).focusProperties { canFocus = false },
        )
        Text("-${JellyfinPlayerLogic.formatTimeMs(remaining)}", style = MaterialTheme.typography.labelMedium, color = Color.White)
    }
}

@Composable
private fun PlayerBottomBar(
    uiState: JellyfinPlayerUiState,
    hasPrevEpisode: Boolean,
    hasNextEpisode: Boolean,
    playPauseFocus: FocusRequester,
    callbacks: JellyfinPlayerHudCallbacks,
    modifier: Modifier = Modifier,
) {
    val duration = uiState.durationMs.coerceAtLeast(1L)
    val clampedPos = uiState.positionMs.coerceIn(0L, duration)
    val remaining = (uiState.durationMs - clampedPos).coerceAtLeast(0L)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))))
                .padding(horizontal = 24.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PlayerSeekBarRow(
            duration = duration,
            clampedPos = clampedPos,
            remaining = remaining,
            onSeekTo = callbacks.onSeekTo,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (hasPrevEpisode) {
                    ConsoleTonalButton(onClick = callbacks.onPrevEpisode) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous Episode")
                    }
                }
                ConsoleTonalButton(onClick = { callbacks.onSeekBy(JellyfinPlayerLogic.SEEK_BACKWARD_MS) }) {
                    Icon(Icons.Rounded.Replay10, contentDescription = "Seek back 10s")
                }
                ConsoleButton(onClick = callbacks.onTogglePlayPause, focusRequester = playPauseFocus) {
                    Icon(
                        imageVector = if (uiState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (uiState.isPlaying) "Pause" else "Play",
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(if (uiState.isPlaying) "Pause" else "Play")
                }
                ConsoleTonalButton(onClick = { callbacks.onSeekBy(JellyfinPlayerLogic.SEEK_FORWARD_MS) }) {
                    Icon(Icons.Rounded.Forward30, contentDescription = "Seek forward 30s")
                }
                if (hasNextEpisode) {
                    ConsoleTonalButton(onClick = callbacks.onNextEpisode) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "Next Episode")
                    }
                }
                ConsoleOutlinedButton(onClick = callbacks.onOpenTrackPicker) {
                    Icon(Icons.Rounded.Subtitles, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Tracks")
                }
            }
        }
        Text(
            text = "A Play/Pause · ◄/► -10s/+30s · L1/R1 Episode · Y Tracks · B Exit",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.68f),
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }
}

@Composable
private fun PlayerErrorCard(
    message: String,
    onRetry: () -> Unit,
    onOpenExternalPlayer: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
        modifier = modifier.widthIn(max = 460.dp).padding(20.dp),
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Playback Error", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ConsoleButton(onClick = onRetry) { Text("Retry") }
                ConsoleOutlinedButton(onClick = onOpenExternalPlayer) { Text("External Player") }
                ConsoleOutlinedButton(onClick = onExit) { Text("Close") }
            }
        }
    }
}

@Composable
fun JellyfinTrackPickerModal(
    audioTracks: List<PlayerTrackItem>,
    subtitleTracks: List<PlayerTrackItem>,
    subtitlesDisabled: Boolean,
    onSelectAudio: (PlayerTrackItem) -> Unit,
    onSelectSubtitle: (PlayerTrackItem?) -> Unit,
    onDismiss: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    RequestInitialFocus(focusRequester = firstFocus, key = "track_picker", restoreWithStageEpoch = false)
    Box(
        modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier =
                Modifier
                    .widthIn(max = 520.dp)
                    .heightIn(max = 520.dp)
                    .padding(20.dp)
                    .focusProperties { onExit = { cancelFocusChange() } }
                    .focusGroup(),
        ) {
            Column(
                modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Audio & Subtitles", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    ConsoleOutlinedButton(onClick = onDismiss, focusRequester = firstFocus) { Text("Done") }
                }
                Text("Audio Tracks", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                if (audioTracks.isEmpty()) {
                    Text(
                        text = "Default audio track",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    audioTracks.forEach { track ->
                        TrackChoiceButton(
                            label = track.label,
                            selected = track.isSelected,
                            onClick = { onSelectAudio(track) },
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("Subtitles", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                TrackChoiceButton(label = "Off", selected = subtitlesDisabled, onClick = { onSelectSubtitle(null) })
                subtitleTracks.forEach { track ->
                    TrackChoiceButton(
                        label = track.label,
                        selected = !subtitlesDisabled && track.isSelected,
                        onClick = { onSelectSubtitle(track) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackChoiceButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    if (selected) {
        ConsoleButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text("✓ $label") }
    } else {
        ConsoleOutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(label) }
    }
}
