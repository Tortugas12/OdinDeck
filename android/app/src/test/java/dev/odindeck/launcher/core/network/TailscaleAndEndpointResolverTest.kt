package dev.odindeck.launcher.core.network

import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
import dev.odindeck.launcher.data.romm.RommAuthManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.TimeUnit

class TailscaleAndEndpointResolverTest {
    @Test
    fun `isTailscaleIpv4 enforces exact 100_64_0_0 slash 10 CGNAT boundaries`() {
        assertTrue(EndpointResolver.isTailscaleIpv4("100.64.0.0"))
        assertTrue(EndpointResolver.isTailscaleIpv4("100.100.100.100"))
        assertTrue(EndpointResolver.isTailscaleIpv4("100.127.255.255"))

        assertFalse(EndpointResolver.isTailscaleIpv4("100.63.255.255"))
        assertFalse(EndpointResolver.isTailscaleIpv4("100.128.0.0"))
        assertFalse(EndpointResolver.isTailscaleIpv4("192.168.1.50"))
        assertFalse(EndpointResolver.isTailscaleIpv4("10.0.0.1"))
        assertFalse(EndpointResolver.isTailscaleIpv4("100.64.0.256"))
        assertFalse(EndpointResolver.isTailscaleIpv4("not-an-ip"))
    }

    @Test
    fun `isTailscaleAddress detects CGNAT IPs and MagicDNS hostnames across URL formats`() {
        assertTrue(EndpointResolver.isTailscaleAddress("100.88.12.34:8080"))
        assertTrue(EndpointResolver.isTailscaleAddress("http://100.88.12.34:8080/api"))
        assertTrue(EndpointResolver.isTailscaleAddress("gaming-pc.tail9a2f.ts.net"))
        assertTrue(EndpointResolver.isTailscaleAddress("https://romm.tail9a2f.ts.net/library"))

        assertFalse(EndpointResolver.isTailscaleAddress(".ts.net"))
        assertFalse(EndpointResolver.isTailscaleAddress("192.168.1.25:47990"))
        assertFalse(EndpointResolver.isTailscaleAddress("https://example.com"))
        assertFalse(EndpointResolver.isTailscaleAddress(""))
    }

    @Test
    fun `buildProbeUrls prefers http for Tailscale CGNAT IP and https for MagicDNS`() {
        assertEquals(
            listOf("http://100.90.10.5:8080", "https://100.90.10.5:8080"),
            TlsHelper.buildProbeUrls("100.90.10.5:8080"),
        )
        assertEquals(
            listOf("https://romm.tail123.ts.net", "http://romm.tail123.ts.net"),
            TlsHelper.buildProbeUrls("romm.tail123.ts.net"),
        )
    }

    @Test
    fun `resolveOrderedEndpoints honors AUTO, PREFER_LAN, and FORCE_TAILSCALE modes`() {
        val lan = "http://192.168.1.50:8080"
        val ts = "http://100.88.12.34:8080"

        assertEquals(
            listOf(lan, ts),
            EndpointResolver.resolveOrderedEndpoints(
                lanEndpoint = lan,
                tailscaleEndpoint = ts,
                isTailscaleConnected = true,
                mode = TailscaleRoutingMode.AUTO,
                isOnWifi = true,
            ),
        )
        assertEquals(
            listOf(ts, lan),
            EndpointResolver.resolveOrderedEndpoints(
                lanEndpoint = lan,
                tailscaleEndpoint = ts,
                isTailscaleConnected = true,
                mode = TailscaleRoutingMode.AUTO,
                isOnWifi = false,
            ),
        )
        assertEquals(
            listOf(lan, ts),
            EndpointResolver.resolveOrderedEndpoints(
                lanEndpoint = lan,
                tailscaleEndpoint = ts,
                isTailscaleConnected = true,
                mode = TailscaleRoutingMode.PREFER_LAN,
                isOnWifi = false,
            ),
        )
        assertEquals(
            listOf(ts, lan),
            EndpointResolver.resolveOrderedEndpoints(
                lanEndpoint = lan,
                tailscaleEndpoint = ts,
                isTailscaleConnected = false,
                mode = TailscaleRoutingMode.FORCE_TAILSCALE,
                isOnWifi = true,
            ),
        )
        assertEquals(
            listOf(ts),
            EndpointResolver.resolveOrderedEndpoints(
                lanEndpoint = " ",
                tailscaleEndpoint = ts,
                isTailscaleConnected = false,
                mode = TailscaleRoutingMode.PREFER_LAN,
            ),
        )
        assertEquals(
            listOf(lan),
            EndpointResolver.resolveOrderedEndpoints(
                lanEndpoint = "$lan/",
                tailscaleEndpoint = lan,
                isTailscaleConnected = true,
                mode = TailscaleRoutingMode.FORCE_TAILSCALE,
            ),
        )
    }

    @Test
    fun `TailscaleManager targets explicit IPNReceiver broadcast component`() {
        assertEquals("com.tailscale.ipn", TailscaleManager.TAILSCALE_PACKAGE)
        assertEquals("com.tailscale.ipn.IPNReceiver", TailscaleManager.TAILSCALE_RECEIVER_CLASS)
        assertEquals("com.tailscale.ipn.CONNECT_VPN", TailscaleManager.ACTION_CONNECT_VPN)
        assertEquals("com.tailscale.ipn.DISCONNECT_VPN", TailscaleManager.ACTION_DISCONNECT_VPN)
    }

    @Test
    fun `normalizeHostToUrl formats bare hosts, explicit ports, and full URLs`() {
        assertEquals("https://100.88.1.2:47990", EndpointResolver.normalizeHostToUrl("100.88.1.2", "https", 47990))
        assertEquals("https://pc.tail.ts.net:48000", EndpointResolver.normalizeHostToUrl("pc.tail.ts.net:48000", "https", 47990))
        assertEquals("http://100.88.1.2:47995", EndpointResolver.normalizeHostToUrl("http://100.88.1.2:47995/", "http", 47995))
    }

    @Test
    fun `RommAuthManager falls back from unreachable LAN endpoint to Tailscale endpoint`() =
        runTest {
            val tailscaleServer = MockWebServer()
            tailscaleServer.start()
            try {
                tailscaleServer.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"id":1,"username":"odin_user","role":"admin"}"""),
                )
                val tsUrl = tailscaleServer.url("/").toString().trimEnd('/')
                val client =
                    OkHttpClient
                        .Builder()
                        .connectTimeout(1, TimeUnit.SECONDS)
                        .readTimeout(1, TimeUnit.SECONDS)
                        .build()
                val json = Json { ignoreUnknownKeys = true }
                val secrets = InMemorySecretStore()
                val configDao = InMemoryConfigDao()
                val authManager = RommAuthManager(client, client, json, secrets, configDao)

                // Port 1 on localhost fails immediately with connection refused, triggering Tailscale fallback.
                authManager.saveCredentials(
                    baseUrl = "http://127.0.0.1:1",
                    rawToken = "rmm_test_token",
                    trustSelfSigned = true,
                    tailscaleUrl = tsUrl,
                )

                val result = authManager.verifyCurrentConnection()
                assertTrue(
                    result is RommAuthManager.AuthCheckResult.Authenticated,
                    "Expected Authenticated fallback result, got $result",
                )
                val authed = result as RommAuthManager.AuthCheckResult.Authenticated
                assertEquals(tsUrl, authed.baseUrl)
                assertEquals("odin_user", authed.user.username)
                assertEquals(tsUrl, authManager.getTailscaleUrl(configDao.getByKey(RommAuthManager.CONFIG_KEY_ROMM)))
            } finally {
                tailscaleServer.shutdown()
            }
        }

    private class InMemorySecretStore : SecretStore {
        private val map = mutableMapOf<String, String>()

        override fun put(
            key: String,
            value: String?,
        ) {
            if (value == null) map.remove(key) else map[key] = value
        }

        override fun get(key: String): String? = map[key]

        override fun remove(key: String) {
            map.remove(key)
        }

        override fun clearAll() {
            map.clear()
        }
    }

    private class InMemoryConfigDao : ServerConfigDao {
        private val state = MutableStateFlow<Map<String, ServerConfigEntity>>(emptyMap())

        override fun observeAll(): Flow<List<ServerConfigEntity>> = state.map { it.values.toList() }

        override fun observeByKey(key: String): Flow<ServerConfigEntity?> = state.map { it[key] }

        override suspend fun getByKey(key: String): ServerConfigEntity? = state.value[key]

        override suspend fun upsert(config: ServerConfigEntity) {
            state.value = state.value + (config.key to config)
        }
    }
}
