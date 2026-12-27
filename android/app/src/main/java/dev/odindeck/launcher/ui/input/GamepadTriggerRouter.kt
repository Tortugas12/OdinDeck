package dev.odindeck.launcher.ui.input

import android.view.KeyEvent
import dev.odindeck.launcher.ui.jellyfin.AnalogTriggerHysteresis

/**
 * Unifies digital L2/R2 KeyEvents and analog AXIS_LTRIGGER/AXIS_BRAKE + AXIS_RTRIGGER/AXIS_GAS
 * MotionEvents with hysteresis and cross-source deduplication so each trigger pull emits
 * exactly one [GamepadAction.PREV_SUB_TAB] or [GamepadAction.NEXT_SUB_TAB] action.
 */
internal class GamepadTriggerRouter(
    pressThreshold: Float = 0.6f,
    releaseThreshold: Float = 0.35f,
) {
    private val leftState = TriggerSideState(pressThreshold, releaseThreshold)
    private val rightState = TriggerSideState(pressThreshold, releaseThreshold)

    fun onDigitalKey(
        keyCode: Int,
        action: Int,
        repeatCount: Int,
    ): ChordKeyOutcome {
        val (side, emittedAction) =
            when (keyCode) {
                KeyEvent.KEYCODE_BUTTON_L2 -> leftState to GamepadAction.PREV_SUB_TAB
                KeyEvent.KEYCODE_BUTTON_R2 -> rightState to GamepadAction.NEXT_SUB_TAB
                else -> return ChordKeyOutcome.NotHandled
            }
        if (action != KeyEvent.ACTION_DOWN && action != KeyEvent.ACTION_UP) {
            return ChordKeyOutcome.NotHandled
        }
        return if (side.onDigital(action == KeyEvent.ACTION_DOWN, repeatCount)) {
            ChordKeyOutcome.EmitAndConsume(emittedAction)
        } else {
            ChordKeyOutcome.Consume
        }
    }

    fun onAnalogTriggers(
        leftValue: Float,
        rightValue: Float,
    ): List<GamepadAction> {
        val leftEmit = leftState.onAnalog(leftValue)
        val rightEmit = rightState.onAnalog(rightValue)
        if (!leftEmit && !rightEmit) return emptyList()
        return buildList(capacity = 2) {
            if (leftEmit) add(GamepadAction.PREV_SUB_TAB)
            if (rightEmit) add(GamepadAction.NEXT_SUB_TAB)
        }
    }

    fun reset() {
        leftState.reset()
        rightState.reset()
    }

    private class TriggerSideState(
        pressThreshold: Float,
        releaseThreshold: Float,
    ) {
        private val hysteresis = AnalogTriggerHysteresis(pressThreshold, releaseThreshold)
        private var digitalDown: Boolean = false
        private var analogDown: Boolean = false
        private var emittedForCurrentPull: Boolean = false

        fun onDigital(
            isDown: Boolean,
            repeatCount: Int,
        ): Boolean {
            if (isDown) {
                if (repeatCount > 0) return false
                digitalDown = true
                if (!emittedForCurrentPull) {
                    emittedForCurrentPull = true
                    return true
                }
                return false
            }
            digitalDown = false
            if (!analogDown) {
                emittedForCurrentPull = false
            }
            return false
        }

        fun onAnalog(rawValue: Float): Boolean {
            val edge = hysteresis.update(rawValue) ?: return false
            if (edge) {
                analogDown = true
                if (!emittedForCurrentPull) {
                    emittedForCurrentPull = true
                    return true
                }
                return false
            }
            analogDown = false
            if (!digitalDown) {
                emittedForCurrentPull = false
            }
            return false
        }

        fun reset() {
            hysteresis.reset()
            digitalDown = false
            analogDown = false
            emittedForCurrentPull = false
        }
    }
}

internal fun routeChordOrShellTriggerKey(
    keyCode: Int,
    action: Int,
    repeatCount: Int,
    thumbstickChordTracker: DualButtonChordTracker,
    bumperChordTracker: DualButtonChordTracker,
    shellTriggerRouter: GamepadTriggerRouter,
    isXrAnchorActive: Boolean,
    isMediaPlayerOpen: Boolean,
    emitAction: (GamepadAction) -> Unit,
): Boolean {
    val thumb = thumbstickChordTracker.onKeyEvent(keyCode, action, repeatCount, chordEnabled = isXrAnchorActive)
    if (thumb !is ChordKeyOutcome.NotHandled) {
        if (thumb is ChordKeyOutcome.EmitAndConsume) emitAction(thumb.action)
        return true
    }
    if (isMediaPlayerOpen) return false
    val bumper = bumperChordTracker.onKeyEvent(keyCode, action, repeatCount, chordEnabled = true)
    val outcome =
        if (bumper !is ChordKeyOutcome.NotHandled) {
            bumper
        } else {
            shellTriggerRouter.onDigitalKey(keyCode, action, repeatCount)
        }
    if (outcome is ChordKeyOutcome.EmitAndConsume) emitAction(outcome.action)
    return outcome !is ChordKeyOutcome.NotHandled
}
