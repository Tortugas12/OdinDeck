package dev.odindeck.launcher.ui.discover

import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaType
import dev.odindeck.launcher.data.seerr.SeerrDownloadStatusDto
import dev.odindeck.launcher.data.seerr.SeerrEnrichedRequest
import dev.odindeck.launcher.data.seerr.SeerrMediaInfoDto
import dev.odindeck.launcher.data.seerr.SeerrMediaStatus
import dev.odindeck.launcher.data.seerr.SeerrMediaSummary
import dev.odindeck.launcher.data.seerr.SeerrMediaType
import dev.odindeck.launcher.data.seerr.SeerrRequestDto
import dev.odindeck.launcher.ui.ConsoleTab
import dev.odindeck.launcher.ui.downloads.DownloadsSubTab
import dev.odindeck.launcher.ui.downloads.resolveVisibleDownloadsSubTabs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DiscoverTabAndPluginPolicyTest {
    @Test
    fun `Discover tab is visible only when Seerr or Redump Importer is both enabled and configured`() {
        val base = PluginId.DEFAULT_UPGRADE_ENABLED

        // Neither enabled nor configured -> Discover hidden
        assertFalse(ConsoleTab.DISCOVER in PluginRegistry.visibleTabs(base))

        // Configured but toggle OFF -> Discover still hidden (non-destructive toggle)
        assertFalse(
            ConsoleTab.DISCOVER in
                PluginRegistry.visibleTabs(base, hasSeerrConfigured = true, hasRedumpConfigured = true),
        )

        // Enabled toggle ON but NOT configured -> Discover hidden
        assertFalse(
            ConsoleTab.DISCOVER in
                PluginRegistry.visibleTabs(base + PluginId.SEERR + PluginId.REDUMP_IMPORTER),
        )

        // Seerr enabled & configured WITHOUT Jellyfin -> Discover hidden
        assertFalse(
            ConsoleTab.DISCOVER in
                PluginRegistry.visibleTabs(
                    enabledPluginIds = base - PluginId.JELLYFIN + PluginId.SEERR,
                    hasSeerrConfigured = true,
                    hasRedumpConfigured = false,
                ),
        )

        // Redump enabled & configured WITHOUT RomM -> Discover hidden
        assertFalse(
            ConsoleTab.DISCOVER in
                PluginRegistry.visibleTabs(
                    enabledPluginIds = base - PluginId.ROMM + PluginId.REDUMP_IMPORTER,
                    hasSeerrConfigured = false,
                    hasRedumpConfigured = true,
                ),
        )

        // Only Seerr active (requires Jellyfin + Seerr) -> Discover visible right after MEDIA
        val seerrOnlyTabs =
            PluginRegistry.visibleTabs(
                enabledPluginIds = base + PluginId.JELLYFIN + PluginId.SEERR,
                hasSeerrConfigured = true,
                hasRedumpConfigured = false,
            )
        assertTrue(ConsoleTab.DISCOVER in seerrOnlyTabs)
        assertEquals(seerrOnlyTabs.indexOf(ConsoleTab.MEDIA) + 1, seerrOnlyTabs.indexOf(ConsoleTab.DISCOVER))
        assertEquals(seerrOnlyTabs.indexOf(ConsoleTab.DISCOVER) + 1, seerrOnlyTabs.indexOf(ConsoleTab.DOWNLOADS))

        // Only Redump active (requires RomM + Redump) -> Discover visible
        val redumpOnlyTabs =
            PluginRegistry.visibleTabs(
                enabledPluginIds = base + PluginId.ROMM + PluginId.REDUMP_IMPORTER,
                hasSeerrConfigured = false,
                hasRedumpConfigured = true,
            )
        assertTrue(ConsoleTab.DISCOVER in redumpOnlyTabs)
    }

    @Test
    fun `Discover subtabs and Downloads qBittorrent subtab reflect active services`() {
        assertEquals(emptyList<DiscoverSubTab>(), resolveVisibleDiscoverSubTabs(isSeerrActive = false, isRedumpActive = false))
        assertEquals(
            listOf(DiscoverSubTab.MOVIES_TV, DiscoverSubTab.REQUESTS),
            resolveVisibleDiscoverSubTabs(isSeerrActive = true, isRedumpActive = false),
        )
        assertEquals(
            listOf(DiscoverSubTab.ROMS, DiscoverSubTab.REQUESTS),
            resolveVisibleDiscoverSubTabs(isSeerrActive = false, isRedumpActive = true),
        )
        assertEquals(
            listOf(DiscoverSubTab.MOVIES_TV, DiscoverSubTab.ROMS, DiscoverSubTab.REQUESTS),
            resolveVisibleDiscoverSubTabs(isSeerrActive = true, isRedumpActive = true),
        )

        // Downloads qBittorrent subtab appears when either Redump or Seerr is active
        assertEquals(listOf(DownloadsSubTab.DEVICE), resolveVisibleDownloadsSubTabs(isRedumpActive = false, isSeerrActive = false))
        assertEquals(
            listOf(DownloadsSubTab.DEVICE, DownloadsSubTab.QBITTORRENT),
            resolveVisibleDownloadsSubTabs(isRedumpActive = false, isSeerrActive = true),
        )
        assertEquals(
            listOf(DownloadsSubTab.DEVICE, DownloadsSubTab.QBITTORRENT),
            resolveVisibleDownloadsSubTabs(isRedumpActive = true, isSeerrActive = false),
        )
    }

    @Test
    fun `buildSeerrLiveDownloads computes download progress and falls back to queued status`() {
        val activeDownloading =
            SeerrEnrichedRequest(
                request =
                    SeerrRequestDto(
                        id = 10,
                        status = 2,
                        type = "movie",
                        media =
                            SeerrMediaInfoDto(
                                tmdbId = 438631,
                                mediaType = "movie",
                                status = 3,
                                downloadStatus =
                                    listOf(
                                        SeerrDownloadStatusDto(
                                            title = "Dune.2021.1080p",
                                            size = 10_000L,
                                            sizeLeft = 4_000L,
                                            status = "downloading",
                                            timeLeft = "00:08:30",
                                        ),
                                    ),
                            ),
                    ),
                summary = SeerrMediaSummary(438631, SeerrMediaType.MOVIE, "Dune", 2021, null),
            )
        val pendingApproval =
            SeerrEnrichedRequest(
                request =
                    SeerrRequestDto(
                        id = 11,
                        status = 1,
                        type = "tv",
                        media = SeerrMediaInfoDto(tmdbId = 1399, mediaType = "tv", status = 2),
                    ),
                summary = SeerrMediaSummary(1399, SeerrMediaType.TV, "Game of Thrones", 2011, null),
            )

        val live = buildSeerrLiveDownloads(listOf(activeDownloading, pendingApproval), canManageRequests = true)
        assertEquals(2, live.size)
        assertEquals("Dune", live[0].title)
        assertEquals(60.0, live[0].progressPct ?: 0.0, 0.01)
        assertEquals("00:08:30", live[0].timeLeftText)
        assertTrue(live[0].canCancel)

        assertEquals("Game of Thrones", live[1].title)
        assertNull(live[1].progressPct)
        assertEquals("Pending Approval", live[1].statusText)
    }

    @Test
    fun `findMatchingJellyfinItem matches TMDB ID first and falls back to normalized title and year`() {
        val jfMovies =
            listOf(
                JellyfinMediaItem(id = "jf-1", title = "Dune", type = JellyfinMediaType.MOVIE, year = 1984, tmdbId = 841),
                JellyfinMediaItem(id = "jf-2", title = "Dune", type = JellyfinMediaType.MOVIE, year = 2021, tmdbId = 438631),
                JellyfinMediaItem(id = "jf-3", title = "Spider-Man: Into the Spider-Verse", type = JellyfinMediaType.MOVIE, year = 2018),
            )
        val jfShows =
            listOf(
                JellyfinMediaItem(id = "jf-tv-1", title = "Severance", type = JellyfinMediaType.SERIES, year = 2022, tmdbId = 95396),
            )

        val byTmdb =
            findMatchingJellyfinItem(
                SeerrDetailUi(
                    tmdbId = 438631,
                    mediaType = SeerrMediaType.MOVIE,
                    title = "Dune: Part One",
                    year = 2021,
                    mediaStatus = SeerrMediaStatus.AVAILABLE,
                ),
                jfMovies,
                jfShows,
            )
        assertEquals("jf-2", byTmdb?.id)

        val byTitleYear =
            findMatchingJellyfinItem(
                SeerrDetailUi(tmdbId = 999999, mediaType = SeerrMediaType.MOVIE, title = "Dune", year = 1984),
                jfMovies,
                jfShows,
            )
        assertEquals("jf-1", byTitleYear?.id)

        val byNormalizedTitle =
            findMatchingJellyfinItem(
                SeerrDetailUi(tmdbId = 0, mediaType = SeerrMediaType.MOVIE, title = "Spider Man Into the Spider Verse", year = 2018),
                jfMovies,
                jfShows,
            )
        assertEquals("jf-3", byNormalizedTitle?.id)

        val tvMatch =
            findMatchingJellyfinItem(
                SeerrDetailUi(tmdbId = 95396, mediaType = SeerrMediaType.TV, title = "Severance", year = 2022),
                jfMovies,
                jfShows,
            )
        assertEquals("jf-tv-1", tvMatch?.id)
    }

    @Test
    fun `SeerrSeasonUi allows requesting UNKNOWN and PARTIALLY_AVAILABLE seasons for missing episodes`() {
        assertTrue(SeerrSeasonUi(1, "Season 1", 8, SeerrMediaStatus.UNKNOWN).isRequestable)
        assertTrue(SeerrSeasonUi(1, "Season 1", 8, SeerrMediaStatus.PARTIALLY_AVAILABLE).isRequestable)
        assertFalse(SeerrSeasonUi(1, "Season 1", 8, SeerrMediaStatus.AVAILABLE).isRequestable)
        assertFalse(SeerrSeasonUi(1, "Season 1", 8, SeerrMediaStatus.PROCESSING).isRequestable)
        assertFalse(SeerrSeasonUi(1, "Season 1", 8, SeerrMediaStatus.PENDING).isRequestable)
        assertFalse(SeerrSeasonUi(0, "Specials", 2, SeerrMediaStatus.UNKNOWN).isRequestable)
    }

    @Test
    fun `filterActiveDetailRequests excludes completed and declined requests`() {
        val requests =
            listOf(
                SeerrDetailRequestUi(1, dev.odindeck.launcher.data.seerr.SeerrRequestStatus.PENDING_APPROVAL, "Alice", emptyList(), false),
                SeerrDetailRequestUi(2, dev.odindeck.launcher.data.seerr.SeerrRequestStatus.APPROVED, "Bob", listOf(1), false),
                SeerrDetailRequestUi(3, dev.odindeck.launcher.data.seerr.SeerrRequestStatus.COMPLETED, "Carol", emptyList(), false),
                SeerrDetailRequestUi(4, dev.odindeck.launcher.data.seerr.SeerrRequestStatus.DECLINED, "Dave", emptyList(), false),
            )
        val active = filterActiveDetailRequests(requests)
        assertEquals(listOf(1, 2), active.map { it.id })
    }

    @Test
    fun `filterDisplayedSeerrRequests ACTIVE hides available and declined while keeping partial and processing`() {
        val items =
            listOf(
                SeerrRequestItemUi(
                    requestId = 1,
                    tmdbId = 10,
                    mediaType = SeerrMediaType.MOVIE,
                    title = "Available Movie",
                    requestStatus = dev.odindeck.launcher.data.seerr.SeerrRequestStatus.COMPLETED,
                    mediaStatus = SeerrMediaStatus.AVAILABLE,
                    requestedBy = "Admin",
                ),
                SeerrRequestItemUi(
                    requestId = 2,
                    tmdbId = 20,
                    mediaType = SeerrMediaType.TV,
                    title = "The Bear",
                    requestStatus = dev.odindeck.launcher.data.seerr.SeerrRequestStatus.APPROVED,
                    mediaStatus = SeerrMediaStatus.PARTIALLY_AVAILABLE,
                    requestedBy = "Admin",
                ),
                SeerrRequestItemUi(
                    requestId = 3,
                    tmdbId = 30,
                    mediaType = SeerrMediaType.MOVIE,
                    title = "Inception",
                    requestStatus = dev.odindeck.launcher.data.seerr.SeerrRequestStatus.APPROVED,
                    mediaStatus = SeerrMediaStatus.PROCESSING,
                    requestedBy = "Admin",
                ),
                SeerrRequestItemUi(
                    requestId = 4,
                    tmdbId = 40,
                    mediaType = SeerrMediaType.TV,
                    title = "Declined Show",
                    requestStatus = dev.odindeck.launcher.data.seerr.SeerrRequestStatus.DECLINED,
                    mediaStatus = SeerrMediaStatus.UNKNOWN,
                    requestedBy = "Admin",
                ),
            )
        assertEquals(listOf(2, 3), filterDisplayedSeerrRequests(items, SeerrRequestFilter.ACTIVE).map { it.requestId })
        assertEquals(4, filterDisplayedSeerrRequests(items, SeerrRequestFilter.ALL).size)
    }

    @Test
    fun `buildRedumpRequestedRoms includes downloading and queued ROMs while excluding seeding`() {
        val liveItems =
            listOf(
                dev.odindeck.launcher.ui.downloads.RedumpLiveQueueItemUi(
                    infoHash = "abc",
                    title = "Burnout 3 - Takedown (USA)",
                    systemSlug = "ps2",
                    catalogId = 1,
                    fileIndices = listOf(0),
                    kind = dev.odindeck.launcher.ui.downloads.RedumpLiveItemKind.ACTIVE_DOWNLOAD,
                    progressPct = 42.5,
                    downloadSpeed = 10_000_000L,
                    uploadSpeed = 0L,
                    seeds = 20,
                    peers = 5,
                    etaText = "2m",
                    ratio = 0.0,
                    seedTimeText = "0m",
                    state = "downloading",
                ),
                dev.odindeck.launcher.ui.downloads.RedumpLiveQueueItemUi(
                    infoHash = "def",
                    title = "GameCube USA Redump",
                    systemSlug = "gc",
                    catalogId = 2,
                    fileIndices = emptyList(),
                    kind = dev.odindeck.launcher.ui.downloads.RedumpLiveItemKind.SEEDING,
                    progressPct = 100.0,
                    downloadSpeed = 0L,
                    uploadSpeed = 500_000L,
                    seeds = 10,
                    peers = 2,
                    etaText = "--",
                    ratio = 1.5,
                    seedTimeText = "4h",
                    state = "uploading",
                ),
            )
        val browseItems =
            listOf(
                dev.odindeck.launcher.data.redump.RedumpCatalogGameDto(
                    catalogId = 1,
                    gameGroup = "Burnout 3 - Takedown (USA)",
                    systemSlug = "ps2",
                    status = "queued",
                    totalSize = 3_000_000_000L,
                ),
                dev.odindeck.launcher.data.redump.RedumpCatalogGameDto(
                    catalogId = 1,
                    gameGroup = "Shadow of the Colossus (USA)",
                    systemSlug = "ps2",
                    status = "queued",
                    totalSize = 2_690_000_000L,
                ),
                dev.odindeck.launcher.data.redump.RedumpCatalogGameDto(
                    catalogId = 1,
                    gameGroup = "Gran Turismo 4 (USA)",
                    systemSlug = "ps2",
                    status = "available",
                    totalSize = 5_000_000_000L,
                ),
            )
        val result = buildRedumpRequestedRoms(liveItems, browseItems)
        assertEquals(2, result.size)
        assertEquals("Burnout 3 - Takedown (USA)", result[0].title)
        assertEquals(42.5, result[0].progressPct ?: 0.0, 0.01)
        assertEquals("Shadow of the Colossus (USA)", result[1].title)
        assertNull(result[1].progressPct)
    }

    @Test
    fun `stepSpatialDiscoverNav navigates XMB ribbon rows and floating header pills cleanly`() {
        val start =
            dev.odindeck.launcher.ui.xr
                .SpatialDiscoverNavState(headerFocused = false, headerIndex = 0, itemIndex = 0)
        // Right moves across poster row
        val right1 =
            dev.odindeck.launcher.ui.xr.stepSpatialDiscoverNav(
                start,
                android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
                itemCount = 10,
                columns = 4,
                headerCount = 5,
            )
        assertEquals(1, right1.itemIndex)
        assertFalse(right1.headerFocused)

        // Down jumps a full poster row (+4)
        val down1 =
            dev.odindeck.launcher.ui.xr.stepSpatialDiscoverNav(
                right1,
                android.view.KeyEvent.KEYCODE_DPAD_DOWN,
                itemCount = 10,
                columns = 4,
                headerCount = 5,
            )
        assertEquals(5, down1.itemIndex)

        // Up from top row enters floating spatial header pill bar
        val intoHeader =
            dev.odindeck.launcher.ui.xr.stepSpatialDiscoverNav(
                right1,
                android.view.KeyEvent.KEYCODE_DPAD_UP,
                itemCount = 10,
                columns = 4,
                headerCount = 5,
            )
        assertTrue(intoHeader.headerFocused)

        // Right in header moves across Movies/TV -> ROMs -> Requests -> Search -> Refresh
        val nextPill =
            dev.odindeck.launcher.ui.xr.stepSpatialDiscoverNav(
                intoHeader,
                android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
                itemCount = 10,
                columns = 4,
                headerCount = 5,
            )
        assertTrue(nextPill.headerFocused)
        assertEquals(1, nextPill.headerIndex)

        // Down exits header back to poster ribbon
        val backToRibbon =
            dev.odindeck.launcher.ui.xr.stepSpatialDiscoverNav(
                nextPill,
                android.view.KeyEvent.KEYCODE_DPAD_DOWN,
                itemCount = 10,
                columns = 4,
                headerCount = 5,
            )
        assertFalse(backToRibbon.headerFocused)
        assertEquals(1, backToRibbon.itemIndex)
    }
}
