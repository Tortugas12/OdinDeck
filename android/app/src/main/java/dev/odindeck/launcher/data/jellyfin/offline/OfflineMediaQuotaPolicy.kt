@file:Suppress("MatchingDeclarationName")

package dev.odindeck.launcher.data.jellyfin.offline

import dev.odindeck.launcher.data.jellyfin.JellyfinMediaType

data class OfflineMediaStorageGroup(
    val label: String,
    val itemCount: Int,
    val totalBytes: Long,
    val isTvSeries: Boolean,
)

private const val BYTES_PER_GIB = 1024L * 1024L * 1024L

val OFFLINE_STORAGE_CAP_GB_OPTIONS: List<Int> = listOf(0, 10, 25, 50, 100)

fun storageCapGbToBytes(capGb: Int): Long = if (capGb <= 0) 0L else capGb.toLong() * BYTES_PER_GIB

fun computeOfflineStorageBreakdown(downloads: List<JellyfinOfflineDownloadRecord>): List<OfflineMediaStorageGroup> {
    val completed = downloads.filter { it.status == JellyfinOfflineDownloadStatus.COMPLETED }
    if (completed.isEmpty()) return emptyList()
    return completed
        .groupBy { record ->
            val series = record.seriesName?.trim().orEmpty()
            if (series.isNotBlank()) "tv:$series" else "movie:${record.id}"
        }.values
        .map { group ->
            val first = group.first()
            val series = first.seriesName?.trim().orEmpty()
            val isTv = series.isNotBlank() || first.mediaType == JellyfinMediaType.EPISODE.name
            OfflineMediaStorageGroup(
                label = if (series.isNotBlank()) series else first.title,
                itemCount = group.size,
                totalBytes = group.sumOf { recordSizeBytes(it) },
                isTvSeries = isTv,
            )
        }.sortedByDescending { it.totalBytes }
}

fun selectDownloadsToPruneForPolicy(
    downloads: List<JellyfinOfflineDownloadRecord>,
    resumeByItemId: Map<String, JellyfinLocalResumeRecord>,
    storageCapBytes: Long,
    autoDeleteWatchedEpisodes: Boolean,
): List<JellyfinOfflineDownloadRecord> {
    val completed = downloads.filter { it.status == JellyfinOfflineDownloadStatus.COMPLETED }
    if (completed.isEmpty()) return emptyList()

    val pruned = LinkedHashMap<String, JellyfinOfflineDownloadRecord>()
    if (autoDeleteWatchedEpisodes) {
        completed
            .filter { record ->
                val isEpisode =
                    record.mediaType == JellyfinMediaType.EPISODE.name || !record.seriesName.isNullOrBlank()
                val isWatched = resumeByItemId[record.itemId]?.isPlayed == true
                isEpisode && isWatched
            }.forEach { pruned[it.id] = it }
    }

    if (storageCapBytes > 0L) {
        val remaining =
            completed
                .filterNot { it.id in pruned }
                .sortedBy { it.updatedAt }
        var remainingBytes = remaining.sumOf { recordSizeBytes(it) }
        for (candidate in remaining) {
            if (remainingBytes <= storageCapBytes) break
            pruned[candidate.id] = candidate
            remainingBytes = (remainingBytes - recordSizeBytes(candidate)).coerceAtLeast(0L)
        }
    }
    return pruned.values.toList()
}

private fun recordSizeBytes(record: JellyfinOfflineDownloadRecord): Long =
    record.totalBytes.takeIf { it > 0L } ?: record.bytesDownloaded.coerceAtLeast(0L)
