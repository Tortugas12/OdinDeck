package dev.odindeck.launcher.ui.downloads

import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.db.DownloadTaskEntity
import dev.odindeck.launcher.data.download.DownloadProgress
import dev.odindeck.launcher.data.download.DownloadTelemetrySnapshot
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadRecord
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadStatus

enum class DownloadsSubTab(
    val label: String,
    val subtitle: String,
) {
    DEVICE("Device Downloads", "RomM & Jellyfin • Handheld"),
    QBITTORRENT("qBittorrent", "Server Queue • Unraid"),
    TRASH("Trash", "Deleted ROMs • Server"),
}

fun resolveVisibleDownloadsSubTabs(
    isRedumpActive: Boolean,
    isSeerrActive: Boolean = false,
    isRommEnabled: Boolean = true,
    isJellyfinEnabled: Boolean = true,
    canViewTrash: Boolean = false,
): List<DownloadsSubTab> =
    buildList {
        if (isRommEnabled || isJellyfinEnabled) {
            add(DownloadsSubTab.DEVICE)
        }
        if (isRedumpActive || isSeerrActive) {
            add(DownloadsSubTab.QBITTORRENT)
        }
        if (isRedumpActive && canViewTrash) {
            add(DownloadsSubTab.TRASH)
        }
    }

fun sanitizeSelectedDownloadsSubTab(
    selected: DownloadsSubTab,
    visible: List<DownloadsSubTab>,
): DownloadsSubTab = if (selected in visible) selected else visible.firstOrNull() ?: DownloadsSubTab.DEVICE

enum class DeviceDownloadBucket {
    ACTIVE,
    QUEUED,
    PAUSED_OR_FAILED,
    COMPLETED,
}

sealed interface DeviceDownloadItem {
    val key: String
    val title: String
    val bucket: DeviceDownloadBucket
    val createdAt: Long
    val updatedAt: Long

    data class Romm(
        val task: DownloadTaskEntity,
        val progress: DownloadProgress?,
    ) : DeviceDownloadItem {
        override val key: String get() = "romm:${task.taskId}"
        override val title: String get() = task.gameTitle
        override val bucket: DeviceDownloadBucket get() = classifyRommDownloadBucket(task.status)
        override val createdAt: Long get() = task.createdAt
        override val updatedAt: Long get() = task.updatedAt
    }

    data class Jellyfin(
        val record: JellyfinOfflineDownloadRecord,
    ) : DeviceDownloadItem {
        override val key: String get() = "jellyfin:${record.id}"
        override val title: String get() = record.title
        override val bucket: DeviceDownloadBucket get() = classifyJellyfinDownloadBucket(record.status)
        override val createdAt: Long get() = record.createdAt
        override val updatedAt: Long get() = record.updatedAt
    }
}

fun classifyRommDownloadBucket(status: String): DeviceDownloadBucket =
    when (status) {
        DownloadStatus.DOWNLOADING.name -> DeviceDownloadBucket.ACTIVE
        DownloadStatus.QUEUED.name -> DeviceDownloadBucket.QUEUED
        DownloadStatus.PAUSED.name,
        DownloadStatus.FAILED.name,
        -> DeviceDownloadBucket.PAUSED_OR_FAILED
        else -> DeviceDownloadBucket.COMPLETED
    }

fun classifyJellyfinDownloadBucket(status: JellyfinOfflineDownloadStatus): DeviceDownloadBucket =
    when (status) {
        JellyfinOfflineDownloadStatus.DOWNLOADING -> DeviceDownloadBucket.ACTIVE
        JellyfinOfflineDownloadStatus.QUEUED -> DeviceDownloadBucket.QUEUED
        JellyfinOfflineDownloadStatus.PAUSED,
        JellyfinOfflineDownloadStatus.FAILED,
        -> DeviceDownloadBucket.PAUSED_OR_FAILED
        JellyfinOfflineDownloadStatus.COMPLETED,
        JellyfinOfflineDownloadStatus.CANCELLED,
        -> DeviceDownloadBucket.COMPLETED
    }

fun mergeDeviceDownloads(
    rommTasks: List<DownloadTaskEntity>,
    liveProgress: Map<String, DownloadProgress>,
    jellyfinDownloads: List<JellyfinOfflineDownloadRecord>,
): List<DeviceDownloadItem> {
    val rommItems = rommTasks.map { task -> DeviceDownloadItem.Romm(task = task, progress = liveProgress[task.taskId]) }
    val jfItems = jellyfinDownloads.map { record -> DeviceDownloadItem.Jellyfin(record = record) }
    return (rommItems + jfItems).sortedWith(
        compareBy<DeviceDownloadItem> {
            when (it.bucket) {
                DeviceDownloadBucket.ACTIVE -> 0
                DeviceDownloadBucket.COMPLETED -> 2
                else -> 1
            }
        }.thenBy { it.createdAt }
            .thenBy { it.key },
    )
}

fun combineDeviceDownloadTelemetry(
    rommTelemetry: DownloadTelemetrySnapshot,
    jellyfinDownloads: List<JellyfinOfflineDownloadRecord>,
): DownloadTelemetrySnapshot {
    val jfSpeed =
        jellyfinDownloads
            .filter { it.status == JellyfinOfflineDownloadStatus.DOWNLOADING }
            .sumOf { it.speedBytesPerSec.coerceAtLeast(0L) }
    val jfBytes = jellyfinDownloads.sumOf { it.bytesDownloaded.coerceAtLeast(0L) }
    val combinedSpeed = rommTelemetry.currentBytesPerSec + jfSpeed
    return DownloadTelemetrySnapshot(
        currentBytesPerSec = combinedSpeed,
        peakBytesPerSec = maxOf(rommTelemetry.peakBytesPerSec, combinedSpeed),
        sessionDownloadedBytes = rommTelemetry.sessionDownloadedBytes + jfBytes,
        speedHistoryBytesPerSec = rommTelemetry.speedHistoryBytesPerSec,
    )
}

/**
 * When the currently focused download row transitions into [DeviceDownloadBucket.COMPLETED]
 * and sinks to the bottom section, returns the key of the neighbor row that should receive
 * focus so Compose's LazyColumn does not scroll the viewport down to follow the completed row.
 */
fun resolveFocusTransferKeyOnCompletion(
    previousItems: List<DeviceDownloadItem>,
    currentItems: List<DeviceDownloadItem>,
    focusedKey: String?,
): String? {
    val previousIndex = focusedKey?.let { key -> previousItems.indexOfFirst { it.key == key } } ?: -1
    val previousItem = previousItems.getOrNull(previousIndex)
    val currentItem = focusedKey?.let { key -> currentItems.firstOrNull { it.key == key } }
    val justCompleted =
        previousItem != null &&
            currentItem != null &&
            previousItem.bucket != DeviceDownloadBucket.COMPLETED &&
            currentItem.bucket == DeviceDownloadBucket.COMPLETED
    if (!justCompleted) return null
    val unfinished = currentItems.filter { it.bucket != DeviceDownloadBucket.COMPLETED }
    return if (unfinished.isEmpty()) {
        currentItems.firstOrNull()?.key?.takeIf { it != focusedKey }
    } else {
        unfinished[previousIndex.coerceIn(0, unfinished.lastIndex)].key
    }
}
