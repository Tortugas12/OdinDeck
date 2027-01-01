package dev.odindeck.launcher.ui

import dev.odindeck.launcher.R
import dev.odindeck.launcher.data.pc.StreamingLaunchMode
import dev.odindeck.launcher.data.pc.StreamingServicesRegistry
import dev.odindeck.launcher.ui.components.DrawerSlideEdge
import dev.odindeck.launcher.ui.components.FloatingDockEntries
import dev.odindeck.launcher.ui.components.resolveDrawerSlideEdge
import dev.odindeck.launcher.ui.components.shouldShowFloatingBottomDock
import dev.odindeck.launcher.ui.home.resolveHomeStreamingColumns
import dev.odindeck.launcher.ui.home.shouldShowHomeStreamingSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchControlsV3OverhaulTest {
    @Test
    fun `infinite pager pageCount and initial midpoint alignment behave cleanly`() {
        assertEquals(1, resolveInfinitePagerPageCount(0))
        assertEquals(1, resolveInfinitePagerPageCount(1))
        assertEquals(Int.MAX_VALUE, resolveInfinitePagerPageCount(6))

        assertEquals(0, resolveInfinitePagerInitialPage(initialTabIndex = 3, visibleTabCount = 1))
        for (tabCount in 2..8) {
            for (initialIdx in 0 until tabCount) {
                val startPage = resolveInfinitePagerInitialPage(initialIdx, tabCount)
                assertEquals(initialIdx, mapVirtualPageToTabIndex(startPage, tabCount))
            }
        }
    }

    @Test
    fun `floorMod virtual index mapping handles negative and wrapped indices`() {
        assertEquals(5, mapVirtualPageToTabIndex(-1, 6))
        assertEquals(0, mapVirtualPageToTabIndex(-6, 6))
        assertEquals(0, mapVirtualPageToTabIndex(6, 6))
        assertEquals(1, mapVirtualPageToTabIndex(7, 6))
        assertEquals(0, mapVirtualPageToTabIndex(42, 0))
    }

    @Test
    fun `circular target virtual page wraps forward and backward without snapping back`() {
        val count = 8 // 0=HOME .. 7=DOWNLOADS
        val startAtDownloads = resolveInfinitePagerInitialPage(initialTabIndex = 7, visibleTabCount = count)
        val forwardWrap =
            resolveCircularTargetVirtualPage(
                currentVirtualPage = startAtDownloads,
                targetTabIndex = 0,
                visibleTabCount = count,
                preferForward = true,
            )
        assertEquals(startAtDownloads + 1, forwardWrap)
        assertEquals(0, mapVirtualPageToTabIndex(forwardWrap, count))

        val startAtHome = resolveInfinitePagerInitialPage(initialTabIndex = 0, visibleTabCount = count)
        val backwardWrap =
            resolveCircularTargetVirtualPage(
                currentVirtualPage = startAtHome,
                targetTabIndex = 7,
                visibleTabCount = count,
                preferForward = false,
            )
        assertEquals(startAtHome - 1, backwardWrap)
        assertEquals(7, mapVirtualPageToTabIndex(backwardWrap, count))
    }

    @Test
    fun `direct tab tap deltas move strictly in tab bar order`() {
        val count = 8
        val startAtTab2 = resolveInfinitePagerInitialPage(initialTabIndex = 2, visibleTabCount = count)
        val tapTab5 =
            resolveCircularTargetVirtualPage(
                currentVirtualPage = startAtTab2,
                targetTabIndex = 5,
                visibleTabCount = count,
                preferForward = null,
            )
        assertEquals(startAtTab2 + 3, tapTab5)

        val tapTab0 =
            resolveCircularTargetVirtualPage(
                currentVirtualPage = startAtTab2,
                targetTabIndex = 0,
                visibleTabCount = count,
                preferForward = null,
            )
        assertEquals(startAtTab2 - 2, tapTab0)

        val tapSame =
            resolveCircularTargetVirtualPage(
                currentVirtualPage = startAtTab2,
                targetTabIndex = 2,
                visibleTabCount = count,
                preferForward = true,
            )
        assertEquals(startAtTab2, tapSame)
    }

    @Test
    fun `installed remote play filter excludes uninstalled apps, web fallback, and USBAnywhere`() {
        val resolved =
            StreamingServicesRegistry.resolveSpecs(
                installedPackages =
                    setOf(
                        "com.limelight.noir",
                        "psplay.grill.com",
                        "com.oscarlosu.usbanywhere",
                    ),
            )
        val filteredAll = StreamingServicesRegistry.filterInstalledRemotePlayServices(resolved)
        assertEquals(
            listOf(
                StreamingServicesRegistry.SERVICE_ARTEMIS,
                StreamingServicesRegistry.SERVICE_PXPLAY,
            ),
            filteredAll.map { it.spec.id },
        )
        assertTrue(filteredAll.all { it.isInstalled && it.launchMode == StreamingLaunchMode.INSTALLED_APP })
        assertFalse(filteredAll.any { it.spec.id == StreamingServicesRegistry.SERVICE_USBANYWHERE })

        val filteredByEnabled =
            StreamingServicesRegistry.filterInstalledRemotePlayServices(
                services = resolved,
                enabledIds = setOf(StreamingServicesRegistry.SERVICE_PXPLAY, StreamingServicesRegistry.SERVICE_USBANYWHERE),
            )
        assertEquals(listOf(StreamingServicesRegistry.SERVICE_PXPLAY), filteredByEnabled.map { it.spec.id })

        val noneInstalled = StreamingServicesRegistry.resolveSpecs(installedPackages = emptySet())
        assertTrue(StreamingServicesRegistry.filterInstalledRemotePlayServices(noneInstalled).isEmpty())
    }

    @Test
    fun `home streaming section hides when zero installed and computes responsive columns`() {
        assertFalse(shouldShowHomeStreamingSection(0))
        assertTrue(shouldShowHomeStreamingSection(1))
        assertTrue(shouldShowHomeStreamingSection(4))

        assertEquals(1, resolveHomeStreamingColumns(0, isWideTablet = false))
        assertEquals(2, resolveHomeStreamingColumns(2, isWideTablet = false))
        assertEquals(3, resolveHomeStreamingColumns(5, isWideTablet = false))
        assertEquals(5, resolveHomeStreamingColumns(5, isWideTablet = true))
    }

    @Test
    fun `user facing renames and dock order match v3 specification`() {
        assertEquals("Remote Play", ConsoleTab.STREAMING.label)
        assertEquals("Videos", ConsoleTab.MEDIA.label)

        assertEquals(
            listOf(
                ActiveDrawer.SETTINGS,
                ActiveDrawer.APPS,
                ActiveDrawer.QUICK_CONSOLE,
                ActiveDrawer.MEDIA,
            ),
            FloatingDockEntries.map { it.drawer },
        )
        assertEquals(
            listOf(R.string.hud_dock_settings, R.string.hud_dock_apps, R.string.hud_dock_menu, R.string.hud_dock_audio),
            FloatingDockEntries.map { it.labelRes },
        )
    }

    @Test
    fun `drawer slide edges match dock button order`() {
        assertEquals(DrawerSlideEdge.LEFT, resolveDrawerSlideEdge(ActiveDrawer.SETTINGS))
        assertEquals(DrawerSlideEdge.BOTTOM, resolveDrawerSlideEdge(ActiveDrawer.APPS))
        assertEquals(DrawerSlideEdge.TOP, resolveDrawerSlideEdge(ActiveDrawer.QUICK_CONSOLE))
        assertEquals(DrawerSlideEdge.RIGHT, resolveDrawerSlideEdge(ActiveDrawer.MEDIA))
    }

    @Test
    fun `direct top bar taps take shortest circular path matching visual carousel position`() {
        val count = 7 // 0=HOME .. 6=DOWNLOADS
        val startAtHome = resolveInfinitePagerInitialPage(initialTabIndex = 0, visibleTabCount = count)
        // Tapping Downloads (to the left of Home) slides -1 even if preferForward is true
        assertEquals(
            startAtHome - 1,
            resolveCircularTargetVirtualPage(startAtHome, targetTabIndex = 6, visibleTabCount = count, preferForward = true),
        )
        // Tapping Discover (2 left of Home) slides -2
        assertEquals(
            startAtHome - 2,
            resolveCircularTargetVirtualPage(startAtHome, targetTabIndex = 5, visibleTabCount = count, preferForward = true),
        )
        // Tapping Home from Downloads slides +1 even if preferForward is false
        val startAtDownloads = resolveInfinitePagerInitialPage(initialTabIndex = 6, visibleTabCount = count)
        assertEquals(
            startAtDownloads + 1,
            resolveCircularTargetVirtualPage(startAtDownloads, targetTabIndex = 0, visibleTabCount = count, preferForward = false),
        )
        // Exact half-circle tie (2 tabs) respects preferForward
        val twoTabStart = resolveInfinitePagerInitialPage(initialTabIndex = 0, visibleTabCount = 2)
        assertEquals(
            twoTabStart + 1,
            resolveCircularTargetVirtualPage(twoTabStart, targetTabIndex = 1, visibleTabCount = 2, preferForward = true),
        )
        assertEquals(
            twoTabStart - 1,
            resolveCircularTargetVirtualPage(twoTabStart, targetTabIndex = 1, visibleTabCount = 2, preferForward = false),
        )
    }

    @Test
    fun `floating bottom dock auto-hides whenever any drawer is active`() {
        assertTrue(
            shouldShowFloatingBottomDock(
                showOnboarding = false,
                isSettingsOpen = false,
                isMediaPlayerActive = false,
                isOskOpen = false,
                hasBlockingDialog = false,
                spatial3dActive = false,
                hasActiveDrawer = false,
            ),
        )
        assertFalse(
            shouldShowFloatingBottomDock(
                showOnboarding = false,
                isSettingsOpen = false,
                isMediaPlayerActive = false,
                isOskOpen = false,
                hasBlockingDialog = false,
                spatial3dActive = false,
                hasActiveDrawer = true,
            ),
        )
    }

    @Test
    fun `only settled non-scrolling active pager page allows focus acquisition`() {
        assertTrue(
            isPagerPageFocusActive(
                virtualIndex = 100,
                settledPage = 100,
                isScrollInProgress = false,
                pageTab = ConsoleTab.HOME,
                activeTab = ConsoleTab.HOME,
            ),
        )
        assertFalse(
            isPagerPageFocusActive(
                virtualIndex = 101,
                settledPage = 100,
                isScrollInProgress = false,
                pageTab = ConsoleTab.ALL_GAMES,
                activeTab = ConsoleTab.HOME,
            ),
        )
        assertFalse(
            isPagerPageFocusActive(
                virtualIndex = 100,
                settledPage = 100,
                isScrollInProgress = true,
                pageTab = ConsoleTab.HOME,
                activeTab = ConsoleTab.HOME,
            ),
        )
        assertFalse(
            isPagerPageFocusActive(
                virtualIndex = 100,
                settledPage = 100,
                isScrollInProgress = false,
                pageTab = ConsoleTab.HOME,
                activeTab = ConsoleTab.DOWNLOADS,
            ),
        )
    }

    @Test
    fun `circular transition direction matches shortest wrap path for 2, 3, 4, and 5+ tabs`() {
        // 4 tabs: [HOME, MEDIA, DISCOVER, DOWNLOADS]
        val fourTabs = listOf(ConsoleTab.HOME, ConsoleTab.MEDIA, ConsoleTab.DISCOVER, ConsoleTab.DOWNLOADS)
        assertTrue(ConsoleNavReducer.resolveCircularTransitionForward(ConsoleTab.DOWNLOADS, ConsoleTab.HOME, fourTabs))
        assertFalse(ConsoleNavReducer.resolveCircularTransitionForward(ConsoleTab.HOME, ConsoleTab.DOWNLOADS, fourTabs))
        assertTrue(ConsoleNavReducer.resolveCircularTransitionForward(ConsoleTab.HOME, ConsoleTab.MEDIA, fourTabs))
        assertFalse(ConsoleNavReducer.resolveCircularTransitionForward(ConsoleTab.MEDIA, ConsoleTab.HOME, fourTabs))

        // 3 tabs: [HOME, MEDIA, DOWNLOADS]
        val threeTabs = listOf(ConsoleTab.HOME, ConsoleTab.MEDIA, ConsoleTab.DOWNLOADS)
        assertTrue(ConsoleNavReducer.resolveCircularTransitionForward(ConsoleTab.DOWNLOADS, ConsoleTab.HOME, threeTabs))
        assertFalse(ConsoleNavReducer.resolveCircularTransitionForward(ConsoleTab.HOME, ConsoleTab.DOWNLOADS, threeTabs))

        // 2 tabs: [HOME, MEDIA] — explicit swipe direction override is respected
        val twoTabs = listOf(ConsoleTab.HOME, ConsoleTab.MEDIA)
        val start = ConsoleNavState(activeTab = ConsoleTab.MEDIA)
        assertTrue(ConsoleNavReducer.selectTab(start, ConsoleTab.HOME, twoTabs, transitionForward = true).lastTransitionForward)
        assertFalse(ConsoleNavReducer.selectTab(start, ConsoleTab.HOME, twoTabs, transitionForward = false).lastTransitionForward)
    }

    @Test
    fun `home gaming sections, favorites, and collections hide cleanly when disabled or empty`() {
        // All gaming sources disabled, no ROM folder, 0 games -> hide gaming sections
        assertFalse(
            dev.odindeck.launcher.ui.home.hasEnabledGamingSources(
                enabledPluginIds = setOf(dev.odindeck.launcher.core.plugin.PluginId.JELLYFIN),
                baseRomTreeUri = null,
                totalGamesCount = 0,
            ),
        )
        // PC_STREAMING without STREAMING_HUB (Remote Play off) does NOT enable gaming sources
        assertFalse(
            dev.odindeck.launcher.ui.home.hasEnabledGamingSources(
                enabledPluginIds = setOf(dev.odindeck.launcher.core.plugin.PluginId.PC_STREAMING),
                baseRomTreeUri = "",
                totalGamesCount = 0,
            ),
        )
        // Enabling RomM, Remote Play + PC Streaming, or setting a ROM folder enables gaming sources
        assertTrue(
            dev.odindeck.launcher.ui.home.hasEnabledGamingSources(
                enabledPluginIds = setOf(dev.odindeck.launcher.core.plugin.PluginId.ROMM),
                baseRomTreeUri = null,
                totalGamesCount = 0,
            ),
        )
        assertTrue(
            dev.odindeck.launcher.ui.home.hasEnabledGamingSources(
                enabledPluginIds =
                    setOf(
                        dev.odindeck.launcher.core.plugin.PluginId.STREAMING_HUB,
                        dev.odindeck.launcher.core.plugin.PluginId.PC_STREAMING,
                    ),
                baseRomTreeUri = null,
                totalGamesCount = 0,
            ),
        )
        assertTrue(
            dev.odindeck.launcher.ui.home.hasEnabledGamingSources(
                enabledPluginIds = emptySet(),
                baseRomTreeUri = "content://com.android.externalstorage.documents/tree/primary%3AROMs",
                totalGamesCount = 0,
            ),
        )

        // Favorites hides when empty and shows when any favorite/pin exists
        assertFalse(
            dev.odindeck.launcher.ui.home
                .shouldShowHomeFavoritesSection(0, 0, 0),
        )
        assertTrue(
            dev.odindeck.launcher.ui.home
                .shouldShowHomeFavoritesSection(1, 0, 0),
        )
        assertTrue(
            dev.odindeck.launcher.ui.home
                .shouldShowHomeFavoritesSection(0, 1, 0),
        )
        assertTrue(
            dev.odindeck.launcher.ui.home
                .shouldShowHomeFavoritesSection(0, 0, 1),
        )

        // Collections hides when gaming sources are off OR totalGamesCount == 0
        assertFalse(
            dev.odindeck.launcher.ui.home
                .shouldShowHomeCollectionsSection(hasGamingSourcesEnabled = false, totalGamesCount = 0),
        )
        assertFalse(
            dev.odindeck.launcher.ui.home
                .shouldShowHomeCollectionsSection(hasGamingSourcesEnabled = true, totalGamesCount = 0),
        )
        assertTrue(
            dev.odindeck.launcher.ui.home
                .shouldShowHomeCollectionsSection(hasGamingSourcesEnabled = true, totalGamesCount = 5),
        )
    }
}
