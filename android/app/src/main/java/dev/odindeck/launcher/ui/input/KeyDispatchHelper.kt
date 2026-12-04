package dev.odindeck.launcher.ui.input

import android.view.KeyEvent

sealed interface KeyDispatchDecision {
    data object RemapToDpadCenter : KeyDispatchDecision

    data class EmitAndConsume(
        val action: GamepadAction,
        val shouldEmit: Boolean,
    ) : KeyDispatchDecision

    data object PassThrough : KeyDispatchDecision
}

/**
 * Pure, symmetric key-event routing policy for Android handheld gamepads (AYN Odin 3 Pro / Xbox / Nintendo).
 * Guarantees paired ACTION_DOWN + ACTION_UP handling so confirm/back keys never leak or double-fire.
 */
object KeyDispatchHelper {
    fun decide(
        keyCode: Int,
        action: Int,
        repeatCount: Int,
        swapNintendoButtons: Boolean,
    ): KeyDispatchDecision {
        val isDownOrUp = action == KeyEvent.ACTION_DOWN || action == KeyEvent.ACTION_UP
        if (!isDownOrUp) return KeyDispatchDecision.PassThrough

        val isFreshDown = action == KeyEvent.ACTION_DOWN && repeatCount == 0
        val confirmKey = if (swapNintendoButtons) KeyEvent.KEYCODE_BUTTON_B else KeyEvent.KEYCODE_BUTTON_A
        val backKey = if (swapNintendoButtons) KeyEvent.KEYCODE_BUTTON_A else KeyEvent.KEYCODE_BUTTON_B

        return when (keyCode) {
            confirmKey -> KeyDispatchDecision.RemapToDpadCenter
            backKey, KeyEvent.KEYCODE_ESCAPE ->
                KeyDispatchDecision.EmitAndConsume(GamepadAction.BACK, shouldEmit = isFreshDown)
            KeyEvent.KEYCODE_BACK ->
                KeyDispatchDecision.EmitAndConsume(GamepadAction.RECENTER_XR_ANCHOR, shouldEmit = isFreshDown)
            KeyEvent.KEYCODE_BUTTON_X ->
                KeyDispatchDecision.EmitAndConsume(GamepadAction.QUICK_ACTIONS, shouldEmit = isFreshDown)
            KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_L2 ->
                KeyDispatchDecision.EmitAndConsume(GamepadAction.FILTER_BAR, shouldEmit = isFreshDown)
            KeyEvent.KEYCODE_BUTTON_L1 ->
                KeyDispatchDecision.EmitAndConsume(GamepadAction.PREV_TAB, shouldEmit = isFreshDown)
            KeyEvent.KEYCODE_BUTTON_R1 ->
                KeyDispatchDecision.EmitAndConsume(GamepadAction.NEXT_TAB, shouldEmit = isFreshDown)
            KeyEvent.KEYCODE_BUTTON_SELECT ->
                KeyDispatchDecision.EmitAndConsume(GamepadAction.APP_DRAWER, shouldEmit = isFreshDown)
            KeyEvent.KEYCODE_BUTTON_START ->
                KeyDispatchDecision.EmitAndConsume(GamepadAction.QUICK_MENU, shouldEmit = isFreshDown)
            KeyEvent.KEYCODE_BUTTON_MODE ->
                KeyDispatchDecision.EmitAndConsume(GamepadAction.GO_HOME, shouldEmit = isFreshDown)
            else -> KeyDispatchDecision.PassThrough
        }
    }

    fun buildRemappedDpadCenterEvent(original: KeyEvent): KeyEvent =
        KeyEvent(
            original.downTime,
            original.eventTime,
            original.action,
            KeyEvent.KEYCODE_DPAD_CENTER,
            original.repeatCount,
            original.metaState,
            original.deviceId,
            original.scanCode,
            original.flags,
            original.source,
        )
}
