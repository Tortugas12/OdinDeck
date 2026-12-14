package dev.odindeck.launcher.ui.jellyfin

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.ui.PlayerView
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinPlaybackPlan
import dev.odindeck.launcher.ui.input.GamepadAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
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
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val libraryState by jellyfinViewModel.libraryState.collectAsStateWithLifecycle()
    val prevEpisode = remember(item, libraryState.episodes) { JellyfinPlayerLogic.resolveAdjacentEpisode(item, libraryState.episodes, -1) }
    val nextEpisode = remember(item, libraryState.episodes) { JellyfinPlayerLogic.resolveAdjacentEpisode(item, libraryState.episodes, 1) }

    val controller = rememberJellyfinPlayerController(context, plan, jellyfinViewModel)
    var hudVisible by remember { mutableStateOf(true) }
    var hudInteractionToken by remember { mutableIntStateOf(0) }
    var hudWakeEpoch by remember { mutableIntStateOf(0) }
    var showTrackPicker by remember { mutableStateOf(false) }
    val rootFocus = remember { FocusRequester() }

    val bumpHud: () -> Unit = {
        if (!hudVisible) hudWakeEpoch += 1
        hudVisible = true
        hudInteractionToken += 1
    }
    val exitPlayer: () -> Unit = {
        controller?.stopAndRelease()
        onDismiss()
    }
    val switchEpisode: (JellyfinMediaItem?) -> Unit = { target ->
        if (target != null) {
            controller?.stopAndRelease()
            jellyfinViewModel.startPlayback(target, startOver = false)
        }
    }
    val handleBack = {
        if (showTrackPicker) {
            showTrackPicker = false
            bumpHud()
        } else {
            exitPlayer()
        }
    }

    val uiState by (controller?.uiState?.collectAsState() ?: remember { mutableStateOf(JellyfinPlayerUiState()) })
    PlayerKeepScreenOnEffect(context = context, isPlaying = uiState.isPlaying)
    PlayerLifecyclePauseEffect(lifecycleOwner = lifecycleOwner, onPause = { controller?.pause() })
    PlayerHudAutoHideEffect(hudVisible, hudInteractionToken, uiState.isPlaying, showTrackPicker, uiState.errorMessage) {
        hudVisible = false
    }
    LaunchedEffect(hudVisible, showTrackPicker) {
        if (!hudVisible && !showTrackPicker) runCatching { rootFocus.requestFocus() }
    }
    BackHandler(enabled = true, onBack = handleBack)
    val toggleTrackPicker = {
        showTrackPicker = !showTrackPicker
        bumpHud()
    }
    PlayerGamepadEffect(gamepadActions, handleBack, { switchEpisode(prevEpisode) }, { switchEpisode(nextEpisode) }, toggleTrackPicker)
    val hudCallbacks =
        buildHudCallbacks(
            controller,
            plan,
            item,
            jellyfinViewModel,
            prevEpisode,
            nextEpisode,
            bumpHud,
            {
                showTrackPicker = true
                bumpHud()
            },
            switchEpisode,
            onLaunchIntent,
            exitPlayer,
        )
    PlayerOverlayContent(
        controller = controller,
        item = item,
        uiState = uiState,
        flags = PlayerOverlayUiFlags(hudVisible, showTrackPicker, prevEpisode != null, nextEpisode != null, hudWakeEpoch),
        rootFocus = rootFocus,
        hudCallbacks = hudCallbacks,
        onTapSurface = {
            if (!showTrackPicker) {
                if (!hudVisible) hudWakeEpoch += 1
                hudVisible = !hudVisible
                if (hudVisible) hudInteractionToken += 1
            }
        },
        onToggleTrackPicker = toggleTrackPicker,
        onBack = handleBack,
        onShowHud = bumpHud,
        modifier = modifier,
    )
}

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
        onPrevEpisode = { onSwitchEpisode(prevEpisode) },
        onNextEpisode = { onSwitchEpisode(nextEpisode) },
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

@Composable
private fun rememberJellyfinPlayerController(
    context: Context,
    plan: JellyfinPlaybackPlan,
    jellyfinViewModel: JellyfinViewModel,
): JellyfinPlayerController? {
    val scope = rememberCoroutineScope()
    var controller by remember(plan.itemId, plan.streamUrl) { mutableStateOf<JellyfinPlayerController?>(null) }
    LaunchedEffect(plan.itemId, plan.streamUrl) {
        val client = withContext(Dispatchers.IO) { jellyfinViewModel.buildPlayerOkHttpClient() } ?: OkHttpClient()
        controller =
            JellyfinPlayerController(
                context = context,
                okHttpClient = client,
                initialPlan = plan,
                scope = scope,
                onReportStart = jellyfinViewModel::reportPlaybackStart,
                onReportProgress = jellyfinViewModel::reportPlaybackProgress,
                onReportStopped = jellyfinViewModel::reportPlaybackStopped,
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
)

@Composable
private fun PlayerOverlayContent(
    controller: JellyfinPlayerController?,
    item: JellyfinMediaItem?,
    uiState: JellyfinPlayerUiState,
    flags: PlayerOverlayUiFlags,
    rootFocus: FocusRequester,
    hudCallbacks: JellyfinPlayerHudCallbacks,
    onTapSurface: () -> Unit,
    onToggleTrackPicker: () -> Unit,
    onBack: () -> Unit,
    onShowHud: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(Color.Black)
                .focusRequester(rootFocus)
                .focusable()
                .pointerInput(Unit) { detectTapGestures { onTapSurface() } }
                .onPreviewKeyEvent { keyEvent ->
                    handlePlayerKeyEvent(
                        native = keyEvent.nativeKeyEvent,
                        hudVisible = flags.hudVisible,
                        showTrackPicker = flags.showTrackPicker,
                        callbacks = hudCallbacks,
                        onToggleTrackPicker = onToggleTrackPicker,
                        onBack = onBack,
                        onShowHud = onShowHud,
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
                }
            },
            update = { view -> view.player = controller?.exoPlayer },
            modifier = Modifier.fillMaxSize(),
        )
        AnimatedVisibility(visible = flags.hudVisible && !flags.showTrackPicker, enter = fadeIn(), exit = fadeOut()) {
            JellyfinPlayerHud(
                item = item,
                uiState = uiState,
                hasPrevEpisode = flags.hasPrevEpisode,
                hasNextEpisode = flags.hasNextEpisode,
                callbacks = hudCallbacks,
                hudWakeEpoch = flags.hudWakeEpoch,
            )
        }
        if (flags.showTrackPicker) {
            JellyfinTrackPickerModal(
                audioTracks = uiState.audioTracks,
                subtitleTracks = uiState.subtitleTracks,
                subtitlesDisabled = uiState.subtitlesDisabled,
                onSelectAudio = { track -> controller?.selectAudioTrack(track) },
                onSelectSubtitle = { track -> controller?.selectSubtitleTrack(track) },
                onDismiss = onBack,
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
    errorMessage: String?,
    onHide: () -> Unit,
) {
    LaunchedEffect(hudVisible, interactionToken, isPlaying, showTrackPicker, errorMessage) {
        val canHide = hudVisible && isPlaying && !showTrackPicker
        if (canHide && errorMessage == null) {
            delay(JellyfinPlayerLogic.HUD_AUTO_HIDE_MS)
            onHide()
        }
    }
}

@Composable
private fun PlayerGamepadEffect(
    gamepadActions: SharedFlow<GamepadAction>,
    onBack: () -> Unit,
    onPrevEpisode: () -> Unit,
    onNextEpisode: () -> Unit,
    onToggleTrackPicker: () -> Unit,
) {
    LaunchedEffect(gamepadActions, onBack, onPrevEpisode, onNextEpisode, onToggleTrackPicker) {
        gamepadActions.collect { action ->
            when (action) {
                GamepadAction.BACK -> onBack()
                GamepadAction.PREV_TAB -> onPrevEpisode()
                GamepadAction.NEXT_TAB -> onNextEpisode()
                GamepadAction.FILTER_BAR -> onToggleTrackPicker()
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
                if (native.keyCode == KeyEvent.KEYCODE_BUTTON_L1) callbacks.onPrevEpisode() else callbacks.onNextEpisode()
            }
            !showTrackPicker
        }
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE -> {
            if (firstDown) callbacks.onTogglePlayPause()
            true
        }
        else -> handleDirectionalOrConfirmKey(native.keyCode, isDown, firstDown, hudVisible, showTrackPicker, callbacks, onShowHud)
    }
}

private fun handleDirectionalOrConfirmKey(
    keyCode: Int,
    isDown: Boolean,
    firstDown: Boolean,
    hudVisible: Boolean,
    showTrackPicker: Boolean,
    callbacks: JellyfinPlayerHudCallbacks,
    onShowHud: () -> Unit,
): Boolean {
    if (hudVisible || showTrackPicker) {
        if (isDown && !showTrackPicker) onShowHud()
        return false
    }
    return when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
            if (firstDown) callbacks.onTogglePlayPause()
            true
        }
        KeyEvent.KEYCODE_DPAD_LEFT -> {
            if (isDown) callbacks.onSeekBy(JellyfinPlayerLogic.SEEK_BACKWARD_MS)
            true
        }
        KeyEvent.KEYCODE_DPAD_RIGHT -> {
            if (isDown) callbacks.onSeekBy(JellyfinPlayerLogic.SEEK_FORWARD_MS)
            true
        }
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
            if (firstDown) onShowHud()
            true
        }
        else -> {
            if (isDown) onShowHud()
            false
        }
    }
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
