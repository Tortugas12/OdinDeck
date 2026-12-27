package dev.odindeck.launcher.data.jellyfin.offline

import dev.odindeck.launcher.data.jellyfin.JellyfinMediaType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class OfflineMediaQuotaPrunerTest {
    private fun sampleDownload(
        id: String,
        itemId: String,
        title: String,
        mediaType: JellyfinMediaType,
        seriesName: String? = null,
        totalBytes: Long,
        updatedAt: Long,
        status: JellyfinOfflineDownloadStatus = JellyfinOfflineDownloadStatus.COMPLETED,
    ): JellyfinOfflineDownloadRecord =
        JellyfinOfflineDownloadRecord(
            id = id,
            itemId = itemId,
            title = title,
            mediaType = mediaType.name,
            seriesName = seriesName,
            format = JellyfinDownloadFormat.ORIGINAL,
            downloadUrl = "http://local/$itemId",
            fileName = "$id.mkv",
            partFilePath = "/tmp/$id.part",
            bytesDownloaded = totalBytes,
            totalBytes = totalBytes,
            status = status,
            createdAt = updatedAt,
            updatedAt = updatedAt,
        )

    @Test
    fun `computeOfflineStorageBreakdown groups episodes by series and sorts largest first`() {
        val downloads =
            listOf(
                sampleDownload("d1", "e1", "Ep 1", JellyfinMediaType.EPISODE, "Severance", 1_000L, 1L),
                sampleDownload("d2", "e2", "Ep 2", JellyfinMediaType.EPISODE, "Severance", 1_500L, 2L),
                sampleDownload("d3", "m1", "Dune", JellyfinMediaType.MOVIE, null, 2_000L, 3L),
                sampleDownload(
                    "d4",
                    "m2",
                    "Queued Movie",
                    JellyfinMediaType.MOVIE,
                    null,
                    5_000L,
                    4L,
                    status = JellyfinOfflineDownloadStatus.QUEUED,
                ),
            )

        val groups = computeOfflineStorageBreakdown(downloads)
        assertEquals(2, groups.size)
        assertEquals("Severance", groups[0].label)
        assertEquals(2, groups[0].itemCount)
        assertEquals(2_500L, groups[0].totalBytes)
        assertTrue(groups[0].isTvSeries)
        assertEquals("Dune", groups[1].label)
        assertEquals(2_000L, groups[1].totalBytes)
    }

    @Test
    fun `selectDownloadsToPruneForPolicy deletes watched episodes first then oldest until under cap`() {
        val epWatched = sampleDownload("d1", "ep1", "Ep 1", JellyfinMediaType.EPISODE, "Show", 1_000L, 100L)
        val movieOld = sampleDownload("d2", "m1", "Old Movie", JellyfinMediaType.MOVIE, null, 2_000L, 200L)
        val movieNew = sampleDownload("d3", "m2", "New Movie", JellyfinMediaType.MOVIE, null, 2_000L, 300L)
        val resume =
            mapOf(
                "ep1" to JellyfinLocalResumeRecord("ep1", positionMs = 950L, durationMs = 1_000L, isPlayed = true),
                "m1" to JellyfinLocalResumeRecord("m1", positionMs = 1_000L, durationMs = 1_000L, isPlayed = true),
            )

        val pruned =
            selectDownloadsToPruneForPolicy(
                downloads = listOf(epWatched, movieOld, movieNew),
                resumeByItemId = resume,
                storageCapBytes = 2_500L,
                autoDeleteWatchedEpisodes = true,
            )

        assertEquals(listOf("d1", "d2"), pruned.map { it.id })
    }
}
