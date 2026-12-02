package dev.odindeck.launcher.data.scraper

import android.content.Context
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.RetroAchievementDao
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
import dev.odindeck.launcher.data.ra.RetroAchievementsRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ScraperVerificationAndLibraryScrapeTest {
    @TempDir
    lateinit var tempDir: File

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

    private fun createRepo(
        secrets: SecretStore = MemorySecretStore(),
        gameDao: GameDao = mockk(relaxed = true),
    ): ArtworkScraperRepository {
        val context = mockk<Context>(relaxed = true)
        every { context.filesDir } returns tempDir
        return ArtworkScraperRepository(context, OkHttpClient(), json, secrets, gameDao)
    }

    @Test
    fun `verifySteamGridDb distinguishes 200 OK, 401 invalid key, and unconfigured state`() =
        runTest {
            val baseUrl = server.url("/api/v2").toString().trimEnd('/')
            val repo = createRepo()

            val unconfigured = repo.verifySteamGridDb(apiKey = "", baseUrl = baseUrl)
            assertFalse(unconfigured.isConfigured)
            assertFalse(unconfigured.isConnected)

            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"success":true,"data":[{"id":1,"name":"Zelda"}]}"""),
            )
            val ok = repo.verifySteamGridDb(apiKey = "valid-key", baseUrl = baseUrl)
            assertTrue(ok.isConfigured)
            assertTrue(ok.isConnected)
            assertEquals("Connected", ok.detail)

            server.enqueue(MockResponse().setResponseCode(401).setBody("""{"success":false}"""))
            val bad = repo.verifySteamGridDb(apiKey = "bad-key", baseUrl = baseUrl)
            assertTrue(bad.isConfigured)
            assertFalse(bad.isConnected)
            assertEquals("Invalid SteamGridDB API key", bad.detail)
        }

    @Test
    fun `verifyScreenScraper and verifyIgdb distinguish 200 OK from 403 unauthorized`() =
        runTest {
            val baseUrl = server.url("/api2").toString().trimEnd('/')
            val twitchUrl = server.url("/oauth2/token").toString()
            val repo = createRepo()

            val ssCreds = ScreenScraperCredentials("user", "pass", "dev", "devpass")
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"response":{"ssuser":{"id":"user"}}}"""))
            val ssOk = repo.verifyScreenScraper(ssCreds, baseUrl = baseUrl)
            assertTrue(ssOk.isConnected)

            server.enqueue(MockResponse().setResponseCode(403).setBody("Forbidden"))
            val ssBad = repo.verifyScreenScraper(ssCreds, baseUrl = baseUrl)
            assertFalse(ssBad.isConnected)
            assertEquals("Invalid ScreenScraper credentials", ssBad.detail)

            val igdbCreds = IgdbCredentials("client-id", "client-secret")
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"access_token":"tok123","expires_in":3600}"""))
            val igdbOk = repo.verifyIgdb(igdbCreds, twitchTokenUrl = twitchUrl)
            assertTrue(igdbOk.isConnected)

            server.enqueue(MockResponse().setResponseCode(403).setBody("""{"status":403,"message":"invalid client"}"""))
            val igdbBad = repo.verifyIgdb(igdbCreds, twitchTokenUrl = twitchUrl)
            assertFalse(igdbBad.isConnected)
            assertEquals("Invalid IGDB / Twitch credentials", igdbBad.detail)
        }

    @Test
    fun `RetroAchievements fetchUserProfile distinguishes 200 OK from 401 unauthorized`() =
        runTest {
            val secrets = MemorySecretStore()
            secrets.put(SecretStore.KEY_RA_API_KEY, "ra-secret-key")
            val configDao = mockk<ServerConfigDao>(relaxed = true)
            coEvery { configDao.getByKey(RetroAchievementsRepository.CONFIG_KEY_RA) } returns
                ServerConfigEntity(
                    key = RetroAchievementsRepository.CONFIG_KEY_RA,
                    username = "OdinPlayer",
                    isEnabled = true,
                )
            val raRepo =
                RetroAchievementsRepository(
                    okHttpClient = OkHttpClient(),
                    json = json,
                    secretStore = secrets,
                    serverConfigDao = configDao,
                    raDao = mockk<RetroAchievementDao>(relaxed = true),
                    gameDao = mockk(relaxed = true),
                )

            val baseUrl = server.url("/").toString()
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"User":"OdinPlayer","TotalPoints":4250,"TotalSoftcorePoints":100}"""),
            )
            val ok = raRepo.fetchUserProfile(baseUrlOverride = baseUrl)
            assertTrue(ok.isSuccess)
            assertEquals("OdinPlayer", ok.getOrThrow().user)
            assertEquals(4250, ok.getOrThrow().totalPoints)

            server.enqueue(MockResponse().setResponseCode(401).setBody("Unauthorized"))
            val fail = raRepo.fetchUserProfile(baseUrlOverride = baseUrl)
            assertTrue(fail.isFailure)
            val errMsg = fail.exceptionOrNull()?.message.orEmpty()
            assertTrue(errMsg.contains("401"))
        }

    @Test
    fun `scrapeLibrary handles missing-only vs forceAll and emits progress snapshots`() =
        runTest {
            val gameDao = mockk<GameDao>(relaxed = true)
            val repo = createRepo(gameDao = gameDao)
            val imgUrl = server.url("/img.png").toString()
            val fakePng = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

            val completeGame =
                GameItem(
                    id = "g1",
                    remoteId = "1",
                    platformId = "snes",
                    platformSlug = "snes",
                    sourceType = SourceType.LOCAL_ROM,
                    title = "Super Metroid",
                    sortTitle = "Super Metroid",
                    isInstalled = true,
                    coverUrl = imgUrl,
                    heroUrl = imgUrl,
                    customCoverPath = "/tmp/c1.img",
                    customHeroPath = "/tmp/h1.img",
                )
            val missingGame =
                GameItem(
                    id = "g2",
                    remoteId = "2",
                    platformId = "snes",
                    platformSlug = "snes",
                    sourceType = SourceType.LOCAL_ROM,
                    title = "Chrono Trigger",
                    sortTitle = "Chrono Trigger",
                    isInstalled = true,
                    coverUrl = imgUrl,
                    heroUrl = imgUrl,
                )
            val hiddenGame =
                GameItem(
                    id = "g3",
                    remoteId = "3",
                    platformId = "snes",
                    platformSlug = "snes",
                    sourceType = SourceType.LOCAL_ROM,
                    title = "Hidden Prototype",
                    sortTitle = "Hidden Prototype",
                    isInstalled = true,
                    isHidden = true,
                    coverUrl = imgUrl,
                )

            // Missing-only scrape should only process missingGame (cover + hero = 2 downloads)
            repeat(2) {
                server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(fakePng)))
            }
            val missingProgress = mutableListOf<LibraryScrapeProgress>()
            val missingSummary =
                repo.scrapeLibrary(
                    games = listOf(completeGame, missingGame, hiddenGame),
                    forceAll = false,
                    enabledScraperIds = emptySet(),
                    onProgress = { missingProgress.add(it) },
                    paceDelayMs = 0L,
                )
            assertEquals(1, missingSummary.totalChecked)
            assertEquals(1, missingSummary.updatedCount)
            assertEquals(0, missingSummary.failedCount)
            assertTrue(missingProgress.any { it.isRunning && it.current == 1 && it.total == 1 && it.currentTitle == "Chrono Trigger" })
            assertFalse(missingProgress.last().isRunning)

            // Force-all scrape should process both non-hidden games (2 games x 2 images = 4 downloads), still skipping hiddenGame
            repeat(4) {
                server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(fakePng)))
            }
            val forceProgress = mutableListOf<LibraryScrapeProgress>()
            val forceSummary =
                repo.scrapeLibrary(
                    games = listOf(completeGame, missingGame, hiddenGame),
                    forceAll = true,
                    enabledScraperIds = emptySet(),
                    onProgress = { forceProgress.add(it) },
                    paceDelayMs = 0L,
                )
            assertEquals(2, forceSummary.totalChecked)
            assertEquals(2, forceSummary.updatedCount)
            assertEquals(0, forceSummary.failedCount)
            coVerify(atLeast = 1) { gameDao.updateCustomCover("g1", any()) }
            coVerify(atLeast = 1) { gameDao.updateCustomCover("g2", any()) }
            coVerify(exactly = 0) { gameDao.updateCustomCover("g3", any()) }
        }
}
