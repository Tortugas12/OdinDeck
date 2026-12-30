package dev.odindeck.launcher.ui.jellyfin

import android.app.Activity
import android.content.Context
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.PlayerView
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaSegment
import dev.odindeck.launcher.data.jellyfin.JellyfinPlaybackPlan
import dev.odindeck.launcher.data.jellyfin.JellyfinResult
import dev.odindeck.launcher.ui.input.GamepadAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.withContext

@Composable
internal fun Modifier.playerTapAndSeekGestures(
    showTrackPicker: Boolean,
    onTapSurface: () -> Unit,
    onDirectSeek: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
): Modifier {
    // The gesture coroutine outlives recompositions, so it must read the current player's callbacks.
    val latestOnTapSurface by rememberUpdatedState(onTapSurface)
    val latestOnDirectSeek by rememberUpdatedState(onDirectSeek)
    val latestOnTogglePlayPause by rememberUpdatedState(onTogglePlayPause)
    return pointerInput(showTrackPicker) {
        if (showTrackPicker) return@pointerInput
        val edgeExclusionPx = PLAYER_EDGE_EXCLUSION_DP.dp.toPx()
        detectTapGestures(
            onTap = { latestOnTapSurface() },
            onDoubleTap = { offset ->
                when (classifyPlayerDoubleTapZone(offset.x, size.width.toFloat(), edgeExclusionPx)) {
                    PlayerDoubleTapZone.LEFT_SEEK -> latestOnDirectSeek(-PLAYER_DOUBLE_TAP_SEEK_MS)
                    PlayerDoubleTapZone.RIGHT_SEEK -> latestOnDirectSeek(PLAYER_DOUBLE_TAP_SEEK_MS)
                    PlayerDoubleTapZone.CENTER_TOGGLE -> latestOnTogglePlayPause()
                    null -> Unit
                }
            },
        )
    }
}

/** Puts back the window brightness that was in effect before the player opened, so a swipe never dims the launcher. */
@Composable
internal fun RestoreBrightnessOnExitEffect(activity: Activity?) {
    DisposableEffect(activity) {
        val original = activity?.window?.attributes?.screenBrightness
        onDispose {
            val window = activity?.window
            if (window != null && original != null) {
                window.attributes = window.attributes.apply { screenBrightness = original }
            }
        }
    }
}

internal fun Modifier.playerVerticalSwipeGestures(
    showTrackPicker: Boolean,
    context: Context,
    activity: Activity?,
    onGestureChange: (PlayerVerticalSwipeZone, Float) -> Unit,
): Modifier =
    pointerInput(showTrackPicker) {
        if (showTrackPicker) return@pointerInput
        val edgeExclusionPx = PLAYER_EDGE_EXCLUSION_DP.dp.toPx()
        var dragZone: PlayerVerticalSwipeZone? = null
        var startLevel = 0.5f
        var cumulativeY = 0f
        detectVerticalDragGestures(
            onDragStart = { start ->
                dragZone =
                    classifyPlayerVerticalSwipeZone(
                        startX = start.x,
                        startY = start.y,
                        widthPx = size.width.toFloat(),
                        heightPx = size.height.toFloat(),
                        edgeExclusionPx = edgeExclusionPx,
                    )
                cumulativeY = 0f
                startLevel =
                    when (dragZone) {
                        PlayerVerticalSwipeZone.BRIGHTNESS -> readCurrentBrightnessLevel(activity)
                        PlayerVerticalSwipeZone.VOLUME -> readCurrentVolumeLevel(context)
                        null -> 0.5f
                    }
            },
            onDragEnd = { dragZone = null },
            onDragCancel = { dragZone = null },
            onVerticalDrag = { change, dragAmount ->
                val zone = dragZone ?: return@detectVerticalDragGestures
                change.consume()
                cumulativeY += dragAmount
                val nextLevel = computeAdjustedNormalizedLevel(startLevel, cumulativeY, size.height.toFloat())
                when (zone) {
                    PlayerVerticalSwipeZone.BRIGHTNESS -> applyBrightnessLevel(activity, nextLevel)
                    PlayerVerticalSwipeZone.VOLUME -> applyVolumeLevel(context, nextLevel)
                }
                onGestureChange(zone, nextLevel)
            },
        )
    }

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun PlayerVideoSurface(
    controller: JellyfinPlayerController?,
    resizeMode: Int,
) {
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                keepScreenOn = false
                isFocusable = false
                isFocusableInTouchMode = false
                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            }
        },
        update = { view ->
            view.player = controller?.exoPlayer
            view.resizeMode = resizeMode
        },
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
internal fun PlayerInteractiveEffects(
    plan: JellyfinPlaybackPlan,
    jellyfinViewModel: JellyfinViewModel,
    state: PlayerInteractiveState,
    controller: JellyfinPlayerController?,
    uiState: JellyfinPlayerUiState,
    rootFocus: FocusRequester,
    triggerScrubState: TriggerScrubState,
    triggerResetToken: Int,
    gamepadActions: SharedFlow<GamepadAction>,
    onDirectSeek: (Long) -> Unit,
    handleBack: () -> Unit,
) {
    PlayerMediaSegmentsEffect(plan = plan, jellyfinViewModel = jellyfinViewModel) { state.mediaSegments = it }
    LaunchedEffect(state.directSeekPillToken, state.isTriggerScrubbing) {
        if (state.directSeekPillToken > 0 && !state.isTriggerScrubbing) {
            delay(DIRECT_SEEK_PILL_DURATION_MS)
            state.directSeekPillText = null
        }
    }
    LaunchedEffect(state.gesturePillToken) {
        if (state.gesturePillToken > 0) {
            delay(PLAYER_GESTURE_PILL_TIMEOUT_MS)
            state.activeGestureZone = null
        }
    }
    PlayerTriggerScrubEffect(
        LocalPlayerTriggerEvents.current,
        triggerScrubState,
        state.showTrackPicker,
        triggerResetToken,
        { state.startTriggerScrub(uiState.positionMs, uiState.isPlaying) },
        { trigger ->
            val delta = if (trigger == PlayerTrigger.R2) TRIGGER_SCRUB_STEP_MS else -TRIGGER_SCRUB_STEP_MS
            controller?.seekTo(state.advanceTriggerScrub(uiState.durationMs, delta))
        },
        { state.endTriggerScrub()?.let { controller?.seekTo(it) } },
    )
    PlayerHudAutoHideEffect(
        state.hudVisible,
        state.hudInteractionToken,
        uiState.isPlaying,
        state.showTrackPicker,
        state.isAnyScrubbing,
        uiState.errorMessage,
    ) { state.hudVisible = false }
    PlayerFocusRecoveryEffect(state.hudVisible, state.showTrackPicker, state.playerHasFocus, rootFocus) { state.hudWakeEpoch += 1 }
    BackHandler(enabled = true, onBack = handleBack)
    PlayerGamepadEffect(
        gamepadActions,
        state.showTrackPicker,
        handleBack,
        { onDirectSeek(JellyfinPlayerLogic.SEEK_BACKWARD_MS) },
        { onDirectSeek(JellyfinPlayerLogic.SEEK_FORWARD_MS) },
        state::toggleTrackPicker,
    )
    PlayerFallbackKeyEffect(LocalPlayerKeyFallbackEvents.current, state, controller, rootFocus)
}

@Composable
internal fun PlayerMediaSegmentsEffect(
    plan: JellyfinPlaybackPlan,
    jellyfinViewModel: JellyfinViewModel,
    onLoaded: (List<JellyfinMediaSegment>) -> Unit,
) {
    LaunchedEffect(plan.itemId) {
        onLoaded(emptyList())
        if (!JellyfinDownloadsViewModel.isLocalPlaybackPlan(plan)) {
            val result = withContext(Dispatchers.IO) { jellyfinViewModel.mediaRepository.getMediaSegments(plan.itemId) }
            if (result is JellyfinResult.Success) {
                onLoaded(result.data)
            }
        }
    }
}
