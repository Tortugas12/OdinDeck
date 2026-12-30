package dev.odindeck.launcher.data.pc

import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.GameEntity
import dev.odindeck.launcher.data.db.ServerConfigDao
import dev.odindeck.launcher.data.db.ServerConfigEntity
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Playnite is briefly unreachable, so the app falls back to Apollo's app list. */
class ApolloFallbackLibraryTest {
    private val table = mutableMapOf<String, GameEntity>()

    private fun game(
        id: String,
        title: String,
        uuid: String? = null,
    ) = GameEntity(
        id = id,
        remoteId = id,
        platformId = "pc_artemis",
        platformSlug = "pc_artemis",
        sourceType = "PLAYNITE_PC",
        title = title,
        sortTitle = title,
        isFavorite = true,
        apolloAppUuid = uuid,
    )

    private fun client(playniteHost: String): PlayniteBridgeClient {
        val games = mockk<GameDao>(relaxed = true)
        coEvery { games.getBySourceType("PLAYNITE_PC") } answers { table.values.toList() }
        coEvery { games.upsertAll(any()) } answers { firstArg<List<GameEntity>>().forEach { table[it.id] = it } }
        coEvery { games.deleteByIds(any()) } answers { firstArg<List<String>>().forEach { table.remove(it) } }
        coEvery { games.saveListing(any(), any(), any(), any()) } coAnswers { callOriginal() }
        val configs = mockk<ServerConfigDao>(relaxed = true)
        coEvery { configs.getByKey(PlayniteBridgeClient.CONFIG_KEY_PLAYNITE) } returns
            ServerConfigEntity(key = PlayniteBridgeClient.CONFIG_KEY_PLAYNITE, hostIp = playniteHost)
        return PlayniteBridgeClient(
            lanClient = OkHttpClient(),
            json = Json { ignoreUnknownKeys = true },
            secretStore = mockk(relaxed = true),
            serverConfigDao = configs,
            platformDao = mockk(relaxed = true),
            gameDao = games,
            apolloClient = mockk(relaxed = true),
        )
    }

    private val apps =
        ApolloAppsResponse(
            apps =
                listOf(
                    ApolloAppDto(uuid = "u-desktop", name = "Desktop"),
                    ApolloAppDto(uuid = "u-halo", name = "Halo Launcher"),
                    ApolloAppDto(uuid = "u-hades", name = "Hades"),
                ),
        )

    @Test
    fun `Playnite games stay, stale Apollo entries go, and nothing is listed twice`() =
        runTest {
            listOf(game("pc_1", "Halo", uuid = "U-HALO"), game("pc_2", "Hades"), game("pc_apollo_old", "Gone"))
                .forEach { table[it.id] = it }
            client(playniteHost = "192.0.2.1").syncApolloFallbackApps(apps)
            assertEquals(setOf("pc_1", "pc_2", "pc_apollo_u-desktop"), table.keys)
            assertTrue(table.getValue("pc_1").isFavorite)
        }

    @Test
    fun `without Playnite set up only Apollo's apps are listed`() =
        runTest {
            table["pc_1"] = game("pc_1", "Halo")
            client(playniteHost = "").syncApolloFallbackApps(apps)
            assertEquals(setOf("pc_apollo_u-desktop", "pc_apollo_u-halo", "pc_apollo_u-hades"), table.keys)
        }
}
