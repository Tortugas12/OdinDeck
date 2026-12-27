package dev.odindeck.launcher.ui.input

import android.view.KeyEvent

enum class GamepadAction {
    CONFIRM,
    BACK,
    QUICK_ACTIONS,
    FILTER_BAR,
    PREV_TAB,
    NEXT_TAB,
    PREV_SUB_TAB,
    NEXT_SUB_TAB,
    APP_DRAWER,
    QUICK_MENU,
    MEDIA_OVERLAY,
    SETTINGS_DRAWER,
    GO_HOME,
    RECENTER_XR_ANCHOR,
    GLOBAL_SEARCH,
}

/**
 * Translates Android hardware KeyEvents (AYN Odin 3 Pro / Xbox / Nintendo controller mappings)
 * into semantic [GamepadAction]s with optional Nintendo A/B swap support.
 */
object GamepadKeyMapper {
    private val staticKeyMap: Map<Int, GamepadAction> =
        mapOf(
            KeyEvent.KEYCODE_DPAD_CENTER to GamepadAction.CONFIRM,
            KeyEvent.KEYCODE_ENTER to GamepadAction.CONFIRM,
            KeyEvent.KEYCODE_ESCAPE to GamepadAction.BACK,
            KeyEvent.KEYCODE_BACK to GamepadAction.BACK,
            KeyEvent.KEYCODE_BUTTON_X to GamepadAction.QUICK_ACTIONS,
            KeyEvent.KEYCODE_BUTTON_Y to GamepadAction.FILTER_BAR,
            KeyEvent.KEYCODE_BUTTON_L2 to GamepadAction.PREV_SUB_TAB,
            KeyEvent.KEYCODE_BUTTON_R2 to GamepadAction.NEXT_SUB_TAB,
            KeyEvent.KEYCODE_BUTTON_L1 to GamepadAction.PREV_TAB,
            KeyEvent.KEYCODE_BUTTON_R1 to GamepadAction.NEXT_TAB,
            KeyEvent.KEYCODE_BUTTON_SELECT to GamepadAction.SETTINGS_DRAWER,
            KeyEvent.KEYCODE_BUTTON_START to GamepadAction.QUICK_MENU,
            KeyEvent.KEYCODE_BUTTON_THUMBL to GamepadAction.APP_DRAWER,
            KeyEvent.KEYCODE_BUTTON_THUMBR to GamepadAction.MEDIA_OVERLAY,
            KeyEvent.KEYCODE_BUTTON_MODE to GamepadAction.GO_HOME,
            KeyEvent.KEYCODE_SEARCH to GamepadAction.GLOBAL_SEARCH,
        )

    fun mapKeyDown(
        keyCode: Int,
        swapNintendoButtons: Boolean,
    ): GamepadAction? =
        when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_A ->
                if (swapNintendoButtons) GamepadAction.BACK else GamepadAction.CONFIRM
            KeyEvent.KEYCODE_BUTTON_B ->
                if (swapNintendoButtons) GamepadAction.CONFIRM else GamepadAction.BACK
            else -> staticKeyMap[keyCode]
        }
}
