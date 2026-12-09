package dev.odindeck.launcher.ui.input

import android.view.KeyEvent

enum class GamepadAction {
    CONFIRM,
    BACK,
    QUICK_ACTIONS,
    FILTER_BAR,
    PREV_TAB,
    NEXT_TAB,
    APP_DRAWER,
    QUICK_MENU,
    GO_HOME,
    RECENTER_XR_ANCHOR,
    GLOBAL_SEARCH,
}

/**
 * Translates Android hardware KeyEvents (AYN Odin 3 Pro / Xbox / Nintendo controller mappings)
 * into semantic [GamepadAction]s with optional Nintendo A/B swap support.
 */
object GamepadKeyMapper {
    fun mapKeyDown(
        keyCode: Int,
        swapNintendoButtons: Boolean,
    ): GamepadAction? =
        when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_A ->
                if (swapNintendoButtons) GamepadAction.BACK else GamepadAction.CONFIRM
            KeyEvent.KEYCODE_BUTTON_B ->
                if (swapNintendoButtons) GamepadAction.CONFIRM else GamepadAction.BACK
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> GamepadAction.CONFIRM
            KeyEvent.KEYCODE_ESCAPE -> GamepadAction.BACK
            KeyEvent.KEYCODE_BACK -> GamepadAction.RECENTER_XR_ANCHOR
            KeyEvent.KEYCODE_BUTTON_X -> GamepadAction.QUICK_ACTIONS
            KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_L2 -> GamepadAction.FILTER_BAR
            KeyEvent.KEYCODE_BUTTON_L1 -> GamepadAction.PREV_TAB
            KeyEvent.KEYCODE_BUTTON_R1 -> GamepadAction.NEXT_TAB
            KeyEvent.KEYCODE_BUTTON_SELECT -> GamepadAction.APP_DRAWER
            KeyEvent.KEYCODE_BUTTON_START -> GamepadAction.QUICK_MENU
            KeyEvent.KEYCODE_BUTTON_MODE -> GamepadAction.GO_HOME
            KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_SEARCH -> GamepadAction.GLOBAL_SEARCH
            else -> null
        }
}
