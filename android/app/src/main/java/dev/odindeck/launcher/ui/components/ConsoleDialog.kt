package dev.odindeck.launcher.ui.components

import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalView
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.KeyDispatchDecision
import dev.odindeck.launcher.ui.input.KeyDispatchHelper
import dev.odindeck.launcher.ui.input.RequestInitialFocus

/**
 * Dialog-window gamepad key handler.
 * Android Dialog windows bypass MainActivity.dispatchKeyEvent, so dialogs attach this modifier
 * to symmetrically remap confirm (`A`/swapped `B`) to DPAD_CENTER and dismiss cleanly on `B`/Escape.
 */
fun Modifier.consoleDialogKeys(
    swapNintendoButtons: Boolean,
    onDismiss: () -> Unit,
): Modifier =
    composed {
        val rootView = LocalView.current.rootView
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
                    if (decision.action == GamepadAction.BACK && decision.shouldEmit) {
                        onDismiss()
                    }
                    true
                }
                is KeyDispatchDecision.PassThrough -> {
                    if (native.keyCode == KeyEvent.KEYCODE_BACK && native.action == KeyEvent.ACTION_DOWN) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                }
            }
        }
    }

@Composable
fun rememberDialogInitialFocusRequester(key: Any? = Unit): FocusRequester {
    val requester = remember { FocusRequester() }
    RequestInitialFocus(focusRequester = requester, key = key, restoreWithStageEpoch = false)
    return requester
}
