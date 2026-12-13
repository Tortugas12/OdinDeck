package dev.odindeck.launcher.data.jellyfin

import dev.odindeck.launcher.core.network.ErrorUnwrapper
import dev.odindeck.launcher.core.network.TlsHelper
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class Rev49JellyfinDataTest {
    private lateinit var server: MockWebServer
    private lateinit var secretStore: InMemorySecretStore
    private lateinit var serverConfigDao: FakeServerConfigDao
    private lateinit var authManager: JellyfinAuthManager
    private lateinit var repository: JellyfinRepository

    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
            encodeDefaults = true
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

    private class FakeServerConfigDao : ServerConfigDao {
        private val store = MutableStateFlow<Map<String, ServerConfigEntity>>(emptyMap())

        override fun observeAll(): Flow<List<ServerConfigEntity>> = store.map { it.values.toList() }

        override fun observeByKey(key: String): Flow<ServerConfigEntity?> = store.map { it[key] }

        override suspend fun getByKey(key: String): ServerConfigEntity? = store.value[key]

        override suspend fun upsert(config: ServerConfigEntity) {
            store.value = store.value + (config.key to config)
        }
    }

    @BeforeEach
    fun setUp() {
        server = MockWebServer()
        server.start()
        secretStore = InMemorySecretStore()
        serverConfigDao = FakeServerConfigDao()
        val client = OkHttpClient()
        authManager =
            JellyfinAuthManager(
                defaultClient = client,
                lanClient = client,
                json = json,
                secretStore = secretStore,
                serverConfigDao = serverConfigDao,
                deviceNameProvider = { "Odin3Pro" },
                appVersion = "1.6.1",
            )
        repository = JellyfinRepository(authManager)
    }

    @AfterEach
    fun tearDown() {
        runCatching { server.shutdown() }
    }

    private fun baseUrl(): String = server.url("/").toString().trimEnd('/')

    private suspend fun seedAuthenticatedSession(token: String = "jf_tok_123") {
        secretStore.put(SecretStore.KEY_JELLYFIN_ACCESS_TOKEN, token)
        secretStore.put(SecretStore.KEY_JELLYFIN_USER_ID, "user-42")
        secretStore.put(SecretStore.KEY_JELLYFIN_DEVICE_ID, "dev-uuid-1")
        serverConfigDao.upsert(
            ServerConfigEntity(
                key = JellyfinAuthManager.CONFIG_KEY_JELLYFIN,
                baseUrl = baseUrl(),
                username = "alice",
                trustSelfSignedCerts = false,
                deviceId = "dev-uuid-1",
                extraJson = json.encodeToString(JellyfinExtraConfig.serializer(), JellyfinExtraConfig("user-42", "Home JF")),
                isEnabled = true,
            ),
        )
    }

    @Test
    fun `builds MediaBrowser authorization header with and without token and sanitizes quotes`() {
        val unauth =
            JellyfinAuthHeaderBuilder.build(
                deviceName = "Odin \"3\"\nPro",
                deviceId = "dev-123",
                version = "1.6.1",
                accessToken = null,
            )
        assertEquals(
            """MediaBrowser Client="OdinDeck", Device="Odin 3Pro", DeviceId="dev-123", Version="1.6.1"""",
            unauth,
        )

        val auth =
            JellyfinAuthHeaderBuilder.build(
                deviceName = "Odin3Pro",
                deviceId = "dev-123",
                version = "1.6.1",
                accessToken = "tok-999",
            )
        assertEquals(
            """MediaBrowser Client="OdinDeck", Device="Odin3Pro", DeviceId="dev-123", Version="1.6.1", Token="tok-999"""",
            auth,
        )
    }

    @Test
    fun `completes Quick Connect initiate poll exchange and persists encrypted session`() =
        runTest {
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"Secret":"qc-sec-1","Code":"482910","Authenticated":false}"""),
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"Secret":"qc-sec-1","Code":"482910","Authenticated":false}"""),
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"Secret":"qc-sec-1","Code":"482910","Authenticated":true}"""),
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"AccessToken":"qc_access_tok","ServerId":"srv-1","User":{"Id":"u-99","Name":"bob"}}"""),
            )

            val init = authManager.initiateQuickConnect(baseUrl()).getOrThrow()
            assertEquals("qc-sec-1", init.secret)
            assertEquals("482910", init.code)
            assertFalse(init.authenticated)

            assertFalse(authManager.pollQuickConnect(baseUrl(), "qc-sec-1").getOrThrow().authenticated)
            assertTrue(authManager.pollQuickConnect(baseUrl(), "qc-sec-1").getOrThrow().authenticated)

            val session =
                authManager
                    .authenticateWithQuickConnect(baseUrl(), "qc-sec-1", serverName = "LivingRoom")
                    .getOrThrow()
            assertEquals("qc_access_tok", session.accessToken)
            assertEquals("u-99", session.userId)
            assertEquals("bob", session.username)
            assertFalse(session.trustSelfSignedCerts)

            assertEquals("qc_access_tok", secretStore.get(SecretStore.KEY_JELLYFIN_ACCESS_TOKEN))
            assertEquals("u-99", secretStore.get(SecretStore.KEY_JELLYFIN_USER_ID))
            assertNotNull(secretStore.get(SecretStore.KEY_JELLYFIN_DEVICE_ID))

            val storedConfig = serverConfigDao.getByKey(JellyfinAuthManager.CONFIG_KEY_JELLYFIN)
            assertNotNull(storedConfig)
            assertFalse(storedConfig!!.trustSelfSignedCerts)
            assertTrue(storedConfig.isEnabled)

            val initReq = server.takeRequest()
            assertEquals("/QuickConnect/Initiate", initReq.path)
            assertTrue(initReq.getHeader("Authorization").orEmpty().startsWith("MediaBrowser Client=\"OdinDeck\""))
            assertEquals("/QuickConnect/Connect?secret=qc-sec-1", server.takeRequest().path)
            assertEquals("/QuickConnect/Connect?secret=qc-sec-1", server.takeRequest().path)
            val exchangeReq = server.takeRequest()
            assertEquals("/Users/AuthenticateWithQuickConnect", exchangeReq.path)
            assertTrue(exchangeReq.body.readUtf8().contains(""""Secret":"qc-sec-1""""))
        }

    @Test
    fun `authenticates with username and password and clears session on disconnect`() =
        runTest {
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"ServerName":"MediaBox","Version":"10.10.3","Id":"srv-abc"}"""),
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"AccessToken":"pw_token_1","ServerId":"srv-abc","User":{"Id":"u-7","Name":"alice"}}"""),
            )

            val probe = authManager.probeServer(baseUrl()).getOrThrow()
            assertEquals("MediaBox", probe.info.serverName)
            assertEquals("10.10.3", probe.info.version)

            val session =
                authManager
                    .authenticateByName(probe.baseUrl, "alice", "hunter2", serverName = probe.info.serverName)
                    .getOrThrow()
            assertEquals("pw_token_1", session.accessToken)
            assertEquals("u-7", session.userId)
            assertEquals("MediaBox", authManager.getCurrentSession()?.serverName)

            val probeReq = server.takeRequest()
            assertEquals("/System/Info/Public", probeReq.path)
            val authReq = server.takeRequest()
            assertEquals("/Users/AuthenticateByName", authReq.path)
            val body = authReq.body.readUtf8()
            assertTrue(body.contains(""""Username":"alice""""))
            assertTrue(body.contains(""""Pw":"hunter2""""))

            authManager.disconnect()
            assertNull(authManager.getCurrentSession())
            assertNull(secretStore.get(SecretStore.KEY_JELLYFIN_ACCESS_TOKEN))
            assertFalse(serverConfigDao.getByKey(JellyfinAuthManager.CONFIG_KEY_JELLYFIN)!!.isEnabled)
        }

    @Test
    fun `resolves Direct Play and HLS transcode playback plans with tracks`() =
        runTest {
            seedAuthenticatedSession(token = "tok-xyz")
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """
                        {
                          "PlaySessionId": "ps-direct-1",
                          "MediaSources": [
                            {
                              "Id": "ms-100",
                              "Container": "mkv",
                              "SupportsDirectPlay": true,
                              "SupportsDirectStream": true,
                              "TranscodingUrl": "/videos/item-1/master.m3u8?PlaySessionId=ps-direct-1",
                              "MediaStreams": [
                                {"Index": 0, "Type": "Video", "Codec": "hevc"},
                                {"Index": 1, "Type": "Audio", "Language": "eng", "DisplayTitle": "English 5.1", "Codec": "aac", "IsDefault": true},
                                {"Index": 2, "Type": "Subtitle", "Language": "eng", "DisplayTitle": "English SRT", "Codec": "subrip", "IsDefault": false}
                              ]
                            }
                          ]
                        }
                        """.trimIndent(),
                    ),
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """
                        {
                          "PlaySessionId": "ps-hls-2",
                          "MediaSources": [
                            {
                              "Id": "ms-200",
                              "Container": "mkv",
                              "SupportsDirectPlay": false,
                              "SupportsDirectStream": false,
                              "SupportsTranscoding": true,
                              "TranscodingUrl": "/videos/item-2/master.m3u8?api_key=tok-xyz&PlaySessionId=ps-hls-2",
                              "MediaStreams": []
                            }
                          ]
                        }
                        """.trimIndent(),
                    ),
            )

            val directRes = repository.resolvePlaybackPlan("item-1", resumePositionMs = 45_000L)
            assertTrue(directRes is JellyfinResult.Success)
            val directPlan = (directRes as JellyfinResult.Success).data
            assertTrue(directPlan.isDirectPlay)
            assertFalse(directPlan.isHls)
            assertEquals(
                "${baseUrl()}/Videos/item-1/stream?static=true&mediaSourceId=ms-100",
                directPlan.streamUrl,
            )
            assertFalse(directPlan.streamUrl.contains("api_key"))
            assertEquals(45_000L, directPlan.resumePositionMs)
            assertEquals(1, directPlan.audioTracks.size)
            assertEquals("English 5.1", directPlan.audioTracks.first().label)
            assertEquals(1, directPlan.subtitleTracks.size)
            assertEquals("English SRT", directPlan.subtitleTracks.first().label)

            val hlsRes = repository.resolvePlaybackPlan("item-2")
            assertTrue(hlsRes is JellyfinResult.Success)
            val hlsPlan = (hlsRes as JellyfinResult.Success).data
            assertFalse(hlsPlan.isDirectPlay)
            assertTrue(hlsPlan.isHls)
            assertEquals(
                "${baseUrl()}/videos/item-2/master.m3u8?api_key=tok-xyz&PlaySessionId=ps-hls-2",
                hlsPlan.streamUrl,
            )
        }

    @Test
    fun `omits api_key query param from client-built default HLS fallback playback URL`() =
        runTest {
            seedAuthenticatedSession(token = "tok-xyz")
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """
                        {
                          "PlaySessionId": "ps-default-3",
                          "MediaSources": [
                            {
                              "Id": "ms-300",
                              "Container": "mp4",
                              "SupportsDirectPlay": true,
                              "SupportsDirectStream": true,
                              "MediaStreams": []
                            }
                          ]
                        }
                        """.trimIndent(),
                    ),
            )
            val defaultFallbackPlan = (repository.resolvePlaybackPlan("item-3") as JellyfinResult.Success).data
            assertFalse(defaultFallbackPlan.streamUrl.contains("api_key"))
            assertFalse(defaultFallbackPlan.hlsFallbackUrl.orEmpty().contains("api_key"))
            assertEquals(
                "${baseUrl()}/Videos/item-3/master.m3u8?MediaSourceId=ms-300&PlaySessionId=ps-default-3&VideoCodec=h264&AudioCodec=aac",
                defaultFallbackPlan.hlsFallbackUrl,
            )
        }

    @Test
    fun `converts milliseconds to ticks and reports playback start progress and stopped`() =
        runTest {
            assertEquals(0L, JellyfinAuthHeaderBuilder.msToTicks(-50L))
            assertEquals(650_000_000L, JellyfinAuthHeaderBuilder.msToTicks(65_000L))
            assertEquals(65_000L, JellyfinAuthHeaderBuilder.ticksToMs(650_000_000L))

            seedAuthenticatedSession(token = "sync-tok")
            repeat(3) { server.enqueue(MockResponse().setResponseCode(204)) }

            val plan =
                JellyfinPlaybackPlan(
                    itemId = "movie-9",
                    mediaSourceId = "src-9",
                    playSessionId = "sess-9",
                    streamUrl = "${baseUrl()}/Videos/movie-9/stream?static=true",
                    isDirectPlay = true,
                    isHls = false,
                )

            assertTrue(repository.reportPlaybackStart(plan, 12_000L) is JellyfinResult.Success)
            assertTrue(repository.reportPlaybackProgress(plan, 65_000L, isPaused = true) is JellyfinResult.Success)
            assertTrue(repository.reportPlaybackStopped(plan, 120_000L) is JellyfinResult.Success)

            val startReq = server.takeRequest()
            assertEquals("/Sessions/Playing", startReq.path)
            assertTrue(startReq.getHeader("Authorization").orEmpty().contains("""Token="sync-tok""""))
            assertTrue(startReq.body.readUtf8().contains(""""PositionTicks":120000000"""))

            val progressReq = server.takeRequest()
            assertEquals("/Sessions/Playing/Progress", progressReq.path)
            val progressBody = progressReq.body.readUtf8()
            assertTrue(progressBody.contains(""""PositionTicks":650000000"""))
            assertTrue(progressBody.contains(""""IsPaused":true"""))

            val stopReq = server.takeRequest()
            assertEquals("/Sessions/Playing/Stopped", stopReq.path)
            assertTrue(stopReq.body.readUtf8().contains(""""PositionTicks":1200000000"""))
        }

    @Test
    fun `maps continue watching artwork urls and handles played toggle`() =
        runTest {
            seedAuthenticatedSession()
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """
                        {
                          "Items": [
                            {
                              "Id": "ep-5",
                              "Name": "Pilot",
                              "Type": "Episode",
                              "SeriesId": "ser-1",
                              "SeriesName": "Andor",
                              "ParentIndexNumber": 1,
                              "IndexNumber": 1,
                              "RunTimeTicks": 24000000000,
                              "ImageTags": {"Primary": "tag1"},
                              "UserData": {"PlaybackPositionTicks": 6000000000, "Played": false}
                            }
                          ],
                          "TotalRecordCount": 1
                        }
                        """.trimIndent(),
                    ),
            )
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"Played":true}"""))
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"Played":false}"""))

            val resume = repository.getContinueWatching() as JellyfinResult.Success
            val ep = resume.data.single()
            assertEquals(JellyfinMediaType.EPISODE, ep.type)
            assertEquals(2_400_000L, ep.runtimeMs)
            assertEquals(600_000L, ep.resumePositionMs)
            assertEquals(0.25f, ep.playedPercentage, 0.001f)
            assertEquals("${baseUrl()}/Items/ep-5/Images/Primary?fillWidth=420&quality=90", ep.primaryImageUrl)
            assertEquals("${baseUrl()}/Items/ser-1/Images/Backdrop?fillWidth=1280&quality=85", ep.backdropImageUrl)

            val played = repository.setPlayed("ep-5", played = true) as JellyfinResult.Success
            assertTrue(played.data)
            val unplayed = repository.setPlayed("ep-5", played = false) as JellyfinResult.Success
            assertFalse(unplayed.data)

            server.takeRequest()
            val markPlayedReq = server.takeRequest()
            assertEquals("POST", markPlayedReq.method)
            assertEquals("/Users/user-42/PlayedItems/ep-5", markPlayedReq.path)
            val markUnplayedReq = server.takeRequest()
            assertEquals("DELETE", markUnplayedReq.method)
            assertEquals("/Users/user-42/PlayedItems/ep-5", markUnplayedReq.path)
        }

    @Test
    fun `handles unconfigured 401 malformed JSON and offline errors cleanly without crashing`() =
        runTest {
            assertEquals(JellyfinResult.Unconfigured, repository.getMovies())

            seedAuthenticatedSession()
            server.enqueue(MockResponse().setResponseCode(401).setBody("""{"Message":"Invalid token"}"""))
            val unauth = repository.getMovies()
            assertTrue(unauth is JellyfinResult.Unauthorized)

            server.enqueue(MockResponse().setResponseCode(200).setBody("{not-valid-json"))
            val badJson = repository.getTvShows()
            assertTrue(badJson is JellyfinResult.Error)
            assertEquals(ErrorUnwrapper.ErrorCategory.SERIALIZATION, (badJson as JellyfinResult.Error).error.category)

            server.shutdown()
            val offline = repository.getNextUp()
            assertTrue(offline is JellyfinResult.Error)
            assertTrue((offline as JellyfinResult.Error).error.isRetryable)

            assertTrue(TlsHelper.isLanOrLocalHost("192.168.1.25"))
            assertTrue(TlsHelper.isLanOrLocalHost("100.64.0.10"))
            assertFalse(TlsHelper.isLanOrLocalHost("jellyfin.public-domain.example"))
        }
}
