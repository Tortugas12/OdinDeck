package dev.odindeck.launcher.ui.jellyfin

import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
import dev.odindeck.launcher.data.jellyfin.JellyfinAuthManager
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaType
import dev.odindeck.launcher.data.jellyfin.JellyfinRepository
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import dev.odindeck.launcher.ui.ConsoleNavState
import dev.odindeck.launcher.ui.ConsoleTab
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class Rev49JellyfinViewModelAndPluginTest {
    private lateinit var server: MockWebServer
    private lateinit var secretStore: InMemorySecretStore
    private lateinit var serverConfigDao: FakeServerConfigDao
    private lateinit var authManager: JellyfinAuthManager
    private lateinit var repository: JellyfinRepository
    private lateinit var themeRepository: ThemePackRepository
    private val testDispatcher = UnconfinedTestDispatcher()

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
        Dispatchers.setMain(testDispatcher)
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
        themeRepository = mockk(relaxed = true)
        coEvery { themeRepository.updatePreferences(any()) } coAnswers {
            val transform = firstArg<(LauncherPreferences) -> LauncherPreferences>()
            transform(LauncherPreferences())
        }
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
        runCatching { server.shutdown() }
    }

    private fun baseUrl(): String = server.url("/").toString().trimEnd('/')

    @Test
    fun `PluginRegistry hides MEDIA when JELLYFIN is disabled and shows MEDIA when enabled`() {
        val manifest = PluginRegistry.builtinPlugins.first { it.id == PluginId.JELLYFIN }
        assertFalse(manifest.defaultEnabled)
        assertEquals(ConsoleNavState.SECTION_JELLYFIN, manifest.settingsSectionKey)
        assertEquals(PluginId.JELLYFIN, PluginRegistry.pluginIdForSettingsSection(ConsoleNavState.SECTION_JELLYFIN))
        assertFalse(PluginId.JELLYFIN in PluginId.DEFAULT_UPGRADE_ENABLED)

        val defaultTabs = PluginRegistry.visibleTabs(PluginId.DEFAULT_UPGRADE_ENABLED)
        assertFalse(ConsoleTab.MEDIA in defaultTabs)

        val enabledTabs = PluginRegistry.visibleTabs(PluginId.DEFAULT_UPGRADE_ENABLED + PluginId.JELLYFIN)
        assertTrue(ConsoleTab.MEDIA in enabledTabs)
    }

    @Test
    fun `connectWithPassword authenticates auto-enables plugin loads library and disconnects cleanly`() =
        runBlocking {
            server.dispatcher =
                object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse {
                        val path = request.path.orEmpty()
                        return when {
                            path.startsWith("/System/Info/Public") ->
                                MockResponse().setResponseCode(200).setBody("""{"ServerName":"HomeJF","Version":"10.10.3","Id":"srv-1"}""")
                            path.startsWith("/Users/AuthenticateByName") ->
                                MockResponse()
                                    .setResponseCode(200)
                                    .setBody("""{"AccessToken":"tok-abc","ServerId":"srv-1","User":{"Id":"u-1","Name":"alice"}}""")
                            path.contains("/Items/Resume") ->
                                MockResponse()
                                    .setResponseCode(200)
                                    .setBody(
                                        """{"Items":[{"Id":"m-1","Name":"Dune","Type":"Movie",""" +
                                            """"RunTimeTicks":90000000000}],"TotalRecordCount":1}""",
                                    )
                            path.contains("IncludeItemTypes=Movie") ->
                                MockResponse()
                                    .setResponseCode(200)
                                    .setBody("""{"Items":[{"Id":"m-1","Name":"Dune","Type":"Movie"}],"TotalRecordCount":1}""")
                            path.contains("IncludeItemTypes=Series") ->
                                MockResponse()
                                    .setResponseCode(200)
                                    .setBody("""{"Items":[{"Id":"s-1","Name":"Andor","Type":"Series"}],"TotalRecordCount":1}""")
                            else -> MockResponse().setResponseCode(200).setBody("""{"Items":[],"TotalRecordCount":0}""")
                        }
                    }
                }
            val vm = JellyfinViewModel(authManager, repository, themeRepository, Dispatchers.IO)
            vm.connectWithPassword(baseUrl(), "alice", "secret", trustSelfSigned = false)

            val conn = withTimeout(5_000) { vm.connectionState.first { it.isConnected } }
            assertTrue(conn.isConnected)
            assertEquals("HomeJF", conn.serverName)
            assertEquals("alice", conn.username)
            assertNull(conn.errorMessage)
            coVerify(timeout = 5_000) { themeRepository.updatePreferences(any()) }

            val lib = withTimeout(5_000) { vm.libraryState.first { !it.isLoading && it.movies.isNotEmpty() } }
            assertEquals(1, lib.continueWatching.size)
            assertEquals("Dune", lib.movies.single().title)
            assertEquals("Andor", lib.tvShows.single().title)

            vm.disconnect()
            val disconnected = withTimeout(5_000) { vm.connectionState.first { !it.isConnected } }
            assertFalse(disconnected.isConnected)
            val clearedLib = withTimeout(5_000) { vm.libraryState.first { it.movies.isEmpty() } }
            assertTrue(clearedLib.movies.isEmpty())
        }

    @Test
    fun `loadSeriesDetail startPlayback and clearPlayback update ViewModel state`() =
        runBlocking {
            secretStore.put(SecretStore.KEY_JELLYFIN_ACCESS_TOKEN, "tok-xyz")
            secretStore.put(SecretStore.KEY_JELLYFIN_USER_ID, "u-1")
            secretStore.put(SecretStore.KEY_JELLYFIN_DEVICE_ID, "dev-1")
            serverConfigDao.upsert(
                ServerConfigEntity(
                    key = JellyfinAuthManager.CONFIG_KEY_JELLYFIN,
                    baseUrl = baseUrl(),
                    username = "alice",
                    isEnabled = true,
                ),
            )
            server.dispatcher =
                object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse {
                        val path = request.path.orEmpty()
                        return when {
                            path.contains("/Seasons") ->
                                MockResponse()
                                    .setResponseCode(200)
                                    .setBody("""{"Items":[{"Id":"sea-1","Name":"Season 1","Type":"Season"}],"TotalRecordCount":1}""")
                            path.contains("/Episodes") ->
                                MockResponse()
                                    .setResponseCode(200)
                                    .setBody(
                                        """{"Items":[{"Id":"ep-1","Name":"Kassa","Type":"Episode",""" +
                                            """"IndexNumber":1}],"TotalRecordCount":1}""",
                                    )
                            path.contains("/PlaybackInfo") ->
                                MockResponse()
                                    .setResponseCode(200)
                                    .setBody(
                                        """
                                        {
                                          "PlaySessionId": "ps-1",
                                          "MediaSources": [{"Id": "ms-1", "SupportsDirectPlay": true, "MediaStreams": []}]
                                        }
                                        """.trimIndent(),
                                    )
                            else -> MockResponse().setResponseCode(200).setBody("""{"Items":[],"TotalRecordCount":0}""")
                        }
                    }
                }

            val vm = JellyfinViewModel(authManager, repository, themeRepository, Dispatchers.IO)
            val series = JellyfinMediaItem(id = "ser-1", title = "Andor", type = JellyfinMediaType.SERIES)
            vm.loadSeriesDetail(series)

            val detailState = withTimeout(5_000) { vm.libraryState.first { !it.isLoading && it.episodes.isNotEmpty() } }
            assertEquals("Andor", detailState.selectedSeries?.title)
            assertEquals(1, detailState.seasons.size)
            val episode = detailState.episodes.single()
            assertEquals("Kassa", episode.title)

            vm.startPlayback(episode)
            val plan = withTimeout(5_000) { vm.activePlaybackPlan.first { it != null } }
            assertNotNull(plan)
            assertEquals("ep-1", plan!!.itemId)
            assertTrue(plan.isDirectPlay)
            assertEquals("${baseUrl()}/Videos/ep-1/stream?static=true&mediaSourceId=ms-1", plan.streamUrl)
            assertFalse(plan.streamUrl.contains("api_key"))
            assertNotNull(vm.buildExternalPlayerIntent(plan, "Kassa"))

            vm.clearPlayback()
            assertNull(vm.activePlaybackPlan.value)
            vm.clearSeriesDetail()
            assertNull(vm.libraryState.value.selectedSeries)
        }

    @Test
    fun `a wrong password is never reported as a bad API token, not even for a moment`() =
        runBlocking {
            server.dispatcher =
                object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse = MockResponse().setResponseCode(401).setBody("{}")
                }
            val vm = JellyfinViewModel(authManager, repository, themeRepository, Dispatchers.IO)
            val shown = mutableListOf<String>()
            val collector =
                launch(testDispatcher) {
                    vm.connectionState.collect { state -> if (!state.isBusy) state.errorMessage?.let(shown::add) }
                }
            vm.connectWithPassword(baseUrl(), "audit", "wrong")
            withTimeout(5_000) { vm.connectionState.first { !it.isBusy && it.errorMessage != null } }
            collector.cancel()
            assertEquals(listOf(WRONG_PASSWORD_MESSAGE), shown.distinct())
        }
}
