package dev.odindeck.launcher.ui

import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import dev.odindeck.launcher.data.scraper.LibraryScrapeProgress
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.components.resolveEffectiveGridColumns
import dev.odindeck.launcher.ui.components.resolveHudActivityLabel
import dev.odindeck.launcher.ui.systems.SystemIconPack
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class Rev08UiAndIconsTest {
    @Test
    fun `system icon pack parses known ids case-insensitively and falls back to SILHOUETTE`() {
        assertEquals(SystemIconPack.SILHOUETTE, SystemIconPack.fromId("SILHOUETTE"))
        assertEquals(SystemIconPack.EMBLEMS, SystemIconPack.fromId("emblems"))
        assertEquals(SystemIconPack.BLUEPRINT, SystemIconPack.fromId("Blueprint"))
        assertEquals(SystemIconPack.SILHOUETTE, SystemIconPack.fromId(null))
        assertEquals(SystemIconPack.SILHOUETTE, SystemIconPack.fromId("unknown_pack"))
    }

    @Test
    fun `resolveHudActivityLabel enforces download then scrape then sync priority`() {
        val activeScrape = LibraryScrapeProgress(isRunning = true, current = 4, total = 25, scopeLabel = "GameCube")
        assertEquals("2 DL", resolveHudActivityLabel(isSyncing = true, activeDownloadCount = 2, scrapeProgress = activeScrape))
        assertEquals("Scraping 4/25", resolveHudActivityLabel(isSyncing = true, activeDownloadCount = 0, scrapeProgress = activeScrape))
        assertEquals(
            "Scraping...",
            resolveHudActivityLabel(
                isSyncing = false,
                activeDownloadCount = 0,
                scrapeProgress = LibraryScrapeProgress(isRunning = true, current = 0, total = 0),
            ),
        )
        assertEquals(
            "Syncing",
            resolveHudActivityLabel(isSyncing = true, activeDownloadCount = 0, scrapeProgress = LibraryScrapeProgress()),
        )
        assertNull(resolveHudActivityLabel(isSyncing = false, activeDownloadCount = 0, scrapeProgress = LibraryScrapeProgress()))
    }

    @Test
    fun `launcher preferences default values and grid column clamping match rev_08 contracts`() {
        val prefs = LauncherPreferences()
        assertEquals(6, prefs.gridColumns)
        assertEquals(LauncherPreferences.LIBRARY_LAYOUT_GRID, prefs.libraryLayoutMode)
        assertEquals(LauncherPreferences.DEFAULT_SYSTEM_ICON_PACK, prefs.systemIconPack)

        assertEquals(4, resolveEffectiveGridColumns(2))
        assertEquals(8, resolveEffectiveGridColumns(12))
        assertEquals(4, resolveEffectiveGridColumns(2, isSystemsScreen = true))
        assertEquals(6, resolveEffectiveGridColumns(8, isSystemsScreen = true))
    }

    @Test
    fun `platform canonicalizer separates Local PC and PC Streaming display names and abbreviations`() {
        val localPc = PlatformCanonicalizer.displayNameAndAbbreviation("pc")
        val streamingPc = PlatformCanonicalizer.displayNameAndAbbreviation("pc_artemis")
        assertEquals("Local PC" to "PC", localPc)
        assertEquals("PC Streaming" to "STR", streamingPc)
        assertNotEquals(localPc, streamingPc)
    }
}
