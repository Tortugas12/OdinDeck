package dev.odindeck.launcher.data.romm

import android.content.Context
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.GameEntity
import dev.odindeck.launcher.data.db.PlatformDao
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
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
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files

/** A sync that fails, or overlaps with something the user does, must never cost them library data. */
class RommSyncDataSafetyTest {
    private lateinit var server: MockWebServer
    private lateinit var dir: File
    private val table = mutableMapOf<String, GameEntity>()
    private var romsCode = 200
    private var platformsBody = """[{"id":5,"slug":"ngc","fs_slug":"ngc","name":"GameCube","rom_count":1}]"""
    private var romsBody =
        """{"items":[{"id":501,"platform_id":5,"name":"Game","fs_name":"Game.rvz","fs_size_bytes":12}],"total":1}"""
    private var platformWrites = 0
    private var duringFetch: () -> Unit = {}

    @BeforeEach
    fun setUp() {
        dir = Files.createTempDirectory("romm_sync").toFile()
        server = MockWebServer()
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    return when {
                        path.contains("/api/platforms") -> MockResponse().setBody(platformsBody)
                        path.contains("/api/roms") && romsCode != 200 -> MockResponse().setResponseCode(romsCode)
                        path.contains("/api/roms") -> {
                            duringFetch()
                            val firstPage = request.requestUrl?.queryParameter("offset") == "0"
                            MockResponse().setBody(if (firstPage) romsBody else """{"items":[],"total":3}""")
                        }
                        else -> MockResponse().setBody("{}")
                    }
                }
            }
        server.start()
        table["romm_501"] =
            GameEntity(
                id = "romm_501",
                remoteId = "501",
                platformId = "romm_5",
                platformSlug = "ngc",
                sourceType = "ROMM",
                title = "Game",
                sortTitle = "Game",
                fileName = "Game.rvz",
                playtimeSeconds = 7200L,
                developer = "Studio",
                genres = "Racing",
                releaseYear = 2001,
                clearLogoUrl = "https://example.invalid/logo.png",
            )
    }

    @AfterEach
    fun tearDown() {
        server.shutdown()
        dir.deleteRecursively()
    }

    private fun repo(): RommSyncRepository {
        val secrets = mockk<SecretStore>(relaxed = true)
        every { secrets.get(SecretStore.KEY_ROMM_TOKEN) } returns "t"
        val configs = mockk<ServerConfigDao>(relaxed = true)
        coEvery { configs.getByKey(RommAuthManager.CONFIG_KEY_ROMM) } returns
            ServerConfigEntity(
                key = RommAuthManager.CONFIG_KEY_ROMM,
                baseUrl = server.url("/").toString().trimEnd('/'),
                trustSelfSignedCerts = false,
                isEnabled = true,
            )
        // In-memory stand-in for the games table with the same row semantics as Room's @Upsert and DELETE.
        val games = mockk<GameDao>(relaxed = true)
        coEvery { games.getBySourceType("ROMM") } answers { table.values.toList() }
        coEvery { games.upsertAll(any()) } answers { firstArg<List<GameEntity>>().forEach { table[it.id] = it } }
        coEvery { games.deleteByIds(any()) } answers { firstArg<List<String>>().forEach { table.remove(it) } }
        coEvery { games.saveListing(any(), any(), any(), any()) } coAnswers { callOriginal() }
        val platforms = mockk<PlatformDao>(relaxed = true)
        coEvery { platforms.getAll() } returns emptyList()
        coEvery { platforms.upsertAll(any()) } answers { platformWrites++ }
        val context = mockk<Context>(relaxed = true)
        every { context.filesDir } returns dir
        val client = OkHttpClient()
        return RommSyncRepository(
            context = context,
            authManager = RommAuthManager(client, client, Json { ignoreUnknownKeys = true }, secrets, configs),
            multiDiscManager = MultiDiscManager(),
            safHelper = mockk<SafDirectoryHelper>(relaxed = true),
            platformDao = platforms,
            gameDao = games,
            serverConfigDao = configs,
        )
    }

    @Test
    fun `a healthy sync keeps playtime`() =
        runTest {
            assertTrue(repo().syncFullCatalog().isSuccess)
            assertEquals(7200L, table["romm_501"]?.playtimeSeconds)
        }

    @Test
    fun `a server error while listing games leaves the library alone`() =
        runTest {
            romsCode = 500
            val result = repo().syncFullCatalog()
            assertTrue(table.containsKey("romm_501"))
            assertTrue(result.isFailure, "the user must be told the sync failed")
            assertEquals(0, platformWrites)
        }

    @Test
    fun `a list that ends before the server's own total adds games but deletes none`() =
        runTest {
            romsBody = """{"items":[{"id":777,"platform_id":5,"name":"New","fs_name":"New.rvz"}],"total":3}"""
            assertTrue(repo().syncFullCatalog().isSuccess)
            assertEquals(setOf("romm_501", "romm_777"), table.keys)
        }

    @Test
    fun `a reply without a game count deletes nothing`() =
        runTest {
            romsBody = "{}"
            repo().syncFullCatalog()
            assertTrue(table.containsKey("romm_501"))
        }

    @Test
    fun `games removed on the server are still removed here`() =
        runTest {
            romsBody = """{"items":[],"total":0}"""
            assertTrue(repo().syncFullCatalog().isSuccess)
            assertTrue(table.isEmpty())
        }

    @Test
    fun `rate limiting while listing games leaves the library alone`() =
        runTest {
            romsCode = 429
            assertTrue(repo().syncFullCatalog().isFailure)
            assertTrue(table.containsKey("romm_501"))
        }

    @Test
    fun `sync keeps scraped and edited metadata`() =
        runTest {
            repo().syncFullCatalog()
            val g = table.getValue("romm_501")
            assertEquals(
                listOf("Studio", "Racing", 2001, "https://example.invalid/logo.png"),
                listOf(g.developer, g.genres, g.releaseYear, g.clearLogoUrl),
            )
        }

    @Test
    fun `sync keeps an edited title`() =
        runTest {
            table["romm_501"] = table.getValue("romm_501").copy(title = "My Title")
            table["romm_501"] = table.getValue("romm_501").copy(titleEdited = true)
            repo().syncFullCatalog()
            assertEquals("My Title", table["romm_501"]?.title)
        }

    @Test
    fun `favourite set while a sync is running is kept`() =
        runTest {
            duringFetch = { table["romm_501"] = table.getValue("romm_501").copy(isFavorite = true) }
            repo().syncFullCatalog()
            assertEquals(true, table["romm_501"]?.isFavorite)
        }

    @Test
    fun `a download that finishes while a sync is running stays installed`() =
        runTest {
            duringFetch = { table["romm_501"] = table.getValue("romm_501").copy(isInstalled = true, localPath = "/roms/Game.rvz") }
            repo().syncFullCatalog()
            assertEquals("/roms/Game.rvz", table["romm_501"]?.localPath)
            assertEquals(true, table["romm_501"]?.isInstalled)
        }

    @Test
    fun `an edited description is kept, even when it was cleared`() =
        runTest {
            romsBody = romsBody.replace("\"name\"", "\"summary\":\"Server text\",\"name\"")
            table["romm_501"] = table.getValue("romm_501").copy(summary = null, summaryEdited = true)
            repo().syncFullCatalog()
            assertNull(table["romm_501"]?.summary)
        }

    @Test
    fun `a failed sync stays visible until one succeeds`() =
        runTest {
            val repo = repo()
            val good = romsBody
            for ((body, code) in listOf("<html>" to 200, good to 500)) {
                romsBody = body
                romsCode = code
                assertTrue(repo.syncFullCatalog().isFailure)
                val status = repo.syncStatus.value
                assertEquals(false, status.isRunning)
                assertTrue(status.lastError.orEmpty().startsWith(if (code == 200) "Unexpected response" else "Server returned"), "$status")
            }
            romsCode = 200
            assertTrue(repo.syncFullCatalog().isSuccess)
            assertNull(repo.syncStatus.value.lastError)
        }
}
