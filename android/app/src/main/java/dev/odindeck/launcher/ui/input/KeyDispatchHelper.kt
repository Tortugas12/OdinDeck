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

internal const val HELD_DPAD_REPEAT_INTERVAL_MS = 90L

/**
 * Paces held directional repeat events so Compose LazyColumn/LazyVerticalGrid focus transitions
 * have time to compose, measure, and bring the next row/card into view without stalling.
 * Fresh presses (repeatCount == 0), ACTION_UP, and non-directional keys pass immediately.
 */
internal class DirectionalRepeatGate(
    private val minRepeatIntervalMs: Long = HELD_DPAD_REPEAT_INTERVAL_MS,
) {
    private var lastAcceptedRepeatKey: Int = KeyEvent.KEYCODE_UNKNOWN
    private var lastAcceptedRepeatMs: Long = 0L

    fun shouldPass(
        keyCode: Int,
        action: Int,
        repeatCount: Int,
        eventTimeMs: Long,
    ): Boolean {
        if (!isDirectionalNavigationKey(keyCode)) return true
        if (action == KeyEvent.ACTION_UP) {
            if (keyCode == lastAcceptedRepeatKey) {
                reset()
            }
            return true
        }
        if (action != KeyEvent.ACTION_DOWN) return true
        if (repeatCount == 0) {
            lastAcceptedRepeatKey = keyCode
            lastAcceptedRepeatMs = eventTimeMs
            return true
        }
        val elapsed = eventTimeMs - lastAcceptedRepeatMs
        return if (keyCode != lastAcceptedRepeatKey || elapsed < 0L || elapsed >= minRepeatIntervalMs) {
            lastAcceptedRepeatKey = keyCode
            lastAcceptedRepeatMs = eventTimeMs
            true
        } else {
            false
        }
    }

    fun reset() {
        lastAcceptedRepeatKey = KeyEvent.KEYCODE_UNKNOWN
        lastAcceptedRepeatMs = 0L
    }
}

/**
 * Rising-edge detector for analog stick deflection so continuous motion events while holding
 * the stick do not spam focusRecoveryEvents every frame and yank focus back to the top item.
 */
internal class AnalogDeflectionEdgeTracker {
    private var wasDeflected: Boolean = false

    fun onDeflectionSample(isDeflected: Boolean): Boolean {
        val emit = isDeflected && !wasDeflected
        wasDeflected = isDeflected
        return emit
    }

    fun reset() {
        wasDeflected = false
    }
}
