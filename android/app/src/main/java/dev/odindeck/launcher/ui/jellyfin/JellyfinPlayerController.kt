package dev.odindeck.launcher.ui.jellyfin

import android.content.Context
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import dev.odindeck.launcher.data.jellyfin.JellyfinAuthHeaderBuilder
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinPlaybackPlan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.Locale

@Immutable
data class PlayerTrackItem(
    val id: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val language: String? = null,
    val isSelected: Boolean = false,
)

@Immutable
data class JellyfinPlayerUiState(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = true,
    val isEnded: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isHlsFallbackActive: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val aspectMode: PlayerAspectMode = PlayerAspectMode.FIT,
    val audioTracks: List<PlayerTrackItem> = emptyList(),
    val subtitleTracks: List<PlayerTrackItem> = emptyList(),
    val subtitlesDisabled: Boolean = false,
    val errorMessage: String? = null,
)

data class JellyfinPlayerHudCallbacks(
    val onTogglePlayPause: () -> Unit,
    val onSeekBy: (Long) -> Unit,
    val onSeekTo: (Long) -> Unit,
    val onStartOver: () -> Unit = {},
    val onPrevEpisode: () -> Unit,
    val onNextEpisode: () -> Unit,
    val onCycleSpeed: () -> Unit = {},
    val onCycleAspectMode: () -> Unit = {},
    val onOpenTrackPicker: () -> Unit,
    val onOpenExternalPlayer: () -> Unit,
    val onRetry: () -> Unit,
    val onExit: () -> Unit,
)

object JellyfinPlayerLogic {
    const val SEEK_BACKWARD_MS = -30_000L
    const val SEEK_FORWARD_MS = 30_000L
    const val HEARTBEAT_INTERVAL_MS = 10_000L
    const val POSITION_TICK_MS = 500L
    const val HUD_AUTO_HIDE_MS = 4_000L

    fun clampSeekPosition(
        currentPositionMs: Long,
        deltaMs: Long,
        durationMs: Long,
    ): Long {
        val target = (currentPositionMs + deltaMs).coerceAtLeast(0L)
        return if (durationMs > 0L) target.coerceAtMost(durationMs) else target
    }

    fun shouldFallbackToHls(
        plan: JellyfinPlaybackPlan,
        hasAlreadyFallenBack: Boolean,
    ): Boolean = plan.isDirectPlay && !plan.isHls && !hasAlreadyFallenBack && !plan.hlsFallbackUrl.isNullOrBlank()

    fun buildHlsFallbackPlan(
        plan: JellyfinPlaybackPlan,
        resumePositionMs: Long,
    ): JellyfinPlaybackPlan? {
        val fallbackUrl = plan.hlsFallbackUrl?.takeIf { it.isNotBlank() } ?: return null
        if (!shouldFallbackToHls(plan, hasAlreadyFallenBack = false)) return null
        return plan.copy(
            streamUrl = fallbackUrl,
            isDirectPlay = false,
            isHls = true,
            resumePositionMs = resumePositionMs.coerceAtLeast(0L),
            hlsFallbackUrl = null,
        )
    }

    fun ticksToMs(ticks: Long?): Long = JellyfinAuthHeaderBuilder.ticksToMs(ticks)

    fun msToTicks(positionMs: Long): Long = JellyfinAuthHeaderBuilder.msToTicks(positionMs)

    fun resolveAdjacentEpisode(
        currentItem: JellyfinMediaItem?,
        episodes: List<JellyfinMediaItem>,
        delta: Int,
    ): JellyfinMediaItem? {
        val currentId = currentItem?.id ?: return null
        if (episodes.isEmpty() || delta == 0) return null
        val sorted = episodes.sortedWith(compareBy<JellyfinMediaItem>({ it.seasonNumber ?: 0 }, { it.episodeNumber ?: 0 }))
        val index = sorted.indexOfFirst { it.id == currentId }
        if (index < 0) return null
        return sorted.getOrNull(index + delta)
    }

    fun formatTimeMs(positionMs: Long): String {
        val totalSeconds = (positionMs.coerceAtLeast(0L)) / 1_000L
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun subtitleMimeTypeForCodec(
        codec: String?,
        url: String?,
    ): String {
        val normalized = codec?.trim()?.lowercase().orEmpty()
        val lowerUrl = url?.lowercase().orEmpty()
        return when {
            normalized == "vtt" || normalized == "webvtt" || lowerUrl.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            normalized == "ass" || normalized == "ssa" || lowerUrl.endsWith(".ass") || lowerUrl.endsWith(".ssa") ->
                MimeTypes.TEXT_SSA
            normalized == "ttml" || lowerUrl.endsWith(".ttml") -> MimeTypes.APPLICATION_TTML
            else -> MimeTypes.APPLICATION_SUBRIP
        }
    }

    fun buildSubtitleConfigurations(plan: JellyfinPlaybackPlan): List<MediaItem.SubtitleConfiguration> {
        if (!plan.isDirectPlay) return emptyList()
        return plan.subtitleTracks.mapNotNull { track ->
            val url = track.deliveryUrl?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            MediaItem.SubtitleConfiguration
                .Builder(android.net.Uri.parse(url))
                .setMimeType(subtitleMimeTypeForCodec(track.codec, url))
                .setLanguage(track.language)
                .setLabel(track.label)
                .setSelectionFlags(if (track.isDefault) C.SELECTION_FLAG_DEFAULT else 0)
                .build()
        }
    }
}

/**
 * Encapsulates ExoPlayer lifecycle, OkHttpDataSource backed by JellyfinAuthManager's LAN-safe
 * OkHttpClient, automatic Direct Play -> HLS transcode fallback, audio/subtitle track selection,
 * audio focus, 10s Jellyfin progress heartbeat, and clean stop/release reporting.
 */
@OptIn(UnstableApi::class)
class JellyfinPlayerController(
    context: Context,
    okHttpClient: OkHttpClient,
    initialPlan: JellyfinPlaybackPlan,
    private val scope: CoroutineScope,
    private val onReportStart: (JellyfinPlaybackPlan, Long) -> Unit,
    private val onReportProgress: (JellyfinPlaybackPlan, Long, Boolean) -> Unit,
    private val onReportStopped: (JellyfinPlaybackPlan, Long) -> Unit,
) {
    private var activePlan: JellyfinPlaybackPlan = initialPlan
    private var hasFallenBackToHls: Boolean = initialPlan.isHls
    private var stoppedReported: Boolean = false
    private var isReleased: Boolean = false
    private var heartbeatJob: Job? = null
    private var tickerJob: Job? = null

    private val _uiState = MutableStateFlow(JellyfinPlayerUiState(isHlsFallbackActive = initialPlan.isHls))
    val uiState: StateFlow<JellyfinPlayerUiState> = _uiState.asStateFlow()

    val isLocalSource: Boolean = JellyfinDownloadsViewModel.isLocalPlaybackPlan(initialPlan)

    val exoPlayer: ExoPlayer =
        ExoPlayer
            .Builder(context)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(
                    if (isLocalSource) {
                        DefaultDataSource.Factory(context)
                    } else {
                        OkHttpDataSource.Factory(okHttpClient)
                    },
                ),
            ).setAudioAttributes(
                AudioAttributes
                    .Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                // handleAudioFocus = true
                true,
            ).build()

    private val mediaSession: MediaSession? =
        runCatching {
            MediaSession
                .Builder(context, exoPlayer)
                .setId("odindeck_jf_${initialPlan.itemId}_${SystemClock.elapsedRealtime()}")
                .build()
        }.getOrNull()

    private val listener =
        object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                _uiState.update { it.copy(isPlaying = isPlaying, positionMs = pos) }
                if (!stoppedReported && !isReleased) {
                    onReportProgress(activePlan, pos, !isPlaying)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val duration = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: _uiState.value.durationMs
                _uiState.update {
                    it.copy(
                        isBuffering = playbackState == Player.STATE_BUFFERING,
                        isEnded = playbackState == Player.STATE_ENDED,
                        durationMs = duration,
                    )
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                refreshTrackLists(tracks)
            }

            override fun onPlayerError(error: PlaybackException) {
                handlePlaybackError(error)
            }
        }

    init {
        exoPlayer.addListener(listener)
        loadPlan(initialPlan)
        onReportStart(activePlan, initialPlan.resumePositionMs)
        startCoroutines()
    }

    fun togglePlayPause() {
        if (isReleased) return
        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
    }

    fun pause() {
        if (!isReleased) exoPlayer.pause()
    }

    fun seekBy(deltaMs: Long) {
        if (isReleased) return
        val duration = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
        val target = JellyfinPlayerLogic.clampSeekPosition(exoPlayer.currentPosition, deltaMs, duration)
        seekTo(target)
    }

    fun seekTo(positionMs: Long) {
        if (isReleased) return
        val target = positionMs.coerceAtLeast(0L)
        exoPlayer.seekTo(target)
        _uiState.update { it.copy(positionMs = target) }
        if (!stoppedReported) onReportProgress(activePlan, target, !exoPlayer.isPlaying)
    }

    fun startOver() {
        if (isReleased) return
        exoPlayer.seekTo(0L)
        exoPlayer.play()
        _uiState.update { it.copy(positionMs = 0L, isPlaying = true, isEnded = false) }
        if (!stoppedReported) onReportProgress(activePlan, 0L, false)
    }

    fun cyclePlaybackSpeed() {
        if (isReleased) return
        val nextSpeed = JellyfinCinemaLogic.nextPlaybackSpeed(_uiState.value.playbackSpeed)
        exoPlayer.playbackParameters = PlaybackParameters(nextSpeed)
        _uiState.update { it.copy(playbackSpeed = nextSpeed) }
    }

    fun cycleAspectMode() {
        if (isReleased) return
        _uiState.update { it.copy(aspectMode = it.aspectMode.next()) }
    }

    fun selectAudioTrack(track: PlayerTrackItem) {
        if (isReleased) return
        val group = exoPlayer.currentTracks.groups.getOrNull(track.groupIndex) ?: return
        val params =
            exoPlayer.trackSelectionParameters
                .buildUpon()
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, track.trackIndex))
                .build()
        exoPlayer.trackSelectionParameters = params
    }

    fun selectSubtitleTrack(track: PlayerTrackItem?) {
        if (isReleased) return
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        if (track == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
        } else {
            val group = exoPlayer.currentTracks.groups.getOrNull(track.groupIndex) ?: return
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            builder.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, track.trackIndex))
        }
        exoPlayer.trackSelectionParameters = builder.build()
    }

    fun retryCurrentPlan() {
        if (isReleased) return
        val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
        _uiState.update { it.copy(errorMessage = null, isBuffering = true) }
        loadPlan(activePlan.copy(resumePositionMs = resumePos))
    }

    fun stopAndRelease() {
        if (isReleased) return
        isReleased = true
        val finalPos = exoPlayer.currentPosition.coerceAtLeast(0L)
        heartbeatJob?.cancel()
        tickerJob?.cancel()
        if (!stoppedReported) {
            stoppedReported = true
            onReportStopped(activePlan, finalPos)
        }
        exoPlayer.removeListener(listener)
        runCatching { mediaSession?.release() }
        exoPlayer.stop()
        exoPlayer.release()
    }

    private fun loadPlan(plan: JellyfinPlaybackPlan) {
        activePlan = plan
        val itemBuilder = MediaItem.Builder().setUri(plan.streamUrl)
        if (plan.isHls) itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        val subtitles = JellyfinPlayerLogic.buildSubtitleConfigurations(plan)
        if (subtitles.isNotEmpty()) {
            itemBuilder.setSubtitleConfigurations(subtitles)
        }
        exoPlayer.setMediaItem(itemBuilder.build())
        if (plan.resumePositionMs > 0L) exoPlayer.seekTo(plan.resumePositionMs)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    private fun handlePlaybackError(error: PlaybackException) {
        val currentPos = exoPlayer.currentPosition.coerceAtLeast(activePlan.resumePositionMs)
        if (JellyfinPlayerLogic.shouldFallbackToHls(activePlan, hasFallenBackToHls)) {
            val fallback = JellyfinPlayerLogic.buildHlsFallbackPlan(activePlan, currentPos)
            if (fallback != null) {
                hasFallenBackToHls = true
                _uiState.update { it.copy(isHlsFallbackActive = true, isBuffering = true, errorMessage = null) }
                loadPlan(fallback)
                return
            }
        }
        _uiState.update {
            it.copy(
                isPlaying = false,
                isBuffering = false,
                errorMessage = error.localizedMessage ?: "Playback failed (${error.errorCodeName}).",
            )
        }
    }

    private fun startCoroutines() {
        tickerJob =
            scope.launch {
                while (isActive && !isReleased) {
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val dur = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: _uiState.value.durationMs
                    _uiState.update { it.copy(positionMs = pos, durationMs = dur) }
                    delay(JellyfinPlayerLogic.POSITION_TICK_MS)
                }
            }
        heartbeatJob =
            scope.launch {
                while (isActive && !isReleased) {
                    delay(JellyfinPlayerLogic.HEARTBEAT_INTERVAL_MS)
                    if (!stoppedReported && !isReleased) {
                        onReportProgress(activePlan, exoPlayer.currentPosition.coerceAtLeast(0L), !exoPlayer.isPlaying)
                    }
                }
            }
    }

    private fun refreshTrackLists(tracks: Tracks) {
        val audio = extractTracksByType(tracks, C.TRACK_TYPE_AUDIO, "Audio")
        val subs = extractTracksByType(tracks, C.TRACK_TYPE_TEXT, "Subtitle")
        val subsDisabled = exoPlayer.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
        _uiState.update {
            it.copy(
                audioTracks = audio,
                subtitleTracks = subs,
                subtitlesDisabled = subsDisabled || subs.none { track -> track.isSelected },
            )
        }
    }

    private fun extractTracksByType(
        tracks: Tracks,
        trackType: Int,
        fallbackPrefix: String,
    ): List<PlayerTrackItem> {
        val result = mutableListOf<PlayerTrackItem>()
        tracks.groups.forEachIndexed { groupIdx, group ->
            if (group.type != trackType) return@forEachIndexed
            for (trackIdx in 0 until group.length) {
                if (!group.isTrackSupported(trackIdx)) continue
                val format = group.getTrackFormat(trackIdx)
                val label =
                    format.label?.takeIf { it.isNotBlank() }
                        ?: listOfNotNull(format.language?.uppercase(Locale.US), format.codecs)
                            .joinToString(" · ")
                            .ifBlank { "$fallbackPrefix #${result.size + 1}" }
                result.add(
                    PlayerTrackItem(
                        id = "$trackType:$groupIdx:$trackIdx",
                        groupIndex = groupIdx,
                        trackIndex = trackIdx,
                        label = label,
                        language = format.language,
                        isSelected = group.isTrackSelected(trackIdx),
                    ),
                )
            }
        }
        return result
    }
}
