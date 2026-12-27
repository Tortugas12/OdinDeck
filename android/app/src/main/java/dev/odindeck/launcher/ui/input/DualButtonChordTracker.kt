package dev.odindeck.launcher.ui.input

import android.view.KeyEvent

internal sealed interface ChordKeyOutcome {
    data object NotHandled : ChordKeyOutcome

    data object Consume : ChordKeyOutcome

    data class EmitAndConsume(
        val action: GamepadAction,
    ) : ChordKeyOutcome
}

/**
 * Pure, deterministic state machine for paired gamepad chord buttons (e.g. L1+R1 -> Global Search,
 * L3+R3 -> XR Anchor Recenter).
 *
 * When [chordEnabled] is true:
 * - Pressing both buttons simultaneously immediately emits [chordAction] on the second press
 *   and latches out both release events so neither single action fires.
 * - Pressing and releasing a single button alone emits its single action on ACTION_UP.
 *
 * When [chordEnabled] is false:
 * - Fresh ACTION_DOWN fires the single action immediately with zero release latency.
 */
internal class DualButtonChordTracker(
    private val leftKeyCode: Int,
    private val rightKeyCode: Int,
    private val leftAction: GamepadAction,
    private val rightAction: GamepadAction,
    private val chordAction: GamepadAction,
) {
    private var leftDown: Boolean = false
    private var rightDown: Boolean = false
    private var chordLatched: Boolean = false

    fun onKeyEvent(
        keyCode: Int,
        action: Int,
        repeatCount: Int,
        chordEnabled: Boolean = true,
    ): ChordKeyOutcome {
        if (keyCode != leftKeyCode && keyCode != rightKeyCode) return ChordKeyOutcome.NotHandled
        if (action != KeyEvent.ACTION_DOWN && action != KeyEvent.ACTION_UP) return ChordKeyOutcome.NotHandled
        val isLeft = keyCode == leftKeyCode
        val singleAction = if (isLeft) leftAction else rightAction

        if (!chordEnabled) {
            return handleSingleImmediate(isLeft, action, repeatCount, singleAction)
        }
        return if (action == KeyEvent.ACTION_DOWN) {
            handleChordDown(isLeft, repeatCount)
        } else {
            handleChordUp(isLeft, singleAction)
        }
    }

    private fun handleSingleImmediate(
        isLeft: Boolean,
        action: Int,
        repeatCount: Int,
        singleAction: GamepadAction,
    ): ChordKeyOutcome {
        if (action == KeyEvent.ACTION_DOWN) {
            if (isLeft) leftDown = false else rightDown = false
            chordLatched = false
            return if (repeatCount == 0) {
                ChordKeyOutcome.EmitAndConsume(singleAction)
            } else {
                ChordKeyOutcome.Consume
            }
        }
        if (isLeft) leftDown = false else rightDown = false
        chordLatched = false
        return ChordKeyOutcome.Consume
    }

    private fun handleChordDown(
        isLeft: Boolean,
        repeatCount: Int,
    ): ChordKeyOutcome {
        if (repeatCount > 0) return ChordKeyOutcome.Consume
        if (isLeft) leftDown = true else rightDown = true
        return if (leftDown && rightDown && !chordLatched) {
            chordLatched = true
            ChordKeyOutcome.EmitAndConsume(chordAction)
        } else {
            ChordKeyOutcome.Consume
        }
    }

    private fun handleChordUp(
        isLeft: Boolean,
        singleAction: GamepadAction,
    ): ChordKeyOutcome {
        val wasDown = if (isLeft) leftDown else rightDown
        if (isLeft) leftDown = false else rightDown = false
        val otherDown = if (isLeft) rightDown else leftDown
        val shouldEmitSingle = wasDown && !chordLatched && !otherDown
        if (!leftDown && !rightDown) {
            chordLatched = false
        }
        return if (shouldEmitSingle) {
            ChordKeyOutcome.EmitAndConsume(singleAction)
        } else {
            ChordKeyOutcome.Consume
        }
    }

    fun reset() {
        leftDown = false
        rightDown = false
        chordLatched = false
    }
}
