package dev.odindeck.launcher.data.download

import dev.odindeck.launcher.core.storage.DiskSpaceGuard
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.db.DownloadTaskDao
import dev.odindeck.launcher.data.db.DownloadTaskEntity
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.PlatformDao
import dev.odindeck.launcher.data.romm.MultiDiscManager
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files

class RomDownloadSleepResilienceTest {
    private lateinit var server: MockWebServer
    private lateinit var tempDir: File

    @BeforeEach
    fun setUp() {
        server = MockWebServer()
        server.start()
        tempDir = Files.createTempDirectory("odindeck_sleep_resilience_test").toFile()
    }

    @AfterEach
    fun tearDown() {
        server.shutdown()
        tempDir.deleteRecursively()
    }

    @Test
    fun `resolveRommFailureStatus keeps retryable errors QUEUED until retry cap`() {
        assertEquals(
            DownloadStatus.QUEUED,
            resolveRommFailureStatus(isRetryable = true, consecutiveRetryCount = 0),
        )
        assertEquals(
            DownloadStatus.QUEUED,
            resolveRommFailureStatus(
                isRetryable = true,
                consecutiveRetryCount = MAX_RETRYABLE_NETWORK_ATTEMPTS - 1,
            ),
        )
        assertEquals(
            DownloadStatus.FAILED,
            resolveRommFailureStatus(
                isRetryable = true,
                consecutiveRetryCount = MAX_RETRYABLE_NETWORK_ATTEMPTS,
            ),
        )
        assertEquals(
            DownloadStatus.FAILED,
            resolveRommFailureStatus(isRetryable = false, consecutiveRetryCount = 0),
        )
    }

    @Test
    fun `resolveRommCancellationStatus distinguishes system preemption from user pause`() {
        // System preemption (onStopJob on sleep/Doze) keeps runnable tasks QUEUED for auto-resume
        assertEquals(
            DownloadStatus.QUEUED,
            resolveRommCancellationStatus(isSystemPreemption = true, currentStatus = DownloadStatus.DOWNLOADING.name),
        )
        assertEquals(
            DownloadStatus.QUEUED,
            resolveRommCancellationStatus(isSystemPreemption = true, currentStatus = DownloadStatus.QUEUED.name),
        )
        // System preemption must NOT overwrite user-initiated PAUSED or CANCELLED
        assertNull(
            resolveRommCancellationStatus(isSystemPreemption = true, currentStatus = DownloadStatus.PAUSED.name),
        )
        assertNull(
            resolveRommCancellationStatus(isSystemPreemption = true, currentStatus = DownloadStatus.CANCELLED.name),
        )
        // User cancellation marks DOWNLOADING as PAUSED, while preserving CANCELLED
        assertEquals(
            DownloadStatus.PAUSED,
            resolveRommCancellationStatus(isSystemPreemption = false, currentStatus = DownloadStatus.DOWNLOADING.name),
        )
        assertNull(
            resolveRommCancellationStatus(isSystemPreemption = false, currentStatus = DownloadStatus.CANCELLED.name),
        )
    }

    @Test
    fun `transient network drop keeps task QUEUED for JobScheduler reschedule and resumes via Range`() =
        runTest {
            val partFile = File(tempDir, "chrono.iso.part")
            val targetFile = File(tempDir, "chrono.iso")
            partFile.writeBytes("PART1_".toByteArray())

            // Simulate Wi-Fi drop during sleep (connection dropped before response), then resume on wake
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
            server.enqueue(
                MockResponse()
                    .setResponseCode(206)
                    .addHeader("ETag", "\"etag-chrono\"")
                    .addHeader("Content-Range", "bytes 6-11/12")
                    .setBody("PART2!"),
            )

            val downloadDao = mockk<DownloadTaskDao>(relaxed = true)
            val engine = createEngine(downloadDao)
            val task = createTask(partFile, targetFile)

            val firstAttempt = engine.executeTask(task, "Bearer rmm_test")
            assertTrue(firstAttempt.isFailure)
            assertTrue(partFile.exists(), "Partial file must be preserved on retryable network failure")
            coVerify {
                downloadDao.updateStatus(
                    taskId = task.taskId,
                    status = DownloadStatus.QUEUED.name,
                    errorMessage = null,
                    updatedAt = any(),
                )
            }
            assertTrue(
                shouldRescheduleDownloadJob(
                    isFailure = firstAttempt.isFailure,
                    currentStatus = DownloadStatus.QUEUED.name,
                ),
            )

            // On wake, JobScheduler runs the task again and completes via HTTP 206 Range resume
            val resumedAttempt = engine.executeTask(task, "Bearer rmm_test")
            assertTrue(resumedAttempt.isSuccess)
            assertEquals("PART1_PART2!", targetFile.readText())
        }

    @Test
    fun `non-retryable HTTP 404 immediately transitions task to FAILED`() =
        runTest {
            val partFile = File(tempDir, "missing.iso.part")
            val targetFile = File(tempDir, "missing.iso")
            server.enqueue(MockResponse().setResponseCode(404))

            val downloadDao = mockk<DownloadTaskDao>(relaxed = true)
            val engine = createEngine(downloadDao)
            val task = createTask(partFile, targetFile)

            val result = engine.executeTask(task, "Bearer rmm_test")
            assertTrue(result.isFailure)
            coVerify {
                downloadDao.updateStatus(
                    taskId = task.taskId,
                    status = DownloadStatus.FAILED.name,
                    errorMessage = match { it != null && it.contains("404") },
                    updatedAt = any(),
                )
            }
        }

    @Test
    fun `repeated retryable failures transition to FAILED once retry cap is exhausted`() =
        runTest {
            val partFile = File(tempDir, "dead_server.iso.part")
            val targetFile = File(tempDir, "dead_server.iso")
            repeat(MAX_RETRYABLE_NETWORK_ATTEMPTS + 1) {
                server.enqueue(MockResponse().setResponseCode(503))
            }

            val downloadDao = mockk<DownloadTaskDao>(relaxed = true)
            val engine = createEngine(downloadDao)
            val task = createTask(partFile, targetFile)

            repeat(MAX_RETRYABLE_NETWORK_ATTEMPTS) {
                val res = engine.executeTask(task, "Bearer rmm_test")
                assertTrue(res.isFailure)
            }
            coVerify(exactly = MAX_RETRYABLE_NETWORK_ATTEMPTS) {
                downloadDao.updateStatus(
                    taskId = task.taskId,
                    status = DownloadStatus.QUEUED.name,
                    errorMessage = null,
                    updatedAt = any(),
                )
            }

            // Next failure exhausts retry cap and marks FAILED
            val finalAttempt = engine.executeTask(task, "Bearer rmm_test")
            assertTrue(finalAttempt.isFailure)
            coVerify(exactly = 1) {
                downloadDao.updateStatus(
                    taskId = task.taskId,
                    status = DownloadStatus.FAILED.name,
                    errorMessage = any(),
                    updatedAt = any(),
                )
            }
        }

    @Test
    fun `SystemPreemptionCancellationException keeps runnable task QUEUED instead of PAUSED`() =
        runTest {
            val partFile = File(tempDir, "preempt.iso.part")
            val targetFile = File(tempDir, "preempt.iso")

            val downloadDao = mockk<DownloadTaskDao>(relaxed = true)
            val task = createTask(partFile, targetFile)
            coEvery { downloadDao.getById(task.taskId) } returns task.copy(status = DownloadStatus.DOWNLOADING.name)

            val spaceGuard = mockk<DiskSpaceGuard>()
            every { spaceGuard.checkSpace(any(), any(), any()) } returns
                DiskSpaceGuard.StorageCheck(10_000_000L, 1_000L, true)
            val themeRepo = mockk<ThemePackRepository>()
            every { themeRepo.observePreferences() } returns flowOf(LauncherPreferences(baseRomTreeUri = null))

            val cancellingClient =
                OkHttpClient
                    .Builder()
                    .addInterceptor {
                        throw SystemPreemptionCancellationException("Device entered Doze")
                    }.build()

            val engine =
                RomDownloadEngine(
                    httpClient = cancellingClient,
                    downloadTaskDao = downloadDao,
                    gameDao = mockk<GameDao>(relaxed = true),
                    platformDao = mockk<PlatformDao>(relaxed = true),
                    archiveExtractor = ArchiveExtractor(),
                    multiDiscManager = MultiDiscManager(),
                    diskSpaceGuard = spaceGuard,
                    safHelper = mockk<SafDirectoryHelper>(relaxed = true),
                    themeRepository = themeRepo,
                )

            assertThrows(SystemPreemptionCancellationException::class.java) {
                kotlinx.coroutines.runBlocking {
                    engine.executeTask(task, "Bearer rmm_test")
                }
            }
            coVerify {
                downloadDao.updateStatus(
                    taskId = task.taskId,
                    status = DownloadStatus.QUEUED.name,
                    errorMessage = null,
                    updatedAt = any(),
                )
            }
            coVerify(exactly = 0) {
                downloadDao.updateStatus(
                    taskId = task.taskId,
                    status = DownloadStatus.PAUSED.name,
                    errorMessage = any(),
                    updatedAt = any(),
                )
            }
        }

    @Test
    fun `standard CancellationException marks task PAUSED`() =
        runTest {
            val partFile = File(tempDir, "paused.iso.part")
            val targetFile = File(tempDir, "paused.iso")

            val downloadDao = mockk<DownloadTaskDao>(relaxed = true)
            val task = createTask(partFile, targetFile)
            coEvery { downloadDao.getById(task.taskId) } returns task.copy(status = DownloadStatus.DOWNLOADING.name)

            val spaceGuard = mockk<DiskSpaceGuard>()
            every { spaceGuard.checkSpace(any(), any(), any()) } returns
                DiskSpaceGuard.StorageCheck(10_000_000L, 1_000L, true)
            val themeRepo = mockk<ThemePackRepository>()
            every { themeRepo.observePreferences() } returns flowOf(LauncherPreferences(baseRomTreeUri = null))

            val cancellingClient =
                OkHttpClient
                    .Builder()
                    .addInterceptor {
                        throw CancellationException("User paused")
                    }.build()

            val engine =
                RomDownloadEngine(
                    httpClient = cancellingClient,
                    downloadTaskDao = downloadDao,
                    gameDao = mockk<GameDao>(relaxed = true),
                    platformDao = mockk<PlatformDao>(relaxed = true),
                    archiveExtractor = ArchiveExtractor(),
                    multiDiscManager = MultiDiscManager(),
                    diskSpaceGuard = spaceGuard,
                    safHelper = mockk<SafDirectoryHelper>(relaxed = true),
                    themeRepository = themeRepo,
                )

            assertThrows(CancellationException::class.java) {
                kotlinx.coroutines.runBlocking {
                    engine.executeTask(task, "Bearer rmm_test")
                }
            }
            coVerify {
                downloadDao.updateStatus(
                    taskId = task.taskId,
                    status = DownloadStatus.PAUSED.name,
                    errorMessage = null,
                    updatedAt = any(),
                )
            }
        }

    private fun createEngine(downloadDao: DownloadTaskDao): RomDownloadEngine {
        val spaceGuard = mockk<DiskSpaceGuard>()
        every { spaceGuard.checkSpace(any(), any(), any()) } returns
            DiskSpaceGuard.StorageCheck(10_000_000L, 1_000L, true)
        val themeRepo = mockk<ThemePackRepository>()
        every { themeRepo.observePreferences() } returns flowOf(LauncherPreferences(baseRomTreeUri = null))
        return RomDownloadEngine(
            httpClient = OkHttpClient(),
            downloadTaskDao = downloadDao,
            gameDao = mockk<GameDao>(relaxed = true),
            platformDao = mockk<PlatformDao>(relaxed = true),
            archiveExtractor = ArchiveExtractor(),
            multiDiscManager = MultiDiscManager(),
            diskSpaceGuard = spaceGuard,
            safHelper = mockk<SafDirectoryHelper>(relaxed = true),
            themeRepository = themeRepo,
        )
    }

    private fun createTask(
        partFile: File,
        targetFile: File,
    ): DownloadTaskEntity =
        DownloadTaskEntity(
            taskId = "task-sleep-1",
            gameId = "romm_42",
            romId = 42L,
            gameTitle = "Chrono Trigger",
            platformSlug = "snes",
            fileName = targetFile.name,
            downloadUrl = server.url("/api/roms/42/content/${targetFile.name}").toString(),
            targetPath = targetFile.absolutePath,
            partFilePath = partFile.absolutePath,
            bytesDownloaded = if (partFile.exists()) partFile.length() else 0L,
            totalBytes = 12L,
            etag = "\"etag-chrono\"",
            status = DownloadStatus.QUEUED.name,
            extractArchive = false,
        )
}
