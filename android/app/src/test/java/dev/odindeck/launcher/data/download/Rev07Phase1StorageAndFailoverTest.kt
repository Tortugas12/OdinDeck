package dev.odindeck.launcher.data.download

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.core.storage.DirectFileAdapter
import dev.odindeck.launcher.core.storage.DiskSpaceGuard
import dev.odindeck.launcher.core.storage.RootLibsuAdapter
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.core.storage.SafEntry
import dev.odindeck.launcher.core.storage.SaveStorageRouter
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.core.storage.ShizukuAdapter
import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.db.DownloadTaskDao
import dev.odindeck.launcher.data.db.DownloadTaskEntity
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.GameEntity
import dev.odindeck.launcher.data.db.PlatformDao
import dev.odindeck.launcher.data.db.SaveSyncDao
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
import dev.odindeck.launcher.data.romm.BiosRepository
import dev.odindeck.launcher.data.romm.MultiDiscManager
import dev.odindeck.launcher.data.romm.RommAuthManager
import dev.odindeck.launcher.data.romm.RommSyncRepository
import dev.odindeck.launcher.data.saves.SaveBackupManager
import dev.odindeck.launcher.data.saves.SaveSyncEngine
import dev.odindeck.launcher.data.saves.SaveSyncOutcome
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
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
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class Rev07Phase1StorageAndFailoverTest {
    private lateinit var tailscaleServer: MockWebServer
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
        every { Uri.parse(any()) } answers {
            val raw = firstArg<String>()
            mockk<Uri>(relaxed = true) {
                every { this@mockk.toString() } returns raw
            }
        }
        tailscaleServer = MockWebServer()
        tailscaleServer.start()
        tempDir = Files.createTempDirectory("odindeck_rev07_p1").toFile()
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(Uri::class)
        tailscaleServer.shutdown()
        tempDir.deleteRecursively()
    }

    @Test
    fun `DiskSpaceGuard headroom math enforces 1_15x direct, 2_15x archive, and 64MB minimum floor`() {
        val oneGb = 1_000_000_000L
        val directPass = DiskSpaceGuard.checkSpaceForAvailableBytes(1_200_000_000L, oneGb, willExtractArchive = false)
        assertTrue(directPass.hasEnoughSpace)
        assertEquals(1_150_000_000L, directPass.requiredBytes)

        val archiveFail = DiskSpaceGuard.checkSpaceForAvailableBytes(2_000_000_000L, oneGb, willExtractArchive = true)
        assertFalse(archiveFail.hasEnoughSpace)
        assertEquals(2_150_000_000L, archiveFail.requiredBytes)

        val floorCheck = DiskSpaceGuard.checkSpaceForAvailableBytes(32L * 1024L * 1024L, 1_024L, willExtractArchive = false)
        assertFalse(floorCheck.hasEnoughSpace)
        assertEquals(64L * 1024L * 1024L, floorCheck.requiredBytes)
    }

    @Test
    fun `SafDirectoryHelper reuses existing alias folder gc when ngc is requested`() {
        val gcDir =
            SafEntry(
                documentId = "ABCD-1234:ROMs/gc",
                uri = "content://saf/tree/gc",
                name = "gc",
                mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                sizeBytes = 0L,
                lastModifiedMs = 0L,
            )
        val ps2Dir =
            SafEntry(
                documentId = "ABCD-1234:ROMs/ps2",
                uri = "content://saf/tree/ps2",
                name = "ps2",
                mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                sizeBytes = 0L,
                lastModifiedMs = 0L,
            )

        val matched = SafDirectoryHelper.resolveMatchingSubfolder(listOf(ps2Dir, gcDir), "ngc")
        assertNotNull(matched)
        assertEquals("gc", matched!!.name)
        assertEquals("ABCD-1234:ROMs/gc", matched.documentId)
    }

    @Test
    fun `RomDownloadEngine streams non-archive ROM directly to SAF without touching internal staging`() =
        runTest {
            tailscaleServer.enqueue(MockResponse().setResponseCode(200).setBody("DIRECT_SAF_ISO_PAYLOAD"))
            val downloadDao = mockk<DownloadTaskDao>(relaxed = true)
            val gameDao = mockk<GameDao>(relaxed = true)
            val platformDao = mockk<PlatformDao>(relaxed = true)
            val spaceGuard = mockk<DiskSpaceGuard>()
            every { spaceGuard.checkSpaceForSafTree(any(), any(), false, any()) } returns
                DiskSpaceGuard.StorageCheck(500_000_000_000L, 64L * 1024L * 1024L, true)

            val capturedBytes = ByteArrayOutputStream()
            val safHelper = mockk<SafDirectoryHelper>(relaxed = true)
            val docUri = "content://com.android.externalstorage.documents/tree/SD%3AROMs/document/SD%3AROMs%2Fgc%2Fmetroid.rvz"
            every { safHelper.findOrCreateCanonicalSubfolder(any(), "ngc", null) } returns "SD:ROMs/gc"
            every { safHelper.openOrCreateChildDocument(any(), "SD:ROMs/gc", "metroid.rvz", any(), true) } returns
                SafEntry("SD:ROMs/gc/metroid.rvz", docUri, "metroid.rvz", "application/octet-stream", 0L, 0L)
            every { safHelper.openOutputStream(any(), "w") } returns capturedBytes

            val themeRepo = mockk<ThemePackRepository>()
            every { themeRepo.observePreferences() } returns
                flowOf(LauncherPreferences(baseRomTreeUri = "content://com.android.externalstorage.documents/tree/SD%3AROMs"))

            val stagingDir = File(tempDir, "download_staging/task-saf-direct")
            val partFile = File(stagingDir, "metroid.rvz.part")
            val targetFile = File(stagingDir, "metroid.rvz")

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

            val task =
                DownloadTaskEntity(
                    taskId = "task-saf-direct",
                    gameId = "romm_50",
                    romId = 50L,
                    gameTitle = "Metroid Prime",
                    platformSlug = "ngc",
                    fileName = "metroid.rvz",
                    downloadUrl = tailscaleServer.url("/api/roms/50/content/metroid.rvz").toString(),
                    targetPath = targetFile.absolutePath,
                    partFilePath = partFile.absolutePath,
                    totalBytes = 22L,
                    status = DownloadStatus.QUEUED.name,
                    extractArchive = false,
                )

            val result = engine.executeTask(task, "Bearer rmm_token")
            assertTrue(result.isSuccess)
            assertEquals("DIRECT_SAF_ISO_PAYLOAD", capturedBytes.toString(Charsets.UTF_8))
            assertFalse(stagingDir.exists(), "Direct-to-SAF download must not create internal staging directory")
            assertFalse(partFile.exists())
            coVerify { gameDao.updateInstallState("romm_50", true, docUri, any()) }
        }

    @Test
    fun `RomDownloadEngine copies all extracted multi-disc files via copyDirectoryToSaf and cleans up staging`() =
        runTest {
            val zipBytes = ByteArrayOutputStream()
            ZipOutputStream(zipBytes).use { zos ->
                zos.putNextEntry(ZipEntry("Final Fantasy VII (Disc 1).chd"))
                zos.write("DISC_1_DATA".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("Final Fantasy VII (Disc 2).chd"))
                zos.write("DISC_2_DATA".toByteArray())
                zos.closeEntry()
            }
            tailscaleServer.enqueue(
                MockResponse().setResponseCode(200).setBody(okio.Buffer().write(zipBytes.toByteArray())),
            )

            val downloadDao = mockk<DownloadTaskDao>(relaxed = true)
            val gameDao = mockk<GameDao>(relaxed = true)
            val platformDao = mockk<PlatformDao>(relaxed = true)
            val spaceGuard = mockk<DiskSpaceGuard>()
            every { spaceGuard.checkSpace(any(), any(), true) } returns DiskSpaceGuard.StorageCheck(50_000_000_000L, 1_000L, true)
            every { spaceGuard.checkSpaceForSafTree(any(), any(), true, any()) } returns
                DiskSpaceGuard.StorageCheck(500_000_000_000L, 1_000L, true)

            val m3uUri = "content://saf/psx/ff7/Final%20Fantasy%20VII.m3u"
            val safHelper = mockk<SafDirectoryHelper>(relaxed = true)
            val copiedDirSlot = slot<File>()
            every {
                safHelper.copyDirectoryToSaf(any(), "psx", "ff7", capture(copiedDirSlot), match { it.endsWith(".m3u") })
            } answers {
                val files =
                    copiedDirSlot.captured
                        .walkTopDown()
                        .filter { it.isFile }
                        .map { it.name }
                        .toSet()
                assertTrue(files.any { it.contains("Disc 1") })
                assertTrue(files.any { it.contains("Disc 2") })
                assertTrue(files.any { it.endsWith(".m3u") })
                Result.success(m3uUri)
            }

            val themeRepo = mockk<ThemePackRepository>()
            every { themeRepo.observePreferences() } returns
                flowOf(LauncherPreferences(baseRomTreeUri = "content://com.android.externalstorage.documents/tree/SD%3AROMs"))

            val stagingParent = File(tempDir, "download_staging")
            val taskStageDir = File(stagingParent, "task-multi")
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

            val task =
                DownloadTaskEntity(
                    taskId = "task-multi",
                    gameId = "romm_77",
                    romId = 77L,
                    gameTitle = "Final Fantasy VII",
                    platformSlug = "psx",
                    fileName = "ff7.zip",
                    downloadUrl = tailscaleServer.url("/api/roms/77/content/ff7.zip").toString(),
                    targetPath = File(taskStageDir, "ff7.zip").absolutePath,
                    partFilePath = File(taskStageDir, "ff7.zip.part").absolutePath,
                    totalBytes = zipBytes.size().toLong(),
                    status = DownloadStatus.QUEUED.name,
                    extractArchive = true,
                )

            val result = engine.executeTask(task, "Bearer rmm_token")
            assertTrue(result.isSuccess)
            verify(exactly = 1) { safHelper.copyDirectoryToSaf(any(), "psx", "ff7", any(), any()) }
            assertFalse(taskStageDir.exists(), "Staging directory must be cleaned up in finally after SAF commit")
            coVerify { gameDao.updateInstallState("romm_77", true, m3uUri, any()) }
        }

    @Test
    fun `RommSyncRepository reconciles ROM in SAF baseRomTreeUri under alias folder gc`() =
        runTest {
            val baseUrl = tailscaleServer.url("/").toString().trimEnd('/')
            tailscaleServer.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """[{"id": 5, "slug": "ngc", "fs_slug": "ngc", "name": "GameCube", "rom_count": 1}]""",
                ),
            )
            tailscaleServer.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "items": [
                        {
                          "id": 501,
                          "platform_id": 5,
                          "name": "Wind Waker",
                          "fs_name": "Wind Waker (USA).rvz",
                          "fs_size_bytes": 1200
                        }
                      ],
                      "total": 1
                    }
                    """.trimIndent(),
                ),
            )

            val secretStore = mockk<SecretStore>(relaxed = true)
            every { secretStore.get(SecretStore.KEY_ROMM_TOKEN) } returns "rmm_token"
            val configDao = mockk<ServerConfigDao>(relaxed = true)
            coEvery { configDao.getByKey(RommAuthManager.CONFIG_KEY_ROMM) } returns
                ServerConfigEntity(
                    key = RommAuthManager.CONFIG_KEY_ROMM,
                    baseUrl = baseUrl,
                    trustSelfSignedCerts = false,
                    isEnabled = true,
                )

            val gcUri = "content://saf/SD/gc/Wind%20Waker%20(USA).rvz"
            val safHelper = mockk<SafDirectoryHelper>(relaxed = true)
            every { safHelper.readChildren(any(), null) } returns
                listOf(SafEntry("SD:ROMs/gc", "content://saf/SD/gc", "gc", DocumentsContract.Document.MIME_TYPE_DIR, 0L, 0L))
            every { safHelper.listChildren(any(), "SD:ROMs/gc") } returns
                listOf(SafEntry("SD:ROMs/gc/ww.rvz", gcUri, "Wind Waker (USA).rvz", "application/octet-stream", 1200L, 0L))

            val themeRepo = mockk<ThemePackRepository>()
            every { themeRepo.observePreferences() } returns
                flowOf(LauncherPreferences(baseRomTreeUri = "content://com.android.externalstorage.documents/tree/SD%3AROMs"))

            val gameDao = mockk<GameDao>(relaxed = true)
            val savedGames = slot<List<GameEntity>>()
            coEvery { gameDao.getBySourceType(SourceType.ROMM.name) } returns emptyList()
            coEvery { gameDao.upsertAll(capture(savedGames)) } returns Unit
            coEvery { gameDao.saveListing(any(), any(), any(), any()) } coAnswers { callOriginal() }
            val platformDao = mockk<PlatformDao>(relaxed = true)
            coEvery { platformDao.getAll() } returns emptyList()

            val context = mockk<Context>(relaxed = true)
            every { context.filesDir } returns tempDir
            val client = OkHttpClient()
            val authManager = RommAuthManager(client, client, json, secretStore, configDao)

            val repo =
                RommSyncRepository(
                    context = context,
                    authManager = authManager,
                    multiDiscManager = MultiDiscManager(),
                    safHelper = safHelper,
                    platformDao = platformDao,
                    gameDao = gameDao,
                    serverConfigDao = configDao,
                    themeRepository = themeRepo,
                )

            val summary = repo.syncFullCatalog().getOrThrow()
            assertEquals(1, summary.installedCount)
            assertEquals(1, savedGames.captured.size)
            assertTrue(savedGames.captured.first().isInstalled)
            assertEquals(gcUri, savedGames.captured.first().localPath)
        }

    @Test
    fun `BiosRepository fails over from unreachable LAN endpoint to Tailscale endpoint`() =
        runTest {
            val tsUrl = tailscaleServer.url("/").toString().trimEnd('/')
            tailscaleServer.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    [
                      {
                        "id": 9,
                        "file_name": "scph1001.bin",
                        "file_size_bytes": 524288,
                        "is_verified": true,
                        "missing_from_fs": false,
                        "platform_id": 1,
                        "platform_slug": "psx"
                      }
                    ]
                    """.trimIndent(),
                ),
            )
            val config =
                ServerConfigEntity(
                    key = RommAuthManager.CONFIG_KEY_ROMM,
                    baseUrl = "http://127.0.0.1:1",
                    trustSelfSignedCerts = false,
                    isEnabled = true,
                )
            val configDao = mockk<ServerConfigDao>(relaxed = true)
            coEvery { configDao.getByKey(RommAuthManager.CONFIG_KEY_ROMM) } returns config
            val platformDao = mockk<PlatformDao>(relaxed = true)
            coEvery { platformDao.getAll() } returns emptyList()

            val client = OkHttpClient()
            val secretStore = mockk<SecretStore>(relaxed = true)
            every { secretStore.get(SecretStore.KEY_ROMM_TOKEN) } returns "rmm_token"
            val realAuth = RommAuthManager(client, client, json, secretStore, configDao)
            val authManager = mockk<RommAuthManager>()
            every { authManager.getStoredToken() } returns "rmm_token"
            every { authManager.buildBearerHeader("rmm_token") } returns "Bearer rmm_token"
            coEvery { authManager.resolveCandidateBaseUrls(config) } returns listOf("http://127.0.0.1:1", tsUrl)
            every { authManager.createService(any(), any()) } answers {
                realAuth.createService(firstArg(), secondArg())
            }

            val themeRepo = mockk<ThemePackRepository>()
            every { themeRepo.observePreferences() } returns flowOf(LauncherPreferences())

            val biosRepo = BiosRepository(authManager, configDao, platformDao, mockk(relaxed = true), themeRepo)
            val result = biosRepo.fetchBiosFiles()
            assertTrue(result.isSuccess)
            assertEquals(1, result.getOrThrow().size)
            assertEquals("scph1001.bin", result.getOrThrow().first().fileName)
        }

    @Test
    fun `SaveSyncEngine fails over from unreachable LAN endpoint to Tailscale endpoint`() =
        runTest {
            val saveFile = File(tempDir, "zelda.srm").apply { writeBytes("SAVE_BYTES".toByteArray()) }
            val tsUrl = tailscaleServer.url("/").toString().trimEnd('/')
            tailscaleServer.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"session_id":"ts-sess-1","decisions":[{"rom_id":42,"slot":"autosave","action":"up_to_date"}]}""",
                ),
            )
            tailscaleServer.enqueue(MockResponse().setResponseCode(200).setBody("{}"))

            val config =
                ServerConfigEntity(
                    key = RommAuthManager.CONFIG_KEY_ROMM,
                    baseUrl = "http://127.0.0.1:1",
                    deviceId = "dev-1",
                    trustSelfSignedCerts = false,
                    isEnabled = true,
                )
            val configDao = mockk<ServerConfigDao>(relaxed = true)
            coEvery { configDao.getByKey(RommAuthManager.CONFIG_KEY_ROMM) } returns config
            val saveSyncDao = mockk<SaveSyncDao>(relaxed = true)
            val context = mockk<Context>()
            every { context.filesDir } returns tempDir

            val client = OkHttpClient()
            val secretStore = mockk<SecretStore>(relaxed = true)
            val realAuth = RommAuthManager(client, client, json, secretStore, configDao)
            val authManager = mockk<RommAuthManager>()
            every { authManager.getStoredToken() } returns "rmm_token"
            every { authManager.buildBearerHeader("rmm_token") } returns "Bearer rmm_token"
            coEvery { authManager.resolveCandidateBaseUrls(config) } returns listOf("http://127.0.0.1:1", tsUrl)
            every { authManager.createService(any(), any()) } answers {
                realAuth.createService(firstArg(), secondArg())
            }

            val router =
                SaveStorageRouter(
                    DirectFileAdapter(),
                    mockk<RootLibsuAdapter> { every { isAvailable() } returns false },
                    mockk<ShizukuAdapter> { every { isAvailable() } returns false },
                )
            val engine =
                SaveSyncEngine(
                    context,
                    authManager,
                    configDao,
                    saveSyncDao,
                    router,
                    SaveBackupManager(),
                    mockk(relaxed = true),
                )
            val outcome = engine.syncGameSave("romm_42", 42L, "retroarch", saveFile.absolutePath)
            assertEquals(SaveSyncOutcome.UpToDate, outcome)
        }
}
