package dev.odindeck.launcher.ui.jellyfin

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.SystemClock
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.ui.PlayerView
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaSegment
import dev.odindeck.launcher.data.jellyfin.JellyfinPlaybackPlan
import dev.odindeck.launcher.data.jellyfin.JellyfinResult
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.KeyDispatchDecision
import dev.odindeck.launcher.ui.input.LocalOverlayFocusRecoveryEpoch
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.input.shouldRecoverOverlayFocus
import dev.odindeck.launcher.ui.input.topmostFocusClamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/**
 * Full-screen built-in Media3 player overlay mounted at the top of OdinDeckAppHost.
 * Gates FLAG_KEEP_SCREEN_ON strictly on isPlaying, pauses on ON_STOP, releases ExoPlayer
 * cleanly on dispose, and handles gamepad navigation without decorView focus hacks.
 */
@Composable
fun JellyfinPlayerOverlay(
    plan: JellyfinPlaybackPlan,
    item: JellyfinMediaItem?,
    jellyfinViewModel: JellyfinViewModel,
    gamepadActions: SharedFlow<GamepadAction>,
    onLaunchIntent: (Intent) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    downloadsViewModel: JellyfinDownloadsViewModel? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val setMediaPlayerActive = LocalSetMediaPlayerActive.current
    DisposableEffect(setMediaPlayerActive) {
        setMediaPlayerActive?.invoke(true)
        onDispose { setMediaPlayerActive?.invoke(false) }
    }
    val libraryState by jellyfinViewModel.libraryState.collectAsStateWithLifecycle()
    val prevEpisode = remember(item, libraryState.episodes) { JellyfinPlayerLogic.resolveAdjacentEpisode(item, libraryState.episodes, -1) }
    val nextEpisode = remember(item, libraryState.episodes) { JellyfinPlayerLogic.resolveAdjacentEpisode(item, libraryState.episodes, 1) }
    val controller = rememberJellyfinPlayerController(context, plan, jellyfinViewModel, item, downloadsViewModel)
    val uiState by (controller?.uiState?.collectAsState() ?: remember { mutableStateOf(JellyfinPlayerUiState()) })

    PlayerKeepScreenOnEffect(context = context, isPlaying = uiState.isPlaying)
    val triggerResetToken = remember { mutableIntStateOf(0) }
    PlayerLifecyclePauseEffect(lifecycleOwner = lifecycleOwner) {
        triggerResetToken.intValue += 1
        controller?.pause()
    }
    JellyfinPlayerInteractiveLayer(
        plan = plan,
        item = item,
        jellyfinViewModel = jellyfinViewModel,
        controller = controller,
        uiState = uiState,
        prevEpisode = prevEpisode,
        nextEpisode = nextEpisode,
        gamepadActions = gamepadActions,
        onLaunchIntent = onLaunchIntent,
        onDismiss = onDismiss,
        triggerResetToken = triggerResetToken.intValue,
        modifier = modifier,
    )
}

private class PlayerInteractiveState {
    var hudVisible by mutableStateOf(true)
    var hudInteractionToken by mutableIntStateOf(0)
    var hudWakeEpoch by mutableIntStateOf(0)
    var showTrackPicker by mutableStateOf(false)
    var preferTracksFocusOnWake by mutableStateOf(false)
    var playerHasFocus by mutableStateOf(false)
    var scrubState by mutableStateOf(JellyfinScrubState())
    var isTriggerScrubbing by mutableStateOf(false)
    var triggerScrubPositionMs by mutableStateOf<Long?>(null)
    var frozenPlayingState by mutableStateOf<Boolean?>(null)
    var directSeekPillText by mutableStateOf<String?>(null)
    var directSeekPillToken by mutableIntStateOf(0)
    var activeGestureZone by mutableStateOf<PlayerVerticalSwipeZone?>(null)
    var activeGestureLevel by mutableStateOf(0.5f)
    var gesturePillToken by mutableIntStateOf(0)
    var mediaSegments by mutableStateOf<List<JellyfinMediaSegment>>(emptyList())
    var dismissedUpNextItemId by mutableStateOf<String?>(null)
    val backToExitGuard = BackToExitGuard()

    val isAnyScrubbing: Boolean
        get() = scrubState.isGrabbed || isTriggerScrubbing

    fun bumpHud() {
        if (!hudVisible) {
            preferTracksFocusOnWake = false
            hudWakeEpoch += 1
        }
        hudVisible = true
        hudInteractionToken += 1
        backToExitGuard.reset()
    }

    fun wakeHudForFocus() {
        preferTracksFocusOnWake = false
        hudWakeEpoch += 1
        hudVisible = true
        hudInteractionToken += 1
        backToExitGuard.reset()
    }

    fun toggleSurfaceHud() {
        if (showTrackPicker) return
        if (!hudVisible) hudWakeEpoch += 1
        hudVisible = !hudVisible
        if (hudVisible) hudInteractionToken += 1
        backToExitGuard.reset()
    }

    fun updateBarScrubState(
        next: JellyfinScrubState,
        currentIsPlaying: Boolean,
    ) {
        if (next.isGrabbed && !scrubState.isGrabbed) {
            frozenPlayingState = currentIsPlaying
        } else if (!next.isGrabbed && !isTriggerScrubbing) {
            frozenPlayingState = null
        }
        scrubState = next
    }

    fun startTriggerScrub(
        currentPositionMs: Long,
        currentIsPlaying: Boolean,
    ) {
        if (!isTriggerScrubbing) {
            isTriggerScrubbing = true
            triggerScrubPositionMs = currentPositionMs.coerceAtLeast(0L)
            frozenPlayingState = currentIsPlaying
        }
    }

    fun advanceTriggerScrub(
        durationMs: Long,
        deltaMs: Long,
    ): Long {
        val base = triggerScrubPositionMs ?: 0L
        val target = computeDirectSeekTargetMs(base, durationMs, deltaMs)
        triggerScrubPositionMs = target
        directSeekPillText = formatDirectSeekPillLabel(deltaMs, target)
        directSeekPillToken += 1
        if (hudVisible) hudInteractionToken += 1
        return target
    }

    fun endTriggerScrub(): Long? {
        val finalTarget = triggerScrubPositionMs
        isTriggerScrubbing = false
        triggerScrubPositionMs = null
        if (!scrubState.isGrabbed) frozenPlayingState = null
        return finalTarget
    }

    fun handleBack(
        nowMs: Long,
        onShowExitToast: () -> Unit,
        onExit: () -> Unit,
    ) {
        when {
            scrubState.isGrabbed -> {
                scrubState = cancelScrub(scrubState)
                if (!isTriggerScrubbing) frozenPlayingState = null
                bumpHud()
            }
            showTrackPicker -> {
                showTrackPicker = false
                preferTracksFocusOnWake = true
                hudWakeEpoch += 1
                hudVisible = true
                hudInteractionToken += 1
                backToExitGuard.reset()
            }
            hudVisible -> {
                hudVisible = false
                backToExitGuard.reset()
            }
            backToExitGuard.onBackPressed(nowMs) -> onExit()
            else -> onShowExitToast()
        }
    }

    fun toggleTrackPicker() {
        if (scrubState.isGrabbed) {
            scrubState = cancelScrub(scrubState)
            if (!isTriggerScrubbing) frozenPlayingState = null
        }
        val closing = showTrackPicker
        showTrackPicker = !showTrackPicker
        if (closing) {
            preferTracksFocusOnWake = true
            hudWakeEpoch += 1
            hudVisible = true
            hudInteractionToken += 1
            backToExitGuard.reset()
        } else {
            bumpHud()
        }
    }

    fun showDirectSeekPill(
        positionMs: Long,
        durationMs: Long,
        deltaMs: Long,
    ) {
        val target = computeDirectSeekTargetMs(positionMs, durationMs, deltaMs)
        directSeekPillText = formatDirectSeekPillLabel(deltaMs, target)
        directSeekPillToken += 1
    }

    fun toUiFlags(
        uiState: JellyfinPlayerUiState,
        hasPrevEpisode: Boolean,
        hasNextEpisode: Boolean,
        currentItemId: String?,
        nextEpisode: JellyfinMediaItem?,
    ): PlayerOverlayUiFlags {
        val activeSegment = JellyfinCinemaLogic.findActiveSkippableSegment(mediaSegments, uiState.positionMs)
        val showUpNext =
            JellyfinCinemaLogic.shouldShowUpNext(
                isPlaybackEnded = uiState.isEnded,
                hasNextEpisode = hasNextEpisode,
                positionMs = uiState.positionMs,
                durationMs = uiState.durationMs,
                segments = mediaSegments,
                dismissedItemId = dismissedUpNextItemId,
                currentItemId = currentItemId,
            )
        return PlayerOverlayUiFlags(
            hudVisible = hudVisible,
            showTrackPicker = showTrackPicker,
            hasPrevEpisode = hasPrevEpisode,
            hasNextEpisode = hasNextEpisode,
            hudWakeEpoch = hudWakeEpoch,
            scrubState = scrubState,
            directSeekPillText = directSeekPillText,
            displayIsPlaying = frozenPlayingState ?: uiState.isPlaying,
            displayPositionMs = triggerScrubPositionMs ?: uiState.positionMs,
            preferTracksFocusOnWake = preferTracksFocusOnWake,
            activeSkipSegment = activeSegment,
            upNextEpisode = if (showUpNext) nextEpisode else null,
        )
    }
}

@Composable
private fun JellyfinPlayerInteractiveLayer(
    plan: JellyfinPlaybackPlan,
    item: JellyfinMediaItem?,
    jellyfinViewModel: JellyfinViewModel,
    controller: JellyfinPlayerController?,
    uiState: JellyfinPlayerUiState,
    prevEpisode: JellyfinMediaItem?,
    nextEpisode: JellyfinMediaItem?,
    gamepadActions: SharedFlow<GamepadAction>,
    onLaunchIntent: (Intent) -> Unit,
    onDismiss: () -> Unit,
    triggerResetToken: Int = 0,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val state = remember { PlayerInteractiveState() }
    val rootFocus = remember { FocusRequester() }
    val triggerScrubState = remember { TriggerScrubState() }
    val exitPlayer: () -> Unit = {
        controller?.stopAndRelease()
        onDismiss()
    }
    val switchEpisode: (JellyfinMediaItem?) -> Unit = { target ->
        if (target != null) {
            state.scrubState = JellyfinScrubState()
            state.endTriggerScrub()
            controller?.stopAndRelease()
            jellyfinViewModel.startPlayback(target, startOver = false)
        }
    }
    val onDirectSeek: (Long) -> Unit = { deltaMs ->
        controller?.seekBy(deltaMs)
        state.showDirectSeekPill(uiState.positionMs, uiState.durationMs, deltaMs)
        if (state.hudVisible) state.hudInteractionToken += 1
    }
    val handleBack: () -> Unit = {
        state.handleBack(
            nowMs = SystemClock.elapsedRealtime(),
            onShowExitToast = { Toast.makeText(context, "Press Back again to close", Toast.LENGTH_SHORT).show() },
            onExit = exitPlayer,
        )
    }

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
    val hudCallbacks =
        buildHudCallbacks(controller, plan, item, jellyfinViewModel, prevEpisode, nextEpisode, state::bumpHud, {
            state.showTrackPicker = true
            state.bumpHud()
        }, switchEpisode, onLaunchIntent, exitPlayer)
    val activeItemId = item?.id ?: plan.itemId
    val flags = state.toUiFlags(uiState, prevEpisode != null, nextEpisode != null, activeItemId, nextEpisode)
    val actions =
        buildOverlayActions(state, controller, uiState, flags, activeItemId, nextEpisode, onDirectSeek, handleBack, switchEpisode)
    PlayerOverlayContent(
        controller = controller,
        item = item,
        uiState = uiState,
        flags = flags,
        rootFocus = rootFocus,
        hudCallbacks = hudCallbacks,
        actions = actions,
        activeGestureZone = state.activeGestureZone,
        activeGestureLevel = state.activeGestureLevel,
        onGestureChange = { zone, level ->
            state.activeGestureZone = zone
            state.activeGestureLevel = level
            state.gesturePillToken += 1
        },
        modifier = modifier,
    )
}

@Composable
private fun PlayerMediaSegmentsEffect(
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

private fun buildOverlayActions(
    state: PlayerInteractiveState,
    controller: JellyfinPlayerController?,
    uiState: JellyfinPlayerUiState,
    flags: PlayerOverlayUiFlags,
    activeItemId: String,
    nextEpisode: JellyfinMediaItem?,
    onDirectSeek: (Long) -> Unit,
    handleBack: () -> Unit,
    switchEpisode: (JellyfinMediaItem?) -> Unit,
): PlayerOverlayActions =
    PlayerOverlayActions(
        onScrubStateChange = { state.updateBarScrubState(it, uiState.isPlaying) },
        onDirectSeek = onDirectSeek,
        onTapSurface = state::toggleSurfaceHud,
        onToggleTrackPicker = state::toggleTrackPicker,
        onBack = {
            if (flags.upNextEpisode != null) {
                state.dismissedUpNextItemId = activeItemId
            } else {
                handleBack()
            }
        },
        onShowHud = state::bumpHud,
        onFocusChanged = { state.playerHasFocus = it },
        onSkipSegment = { seg -> controller?.seekTo(seg.endMs) },
        onPlayUpNextNow = { switchEpisode(nextEpisode) },
        onDismissUpNext = { state.dismissedUpNextItemId = activeItemId },
    )

private fun buildHudCallbacks(
    controller: JellyfinPlayerController?,
    plan: JellyfinPlaybackPlan,
    item: JellyfinMediaItem?,
    jellyfinViewModel: JellyfinViewModel,
    prevEpisode: JellyfinMediaItem?,
    nextEpisode: JellyfinMediaItem?,
    onBumpHud: () -> Unit,
    onOpenTrackPicker: () -> Unit,
    onSwitchEpisode: (JellyfinMediaItem?) -> Unit,
    onLaunchIntent: (Intent) -> Unit,
    onExit: () -> Unit,
): JellyfinPlayerHudCallbacks =
    JellyfinPlayerHudCallbacks(
        onTogglePlayPause = {
            controller?.togglePlayPause()
            onBumpHud()
        },
        onSeekBy = { delta ->
            controller?.seekBy(delta)
            onBumpHud()
        },
        onSeekTo = { target ->
            controller?.seekTo(target)
            onBumpHud()
        },
        onStartOver = {
            controller?.startOver()
            onBumpHud()
        },
        onPrevEpisode = { onSwitchEpisode(prevEpisode) },
        onNextEpisode = { onSwitchEpisode(nextEpisode) },
        onCycleSpeed = {
            controller?.cyclePlaybackSpeed()
            onBumpHud()
        },
        onCycleAspectMode = {
            controller?.cycleAspectMode()
            onBumpHud()
        },
        onOpenTrackPicker = onOpenTrackPicker,
        onOpenExternalPlayer = {
            val title = item?.title.orEmpty().ifBlank { "Jellyfin Video" }
            onExit()
            onLaunchIntent(jellyfinViewModel.buildExternalPlayerIntent(plan, title))
        },
        onRetry = {
            controller?.retryCurrentPlan()
            onBumpHud()
        },
        onExit = onExit,
    )

private val SharedPlayerOkHttpClient: OkHttpClient by lazy { OkHttpClient() }

@Composable
private fun rememberJellyfinPlayerController(
    context: Context,
    plan: JellyfinPlaybackPlan,
    jellyfinViewModel: JellyfinViewModel,
    item: JellyfinMediaItem?,
    downloadsViewModel: JellyfinDownloadsViewModel?,
): JellyfinPlayerController? {
    val scope = rememberCoroutineScope()
    val isLocal = JellyfinDownloadsViewModel.isLocalPlaybackPlan(plan)
    var controller by remember(plan.itemId, plan.streamUrl) { mutableStateOf<JellyfinPlayerController?>(null) }
    LaunchedEffect(plan.itemId, plan.streamUrl) {
        val client =
            if (isLocal) {
                SharedPlayerOkHttpClient
            } else {
                withContext(Dispatchers.IO) { jellyfinViewModel.buildPlayerOkHttpClient() } ?: SharedPlayerOkHttpClient
            }
        controller =
            JellyfinPlayerController(
                context = context,
                okHttpClient = client,
                initialPlan = plan,
                scope = scope,
                onReportStart = { p, pos -> if (!isLocal) jellyfinViewModel.reportPlaybackStart(p, pos) },
                onReportProgress = { p, pos, paused ->
                    if (isLocal) {
                        val effectiveDuration =
                            (item?.runtimeMs ?: 0L).takeIf { it > 0L }
                                ?: controller?.uiState?.value?.durationMs
                                ?: 0L
                        downloadsViewModel?.saveLocalResumePosition(
                            itemId = p.itemId,
                            positionMs = pos,
                            durationMs = effectiveDuration,
                            isJellyfinItem = !p.itemId.startsWith("local:"),
                        )
                    } else {
                        jellyfinViewModel.reportPlaybackProgress(p, pos, paused)
                    }
                },
                onReportStopped = { p, pos ->
                    if (isLocal) {
                        val effectiveDuration =
                            (item?.runtimeMs ?: 0L).takeIf { it > 0L }
                                ?: controller?.uiState?.value?.durationMs
                                ?: 0L
                        downloadsViewModel?.saveLocalResumePosition(
                            itemId = p.itemId,
                            positionMs = pos,
                            durationMs = effectiveDuration,
                            isJellyfinItem = !p.itemId.startsWith("local:"),
                        )
                    } else {
                        jellyfinViewModel.reportPlaybackStopped(p, pos)
                    }
                },
            )
    }
    DisposableEffect(controller) {
        val active = controller
        onDispose { active?.stopAndRelease() }
    }
    return controller
}

private data class PlayerOverlayUiFlags(
    val hudVisible: Boolean,
    val showTrackPicker: Boolean,
    val hasPrevEpisode: Boolean,
    val hasNextEpisode: Boolean,
    val hudWakeEpoch: Int = 0,
    val scrubState: JellyfinScrubState = JellyfinScrubState(),
    val directSeekPillText: String? = null,
    val displayIsPlaying: Boolean = false,
    val displayPositionMs: Long = 0L,
    val preferTracksFocusOnWake: Boolean = false,
    val activeSkipSegment: JellyfinMediaSegment? = null,
    val upNextEpisode: JellyfinMediaItem? = null,
)

private data class PlayerOverlayActions(
    val onScrubStateChange: (JellyfinScrubState) -> Unit,
    val onDirectSeek: (Long) -> Unit,
    val onTapSurface: () -> Unit,
    val onToggleTrackPicker: () -> Unit,
    val onBack: () -> Unit,
    val onShowHud: () -> Unit,
    val onFocusChanged: (Boolean) -> Unit,
    val onSkipSegment: (JellyfinMediaSegment) -> Unit = {},
    val onPlayUpNextNow: () -> Unit = {},
    val onDismissUpNext: () -> Unit = {},
)

@Composable
private fun PlayerOverlayContent(
    controller: JellyfinPlayerController?,
    item: JellyfinMediaItem?,
    uiState: JellyfinPlayerUiState,
    flags: PlayerOverlayUiFlags,
    rootFocus: FocusRequester,
    hudCallbacks: JellyfinPlayerHudCallbacks,
    actions: PlayerOverlayActions,
    activeGestureZone: PlayerVerticalSwipeZone? = null,
    activeGestureLevel: Float = 0.5f,
    onGestureChange: (PlayerVerticalSwipeZone, Float) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(Color.Black)
                .onFocusChanged { actions.onFocusChanged(it.hasFocus) }
                .topmostFocusClamp(!flags.showTrackPicker)
                .focusRequester(rootFocus)
                .focusProperties { canFocus = !flags.showTrackPicker }
                .focusable()
                .pointerInput(flags.showTrackPicker) {
                    if (flags.showTrackPicker) return@pointerInput
                    val edgeExclusionPx = PLAYER_EDGE_EXCLUSION_DP.dp.toPx()
                    detectTapGestures(
                        onTap = { actions.onTapSurface() },
                        onDoubleTap = { offset ->
                            when (classifyPlayerDoubleTapZone(offset.x, size.width.toFloat(), edgeExclusionPx)) {
                                PlayerDoubleTapZone.LEFT_SEEK -> actions.onDirectSeek(-PLAYER_DOUBLE_TAP_SEEK_MS)
                                PlayerDoubleTapZone.RIGHT_SEEK -> actions.onDirectSeek(PLAYER_DOUBLE_TAP_SEEK_MS)
                                PlayerDoubleTapZone.CENTER_TOGGLE -> hudCallbacks.onTogglePlayPause()
                                null -> Unit
                            }
                        },
                    )
                }
                .pointerInput(flags.showTrackPicker) {
                    if (flags.showTrackPicker) return@pointerInput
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
                .onPreviewKeyEvent { keyEvent ->
                    handlePlayerKeyEvent(
                        native = keyEvent.nativeKeyEvent,
                        hudVisible = flags.hudVisible,
                        showTrackPicker = flags.showTrackPicker,
                        callbacks = hudCallbacks,
                        onDirectSeek = actions.onDirectSeek,
                        onToggleTrackPicker = actions.onToggleTrackPicker,
                        onBack = actions.onBack,
                        onShowHud = actions.onShowHud,
                    )
                },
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
                view.resizeMode = uiState.aspectMode.resizeMode
            },
            modifier = Modifier.fillMaxSize(),
        )
        AnimatedVisibility(visible = flags.hudVisible && !flags.showTrackPicker, enter = fadeIn(), exit = fadeOut()) {
            JellyfinPlayerHud(
                item = item,
                uiState = uiState,
                hasPrevEpisode = flags.hasPrevEpisode,
                hasNextEpisode = flags.hasNextEpisode,
                callbacks = hudCallbacks,
                scrubState = flags.scrubState,
                onScrubStateChange = actions.onScrubStateChange,
                onBumpHud = actions.onShowHud,
                hudWakeEpoch = flags.hudWakeEpoch,
                displayIsPlaying = flags.displayIsPlaying,
                displayPositionMs = flags.displayPositionMs,
                preferTracksFocusOnWake = flags.preferTracksFocusOnWake,
            )
        }
        AnimatedVisibility(
            visible = !flags.hudVisible && !flags.showTrackPicker && flags.directSeekPillText != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 36.dp),
        ) {
            JellyfinDirectSeekPill(label = flags.directSeekPillText.orEmpty())
        }
        PlayerGestureIndicatorPill(
            zone = activeGestureZone,
            level = activeGestureLevel,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 84.dp),
        )
        PlayerCinemaOverlays(
            flags = flags,
            actions = actions,
            modifier =
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 28.dp, bottom = if (flags.hudVisible) 148.dp else 36.dp),
        )
        if (flags.showTrackPicker) {
            JellyfinTrackPickerModal(
                audioTracks = uiState.audioTracks,
                subtitleTracks = uiState.subtitleTracks,
                subtitlesDisabled = uiState.subtitlesDisabled,
                onSelectAudio = { track -> controller?.selectAudioTrack(track) },
                onSelectSubtitle = { track -> controller?.selectSubtitleTrack(track) },
                onDismiss = actions.onBack,
            )
        }
    }
}

@Composable
private fun PlayerCinemaOverlays(
    flags: PlayerOverlayUiFlags,
    actions: PlayerOverlayActions,
    modifier: Modifier = Modifier,
) {
    val skipSeg = flags.activeSkipSegment
    AnimatedVisibility(
        visible = !flags.showTrackPicker && flags.upNextEpisode == null && skipSeg != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        skipSeg?.let { seg ->
            SkipSegmentPill(segment = seg, onSkip = { actions.onSkipSegment(seg) })
        }
    }
    val upNext = flags.upNextEpisode
    AnimatedVisibility(
        visible = !flags.showTrackPicker && upNext != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        upNext?.let { ep ->
            UpNextOverlayCard(
                nextEpisode = ep,
                onPlayNow = actions.onPlayUpNextNow,
                onCancel = actions.onDismissUpNext,
            )
        }
    }
}

@Composable
private fun PlayerKeepScreenOnEffect(
    context: Context,
    isPlaying: Boolean,
) {
    val window = remember(context) { context.findActivity()?.window }
    DisposableEffect(window, isPlaying) {
        if (isPlaying) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
}

@Composable
private fun PlayerLifecyclePauseEffect(
    lifecycleOwner: LifecycleOwner,
    onPause: () -> Unit,
) {
    DisposableEffect(lifecycleOwner) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP) onPause()
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

@Composable
private fun PlayerHudAutoHideEffect(
    hudVisible: Boolean,
    interactionToken: Int,
    isPlaying: Boolean,
    showTrackPicker: Boolean,
    isScrubbing: Boolean,
    errorMessage: String?,
    onHide: () -> Unit,
) {
    LaunchedEffect(hudVisible, interactionToken, isPlaying, showTrackPicker, isScrubbing, errorMessage) {
        val canHide = hudVisible && isPlaying && !showTrackPicker && !isScrubbing
        if (canHide && errorMessage == null) {
            delay(JellyfinPlayerLogic.HUD_AUTO_HIDE_MS)
            onHide()
        }
    }
}

internal fun shouldAcquirePlayerFocusOnLaunch(
    showTrackPicker: Boolean,
    playerHasFocus: Boolean,
): Boolean = !showTrackPicker && !playerHasFocus

val LocalPlayerKeyFallbackEvents = staticCompositionLocalOf<SharedFlow<Int>?> { null }

internal enum class PlayerFallbackKeyAction {
    WAKE_HUD,
    TOGGLE_PLAY_PAUSE,
}

internal fun resolveMediaPlayerFallbackKeyCode(
    isMediaPlayerOpen: Boolean,
    eventAction: Int,
    repeatCount: Int,
    eventKeyCode: Int,
    decision: KeyDispatchDecision,
): Int? {
    if (!isMediaPlayerOpen || eventAction != KeyEvent.ACTION_DOWN || repeatCount != 0) return null
    val fallbackKeyCode =
        if (decision is KeyDispatchDecision.RemapToDpadCenter) KeyEvent.KEYCODE_DPAD_CENTER else eventKeyCode
    return fallbackKeyCode.takeIf(::isPlayerFallbackKeyCode)
}

internal fun resolveMediaPlayerTrigger(
    isMediaPlayerOpen: Boolean,
    keyCode: Int,
): PlayerTrigger? {
    if (!isMediaPlayerOpen) return null
    return when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_L2 -> PlayerTrigger.L2
        KeyEvent.KEYCODE_BUTTON_R2 -> PlayerTrigger.R2
        else -> null
    }
}

internal fun shouldBumpWakeEpochOnHudFocusPulse(
    hudVisible: Boolean,
    showTrackPicker: Boolean,
    playerHasFocus: Boolean,
): Boolean = hudVisible && !showTrackPicker && !playerHasFocus

internal fun isPlayerFallbackKeyCode(keyCode: Int): Boolean =
    keyCode == KeyEvent.KEYCODE_DPAD_UP ||
        keyCode == KeyEvent.KEYCODE_DPAD_DOWN ||
        keyCode == KeyEvent.KEYCODE_DPAD_LEFT ||
        keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ||
        keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
        keyCode == KeyEvent.KEYCODE_ENTER ||
        keyCode == KeyEvent.KEYCODE_BUTTON_A

internal fun resolvePlayerFallbackKeyAction(
    keyCode: Int,
    showTrackPicker: Boolean,
    playerHasFocus: Boolean,
): PlayerFallbackKeyAction? {
    if (showTrackPicker || playerHasFocus) return null
    return when (keyCode) {
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_BUTTON_A,
        -> PlayerFallbackKeyAction.TOGGLE_PLAY_PAUSE
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
        -> PlayerFallbackKeyAction.WAKE_HUD
        else -> null
    }
}

@Composable
private fun PlayerFocusRecoveryEffect(
    hudVisible: Boolean,
    showTrackPicker: Boolean,
    playerHasFocus: Boolean,
    rootFocus: FocusRequester,
    onWakeHud: () -> Unit,
) {
    val inputModeManager = LocalInputModeManager.current
    val overlayRecoveryEpoch = LocalOverlayFocusRecoveryEpoch.current
    LaunchedEffect(hudVisible, showTrackPicker, playerHasFocus) {
        if (!showTrackPicker && !playerHasFocus) {
            if (!hudVisible) {
                acquireFocusWithRetry(rootFocus, inputModeManager, maxAttempts = PLAYER_FOCUS_RETRY_ATTEMPTS)
            } else {
                delay(PLAYER_INITIAL_HUD_SETTLE_MS)
                if (shouldBumpWakeEpochOnHudFocusPulse(hudVisible, showTrackPicker, playerHasFocus)) {
                    onWakeHud()
                    inputModeManager.requestInputMode(InputMode.Keyboard)
                    acquireFocusWithRetry(rootFocus, inputModeManager, maxAttempts = PLAYER_FOCUS_RETRY_ATTEMPTS)
                }
            }
        }
    }
    LaunchedEffect(overlayRecoveryEpoch) {
        if (
            shouldRecoverOverlayFocus(
                isVisible = true,
                isActiveLayer = !showTrackPicker,
                recoveryEpoch = overlayRecoveryEpoch,
                layerHasFocus = playerHasFocus,
            )
        ) {
            if (hudVisible) {
                onWakeHud()
            } else {
                acquireFocusWithRetry(rootFocus, inputModeManager, maxAttempts = PLAYER_FOCUS_RETRY_ATTEMPTS)
            }
        }
    }
}

private const val PLAYER_INITIAL_HUD_SETTLE_MS = 120L
private const val PLAYER_FOCUS_RETRY_ATTEMPTS = 12

@Composable
private fun PlayerTriggerScrubEffect(
    triggerEvents: SharedFlow<PlayerTriggerEvent>?,
    triggerScrubState: TriggerScrubState,
    showTrackPicker: Boolean,
    resetToken: Int,
    onScrubStart: () -> Unit,
    onScrubTick: (PlayerTrigger) -> Unit,
    onScrubEnd: () -> Unit,
) {
    var activeScrubTrigger by remember { mutableStateOf<PlayerTrigger?>(null) }
    LaunchedEffect(showTrackPicker, resetToken) {
        if (showTrackPicker || resetToken > 0) {
            triggerScrubState.reset()
            activeScrubTrigger = null
        }
    }
    LaunchedEffect(triggerEvents, showTrackPicker) {
        triggerEvents ?: return@LaunchedEffect
        triggerEvents.collect { event ->
            if (showTrackPicker) {
                triggerScrubState.reset()
                activeScrubTrigger = null
            } else {
                activeScrubTrigger = triggerScrubState.onEvent(event)
            }
        }
    }
    LaunchedEffect(activeScrubTrigger, showTrackPicker) {
        val trigger = activeScrubTrigger ?: return@LaunchedEffect
        if (showTrackPicker) return@LaunchedEffect
        onScrubStart()
        var scrubJob: Job? =
            launch {
                while (isActive) {
                    onScrubTick(trigger)
                    delay(TRIGGER_SCRUB_REPEAT_MS)
                }
            }
        try {
            scrubJob?.join()
        } finally {
            scrubJob?.cancel()
            scrubJob = null
            onScrubEnd()
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            triggerScrubState.reset()
            activeScrubTrigger = null
        }
    }
}

@Composable
private fun PlayerFallbackKeyEffect(
    fallbackKeys: SharedFlow<Int>?,
    state: PlayerInteractiveState,
    controller: JellyfinPlayerController?,
    rootFocus: FocusRequester,
) {
    val inputModeManager = LocalInputModeManager.current
    LaunchedEffect(fallbackKeys, state.showTrackPicker, state.playerHasFocus) {
        fallbackKeys ?: return@LaunchedEffect
        fallbackKeys.collect { keyCode ->
            val action =
                resolvePlayerFallbackKeyAction(
                    keyCode = keyCode,
                    showTrackPicker = state.showTrackPicker,
                    playerHasFocus = state.playerHasFocus,
                ) ?: return@collect
            when (action) {
                PlayerFallbackKeyAction.WAKE_HUD -> {
                    state.wakeHudForFocus()
                    inputModeManager.requestInputMode(InputMode.Keyboard)
                    acquireFocusWithRetry(rootFocus, inputModeManager, maxAttempts = PLAYER_FOCUS_RETRY_ATTEMPTS)
                }
                PlayerFallbackKeyAction.TOGGLE_PLAY_PAUSE -> {
                    controller?.togglePlayPause()
                    state.wakeHudForFocus()
                    inputModeManager.requestInputMode(InputMode.Keyboard)
                    acquireFocusWithRetry(rootFocus, inputModeManager, maxAttempts = PLAYER_FOCUS_RETRY_ATTEMPTS)
                }
            }
        }
    }
}

@Composable
private fun PlayerGamepadEffect(
    gamepadActions: SharedFlow<GamepadAction>,
    showTrackPicker: Boolean,
    onBack: () -> Unit,
    onSkipBack: () -> Unit,
    onSkipForward: () -> Unit,
    onToggleTrackPicker: () -> Unit,
) {
    LaunchedEffect(gamepadActions, showTrackPicker, onBack, onSkipBack, onSkipForward, onToggleTrackPicker) {
        gamepadActions.collect { action ->
            when (action) {
                GamepadAction.BACK -> onBack()
                GamepadAction.PREV_TAB -> if (!showTrackPicker) onSkipBack()
                GamepadAction.NEXT_TAB -> if (!showTrackPicker) onSkipForward()
                GamepadAction.FILTER_BAR -> onToggleTrackPicker()
                GamepadAction.GLOBAL_SEARCH -> Unit
                else -> Unit
            }
        }
    }
}

private fun handlePlayerKeyEvent(
    native: KeyEvent,
    hudVisible: Boolean,
    showTrackPicker: Boolean,
    callbacks: JellyfinPlayerHudCallbacks,
    onDirectSeek: (Long) -> Unit,
    onToggleTrackPicker: () -> Unit,
    onBack: () -> Unit,
    onShowHud: () -> Unit,
): Boolean {
    val isDown = native.action == KeyEvent.ACTION_DOWN
    if (!isDown && native.action != KeyEvent.ACTION_UP) return false
    val firstDown = isDown && native.repeatCount == 0
    return when (native.keyCode) {
        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BUTTON_B -> {
            if (firstDown) onBack()
            true
        }
        KeyEvent.KEYCODE_BUTTON_Y -> {
            if (firstDown) onToggleTrackPicker()
            true
        }
        KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1 -> {
            if (firstDown && !showTrackPicker) {
                val delta =
                    if (native.keyCode == KeyEvent.KEYCODE_BUTTON_L1) {
                        JellyfinPlayerLogic.SEEK_BACKWARD_MS
                    } else {
                        JellyfinPlayerLogic.SEEK_FORWARD_MS
                    }
                onDirectSeek(delta)
            }
            !showTrackPicker
        }
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE -> {
            if (firstDown) callbacks.onTogglePlayPause()
            true
        }
        else ->
            handleDirectionalOrConfirmKey(
                keyCode = native.keyCode,
                isDown = isDown,
                repeatCount = native.repeatCount,
                hudVisible = hudVisible,
                showTrackPicker = showTrackPicker,
                callbacks = callbacks,
                onDirectSeek = onDirectSeek,
                onShowHud = onShowHud,
            )
    }
}

private fun handleDirectionalOrConfirmKey(
    keyCode: Int,
    isDown: Boolean,
    repeatCount: Int,
    hudVisible: Boolean,
    showTrackPicker: Boolean,
    callbacks: JellyfinPlayerHudCallbacks,
    onDirectSeek: (Long) -> Unit,
    onShowHud: () -> Unit,
): Boolean {
    if (hudVisible || showTrackPicker) {
        if (isDown && !showTrackPicker) onShowHud()
        return false
    }
    return when (resolveHiddenHudKeyAction(keyCode, isDown, repeatCount)) {
        DirectSeekKeyAction.TOGGLE_PLAY_PAUSE -> {
            callbacks.onTogglePlayPause()
            true
        }
        DirectSeekKeyAction.SEEK_BACK -> {
            onDirectSeek(JellyfinPlayerLogic.SEEK_BACKWARD_MS)
            true
        }
        DirectSeekKeyAction.SEEK_FORWARD -> {
            onDirectSeek(JellyfinPlayerLogic.SEEK_FORWARD_MS)
            true
        }
        DirectSeekKeyAction.SHOW_HUD -> {
            onShowHud()
            true
        }
        DirectSeekKeyAction.PASS_THROUGH -> {
            val isHandledKey = keyCode in HIDDEN_HUD_HANDLED_KEY_CODES
            if (!isHandledKey && isDown) onShowHud()
            isHandledKey
        }
    }
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
