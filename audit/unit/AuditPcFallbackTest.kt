package dev.odindeck.launcher.data.pc

import dev.odindeck.launcher.data.db.GameDao
import dev.odindeck.launcher.data.db.GameEntity
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Audit probe: Playnite is briefly unreachable, so the app falls back to Apollo's app list. */
class AuditPcFallbackTest {
    @Test
    fun `Apollo fallback must not delete the Playnite library`() =
        runTest {
            val table = mutableMapOf<String, GameEntity>()
            table["pc_1"] =
                GameEntity(
                    id = "pc_1",
                    remoteId = "1",
                    platformId = "pc",
                    platformSlug = "pc",
                    sourceType = "PLAYNITE_PC",
                    title = "Favourite",
                    sortTitle = "Favourite",
                    isFavorite = true,
                )
            val games = mockk<GameDao>(relaxed = true)
            coEvery { games.getBySourceType("PLAYNITE_PC") } answers { table.values.toList() }
            coEvery { games.upsertAll(any()) } answers { firstArg<List<GameEntity>>().forEach { table[it.id] = it } }
            coEvery { games.deleteBySourceType("PLAYNITE_PC") } answers { table.clear() }
            coEvery { games.deleteByIds(any()) } answers { firstArg<List<String>>().forEach { table.remove(it) } }
            PlayniteBridgeClient(
                lanClient = OkHttpClient(),
                json = Json { ignoreUnknownKeys = true },
                secretStore = mockk(relaxed = true),
                serverConfigDao = mockk(relaxed = true),
                platformDao = mockk(relaxed = true),
                gameDao = games,
                apolloClient = mockk(relaxed = true),
            ).syncApolloFallbackApps(ApolloAppsResponse(apps = listOf(ApolloAppDto(uuid = "u", name = "Desktop"))))
            assertTrue(table["pc_1"]?.isFavorite == true, "Playnite games left: ${table.keys}")
        }
}
