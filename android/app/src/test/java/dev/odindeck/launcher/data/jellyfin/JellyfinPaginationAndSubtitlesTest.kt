package dev.odindeck.launcher.data.jellyfin

import androidx.media3.common.MimeTypes
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
import dev.odindeck.launcher.ui.jellyfin.JellyfinPlayerLogic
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
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class JellyfinPaginationAndSubtitlesTest {
    private lateinit var server: MockWebServer
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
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
    fun `getMovies paginates across multiple StartIndex pages until TotalRecordCount reached`() =
        runTest {
            val baseUrl = server.url("/").toString().trimEnd('/')
            val secretStore = mockk<SecretStore>(relaxed = true)
            every { secretStore.get(SecretStore.KEY_JELLYFIN_ACCESS_TOKEN) } returns "jf-token"
            every { secretStore.get(SecretStore.KEY_JELLYFIN_USER_ID) } returns "user-1"
            every { secretStore.get(SecretStore.KEY_JELLYFIN_DEVICE_ID) } returns "dev-1"
            val serverConfigDao =
                mockk<ServerConfigDao>(relaxed = true) {
                    coEvery { getByKey(JellyfinAuthManager.CONFIG_KEY_JELLYFIN) } returns
                        ServerConfigEntity(
                            key = JellyfinAuthManager.CONFIG_KEY_JELLYFIN,
                            baseUrl = baseUrl,
                            username = "tester",
                            deviceId = "dev-1",
                            extraJson = """{"userId":"user-1"}""",
                            isEnabled = true,
                        )
                }
            val client = OkHttpClient()
            val authManager =
                JellyfinAuthManager(
                    defaultClient = client,
                    lanClient = client,
                    json = json,
                    secretStore = secretStore,
                    serverConfigDao = serverConfigDao,
                    tailscaleManager = mockk(relaxed = true),
                    themeRepository = mockk(relaxed = true),
                )
            val repo = JellyfinRepository(authManager)

            val page1Body =
                """{"TotalRecordCount":3,"Items":[""" +
                    """{"Id":"m1","Name":"Movie 1","Type":"Movie"},""" +
                    """{"Id":"m2","Name":"Movie 2","Type":"Movie"}]}"""
            server.enqueue(MockResponse().setResponseCode(200).setBody(page1Body))
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"TotalRecordCount":3,"Items":[{"Id":"m3","Name":"Movie 3","Type":"Movie"}]}""",
                ),
            )

            val result = repo.getMovies(limit = 2)
            assertTrue(result is JellyfinResult.Success)
            val items = (result as JellyfinResult.Success).data
            assertEquals(listOf("m1", "m2", "m3"), items.map { it.id })

            val req1 = server.takeRequest()
            val req2 = server.takeRequest()
            assertTrue(req1.path.orEmpty().contains("StartIndex=0"))
            assertTrue(req2.path.orEmpty().contains("StartIndex=2"))
        }

    @Test
    fun `subtitleMimeTypeForCodec maps srt, vtt, ass, and ttml accurately`() {
        assertEquals(MimeTypes.TEXT_VTT, JellyfinPlayerLogic.subtitleMimeTypeForCodec("vtt", null))
        assertEquals(MimeTypes.TEXT_SSA, JellyfinPlayerLogic.subtitleMimeTypeForCodec("ass", null))
        assertEquals(MimeTypes.APPLICATION_TTML, JellyfinPlayerLogic.subtitleMimeTypeForCodec("ttml", null))
        assertEquals(MimeTypes.APPLICATION_SUBRIP, JellyfinPlayerLogic.subtitleMimeTypeForCodec("subrip", null))
    }
}
