package dev.odindeck.launcher.ui.input

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class InputModality {
    TOUCH,
    GAMEPAD,
}

/**
 * Tracks the most recent user input modality (touch vs physical gamepad) so interactive
 * hit targets automatically expand to 48dp+ for touch and stay crisp/compact for gamepad focus.
 */
object InputModalityTracker {
    private val modalityFlow = MutableStateFlow(InputModality.GAMEPAD)
    val lastModality: StateFlow<InputModality> = modalityFlow.asStateFlow()

    fun onTouchInput() {
        if (modalityFlow.value != InputModality.TOUCH) {
            modalityFlow.value = InputModality.TOUCH
        }
    }

    fun onGamepadInput() {
        if (modalityFlow.value != InputModality.GAMEPAD) {
            modalityFlow.value = InputModality.GAMEPAD
        }
    }

    internal fun resetForTest(initial: InputModality = InputModality.GAMEPAD) {
        modalityFlow.value = initial
    }
}

val LocalInputModality = staticCompositionLocalOf { InputModality.GAMEPAD }

internal const val TOUCH_MIN_HIT_TARGET_DP = 48
internal const val GAMEPAD_MIN_HIT_TARGET_DP = 40

internal fun resolveMinInteractiveTargetDp(modality: InputModality): Int =
    when (modality) {
        InputModality.TOUCH -> TOUCH_MIN_HIT_TARGET_DP
        InputModality.GAMEPAD -> GAMEPAD_MIN_HIT_TARGET_DP
    }
