package dev.odindeck.launcher.ui.search

import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaType
import dev.odindeck.launcher.ui.ConsoleNavState
import dev.odindeck.launcher.ui.jellyfin.MediaSubTab
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev49MediaSearchTest {
    private fun mediaItem(
        id: String,
        title: String,
        type: JellyfinMediaType = JellyfinMediaType.MOVIE,
        year: Int? = 2024,
        resumePositionMs: Long = 0L,
        seriesName: String? = null,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
    ) = JellyfinMediaItem(
        id = id,
        title = title,
        type = type,
        year = year,
        resumePositionMs = resumePositionMs,
        seriesName = seriesName,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
    )

    @Test
    fun `search ranks media prefix matches ahead of substring matches and boosts in-progress`() {
        val items =
            listOf(
                mediaItem("m-sub", "The Matrix Reloaded", year = 2003),
                mediaItem("m-pref-idle", "Matrix", year = 1999, resumePositionMs = 0L),
                mediaItem("m-pref-resume", "Matrix Revolutions", year = 2003, resumePositionMs = 120_000L),
                mediaItem(
                    "ep-1",
                    "Pilot",
                    type = JellyfinMediaType.EPISODE,
                    seriesName = "Andor",
                    seasonNumber = 1,
                    episodeNumber = 1,
                ),
            )
        val results =
            GlobalSearchEngine.search(
                query = "matrix",
                games = emptyList(),
                apps = emptyList(),
                streamingServices = emptyList(),
                visibleSettingsSections = emptyList(),
                mediaItems = items,
            )
        val mediaResults = results.filterIsInstance<GlobalSearchResult.MediaResult>()
        assertEquals(3, mediaResults.size)
        assertEquals("m-pref-resume", mediaResults[0].item.id)
        assertEquals("m-pref-idle", mediaResults[1].item.id)
        assertEquals("m-sub", mediaResults[2].item.id)
        assertTrue(mediaResults[0].displaySubtitle.contains("Movie"))
    }

    @Test
    fun `search matches episode by series name and formats episode subtitle`() {
        val items =
            listOf(
                mediaItem(
                    id = "ep-1",
                    title = "Kassa",
                    type = JellyfinMediaType.EPISODE,
                    seriesName = "Andor",
                    seasonNumber = 1,
                    episodeNumber = 1,
                ),
            )
        val results =
            GlobalSearchEngine.search(
                query = "andor",
                games = emptyList(),
                apps = emptyList(),
                streamingServices = emptyList(),
                visibleSettingsSections = emptyList(),
                mediaItems = items,
            )
        assertEquals(1, results.size)
        val media = results.first() as GlobalSearchResult.MediaResult
        assertEquals("media:ep-1", media.stableKey)
        assertTrue(media.displaySubtitle.contains("Andor S1E1"))
    }

    @Test
    fun `defaultSettingsTargets includes Jellyfin Media only when section is visible`() {
        val enabledTargets = GlobalSearchEngine.defaultSettingsTargets(listOf(ConsoleNavState.SECTION_JELLYFIN))
        assertEquals(1, enabledTargets.size)
        assertEquals("Jellyfin Media", enabledTargets.first().title)

        val disabledTargets = GlobalSearchEngine.defaultSettingsTargets(listOf(ConsoleNavState.SECTION_STORAGE))
        assertFalse(disabledTargets.any { it.sectionKey == ConsoleNavState.SECTION_JELLYFIN })

        val settingsHits =
            GlobalSearchEngine.search(
                query = "jellyfin",
                games = emptyList(),
                apps = emptyList(),
                streamingServices = emptyList(),
                visibleSettingsSections = enabledTargets,
            )
        assertEquals(1, settingsHits.size)
        assertEquals("settings:${ConsoleNavState.SECTION_JELLYFIN}", settingsHits.first().stableKey)
    }

    @Test
    fun `media sub tabs preserve discover movies and tv shows order`() {
        assertEquals(listOf("Discover", "Movies", "TV Shows", "Local"), MediaSubTab.entries.map { it.label })
    }
}
