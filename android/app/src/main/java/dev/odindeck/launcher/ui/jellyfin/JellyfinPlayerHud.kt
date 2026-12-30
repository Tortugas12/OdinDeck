package dev.odindeck.launcher.ui.jellyfin

import android.view.KeyEvent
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
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay30
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleSelectableButton
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.input.LocalOverlayFocusRecoveryEpoch
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.input.shouldRecoverOverlayFocus
import dev.odindeck.launcher.ui.input.topmostFocusClamp
import java.util.Locale

@Composable
fun JellyfinPlayerHud(
    item: JellyfinMediaItem?,
    uiState: JellyfinPlayerUiState,
    hasPrevEpisode: Boolean,
    hasNextEpisode: Boolean,
    callbacks: JellyfinPlayerHudCallbacks,
    scrubState: JellyfinScrubState,
    onScrubStateChange: (JellyfinScrubState) -> Unit,
    onBumpHud: () -> Unit,
    modifier: Modifier = Modifier,
    hudWakeEpoch: Int = 0,
    displayIsPlaying: Boolean = uiState.isPlaying,
    displayPositionMs: Long = uiState.positionMs,
    preferTracksFocusOnWake: Boolean = false,
) {
    val playPauseFocus = remember { FocusRequester() }
    val tracksFocus = remember { FocusRequester() }
    val inputModeManager = LocalInputModeManager.current
    RequestInitialFocus(
        focusRequester = playPauseFocus,
        key = item?.id ?: "player_hud",
        restoreWithStageEpoch = false,
        extraRestoreEpoch = if (preferTracksFocusOnWake) 0 else hudWakeEpoch,
    )
    LaunchedEffect(hudWakeEpoch, preferTracksFocusOnWake) {
        if (preferTracksFocusOnWake && hudWakeEpoch > 0) {
            val acquired = acquireFocusWithRetry(tracksFocus, inputModeManager, maxAttempts = TRACK_FOCUS_RETRY_ATTEMPTS)
            if (!acquired) {
                acquireFocusWithRetry(playPauseFocus, inputModeManager, maxAttempts = TRACK_FOCUS_RETRY_ATTEMPTS)
            }
        } else if (hudWakeEpoch > 0) {
            acquireFocusWithRetry(playPauseFocus, inputModeManager, maxAttempts = TRACK_FOCUS_RETRY_ATTEMPTS)
        }
    }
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
            displayIsPlaying = displayIsPlaying,
            displayPositionMs = displayPositionMs,
            hasPrevEpisode = hasPrevEpisode,
            hasNextEpisode = hasNextEpisode,
            playPauseFocus = playPauseFocus,
            tracksFocus = tracksFocus,
            callbacks = callbacks,
            scrubState = scrubState,
            onScrubStateChange = onScrubStateChange,
            onBumpHud = onBumpHud,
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
        remember(item, isHlsFallback) {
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
                Text(stringResource(R.string.ui_external_player))
            }
            ConsoleOutlinedButton(onClick = onExit, modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text(stringResource(R.string.ui_exit))
            }
        }
    }
}

@Composable
private fun PlayerBottomBar(
    uiState: JellyfinPlayerUiState,
    displayIsPlaying: Boolean,
    displayPositionMs: Long,
    hasPrevEpisode: Boolean,
    hasNextEpisode: Boolean,
    playPauseFocus: FocusRequester,
    tracksFocus: FocusRequester,
    callbacks: JellyfinPlayerHudCallbacks,
    scrubState: JellyfinScrubState,
    onScrubStateChange: (JellyfinScrubState) -> Unit,
    onBumpHud: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))))
                .padding(horizontal = 24.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        JellyfinPlayerSeekBar(
            durationMs = uiState.durationMs,
            positionMs = displayPositionMs,
            scrubState = scrubState,
            onScrubStateChange = onScrubStateChange,
            onSeekTo = callbacks.onSeekTo,
            onBumpHud = onBumpHud,
        )
        PlayerTransportButtons(
            uiState = uiState,
            displayIsPlaying = displayIsPlaying,
            hasPrevEpisode = hasPrevEpisode,
            hasNextEpisode = hasNextEpisode,
            playPauseFocus = playPauseFocus,
            tracksFocus = tracksFocus,
            callbacks = callbacks,
        )
        val swapNintendo = dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons.current
        val confirmGlyph =
            dev.odindeck.launcher.ui.components
                .resolveHintButtonLabel("CONFIRM", swapNintendo)
        val backGlyph =
            dev.odindeck.launcher.ui.components
                .resolveHintButtonLabel("BACK", swapNintendo)
        Text(
            text = stringResource(R.string.ui_play_pause_l1_r1_30s_l2_r2_rw_ff_d_pad, confirmGlyph, backGlyph),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.68f),
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }
}

@Composable
private fun PlayerTransportButtons(
    uiState: JellyfinPlayerUiState,
    displayIsPlaying: Boolean,
    hasPrevEpisode: Boolean,
    hasNextEpisode: Boolean,
    playPauseFocus: FocusRequester,
    tracksFocus: FocusRequester,
    callbacks: JellyfinPlayerHudCallbacks,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (hasPrevEpisode) {
                ConsoleTonalButton(onClick = callbacks.onPrevEpisode) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = stringResource(R.string.ui_previous_episode))
                }
            }
            ConsoleTonalButton(onClick = callbacks.onStartOver) {
                Icon(Icons.Rounded.RestartAlt, contentDescription = stringResource(R.string.ui_start_over), modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text(stringResource(R.string.ui_start_over), maxLines = 1, softWrap = false)
            }
            ConsoleTonalButton(
                onClick = { callbacks.onSeekBy(JellyfinPlayerLogic.SEEK_BACKWARD_MS) },
                modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp),
            ) {
                Icon(Icons.Rounded.Replay30, contentDescription = stringResource(R.string.ui_seek_back_30s))
            }
            ConsoleButton(
                onClick = callbacks.onTogglePlayPause,
                focusRequester = playPauseFocus,
                modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp),
            ) {
                Icon(
                    imageVector = if (displayIsPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (displayIsPlaying) stringResource(R.string.ui_pause) else stringResource(R.string.ui_play),
                )
                Spacer(Modifier.size(6.dp))
                Text(if (displayIsPlaying) stringResource(R.string.ui_pause) else stringResource(R.string.ui_play))
            }
            ConsoleTonalButton(
                onClick = { callbacks.onSeekBy(JellyfinPlayerLogic.SEEK_FORWARD_MS) },
                modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp),
            ) {
                Icon(Icons.Rounded.Forward30, contentDescription = stringResource(R.string.ui_seek_forward_30s))
            }
            if (hasNextEpisode) {
                ConsoleTonalButton(onClick = callbacks.onNextEpisode) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = stringResource(R.string.ui_next_episode))
                }
            }
            ConsoleOutlinedButton(onClick = callbacks.onCycleSpeed) {
                Icon(Icons.Rounded.Speed, contentDescription = stringResource(R.string.ui_playback_speed), modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text(JellyfinCinemaLogic.formatPlaybackSpeed(uiState.playbackSpeed), maxLines = 1, softWrap = false)
            }
            ConsoleOutlinedButton(onClick = callbacks.onCycleAspectMode) {
                Icon(
                    Icons.Rounded.AspectRatio,
                    contentDescription = stringResource(R.string.ui_aspect_ratio),
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.size(4.dp))
                Text(uiState.aspectMode.label, maxLines = 1, softWrap = false)
            }
            ConsoleOutlinedButton(
                onClick = callbacks.onOpenTrackPicker,
                focusRequester = tracksFocus,
                modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp),
            ) {
                Icon(Icons.Rounded.Subtitles, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.ui_tracks))
            }
        }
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
            Text(stringResource(R.string.ui_playback_error), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ConsoleButton(onClick = onRetry) { Text(stringResource(R.string.ui_retry)) }
                ConsoleOutlinedButton(onClick = onOpenExternalPlayer) { Text(stringResource(R.string.ui_external_player)) }
                ConsoleOutlinedButton(onClick = onExit) { Text(stringResource(R.string.ui_close)) }
            }
        }
    }
}

internal fun resolveTrackPickerInitialTargetKey(
    audioTracks: List<PlayerTrackItem>,
    subtitleTracks: List<PlayerTrackItem>,
    subtitlesDisabled: Boolean,
): String {
    val selectedAudioIdx = audioTracks.indexOfFirst { it.isSelected }
    if (selectedAudioIdx >= 0) return "audio_$selectedAudioIdx"
    if (audioTracks.isNotEmpty()) return "audio_0"
    if (subtitlesDisabled) return "subtitle_off"
    val selectedSubIdx = subtitleTracks.indexOfFirst { it.isSelected }
    if (selectedSubIdx >= 0) return "subtitle_$selectedSubIdx"
    return "done"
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
    val initialKey =
        remember(audioTracks, subtitleTracks, subtitlesDisabled) {
            resolveTrackPickerInitialTargetKey(audioTracks, subtitleTracks, subtitlesDisabled)
        }
    val initialFocus = remember { FocusRequester() }
    val inputModeManager = LocalInputModeManager.current
    val overlayRecoveryEpoch = LocalOverlayFocusRecoveryEpoch.current
    var modalHasFocus by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        acquireFocusWithRetry(initialFocus, inputModeManager, maxAttempts = TRACK_FOCUS_RETRY_ATTEMPTS)
    }
    LaunchedEffect(overlayRecoveryEpoch) {
        if (
            shouldRecoverOverlayFocus(
                isVisible = true,
                isActiveLayer = true,
                recoveryEpoch = overlayRecoveryEpoch,
                layerHasFocus = modalHasFocus,
            )
        ) {
            acquireFocusWithRetry(initialFocus, inputModeManager, maxAttempts = TRACK_FOCUS_RETRY_ATTEMPTS)
        }
    }

    val swapNintendo = dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons.current
    val backFaceKey = if (swapNintendo) KeyEvent.KEYCODE_BUTTON_A else KeyEvent.KEYCODE_BUTTON_B
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.72f))
                .onFocusChanged { modalHasFocus = it.hasFocus }
                .onPreviewKeyEvent { keyEvent ->
                    val native = keyEvent.nativeKeyEvent
                    val isBackKey =
                        native.keyCode == KeyEvent.KEYCODE_BACK ||
                            native.keyCode == KeyEvent.KEYCODE_ESCAPE ||
                            native.keyCode == backFaceKey
                    if (isBackKey && native.action == KeyEvent.ACTION_DOWN && native.repeatCount == 0) {
                        onDismiss()
                        true
                    } else {
                        isBackKey
                    }
                },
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
            TrackPickerModalContent(
                audioTracks = audioTracks,
                subtitleTracks = subtitleTracks,
                subtitlesDisabled = subtitlesDisabled,
                initialFocusKey = initialKey,
                initialFocus = initialFocus,
                onSelectAudio = onSelectAudio,
                onSelectSubtitle = onSelectSubtitle,
                onDismiss = onDismiss,
            )
        }
    }
}

@Composable
private fun TrackPickerModalContent(
    audioTracks: List<PlayerTrackItem>,
    subtitleTracks: List<PlayerTrackItem>,
    subtitlesDisabled: Boolean,
    initialFocusKey: String,
    initialFocus: FocusRequester,
    onSelectAudio: (PlayerTrackItem) -> Unit,
    onSelectSubtitle: (PlayerTrackItem?) -> Unit,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.ui_audio_subtitles), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            ConsoleOutlinedButton(
                onClick = onDismiss,
                focusRequester = if (initialFocusKey == "done") initialFocus else null,
            ) { Text(stringResource(R.string.ui_done)) }
        }
        Text(
            stringResource(R.string.ui_audio_tracks),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        if (audioTracks.isEmpty()) {
            Text(
                text = stringResource(R.string.ui_default_audio_track),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            audioTracks.forEachIndexed { index, track ->
                TrackChoiceButton(
                    label = track.label,
                    selected = track.isSelected,
                    focusRequester = if (initialFocusKey == "audio_$index") initialFocus else null,
                    onClick = { onSelectAudio(track) },
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.ui_subtitles), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        TrackChoiceButton(
            label = "Off",
            selected = subtitlesDisabled,
            focusRequester = if (initialFocusKey == "subtitle_off") initialFocus else null,
            onClick = { onSelectSubtitle(null) },
        )
        subtitleTracks.forEachIndexed { index, track ->
            TrackChoiceButton(
                label = track.label,
                selected = !subtitlesDisabled && track.isSelected,
                focusRequester = if (initialFocusKey == "subtitle_$index") initialFocus else null,
                onClick = { onSelectSubtitle(track) },
            )
        }
    }
}

@Composable
private fun TrackChoiceButton(
    label: String,
    selected: Boolean,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    ConsoleSelectableButton(
        selected = selected,
        onClick = onClick,
        focusRequester = focusRequester,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(if (selected) "✓ $label" else label)
    }
}

private const val TRACK_FOCUS_RETRY_ATTEMPTS = 12
