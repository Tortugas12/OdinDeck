package dev.odindeck.launcher.data.download

import android.app.ActivityManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

private const val FIRST_CHECK_MS = 30_000L
private const val LONGEST_WAIT_MS = 5 * 60_000L
private const val MAX_DOUBLINGS = 4

/**
 * Starts downloads again that Android was asked to run but has not.
 *
 * Android decides when a download that lost its connection may retry, and can take many minutes even while
 * someone is looking at the queue. So while OdinDeck is on screen, it asks again after 30 seconds, then 60, and so on.
 * Off screen, Android does not let an app start such a download, and its own retry stays in charge.
 */
internal class WaitingDownloadWatch(
    private val scope: CoroutineScope,
    private val isOnScreen: () -> Boolean = ::isAppOnScreen,
    private val isWaiting: suspend (id: String) -> Boolean,
    private val startAgain: suspend (id: String) -> Unit,
) {
    private val checks = ConcurrentHashMap<String, Job>()
    private val timesAsked = ConcurrentHashMap<String, Int>()

    /** Begins to look after a download, unless that is already happening. */
    fun watch(id: String) {
        val check =
            scope.launch(start = CoroutineStart.LAZY) {
                do {
                    val doublings = (timesAsked[id] ?: 0).coerceAtMost(MAX_DOUBLINGS)
                    delay((FIRST_CHECK_MS shl doublings).coerceAtMost(LONGEST_WAIT_MS))
                    val waits = isWaiting(id)
                    if (waits && isOnScreen()) {
                        timesAsked.merge(id, 1, Int::plus)
                        startAgain(id)
                    }
                } while (waits)
                checks.remove(id)
            }
        if (checks.putIfAbsent(id, check) == null) check.start() else check.cancel()
    }

    /** For a download that has ended or that the user stopped. */
    fun forget(id: String) {
        checks.remove(id)?.cancel()
        timesAsked.remove(id)
    }
}

private fun isAppOnScreen(): Boolean {
    val state = ActivityManager.RunningAppProcessInfo()
    ActivityManager.getMyMemoryState(state)
    return state.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND ||
        state.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
}
