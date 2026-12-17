package dev.odindeck.launcher.core.display

import android.util.Log
import com.topjohnwu.superuser.Shell
import dev.odindeck.launcher.core.storage.RootLibsuAdapter
import dev.odindeck.launcher.core.storage.ShizukuAdapter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val EXTERNAL_GAME_WATCHER_GRACE_MS = 3_000L
internal const val EXTERNAL_GAME_WATCHER_POLL_MS = 350L
internal const val EXTERNAL_GAME_EXIT_MISS_THRESHOLD = 2
private const val EXTERNAL_WINDOW_DUMP_CMD =
    "dumpsys activity activities | grep -E \"mResumedActivity|topResumedActivity|ResumedActivity\""

internal fun isPackageVisibleInWindowDump(
    dumpOutput: String,
    packageName: String,
): Boolean {
    if (dumpOutput.isBlank() || packageName.isBlank()) return true
    return dumpOutput.contains(packageName, ignoreCase = false)
}

internal fun shouldEndExternalGameOnConsecutiveMisses(
    consecutiveMisses: Int,
    threshold: Int = EXTERNAL_GAME_EXIT_MISS_THRESHOLD,
): Boolean = consecutiveMisses >= threshold

internal fun launchExternalGameExitWatcher(
    scope: CoroutineScope,
    sessionBus: CompanionSessionBus,
    expectedPackage: String,
    orchestrator: DisplayOrchestrator,
    onExitDetected: () -> Unit,
): Job =
    scope.launch {
        delay(EXTERNAL_GAME_WATCHER_GRACE_MS)
        val elevatedReady =
            withContext(Dispatchers.IO) {
                orchestrator.rootAdapter.isAvailable() || orchestrator.shizukuAdapter.isAvailable()
            }
        Log.d(TAG_DISPLAY, "exitWatcher start pkg=$expectedPackage elevatedReady=$elevatedReady")
        if (!elevatedReady) return@launch
        var consecutiveMisses = 0
        while (true) {
            val state = sessionBus.state.value
            val activePkg = state.activeEmulatorPackage ?: state.activeExternalAppPackage
            if (!state.isInGameOnExternalDisplay || activePkg != expectedPackage) {
                return@launch
            }
            val dump =
                queryVisibleWindowDump(
                    rootAdapter = orchestrator.rootAdapter,
                    shizukuAdapter = orchestrator.shizukuAdapter,
                )
            consecutiveMisses =
                if (isPackageResumedInActivityDump(dump, expectedPackage)) 0 else consecutiveMisses + 1
            if (shouldEndExternalGameOnConsecutiveMisses(consecutiveMisses)) {
                Log.d(TAG_DISPLAY, "exitWatcher exit detected pkg=$expectedPackage misses=$consecutiveMisses")
                onExitDetected()
                return@launch
            }
            delay(EXTERNAL_GAME_WATCHER_POLL_MS)
        }
    }

internal suspend fun queryVisibleWindowDump(
    rootAdapter: RootLibsuAdapter,
    shizukuAdapter: ShizukuAdapter,
): String =
    withContext(Dispatchers.IO) {
        when {
            rootAdapter.isAvailable() -> {
                val result = Shell.cmd(EXTERNAL_WINDOW_DUMP_CMD).exec()
                if (result.isSuccess) result.out.joinToString("\n") else ""
            }
            shizukuAdapter.isAvailable() -> shizukuAdapter.queryResumedActivities()
            else -> ""
        }
    }

fun DisplayOrchestrator.verifyExternalGameStillActive(onStillActive: () -> Unit) {
    val snapshot = sessionBus.state.value
    val expectedPkg = snapshot.activeEmulatorPackage ?: snapshot.activeExternalAppPackage
    if (!snapshot.isInGameOnExternalDisplay || expectedPkg.isNullOrBlank()) return
    scope.launch {
        val dump =
            queryVisibleWindowDump(
                rootAdapter = rootAdapter,
                shizukuAdapter = shizukuAdapter,
            )
        if (!isPackageResumedInActivityDump(dump, expectedPkg)) {
            endExternalDisplaySession()
        } else {
            onStillActive()
        }
    }
}
