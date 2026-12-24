package dev.odindeck.launcher.data.download

import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.db.DownloadTaskEntity

internal const val DEFAULT_MAX_CONCURRENT_ROMM_DOWNLOADS = 1
internal const val MIN_MAX_CONCURRENT_ROMM_DOWNLOADS = 1
internal const val MAX_MAX_CONCURRENT_ROMM_DOWNLOADS = 1
internal const val MAX_RETRYABLE_NETWORK_ATTEMPTS = 8
internal const val PREFS_NAME_ROMM_DOWNLOADS = "odindeck_romm_downloads_prefs"
internal const val PREF_KEY_MAX_CONCURRENT_DOWNLOADS = "max_concurrent_romm_downloads"

internal fun clampMaxConcurrentRommDownloads(value: Int): Int =
    value.coerceIn(MIN_MAX_CONCURRENT_ROMM_DOWNLOADS, MAX_MAX_CONCURRENT_ROMM_DOWNLOADS)

internal fun isRommTaskRunnableStatus(status: String?): Boolean =
    status == DownloadStatus.QUEUED.name || status == DownloadStatus.DOWNLOADING.name

/**
 * Decides whether a failed RomM download should remain [DownloadStatus.QUEUED] for automatic
 * JobScheduler retry/resume (e.g., transient Wi-Fi drop during device sleep/Doze) or transition
 * to terminal [DownloadStatus.FAILED].
 */
internal fun resolveRommFailureStatus(
    isRetryable: Boolean,
    consecutiveRetryCount: Int,
    maxRetries: Int = MAX_RETRYABLE_NETWORK_ATTEMPTS,
): DownloadStatus =
    if (isRetryable && consecutiveRetryCount < maxRetries) {
        DownloadStatus.QUEUED
    } else {
        DownloadStatus.FAILED
    }

/**
 * Decides the DB status to persist when a RomM download coroutine is cancelled.
 *
 * - System preemption (`onStopJob` during sleep/Doze): keeps runnable tasks [DownloadStatus.QUEUED]
 *   so JobScheduler resumes them automatically on wake, while preserving user-initiated `PAUSED`
 *   or `CANCELLED` states.
 * - Non-system cancellation (user pause): transitions to [DownloadStatus.PAUSED] unless already
 *   `CANCELLED`.
 * - Returns `null` when the existing DB status should not be overwritten.
 */
internal fun resolveRommCancellationStatus(
    isSystemPreemption: Boolean,
    currentStatus: String?,
): DownloadStatus? =
    if (isSystemPreemption) {
        if (currentStatus == null || isRommTaskRunnableStatus(currentStatus)) {
            DownloadStatus.QUEUED
        } else {
            null
        }
    } else {
        if (currentStatus == DownloadStatus.CANCELLED.name) {
            null
        } else {
            DownloadStatus.PAUSED
        }
    }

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
    prioritizedTaskId: String? = null,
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
        }.sortedWith(
            compareBy<DownloadTaskEntity> { if (it.taskId == prioritizedTaskId) 0 else 1 }
                .thenBy { it.createdAt }
                .thenBy { it.taskId },
        ).take(availableSlots)
        .toList()
}
