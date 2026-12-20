package dev.odindeck.launcher.ui.jellyfin

import dev.odindeck.launcher.core.network.TailscaleManager
import dev.odindeck.launcher.core.network.TailscaleRoutingMode
import dev.odindeck.launcher.core.network.TailscaleStatus
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
import dev.odindeck.launcher.data.jellyfin.JellyfinAuthManager
import dev.odindeck.launcher.data.jellyfin.JellyfinExtraConfig
import dev.odindeck.launcher.data.jellyfin.JellyfinRepository
import dev.odindeck.launcher.data.jellyfin.JellyfinResult
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinDownloadFormat
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinDownloadUrlBuilder
import dev.odindeck.launcher.data.theme.ThemePackRepository
import io.mockk.coEvery
import io.mockk.every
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

class Rev84JellyfinDualUrlTest {
    private val json = Json { ignoreUnknownKeys = true }
    private lateinit var secretStore: SecretStore
    private lateinit var serverConfigDao: ServerConfigDao
    private lateinit var tailscaleManager: TailscaleManager
    private lateinit var themeRepository: ThemePackRepository
    private val secrets = mutableMapOf<String, String>()
    private var storedConfig: ServerConfigEntity? = null
    private lateinit var tsServer: MockWebServer
    private lateinit var authManager: JellyfinAuthManager

    @BeforeEach
    fun setUp() {
        tsServer = MockWebServer().apply { start() }
        secrets.clear()
        storedConfig = null

        secretStore = mockk(relaxed = true)
        every { secretStore.get(any()) } answers { secrets[firstArg()] }
        every { secretStore.put(any(), any()) } answers { secrets[firstArg()] = secondArg() }
        every { secretStore.remove(any()) } answers { secrets.remove(firstArg()) }

        serverConfigDao = mockk(relaxed = true)
        coEvery { serverConfigDao.getByKey(JellyfinAuthManager.CONFIG_KEY_JELLYFIN) } answers { storedConfig }
        coEvery { serverConfigDao.upsert(any()) } answers { storedConfig = firstArg() }

        tailscaleManager = mockk(relaxed = true)
        every { tailscaleManager.currentStatus() } returns TailscaleStatus(isInstalled = true, isConnected = true)
        every { tailscaleManager.isOnWifiOrEthernet() } returns true

        themeRepository = mockk(relaxed = true)
        coEvery { themeRepository.currentTailscaleRoutingMode() } returns TailscaleRoutingMode.AUTO

        authManager =
            JellyfinAuthManager(
                defaultClient = OkHttpClient(),
                lanClient = OkHttpClient(),
                json = json,
                secretStore = secretStore,
                serverConfigDao = serverConfigDao,
                deviceNameProvider = { "TestDevice" },
                appVersion = "2.0.0",
                tailscaleManager = tailscaleManager,
                themeRepository = themeRepository,
            )
    }

    @AfterEach
    fun tearDown() {
        tsServer.shutdown()
    }

    @Test
    fun `legacy single-url extraJson migrates cleanly with empty tailscaleUrl and AUTO mode`() {
        val legacyConfig =
            ServerConfigEntity(
                key = JellyfinAuthManager.CONFIG_KEY_JELLYFIN,
                baseUrl = "http://192.168.1.50:8096",
                username = "rob",
                extraJson = """{"userId":"u1","serverName":"Home JF"}""",
                isEnabled = true,
            )

        val extra = authManager.parseExtraConfig(legacyConfig)

        assertEquals("u1", extra.userId)
        assertEquals("Home JF", extra.serverName)
        assertEquals("", extra.tailscaleUrl)
        assertEquals(JellyfinExtraConfig.CONNECTION_MODE_AUTO, extra.connectionMode)
    }

    @Test
    fun `resolveCandidateBaseUrls orders AUTO LAN TAILSCALE and expands bare ts net dual scheme`() =
        runTest {
            val lan = "http://192.168.1.50:8096"
            val bareTs = "jellyfin.tail1234.ts.net"

            // On Wi-Fi + AUTO -> LAN first, then bare *.ts.net dual-scheme candidates
            every { tailscaleManager.isOnWifiOrEthernet() } returns true
            val autoWifi = authManager.resolveCandidateBaseUrls(lan, bareTs, JellyfinExtraConfig.CONNECTION_MODE_AUTO)
            assertEquals(lan, autoWifi.first())
            assertTrue(autoWifi.contains("https://$bareTs"))
            assertTrue(autoWifi.contains("http://$bareTs"))

            // Off Wi-Fi + Tailscale connected + AUTO -> Tailscale first, then LAN
            every { tailscaleManager.isOnWifiOrEthernet() } returns false
            val autoCell = authManager.resolveCandidateBaseUrls(lan, bareTs, JellyfinExtraConfig.CONNECTION_MODE_AUTO)
            assertTrue(autoCell.first().endsWith(bareTs))
            assertEquals(lan, autoCell.last())

            // Explicit TAILSCALE mode -> Tailscale first even on Wi-Fi
            every { tailscaleManager.isOnWifiOrEthernet() } returns true
            val forcedTs = authManager.resolveCandidateBaseUrls(lan, bareTs, JellyfinExtraConfig.CONNECTION_MODE_TAILSCALE)
            assertTrue(forcedTs.first().endsWith(bareTs))

            // Explicit LAN mode -> LAN first even off Wi-Fi
            every { tailscaleManager.isOnWifiOrEthernet() } returns false
            val forcedLan = authManager.resolveCandidateBaseUrls(lan, bareTs, JellyfinExtraConfig.CONNECTION_MODE_LAN)
            assertEquals(lan, forcedLan.first())
        }

    @Test
    fun `tailscale-only config resolves active session and builds fast-fail LAN timeout`() =
        runTest {
            secrets[SecretStore.KEY_JELLYFIN_ACCESS_TOKEN] = "tok-123"
            secrets[SecretStore.KEY_JELLYFIN_USER_ID] = "user-1"
            val tsUrl = "https://jellyfin.tail1234.ts.net"
            storedConfig =
                ServerConfigEntity(
                    key = JellyfinAuthManager.CONFIG_KEY_JELLYFIN,
                    baseUrl = "",
                    username = "rob",
                    extraJson =
                        json.encodeToString(
                            JellyfinExtraConfig.serializer(),
                            JellyfinExtraConfig(
                                userId = "user-1",
                                serverName = "Home JF",
                                tailscaleUrl = tsUrl,
                                connectionMode = JellyfinExtraConfig.CONNECTION_MODE_AUTO,
                            ),
                        ),
                    isEnabled = true,
                )

            val session = authManager.getCurrentSession()
            assertNotNull(session)
            assertEquals(tsUrl, session!!.baseUrl)
            assertEquals(tsUrl, session.tailscaleUrl)

            val dlUrl = JellyfinDownloadUrlBuilder.buildUrlForFormat(session.baseUrl, "item-9", JellyfinDownloadFormat.ORIGINAL)
            assertTrue(dlUrl.startsWith(tsUrl))

            val candidates = listOf("http://192.168.1.50:8096", tsUrl)
            assertEquals(
                JellyfinAuthManager.FAST_FAIL_LAN_CONNECT_TIMEOUT_SECONDS,
                JellyfinAuthManager.candidateConnectTimeoutSeconds("http://192.168.1.50:8096", candidates),
            )
            assertNull(JellyfinAuthManager.candidateConnectTimeoutSeconds(tsUrl, candidates))
        }

    @Test
    fun `working endpoint cache prioritizes cached candidate for 5 minutes and clears on mismatch`() {
        var fakeTime = 1_000L
        authManager.nowMs = { fakeTime }
        val lan = "http://192.168.1.50:8096"
        val ts = "http://100.64.0.10:8096"
        val candidates = listOf(lan, ts)

        authManager.recordWorkingBaseUrl(lan, ts, ts)
        assertEquals(listOf(ts, lan), authManager.prioritizeCachedEndpoint(lan, ts, candidates))

        // After TTL expires, original ordering returns
        fakeTime += JellyfinAuthManager.ENDPOINT_CACHE_TTL_MS + 1L
        assertEquals(candidates, authManager.prioritizeCachedEndpoint(lan, ts, candidates))

        // Clearing matching URL resets cache
        authManager.recordWorkingBaseUrl(lan, ts, ts)
        authManager.clearCachedBaseUrlIfMatches(ts)
        assertEquals(candidates, authManager.prioritizeCachedEndpoint(lan, ts, candidates))
    }

    @Test
    fun `repository builds artwork and playback stream URLs from resolved tailscale endpoint without wiping token on 403`() =
        runTest {
            val tsBase = tsServer.url("").toString().trimEnd('/')
            secrets[SecretStore.KEY_JELLYFIN_ACCESS_TOKEN] = "tok-xyz"
            secrets[SecretStore.KEY_JELLYFIN_USER_ID] = "user-7"
            storedConfig =
                ServerConfigEntity(
                    key = JellyfinAuthManager.CONFIG_KEY_JELLYFIN,
                    baseUrl = "",
                    username = "rob",
                    extraJson =
                        json.encodeToString(
                            JellyfinExtraConfig.serializer(),
                            JellyfinExtraConfig(
                                userId = "user-7",
                                serverName = "Home JF",
                                tailscaleUrl = tsBase,
                                connectionMode = JellyfinExtraConfig.CONNECTION_MODE_TAILSCALE,
                            ),
                        ),
                    isEnabled = true,
                )

            val repo = JellyfinRepository(authManager)

            tsServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """{"Id":"m1","Name":"Matrix","Type":"Movie","ImageTags":{"Primary":"p1"},""" +
                            """"MediaSources":[{"Id":"src1","SupportsDirectPlay":true}]}""",
                    ),
            )
            val detail = repo.getItemDetail("m1")
            assertTrue(detail is JellyfinResult.Success)
            val item = (detail as JellyfinResult.Success).data
            assertTrue(item.primaryImageUrl!!.startsWith(tsBase))

            tsServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """{"PlaySessionId":"ps1","MediaSources":[{"Id":"src1","SupportsDirectPlay":true}]}""",
                    ),
            )
            val plan = repo.resolvePlaybackPlan("m1")
            assertTrue(plan is JellyfinResult.Success)
            assertTrue((plan as JellyfinResult.Success).data.streamUrl.startsWith(tsBase))

            // 403 must NOT wipe stored token
            tsServer.enqueue(MockResponse().setResponseCode(403))
            val forbidden = repo.getItemDetail("m1")
            assertTrue(forbidden is JellyfinResult.Error)
            assertEquals("tok-xyz", secrets[SecretStore.KEY_JELLYFIN_ACCESS_TOKEN])
        }
}
