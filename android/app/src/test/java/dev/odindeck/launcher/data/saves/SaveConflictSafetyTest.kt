package dev.odindeck.launcher.data.saves

import android.content.Context
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.core.storage.DirectFileAdapter
import dev.odindeck.launcher.core.storage.RootLibsuAdapter
import dev.odindeck.launcher.core.storage.SaveStorageRouter
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.core.storage.ShizukuAdapter
import dev.odindeck.launcher.data.db.PendingPlaySessionEntity
import dev.odindeck.launcher.data.db.SaveSyncDao
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
import dev.odindeck.launcher.data.romm.PlaySessionReport
import dev.odindeck.launcher.data.romm.RommAuthManager
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files

/** Resolving a save conflict must never cost the user either copy, or claim success it didn't have. */
class SaveConflictSafetyTest {
    private lateinit var server: MockWebServer
    private lateinit var dir: File
    private val requests = mutableListOf<String>()
    private var downloadCode = 200
    private var listCode = 200
    private var saveList =
        """
        [{"id":3,"slot":"autosave","updated_at":"2026-01-01"},
         {"id":7,"slot":"autosave","updated_at":"2026-02-01"},
         {"id":9,"slot":"slot2","updated_at":"2026-03-01"}]
        """.trimIndent()
    private var uploadCodes = ArrayDeque<Int>()
    private var action = "upload"
    private var offline = false
    private var completeCode = 200
    private val reported = mutableListOf<String>()
    private val waiting = linkedMapOf<String, PendingPlaySessionEntity>()
    private val dao =
        mockk<SaveSyncDao>(relaxed = true) {
            coEvery { getPendingUploads() } returns emptyList()
            coEvery { getPendingPlaySessions() } answers { waiting.values.toList() }
            coEvery { addPendingPlaySession(any()) } answers { firstArg<PendingPlaySessionEntity>().let { waiting[it.id] = it } }
            coEvery { deletePendingPlaySessions(any()) } answers { firstArg<List<String>>().forEach { waiting.remove(it) } }
        }

    @BeforeEach
    fun setUp() {
        dir = Files.createTempDirectory("save_conflict").toFile()
        server = MockWebServer()
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    synchronized(requests) { requests += "${request.method} $path" }
                    if (path.endsWith("/complete")) reported += request.body.readUtf8()
                    val ok = MockResponse().setResponseCode(200)
                    return when {
                        offline -> MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START)
                        path.endsWith("/complete") -> MockResponse().setResponseCode(completeCode).setBody("{}")
                        path.contains("negotiate") ->
                            ok.setBody(
                                """{"session_id":"s","decisions":[{"rom_id":42,"slot":"autosave","action":"$action","save_id":7}]}""",
                            )
                        request.method == "GET" && path.startsWith("/api/saves?") ->
                            MockResponse().setResponseCode(listCode).setBody(saveList)
                        path.contains("/content") && downloadCode != 200 -> MockResponse().setResponseCode(downloadCode)
                        path.contains("/content") -> ok.setBody("SERVER_SAVE")
                        request.method == "POST" && path.contains("overwrite=") -> {
                            val code = uploadCodes.removeFirstOrNull() ?: 200
                            MockResponse().setResponseCode(code).setBody("""{"id":8,"rom_id":42,"slot":"autosave"}""")
                        }
                        else -> ok.setBody("{}")
                    }
                }
            }
        server.start()
    }

    @AfterEach
    fun tearDown() {
        server.shutdown()
        dir.deleteRecursively()
    }

    private fun engine(discovery: SaveDiscoveryService = mockk(relaxed = true)): SaveSyncEngine {
        val context = mockk<Context>()
        every { context.filesDir } returns dir
        val secrets = mockk<SecretStore>(relaxed = true)
        every { secrets.get(SecretStore.KEY_ROMM_TOKEN) } returns "t"
        val configs = mockk<ServerConfigDao>(relaxed = true)
        coEvery { configs.getByKey(RommAuthManager.CONFIG_KEY_ROMM) } returns
            ServerConfigEntity(
                key = RommAuthManager.CONFIG_KEY_ROMM,
                baseUrl = server.url("/").toString().trimEnd('/'),
                deviceId = "d",
                trustSelfSignedCerts = false,
                isEnabled = true,
            )
        val root = mockk<RootLibsuAdapter> { every { isAvailable() } returns false }
        val shizuku = mockk<ShizukuAdapter> { every { isAvailable() } returns false }
        val client = OkHttpClient()
        val json =
            Json {
                ignoreUnknownKeys = true
                isLenient = true
                coerceInputValues = true
            }
        return SaveSyncEngine(
            context,
            RommAuthManager(client, client, json, secrets, configs),
            configs,
            dao,
            SaveStorageRouter(DirectFileAdapter(), root, shizuku),
            SaveBackupManager(),
            discovery,
        )
    }

    private fun save() = File(dir, "game.srm").apply { writeBytes("LOCAL_SAVE".toByteArray()) }

    private suspend fun conflict(engine: SaveSyncEngine): SaveConflict {
        engine.syncGameSave("romm_42", 42L, "retroarch", save().absolutePath, "autosave")
        return engine.activeConflict.value!!
    }

    private fun serverCopyBackedUp() = File(dir, "save_backups").walkTopDown().any { it.isFile && it.readText() == "SERVER_SAVE" }

    private fun overwrote() = requests.any { it.contains("overwrite=true") }

    @Test
    fun `backup both saves a copy of the server save`() =
        runTest {
            action = "conflict"
            val engine = engine()
            engine.resolveConflict(conflict(engine), ConflictResolution.BACKUP_BOTH_KEEP_LOCAL)
            assertTrue(serverCopyBackedUp(), "requests: $requests")
        }

    @Test
    fun `backup both after upload 409 must not overwrite without a server backup`() =
        runTest {
            uploadCodes.add(409)
            val engine = engine()
            val outcome = engine.resolveConflict(conflict(engine), ConflictResolution.BACKUP_BOTH_KEEP_LOCAL)
            assertTrue(outcome is SaveSyncOutcome.Uploaded, "outcome: $outcome")
            assertTrue(serverCopyBackedUp(), "requests: $requests")
            assertTrue(requests.any { it.contains("/api/saves/7/content") }, "newest save in the slot; requests: $requests")
            assertNull(engine.activeConflict.value)
        }

    @Test
    fun `backup both must not overwrite when the server save cannot be found`() =
        runTest {
            uploadCodes.add(409)
            listCode = 500
            val engine = engine()
            val outcome = engine.resolveConflict(conflict(engine), ConflictResolution.BACKUP_BOTH_KEEP_LOCAL)
            assertTrue(outcome is SaveSyncOutcome.Failed, "outcome: $outcome")
            assertTrue(!overwrote(), "requests: $requests")
            assertNotNull(engine.activeConflict.value)
        }

    @Test
    fun `postponing a conflict changes neither save`() =
        runTest {
            action = "conflict"
            val engine = engine()
            conflict(engine)
            engine.postponeConflict()
            assertNull(engine.activeConflict.value)
            assertTrue(!overwrote(), "requests: $requests")
            assertEquals("LOCAL_SAVE", File(dir, "game.srm").readText())
        }

    @Test
    fun `backup both must not overwrite when the server copy cannot be downloaded`() =
        runTest {
            action = "conflict"
            downloadCode = 500
            val engine = engine()
            engine.resolveConflict(conflict(engine), ConflictResolution.BACKUP_BOTH_KEEP_LOCAL)
            assertTrue(!overwrote(), "server save overwritten although its backup failed; requests: $requests")
        }

    @Test
    fun `use server must work after upload 409`() =
        runTest {
            uploadCodes.add(409)
            val engine = engine()
            val outcome = engine.resolveConflict(conflict(engine), ConflictResolution.USE_SERVER)
            assertTrue(outcome is SaveSyncOutcome.Downloaded, "outcome: $outcome")
        }

    @Test
    fun `failed resolution keeps the conflict open`() =
        runTest {
            action = "conflict"
            uploadCodes.add(500)
            val engine = engine()
            val outcome = engine.resolveConflict(conflict(engine), ConflictResolution.KEEP_LOCAL)
            assertTrue(outcome is SaveSyncOutcome.Failed, "outcome: $outcome")
            assertNotNull(engine.activeConflict.value, "conflict dismissed although resolving it failed")
        }

    @Test
    fun `an upload the server could not take right now is queued`() =
        runTest {
            for (code in listOf(500, 503, 429)) {
                uploadCodes.add(code)
                val outcome = engine().syncGameSave("romm_42", 42L, "retroarch", save().absolutePath, "autosave")
                assertTrue(outcome is SaveSyncOutcome.QueuedOffline, "HTTP $code: $outcome")
            }
        }

    @Test
    fun `an upload the server refuses is reported instead of queued`() =
        runTest {
            uploadCodes.add(403)
            val outcome = engine().syncGameSave("romm_42", 42L, "retroarch", save().absolutePath, "autosave")
            assertTrue(outcome is SaveSyncOutcome.Failed, "outcome: $outcome")
        }

    private suspend fun play(
        engine: SaveSyncEngine,
        startedAt: String,
    ) = engine.syncGameSave(
        "romm_42",
        42L,
        "retroarch",
        save().absolutePath,
        playSession = PlaySessionReport(42L, startedAt, "end", 60L),
    )

    @Test
    fun `play time without a connection is kept and sent with the next sync`() =
        runTest {
            val engine = engine()
            offline = true
            assertTrue(play(engine, "day1") is SaveSyncOutcome.QueuedOffline)
            assertEquals(1, waiting.size)

            offline = false
            play(engine, "day2")
            assertTrue("day1" in reported.last() && "day2" in reported.last(), "reported: $reported")
            assertTrue(waiting.isEmpty())
        }

    @Test
    fun `play time waits when only the last step of a sync fails`() =
        runTest {
            completeCode = 503
            val engine = engine()
            assertTrue(play(engine, "day1") is SaveSyncOutcome.Uploaded)
            assertEquals(1, waiting.size)

            completeCode = 200
            engine.flushPendingUploads()
            assertTrue("day1" in reported.last(), "reported: $reported")
            assertTrue(waiting.isEmpty())
        }

    @Test
    fun `play time of a game without a save is sent too`() =
        runTest {
            val game =
                mockk<GameItem>(relaxed = true) {
                    every { sourceType } returns SourceType.ROMM
                    every { remoteId } returns "77"
                }
            val engine = engine(mockk { coEvery { discoverSaveForGame(any(), any(), any()) } returns null })
            coEvery { dao.getForGameSlot(any(), any()) } returns null
            val outcome =
                engine.bootstrapAndSyncGame(game, SyncDirection.PUSH_POST_EXIT, playSession = PlaySessionReport(77L, "day1", "end", 60L))
            assertTrue(outcome is SaveSyncOutcome.Failed)
            engine.flushPendingUploads()
            assertTrue("\"rom_id\":77" in reported.last(), "reported: $reported")
            assertTrue(waiting.isEmpty())
        }
}
