package dev.odindeck.launcher.core.display

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val EXTERNAL_DISCONNECT_UNIVERSAL_GRACE_MS = 3_000L
internal const val EXTERNAL_DISCONNECT_MODE_SWITCH_GRACE_MS = 5_000L

internal fun resolveExternalDisconnectGraceMs(
    isModeSwitchInProgress: Boolean,
    nowMs: Long,
    modeSwitchDeadlineMs: Long,
): Long =
    if (isModeSwitchInProgress && nowMs < modeSwitchDeadlineMs) {
        (modeSwitchDeadlineMs - nowMs).coerceIn(
            EXTERNAL_DISCONNECT_UNIVERSAL_GRACE_MS,
            EXTERNAL_DISCONNECT_MODE_SWITCH_GRACE_MS,
        )
    } else {
        EXTERNAL_DISCONNECT_UNIVERSAL_GRACE_MS
    }

internal fun shouldHoldExternalDisplayDuringDisconnect(
    previousExternalDisplayId: Int?,
    inventoryExternalDisplayId: Int?,
    bypassGrace: Boolean = false,
    isXrSessionActive: Boolean = true,
): Boolean = !bypassGrace && isXrSessionActive && previousExternalDisplayId != null && inventoryExternalDisplayId == null

internal class ExternalDisconnectGraceController(
    private val scope: CoroutineScope,
    private val xrSession: XrSessionController,
) {
    private var graceJob: Job? = null

    fun shouldHoldDisconnect(
        previousExternalDisplayId: Int?,
        inventoryExternalDisplayId: Int?,
        bypassGrace: Boolean,
        isXrSessionActive: Boolean = true,
        onGraceExpired: () -> Unit,
    ): Boolean {
        if (inventoryExternalDisplayId != null) {
            cancel()
            return false
        }
        if (!shouldHoldExternalDisplayDuringDisconnect(previousExternalDisplayId, null, bypassGrace, isXrSessionActive)) {
            cancel()
            return false
        }
        if (graceJob?.isActive != true) {
            val graceMs =
                resolveExternalDisconnectGraceMs(
                    isModeSwitchInProgress = xrSession.isModeSwitchInProgress,
                    nowMs = System.currentTimeMillis(),
                    modeSwitchDeadlineMs = xrSession.modeSwitchGraceUntilMs,
                )
            graceJob =
                scope.launch {
                    delay(graceMs)
                    graceJob = null
                    onGraceExpired()
                }
        }
        return true
    }

    fun cancel() {
        graceJob?.cancel()
        graceJob = null
    }
}
