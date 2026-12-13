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
    private val staticActionMap: Map<Int, GamepadAction> =
        mapOf(
            KeyEvent.KEYCODE_BACK to GamepadAction.RECENTER_XR_ANCHOR,
            KeyEvent.KEYCODE_BUTTON_X to GamepadAction.QUICK_ACTIONS,
            KeyEvent.KEYCODE_BUTTON_Y to GamepadAction.FILTER_BAR,
            KeyEvent.KEYCODE_BUTTON_L2 to GamepadAction.FILTER_BAR,
            KeyEvent.KEYCODE_BUTTON_L1 to GamepadAction.PREV_TAB,
            KeyEvent.KEYCODE_BUTTON_R1 to GamepadAction.NEXT_TAB,
            KeyEvent.KEYCODE_BUTTON_R2 to GamepadAction.GLOBAL_SEARCH,
            KeyEvent.KEYCODE_SEARCH to GamepadAction.GLOBAL_SEARCH,
            KeyEvent.KEYCODE_BUTTON_SELECT to GamepadAction.SETTINGS_DRAWER,
            KeyEvent.KEYCODE_BUTTON_START to GamepadAction.QUICK_MENU,
            KeyEvent.KEYCODE_BUTTON_THUMBL to GamepadAction.APP_DRAWER,
            KeyEvent.KEYCODE_BUTTON_THUMBR to GamepadAction.MEDIA_OVERLAY,
            KeyEvent.KEYCODE_BUTTON_MODE to GamepadAction.GO_HOME,
        )

    fun decide(
        keyCode: Int,
        action: Int,
        repeatCount: Int,
        swapNintendoButtons: Boolean,
        isCtrlPressed: Boolean = false,
    ): KeyDispatchDecision {
        val isDownOrUp = action == KeyEvent.ACTION_DOWN || action == KeyEvent.ACTION_UP
        if (!isDownOrUp) return KeyDispatchDecision.PassThrough

        val isFreshDown = action == KeyEvent.ACTION_DOWN && repeatCount == 0
        if (isCtrlPressed && keyCode == KeyEvent.KEYCODE_K) {
            return KeyDispatchDecision.EmitAndConsume(GamepadAction.GLOBAL_SEARCH, shouldEmit = isFreshDown)
        }
        val confirmKey = if (swapNintendoButtons) KeyEvent.KEYCODE_BUTTON_B else KeyEvent.KEYCODE_BUTTON_A
        val backKey = if (swapNintendoButtons) KeyEvent.KEYCODE_BUTTON_A else KeyEvent.KEYCODE_BUTTON_B

        return when (keyCode) {
            confirmKey -> KeyDispatchDecision.RemapToDpadCenter
            backKey, KeyEvent.KEYCODE_ESCAPE ->
                KeyDispatchDecision.EmitAndConsume(GamepadAction.BACK, shouldEmit = isFreshDown)
            else ->
                staticActionMap[keyCode]?.let { mapped ->
                    KeyDispatchDecision.EmitAndConsume(mapped, shouldEmit = isFreshDown)
                } ?: KeyDispatchDecision.PassThrough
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
