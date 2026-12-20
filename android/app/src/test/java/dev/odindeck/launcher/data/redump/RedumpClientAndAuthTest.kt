package dev.odindeck.launcher.data.redump

import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class RedumpClientAndAuthTest {
    private lateinit var server: MockWebServer
    private lateinit var secretStore: InMemorySecretStore
    private lateinit var serverConfigDao: ServerConfigDao
    private lateinit var authManager: RedumpAuthManager
    private lateinit var repository: RedumpRepository
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

    private class InMemorySecretStore : SecretStore {
        private val map = mutableMapOf<String, String>()

        override fun get(key: String): String? = map[key]

        override fun put(
            key: String,
            value: String?,
        ) {
            if (value == null) map.remove(key) else map[key] = value
        }

        override fun remove(key: String) {
            map.remove(key)
        }

        override fun clearAll() {
            map.clear()
        }
    }

    @BeforeEach
    fun setUp() {
        server = MockWebServer()
        server.start()
        secretStore = InMemorySecretStore()
        serverConfigDao = mockk(relaxed = true)
        coEvery { serverConfigDao.getByKey(any()) } returns null
        val client = OkHttpClient()
        authManager = RedumpAuthManager(client, client, json, secretStore, serverConfigDao)
        repository = RedumpRepository(authManager)
    }

    @AfterEach
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `never wipes stored token on HTTP 403 when auth me returns 200`() =
        runTest {
            secretStore.put(SecretStore.KEY_REDUMP_IMPORTER_TOKEN, "ri_valid_token_abc")
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"id":1,"username":"alice","role":"viewer","permissions":{"download_games":false}}"""),
            )

            val baseUrl = server.url("/").toString().trimEnd('/')
            val result = authManager.verifyAuthAfterHttpError(baseUrl, failedHttpCode = 403, trustSelfSigned = false)

            assertTrue(result is RedumpAuthManager.AuthCheckResult.ScopeForbiddenCredentialsKept)
            assertEquals("ri_valid_token_abc", secretStore.get(SecretStore.KEY_REDUMP_IMPORTER_TOKEN))
        }

    @Test
    fun `never wipes stored token on HTTP 403 when auth me also returns 403`() =
        runTest {
            secretStore.put(SecretStore.KEY_REDUMP_IMPORTER_TOKEN, "ri_scoped_token_xyz")
            server.enqueue(MockResponse().setResponseCode(403).setBody("""{"detail":"Forbidden"}"""))

            val baseUrl = server.url("/").toString().trimEnd('/')
            val result = authManager.verifyAuthAfterHttpError(baseUrl, failedHttpCode = 403, trustSelfSigned = false)

            assertTrue(result is RedumpAuthManager.AuthCheckResult.ScopeForbiddenCredentialsKept)
            assertEquals("ri_scoped_token_xyz", secretStore.get(SecretStore.KEY_REDUMP_IMPORTER_TOKEN))
        }

    @Test
    fun `wipes token only after confirming 401 on auth me`() =
        runTest {
            secretStore.put(SecretStore.KEY_REDUMP_IMPORTER_TOKEN, "ri_revoked_token")
            server.enqueue(MockResponse().setResponseCode(401).setBody("""{"detail":"Unauthorized"}"""))

            val baseUrl = server.url("/").toString().trimEnd('/')
            val result = authManager.verifyAuthAfterHttpError(baseUrl, failedHttpCode = 401, trustSelfSigned = false)

            assertEquals(RedumpAuthManager.AuthCheckResult.RequiresReAuth, result)
            assertNull(secretStore.get(SecretStore.KEY_REDUMP_IMPORTER_TOKEN))
        }

    @Test
    fun `repository returns Forbidden without wiping token on 403 endpoint response`() =
        runTest {
            val baseUrl = server.url("/").toString().trimEnd('/')
            secretStore.put(SecretStore.KEY_REDUMP_IMPORTER_TOKEN, "ri_viewer_token")
            coEvery { serverConfigDao.getByKey(RedumpAuthManager.CONFIG_KEY_REDUMP_IMPORTER) } returns
                ServerConfigEntity(
                    key = RedumpAuthManager.CONFIG_KEY_REDUMP_IMPORTER,
                    baseUrl = baseUrl,
                    isEnabled = true,
                )
            server.enqueue(MockResponse().setResponseCode(403).setBody("""{"detail":"Missing permission"}"""))
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"id":2,"username":"viewer","role":"viewer","permissions":{}}"""),
            )

            val result = repository.emptyTrash()

            assertTrue(result is RedumpRepository.RedumpResult.Forbidden)
            assertEquals("ri_viewer_token", secretStore.get(SecretStore.KEY_REDUMP_IMPORTER_TOKEN))
            val firstReq = server.takeRequest()
            assertEquals("DELETE", firstReq.method)
            assertEquals("/api/trash", firstReq.path)
            assertEquals("Bearer ri_viewer_token", firstReq.getHeader("Authorization"))
            assertNull(firstReq.getHeader("X-CSRF-Token"))
        }

    @Test
    fun `probeReachableBaseUrl hits api health`() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"status":"ok","version":"1.4.1"}"""))

            val baseUrl = server.url("/").toString().trimEnd('/')
            val probed = authManager.probeReachableBaseUrl(baseUrl, trustSelfSigned = false)

            assertEquals(baseUrl, probed)
            assertEquals("/api/health", server.takeRequest().path)
        }

    @Test
    fun `disconnect clears token and resets server config baseUrl and enabled state`() =
        runTest {
            secretStore.put(SecretStore.KEY_REDUMP_IMPORTER_TOKEN, "ri_active_token")
            val existing =
                ServerConfigEntity(
                    key = RedumpAuthManager.CONFIG_KEY_REDUMP_IMPORTER,
                    baseUrl = "http://192.168.1.50:8765",
                    username = "admin",
                    isEnabled = true,
                )
            coEvery { serverConfigDao.getByKey(RedumpAuthManager.CONFIG_KEY_REDUMP_IMPORTER) } returns existing

            authManager.disconnect()

            assertNull(secretStore.get(SecretStore.KEY_REDUMP_IMPORTER_TOKEN))
            val captured = slot<ServerConfigEntity>()
            coVerify { serverConfigDao.upsert(capture(captured)) }
            assertEquals("", captured.captured.baseUrl)
            assertEquals("", captured.captured.username)
            assertFalse(captured.captured.isEnabled)
        }

    @Test
    fun `deserializes live status seeding time and catalog search DTOs`() =
        runTest {
            val baseUrl = server.url("/").toString().trimEnd('/')
            secretStore.put(SecretStore.KEY_REDUMP_IMPORTER_TOKEN, "ri_admin_token")
            coEvery { serverConfigDao.getByKey(RedumpAuthManager.CONFIG_KEY_REDUMP_IMPORTER) } returns
                ServerConfigEntity(
                    key = RedumpAuthManager.CONFIG_KEY_REDUMP_IMPORTER,
                    baseUrl = baseUrl,
                    isEnabled = true,
                )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """
                        {
                          "torrents": {
                            "abcdef123456": {
                              "name": "PS2 USA",
                              "progress_pct": 100.0,
                              "download_speed": 0,
                              "upload_speed": 512000,
                              "peers": 3,
                              "seeds": 10,
                              "eta_seconds": 8640000,
                              "state": "uploading",
                              "ratio": 1.42,
                              "seeding_time": 0,
                              "seeding_time_seconds": 3720
                            }
                          }
                        }
                        """.trimIndent(),
                    ),
            )

            val result = repository.getLiveStatus()

            assertTrue(result is RedumpRepository.RedumpResult.Success)
            val torrent = (result as RedumpRepository.RedumpResult.Success).data.torrents["abcdef123456"]!!
            assertEquals(3720L, torrent.resolvedSeedingTimeSeconds)
            assertTrue(RedumpRepository.isSeedingState(torrent.state))
            assertFalse(RedumpRepository.isActivelyDownloading(torrent))
            assertEquals("", RedumpRepository.formatEta(torrent.etaSeconds))
        }

    @Test
    fun `pure state and formatting helpers cover active seeding importing and time ranges`() {
        val downloading = RedumpLiveTorrentDto(state = "downloading", progressPct = 42.5, downloadSpeed = 1024)
        val seeding = RedumpLiveTorrentDto(state = "stalledUP", progressPct = 100.0, downloadSpeed = 0)
        val importing = RedumpLiveTorrentDto(state = "pausedUP", progressPct = 100.0, downloadSpeed = 0)

        assertTrue(RedumpRepository.isActivelyDownloading(downloading))
        assertFalse(RedumpRepository.isSeedingState(downloading.state))
        assertTrue(RedumpRepository.isSeedingState(seeding.state))
        assertTrue(RedumpRepository.isImportingAt100(importing, isQueuedInCatalog = true))
        assertFalse(RedumpRepository.isImportingAt100(importing, isQueuedInCatalog = false))
        assertFalse(RedumpRepository.isImportingAt100(seeding, isQueuedInCatalog = true))

        assertEquals("45s", RedumpRepository.formatSeedTime(45L))
        assertEquals("12m", RedumpRepository.formatSeedTime(720L))
        assertEquals("3h 20m", RedumpRepository.formatSeedTime(12_000L))
        assertEquals("2d 4h", RedumpRepository.formatSeedTime(187_200L))
        assertEquals("", RedumpRepository.formatEta(0))
        assertEquals("", RedumpRepository.formatEta(8_640_000))
        assertEquals("12m", RedumpRepository.formatEta(720))
    }
}
