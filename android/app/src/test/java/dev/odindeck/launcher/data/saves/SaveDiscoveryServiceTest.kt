package dev.odindeck.launcher.data.saves

import android.content.Context
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.core.storage.DirectFileAdapter
import dev.odindeck.launcher.core.storage.RootLibsuAdapter
import dev.odindeck.launcher.core.storage.SaveStorageRouter
import dev.odindeck.launcher.core.storage.ShizukuAdapter
import dev.odindeck.launcher.data.db.EmulatorOverrideEntity
import dev.odindeck.launcher.data.db.SaveSyncDao
import dev.odindeck.launcher.data.emulator.EmulatorRegistryRepository
import dev.odindeck.launcher.data.emulator.EmulatorSpec
import dev.odindeck.launcher.data.emulator.ResolvedEmulator
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files

class SaveDiscoveryServiceTest {
    private lateinit var tempDir: File

    @BeforeEach
    fun setUp() {
        tempDir = Files.createTempDirectory("odindeck_save_discovery").toFile()
    }

    @AfterEach
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun `extractRomStem handles posix and fallback title`() {
        assertEquals(
            "Super Metroid (USA)",
            SaveDiscoveryService.extractRomStem("/storage/emulated/0/ROMs/snes/Super Metroid (USA).sfc", "Super Metroid"),
        )
        assertEquals("Chrono_Trigger", SaveDiscoveryService.extractRomStem(null, "Chrono Trigger"))
    }

    @Test
    fun `findBestSaveFileInDirectory matches exact stem over unrelated saves`() {
        val dir = File(tempDir, "saves").apply { mkdirs() }
        File(dir, "OtherGame.srm").writeBytes("other".toByteArray())
        val expected = File(dir, "Super Metroid (USA).srm").apply { writeBytes("metroid".toByteArray()) }

        val found = SaveDiscoveryService.findBestSaveFileInDirectory(dir, "Super Metroid (USA)", "Super Metroid")
        assertEquals(expected.absolutePath, found?.absolutePath)
    }

    @Test
    fun `discoverSaveForGame bootstraps SaveSyncStateEntity and exports-imports local ZIP`() =
        runTest {
            val savesDir = File(tempDir, "RetroArch/saves").apply { mkdirs() }
            val saveFile = File(savesDir, "Chrono Trigger.srm").apply { writeBytes("ORIG_SAVE_V1".toByteArray()) }
            val backupsDir = File(tempDir, "exports")

            val context =
                mockk<Context>(relaxed = true) {
                    every { filesDir } returns tempDir
                    every { getExternalFilesDir(null) } returns tempDir
                }
            val spec =
                EmulatorSpec(
                    id = "retroarch",
                    displayName = "RetroArch",
                    platformSlugs = listOf("snes"),
                    packageNames = listOf("com.retroarch"),
                    defaultSavePaths = listOf(savesDir.absolutePath),
                )
            val emulatorRegistry =
                mockk<EmulatorRegistryRepository>(relaxed = true) {
                    coEvery { resolveForGame("snes", "romm_101") } returns
                        ResolvedEmulator(
                            spec = spec,
                            installedPackage = "com.retroarch",
                            override = EmulatorOverrideEntity("game:romm_101", "retroarch"),
                        )
                }
            val saveSyncDao =
                mockk<SaveSyncDao>(relaxed = true) {
                    coEvery { getForGameSlot("romm_101", SaveSyncEngine.DEFAULT_SLOT) } returns null
                }
            val router =
                SaveStorageRouter(
                    DirectFileAdapter(),
                    mockk<RootLibsuAdapter> { every { isAvailable() } returns false },
                    mockk<ShizukuAdapter> { every { isAvailable() } returns false },
                )
            val service = SaveDiscoveryService(context, emulatorRegistry, saveSyncDao, router, SaveBackupManager())
            val game =
                GameItem(
                    id = "romm_101",
                    remoteId = "101",
                    platformId = "snes",
                    platformSlug = "snes",
                    sourceType = SourceType.ROMM,
                    title = "Chrono Trigger",
                    sortTitle = "Chrono Trigger",
                    isInstalled = true,
                    localPath = "/storage/emulated/0/ROMs/snes/Chrono Trigger.sfc",
                )

            val discovered = service.discoverSaveForGame(game)
            assertNotNull(discovered)
            assertEquals(saveFile.absolutePath, discovered?.localFilePath)
            assertTrue(discovered?.isNewlyDiscovered == true)
            coVerify(exactly = 1) { saveSyncDao.upsert(match { it.gameId == "romm_101" && it.localFilePath == saveFile.absolutePath }) }

            val exported = service.exportLocalSaveZip(game, targetDir = backupsDir).getOrThrow()
            assertTrue(exported.exists() && exported.name.endsWith(".zip"))

            saveFile.writeBytes("OVERWRITTEN_DATA".toByteArray())
            val restoredPath = service.importLocalSaveZip(game, exported).getOrThrow()
            assertEquals(saveFile.absolutePath, restoredPath)
            assertArrayEquals("ORIG_SAVE_V1".toByteArray(), saveFile.readBytes())
        }
}
