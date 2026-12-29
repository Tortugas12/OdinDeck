package dev.odindeck.launcher.ui

import dev.odindeck.launcher.core.config.StreamingOnlyMode
import dev.odindeck.launcher.core.config.StreamingOnlyPolicy
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.core.plugin.PluginId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamingOnlyColdStartTest {
    private fun platform(
        slug: String,
        sourceType: SourceType,
    ) = PlatformItem(
        id = slug,
        slug = slug,
        fsSlug = slug,
        name = slug,
        abbreviation = slug,
        sourceType = sourceType,
        romCount = 0,
        installedCount = 0,
        totalSizeBytes = 0L,
    )

    private fun isActive(
        mode: StreamingOnlyMode,
        sourcesLoaded: Boolean,
    ) = StreamingOnlyPolicy.isStreamingOnlyActive(
        mode = mode,
        hasRommConfigured = false,
        hasLocalRoms = false,
        hasEmulatorsConfigured = false,
        sourcesLoaded = sourcesLoaded,
    )

    @Test
    fun `auto mode keeps rom tabs until the database has been read`() {
        assertFalse(isActive(StreamingOnlyMode.AUTO, sourcesLoaded = false))
        assertTrue(isActive(StreamingOnlyMode.AUTO, sourcesLoaded = true))
        assertTrue(isActive(StreamingOnlyMode.FORCE_STREAMING_ONLY, sourcesLoaded = false))
    }

    @Test
    fun `a default startup tab of All Games survives cold start`() {
        val allTabs = listOf(ConsoleTab.HOME, ConsoleTab.ALL_GAMES, ConsoleTab.SYSTEMS, ConsoleTab.MEDIA)
        val coldStartTabs =
            StreamingOnlyPolicy.filterTabs(
                baseTabs = allTabs,
                streamingOnlyActive = isActive(StreamingOnlyMode.AUTO, sourcesLoaded = false),
                hasJellyfinDownloads = false,
                hasSeerrActive = false,
                hasRedumpActive = false,
            )
        val sanitized = ConsoleNavReducer.sanitizeActiveTab(ConsoleNavState(activeTab = ConsoleTab.ALL_GAMES), coldStartTabs)
        assertEquals(ConsoleTab.ALL_GAMES, sanitized.activeTab)
    }

    @Test
    fun `rom sources come from a RomM server or any visible non PC platform`() {
        val romm = setOf(PluginId.ROMM, PluginId.PC_STREAMING)
        assertFalse(resolveHasRomSources(emptyList(), romm, rommBaseUrl = null))
        assertTrue(resolveHasRomSources(emptyList(), romm, rommBaseUrl = "http://romm.local"))
        assertTrue(resolveHasRomSources(listOf(platform("snes", SourceType.ROMM)), romm, rommBaseUrl = ""))
        assertFalse(resolveHasRomSources(listOf(platform("snes", SourceType.ROMM)), emptySet(), rommBaseUrl = ""))
        assertFalse(resolveHasRomSources(listOf(platform("pc_streaming", SourceType.PLAYNITE_PC)), romm, rommBaseUrl = ""))
    }
}
