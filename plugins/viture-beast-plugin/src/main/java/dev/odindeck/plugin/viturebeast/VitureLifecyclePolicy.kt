package dev.odindeck.plugin.viturebeast

import dev.odindeck.plugin.PluginLifecycleEventDto
import dev.odindeck.plugin.XrDisplayAspectMode

internal data class GameLaunchLifecycleResult(
    val sbsStateBeforeGame: Boolean,
    val revertAspectOnExit: Boolean,
)

/**
 * Pure lifecycle handler for plugin GAME_LAUNCHED events.
 * Captures pre-game SBS state and applies requested aspect mode without asynchronously mutating
 * 3D SBS mode (XrSessionController.prepareSbsBeforeLaunch is the sole authoritative pre-launch switcher).
 */
internal object VitureLifecyclePolicy {
    const val USB_PERMISSION_ATTACH_DEBOUNCE_MS = 2_500L

    fun shouldDeferUsbPermissionRequest(
        nowElapsedMs: Long,
        firstSeenWithoutPermissionElapsedMs: Long,
        debounceMs: Long = USB_PERMISSION_ATTACH_DEBOUNCE_MS,
    ): Boolean {
        if (firstSeenWithoutPermissionElapsedMs <= 0L) return true
        return (nowElapsedMs - firstSeenWithoutPermissionElapsedMs) in 0L until debounceMs
    }

    fun onGameLaunched(
        hardware: VitureHardwareAdapter,
        event: PluginLifecycleEventDto,
        existingSbsStateBeforeGame: Boolean?,
    ): GameLaunchLifecycleResult {
        val current = hardware.currentState()
        val capturedSbs = existingSbsStateBeforeGame ?: current.is3dSbsActive
        var revertAspect = false
        if (event.ultraWideRequested) {
            revertAspect = current.aspectMode != XrDisplayAspectMode.ULTRAWIDE_32_9
            hardware.setAspectMode(XrDisplayAspectMode.ULTRAWIDE_32_9)
        }
        return GameLaunchLifecycleResult(
            sbsStateBeforeGame = capturedSbs,
            revertAspectOnExit = revertAspect,
        )
    }
}
