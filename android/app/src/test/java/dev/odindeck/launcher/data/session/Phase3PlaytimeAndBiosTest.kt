package dev.odindeck.launcher.data.session

import android.content.Context
import android.net.Uri
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.PlatformDao
import dev.odindeck.launcher.data.db.PlatformEntity
import dev.odindeck.launcher.data.db.SaveSyncDao
import dev.odindeck.launcher.data.db.SaveSyncStateEntity
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
import dev.odindeck.launcher.data.romm.BiosFileItem
import dev.odindeck.launcher.data.romm.BiosRepository
import dev.odindeck.launcher.data.romm.RommAuthManager
import dev.odindeck.launcher.data.saves.SaveSyncEngine
import dev.odindeck.launcher.data.saves.SaveSyncOutcome
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files

class Phase3PlaytimeAndBiosTest {
    private lateinit var server: MockWebServer
    private lateinit var tempDir: File
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

    @BeforeEach
    fun setUp() {
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } returns mockk(relaxed = true)
        server = MockWebServer()
        server.start()
        tempDir = Files.createTempDirectory("odindeck_phase3_test").toFile()
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(Uri::class)
        server.shutdown()
        tempDir.deleteRecursively()
    }

    @Test
    fun `bounds session duration by ignoring bounces under 5s and capping overnight sleep at 12h`() {
        val start = 1_700_000_000_000L
        assertEquals(0L, PlaySessionTracker.computeBoundedSessionSeconds(start, start + 3_000L))
        assertEquals(1800L, PlaySessionTracker.computeBoundedSessionSeconds(start, start + 1_800_000L))
        assertEquals(43_200L, PlaySessionTracker.computeBoundedSessionSeconds(start, start + 20L * 3_600_000L))
        assertEquals(0L, PlaySessionTracker.computeBoundedSessionSeconds(start, start - 5_000L))
    }

    @Test
    fun `finalizeSession records real playtime in Room and triggers post-exit RomM save sync`() =
        runTest {
            val gameDao = mockk<GameDao>(relaxed = true)
            val saveSyncDao = mockk<SaveSyncDao>()
            val saveSyncEngine = mockk<SaveSyncEngine>()
            coEvery { saveSyncDao.getForGameSlot("romm_42", SaveSyncEngine.DEFAULT_SLOT) } returns
                SaveSyncStateEntity(
                    id = "romm_42:autosave",
                    gameId = "romm_42",
                    romId = 42L,
                    slot = "autosave",
                    emulatorId = "retroarch",
                    localFilePath = "/saves/metroid.srm",
                )
            coEvery {
                saveSyncEngine.syncGameSave(any(), any(), any(), any(), any(), any(), any(), any(), any())
            } returns SaveSyncOutcome.Uploaded(99L)

            val tracker =
                PlaySessionTracker(
                    context = mockk<Context>(relaxed = true),
                    gameDao = gameDao,
                    saveSyncDao = saveSyncDao,
                    saveSyncEngine = saveSyncEngine,
                )

            val started = 1_700_000_000_000L
            val ended = started + 900_000L
            val active =
                ActivePlaySession(
                    gameId = "romm_42",
                    remoteId = "42",
                    title = "Super Metroid",
                    platformSlug = "snes",
                    sourceType = SourceType.ROMM,
                    startedAtMs = started,
                )

            val completed = tracker.finalizeSession(active, ended, allowRoot = false, allowShizuku = false, isRaHardcoreActive = false)
            assertNotNull(completed)
            assertEquals(900L, completed!!.elapsedSeconds)
            assertTrue(completed.triggeredSaveSync)
            coVerify { gameDao.recordPlaySession("romm_42", ended, 900L) }
            coVerify {
                saveSyncEngine.syncGameSave(
                    gameId = "romm_42",
                    romId = 42L,
                    emulatorId = "retroarch",
                    localFilePath = "/saves/metroid.srm",
                    slot = "autosave",
                    allowRoot = false,
                    allowShizuku = false,
                    isRaHardcoreActive = false,
                    playSession = match { it.durationSeconds == 900L && it.romId == 42L },
                )
            }
            assertNull(tracker.finalizeSession(active, started + 2_000L, false, false, false))
        }

    @Test
    fun `fetches RomM firmware list, guards missing_from_fs, URL-encodes BIOS downloads, and handles HTTP 500`() =
        runTest {
            val biosRepo = createBiosRepository()
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    [
                      {
                        "id": 101,
                        "file_name": "scph 39001.bin",
                        "file_size_bytes": 4194304,
                        "is_verified": true,
                        "md5_hash": "abc123",
                        "missing_from_fs": false,
                        "platform_id": 7,
                        "platform_slug": "ps2"
                      },
                      {
                        "id": 102,
                        "file_name": "missing_bios.bin",
                        "file_size_bytes": 524288,
                        "is_verified": false,
                        "missing_from_fs": true,
                        "platform_id": 7,
                        "platform_slug": "ps2"
                      }
                    ]
                    """.trimIndent(),
                ),
            )

            val items = biosRepo.fetchBiosFiles().getOrThrow()
            assertEquals(2, items.size)
            val validBios = items.first { it.id == 101L }
            val missingBios = items.first { it.id == 102L }
            assertTrue(missingBios.missingOnServer)
            assertFalse(validBios.missingOnServer)

            assertTrue(biosRepo.downloadBiosFile(missingBios).isFailure)
            assertEquals(1, server.requestCount)

            server.enqueue(MockResponse().setResponseCode(200).setBody("BIOS_BINARY_BYTES"))
            assertTrue(biosRepo.downloadBiosFile(validBios).isSuccess)
            server.takeRequest()
            assertEquals("/api/firmware/101/content/scph%2039001.bin", server.takeRequest().path)

            server.enqueue(MockResponse().setResponseCode(500).setBody("File missing on disk"))
            val dl500 =
                biosRepo.downloadBiosFile(
                    BiosFileItem(
                        id = 103L,
                        fileName = "broken.bin",
                        fileSizeBytes = 1024L,
                        platformId = 7L,
                        platformSlug = "ps2",
                        platformName = "PlayStation 2",
                        isVerified = false,
                        md5Hash = null,
                        missingOnServer = false,
                    ),
                )
            assertTrue(dl500.isFailure)
            assertTrue(
                dl500
                    .exceptionOrNull()
                    ?.message
                    .orEmpty()
                    .contains("500"),
            )
        }

    private fun createBiosRepository(): BiosRepository {
        val baseUrl = server.url("/").toString().trimEnd('/')
        val secretStore = mockk<SecretStore>(relaxed = true)
        every { secretStore.get(SecretStore.KEY_ROMM_TOKEN) } returns "rmm_bios_token"

        val configDao = mockk<ServerConfigDao>(relaxed = true)
        coEvery { configDao.getByKey(RommAuthManager.CONFIG_KEY_ROMM) } returns
            ServerConfigEntity(
                key = RommAuthManager.CONFIG_KEY_ROMM,
                baseUrl = baseUrl,
                trustSelfSignedCerts = false,
                isEnabled = true,
            )
        val platformDao = mockk<PlatformDao>()
        coEvery { platformDao.getAll() } returns
            listOf(
                PlatformEntity(
                    id = "romm_7",
                    slug = "ps2",
                    fsSlug = "ps2",
                    name = "PlayStation 2",
                    abbreviation = "PS2",
                    sourceType = SourceType.ROMM.name,
                    romCount = 10,
                    installedCount = 2,
                    totalSizeBytes = 0L,
                ),
            )
        val safHelper = mockk<SafDirectoryHelper>(relaxed = true)
        every { safHelper.listChildren(any(), any()) } returns emptyList()
        every { safHelper.stagingDirForTask(any()) } answers {
            File(tempDir, firstArg<String>()).apply { mkdirs() }
        }
        every { safHelper.copyFileToSaf(any(), any(), any(), any(), any()) } returns
            Result.success("content://saf/bios/ps2/scph%2039001.bin")

        val themeRepo = mockk<ThemePackRepository>()
        every { themeRepo.observePreferences() } returns
            flowOf(
                LauncherPreferences(
                    baseBiosTreeUri = "content://com.android.externalstorage.documents/tree/primary%3ABIOS",
                    baseBiosDisplayName = "BIOS",
                    biosFlatLayout = false,
                ),
            )

        val client = OkHttpClient()
        val authManager = RommAuthManager(client, client, json, secretStore, configDao)
        return BiosRepository(authManager, configDao, platformDao, safHelper, themeRepo)
    }
}
