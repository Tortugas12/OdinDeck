package dev.odindeck.launcher.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalView
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.KeyDispatchDecision
import dev.odindeck.launcher.ui.input.KeyDispatchHelper
import dev.odindeck.launcher.ui.input.RequestInitialFocus

val LocalXrAnchorRecenter = staticCompositionLocalOf<() -> Unit> { {} }

/**
 * Dialog-window gamepad key handler.
 * Android Dialog windows bypass MainActivity.dispatchKeyEvent, so dialogs attach this modifier
 * to symmetrically remap confirm (`A`/swapped `B`) to DPAD_CENTER, dismiss cleanly on `B`/Escape,
 * and route the dedicated bottom-right button exclusively to XR Anchor recenter.
 */
fun Modifier.consoleDialogKeys(
    swapNintendoButtons: Boolean,
    onDismiss: () -> Unit,
): Modifier =
    composed {
        val rootView = LocalView.current.rootView
        val onRecenterXrAnchor = LocalXrAnchorRecenter.current
        this.onPreviewKeyEvent { keyEvent ->
            val native = keyEvent.nativeKeyEvent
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
                            GamepadAction.RECENTER_XR_ANCHOR -> onRecenterXrAnchor()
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
    RequestInitialFocus(focusRequester = requester, key = key, restoreWithStageEpoch = false)
    return requester
}
