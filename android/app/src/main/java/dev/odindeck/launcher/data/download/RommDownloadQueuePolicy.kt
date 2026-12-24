package dev.odindeck.launcher.data.download

import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.db.DownloadTaskEntity

internal const val DEFAULT_MAX_CONCURRENT_ROMM_DOWNLOADS = 2
internal const val MIN_MAX_CONCURRENT_ROMM_DOWNLOADS = 1
internal const val MAX_MAX_CONCURRENT_ROMM_DOWNLOADS = 5
internal const val PREFS_NAME_ROMM_DOWNLOADS = "odindeck_romm_downloads_prefs"
internal const val PREF_KEY_MAX_CONCURRENT_DOWNLOADS = "max_concurrent_romm_downloads"

internal fun clampMaxConcurrentRommDownloads(value: Int): Int =
    value.coerceIn(MIN_MAX_CONCURRENT_ROMM_DOWNLOADS, MAX_MAX_CONCURRENT_ROMM_DOWNLOADS)

internal fun isRommTaskRunnableStatus(status: String?): Boolean =
    status == DownloadStatus.QUEUED.name || status == DownloadStatus.DOWNLOADING.name

/**
 * Selects queued RomM download tasks to start without exceeding [maxConcurrent].
 * Counts both DB-marked `DOWNLOADING` tasks and in-flight/scheduled [activeTaskIds]
 * that are still active/queued (never counting paused, failed, cancelled, or completed tasks).
 */
internal fun selectRommTasksToStart(
    tasks: List<DownloadTaskEntity>,
    maxConcurrent: Int,
    activeTaskIds: Set<String> = emptySet(),
    backoffTaskIds: Set<String> = emptySet(),
): List<DownloadTaskEntity> {
    val cap = clampMaxConcurrentRommDownloads(maxConcurrent)
    val activeCount =
        tasks.count { task ->
            task.status == DownloadStatus.DOWNLOADING.name ||
                (task.taskId in activeTaskIds && isRommTaskRunnableStatus(task.status))
        }
    val availableSlots = (cap - activeCount).coerceAtLeast(0)
    if (availableSlots == 0) return emptyList()
    return tasks
        .asSequence()
        .filter {
            it.status == DownloadStatus.QUEUED.name &&
                it.taskId !in activeTaskIds &&
                it.taskId !in backoffTaskIds
        }.sortedWith(compareBy<DownloadTaskEntity> { it.createdAt }.thenBy { it.taskId })
        .take(availableSlots)
        .toList()
}
