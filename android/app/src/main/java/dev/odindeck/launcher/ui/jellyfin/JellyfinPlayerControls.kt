package dev.odindeck.launcher.ui.jellyfin

import androidx.compose.runtime.compositionLocalOf
import kotlinx.coroutines.flow.SharedFlow

enum class PlayerTrigger {
    L2,
    R2,
}

data class PlayerTriggerEvent(
    val trigger: PlayerTrigger,
    val isPressed: Boolean,
    val isAnalog: Boolean,
)

/**
 * Provides analog trigger events (AXIS_LTRIGGER / AXIS_RTRIGGER) from MainActivity to the
 * active [JellyfinPlayerOverlay] without altering shared shell signatures.
 */
val LocalPlayerTriggerEvents = compositionLocalOf<SharedFlow<PlayerTriggerEvent>?> { null }

/**
 * Notifies MainActivity when the full-screen media player opens or closes so L2/R2 digital keys
 * and analog triggers can be routed to player scrubbing instead of global Filter/Search actions.
 */
val LocalSetMediaPlayerActive = compositionLocalOf<((Boolean) -> Unit)?> { null }

/**
 * Hysteresis filter for analog handheld triggers (AXIS_LTRIGGER / AXIS_RTRIGGER).
 * Press fires above [pressThreshold] (0.5f); release fires below [releaseThreshold] (0.25f).
 * Values inside the dead zone retain the previous state.
 */
class AnalogTriggerHysteresis(
    private val pressThreshold: Float = DEFAULT_PRESS_THRESHOLD,
    private val releaseThreshold: Float = DEFAULT_RELEASE_THRESHOLD,
) {
    var isPressed: Boolean = false
        private set

    /**
     * Updates state from a raw axis sample in `[0f, 1f]`.
     * Returns the new state if an edge transition occurred, or `null` if unchanged.
     */
    fun update(axisValue: Float): Boolean? {
        val next =
            when {
                !isPressed && axisValue > pressThreshold -> true
                isPressed && axisValue < releaseThreshold -> false
                else -> isPressed
            }
        if (next == isPressed) return null
        isPressed = next
        return next
    }

    fun reset() {
        isPressed = false
    }

    companion object {
        const val DEFAULT_PRESS_THRESHOLD = 0.5f
        const val DEFAULT_RELEASE_THRESHOLD = 0.25f
    }
}

/**
 * Deduplicates simultaneous digital (KEYCODE_BUTTON_L2/R2) and analog (AXIS_LTRIGGER/RTRIGGER)
 * events per trigger side so a single physical pull starts scrubbing once and stops only once
 * both inputs have released.
 */
class TriggerScrubState {
    private var l2DigitalHeld: Boolean = false
    private var l2AnalogHeld: Boolean = false
    private var r2DigitalHeld: Boolean = false
    private var r2AnalogHeld: Boolean = false

    val isL2Held: Boolean
        get() = l2DigitalHeld || l2AnalogHeld

    val isR2Held: Boolean
        get() = r2DigitalHeld || r2AnalogHeld

    /**
     * Applies a digital or analog event and returns the resulting active scrub direction:
     * `PlayerTrigger.L2` / `PlayerTrigger.R2` if a scrub should run, or `null` if both are released.
     */
    fun onEvent(event: PlayerTriggerEvent): PlayerTrigger? {
        when (event.trigger) {
            PlayerTrigger.L2 ->
                if (event.isAnalog) l2AnalogHeld = event.isPressed else l2DigitalHeld = event.isPressed
            PlayerTrigger.R2 ->
                if (event.isAnalog) r2AnalogHeld = event.isPressed else r2DigitalHeld = event.isPressed
        }
        return when {
            event.isPressed && event.trigger == PlayerTrigger.L2 -> PlayerTrigger.L2
            event.isPressed && event.trigger == PlayerTrigger.R2 -> PlayerTrigger.R2
            isR2Held -> PlayerTrigger.R2
            isL2Held -> PlayerTrigger.L2
            else -> null
        }
    }

    fun reset() {
        l2DigitalHeld = false
        l2AnalogHeld = false
        r2DigitalHeld = false
        r2AnalogHeld = false
    }
}

const val TRIGGER_SCRUB_STEP_MS = 10_000L
const val TRIGGER_SCRUB_REPEAT_MS = 250L

/**
 * Tracks double-Back confirmation when the player HUD overlay is hidden.
 * First press arms the window and returns false (caller shows a toast);
 * a second press within [confirmWindowMs] returns true and resets.
 */
class BackToExitGuard(
    private val confirmWindowMs: Long = DEFAULT_CONFIRM_WINDOW_MS,
) {
    private var lastBackPressMs: Long? = null

    fun onBackPressed(nowMs: Long): Boolean {
        val prev = lastBackPressMs
        if (prev != null && nowMs - prev in 0L..confirmWindowMs) {
            lastBackPressMs = null
            return true
        }
        lastBackPressMs = nowMs
        return false
    }

    fun reset() {
        lastBackPressMs = null
    }

    companion object {
        const val DEFAULT_CONFIRM_WINDOW_MS = 2_800L
    }
}
