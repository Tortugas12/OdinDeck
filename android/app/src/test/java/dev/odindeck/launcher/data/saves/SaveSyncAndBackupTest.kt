package dev.odindeck.launcher.data.saves

import android.content.Context
import dev.odindeck.launcher.core.storage.DirectFileAdapter
import dev.odindeck.launcher.core.storage.RootLibsuAdapter
import dev.odindeck.launcher.core.storage.SaveStorageRouter
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.core.storage.ShizukuAdapter
import dev.odindeck.launcher.data.db.SaveSyncDao
import dev.odindeck.launcher.data.db.SaveSyncStateEntity
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
import dev.odindeck.launcher.data.romm.RommAuthManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files

class SaveSyncAndBackupTest {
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
        server = MockWebServer()
        server.start()
        tempDir = Files.createTempDirectory("odindeck_save_test").toFile()
    }

    @AfterEach
    fun tearDown() {
        server.shutdown()
        tempDir.deleteRecursively()
    }

    @Test
    fun `keeps strictly latest 3 rolling save snapshots`() {
        val manager = SaveBackupManager()
        val root = File(tempDir, "backups")
        for (i in 1..5) {
            manager.createRollingBackup(
                backupsRootDir = root,
                romId = 77L,
                fileName = "zelda.srm",
                bytes = "snapshot-$i".toByteArray(),
                timestampMs = 1000L * i,
                maxSnapshots = 3,
            )
        }
        val snapshots = manager.listSnapshots(root, 77L)
        assertEquals(3, snapshots.size)
        assertEquals(listOf("5000", "4000", "3000"), snapshots.map { it.name })
    }

    @Test
    fun `handles HTTP 409 conflict without losing local save and creates backup`() =
        runTest {
            val saveFile = File(tempDir, "metroid.srm").apply { writeBytes("LOCAL_SAVE_DATA".toByteArray()) }
            val context = mockk<Context>()
            every { context.filesDir } returns tempDir

            val secretStore = mockk<SecretStore>(relaxed = true)
            every { secretStore.get(SecretStore.KEY_ROMM_TOKEN) } returns "rmm_token"

            val baseUrl = server.url("/").toString().trimEnd('/')
            val serverConfigDao = mockk<ServerConfigDao>(relaxed = true)
            coEvery { serverConfigDao.getByKey(RommAuthManager.CONFIG_KEY_ROMM) } returns
                ServerConfigEntity(
                    key = RommAuthManager.CONFIG_KEY_ROMM,
                    baseUrl = baseUrl,
                    deviceId = "dev-uuid-1",
                    trustSelfSignedCerts = false,
                    isEnabled = true,
                )
            val saveSyncDao = mockk<SaveSyncDao>(relaxed = true)
            val rootAdapter = mockk<RootLibsuAdapter> { every { isAvailable() } returns false }
            val shizukuAdapter = mockk<ShizukuAdapter> { every { isAvailable() } returns false }
            val router = SaveStorageRouter(DirectFileAdapter(), rootAdapter, shizukuAdapter)
            val client = OkHttpClient()
            val authManager = RommAuthManager(client, client, json, secretStore, serverConfigDao)
            val backupManager = SaveBackupManager()
            val engine =
                SaveSyncEngine(
                    context,
                    authManager,
                    serverConfigDao,
                    saveSyncDao,
                    router,
                    backupManager,
                    mockk(relaxed = true),
                )

            // 1. Negotiate says upload
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"session_id":"sess-1","decisions":[{"rom_id":42,"slot":"autosave","action":"upload"}]}""",
                ),
            )
            // 2. Upload returns 409 Conflict
            server.enqueue(MockResponse().setResponseCode(409).setBody("""{"detail":"conflict"}"""))
            // 3. Complete session
            server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))

            val outcome =
                engine.syncGameSave(
                    gameId = "romm_42",
                    romId = 42L,
                    emulatorId = "retroarch",
                    localFilePath = saveFile.absolutePath,
                    slot = "autosave",
                )

            assertTrue(outcome is SaveSyncOutcome.ConflictDetected)
            assertEquals("LOCAL_SAVE_DATA", saveFile.readText())
            assertEquals(1, backupManager.listSnapshots(File(tempDir, "save_backups"), 42L).size)
            assertTrue(engine.activeConflict.value != null)
        }

    @Test
    fun `flushes pending offline save queue once server becomes reachable`() =
        runTest {
            val saveFile = File(tempDir, "chrono.srm").apply { writeBytes("OFFLINE_PROGRESS".toByteArray()) }
            val context = mockk<Context>()
            every { context.filesDir } returns tempDir

            val secretStore = mockk<SecretStore>(relaxed = true)
            every { secretStore.get(SecretStore.KEY_ROMM_TOKEN) } returns "rmm_token"

            val baseUrl = server.url("/").toString().trimEnd('/')
            val serverConfigDao = mockk<ServerConfigDao>(relaxed = true)
            coEvery { serverConfigDao.getByKey(RommAuthManager.CONFIG_KEY_ROMM) } returns
                ServerConfigEntity(
                    key = RommAuthManager.CONFIG_KEY_ROMM,
                    baseUrl = baseUrl,
                    deviceId = "dev-uuid-1",
                    trustSelfSignedCerts = false,
                    isEnabled = true,
                )
            val saveSyncDao = mockk<SaveSyncDao>(relaxed = true)
            coEvery { saveSyncDao.getPendingUploads() } returns
                listOf(
                    SaveSyncStateEntity(
                        id = "romm_55:autosave",
                        gameId = "romm_55",
                        romId = 55L,
                        slot = "autosave",
                        emulatorId = "retroarch",
                        localFilePath = saveFile.absolutePath,
                        pendingUpload = true,
                    ),
                )

            val rootAdapter = mockk<RootLibsuAdapter> { every { isAvailable() } returns false }
            val shizukuAdapter = mockk<ShizukuAdapter> { every { isAvailable() } returns false }
            val router = SaveStorageRouter(DirectFileAdapter(), rootAdapter, shizukuAdapter)
            val client = OkHttpClient()
            val authManager = RommAuthManager(client, client, json, secretStore, serverConfigDao)
            val engine =
                SaveSyncEngine(
                    context,
                    authManager,
                    serverConfigDao,
                    saveSyncDao,
                    router,
                    SaveBackupManager(),
                    mockk(relaxed = true),
                )

            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"session_id":"sess-2","decisions":[{"rom_id":55,"slot":"autosave","action":"upload"}]}""",
                ),
            )
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"id":9001,"rom_id":55,"slot":"autosave","file_size_bytes":16}""",
                ),
            )
            server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))

            val flushed = engine.flushPendingUploads()
            assertEquals(1, flushed)
            coVerify { saveSyncDao.upsert(match { it.gameId == "romm_55" && !it.pendingUpload && it.remoteSaveId == 9001L }) }
        }
}
