package dev.odindeck.launcher.data.romm

import dev.odindeck.launcher.core.network.TlsHelper
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.ServerConfigDao
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files

class RommClientAndAuthTest {
    private lateinit var server: MockWebServer
    private lateinit var secretStore: InMemorySecretStore
    private lateinit var serverConfigDao: ServerConfigDao
    private lateinit var authManager: RommAuthManager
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
        authManager = RommAuthManager(client, client, json, secretStore, serverConfigDao)
    }

    @AfterEach
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `never wipes stored token on HTTP 403 when users me confirms valid token`() =
        runTest {
            secretStore.put(SecretStore.KEY_ROMM_TOKEN, "rmm_valid_token_123")
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"id":1,"username":"player","role":"admin"}"""),
            )

            val baseUrl = server.url("/").toString().trimEnd('/')
            val result = authManager.verifyAuthAfterHttpError(baseUrl, failedHttpCode = 403, trustSelfSigned = false)

            assertTrue(result is RommAuthManager.AuthCheckResult.ScopeForbiddenCredentialsKept)
            assertEquals("rmm_valid_token_123", secretStore.get(SecretStore.KEY_ROMM_TOKEN))
        }

    @Test
    fun `wipes token only after confirming 401 on users me`() =
        runTest {
            secretStore.put(SecretStore.KEY_ROMM_TOKEN, "rmm_revoked_token")
            server.enqueue(MockResponse().setResponseCode(401).setBody("""{"detail":"Unauthorized"}"""))

            val baseUrl = server.url("/").toString().trimEnd('/')
            val result = authManager.verifyAuthAfterHttpError(baseUrl, failedHttpCode = 401, trustSelfSigned = false)

            assertEquals(RommAuthManager.AuthCheckResult.RequiresReAuth, result)
            assertNull(secretStore.get(SecretStore.KEY_ROMM_TOKEN))
        }

    @Test
    fun `parses RomM catalog responses with greater than 2 GiB fs_size_bytes`() =
        runTest {
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """
                        {
                          "items": [
                            {
                              "id": 42,
                              "platform_id": 7,
                              "platform_slug": "ps2",
                              "name": "Shadow of the Colossus",
                              "fs_name": "Shadow of the Colossus (USA).chd",
                              "fs_size_bytes": 4831838208,
                              "ra_id": 2051,
                              "ra_metadata": {"ra_id": 2051, "hash_match": true, "num_achievements": 64},
                              "unknown_future_field": "ignored"
                            }
                          ],
                          "total": 1,
                          "limit": 100,
                          "offset": 0
                        }
                        """.trimIndent(),
                    ),
            )

            val service = authManager.createService(server.url("/").toString(), trustSelfSigned = false)
            val resp = service.getRoms("Bearer rmm_test", platformId = 7)
            assertTrue(resp.isSuccessful)
            val rom = resp.body()!!.items.first()
            assertEquals(4_831_838_208L, rom.fsSizeBytes)
            assertEquals(2051, rom.raId)
        }

    @Test
    fun `probes http first for LAN IPs and https first for domain hostnames`() {
        assertEquals(
            listOf("http://192.168.1.50:8080", "https://192.168.1.50:8080"),
            TlsHelper.buildProbeUrls("192.168.1.50:8080"),
        )
        assertEquals(
            listOf("https://romm.example.com", "http://romm.example.com"),
            TlsHelper.buildProbeUrls("romm.example.com"),
        )
    }

    @Test
    fun `groups multi-disc ROMs and generates ordered m3u playlist`() {
        val manager = MultiDiscManager()
        val roms =
            listOf(
                RommRomDto(id = 2, platformId = 1, name = "FF7 Disc 2", fsName = "Final Fantasy VII (Disc 2).chd"),
                RommRomDto(id = 1, platformId = 1, name = "FF7 Disc 1", fsName = "Final Fantasy VII (Disc 1).chd"),
                RommRomDto(id = 3, platformId = 1, name = "Castlevania", fsName = "Castlevania.chd"),
            )
        val grouped = manager.consolidateCatalogRoms(roms)
        assertEquals(2, grouped.size)
        val ff7 = grouped.first { it.discCount == 2 }
        assertEquals(1L, ff7.primary.id)

        val tmpDir = Files.createTempDirectory("odindeck_m3u_test").toFile()
        try {
            File(tmpDir, "FF7 (Disc 2).chd").writeText("d2")
            File(tmpDir, "FF7 (Disc 1).chd").writeText("d1")
            val m3u = manager.generateM3uIfMultiDisc(tmpDir, "Final Fantasy VII")
            assertNotNull(m3u)
            val lines = m3u!!.readLines()
            assertEquals(listOf("FF7 (Disc 1).chd", "FF7 (Disc 2).chd"), lines)
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
