package dev.odindeck.launcher.core.display

import android.content.Intent
import android.view.Display

internal const val EXTERNAL_MAIN_ATTACH_TIMEOUT_MS = 700L
internal const val EXTERNAL_MAIN_MAX_ATTACH_RETRIES = 1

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

internal fun isLauncherResumedWithoutExternalApp(
    dumpOutput: String,
    launcherPackage: String,
    expectedPackage: String,
): Boolean {
    if (dumpOutput.isBlank() || launcherPackage.isBlank() || expectedPackage.isBlank()) return false
    val resumedLines =
        dumpOutput
            .lineSequence()
            .filter { line ->
                line.contains("ResumedActivity", ignoreCase = false) ||
                    line.contains("topResumedActivity", ignoreCase = false)
            }.toList()
    if (resumedLines.isEmpty()) return false
    val launcherToken = "$launcherPackage/"
    val launcherResumed = resumedLines.any { it.contains(launcherToken, ignoreCase = false) }
    return launcherResumed && !isPackageResumedInActivityDump(dumpOutput, expectedPackage)
}
