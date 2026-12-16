package dev.odindeck.launcher.core.media

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

const val DEFAULT_SKIP_SECONDS: Int = 15

val ALLOWED_SKIP_INTERVALS: List<Int> = listOf(10, 15, 30, 60)

val BUILTIN_SKIP_INTERVALS_BY_PACKAGE: Map<String, Int> =
    mapOf(
        "com.spotify.music" to 30,
        "com.audible.application" to 30,
        "com.overdrive.mobile.android.libby" to 15,
        "au.com.shiftyjelly.pocketcasts" to 15,
        "com.google.android.apps.youtube.music" to 15,
        "org.jellyfin.mobile" to 15,
    )

private val defaultWakeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

fun sanitizeSkipSeconds(seconds: Int): Int = seconds.takeIf { it in ALLOWED_SKIP_INTERVALS } ?: DEFAULT_SKIP_SECONDS

fun resolveSkipSeconds(
    packageName: String?,
    overrides: Map<String, Int> = emptyMap(),
): Int {
    val cleanPkg = packageName?.trim().orEmpty()
    if (cleanPkg.isEmpty()) return DEFAULT_SKIP_SECONDS
    val custom = overrides[cleanPkg]?.takeIf { it in ALLOWED_SKIP_INTERVALS }
    return custom ?: BUILTIN_SKIP_INTERVALS_BY_PACKAGE[cleanPkg] ?: DEFAULT_SKIP_SECONDS
}

private fun isValidSkipPackageKey(pkg: String): Boolean = pkg.isNotEmpty() && '|' !in pkg && '=' !in pkg

fun encodeSkipIntervals(intervals: Map<String, Int>): String =
    intervals.entries
        .mapNotNull { (pkg, seconds) ->
            val cleanPkg = pkg.trim()
            if (isValidSkipPackageKey(cleanPkg) && seconds in ALLOWED_SKIP_INTERVALS) {
                cleanPkg to seconds
            } else {
                null
            }
        }.sortedBy { it.first }
        .joinToString("|") { (pkg, seconds) -> "$pkg=$seconds" }

fun decodeSkipIntervals(raw: String?): Map<String, Int> {
    if (raw.isNullOrBlank()) return emptyMap()
    return buildMap {
        raw.split("|").forEach { entry ->
            val parts = entry.split("=", limit = 2)
            if (parts.size == 2) {
                val pkg = parts[0].trim()
                val seconds = parts[1].trim().toIntOrNull()
                if (pkg.isNotEmpty() && seconds != null && seconds in ALLOWED_SKIP_INTERVALS) {
                    put(pkg, seconds)
                }
            }
        }
    }
}

fun computeSkippedPositionMs(
    currentPositionMs: Long,
    durationMs: Long,
    deltaSeconds: Int,
): Long {
    val clampedDuration = durationMs.coerceAtLeast(0L)
    val targetMs = currentPositionMs.coerceAtLeast(0L) + deltaSeconds * 1_000L
    return targetMs.coerceIn(0L, clampedDuration)
}

fun CompanionMediaController.skipBySeconds(deltaSeconds: Int) {
    val session = state.value.activeSession ?: return
    val livePosMs = resolveLiveMediaPositionMs(session, SystemClock.elapsedRealtime())
    val targetMs = computeSkippedPositionMs(currentPositionMs = livePosMs, durationMs = session.durationMs, deltaSeconds = deltaSeconds)
    seekTo(targetMs)
}

fun CompanionMediaController.switchMediaSource(
    context: Context,
    packageName: String,
    waker: MediaBackgroundWaker = MediaBackgroundWaker(),
    scope: CoroutineScope = defaultWakeScope,
): Job? {
    val cleanPkg = packageName.trim()
    if (cleanPkg.isEmpty()) return null
    val snapshot = state.value
    val active = snapshot.activeSession
    if (active != null && active.isPlaying && active.packageName != cleanPkg) {
        pause()
    }
    selectSession(cleanPkg)
    val hasActiveSession = snapshot.availableSessions.any { it.packageName == cleanPkg }
    if (hasActiveSession) return null
    val appContext = context.applicationContext ?: context
    return scope.launch(Dispatchers.IO) {
        waker.wakeAndPlay(appContext, cleanPkg)
    }
}
