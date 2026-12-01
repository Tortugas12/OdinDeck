package dev.odindeck.launcher.data.download

import android.content.Context
import dev.odindeck.launcher.core.storage.DiskSpaceGuard
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.db.DownloadTaskDao
import dev.odindeck.launcher.data.db.DownloadTaskEntity
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.GameEntity
import dev.odindeck.launcher.data.db.PlatformDao
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.romm.MultiDiscManager
import dev.odindeck.launcher.data.romm.RommAuthManager
import dev.odindeck.launcher.data.romm.RommSyncRepository
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class RomDownloadAndArchiveTest {
    private lateinit var server: MockWebServer
    private lateinit var tempDir: File

    @BeforeEach
    fun setUp() {
        server = MockWebServer()
        server.start()
        tempDir = Files.createTempDirectory("odindeck_dl_test").toFile()
    }

    @AfterEach
    fun tearDown() {
        server.shutdown()
        tempDir.deleteRecursively()
    }

    @Test
    fun `resumes partial download with HTTP Range and If-Range 206 Partial Content`() =
        runTest {
            val partFile = File(tempDir, "game.iso.part")
            val targetFile = File(tempDir, "game.iso")
            partFile.writeBytes("HELLO_".toByteArray())

            server.enqueue(
                MockResponse()
                    .setResponseCode(206)
                    .addHeader("ETag", "\"etag-123\"")
                    .addHeader("Content-Range", "bytes 6-11/12")
                    .setBody("WORLD!"),
            )

            val downloadDao = mockk<DownloadTaskDao>(relaxed = true)
            val gameDao = mockk<GameDao>(relaxed = true)
            val platformDao = mockk<PlatformDao>(relaxed = true)
            val spaceGuard = mockk<DiskSpaceGuard>()
            every { spaceGuard.checkSpace(any(), any(), any()) } returns
                DiskSpaceGuard.StorageCheck(10_000_000L, 1_000L, true)
            val themeRepo = mockk<ThemePackRepository>()
            every { themeRepo.observePreferences() } returns flowOf(LauncherPreferences(baseRomTreeUri = null))

            val engine =
                RomDownloadEngine(
                    httpClient = OkHttpClient(),
                    downloadTaskDao = downloadDao,
                    gameDao = gameDao,
                    platformDao = platformDao,
                    archiveExtractor = ArchiveExtractor(),
                    multiDiscManager = MultiDiscManager(),
                    diskSpaceGuard = spaceGuard,
                    safHelper = mockk<SafDirectoryHelper>(relaxed = true),
                    themeRepository = themeRepo,
                )

            val task =
                DownloadTaskEntity(
                    taskId = "task-1",
                    gameId = "romm_10",
                    romId = 10L,
                    gameTitle = "Test ISO",
                    platformSlug = "ps2",
                    fileName = "game.iso",
                    downloadUrl = server.url("/api/roms/10/content/game.iso").toString(),
                    targetPath = targetFile.absolutePath,
                    partFilePath = partFile.absolutePath,
                    bytesDownloaded = 6L,
                    totalBytes = 12L,
                    etag = "\"etag-123\"",
                    status = DownloadStatus.QUEUED.name,
                    extractArchive = false,
                )

            val result = engine.executeTask(task, "Bearer rmm_test")
            assertTrue(result.isSuccess)
            assertEquals("HELLO_WORLD!", targetFile.readText())
            assertFalse(partFile.exists())

            val recorded = server.takeRequest()
            assertEquals("bytes=6-", recorded.getHeader("Range"))
            assertEquals("\"etag-123\"", recorded.getHeader("If-Range"))
            coVerify { gameDao.updateInstallState("romm_10", true, targetFile.absolutePath, any()) }
        }

    @Test
    fun `rejects zip-slip path traversal archive entry`() {
        val maliciousZip = File(tempDir, "evil.zip")
        ZipOutputStream(FileOutputStream(maliciousZip)).use { zos ->
            zos.putNextEntry(ZipEntry("../../outside_escape.txt"))
            zos.write("malicious".toByteArray())
            zos.closeEntry()
        }

        val extractor = ArchiveExtractor()
        val outDir = File(tempDir, "extracted")
        assertThrows(SecurityException::class.java) {
            extractor.extract(maliciousZip, outDir)
        }
    }

    @Test
    fun `deletes local ROM and flips isInstalled to false while preserving saves`() =
        runTest {
            val romDir = File(tempDir, "snes_game").apply { mkdirs() }
            val romFile = File(romDir, "game.sfc").apply { writeText("romdata") }
            val savFile = File(romDir, "game.srm").apply { writeText("savedata") }

            val gameDao = mockk<GameDao>(relaxed = true)
            val platformDao = mockk<PlatformDao>(relaxed = true)
            val serverConfigDao = mockk<ServerConfigDao>(relaxed = true)
            val authManager = mockk<RommAuthManager>(relaxed = true)
            val context = mockk<Context>(relaxed = true)

            coEvery { gameDao.getById("romm_99") } returns
                GameEntity(
                    id = "romm_99",
                    remoteId = "99",
                    platformId = "romm_1",
                    platformSlug = "snes",
                    sourceType = "ROMM",
                    title = "Super Metroid",
                    sortTitle = "Super Metroid",
                    isInstalled = true,
                    localPath = romDir.absolutePath,
                )

            val repo =
                RommSyncRepository(
                    context = context,
                    authManager = authManager,
                    multiDiscManager = MultiDiscManager(),
                    safHelper = mockk<SafDirectoryHelper>(relaxed = true),
                    platformDao = platformDao,
                    gameDao = gameDao,
                    serverConfigDao = serverConfigDao,
                )

            val deleted = repo.deleteLocalRom("romm_99", preserveSaves = true)
            assertTrue(deleted)
            assertFalse(romFile.exists())
            assertTrue(savFile.exists(), "Local .srm save should be preserved")
            coVerify { gameDao.updateInstallState("romm_99", false, null, any()) }
            coVerify { platformDao.refreshInstalledCounts() }
        }
}
