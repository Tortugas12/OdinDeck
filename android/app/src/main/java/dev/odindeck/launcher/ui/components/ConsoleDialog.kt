package dev.odindeck.launcher.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import dev.odindeck.launcher.ui.companion.LocalSbsStereoActive
import dev.odindeck.launcher.ui.companion.SbsDepthPlane
import dev.odindeck.launcher.ui.companion.sbsDepthPlane
import dev.odindeck.launcher.ui.input.ChordKeyOutcome
import dev.odindeck.launcher.ui.input.DualButtonChordTracker
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.KeyDispatchDecision
import dev.odindeck.launcher.ui.input.KeyDispatchHelper
import dev.odindeck.launcher.ui.input.LocalOverlayFocusRecoveryEpoch
import dev.odindeck.launcher.ui.input.OpeningDialogGate
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.shouldRecoverOverlayFocus

val LocalXrAnchorRecenter = staticCompositionLocalOf<(() -> Unit)?> { null }
val LocalIsXrAnchorActive = staticCompositionLocalOf { false }

/**
 * Dialog-window gamepad key handler.
 * Android Dialog windows bypass MainActivity.dispatchKeyEvent, so dialogs attach this modifier
 * to symmetrically remap confirm (`A`/swapped `B`) to DPAD_CENTER, route `L3+R3` to XR Anchor
 * recenter without dismissing, and dismiss cleanly on `B`/Escape/`KEYCODE_BACK`.
 */
fun Modifier.consoleDialogKeys(
    swapNintendoButtons: Boolean,
    onDismiss: () -> Unit,
): Modifier =
    composed {
        val rootView = LocalView.current.rootView
        val recenterXr = LocalXrAnchorRecenter.current ?: {}
        val isXrAnchorActive = LocalIsXrAnchorActive.current
        val thumbstickChord =
            remember {
                DualButtonChordTracker(
                    leftKeyCode = android.view.KeyEvent.KEYCODE_BUTTON_THUMBL,
                    rightKeyCode = android.view.KeyEvent.KEYCODE_BUTTON_THUMBR,
                    leftAction = GamepadAction.APP_DRAWER,
                    rightAction = GamepadAction.MEDIA_OVERLAY,
                    chordAction = GamepadAction.RECENTER_XR_ANCHOR,
                )
            }
        this.onPreviewKeyEvent { keyEvent ->
            val native = keyEvent.nativeKeyEvent
            if (isXrAnchorActive) {
                when (thumbstickChord.onKeyEvent(native.keyCode, native.action, native.repeatCount, chordEnabled = true)) {
                    is ChordKeyOutcome.EmitAndConsume -> {
                        if (native.action == android.view.KeyEvent.ACTION_DOWN) recenterXr()
                        return@onPreviewKeyEvent true
                    }
                    ChordKeyOutcome.Consume -> return@onPreviewKeyEvent true
                    ChordKeyOutcome.NotHandled -> Unit
                }
            }
            when (
                val decision =
                    KeyDispatchHelper.decide(
                        keyCode = native.keyCode,
                        action = native.action,
                        repeatCount = native.repeatCount,
                        swapNintendoButtons = swapNintendoButtons,
                    )
            ) {
                is KeyDispatchDecision.RemapToDpadCenter -> {
                    val remapped = KeyDispatchHelper.buildRemappedDpadCenterEvent(native)
                    rootView.dispatchKeyEvent(remapped)
                    true
                }
                is KeyDispatchDecision.EmitAndConsume -> {
                    if (decision.shouldEmit) {
                        when (decision.action) {
                            GamepadAction.BACK -> onDismiss()
                            else -> Unit
                        }
                    }
                    true
                }
                is KeyDispatchDecision.PassThrough -> false
            }
        }
    }

@Composable
fun rememberDialogInitialFocusRequester(key: Any? = Unit): FocusRequester {
    val requester = remember { FocusRequester() }
    val overlayRecoveryEpoch = LocalOverlayFocusRecoveryEpoch.current
    RequestInitialFocus(
        focusRequester = requester,
        key = key,
        restoreWithStageEpoch = false,
        extraRestoreEpoch = overlayRecoveryEpoch,
    )
    return requester
}

/**
 * Stereo-safe drop-in replacement for Material 3 `AlertDialog`.
 * Delegates to `AlertDialog` in 2D mode and renders an in-tree focus-trapped overlay
 * when `LocalSbsStereoActive.current` is true so `SbsStereoViewport` mirrors it to both eyes.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun ConsoleAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    containerColor: Color = AlertDialogDefaults.containerColor,
    titleContentColor: Color = AlertDialogDefaults.titleContentColor,
    textContentColor: Color = AlertDialogDefaults.textContentColor,
    properties: DialogProperties = DialogProperties(),
    stackButtons: Boolean = false,
) {
    if (!LocalSbsStereoActive.current) {
        Frosted2dAlertDialog(
            onDismissRequest = onDismissRequest,
            confirmButton = confirmButton,
            modifier = modifier,
            dismissButton = dismissButton,
            title = title,
            text = text,
            titleContentColor = titleContentColor,
            textContentColor = textContentColor,
            properties = properties,
            stackButtons = stackButtons,
        )
        return
    }
    InTreeSbsAlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier,
        dismissButton = dismissButton,
        title = title,
        text = text,
        containerColor = containerColor,
        titleContentColor = titleContentColor,
        textContentColor = textContentColor,
        dismissOnClickOutside = properties.dismissOnClickOutside,
        stackButtons = stackButtons,
    )
}

class InTreeDialogBackStack {
    private val entries = androidx.compose.runtime.mutableStateListOf<Pair<Any, () -> Unit>>()

    val hasOpenDialog: Boolean get() = entries.isNotEmpty()

    fun register(onDismiss: () -> Unit): Any {
        val token = Any()
        entries.add(token to onDismiss)
        return token
    }

    fun unregister(token: Any) {
        entries.removeAll { it.first === token }
    }

    fun dismissTop(): Boolean {
        val top = entries.lastOrNull() ?: return false
        top.second()
        return true
    }
}

val LocalInTreeDialogController = staticCompositionLocalOf<InTreeDialogBackStack?> { null }
val LocalInsideDialogWindow = staticCompositionLocalOf { false }

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Frosted2dAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier,
    dismissButton: (@Composable () -> Unit)?,
    title: (@Composable () -> Unit)?,
    text: (@Composable () -> Unit)?,
    titleContentColor: Color,
    textContentColor: Color,
    properties: DialogProperties,
    stackButtons: Boolean,
) {
    val swapNintendo = dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons.current
    val opening = remember { Any() }
    DisposableEffect(opening) {
        OpeningDialogGate.shared.onOpening(opening)
        onDispose { OpeningDialogGate.shared.onReady(opening) }
    }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismissRequest,
        properties = properties,
    ) {
        PrepareListItemsWhole()
        val hasFocus = LocalWindowInfo.current.isWindowFocused
        LaunchedEffect(hasFocus) {
            if (hasFocus) OpeningDialogGate.shared.onReady(opening)
        }
        ConsoleGlassOverlayCard(
            elevated = true,
            shape = RoundedCornerShape(24.dp),
            contentPadding = PaddingValues(24.dp),
            modifier =
                Modifier
                    .displayCutoutPadding()
                    .imePadding()
                    .padding(horizontal = 16.dp, vertical = 16.dp)
                    .widthIn(min = 280.dp, max = 560.dp)
                    .consoleDialogKeys(swapNintendo, onDismissRequest)
                    .then(modifier)
                    .focusProperties {
                        canFocus = false
                        onExit = { cancelFocusChange() }
                    }.focusGroup(),
        ) {
            CompositionLocalProvider(LocalInsideDialogWindow provides true) {
                ConsoleDialogContent(
                    title = title,
                    text = text,
                    confirmButton = confirmButton,
                    dismissButton = dismissButton,
                    titleContentColor = titleContentColor,
                    textContentColor = textContentColor,
                    stackButtons = stackButtons,
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun InTreeSbsAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier,
    dismissButton: (@Composable () -> Unit)?,
    title: (@Composable () -> Unit)?,
    text: (@Composable () -> Unit)?,
    containerColor: Color,
    titleContentColor: Color,
    textContentColor: Color,
    dismissOnClickOutside: Boolean,
    stackButtons: Boolean,
) {
    val inTreeController = LocalInTreeDialogController.current
    val latestOnDismiss by androidx.compose.runtime.rememberUpdatedState(onDismissRequest)
    DisposableEffect(inTreeController) {
        val token = inTreeController?.register { latestOnDismiss() }
        onDispose {
            if (token != null) inTreeController.unregister(token)
        }
    }
    val overlayRecoveryEpoch = LocalOverlayFocusRecoveryEpoch.current
    val inputModeManager = LocalInputModeManager.current
    val focusManager = LocalFocusManager.current
    var dialogHasFocus by remember { mutableStateOf(false) }
    LaunchedEffect(overlayRecoveryEpoch) {
        if (shouldRecoverOverlayFocus(isVisible = true, isActiveLayer = true, overlayRecoveryEpoch, dialogHasFocus)) {
            inputModeManager.requestInputMode(InputMode.Keyboard)
            focusManager.moveFocus(FocusDirection.Next)
        }
    }
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .zIndex(100f),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .sbsDepthPlane(SbsDepthPlane.OVERLAY_SCRIM)
                    .background(Color.Black.copy(alpha = 0.68f))
                    .pointerInput(dismissOnClickOutside) {
                        detectTapGestures {
                            if (dismissOnClickOutside) onDismissRequest()
                        }
                    }.focusProperties { canFocus = false },
        )
        Surface(
            modifier =
                Modifier
                    .displayCutoutPadding()
                    .imePadding()
                    .padding(horizontal = 24.dp, vertical = 20.dp)
                    .sbsDepthPlane(SbsDepthPlane.OVERLAY)
                    .widthIn(min = 280.dp, max = 560.dp)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .then(modifier)
                    .onFocusChanged { dialogHasFocus = it.hasFocus }
                    .focusProperties {
                        canFocus = false
                        onExit = { cancelFocusChange() }
                    }.focusGroup(),
            shape = RoundedCornerShape(24.dp),
            color = containerColor,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                ConsoleDialogContent(
                    title = title,
                    text = text,
                    confirmButton = confirmButton,
                    dismissButton = dismissButton,
                    titleContentColor = titleContentColor,
                    textContentColor = textContentColor,
                    stackButtons = stackButtons,
                )
            }
        }
    }
}

@Composable
private fun ConsoleDialogContent(
    title: (@Composable () -> Unit)?,
    text: (@Composable () -> Unit)?,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)?,
    titleContentColor: Color,
    textContentColor: Color,
    stackButtons: Boolean = false,
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (title != null) {
            CompositionLocalProvider(LocalContentColor provides titleContentColor) {
                ProvideTextStyle(MaterialTheme.typography.headlineSmall) {
                    title()
                }
            }
        }
        if (text != null) {
            Box(modifier = Modifier.weight(1f, fill = false)) {
                CompositionLocalProvider(LocalContentColor provides textContentColor) {
                    ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
                        text()
                    }
                }
            }
        }
        if (stackButtons) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                confirmButton()
                if (dismissButton != null) {
                    dismissButton()
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (dismissButton != null) {
                    dismissButton()
                }
                confirmButton()
            }
        }
    }
}
