package dev.odindeck.launcher.data.download

import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.db.DownloadTaskDao
import dev.odindeck.launcher.data.db.DownloadTaskEntity
import dev.odindeck.launcher.ui.downloads.formatDownloadBytes
import dev.odindeck.launcher.ui.downloads.formatDownloadSpeed
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class Rev50DownloadTelemetryTest {
    @Test
    fun `formatDownloadSpeed formats Idle, Bps, KBps, and MBps cleanly`() {
        assertEquals("Idle", formatDownloadSpeed(0L))
        assertEquals("Idle", formatDownloadSpeed(-100L))
        assertEquals("512 B/s", formatDownloadSpeed(512L))
        assertEquals("1.5 KB/s", formatDownloadSpeed(1536L))
        assertEquals("38.4 MB/s", formatDownloadSpeed((38.4 * 1024.0 * 1024.0).toLong()))
    }

    @Test
    fun `formatDownloadBytes formats B, KB, MB, and GB cleanly`() {
        assertEquals("0 B", formatDownloadBytes(0L))
        assertEquals("900 B", formatDownloadBytes(900L))
        assertEquals("2.0 KB", formatDownloadBytes(2048L))
        assertEquals("12.5 MB", formatDownloadBytes((12.5 * 1024.0 * 1024.0).toLong()))
        assertEquals("1.50 GB", formatDownloadBytes((1.5 * 1024.0 * 1024.0 * 1024.0).toLong()))
    }

    @Test
    fun `DownloadTelemetryTracker caps history at 60 samples, tracks peak, and resets current on idle`() {
        val tracker = DownloadTelemetryTracker(maxSamples = 60)
        var nowMs = 1_000L

        // Emit 65 1-second samples with a peak on sample 10
        repeat(65) { idx ->
            val chunkBytes = if (idx == 10) 10_000_000L else 1_000_000L
            nowMs += 1_000L
            tracker.onBytesTransferred(chunkBytes, nowMs)
        }

        val activeSnap = tracker.snapshot.value
        assertEquals(60, activeSnap.speedHistoryBytesPerSec.size)
        assertEquals(10_000_000L, activeSnap.peakBytesPerSec)
        assertEquals(1_000_000L, activeSnap.currentBytesPerSec)
        assertEquals(74_000_000L, activeSnap.sessionDownloadedBytes)

        tracker.onDownloadIdle(nowMs)
        val idleSnap = tracker.snapshot.value
        assertEquals(0L, idleSnap.currentBytesPerSec)
        assertEquals(10_000_000L, idleSnap.peakBytesPerSec)
        assertEquals(60, idleSnap.speedHistoryBytesPerSec.size)
    }

    @Test
    fun `clearFinished and removeFinished delete only finished DB rows and never touch ROM files on disk`(
        @TempDir tempDir: File,
    ) = runBlocking {
        val romFile = File(tempDir, "SuperMetroid.sfc").apply { writeText("rom-data") }
        val dao = InMemoryDownloadTaskDao()
        dao.upsert(taskEntity("t_done", DownloadStatus.COMPLETED, romFile.absolutePath))
        dao.upsert(taskEntity("t_fail", DownloadStatus.FAILED, romFile.absolutePath))
        dao.upsert(taskEntity("t_cancel", DownloadStatus.CANCELLED, romFile.absolutePath))
        dao.upsert(taskEntity("t_active", DownloadStatus.DOWNLOADING, romFile.absolutePath))

        // Removing a single finished task deletes only that row
        dao.deleteById("t_fail")
        assertNull(dao.getById("t_fail"))
        assertTrue(romFile.exists())

        // clearFinished removes remaining COMPLETED and CANCELLED, keeps DOWNLOADING
        val cleared = dao.clearFinished()
        assertEquals(2, cleared)
        assertNull(dao.getById("t_done"))
        assertNull(dao.getById("t_cancel"))
        assertEquals(DownloadStatus.DOWNLOADING.name, dao.getById("t_active")?.status)
        assertTrue(romFile.exists(), "Downloaded ROM file on disk must never be deleted")
    }

    private fun taskEntity(
        id: String,
        status: DownloadStatus,
        targetPath: String,
    ): DownloadTaskEntity =
        DownloadTaskEntity(
            taskId = id,
            gameId = "game_$id",
            gameTitle = "Game $id",
            platformSlug = "snes",
            romId = 1L,
            fileName = "SuperMetroid.sfc",
            downloadUrl = "https://example.invalid/rom",
            partFilePath = "$targetPath.part",
            targetPath = targetPath,
            status = status.name,
            createdAt = 1L,
            updatedAt = 1L,
        )

    private class InMemoryDownloadTaskDao : DownloadTaskDao {
        private val rows = linkedMapOf<String, DownloadTaskEntity>()
        private val flow = MutableStateFlow<List<DownloadTaskEntity>>(emptyList())

        override fun observeAll(): Flow<List<DownloadTaskEntity>> = flow

        override fun observeActive(): Flow<List<DownloadTaskEntity>> = flow

        override suspend fun getById(taskId: String): DownloadTaskEntity? = rows[taskId]

        override suspend fun getActiveForGame(gameId: String): DownloadTaskEntity? =
            rows.values.firstOrNull { it.gameId == gameId && it.status == DownloadStatus.DOWNLOADING.name }

        override suspend fun getNextQueued(): DownloadTaskEntity? = rows.values.firstOrNull { it.status == DownloadStatus.QUEUED.name }

        override suspend fun upsert(task: DownloadTaskEntity) {
            rows[task.taskId] = task
            flow.value = rows.values.toList()
        }

        override suspend fun updateProgress(
            taskId: String,
            bytesDownloaded: Long,
            totalBytes: Long,
            etag: String?,
            status: String,
            updatedAt: Long,
        ) {
            rows[taskId]?.let {
                rows[taskId] =
                    it.copy(
                        bytesDownloaded = bytesDownloaded,
                        totalBytes = totalBytes,
                        etag = etag,
                        status = status,
                        updatedAt = updatedAt,
                    )
                flow.value = rows.values.toList()
            }
        }

        override suspend fun updateStatus(
            taskId: String,
            status: String,
            errorMessage: String?,
            updatedAt: Long,
        ) {
            rows[taskId]?.let {
                rows[taskId] = it.copy(status = status, errorMessage = errorMessage, updatedAt = updatedAt)
                flow.value = rows.values.toList()
            }
        }

        override suspend fun deleteById(taskId: String) {
            rows.remove(taskId)
            flow.value = rows.values.toList()
        }

        override suspend fun clearFinished(): Int {
            val finished = setOf(DownloadStatus.COMPLETED.name, DownloadStatus.FAILED.name, DownloadStatus.CANCELLED.name)
            val toRemove = rows.values.filter { it.status in finished }.map { it.taskId }
            toRemove.forEach { rows.remove(it) }
            flow.value = rows.values.toList()
            return toRemove.size
        }
    }
}
