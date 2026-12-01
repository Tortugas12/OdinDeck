package dev.odindeck.launcher.data.ra

import dev.odindeck.launcher.core.storage.SecretStore
import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.RetroAchievementDao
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
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class RetroAchievementsTest {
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
    fun `blocks RA query when hash_match is false`() =
        runTest {
            val repo =
                RetroAchievementsRepository(
                    okHttpClient = OkHttpClient(),
                    json = json,
                    secretStore = mockk(relaxed = true),
                    serverConfigDao = mockk(relaxed = true),
                    raDao = mockk(relaxed = true),
                    gameDao = mockk(relaxed = true),
                )

            val result = repo.refreshGameProgress(raGameId = 1446, hashMatched = false)
            assertTrue(result.isFailure)
            assertTrue(
                result
                    .exceptionOrNull()
                    ?.message
                    .orEmpty()
                    .contains("hash_match=false"),
            )
        }

    @Test
    fun `parses direct RA Web API game progress and caches earned counts`() =
        runTest {
            val secretStore = mockk<SecretStore>()
            every { secretStore.get(SecretStore.KEY_RA_API_KEY) } returns "fake_ra_key"

            val serverConfigDao = mockk<ServerConfigDao>()
            coEvery { serverConfigDao.getByKey(RetroAchievementsRepository.CONFIG_KEY_RA) } returns
                ServerConfigEntity(
                    key = RetroAchievementsRepository.CONFIG_KEY_RA,
                    baseUrl = server.url("/").toString(),
                    username = "retroplayer",
                    isEnabled = true,
                )
            val raDao = mockk<RetroAchievementDao>(relaxed = true)
            val gameDao = mockk<GameDao>(relaxed = true)

            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "ID": 1446,
                      "Title": "Super Metroid",
                      "NumAchievements": 2,
                      "NumAwardedToUser": 1,
                      "NumAwardedToUserHardcore": 1,
                      "Achievements": {
                        "101": {
                          "ID": 101,
                          "Title": "First Boss",
                          "Description": "Defeat Kraid",
                          "Points": 10,
                          "BadgeName": "12345",
                          "DisplayOrder": 1,
                          "DateEarnedHardcore": "2026-11-20 18:00:00"
                        },
                        "102": {
                          "ID": 102,
                          "Title": "Mother Brain",
                          "Description": "Beat the game",
                          "Points": 25,
                          "BadgeName": "12346",
                          "DisplayOrder": 2
                        }
                      }
                    }
                    """.trimIndent(),
                ),
            )

            val repo =
                RetroAchievementsRepository(
                    okHttpClient = OkHttpClient(),
                    json = json,
                    secretStore = secretStore,
                    serverConfigDao = serverConfigDao,
                    raDao = raDao,
                    gameDao = gameDao,
                )

            val result =
                repo.refreshGameProgress(
                    raGameId = 1446,
                    hashMatched = true,
                    baseUrlOverride = server.url("/").toString(),
                )
            assertTrue(result.isSuccess)
            assertEquals(2, result.getOrThrow().achievements.size)
            coVerify { gameDao.updateRaProgress(1446, 1, 2) }
            coVerify { raDao.replaceForGame(match { it.size == 2 && it.first().isEarnedHardcore }) }
        }
}
