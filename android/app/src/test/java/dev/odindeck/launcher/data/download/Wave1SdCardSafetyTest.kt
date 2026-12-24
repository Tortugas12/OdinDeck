package dev.odindeck.launcher.data.download

import android.net.Uri
import dev.odindeck.launcher.core.storage.DiskSpaceGuard
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.core.storage.SafEntry
import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.db.DownloadTaskDao
import dev.odindeck.launcher.data.db.DownloadTaskEntity
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.PlatformDao
import dev.odindeck.launcher.data.romm.MultiDiscManager
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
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

class Wave1SdCardSafetyTest {
    private lateinit var server: MockWebServer
    private lateinit var tempDir: File

    @BeforeEach
    fun setUp() {
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } answers {
            val raw = firstArg<String>()
            mockk<Uri>(relaxed = true) {
                every { this@mockk.toString() } returns raw
            }
        }
        server = MockWebServer()
        server.start()
        tempDir = Files.createTempDirectory("odindeck_wave1_test").toFile()
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(Uri::class)
        server.shutdown()
        tempDir.deleteRecursively()
    }

    @Test
    fun `cancelAndCleanup deletes partial SAF document for paused or queued direct-to-SAF task`() =
        runTest {
            val downloadDao = mockk<DownloadTaskDao>(relaxed = true)
            val gameDao = mockk<GameDao>(relaxed = true)
            val platformDao = mockk<PlatformDao>(relaxed = true)
            val spaceGuard = mockk<DiskSpaceGuard>(relaxed = true)
            val safHelper = mockk<SafDirectoryHelper>(relaxed = true)
            val themeRepo = mockk<ThemePackRepository>()

            val treeUri = "content://com.android.externalstorage.documents/tree/SD%3AROMs"
            val partialDocUri = "content://com.android.externalstorage.documents/tree/SD%3AROMs/document/SD%3AROMs%2Fps2%2FStressROM_04.iso"
            every { themeRepo.observePreferences() } returns flowOf(LauncherPreferences(baseRomTreeUri = treeUri))
            every { safHelper.findChildDocument(any(), "ps2", "StressROM_04.iso") } returns
                SafEntry(
                    documentId = "SD:ROMs/ps2/StressROM_04.iso",
                    uri = partialDocUri,
                    name = "StressROM_04.iso",
                    mimeType = "application/octet-stream",
                    sizeBytes = 227_811_328L,
                    lastModifiedMs = 1L,
                )

            val task =
                DownloadTaskEntity(
                    taskId = "task-cancel-saf",
                    gameId = "romm_4",
                    romId = 4L,
                    gameTitle = "StressROM 04",
                    platformSlug = "ps2",
                    fileName = "StressROM_04.iso",
                    downloadUrl = server.url("/api/roms/4/content/StressROM_04.iso").toString(),
                    targetPath = File(tempDir, "StressROM_04.iso").absolutePath,
                    partFilePath = File(tempDir, "StressROM_04.iso.part").absolutePath,
                    bytesDownloaded = 227_811_328L,
                    totalBytes = 262_144_000L,
                    status = DownloadStatus.PAUSED.name,
                    extractArchive = false,
                )
            coEvery { downloadDao.getById("task-cancel-saf") } returns task

            val engine =
                RomDownloadEngine(
                    httpClient = OkHttpClient(),
                    downloadTaskDao = downloadDao,
                    gameDao = gameDao,
                    platformDao = platformDao,
                    archiveExtractor = ArchiveExtractor(),
                    multiDiscManager = MultiDiscManager(),
                    diskSpaceGuard = spaceGuard,
                    safHelper = safHelper,
                    themeRepository = themeRepo,
                )

            engine.cancelAndCleanup("task-cancel-saf")

            verify(exactly = 1) { safHelper.deleteDocument(partialDocUri) }
        }

    @Test
    fun `cancelAndCleanup does not delete SAF document for already completed task`() =
        runTest {
            val downloadDao = mockk<DownloadTaskDao>(relaxed = true)
            val safHelper = mockk<SafDirectoryHelper>(relaxed = true)
            val themeRepo = mockk<ThemePackRepository>()
            every { themeRepo.observePreferences() } returns
                flowOf(LauncherPreferences(baseRomTreeUri = "content://com.android.externalstorage.documents/tree/SD%3AROMs"))

            val completedTask =
                DownloadTaskEntity(
                    taskId = "task-done",
                    gameId = "romm_5",
                    romId = 5L,
                    gameTitle = "Completed ROM",
                    platformSlug = "ps2",
                    fileName = "Done.iso",
                    downloadUrl = server.url("/api/roms/5/content/Done.iso").toString(),
                    targetPath = File(tempDir, "Done.iso").absolutePath,
                    partFilePath = File(tempDir, "Done.iso.part").absolutePath,
                    bytesDownloaded = 1024L,
                    totalBytes = 1024L,
                    status = DownloadStatus.COMPLETED.name,
                    extractArchive = false,
                )
            coEvery { downloadDao.getById("task-done") } returns completedTask

            val engine =
                RomDownloadEngine(
                    httpClient = OkHttpClient(),
                    downloadTaskDao = downloadDao,
                    gameDao = mockk(relaxed = true),
                    platformDao = mockk(relaxed = true),
                    archiveExtractor = ArchiveExtractor(),
                    multiDiscManager = MultiDiscManager(),
                    diskSpaceGuard = mockk(relaxed = true),
                    safHelper = safHelper,
                    themeRepository = themeRepo,
                )

            engine.cancelAndCleanup("task-done")

            verify(exactly = 0) { safHelper.deleteDocument(any()) }
        }

    @Test
    fun `executeDirectToSaf deletes 0-byte SAF orphan when HTTP request fails on start`() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(404))

            val downloadDao = mockk<DownloadTaskDao>(relaxed = true)
            val spaceGuard = mockk<DiskSpaceGuard>()
            every { spaceGuard.checkSpaceForSafTree(any(), any(), false, any()) } returns
                DiskSpaceGuard.StorageCheck(10_000_000_000L, 1_000L, true)

            val safHelper = mockk<SafDirectoryHelper>(relaxed = true)
            val orphanUri = "content://saf/3ds/Zelda.zip"
            every { safHelper.findOrCreateCanonicalSubfolder(any(), "3ds") } returns "doc-3ds"
            every { safHelper.openOrCreateChildDocument(any(), "doc-3ds", "Zelda.zip", any(), true) } returns
                SafEntry(
                    documentId = "doc-zelda",
                    uri = orphanUri,
                    name = "Zelda.zip",
                    mimeType = "application/octet-stream",
                    sizeBytes = 0L,
                    lastModifiedMs = 1L,
                )

            val themeRepo = mockk<ThemePackRepository>()
            every { themeRepo.observePreferences() } returns
                flowOf(LauncherPreferences(baseRomTreeUri = "content://com.android.externalstorage.documents/tree/SD%3AROMs"))

            val task =
                DownloadTaskEntity(
                    taskId = "task-404",
                    gameId = "romm_404",
                    romId = 404L,
                    gameTitle = "Zelda",
                    platformSlug = "3ds",
                    fileName = "Zelda.zip",
                    downloadUrl = server.url("/api/roms/404/content/Zelda.zip").toString(),
                    targetPath = File(tempDir, "Zelda.zip").absolutePath,
                    partFilePath = File(tempDir, "Zelda.zip.part").absolutePath,
                    totalBytes = 1024L,
                    status = DownloadStatus.QUEUED.name,
                    extractArchive = false,
                )

            val engine =
                RomDownloadEngine(
                    httpClient = OkHttpClient(),
                    downloadTaskDao = downloadDao,
                    gameDao = mockk(relaxed = true),
                    platformDao = mockk(relaxed = true),
                    archiveExtractor = ArchiveExtractor(),
                    multiDiscManager = MultiDiscManager(),
                    diskSpaceGuard = spaceGuard,
                    safHelper = safHelper,
                    themeRepository = themeRepo,
                )

            val result = engine.executeTask(task, "Bearer token")
            assertTrue(result.isFailure)
            verify(exactly = 1) { safHelper.deleteDocument(orphanUri) }
        }

    @Test
    fun `ArchiveExtractor aborts immediately on cancellation and cleans up partial extracted file`() {
        val zipFile = File(tempDir, "large.zip")
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            zos.putNextEntry(ZipEntry("rom.bin"))
            val chunk = ByteArray(64 * 1024) { 0x5A }
            repeat(8) { zos.write(chunk) }
            zos.closeEntry()
        }

        val outDir = File(tempDir, "out")
        val extractor = ArchiveExtractor()
        var checks = 0
        assertThrows(CancellationException::class.java) {
            extractor.extract(zipFile, outDir) {
                checks += 1
                if (checks >= 4) {
                    throw CancellationException("User cancelled extraction")
                }
            }
        }
        assertFalse(File(outDir, "rom.bin").exists(), "Partial extracted file must be deleted on cancellation")
    }
}
