package dev.odindeck.launcher.data.scraper

import android.content.Context
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.GameDao
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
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
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files

class ArtworkScraperTest {
    private lateinit var server: MockWebServer
    private lateinit var tempDir: File
    private lateinit var secretStore: InMemorySecretStore
    private lateinit var gameDao: GameDao
    private lateinit var repository: ArtworkScraperRepository

    @BeforeEach
    fun setUp() {
        server = MockWebServer()
        server.start()
        tempDir = Files.createTempDirectory("odindeck_scraper_test").toFile()
        secretStore = InMemorySecretStore()
        gameDao = mockk(relaxed = true)
        val context =
            mockk<Context>(relaxed = true).apply {
                every { filesDir } returns tempDir
            }
        repository =
            ArtworkScraperRepository(
                context = context,
                okHttpClient = OkHttpClient(),
                json = Json { ignoreUnknownKeys = true },
                secretStore = secretStore,
                gameDao = gameDao,
            )
    }

    @AfterEach
    fun tearDown() {
        server.shutdown()
        tempDir.deleteRecursively()
    }

    @Test
    fun `libretro catalog covers all 28 canonical systems for both cover and hero URLs`() {
        PlatformCanonicalizer.CANONICAL_SLUGS.forEach { slug ->
            val cover = repository.buildLibretroBoxartUrl(slug, "Chrono Trigger (USA)")
            assertNotNull(cover, "Missing Libretro cover mapping for canonical slug '$slug'")
            assertTrue(cover!!.contains("Named_Boxarts/Chrono%20Trigger%20%28USA%29.png") || cover.contains("Named_Boxarts/"))

            val heroes = repository.buildLibretroHeroUrls(slug, "Chrono Trigger")
            assertEquals(2, heroes.size, "Expected Named_Titles + Named_Snaps for '$slug'")
            assertTrue(heroes[0].contains("Named_Titles/"))
            assertTrue(heroes[1].contains("Named_Snaps/"))
        }
    }

    @Test
    fun `IGDB performs Twitch OAuth2 token exchange, caches bearer token, and parses cover and hero artwork`() =
        runTest {
            var tokenRequests = 0
            server.dispatcher =
                object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse =
                        when {
                            request.path.orEmpty().startsWith("/oauth2/token") -> {
                                tokenRequests += 1
                                MockResponse()
                                    .setResponseCode(200)
                                    .setBody("""{"access_token":"tok_abc123","expires_in":3600,"token_type":"bearer"}""")
                            }
                            request.path == "/v4/games" -> {
                                assertEquals("client_1", request.getHeader("Client-ID"))
                                assertEquals("Bearer tok_abc123", request.getHeader("Authorization"))
                                MockResponse()
                                    .setResponseCode(200)
                                    .setBody(
                                        """[
                                            {
                                                "id": 10,
                                                "name": "Metroid Prime",
                                                "cover": {"image_id": "co1abc"},
                                                "artworks": [{"image_id": "ar9xyz"}],
                                                "screenshots": [{"image_id": "sc7def"}]
                                            }
                                        ]""",
                                    )
                            }
                            else -> MockResponse().setResponseCode(404)
                        }
                }

            repository.saveIgdbCredentials("client_1", "secret_1")
            val endpoints =
                ScraperEndpoints(
                    twitchTokenUrl = server.url("/oauth2/token").toString(),
                    igdbBaseUrl = server.url("/v4").toString(),
                )
            val game = sampleGame("g1", "ngc", "Metroid Prime")

            val covers =
                repository.searchArtworkCandidates(
                    game = game,
                    kind = ArtworkKind.SQUARE_COVER,
                    enabledScraperIds = setOf(ArtworkScraperRepository.SCRAPER_IGDB),
                    endpoints = endpoints,
                )
            assertEquals(1, covers.size)
            assertEquals("IGDB", covers.first().source)
            assertEquals("https://images.igdb.com/igdb/image/upload/t_cover_big/co1abc.jpg", covers.first().url)

            val heroes =
                repository.searchArtworkCandidates(
                    game = game,
                    kind = ArtworkKind.HERO_BANNER,
                    enabledScraperIds = setOf(ArtworkScraperRepository.SCRAPER_IGDB),
                    endpoints = endpoints,
                )
            assertEquals(2, heroes.size)
            assertEquals("https://images.igdb.com/igdb/image/upload/t_screenshot_big/ar9xyz.jpg", heroes[0].url)
            assertEquals("https://images.igdb.com/igdb/image/upload/t_screenshot_big/sc7def.jpg", heroes[1].url)
            assertEquals(1, tokenRequests, "OAuth2 bearer token should be cached across consecutive IGDB queries")
        }

    @Test
    fun `ScreenScraper parses JSON medias, marks volatile, and persists only local cached file path`() =
        runTest {
            val volatileCoverUrl = server.url("/media/box2d.png?devid=d1&devpassword=dp1&ssid=u1&sspassword=p1").toString()
            val volatileHeroUrl = server.url("/media/fanart.jpg?devid=d1&devpassword=dp1&ssid=u1&sspassword=p1").toString()
            server.dispatcher =
                object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse =
                        when {
                            request.path.orEmpty().startsWith("/api2/jeuInfos.php") ->
                                MockResponse()
                                    .setResponseCode(200)
                                    .setBody(
                                        """{
                                            "response": {
                                                "jeu": {
                                                    "medias": [
                                                        {"type": "box-2D", "region": "us", "url": "$volatileCoverUrl"},
                                                        {"type": "fanart", "region": "wor", "url": "$volatileHeroUrl"}
                                                    ]
                                                }
                                            }
                                        }""",
                                    )
                            request.path.orEmpty().startsWith("/media/") ->
                                MockResponse().setResponseCode(200).setBody("FAKE_PNG_BYTES")
                            else -> MockResponse().setResponseCode(404)
                        }
                }

            repository.saveScreenScraperCredentials("u1", "p1", "d1", "dp1")
            val endpoints = ScraperEndpoints(screenScraperBaseUrl = server.url("/api2").toString())
            val game = sampleGame("g_snes", "snes", "Super Metroid")

            val covers =
                repository.searchArtworkCandidates(
                    game = game,
                    kind = ArtworkKind.SQUARE_COVER,
                    enabledScraperIds = setOf(ArtworkScraperRepository.SCRAPER_SCREENSCRAPER),
                    endpoints = endpoints,
                )
            assertEquals(1, covers.size)
            assertEquals("ScreenScraper", covers.first().source)
            assertTrue(covers.first().isCredentialedVolatile)

            val savedFile = repository.applyArtworkSelection(game.id, covers.first()).getOrThrow()
            assertTrue(savedFile.exists())
            val persistedPathSlot = slot<String>()
            coVerify { gameDao.updateCustomCover(game.id, capture(persistedPathSlot)) }
            assertEquals(savedFile.absolutePath, persistedPathSlot.captured)
            assertFalse(persistedPathSlot.captured.contains("devpassword"))
            assertFalse(persistedPathSlot.captured.contains("sspassword"))
        }

    @Test
    fun `enabledScraperIds gating prevents disabled scrapers from executing and batch scraper reports summary`() =
        runTest {
            val coverUrl = server.url("/art/cover.png").toString()
            server.dispatcher =
                object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse =
                        when {
                            request.path.orEmpty().startsWith("/api2/jeuInfos.php") ->
                                MockResponse()
                                    .setResponseCode(200)
                                    .setBody("""{"response":{"jeu":{"medias":[{"type":"box-2D","region":"us","url":"$coverUrl"}]}}}""")
                            request.path == "/art/cover.png" ->
                                MockResponse().setResponseCode(200).setBody("PNG_DATA")
                            else -> MockResponse().setResponseCode(404)
                        }
                }

            repository.saveScreenScraperCredentials("u1", "p1", "d1", "dp1")
            val endpoints = ScraperEndpoints(screenScraperBaseUrl = server.url("/api2").toString())
            val game1 = sampleGame("g1", "ngc", "Luigi's Mansion")
            val game2 = sampleGame("g2", "ps2", "Shadow of the Colossus")

            // ScreenScraper disabled -> 0 candidates when libretro is also disabled
            val gated =
                repository.searchArtworkCandidates(
                    game = game1,
                    kind = ArtworkKind.SQUARE_COVER,
                    enabledScraperIds = emptySet(),
                    endpoints = endpoints,
                )
            assertTrue(gated.isEmpty())
            assertEquals(0, server.requestCount)

            // Batch scrape for GameCube only scrapes ngc game (ignores ps2)
            val summary =
                repository.scrapeMissingForPlatform(
                    platformSlug = "gc",
                    games = listOf(game1, game2),
                    enabledScraperIds = setOf(ArtworkScraperRepository.SCRAPER_SCREENSCRAPER),
                    endpoints = endpoints,
                    paceDelayMs = 0L,
                )
            assertEquals(1, summary.totalChecked)
            assertEquals(1, summary.updatedCount)
            assertEquals(0, summary.failedCount)
        }

    private fun sampleGame(
        id: String,
        slug: String,
        title: String,
    ): GameItem =
        GameItem(
            id = id,
            remoteId = id,
            sourceType = SourceType.LOCAL,
            platformId = "canonical_$slug",
            platformSlug = slug,
            title = title,
            sortTitle = title.lowercase(),
            isInstalled = true,
        )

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
}
