package dev.odindeck.launcher.ui.downloads

import dev.odindeck.launcher.data.redump.RedumpCatalogDto
import dev.odindeck.launcher.ui.ConsoleNavState
import dev.odindeck.launcher.ui.ConsoleTab
import dev.odindeck.launcher.ui.StatusBanner
import dev.odindeck.launcher.ui.TabDestination
import dev.odindeck.launcher.ui.resolveHintBarLayout
import dev.odindeck.launcher.ui.selectLatestBanner
import dev.odindeck.launcher.ui.settings.SettingsCategory
import dev.odindeck.launcher.ui.settings.SettingsFocusReducer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev75RedumpDownloadsIntegrationTest {
    private val downloadsNav =
        ConsoleNavState(
            activeTab = ConsoleTab.DOWNLOADS,
            tabStacks = mapOf(ConsoleTab.DOWNLOADS to listOf(TabDestination.Root(ConsoleTab.DOWNLOADS))),
        )
    private val defaultSettingsFocus = SettingsFocusReducer.initial()

    @Test
    fun `downloads hint bar suppresses CONFIRM when neither downloads nor redump importer exist`() {
        val layout =
            resolveHintBarLayout(
                navState = downloadsNav,
                settingsFocusState = defaultSettingsFocus,
                filterEditingFieldKey = null,
                hasDownloads = false,
                hasRedumpImporter = false,
            )
        assertTrue(layout.contextual.isEmpty())
    }

    @Test
    fun `downloads hint bar shows CONFIRM Select when redump importer is configured even with zero RomM tasks`() {
        val layout =
            resolveHintBarLayout(
                navState = downloadsNav,
                settingsFocusState = defaultSettingsFocus,
                filterEditingFieldKey = null,
                hasDownloads = false,
                hasRedumpImporter = true,
            )
        assertEquals(1, layout.contextual.size)
        assertEquals("CONFIRM", layout.contextual.first().button)
        assertEquals("Select", layout.contextual.first().label)
    }

    @Test
    fun `settings category count includes ROMM and JELLYFIN without standalone Media Discovery or PC Streaming`() {
        assertEquals(14, SettingsCategory.entries.size)
        assertTrue(SettingsCategory.entries.contains(SettingsCategory.ROMM))
        assertTrue(SettingsCategory.entries.contains(SettingsCategory.JELLYFIN))
        assertTrue(SettingsCategory.entries.contains(SettingsCategory.STREAMING_SERVICES))
    }

    @Test
    fun `sub-tabs are hidden when unconfigured and sanitize selected tab back to DEVICE`() {
        val visible = resolveVisibleDownloadsSubTabs(isRedumpActive = false)
        assertEquals(listOf(DownloadsSubTab.DEVICE), visible)
        assertEquals(DownloadsSubTab.DEVICE, sanitizeSelectedDownloadsSubTab(DownloadsSubTab.QBITTORRENT, visible))
    }

    @Test
    fun `sub-tabs expose DEVICE and QBITTORRENT when redump or seerr is active`() {
        val visible = resolveVisibleDownloadsSubTabs(isRedumpActive = true)
        assertEquals(listOf(DownloadsSubTab.DEVICE, DownloadsSubTab.QBITTORRENT), visible)
        assertEquals(DownloadsSubTab.QBITTORRENT, sanitizeSelectedDownloadsSubTab(DownloadsSubTab.QBITTORRENT, visible))
        val seerrOnly = resolveVisibleDownloadsSubTabs(isRedumpActive = false, isSeerrActive = true)
        assertEquals(listOf(DownloadsSubTab.DEVICE, DownloadsSubTab.QBITTORRENT), seerrOnly)
    }

    @Test
    fun `buildRedumpSystemOptions aggregates file counts per system slug and sorts alphabetically`() {
        val catalogs =
            listOf(
                RedumpCatalogDto(id = 1, systemSlug = "ps2", totalFiles = 120),
                RedumpCatalogDto(id = 2, systemSlug = "PS2", totalFiles = 80),
                RedumpCatalogDto(id = 3, systemSlug = "dreamcast", totalFiles = 45),
                RedumpCatalogDto(id = 4, systemSlug = "  ", totalFiles = 10),
            )
        val options = buildRedumpSystemOptions(catalogs)
        assertEquals(2, options.size)
        assertEquals(RedumpSystemOption("dreamcast", "DREAMCAST", 45), options[0])
        assertEquals(RedumpSystemOption("ps2", "PS2", 200), options[1])
    }

    @Test
    fun `formatRedumpBytes and formatRedumpSpeed format human readable units`() {
        assertEquals("0 B", formatRedumpBytes(0L))
        assertEquals("512 B", formatRedumpBytes(512L))
        assertEquals("10 KB", formatRedumpBytes(10L * 1024L))
        assertEquals("2.5 MB", formatRedumpBytes((2.5 * 1024 * 1024).toLong()))
        assertEquals("1.50 GB", formatRedumpBytes((1.5 * 1024 * 1024 * 1024).toLong()))
        assertEquals("2.5 MB/s", formatRedumpSpeed((2.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun `selectLatestBanner prioritizes newer redump action banner over older launcher banner`() {
        val older = StatusBanner(id = 100L, message = "Synced", isError = false)
        val newer = StatusBanner(id = 200L, message = "Queued game in qBittorrent.", isError = false)
        assertEquals(newer, selectLatestBanner(older, newer))
    }
}
