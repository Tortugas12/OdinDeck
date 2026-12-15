package dev.odindeck.launcher.core.display

import android.content.Intent
import android.util.Log
import android.view.Display

internal const val EXTERNAL_MAIN_ATTACH_TIMEOUT_MS = 700L
internal const val EXTERNAL_MAIN_MAX_ATTACH_RETRIES = 1
internal const val EXTERNAL_HOME_PRESS_DEDUPE_MS = 120L
internal const val EXTERNAL_HOME_DOUBLE_PRESS_WINDOW_MS = 1_500L

internal class ExternalHomeDoublePressTracker {
    private var lastPressMs: Long = 0L

    fun onHomePress(nowMs: Long): Boolean {
        if (lastPressMs > 0L) {
            val elapsed = nowMs - lastPressMs
            if (elapsed in 0L until EXTERNAL_HOME_PRESS_DEDUPE_MS) {
                return false
            }
            if (elapsed in EXTERNAL_HOME_PRESS_DEDUPE_MS..EXTERNAL_HOME_DOUBLE_PRESS_WINDOW_MS) {
                lastPressMs = 0L
                return true
            }
        }
        lastPressMs = nowMs
        return false
    }

    fun reset() {
        lastPressMs = 0L
    }
}

internal const val EXTERNAL_MAIN_LAUNCH_FLAGS: Int =
    Intent.FLAG_ACTIVITY_NEW_TASK or
        Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
        Intent.FLAG_ACTIVITY_NO_ANIMATION

internal fun isValidExternalHostedDisplayId(
    hostedDisplayId: Int,
    expectedExternalDisplayId: Int?,
): Boolean =
    hostedDisplayId != Display.DEFAULT_DISPLAY &&
        expectedExternalDisplayId != null &&
        hostedDisplayId == expectedExternalDisplayId

internal fun shouldEvictStaleExternalActivity(
    trackedDisplayId: Int?,
    currentExternalDisplayId: Int?,
    availableDisplayIds: Set<Int>,
): Boolean =
    trackedDisplayId != null &&
        (
            trackedDisplayId !in availableDisplayIds ||
                (currentExternalDisplayId != null && trackedDisplayId != currentExternalDisplayId)
        )

internal fun isExternalMainActivityHealthyOnDisplay(
    trackedDisplayId: Int?,
    targetDisplayId: Int,
    isActivityAlive: Boolean,
): Boolean = trackedDisplayId == targetDisplayId && isActivityAlive

internal fun isSbsDisplayReadyForLaunch(
    activeDisplayId: Int?,
    preSwitchDisplayId: Int?,
    isExternalDisplaySbsWide: Boolean,
    target3dSbs: Boolean,
    switchedMode: Boolean,
): Boolean {
    if (activeDisplayId == null) return false
    if (isExternalDisplaySbsWide != target3dSbs) return false
    if (switchedMode && preSwitchDisplayId != null && activeDisplayId == preSwitchDisplayId) return false
    return true
}

internal fun logExternalDisplayChangeIfNeeded(
    tag: String,
    prevId: Int?,
    extDesc: DisplayDescriptor?,
) {
    val extId = extDesc?.displayId
    if (extId == prevId) return
    val isSbsWide = extDesc?.let { isDoubleWideSbsDisplay(it.widthPx, it.heightPx) } == true
    val dims = extDesc?.let { "${it.widthPx}x${it.heightPx}" } ?: "none"
    Log.d(
        tag,
        "external display changed prevDisplayId=$prevId nextDisplayId=$extId size=$dims isSbsWide=$isSbsWide",
    )
}
