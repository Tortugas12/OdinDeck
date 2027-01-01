package dev.odindeck.launcher.data.pc

import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import dev.odindeck.launcher.core.display.PcHotkey
import dev.odindeck.launcher.core.model.ControllerSupport
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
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
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class PcStreamingTest {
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
    fun `authenticates with Apollo via cookie login and parses GET api apps`() =
        runTest {
            val secrets = MemorySecretStore()
            secrets.put(SecretStore.KEY_APOLLO_PASSWORD, "secretpass")
            val baseUrl = server.url("/").toString().trimEnd('/')

            val configDao = mockk<ServerConfigDao>(relaxed = true)
            coEvery { configDao.getByKey(ApolloAdminClient.CONFIG_KEY_APOLLO) } returns
                ServerConfigEntity(
                    key = ApolloAdminClient.CONFIG_KEY_APOLLO,
                    baseUrl = baseUrl,
                    username = "admin",
                    isEnabled = true,
                )

            // First /api/apps returns 401 -> triggers /api/login -> retries /api/apps with cookie
            server.enqueue(MockResponse().setResponseCode(401))
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("Set-Cookie", "auth=apollo_session_xyz; Path=/; HttpOnly")
                    .setBody("""{"status":"ok"}"""),
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """
                        {
                          "host_uuid": "HOST-UUID-001",
                          "host_name": "LivingRoom-PC",
                          "current_app": null,
                          "apps": [
                            {"uuid": "11111111-2222-3333-4444-555555555555", "name": "Hades II", "id": "42"}
                          ]
                        }
                        """.trimIndent(),
                    ),
            )

            val client = ApolloAdminClient(OkHttpClient(), json, secrets, configDao)
            val result = client.fetchApps()
            assertTrue(result.isSuccess)
            val appsResp = result.getOrThrow()
            assertEquals("HOST-UUID-001", appsResp.hostUuid)
            assertEquals(1, appsResp.apps.size)
            assertEquals("Hades II", appsResp.apps.first().name)

            // Verify no HTTP Basic Auth was sent and cookie was attached on retry
            server.takeRequest() // initial 401
            val loginReq = server.takeRequest()
            assertEquals("/api/login", loginReq.path)
            assertNull(loginReq.getHeader("Authorization"))
            val retryReq = server.takeRequest()
            assertTrue(retryReq.getHeader("Cookie").orEmpty().contains("auth=apollo_session_xyz"))
        }

    @Test
    fun `maps Playnite games deterministically to Apollo apps and normalizes controller support`() {
        val client =
            PlayniteBridgeClient(
                lanClient = OkHttpClient(),
                json = json,
                secretStore = MemorySecretStore(),
                serverConfigDao = mockk(relaxed = true),
                platformDao = mockk(relaxed = true),
                gameDao = mockk(relaxed = true),
                apolloClient = mockk(relaxed = true),
            )

        val dto =
            PlayniteGameDto(
                id = "AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE",
                name = "Hades II",
                isInstalled = true,
                source = "Steam",
                steamAppId = "1145350",
                controllerSupport = "UNKNOWN",
                rawFeatures = listOf("Single Player", "Full Controller Support"),
                hasCover = true,
                lastActivity = "2026-11-28T20:14:00Z",
            )
        val apolloApp =
            ApolloAppDto(
                uuid = "AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE",
                name = "Hades II",
                id = "77",
            )

        val entity =
            client.mapPlayniteGame(
                dto = dto,
                baseUrl = "http://192.168.1.20:47995",
                apolloByUuid = mapOf(apolloApp.uuid to apolloApp),
                apolloByName = emptyMap(),
                existing = null,
                now = 1000L,
            )
        assertEquals("pc_AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE", entity.id)
        assertEquals(ControllerSupport.FULL.name, entity.controllerSupport)
        assertEquals("AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE", entity.apolloAppUuid)
        assertEquals("77", entity.apolloAppId)
        assertEquals("1145350", entity.steamAppId)
    }

    @Test
    fun `builds Artemis ShortcutTrampoline intent with AppId strictly as String`() {
        val context = mockk<Context>(relaxed = true)
        val launcher =
            ArtemisLauncher(
                context = context,
                apolloClient = mockk(relaxed = true),
                playniteClient = mockk(relaxed = true),
                usbAnywhereClient = mockk(relaxed = true),
            )

        val target =
            ArtemisLauncher.LaunchTarget(
                hostUuid = "HOST-UUID-123",
                hostName = "Gaming-PC",
                appUuid = "APP-UUID-456",
                appId = "1042",
                appName = "Hades II",
                hdr = true,
            )
        // Verify constants and package priority order
        assertEquals("com.limelight.ShortcutTrampoline", ArtemisLauncher.TRAMPOLINE_CLASS)
        assertEquals("com.limelight.root.noir", ArtemisLauncher.ARTEMIS_PACKAGES.first())
        assertEquals("1042", target.appId)
        assertTrue(target.appId is String)
        // Ensure buildTrampolineIntent does not throw under JVM unit test defaults
        launcher.buildTrampolineIntent("com.limelight.noir", target)
    }

    @Test
    fun `builds valid 102-byte Wake-on-LAN magic packet`() {
        val sender = WakeOnLanSender()
        val packet = sender.buildMagicPacket("AA:BB:CC:DD:EE:FF")
        assertEquals(102, packet.size)
        for (i in 0 until 6) {
            assertEquals(0xFF.toByte(), packet[i])
        }
        val expectedMac =
            byteArrayOf(
                0xAA.toByte(),
                0xBB.toByte(),
                0xCC.toByte(),
                0xDD.toByte(),
                0xEE.toByte(),
                0xFF.toByte(),
            )
        for (rep in 0 until 16) {
            val base = 6 + rep * 6
            for (b in 0 until 6) {
                assertEquals(expectedMac[b], packet[base + b])
            }
        }
    }

    @Test
    fun `Apollo login sends exact application json Content-Type without charset and surfaces non-2xx error body`() =
        runTest {
            val secrets = MemorySecretStore()
            val baseUrl = server.url("/").toString().trimEnd('/')
            val configDao = mockk<ServerConfigDao>(relaxed = true)
            val client = ApolloAdminClient(OkHttpClient(), json, secrets, configDao)

            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"status":"ok"}"""))
            val ok = client.login(baseUrl, "admin", "pass123")
            assertTrue(ok.isSuccess)
            val loginReq = server.takeRequest()
            val contentType = loginReq.getHeader("Content-Type").orEmpty()
            assertEquals("application/json", contentType)
            assertFalse(contentType.contains("charset", ignoreCase = true))

            server.enqueue(
                MockResponse()
                    .setResponseCode(400)
                    .setBody("""{"error":"Content-Type must be application/json"}"""),
            )
            val fail = client.login(baseUrl, "admin", "pass123")
            assertTrue(fail.isFailure)
            val msg = fail.exceptionOrNull()?.message.orEmpty()
            assertTrue(msg.contains("HTTP 400"))
            assertTrue(msg.contains("Content-Type must be application/json"))

            assertEquals(400, ErrorUnwrapper.mapHttpCode(400).httpCode)
            assertTrue(ErrorUnwrapper.mapHttpCode(400).message.contains("400"))
        }

    @Test
    fun `Apollo fetchApps falls back to Sunshine HTTP Basic Auth when api login returns 404`() =
        runTest {
            val secrets = MemorySecretStore()
            secrets.put(SecretStore.KEY_APOLLO_PASSWORD, "sunshinepass")
            val baseUrl = server.url("/").toString().trimEnd('/')
            val configDao = mockk<ServerConfigDao>(relaxed = true)
            coEvery { configDao.getByKey(ApolloAdminClient.CONFIG_KEY_APOLLO) } returns
                ServerConfigEntity(
                    key = ApolloAdminClient.CONFIG_KEY_APOLLO,
                    baseUrl = baseUrl,
                    username = "sunshine",
                    isEnabled = true,
                )

            // 1. Initial GET /api/apps -> 401
            server.enqueue(MockResponse().setResponseCode(401).setBody("Unauthorized"))
            // 2. POST /api/login -> 404 (standard Sunshine has no /api/login)
            server.enqueue(MockResponse().setResponseCode(404).setBody("Not Found"))
            // 3. Fallback GET /api/apps with Basic Auth -> 200
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """
                        {
                          "host_uuid": "SUNSHINE-UUID-1",
                          "host_name": "Sunshine-PC",
                          "apps": [{"uuid": "app-1", "name": "Desktop"}]
                        }
                        """.trimIndent(),
                    ),
            )

            val client = ApolloAdminClient(OkHttpClient(), json, secrets, configDao)
            val result = client.fetchApps()
            assertTrue(result.isSuccess)
            assertEquals("SUNSHINE-UUID-1", result.getOrThrow().hostUuid)
            assertEquals(1, result.getOrThrow().apps.size)

            server.takeRequest() // initial 401
            assertEquals("/api/login", server.takeRequest().path)
            val basicReq = server.takeRequest()
            assertEquals("/api/apps", basicReq.path)
            assertTrue(basicReq.getHeader("Authorization").orEmpty().startsWith("Basic "))
        }

    @Test
    fun `PlayniteBridgeClient sends authenticated mouse move, click, and hotkey payloads`() =
        runTest {
            val secrets = MemorySecretStore()
            secrets.put(SecretStore.KEY_PLAYNITE_TOKEN, "bridge_token_abc")
            val baseUrl = server.url("/").toString().trimEnd('/')
            val configDao = mockk<ServerConfigDao>(relaxed = true)
            coEvery { configDao.getByKey(PlayniteBridgeClient.CONFIG_KEY_PLAYNITE) } returns
                ServerConfigEntity(
                    key = PlayniteBridgeClient.CONFIG_KEY_PLAYNITE,
                    baseUrl = baseUrl,
                    isEnabled = true,
                )

            val client =
                PlayniteBridgeClient(
                    lanClient = OkHttpClient(),
                    json = json,
                    secretStore = secrets,
                    serverConfigDao = configDao,
                    platformDao = mockk(relaxed = true),
                    gameDao = mockk(relaxed = true),
                    apolloClient = mockk(relaxed = true),
                )

            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true,"message":"Moved"}"""))
            val moveResult = client.sendMouseMove(18, -12)
            assertTrue(moveResult.isSuccess)
            val moveReq = server.takeRequest()
            assertEquals("POST", moveReq.method)
            assertEquals("/api/v1/input/mouse/move", moveReq.path)
            assertEquals("Bearer bridge_token_abc", moveReq.getHeader("Authorization"))
            assertEquals("""{"dx":18,"dy":-12}""", moveReq.body.readUtf8())

            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true,"message":"Clicked right"}"""))
            val clickResult = client.sendMouseClick(rightClick = true)
            assertTrue(clickResult.isSuccess)
            val clickReq = server.takeRequest()
            assertEquals("POST", clickReq.method)
            assertEquals("/api/v1/input/mouse/click", clickReq.path)
            assertEquals("Bearer bridge_token_abc", clickReq.getHeader("Authorization"))
            assertEquals("""{"button":"right"}""", clickReq.body.readUtf8())

            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true,"message":"Sent ALT_TAB"}"""))
            val hotkeyResult = client.sendHotkey("ALT_TAB")
            assertTrue(hotkeyResult.isSuccess)
            val hotkeyReq = server.takeRequest()
            assertEquals("POST", hotkeyReq.method)
            assertEquals("/api/v1/input/hotkey", hotkeyReq.path)
            assertEquals("Bearer bridge_token_abc", hotkeyReq.getHeader("Authorization"))
            assertEquals("""{"hotkey":"ALT_TAB"}""", hotkeyReq.body.readUtf8())
        }

    @Test
    fun `unconfigured PlayniteBridgeClient fails and PcInputDispatcher rate-limits offline banners`() =
        runTest {
            val configDao = mockk<ServerConfigDao>(relaxed = true)
            coEvery { configDao.getByKey(PlayniteBridgeClient.CONFIG_KEY_PLAYNITE) } returns null
            val client =
                PlayniteBridgeClient(
                    lanClient = OkHttpClient(),
                    json = json,
                    secretStore = MemorySecretStore(),
                    serverConfigDao = configDao,
                    platformDao = mockk(relaxed = true),
                    gameDao = mockk(relaxed = true),
                    apolloClient = mockk(relaxed = true),
                )

            assertTrue(client.sendMouseMove(10, 5).isFailure)
            assertTrue(client.sendMouseClick(rightClick = false).isFailure)
            assertTrue(client.sendHotkey("ESC").isFailure)

            var nowMs = 10_000L
            val dispatcher = PcInputDispatcher(playniteBridgeClient = client, clockMs = { nowMs })
            val banners = mutableListOf<String>()

            dispatcher.sendHotkey(PcHotkey.ESC) { banners.add(it) }
            assertEquals(1, banners.size)
            assertEquals(PcInputDispatcher.OFFLINE_BANNER_MESSAGE, banners.first())

            // Within 5-second cooldown: suppressed
            nowMs = 14_999L
            dispatcher.sendClick(rightClick = true) { banners.add(it) }
            assertEquals(1, banners.size)

            // At/after 5-second cooldown: allowed again
            nowMs = 15_000L
            dispatcher.sendHotkey(PcHotkey.ALT_TAB) { banners.add(it) }
            assertEquals(2, banners.size)
        }

    @Test
    fun `ArtemisLauncher refuses silent fallback when selected client is uninstalled and enforces AppId for Moonlight`() =
        runTest {
            val pm = mockk<PackageManager>()
            every { pm.getPackageInfo(any<String>(), any<Int>()) } throws PackageManager.NameNotFoundException("not installed")
            every { pm.getPackageInfo("com.limelight", any<Int>()) } returns PackageInfo()
            every { pm.getActivityInfo(any(), any<Int>()) } returns ActivityInfo().apply { exported = true }

            val context = mockk<Context>(relaxed = true)
            every { context.packageManager } returns pm

            val apolloClient = mockk<ApolloAdminClient>(relaxed = true)
            val launcher =
                ArtemisLauncher(
                    context = context,
                    apolloClient = apolloClient,
                    playniteClient = mockk(relaxed = true),
                    usbAnywhereClient = mockk(relaxed = true),
                )

            val game =
                GameItem(
                    id = "pc_1",
                    remoteId = "remote_1",
                    platformId = "pc",
                    platformSlug = "pc_streaming",
                    sourceType = SourceType.PLAYNITE_PC,
                    title = "Hades II",
                    sortTitle = "Hades II",
                    isInstalled = true,
                    apolloAppUuid = "uuid-hades",
                    apolloAppId = null,
                )

            // 1. Explicit DELOS selected while only Moonlight is installed -> explicit error, no silent fallback
            coEvery { apolloClient.getExtraConfig() } returns
                ApolloAdminClient.ApolloExtraConfig(
                    hostUuid = "HOST-1",
                    pcStreamingClientId = PcStreamingClientRegistry.CLIENT_DELOS,
                )
            val missingResult = launcher.preparePcGameLaunch(game)
            assertTrue(missingResult is ArtemisLauncher.PcLaunchResult.Error)
            assertTrue((missingResult as ArtemisLauncher.PcLaunchResult.Error).message.contains("DELOS"))

            // 2. Explicit Moonlight selected with missing AppId -> explicit AppId required error
            coEvery { apolloClient.getExtraConfig() } returns
                ApolloAdminClient.ApolloExtraConfig(
                    hostUuid = "HOST-1",
                    pcStreamingClientId = PcStreamingClientRegistry.CLIENT_MOONLIGHT,
                )
            coEvery { apolloClient.fetchApps() } returns
                Result.success(
                    ApolloAppsResponse(
                        hostUuid = "HOST-1",
                        hostName = "Gaming-PC",
                        apps = listOf(ApolloAppDto(uuid = "uuid-hades", name = "Hades II", id = null)),
                    ),
                )
            val missingAppIdResult = launcher.preparePcGameLaunch(game)
            assertTrue(missingAppIdResult is ArtemisLauncher.PcLaunchResult.Error)
            assertTrue((missingAppIdResult as ArtemisLauncher.PcLaunchResult.Error).message.contains("AppId"))

            // 3. Explicit Moonlight selected with AppId resolved from ApolloAppsResponse -> launches cleanly
            coEvery { apolloClient.fetchApps() } returns
                Result.success(
                    ApolloAppsResponse(
                        hostUuid = "HOST-1",
                        hostName = "Gaming-PC",
                        apps = listOf(ApolloAppDto(uuid = "uuid-hades", name = "Hades II", id = "1042")),
                    ),
                )
            val okResult = launcher.preparePcGameLaunch(game)
            assertTrue(okResult is ArtemisLauncher.PcLaunchResult.LaunchedIntent)
            assertEquals("Moonlight", (okResult as ArtemisLauncher.PcLaunchResult.LaunchedIntent).clientDisplayName)

            // 4. Ultra-wide 32:9 route with blank AppId for Moonlight -> fails explicitly instead of blank AppId
            coEvery { apolloClient.fetchApps() } returns
                Result.success(
                    ApolloAppsResponse(
                        hostUuid = "HOST-1",
                        hostName = "Gaming-PC",
                        apps =
                            listOf(
                                ApolloAppDto(uuid = "uuid-hades", name = "Hades II", id = "1042"),
                                ApolloAppDto(uuid = "uuid-uw", name = "Desktop 32:9", id = ""),
                            ),
                    ),
                )
            val uwError = launcher.preparePcGameLaunch(game, ultraWideConfiguredUuid = "uuid-uw")
            assertTrue(uwError is ArtemisLauncher.PcLaunchResult.Error)
            assertTrue((uwError as ArtemisLauncher.PcLaunchResult.Error).message.contains("AppId"))
        }

    @Test
    fun `a PC launch that cannot work neither starts nor installs anything on the PC`() =
        runTest {
            val trampoline = ActivityInfo().apply { exported = true }
            val pm = mockk<PackageManager>()
            every { pm.getPackageInfo(any<String>(), any<Int>()) } throws PackageManager.NameNotFoundException("not installed")
            every { pm.getPackageInfo("com.limelight", any<Int>()) } returns PackageInfo()
            every { pm.getActivityInfo(any(), any<Int>()) } returns trampoline
            val context = mockk<Context>(relaxed = true)
            every { context.packageManager } returns pm
            val apolloClient = mockk<ApolloAdminClient>(relaxed = true)
            coEvery { apolloClient.getExtraConfig() } returns ApolloAdminClient.ApolloExtraConfig(hostUuid = "HOST-1")
            val playniteClient = mockk<PlayniteBridgeClient>(relaxed = true)
            val launcher = ArtemisLauncher(context, apolloClient, playniteClient, mockk(relaxed = true))
            val game =
                GameItem(
                    id = "pc_1",
                    remoteId = "remote_1",
                    platformId = "pc",
                    platformSlug = "pc_streaming",
                    sourceType = SourceType.PLAYNITE_PC,
                    title = "Hades II",
                    sortTitle = "Hades II",
                    isInstalled = true,
                    apolloAppUuid = "uuid-hades",
                )

            coEvery { apolloClient.fetchApps() } returns Result.success(ApolloAppsResponse(hostUuid = "HOST-1", hostName = "Gaming-PC"))
            val notInstalled = launcher.preparePcGameLaunch(game.copy(isInstalled = false, apolloAppUuid = null))
            val viaPlaynite = launcher.preparePcGameLaunch(game.copy(apolloAppUuid = null))
            assertTrue(notInstalled is ArtemisLauncher.PcLaunchResult.Error)
            assertTrue(viaPlaynite is ArtemisLauncher.PcLaunchResult.Error)
            coVerify(exactly = 0) { playniteClient.triggerRemoteInstall(any()) }
            coVerify(exactly = 0) { playniteClient.triggerRemoteLaunch(any()) }

            // The client is installed, but other apps may not start its shortcut entry point
            trampoline.exported = false
            val closed = launcher.preparePcGameLaunch(game.copy(apolloAppId = "1042"))
            assertTrue((closed as ArtemisLauncher.PcLaunchResult.Error).message.contains("Could not launch Moonlight"))
        }
}
