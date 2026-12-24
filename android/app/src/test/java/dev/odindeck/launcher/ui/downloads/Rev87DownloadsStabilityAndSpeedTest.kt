package dev.odindeck.launcher.ui.downloads

import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.db.DownloadTaskEntity
import dev.odindeck.launcher.data.download.DownloadTelemetryTracker
import dev.odindeck.launcher.data.download.PerItemSpeedTracker
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinDownloadFormat
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadRecord
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinOfflineDownloadStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class Rev87DownloadsStabilityAndSpeedTest {
    @Test
    fun `active download pins to top while queued and paused stay in FIFO order and completed sinks to bottom`() {
        val taskA = task("a", "Game A", DownloadStatus.DOWNLOADING, createdAt = 100L)
        val taskB = task("b", "Game B", DownloadStatus.QUEUED, createdAt = 200L)
        val jfC = jf("c", "Movie C", JellyfinOfflineDownloadStatus.QUEUED, createdAt = 300L)

        val initial = mergeDeviceDownloads(listOf(taskB, taskA), emptyMap(), listOf(jfC))
        assertEquals(listOf("romm:a", "romm:b", "jellyfin:c"), initial.map { it.key })

        // Prioritize / start Game B while pausing Game A -> active Game B pins to top!
        val afterToggle =
            mergeDeviceDownloads(
                listOf(taskB.copy(status = DownloadStatus.DOWNLOADING.name), taskA.copy(status = DownloadStatus.PAUSED.name)),
                emptyMap(),
                listOf(jfC.copy(status = JellyfinOfflineDownloadStatus.PAUSED)),
            )
        assertEquals(listOf("romm:b", "romm:a", "jellyfin:c"), afterToggle.map { it.key })

        // Complete Game A -> active Game B stays at top, completed Game A sinks to bottom
        val afterComplete =
            mergeDeviceDownloads(
                listOf(taskB.copy(status = DownloadStatus.DOWNLOADING.name), taskA.copy(status = DownloadStatus.COMPLETED.name)),
                emptyMap(),
                listOf(jfC.copy(status = JellyfinOfflineDownloadStatus.PAUSED)),
            )
        assertEquals(listOf("romm:b", "jellyfin:c", "romm:a"), afterComplete.map { it.key })
    }

    @Test
    fun `PerItemSpeedTracker reports independent smoothed speed for each concurrent download`() {
        val slow = PerItemSpeedTracker(sampleWindowMs = 1_000L)
        val fast = PerItemSpeedTracker(sampleWindowMs = 1_000L)

        assertEquals(0L, slow.onBytesTransferred(deltaBytes = 500L, nowMs = 1_000L))
        assertEquals(0L, fast.onBytesTransferred(deltaBytes = 5_000L, nowMs = 1_000L))

        // Mid-window samples stay at previous smoothed value
        assertEquals(0L, slow.onBytesTransferred(deltaBytes = 500L, nowMs = 1_500L))
        assertEquals(0L, fast.onBytesTransferred(deltaBytes = 5_000L, nowMs = 1_500L))

        // After 1000ms window, each item reflects its own bytes/sec independently
        assertEquals(1_500L, slow.onBytesTransferred(deltaBytes = 500L, nowMs = 2_000L))
        assertEquals(12_000L, fast.onBytesTransferred(deltaBytes = 2_000L, nowMs = 2_000L))
    }

    @Test
    fun `DownloadTelemetryTracker updates currentBytesPerSec only on full 1s sample window`() {
        val tracker = DownloadTelemetryTracker()

        tracker.onBytesTransferred(deltaBytes = 1_000L, nowMs = 1_000L)
        assertEquals(0L, tracker.snapshot.value.currentBytesPerSec)

        // Rapid ticks at 250ms, 500ms, 750ms must NOT churn the displayed banner speed
        tracker.onBytesTransferred(deltaBytes = 2_000L, nowMs = 1_250L)
        assertEquals(0L, tracker.snapshot.value.currentBytesPerSec)
        tracker.onBytesTransferred(deltaBytes = 3_000L, nowMs = 1_500L)
        assertEquals(0L, tracker.snapshot.value.currentBytesPerSec)
        tracker.onBytesTransferred(deltaBytes = 4_000L, nowMs = 1_750L)
        assertEquals(0L, tracker.snapshot.value.currentBytesPerSec)

        // Full 1000ms elapsed -> commits smoothed aggregate speed once
        tracker.onBytesTransferred(deltaBytes = 0L, nowMs = 2_000L)
        // deltaBytes == 0 returns current without advancing; send 1 byte to close the window
        tracker.onBytesTransferred(deltaBytes = 1_000L, nowMs = 2_000L)
        assertEquals(11_000L, tracker.snapshot.value.currentBytesPerSec)
        assertEquals(11_000L, tracker.snapshot.value.peakBytesPerSec)
    }

    @Test
    fun `formatEtaSeconds formats seconds, minutes, hours, caps over 99h, and returns null when invalid`() {
        assertNull(formatEtaSeconds(remainingBytes = 0L, bytesPerSec = 1_000L))
        assertNull(formatEtaSeconds(remainingBytes = -10L, bytesPerSec = 1_000L))
        assertNull(formatEtaSeconds(remainingBytes = 1_000L, bytesPerSec = 0L))
        assertNull(formatEtaSeconds(remainingBytes = 1_000L, bytesPerSec = -5L))
        assertEquals("~45s", formatEtaSeconds(remainingBytes = 45_000L, bytesPerSec = 1_000L))
        assertEquals("~12m", formatEtaSeconds(remainingBytes = 12L * 60L * 1_000L, bytesPerSec = 1_000L))
        assertEquals("~1h 05m", formatEtaSeconds(remainingBytes = (3600L + 300L) * 1_000L, bytesPerSec = 1_000L))
        assertEquals(">99h", formatEtaSeconds(remainingBytes = 100L * 3600L * 1_000L, bytesPerSec = 1_000L))
    }

    private fun task(
        id: String,
        title: String,
        status: DownloadStatus,
        createdAt: Long,
    ): DownloadTaskEntity =
        DownloadTaskEntity(
            taskId = id,
            gameId = "g-$id",
            romId = 1L,
            gameTitle = title,
            platformSlug = "ps2",
            fileName = "$id.chd",
            downloadUrl = "https://example.com/$id.chd",
            targetPath = "/roms/ps2/$id.chd",
            partFilePath = "/roms/ps2/$id.chd.part",
            status = status.name,
            bytesDownloaded = 0L,
            totalBytes = 1000L,
            createdAt = createdAt,
            updatedAt = createdAt,
        )

    private fun jf(
        id: String,
        title: String,
        status: JellyfinOfflineDownloadStatus,
        createdAt: Long,
    ): JellyfinOfflineDownloadRecord =
        JellyfinOfflineDownloadRecord(
            id = id,
            itemId = "item-$id",
            title = title,
            mediaType = "MOVIE",
            format = JellyfinDownloadFormat.ORIGINAL,
            downloadUrl = "http://example.local/$id",
            fileName = "$id.mkv",
            partFilePath = "/tmp/$id.part",
            status = status,
            createdAt = createdAt,
            updatedAt = createdAt,
        )
}
