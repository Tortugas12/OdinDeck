package dev.odindeck.launcher.data.download

import android.content.Context
import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.db.DownloadTaskDao
import dev.odindeck.launcher.data.db.DownloadTaskEntity
import dev.odindeck.launcher.data.db.GameEntity
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * A force stop kills the process and its JobScheduler job, but the database still says "Downloading".
 * The live task fills the only download slot, so these tests stop before JobScheduler.
 */
class DownloadRecoveryTest {
    private val rows = MutableStateFlow<List<DownloadTaskEntity>>(emptyList())
    private val dao =
        mockk<DownloadTaskDao>(relaxed = true) {
            every { observeActive() } returns rows
            coEvery { getById(any()) } answers { rows.value.firstOrNull { it.taskId == firstArg() } }
            coEvery { getActiveForGame(any()) } answers { rows.value.firstOrNull { it.gameId == firstArg() } }
            coEvery { updateStatus(any(), any(), any(), any()) } answers {
                rows.value = rows.value.map { if (it.taskId == firstArg()) it.copy(status = secondArg()) else it }
            }
        }
    private val themes =
        mockk<ThemePackRepository> { every { observePreferences() } returns flowOf(LauncherPreferences()) }
    private val manager =
        DownloadQueueManager(
            context = mockk<Context>(relaxed = true),
            downloadTaskDao = dao,
            serverConfigDao = mockk(relaxed = true),
            authManager = mockk(relaxed = true),
            safHelper = mockk(relaxed = true),
            downloadEngine = mockk(relaxed = true),
            themeRepository = themes,
        )

    @Test
    fun `interrupted downloads go back in the queue at start and paused ones stay paused`() =
        runBlocking {
            manager.onTaskStarted("live")
            rows.value =
                listOf(
                    task("live", DownloadStatus.DOWNLOADING),
                    task("downloading", DownloadStatus.DOWNLOADING),
                    task("extracting", DownloadStatus.EXTRACTING),
                    task("paused", DownloadStatus.PAUSED),
                )

            manager.resumeInterrupted()

            assertEquals(
                mapOf("live" to "DOWNLOADING", "downloading" to "QUEUED", "extracting" to "QUEUED", "paused" to "PAUSED"),
                rows.value.associate { it.taskId to it.status },
            )
        }

    @Test
    fun `pressing Download on a stuck download starts it again`() =
        runBlocking {
            manager.onTaskStarted("live")
            rows.value = listOf(task("live", DownloadStatus.DOWNLOADING), task("stuck", DownloadStatus.DOWNLOADING))
            val game = mockk<GameEntity>(relaxed = true) { every { id } returns "game-stuck" }

            manager.enqueueRomDownload(game).getOrThrow()

            coVerify { dao.updateStatus("stuck", DownloadStatus.QUEUED.name, null, any()) }
            assertEquals(2, rows.value.size)
        }

    private fun task(
        id: String,
        status: DownloadStatus,
    ) = DownloadTaskEntity(
        taskId = id,
        gameId = "game-$id",
        romId = 1L,
        gameTitle = id,
        platformSlug = "snes",
        fileName = "$id.sfc",
        downloadUrl = "http://localhost/$id",
        targetPath = "/tmp/$id",
        partFilePath = "/tmp/$id.part",
        bytesDownloaded = 10L,
        totalBytes = 100L,
        status = status.name,
        extractArchive = false,
        createdAt = 1L,
        updatedAt = 1L,
    )
}
