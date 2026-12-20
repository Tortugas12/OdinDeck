package dev.odindeck.launcher

import dev.odindeck.launcher.core.network.TlsHelper
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
import dev.odindeck.launcher.data.redump.RedumpAuthManager
import dev.odindeck.launcher.data.redump.RedumpRepository
import dev.odindeck.launcher.data.redump.RedumpUserDto
import dev.odindeck.launcher.ui.downloads.RedumpImporterViewModel
import dev.odindeck.launcher.ui.jellyfin.BackToExitGuard
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class Rev80DownloadsFocusAndTailscaleTest {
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

    @Test
    fun `resolveCandidateBaseUrls keeps both https and http for bare ts net host`() =
        runTest {
            val dao = mockk<ServerConfigDao>(relaxed = true)
            val store = InMemorySecretStore()
            val authManager = RedumpAuthManager(OkHttpClient(), OkHttpClient(), json, store, dao)
            val config =
                ServerConfigEntity(
                    key = RedumpAuthManager.CONFIG_KEY_REDUMP_IMPORTER,
                    baseUrl = "http://192.168.1.50:8765",
                    extraJson = """{"tailscaleUrl":"redump.tail9a2f.ts.net:8765"}""",
                    isEnabled = true,
                )

            val candidates = authManager.resolveCandidateBaseUrls(config)

            assertEquals(
                listOf(
                    "http://192.168.1.50:8765",
                    "https://redump.tail9a2f.ts.net:8765",
                    "http://redump.tail9a2f.ts.net:8765",
                ),
                candidates,
            )
            assertEquals(
                RedumpAuthManager.FAST_FAIL_LAN_CONNECT_TIMEOUT_SECONDS,
                authManager.candidateConnectTimeoutSeconds("http://192.168.1.50:8765", candidates),
            )
            assertNull(
                authManager.candidateConnectTimeoutSeconds("https://redump.tail9a2f.ts.net:8765", candidates),
            )
        }

    @Test
    fun `TlsHelper isLanOrLocalHost accepts ts net MagicDNS and rejects public domains`() {
        assertTrue(TlsHelper.isLanOrLocalHost("redump.tail9a2f.ts.net"))
        assertTrue(TlsHelper.isLanOrLocalHost("box.ts.net"))
        assertFalse(TlsHelper.isLanOrLocalHost(".ts.net"))
        assertFalse(TlsHelper.isLanOrLocalHost("example.com"))
        assertFalse(TlsHelper.isLanOrLocalHost("public.example.org"))
    }

    @Test
    fun `cached working endpoint is prioritized within TTL and ignored after expiry or clear`() =
        runTest {
            val dao = mockk<ServerConfigDao>(relaxed = true)
            val store = InMemorySecretStore()
            val authManager = RedumpAuthManager(OkHttpClient(), OkHttpClient(), json, store, dao)
            var clock = 10_000L
            authManager.nowMs = { clock }

            val config =
                ServerConfigEntity(
                    key = RedumpAuthManager.CONFIG_KEY_REDUMP_IMPORTER,
                    baseUrl = "http://192.168.1.50:8765",
                    extraJson = """{"tailscaleUrl":"https://redump.tail9a2f.ts.net"}""",
                    isEnabled = true,
                )
            val initial = authManager.resolveCandidateBaseUrls(config)
            assertEquals("http://192.168.1.50:8765", initial.first())

            authManager.recordWorkingBaseUrl(config, "https://redump.tail9a2f.ts.net")
            clock += 60_000L
            val prioritized = authManager.resolveCandidateBaseUrls(config)
            assertEquals("https://redump.tail9a2f.ts.net", prioritized.first())

            clock += RedumpAuthManager.ENDPOINT_CACHE_TTL_MS + 1L
            val expired = authManager.resolveCandidateBaseUrls(config)
            assertEquals("http://192.168.1.50:8765", expired.first())

            authManager.recordWorkingBaseUrl(config, "https://redump.tail9a2f.ts.net")
            authManager.clearCachedBaseUrlIfMatches("https://redump.tail9a2f.ts.net")
            assertEquals("http://192.168.1.50:8765", authManager.resolveCandidateBaseUrls(config).first())
        }

    @Test
    fun `saveAndTestConnection allows Tailscale-only URL when LAN URL is blank`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val authManager = mockk<RedumpAuthManager>(relaxed = true)
            val repository = mockk<RedumpRepository>(relaxed = true)
            val tsUrl = "https://redump.tail9a2f.ts.net"
            coEvery { authManager.observeConfig() } returns flowOf(null)
            coEvery { authManager.probeReachableBaseUrl(tsUrl, false) } returns tsUrl
            coEvery { authManager.verifyCurrentConnection() } returns
                RedumpAuthManager.AuthCheckResult.Authenticated(
                    baseUrl = tsUrl,
                    user = RedumpUserDto(id = 1, username = "rob", role = "admin"),
                )
            coEvery { repository.listCatalogs() } returns RedumpRepository.RedumpResult.Success(emptyList(), tsUrl)

            val vm = RedumpImporterViewModel(authManager, repository, dispatcher)
            vm.saveAndTestConnection(
                rawBaseUrl = "",
                rawToken = "ri_ts_only_token",
                trustSelfSigned = false,
                tailscaleUrl = tsUrl,
            )
            advanceUntilIdle()

            coVerify {
                authManager.probeReachableBaseUrl(tsUrl, false)
                authManager.saveCredentials(
                    baseUrl = "",
                    rawToken = "ri_ts_only_token",
                    trustSelfSigned = false,
                    tailscaleUrl = tsUrl,
                )
            }
            assertTrue(vm.uiState.value.isConfigured)
            assertTrue(vm.uiState.value.isConnected)
            assertEquals(tsUrl, vm.uiState.value.tailscaleUrl)
        }

    @Test
    fun `verifyAcrossCandidates tries Tailscale candidate after LAN 401 without wiping token prematurely`() =
        runTest {
            val lanServer = MockWebServer()
            val tsServer = MockWebServer()
            lanServer.start()
            tsServer.start()
            try {
                lanServer.enqueue(MockResponse().setResponseCode(401).setBody("""{"detail":"Unauthorized"}"""))
                tsServer.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"id":1,"username":"rob","role":"admin","permissions":{"download_games":true}}"""),
                )
                val lanUrl = lanServer.url("/").toString().trimEnd('/')
                val tsUrl = tsServer.url("/").toString().trimEnd('/')
                val store = InMemorySecretStore()
                store.put(SecretStore.KEY_REDUMP_IMPORTER_TOKEN, "ri_valid_ts_token")
                val dao = mockk<ServerConfigDao>(relaxed = true)
                val authManager = RedumpAuthManager(OkHttpClient(), OkHttpClient(), json, store, dao)
                val config =
                    ServerConfigEntity(
                        key = RedumpAuthManager.CONFIG_KEY_REDUMP_IMPORTER,
                        baseUrl = lanUrl,
                        extraJson = """{"tailscaleUrl":"$tsUrl"}""",
                        isEnabled = true,
                    )

                val result = authManager.verifyAcrossCandidates(listOf(lanUrl, tsUrl), config, "ri_valid_ts_token")

                assertTrue(result is RedumpAuthManager.AuthCheckResult.Authenticated)
                assertEquals(tsUrl, (result as RedumpAuthManager.AuthCheckResult.Authenticated).baseUrl)
                assertEquals("ri_valid_ts_token", store.get(SecretStore.KEY_REDUMP_IMPORTER_TOKEN))
            } finally {
                lanServer.shutdown()
                tsServer.shutdown()
            }
        }

    @Test
    fun `BackToExitGuard requires second press within confirmation window and resets cleanly`() {
        val guard = BackToExitGuard(confirmWindowMs = 2_800L)

        // First press arms window, does not exit
        assertFalse(guard.onBackPressed(nowMs = 1_000L))
        // Press after window expires re-arms instead of exiting
        assertFalse(guard.onBackPressed(nowMs = 4_000L))
        // Second press within window exits and resets
        assertTrue(guard.onBackPressed(nowMs = 6_500L))
        // Subsequent press starts a fresh window
        assertFalse(guard.onBackPressed(nowMs = 7_000L))
        // Explicit reset clears pending window
        guard.reset()
        assertFalse(guard.onBackPressed(nowMs = 7_500L))
    }
}
