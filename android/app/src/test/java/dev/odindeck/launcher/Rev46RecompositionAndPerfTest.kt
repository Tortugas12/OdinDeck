package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.CompanionDisplayState
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.pc.UsbAnywhereClient
import dev.odindeck.launcher.ui.search.GlobalSearchEngine
import dev.odindeck.launcher.ui.search.GlobalSearchResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class Rev46RecompositionAndPerfTest {
    private fun sampleGame(
        id: String,
        title: String,
    ): GameItem =
        GameItem(
            id = id,
            remoteId = "local:$id",
            title = title,
            sortTitle = title.lowercase(),
            platformId = "snes",
            platformSlug = "snes",
            sourceType = SourceType.LOCAL_ROM,
            isInstalled = true,
        )

    @Test
    fun `updateFocusedGame updates focusedGame flow without emitting on state flow`() =
        runTest {
            val bus = CompanionSessionBus()
            val initialState = bus.state.value
            val stateEmissions = mutableListOf<CompanionDisplayState>()
            val focusedEmissions = mutableListOf<GameItem?>()

            val stateJob =
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                    bus.state.collect { stateEmissions += it }
                }
            val focusedJob =
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                    bus.focusedGame.collect { focusedEmissions += it }
                }

            val chrono = sampleGame(id = "game-1", title = "Chrono Trigger")
            val metroid = sampleGame(id = "game-2", title = "Super Metroid")

            bus.updateFocusedGame(chrono)
            bus.updateFocusedGame(chrono)
            bus.updateFocusedGame(metroid)
            bus.updateFocusedGame(null)

            assertSame(initialState, bus.state.value)
            assertEquals(1, stateEmissions.size)
            assertNull(bus.focusedGame.value)
            assertEquals(listOf(null, chrono, metroid, null), focusedEmissions)

            stateJob.cancel()
            focusedJob.cancel()
        }

    @Test
    fun `selectBestInstalledPackage prioritizes preferred packages in deterministic order`() {
        assertEquals(
            "com.usbanywhere",
            UsbAnywhereClient.selectBestInstalledPackage(
                listOf(
                    "io.github.oscarlosulab.usbanywhere",
                    "com.oscarlosu.usbanywhere",
                    "com.usbanywhere.android",
                    "com.usbanywhere",
                ),
            ),
        )
        assertEquals(
            "com.oscarlosu.usbanywhere",
            UsbAnywhereClient.selectBestInstalledPackage(
                listOf("org.custom.usbanywhere", "com.oscarlosu.usbanywhere"),
            ),
        )
        assertEquals(
            "com.alpha.usbanywhere",
            UsbAnywhereClient.selectBestInstalledPackage(
                listOf("com.zeta.usbanywhere", "com.alpha.usbanywhere"),
            ),
        )
        assertNull(
            UsbAnywhereClient.selectBestInstalledPackage(listOf("com.example.other", "org.unrelated.app")),
        )
    }

    @Test
    fun `globalSearchEngine returns deterministic blank and non-empty query results`() {
        val games =
            listOf(
                sampleGame(id = "g1", title = "Metroid Fusion"),
                sampleGame(id = "g2", title = "Super Metroid"),
                sampleGame(id = "g3", title = "Chrono Trigger"),
            )
        val settingsTargets = GlobalSearchEngine.defaultSettingsTargets()

        val blankFirst =
            GlobalSearchEngine.search(
                query = "   ",
                games = games,
                apps = emptyList(),
                streamingServices = emptyList(),
                visibleSettingsSections = settingsTargets,
            )
        val blankSecond =
            GlobalSearchEngine.search(
                query = "",
                games = games,
                apps = emptyList(),
                streamingServices = emptyList(),
                visibleSettingsSections = settingsTargets,
            )
        assertEquals(blankFirst, blankSecond)
        assertTrue(blankFirst.isNotEmpty())

        val queryFirst =
            GlobalSearchEngine.search(
                query = "metroid",
                games = games,
                apps = emptyList(),
                streamingServices = emptyList(),
                visibleSettingsSections = settingsTargets,
            )
        val querySecond =
            GlobalSearchEngine.search(
                query = "METROID",
                games = games,
                apps = emptyList(),
                streamingServices = emptyList(),
                visibleSettingsSections = settingsTargets,
            )
        assertEquals(queryFirst, querySecond)
        assertEquals(
            listOf("game:g1", "game:g2"),
            queryFirst.filterIsInstance<GlobalSearchResult.GameResult>().map { it.stableKey },
        )
    }
}
