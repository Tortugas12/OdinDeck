package dev.odindeck.launcher.data.download

import android.net.Uri
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.storage.DiskSpaceGuard
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.GameEntity
import dev.odindeck.launcher.data.session.GameLaunchCoordinator
import dev.odindeck.launcher.data.session.LaunchActionResult
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** Emulators can't read the app's private storage, so downloads must end up in the ROM folder. */
class PrivateRomMoverTest {
    @TempDir
    lateinit var root: File

    private val table = mutableMapOf<String, GameEntity>()
    private val prefs = MutableStateFlow(LauncherPreferences())
    private val queue = mockk<DownloadQueueManager>(relaxed = true)
    private var enoughSpace = true

    private val saf by lazy {
        mockk<SafDirectoryHelper> {
            every { stagingRoot() } returns File(root, "download_staging")
            every { copyFileToSaf(any(), any(), any(), any(), any()) } answers
                { Result.success("content://roms/${secondArg<String>()}/${thirdArg<File>().name}") }
            every { copyDirectoryToSaf(any(), any(), any(), any(), any()) } answers
                { Result.success("content://roms/${secondArg<String>()}/${thirdArg<String>()}/${lastArg<String>()}") }
        }
    }
    private val dao =
        mockk<GameDao> {
            coEvery { getById(any()) } answers { table[firstArg()] }
            coEvery { getInstalledUnder(any()) } answers
                { table.values.filter { it.isInstalled && it.localPath.orEmpty().startsWith(firstArg<String>()) } }
            coEvery { updateInstallState(any(), any(), any(), any()) } answers {
                val id = firstArg<String>()
                table[id] = table.getValue(id).copy(isInstalled = secondArg(), localPath = thirdArg())
            }
        }
    private val mover by lazy {
        val guard =
            mockk<DiskSpaceGuard> {
                every { checkSpaceForSafTree(any(), any(), any(), any()) } answers
                    { DiskSpaceGuard.StorageCheck(0L, 0L, enoughSpace) }
            }
        val themes = mockk<ThemePackRepository> { every { observePreferences() } returns prefs }
        PrivateRomMover(dao, saf, guard, themes)
    }

    @BeforeEach
    fun setUp() {
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } returns mockk(relaxed = true)
    }

    @AfterEach
    fun tearDown() = unmockkStatic(Uri::class)

    @Test
    fun `choosing a folder moves private games there and leaves the others alone`() =
        runBlocking {
            val single = privateGame("single", "single.sfc")
            privateGame("discs", "Discs/Disc 1.chd", "Discs/Disc 2.chd", "Discs/Discs.m3u", primary = "Discs/Discs.m3u")
            table["shared"] = game("shared").copy(isInstalled = true, localPath = "content://roms/snes/shared.sfc")
            prefs.value = LauncherPreferences(baseRomTreeUri = "content://roms")

            assertEquals(PrivateRomMover.Summary(moved = 2, failed = 0), mover.moveAll())

            assertEquals("content://roms/snes/single.sfc", table.getValue("single").localPath)
            assertEquals("content://roms/snes/Discs/Discs.m3u", table.getValue("discs").localPath)
            assertEquals("content://roms/snes/shared.sfc", table.getValue("shared").localPath)
            assertFalse(single.exists())
        }

    @Test
    fun `a game that can't be moved keeps its file and stays installed`() =
        runBlocking {
            val file = privateGame("big", "big.iso")
            prefs.value = LauncherPreferences(baseRomTreeUri = "content://roms")
            enoughSpace = false

            assertEquals(PrivateRomMover.Summary(moved = 0, failed = 1), mover.moveAll())

            assertTrue(file.exists())
            assertEquals(file.absolutePath, table.getValue("big").localPath)
        }

    @Test
    fun `without a folder both Download and Play ask for one`() =
        runBlocking {
            table["new"] = game("new")
            privateGame("old", "old.sfc")

            assertEquals(LaunchActionResult.NeedsRomFolder, coordinator().launchGame(item("new")))
            assertEquals(LaunchActionResult.NeedsRomFolder, coordinator().launchGame(item("old")))
            coVerify(exactly = 0) { queue.enqueueRomDownload(any(), any()) }
        }

    @Test
    fun `Play moves a private game before it starts the emulator`() =
        runBlocking {
            privateGame("old", "old.sfc")
            prefs.value = LauncherPreferences(baseRomTreeUri = "content://roms")

            assertTrue(coordinator().launchGame(item("old")) is LaunchActionResult.LaunchIntent)
            assertEquals("content://roms/snes/old.sfc", table.getValue("old").localPath)
        }

    private fun item(id: String): GameItem = table.getValue(id).toDomain()

    private fun coordinator() =
        GameLaunchCoordinator(
            gameDao = dao,
            serverConfigDao = mockk(relaxed = true),
            downloadQueueManager = queue,
            artemisLauncher = mockk(relaxed = true),
            apolloClient = mockk(relaxed = true),
            playniteClient = mockk(relaxed = true),
            wolSender = mockk(relaxed = true),
            emulatorRegistry =
                mockk {
                    coEvery { resolveForGame(any(), any()) } returns
                        mockk(relaxed = true) { every { isInstalled } returns true }
                },
            emulatorIntentBuilder =
                mockk {
                    every { buildLaunchIntent(any(), match<String> { it.startsWith("content://") }, any(), any()) } returns
                        mockk(relaxed = true)
                },
            saveSyncEngine = mockk(relaxed = true),
            privateRomMover = mover,
        )

    private fun privateGame(
        id: String,
        vararg files: String,
        primary: String = files.first(),
    ): File {
        val taskDir = File(root, "download_staging/task-$id")
        files.forEach { File(taskDir, it).apply { parentFile?.mkdirs() }.writeText("rom") }
        val file = File(taskDir, primary)
        table[id] = game(id).copy(isInstalled = true, localPath = file.absolutePath)
        return file
    }

    private fun game(id: String) =
        GameEntity(
            id = id,
            remoteId = "1",
            platformId = "p",
            platformSlug = "snes",
            sourceType = "ROMM",
            title = id,
            sortTitle = id,
        )
}
