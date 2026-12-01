package dev.odindeck.launcher.data.romm

import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.db.DownloadTaskDao
import dev.odindeck.launcher.data.db.DownloadTaskEntity
import dev.odindeck.launcher.data.db.GameEntity
import dev.odindeck.launcher.data.download.ArchiveExtractor
import dev.odindeck.launcher.data.download.DownloadQueueManager
import dev.odindeck.launcher.data.download.RomDownloadEngine
import dev.odindeck.launcher.data.theme.ThemePackRepository
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files

class Phase2SafAndLocalScannerTest {
    @Test
    fun `url-encodes ROM filenames with spaces and hash symbols safely`() {
        val url =
            DownloadQueueManager.buildRomDownloadUrl(
                baseUrl = "http://192.168.1.50:8080/",
                romId = 123L,
                fileName = "Super Mario #1 (USA) [Rev A].chd",
            )
        assertEquals(
            "http://192.168.1.50:8080/api/roms/123/content/Super%20Mario%20%231%20(USA)%20%5BRev%20A%5D.chd",
            url,
        )
        assertFalse(url.contains(" "))
        assertFalse(url.contains("#"))
    }

    @Test
    fun `resolves platform folder aliases cleanly`() {
        assertEquals("ngc", LocalRomScanner.resolvePlatformSlug("GameCube"))
        assertEquals("ngc", LocalRomScanner.resolvePlatformSlug("gc"))
        assertEquals("psx", LocalRomScanner.resolvePlatformSlug("PS1"))
        assertEquals("xbox360", LocalRomScanner.resolvePlatformSlug("x360"))
        assertEquals("snes", LocalRomScanner.resolvePlatformSlug("SFC"))
        assertEquals("switch", LocalRomScanner.resolvePlatformSlug("nsw"))
        assertEquals("dreamcast", LocalRomScanner.resolvePlatformSlug("DC"))
        assertEquals("genesis", LocalRomScanner.resolvePlatformSlug("Mega_Drive"))
    }

    @Test
    fun `reconciles matched RomM games and builds standalone LOCAL games for local-only ROMs`() {
        val existingRomm =
            listOf(
                GameEntity(
                    id = "romm_10",
                    remoteId = "10",
                    platformId = "romm_ps2",
                    platformSlug = "ps2",
                    sourceType = SourceType.ROMM.name,
                    title = "Shadow of the Colossus",
                    sortTitle = "Shadow of the Colossus",
                    fileName = "Shadow of the Colossus (USA).chd",
                    isInstalled = false,
                ),
            )
        val scanned =
            listOf(
                ScannedLocalFile(
                    platformFolder = "ps2",
                    canonicalSlug = "ps2",
                    displayName = "Shadow of the Colossus (USA).chd",
                    documentUri = "content://com.android.externalstorage.documents/tree/primary%3AROMs/document/ps2%2Fsotc.chd",
                    sizeBytes = 2_400_000_000L,
                ),
                ScannedLocalFile(
                    platformFolder = "GameCube",
                    canonicalSlug = "ngc",
                    displayName = "Metroid Prime (USA).rvz",
                    documentUri = "content://com.android.externalstorage.documents/tree/primary%3AROMs/document/ngc%2Fmp.rvz",
                    sizeBytes = 1_100_000_000L,
                ),
            )

        val plan =
            LocalRomScanner.buildReconciliationPlan(
                scannedFiles = scanned,
                existingRommGames = existingRomm,
                existingLocalGames = emptyMap(),
                now = 5000L,
            )

        assertEquals(1, plan.rommInstallUpdates.size)
        assertTrue(plan.rommInstallUpdates["romm_10"]!!.startsWith("content://"))
        assertEquals(1, plan.localGames.size)
        assertEquals(SourceType.LOCAL.name, plan.localGames.first().sourceType)
        assertEquals("ngc", plan.localGames.first().platformSlug)
        assertTrue(plan.localGames.first().isInstalled)
        assertEquals(1, plan.localPlatforms.size)
        assertEquals("Nintendo GameCube", plan.localPlatforms.first().name)
    }

    @Test
    fun `cancelling download deletes staging temp directory cleanly`() =
        runTest {
            val root = Files.createTempDirectory("odindeck_stage_test").toFile()
            try {
                val stagingParent = File(root, "download_staging").apply { mkdirs() }
                val taskDir = File(stagingParent, "task-clean-1").apply { mkdirs() }
                val partFile = File(taskDir, "rom.chd.part").apply { writeText("partial") }

                val downloadDao = mockk<DownloadTaskDao>(relaxed = true)
                coEvery { downloadDao.getById("task-clean-1") } returns
                    DownloadTaskEntity(
                        taskId = "task-clean-1",
                        gameId = "romm_1",
                        romId = 1L,
                        gameTitle = "Test",
                        platformSlug = "ps2",
                        fileName = "rom.chd",
                        downloadUrl = "http://localhost/rom.chd",
                        targetPath = File(taskDir, "rom.chd").absolutePath,
                        partFilePath = partFile.absolutePath,
                        status = DownloadStatus.DOWNLOADING.name,
                    )

                val engine =
                    RomDownloadEngine(
                        httpClient = OkHttpClient(),
                        downloadTaskDao = downloadDao,
                        gameDao = mockk(relaxed = true),
                        platformDao = mockk(relaxed = true),
                        archiveExtractor = ArchiveExtractor(),
                        multiDiscManager = MultiDiscManager(),
                        diskSpaceGuard = mockk(relaxed = true),
                        safHelper = mockk<SafDirectoryHelper>(relaxed = true),
                        themeRepository = mockk<ThemePackRepository>(relaxed = true),
                    )

                engine.cancelAndCleanup("task-clean-1")
                assertFalse(partFile.exists())
                assertFalse(taskDir.exists(), "Staging task folder should be cleaned up on cancel")
            } finally {
                root.deleteRecursively()
            }
        }
}
