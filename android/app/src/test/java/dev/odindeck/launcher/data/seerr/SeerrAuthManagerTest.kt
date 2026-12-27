package dev.odindeck.launcher.data.seerr

import dev.odindeck.launcher.core.network.TailscaleManager
import dev.odindeck.launcher.core.network.TailscaleRoutingMode
import dev.odindeck.launcher.core.network.TailscaleStatus
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
import dev.odindeck.launcher.data.theme.ThemePackRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.ConcurrentHashMap

class SeerrAuthManagerTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            isLenient = true
        }

    @Test
    fun `verifyCurrentConnection sends X-Api-Key header and persists username and version`() =
        runTest {
            val server = MockWebServer()
            server.start()
            try {
                val baseUrl = server.url("/").toString().trimEnd('/')
                val secrets = FakeSecretStore()
                val dao = FakeServerConfigDao()
                val auth = SeerrAuthManager(OkHttpClient(), OkHttpClient(), json, secrets, dao)

                auth.saveCredentials(
                    baseUrl = baseUrl,
                    rawApiKey = "seerr-secret-123",
                    trustSelfSigned = false,
                    tailscaleUrl = "",
                    connectionMode = SeerrExtraConfig.CONNECTION_MODE_AUTO,
                )

                server.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"id":1,"displayName":"Admin","permissions":2}"""),
                )
                server.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"version":"2.5.1","commitTag":"v2.5.1"}"""),
                )

                val result = auth.verifyCurrentConnection()
                assertTrue(result is SeerrAuthManager.AuthCheckResult.Authenticated)
                val authed = result as SeerrAuthManager.AuthCheckResult.Authenticated
                assertEquals("Admin", authed.user.resolvedName)
                assertEquals("2.5.1", authed.serverVersion)

                val reqMe = server.takeRequest()
                assertEquals("/api/v1/auth/me", reqMe.path)
                assertEquals("seerr-secret-123", reqMe.getHeader("X-Api-Key"))

                val stored = dao.getByKey(SeerrAuthManager.CONFIG_KEY_SEERR)
                assertNotNull(stored)
                assertEquals("Admin", stored?.username)
                assertEquals("2.5.1", auth.parseExtraConfig(stored).serverVersion)
            } finally {
                server.shutdown()
            }
        }

    @Test
    fun `403 Forbidden preserves stored API key while disconnect wipes credentials`() =
        runTest {
            val server = MockWebServer()
            server.start()
            try {
                val baseUrl = server.url("/").toString().trimEnd('/')
                val secrets = FakeSecretStore()
                val dao = FakeServerConfigDao()
                val auth = SeerrAuthManager(OkHttpClient(), OkHttpClient(), json, secrets, dao)

                auth.saveCredentials(baseUrl = baseUrl, rawApiKey = "keep-me", trustSelfSigned = false)
                server.enqueue(MockResponse().setResponseCode(403))

                val res = auth.verifyAuthAfterHttpError(baseUrl, failedHttpCode = 403, trustSelfSigned = false)
                assertTrue(res is SeerrAuthManager.AuthCheckResult.ScopeForbiddenCredentialsKept)
                assertEquals("keep-me", secrets.get(SecretStore.KEY_SEERR_API_KEY))

                auth.disconnect()
                assertNull(secrets.get(SecretStore.KEY_SEERR_API_KEY))
                assertEquals("", dao.getByKey(SeerrAuthManager.CONFIG_KEY_SEERR)?.baseUrl)
            } finally {
                server.shutdown()
            }
        }

    @Test
    fun `resolveCandidateBaseUrls respects LAN and Tailscale connection modes and caches working endpoint`() =
        runTest {
            val secrets = FakeSecretStore()
            val dao = FakeServerConfigDao()
            val tsManager = mockk<TailscaleManager>()
            val themeRepo = mockk<ThemePackRepository>()
            every { tsManager.currentStatus() } returns TailscaleStatus(isConnected = true, tailscaleIp = "100.64.0.10")
            every { tsManager.isOnWifiOrEthernet() } returns true
            coEvery { themeRepo.currentTailscaleRoutingMode() } returns TailscaleRoutingMode.AUTO

            val auth = SeerrAuthManager(OkHttpClient(), OkHttpClient(), json, secrets, dao, tsManager, themeRepo)
            auth.nowMs = { 10_000L }

            val tsOnly =
                auth.resolveCandidateBaseUrls(
                    lanRaw = "http://192.168.1.50:5055",
                    tailscaleRaw = "http://100.64.0.50:5055",
                    connectionMode = SeerrExtraConfig.CONNECTION_MODE_TAILSCALE,
                )
            assertEquals("http://100.64.0.50:5055", tsOnly.first())

            val lanPreferred =
                auth.resolveCandidateBaseUrls(
                    lanRaw = "http://192.168.1.50:5055",
                    tailscaleRaw = "http://100.64.0.50:5055",
                    connectionMode = SeerrExtraConfig.CONNECTION_MODE_LAN,
                )
            assertEquals("http://192.168.1.50:5055", lanPreferred.first())
            assertTrue(lanPreferred.contains("http://100.64.0.50:5055"))

            auth.saveCredentials(
                baseUrl = "http://192.168.1.50:5055",
                rawApiKey = "k",
                trustSelfSigned = false,
                tailscaleUrl = "http://100.64.0.50:5055",
                connectionMode = SeerrExtraConfig.CONNECTION_MODE_LAN,
            )
            val cfg = dao.getByKey(SeerrAuthManager.CONFIG_KEY_SEERR)!!
            auth.recordWorkingBaseUrl(cfg, "http://100.64.0.50:5055")
            val cached = auth.resolveCandidateBaseUrls(cfg)
            assertEquals("http://100.64.0.50:5055", cached.first())
        }

    private class FakeSecretStore : SecretStore {
        private val map = ConcurrentHashMap<String, String>()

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

    private class FakeServerConfigDao : ServerConfigDao {
        private val store = MutableStateFlow<Map<String, ServerConfigEntity>>(emptyMap())

        override fun observeAll(): Flow<List<ServerConfigEntity>> = store.map { it.values.toList() }

        override fun observeByKey(key: String): Flow<ServerConfigEntity?> = store.map { it[key] }

        override suspend fun getByKey(key: String): ServerConfigEntity? = store.value[key]

        override suspend fun upsert(config: ServerConfigEntity) {
            store.value = store.value + (config.key to config)
        }
    }
}
