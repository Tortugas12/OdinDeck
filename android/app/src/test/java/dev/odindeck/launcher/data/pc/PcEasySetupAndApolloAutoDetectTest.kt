package dev.odindeck.launcher.data.pc

import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
import dev.odindeck.launcher.data.session.GameLaunchCoordinator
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
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import kotlin.concurrent.thread

class PcEasySetupAndApolloAutoDetectTest {
    private lateinit var server: MockWebServer
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

    private class MemorySecretStore : SecretStore {
        private val store = mutableMapOf<String, String>()

        override fun get(key: String): String? = store[key]

        override fun put(
            key: String,
            value: String?,
        ) {
            if (value == null) store.remove(key) else store[key] = value
        }

        override fun remove(key: String) {
            store.remove(key)
        }

        override fun clearAll() {
            store.clear()
        }
    }

    @BeforeEach
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @AfterEach
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `autoDetectUuids detects Steam Big Picture and Playnite Fullscreen with Steam fallback`() {
        val apps =
            listOf(
                ApolloAppDto(uuid = "uuid-desktop", name = "Desktop"),
                ApolloAppDto(uuid = "uuid-steam-plain", name = "Steam"),
                ApolloAppDto(uuid = "uuid-steam-bp", name = "Steam Big Picture"),
                ApolloAppDto(uuid = "uuid-playnite", name = "Playnite Fullscreen"),
            )
        val detected = ApolloAdminClient.autoDetectUuids(apps)
        assertEquals("uuid-steam-bp", detected.steamBigPictureAppUuid)
        assertEquals("uuid-playnite", detected.playniteFullscreenAppUuid)

        val fallbackDetected =
            ApolloAdminClient.autoDetectUuids(
                listOf(ApolloAppDto(uuid = "uuid-steam-only", name = "Steam Client")),
            )
        assertEquals("uuid-steam-only", fallbackDetected.steamBigPictureAppUuid)
        assertEquals("", fallbackDetected.playniteFullscreenAppUuid)
    }

    @Test
    fun `Apollo fetchApps persists auto-detected host and app UUIDs while preserving explicit overrides`() =
        runTest {
            val secrets = MemorySecretStore()
            val baseUrl = server.url("/").toString().trimEnd('/')
            val existingExtra =
                json.encodeToString(
                    ApolloAdminClient.ApolloExtraConfig.serializer(),
                    ApolloAdminClient.ApolloExtraConfig(steamBigPictureAppUuid = "manual-override-bp"),
                )
            val configDao = mockk<ServerConfigDao>(relaxed = true)
            coEvery { configDao.getByKey(ApolloAdminClient.CONFIG_KEY_APOLLO) } returns
                ServerConfigEntity(
                    key = ApolloAdminClient.CONFIG_KEY_APOLLO,
                    baseUrl = baseUrl,
                    hostIp = "192.168.1.40",
                    extraJson = existingExtra,
                    isEnabled = true,
                )

            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """
                        {
                          "host_uuid": "HOST-999",
                          "host_name": "OdinPC",
                          "apps": [
                            {"uuid": "auto-steam-bp", "name": "Steam Big Picture"},
                            {"uuid": "auto-playnite-fs", "name": "Playnite Fullscreen"}
                          ]
                        }
                        """.trimIndent(),
                    ),
            )

            val client = ApolloAdminClient(OkHttpClient(), json, secrets, configDao)
            val result = client.fetchApps()
            assertTrue(result.isSuccess)

            val upsertSlot = slot<ServerConfigEntity>()
            coVerify { configDao.upsert(capture(upsertSlot)) }
            val savedExtra = client.decodeExtra(upsertSlot.captured.extraJson)
            assertEquals("HOST-999", savedExtra.hostUuid)
            assertEquals("OdinPC", savedExtra.hostName)
            assertEquals("manual-override-bp", savedExtra.steamBigPictureAppUuid)
            assertEquals("auto-playnite-fs", savedExtra.playniteFullscreenAppUuid)
        }

    @Test
    fun `PcDiscoveryClient pairs with formatted 6-digit code and rejects 401 unauthorized`() {
        val baseUrl = server.url("/").toString().trimEnd('/')
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "ok": true,
                      "token": "secret-lan-token-123",
                      "port": 47995,
                      "lanIp": "192.168.1.50",
                      "tailscaleIp": "100.88.12.34",
                      "macAddress": "AA:BB:CC:DD:EE:FF",
                      "hostName": "GAMING-RIG",
                      "steamBigPictureAppUuid": ""
                    }
                    """.trimIndent(),
                ),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"ok":false,"error":"Invalid 6-digit pairing code."}"""),
        )

        val discovery = PcDiscoveryClient(OkHttpClient(), json)
        val okRes = discovery.pairWithCode("192.168.1.50", 47995, "482-917", baseUrlOverride = baseUrl)
        assertTrue(okRes.isSuccess)
        val pair = okRes.getOrThrow()
        assertEquals("secret-lan-token-123", pair.token)
        assertEquals("100.88.12.34", pair.tailscaleIp)
        assertEquals("AA:BB:CC:DD:EE:FF", pair.macAddress)
        assertEquals("GAMING-RIG", pair.hostName)

        val sentReq = server.takeRequest()
        assertEquals("/api/v1/pair", sentReq.path)
        assertTrue(sentReq.body.readUtf8().contains("482917"))

        val failRes = discovery.pairWithCode("192.168.1.50", 47995, "000000", baseUrlOverride = baseUrl)
        assertTrue(failRes.isFailure)
        val failMsg = failRes.exceptionOrNull()?.message.orEmpty()
        assertTrue(failMsg.contains("Invalid 6-digit pairing code"))

        val badLen = discovery.pairWithCode("192.168.1.50", 47995, "123")
        assertTrue(badLen.isFailure)
    }

    @Test
    fun `PcDiscoveryClient discovers UDP responder on loopback`() {
        val responderSocket = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        val boundPort = responderSocket.localPort
        val responderThread =
            thread(start = true) {
                responderSocket.use { sock ->
                    sock.soTimeout = 2_000
                    val buf = ByteArray(512)
                    val packet = DatagramPacket(buf, buf.size)
                    runCatching {
                        sock.receive(packet)
                        val probe = String(packet.data, 0, packet.length, Charsets.UTF_8).trim()
                        if (probe == PcDiscoveryClient.DISCOVERY_PROBE) {
                            val reply =
                                """{"hostName":"DESK-PC","lanIp":"192.168.1.77","tailscaleIp":"100.70.0.5","port":47995}"""
                                    .toByteArray(Charsets.UTF_8)
                            sock.send(DatagramPacket(reply, reply.size, packet.address, packet.port))
                        }
                    }
                }
            }

        val discovery = PcDiscoveryClient(OkHttpClient(), json)
        val hosts = discovery.discoverHostsOnLan(timeoutMs = 800, discoveryPort = boundPort, broadcastHost = "127.0.0.1")
        responderThread.join(1_500)

        assertEquals(1, hosts.size)
        assertEquals("DESK-PC", hosts.first().hostName)
        assertEquals("192.168.1.77", hosts.first().lanIp)
        assertEquals("100.70.0.5", hosts.first().tailscaleIp)
        assertEquals(47995, hosts.first().port)
    }

    @Test
    fun `GameLaunchCoordinator falls back to Apollo apps when Playnite Bridge is unreachable`() =
        runTest {
            val gameDao = mockk<GameDao>(relaxed = true)
            val serverConfigDao = mockk<ServerConfigDao>(relaxed = true)
            val playniteClient = mockk<PlayniteBridgeClient>(relaxed = true)
            val apolloClient = mockk<ApolloAdminClient>(relaxed = true)

            coEvery { playniteClient.syncPcLibrary() } returns Result.failure(IllegalStateException("Connection refused"))
            coEvery { apolloClient.isConfigured() } returns true
            coEvery { apolloClient.fetchApps() } returns
                Result.success(
                    ApolloAppsResponse(
                        hostUuid = "H1",
                        hostName = "PC",
                        apps = listOf(ApolloAppDto(uuid = "A1", name = "Steam Big Picture")),
                    ),
                )
            coEvery { playniteClient.syncApolloFallbackApps(any()) } returns 1

            val coordinator =
                GameLaunchCoordinator(
                    gameDao = gameDao,
                    serverConfigDao = serverConfigDao,
                    downloadQueueManager = mockk(relaxed = true),
                    artemisLauncher = mockk(relaxed = true),
                    apolloClient = apolloClient,
                    playniteClient = playniteClient,
                    wolSender = mockk(relaxed = true),
                    emulatorRegistry = mockk(relaxed = true),
                    emulatorIntentBuilder = mockk(relaxed = true),
                    saveSyncEngine = mockk(relaxed = true),
                    privateRomMover = mockk(relaxed = true),
                )

            val summary = coordinator.syncPcLibrary().getOrThrow()
            assertTrue(summary.isApolloOnlyFallback)
            assertEquals(1, summary.gameCount)
            assertTrue(summary.message.contains("Apollo: 1 apps synced"))
            assertTrue(summary.message.contains("Connection refused"))

            // When both fail, coordinator returns Result.failure with both reasons
            coEvery { playniteClient.isConfigured() } returns true
            coEvery { apolloClient.fetchApps() } returns Result.failure(IllegalStateException("Apollo timeout"))
            val bothFail = coordinator.syncPcLibrary()
            assertFalse(bothFail.isSuccess)
            val errMsg = bothFail.exceptionOrNull()?.message.orEmpty()
            assertTrue(errMsg.contains("Apollo timeout"))
        }

    @Test
    fun `parseServerInfoXml and fetchServerInfo extract uniqueid and hostname and persist into ApolloExtraConfig`() =
        runTest {
            val xml =
                """
                <?xml version="1.0" encoding="utf-8"?>
                <root status_code="200">
                  <hostname>Odin-Gaming-Rig</hostname>
                  <uniqueid>A1B2C3D4-E5F6-7890-ABCD-EF1234567890</uniqueid>
                </root>
                """.trimIndent()

            val parsed = ApolloAdminClient.parseServerInfoXml(xml)
            assertEquals("A1B2C3D4-E5F6-7890-ABCD-EF1234567890", parsed?.hostUuid)
            assertEquals("Odin-Gaming-Rig", parsed?.hostName)
            assertEquals(null, ApolloAdminClient.parseServerInfoXml("<root><hostname>NoId</hostname></root>"))

            val secrets = MemorySecretStore()
            val baseUrl = server.url("/").toString().trimEnd('/')
            val configDao = mockk<ServerConfigDao>(relaxed = true)
            coEvery { configDao.getByKey(ApolloAdminClient.CONFIG_KEY_APOLLO) } returns
                ServerConfigEntity(
                    key = ApolloAdminClient.CONFIG_KEY_APOLLO,
                    baseUrl = baseUrl,
                    hostIp = "192.168.1.40",
                    isEnabled = true,
                )
            server.enqueue(MockResponse().setResponseCode(200).setBody(xml))

            val client = ApolloAdminClient(OkHttpClient(), json, secrets, configDao)
            val res = client.fetchServerInfo(baseUrlOverride = baseUrl)
            assertTrue(res.isSuccess)
            assertEquals("A1B2C3D4-E5F6-7890-ABCD-EF1234567890", res.getOrThrow().hostUuid)
            assertEquals("Odin-Gaming-Rig", res.getOrThrow().hostName)

            val upsertSlot = slot<ServerConfigEntity>()
            coVerify { configDao.upsert(capture(upsertSlot)) }
            val savedExtra = client.decodeExtra(upsertSlot.captured.extraJson)
            assertEquals("A1B2C3D4-E5F6-7890-ABCD-EF1234567890", savedExtra.hostUuid)
            assertEquals("Odin-Gaming-Rig", savedExtra.hostName)
        }

    @Test
    fun `ArtemisLauncher auto-fetches hostUuid from serverinfo and refuses blank UUID launches`() =
        runTest {
            val pm = mockk<android.content.pm.PackageManager>()
            io.mockk.every { pm.getPackageInfo("com.limelight.root.noir", 0) } returns android.content.pm.PackageInfo()
            val trampoline = android.content.pm.ActivityInfo()
            trampoline.exported = true
            io.mockk.every { pm.getActivityInfo(any(), any<Int>()) } returns trampoline
            val context = mockk<android.content.Context>(relaxed = true)
            io.mockk.every { context.packageManager } returns pm

            val apolloClient = mockk<ApolloAdminClient>(relaxed = true)
            val playniteClient = mockk<PlayniteBridgeClient>(relaxed = true)
            coEvery { apolloClient.getExtraConfig() } returns ApolloAdminClient.ApolloExtraConfig()
            coEvery { apolloClient.fetchApps() } returns
                Result.success(
                    ApolloAppsResponse(
                        hostUuid = "",
                        hostName = "",
                        apps = listOf(ApolloAppDto(uuid = "APP-UUID-7", name = "Hades II")),
                    ),
                )
            coEvery { apolloClient.fetchServerInfo() } returns
                Result.success(ApolloServerInfo(hostUuid = "SERVERINFO-UUID-99", hostName = "MyPC"))

            val game =
                dev.odindeck.launcher.core.model.GameItem(
                    id = "pc_1",
                    remoteId = "1",
                    platformId = PlayniteBridgeClient.PC_PLATFORM_ID,
                    platformSlug = PlayniteBridgeClient.PC_PLATFORM_SLUG,
                    sourceType = dev.odindeck.launcher.core.model.SourceType.PLAYNITE_PC,
                    title = "Hades II",
                    sortTitle = "Hades II",
                    isInstalled = true,
                    apolloAppUuid = "APP-UUID-7",
                    apolloAppId = "42",
                )

            val launcher = ArtemisLauncher(context, apolloClient, playniteClient, mockk(relaxed = true))
            val resolvedLaunch = launcher.preparePcGameLaunch(game)
            assertTrue(resolvedLaunch is ArtemisLauncher.PcLaunchResult.LaunchedIntent)
            coVerify(exactly = 1) { apolloClient.fetchServerInfo() }

            // When serverinfo also fails and hostUuid remains blank, refuse to build trampoline intent
            coEvery { apolloClient.fetchServerInfo() } returns Result.failure(IllegalStateException("unreachable"))
            val blocked = launcher.preparePcGameLaunch(game)
            assertTrue(blocked is ArtemisLauncher.PcLaunchResult.Error)
            assertTrue((blocked as ArtemisLauncher.PcLaunchResult.Error).message.contains("47989/serverinfo"))
        }
}
