package dev.odindeck.launcher.ui

import android.view.KeyEvent
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.core.model.FilterState
import dev.odindeck.launcher.core.model.InstallFilter
import dev.odindeck.launcher.core.model.SortMode
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.ui.components.GamepadHint
import dev.odindeck.launcher.ui.components.resolveContextualHintBudgetForPinned
import dev.odindeck.launcher.ui.components.resolveRightPinnedHints
import dev.odindeck.launcher.ui.discover.DiscoverSubTab
import dev.odindeck.launcher.ui.downloads.DownloadsSubTab
import dev.odindeck.launcher.ui.input.ChordKeyOutcome
import dev.odindeck.launcher.ui.input.DualButtonChordTracker
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.GamepadTriggerRouter
import dev.odindeck.launcher.ui.input.KeyDispatchDecision
import dev.odindeck.launcher.ui.input.KeyDispatchHelper
import dev.odindeck.launcher.ui.input.SystemBackAction
import dev.odindeck.launcher.ui.input.resolveSystemBackAction
import dev.odindeck.launcher.ui.jellyfin.MediaSubTab
import dev.odindeck.launcher.ui.jellyfin.resolveMediaPosterCardWidth
import dev.odindeck.launcher.ui.settings.SettingsFocusReducer
import dev.odindeck.launcher.ui.xr.XrHomeCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UiNavUpdateTest {
    @Test
    fun tabSwitchResetsOutgoingAndIncomingStacksAndSubTabs() {
        val inPs2 = ConsoleNavReducer.openSystemCatalog(ConsoleNavState(activeTab = ConsoleTab.SYSTEMS), "ps2")
        val onAllGames = ConsoleNavReducer.selectTab(inPs2, ConsoleTab.ALL_GAMES)
        assertEquals(TabDestination.Root(ConsoleTab.ALL_GAMES), onAllGames.currentDestination)
        assertEquals(listOf(TabDestination.Root(ConsoleTab.SYSTEMS)), onAllGames.tabStacks[ConsoleTab.SYSTEMS])

        val backToSystems = ConsoleNavReducer.selectTab(onAllGames, ConsoleTab.SYSTEMS)
        assertEquals(TabDestination.Root(ConsoleTab.SYSTEMS), backToSystems.currentDestination)

        val onMediaMovies =
            ConsoleSubTabReducer.selectMediaSubTab(
                ConsoleNavReducer.selectTab(backToSystems, ConsoleTab.MEDIA),
                MediaSubTab.MOVIES,
            )
        assertEquals(MediaSubTab.MOVIES, onMediaMovies.mediaSubTab)

        val cycledOut = ConsoleNavReducer.cycleTab(onMediaMovies, forward = true)
        assertEquals(MediaSubTab.DISCOVER, cycledOut.mediaSubTab)

        val onDiscoverRoms =
            ConsoleSubTabReducer.selectDiscoverSubTab(
                ConsoleNavReducer.selectTab(cycledOut, ConsoleTab.DISCOVER),
                DiscoverSubTab.ROMS,
            )
        val homeState = ConsoleNavReducer.goHome(onDiscoverRoms)
        assertEquals(ConsoleTab.HOME, homeState.activeTab)
        assertEquals(DiscoverSubTab.MOVIES_TV, homeState.discoverSubTab)
    }

    @Test
    fun reTappingActiveTabAndCrossTabCatalogResetOutgoingTab() {
        val inDetail = ConsoleNavReducer.openGameDetail(ConsoleNavState(activeTab = ConsoleTab.ALL_GAMES), "g1")
        val retapped = ConsoleNavReducer.selectTab(inDetail, ConsoleTab.ALL_GAMES)
        assertEquals(TabDestination.Root(ConsoleTab.ALL_GAMES), retapped.currentDestination)

        val mediaOnLocal =
            ConsoleSubTabReducer.selectMediaSubTab(
                ConsoleNavState(activeTab = ConsoleTab.MEDIA),
                MediaSubTab.TV_SHOWS,
            )
        val jumpedToCatalog = ConsoleNavReducer.openSystemCatalog(mediaOnLocal, "gc")
        assertEquals(ConsoleTab.SYSTEMS, jumpedToCatalog.activeTab)
        assertEquals(TabDestination.SystemCatalog("gc"), jumpedToCatalog.currentDestination)
        assertEquals(MediaSubTab.DISCOVER, jumpedToCatalog.mediaSubTab)
    }

    @Test
    fun modalPopupsPreserveStackDepthAndSubTabs() {
        val inCatalog = ConsoleNavReducer.openSystemCatalog(ConsoleNavState(activeTab = ConsoleTab.SYSTEMS), "ps2")
        val drawerOpened = HostNavCoordinator.toggleAppDrawerModal(HostModalState())
        val drawerClosed = HostNavCoordinator.dismissTopModalLayer(drawerOpened)
        assertTrue(drawerOpened.showAppDrawer)
        assertFalse(drawerClosed.hasAnyOpen)
        assertEquals(TabDestination.SystemCatalog("ps2"), inCatalog.currentDestination)

        val settingsOpened = ConsoleNavReducer.openSettings(inCatalog)
        val settingsClosed = ConsoleNavReducer.onBack(settingsOpened, hasModalOpen = false).state
        assertEquals(TabDestination.SystemCatalog("ps2"), settingsClosed.currentDestination)
    }

    @Test
    fun subTabCycleWrapsAndRespectsVisibility() {
        val ctx =
            SubTabCycleContext(
                spatial3dActive = true,
                visibleDiscoverSubTabs = listOf(DiscoverSubTab.MOVIES_TV, DiscoverSubTab.ROMS, DiscoverSubTab.REQUESTS),
                visibleDownloadsSubTabs = listOf(DownloadsSubTab.DEVICE, DownloadsSubTab.QBITTORRENT),
                hasMediaAccess = true,
            )
        val media = ConsoleNavState(activeTab = ConsoleTab.MEDIA, mediaSubTab = MediaSubTab.DISCOVER)
        assertTrue(ConsoleSubTabReducer.hasVisibleSubTabs(media, ctx))
        assertEquals(MediaSubTab.TV_SHOWS, ConsoleSubTabReducer.cycleSubTab(media, forward = false, ctx).mediaSubTab)
        assertEquals(MediaSubTab.MOVIES, ConsoleSubTabReducer.cycleSubTab(media, forward = true, ctx).mediaSubTab)

        val discover = ConsoleNavState(activeTab = ConsoleTab.DISCOVER, discoverSubTab = DiscoverSubTab.MOVIES_TV)
        val discoverPrev = ConsoleSubTabReducer.cycleSubTab(discover, forward = false, ctx)
        assertEquals(DiscoverSubTab.REQUESTS, discoverPrev.discoverSubTab)
        assertFalse(discoverPrev.supportsFilterBar)

        val downloadsSingle = ctx.copy(visibleDownloadsSubTabs = listOf(DownloadsSubTab.DEVICE))
        assertFalse(ConsoleSubTabReducer.hasVisibleSubTabs(ConsoleNavState(activeTab = ConsoleTab.DOWNLOADS), downloadsSingle))
        assertEquals(
            DownloadsSubTab.QBITTORRENT,
            ConsoleSubTabReducer.cycleSubTab(ConsoleNavState(activeTab = ConsoleTab.DOWNLOADS), forward = true, ctx).downloadsSubTab,
        )

        val homeXr = ConsoleNavState(activeTab = ConsoleTab.HOME, xrHomeCategory = XrHomeCategory.RECENT)
        assertTrue(ConsoleSubTabReducer.hasVisibleSubTabs(homeXr, ctx))
        assertFalse(ConsoleSubTabReducer.hasVisibleSubTabs(homeXr, ctx.copy(spatial3dActive = false)))
        assertEquals(XrHomeCategory.COLLECTIONS, ConsoleSubTabReducer.cycleSubTab(homeXr, forward = false, ctx).xrHomeCategory)
    }

    @Test
    fun dualButtonChordTrackerHandlesSingleReleaseChordBothOrdersRepeatAndReset() {
        val tracker =
            DualButtonChordTracker(
                leftKeyCode = KeyEvent.KEYCODE_BUTTON_THUMBL,
                rightKeyCode = KeyEvent.KEYCODE_BUTTON_THUMBR,
                leftAction = GamepadAction.APP_DRAWER,
                rightAction = GamepadAction.MEDIA_OVERLAY,
                chordAction = GamepadAction.RECENTER_XR_ANCHOR,
            )

        // When chord disabled, fires immediately on ACTION_DOWN and consumes ACTION_UP
        assertEquals(
            ChordKeyOutcome.EmitAndConsume(GamepadAction.APP_DRAWER),
            tracker.onKeyEvent(KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.ACTION_DOWN, 0, chordEnabled = false),
        )
        assertEquals(
            ChordKeyOutcome.Consume,
            tracker.onKeyEvent(KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.ACTION_UP, 0, chordEnabled = false),
        )

        // Single L3 press+release fires on ACTION_UP when chord enabled
        assertEquals(
            ChordKeyOutcome.Consume,
            tracker.onKeyEvent(KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.ACTION_DOWN, 0, chordEnabled = true),
        )
        assertEquals(
            ChordKeyOutcome.EmitAndConsume(GamepadAction.APP_DRAWER),
            tracker.onKeyEvent(KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.ACTION_UP, 0, chordEnabled = true),
        )

        // L3 then R3 emits RECENTER_XR_ANCHOR immediately and suppresses both releases
        assertEquals(
            ChordKeyOutcome.Consume,
            tracker.onKeyEvent(KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.ACTION_DOWN, 0, chordEnabled = true),
        )
        assertEquals(
            ChordKeyOutcome.EmitAndConsume(GamepadAction.RECENTER_XR_ANCHOR),
            tracker.onKeyEvent(KeyEvent.KEYCODE_BUTTON_THUMBR, KeyEvent.ACTION_DOWN, 0, chordEnabled = true),
        )
        assertEquals(
            ChordKeyOutcome.Consume,
            tracker.onKeyEvent(KeyEvent.KEYCODE_BUTTON_THUMBR, KeyEvent.ACTION_DOWN, 1, chordEnabled = true),
        )
        assertEquals(
            ChordKeyOutcome.Consume,
            tracker.onKeyEvent(KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.ACTION_UP, 0, chordEnabled = true),
        )
        assertEquals(
            ChordKeyOutcome.Consume,
            tracker.onKeyEvent(KeyEvent.KEYCODE_BUTTON_THUMBR, KeyEvent.ACTION_UP, 0, chordEnabled = true),
        )

        // R3 then L3 also emits RECENTER_XR_ANCHOR
        assertEquals(
            ChordKeyOutcome.Consume,
            tracker.onKeyEvent(KeyEvent.KEYCODE_BUTTON_THUMBR, KeyEvent.ACTION_DOWN, 0, chordEnabled = true),
        )
        assertEquals(
            ChordKeyOutcome.EmitAndConsume(GamepadAction.RECENTER_XR_ANCHOR),
            tracker.onKeyEvent(KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.ACTION_DOWN, 0, chordEnabled = true),
        )
        tracker.reset()
        assertEquals(
            ChordKeyOutcome.Consume,
            tracker.onKeyEvent(KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.ACTION_UP, 0, chordEnabled = true),
        )
    }

    @Test
    fun bumperChordOpensGlobalSearchWithoutSwitchingTabs() {
        val bumpers =
            DualButtonChordTracker(
                leftKeyCode = KeyEvent.KEYCODE_BUTTON_L1,
                rightKeyCode = KeyEvent.KEYCODE_BUTTON_R1,
                leftAction = GamepadAction.PREV_TAB,
                rightAction = GamepadAction.NEXT_TAB,
                chordAction = GamepadAction.GLOBAL_SEARCH,
            )
        assertEquals(ChordKeyOutcome.Consume, bumpers.onKeyEvent(KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.ACTION_DOWN, 0))
        assertEquals(
            ChordKeyOutcome.EmitAndConsume(GamepadAction.GLOBAL_SEARCH),
            bumpers.onKeyEvent(KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.ACTION_DOWN, 0),
        )
        assertEquals(ChordKeyOutcome.Consume, bumpers.onKeyEvent(KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.ACTION_UP, 0))
        assertEquals(ChordKeyOutcome.Consume, bumpers.onKeyEvent(KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.ACTION_UP, 0))
    }

    @Test
    fun gamepadTriggerRouterDeduplicatesDigitalAndAnalogPulls() {
        val router = GamepadTriggerRouter()
        // Digital L2 emits once on down, ignores repeat
        assertEquals(
            ChordKeyOutcome.EmitAndConsume(GamepadAction.PREV_SUB_TAB),
            router.onDigitalKey(KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.ACTION_DOWN, 0),
        )
        assertEquals(
            ChordKeyOutcome.Consume,
            router.onDigitalKey(KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.ACTION_DOWN, 1),
        )
        // Simultaneous analog pull does not double-emit
        assertEquals(emptyList<GamepadAction>(), router.onAnalogTriggers(1f, 0f))
        // Release digital only keeps pull latched while analog still down
        assertEquals(ChordKeyOutcome.Consume, router.onDigitalKey(KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.ACTION_UP, 0))
        assertEquals(emptyList<GamepadAction>(), router.onAnalogTriggers(0.5f, 0f))
        // Analog drops below release threshold -> resets latch
        assertEquals(emptyList<GamepadAction>(), router.onAnalogTriggers(0.1f, 0f))
        // Fresh analog R2 pull emits NEXT_SUB_TAB
        assertEquals(listOf(GamepadAction.NEXT_SUB_TAB), router.onAnalogTriggers(0f, 0.9f))
        assertEquals(ChordKeyOutcome.Consume, router.onDigitalKey(KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.ACTION_DOWN, 0))
    }

    @Test
    fun keyDispatchAndSystemBackAlwaysRouteDedicatedBackAndSubTabs() {
        assertEquals(
            KeyDispatchDecision.EmitAndConsume(GamepadAction.BACK, shouldEmit = true),
            KeyDispatchHelper.decide(KeyEvent.KEYCODE_BACK, KeyEvent.ACTION_DOWN, 0, swapNintendoButtons = false),
        )
        assertEquals(
            KeyDispatchDecision.EmitAndConsume(GamepadAction.PREV_SUB_TAB, shouldEmit = true),
            KeyDispatchHelper.decide(KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.ACTION_DOWN, 0, swapNintendoButtons = false),
        )
        assertEquals(
            KeyDispatchDecision.EmitAndConsume(GamepadAction.NEXT_SUB_TAB, shouldEmit = true),
            KeyDispatchHelper.decide(KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.ACTION_DOWN, 0, swapNintendoButtons = false),
        )
        assertEquals(
            SystemBackAction.NAVIGATE_BACK,
            resolveSystemBackAction(isXrAnchorActive = true, hasPhysicalGamepad = true, hasOpenModal = false),
        )
    }

    @Test
    fun recenterChordWorksEverywhereAndSubTabCycleBlockedByModals() {
        var recenterCount = 0
        var tabSwitchCount = 0
        val modalWithVideo = HostModalState(hasActiveMediaPlayer = true)
        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.RECENTER_XR_ANCHOR,
            navState = ConsoleNavState(showOnboarding = true),
            focusState = HostFocusState(),
            modalState = modalWithVideo,
            onUpdateNav = {},
            onUpdateModal = {},
            onResetSettingsFocus = {},
            onBack = {},
            onTabFeedback = { tabSwitchCount += 1 },
            onConfirmFeedback = {},
            onRecenterXrAnchor = { recenterCount += 1 },
            isXrAnchorActive = true,
            hasInTreeDialog = true,
        )
        assertEquals(1, recenterCount)

        val ctx = SubTabCycleContext(hasMediaAccess = true)
        var updatedNav: ConsoleNavState? = null
        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.NEXT_SUB_TAB,
            navState = ConsoleNavState(activeTab = ConsoleTab.MEDIA),
            focusState = HostFocusState(),
            modalState = HostModalState(activeDrawer = ActiveDrawer.APPS),
            onUpdateNav = { updatedNav = it },
            onUpdateModal = {},
            onResetSettingsFocus = {},
            onBack = {},
            onTabFeedback = { tabSwitchCount += 1 },
            onConfirmFeedback = {},
            subTabContext = ctx,
        )
        assertEquals(null, updatedNav)
        assertEquals(0, tabSwitchCount)
    }

    @Test
    fun adaptiveFilterToggleAndBackHandlingSupportInlineAndPopupModes() {
        val base = ConsoleNavState(activeTab = ConsoleTab.ALL_GAMES)
        val inlineExpanded = ConsoleNavReducer.toggleFilterBar(base, isInlineFilterVisible = true)
        assertTrue(inlineExpanded.inlineFilterExpanded)
        assertFalse(inlineExpanded.showFilterBar)
        assertEquals(1, inlineExpanded.inlineFilterFocusEpoch)

        val backCollapsed = ConsoleNavReducer.onBack(inlineExpanded, hasModalOpen = false, isInlineFilterFocused = true)
        assertEquals(BackEffect.CLOSED_FILTER, backCollapsed.effect)
        assertFalse(backCollapsed.state.inlineFilterExpanded)

        val popupOpened = ConsoleNavReducer.toggleFilterBar(base, isInlineFilterVisible = false)
        assertTrue(popupOpened.showFilterBar)
        assertFalse(popupOpened.inlineFilterExpanded)

        // dispatchBack clears inline filter text editing even when popup showFilterBar is false
        var clearedEdit = false
        HostNavCoordinator.dispatchBack(
            state =
                ShellUiState(
                    navState = inlineExpanded,
                    isSyncing = false,
                    activeDownloadCount = 0,
                    swapNintendoButtons = false,
                    activeBanner = null,
                    activeConflict = null,
                    modalState = HostModalState(),
                    settingsFocusState = SettingsFocusReducer.initial(),
                    filterEditingFieldKey = "search",
                ),
            onClearFilterEdit = { clearedEdit = true },
            onUpdateSettingsFocus = {},
            onDismissModal = {},
            onApplyNav = {},
            onBackFeedback = {},
        )
        assertTrue(clearedEdit)
    }

    @Test
    fun hintBarShowsDynamicSubTabsAndXrRecenterWithoutStaleR2Search() {
        val media = ConsoleNavState(activeTab = ConsoleTab.MEDIA)
        val layout =
            resolveHintBarLayout(
                navState = media,
                settingsFocusState = SettingsFocusReducer.initial(),
                filterEditingFieldKey = null,
                hasVisibleSubTabs = true,
                isXrAnchorActive = true,
            )
        assertTrue(layout.leftPinned.any { it.action == GamepadAction.PREV_SUB_TAB })
        assertTrue(layout.rightPinned.any { it.action == GamepadAction.RECENTER_XR_ANCHOR })
        assertFalse(layout.contextual.any { it.action == GamepadAction.GLOBAL_SEARCH })

        val layoutNoSubTabsNoXr =
            resolveHintBarLayout(
                navState = media,
                settingsFocusState = SettingsFocusReducer.initial(),
                filterEditingFieldKey = null,
                hasVisibleSubTabs = false,
                isXrAnchorActive = false,
            )
        assertFalse(layoutNoSubTabsNoXr.leftPinned.any { it.action == GamepadAction.PREV_SUB_TAB })
        assertFalse(layoutNoSubTabsNoXr.rightPinned.any { it.action == GamepadAction.RECENTER_XR_ANCHOR })

        val discoverRequests = ConsoleNavState(activeTab = ConsoleTab.DISCOVER, discoverSubTab = DiscoverSubTab.REQUESTS)
        val requestsLayout =
            resolveHintBarLayout(
                navState = discoverRequests,
                settingsFocusState = SettingsFocusReducer.initial(),
                filterEditingFieldKey = null,
                hasVisibleSubTabs = true,
            )
        assertFalse(requestsLayout.contextual.any { it.action == GamepadAction.FILTER_BAR })
    }

    @Test
    fun librarySearchQueryClearsAcrossLibraryDestinationsWhilePreservingQuickFilters() {
        val original =
            FilterState(
                query = "Zelda",
                sortMode = SortMode.NAME_ASC,
                installFilter = InstallFilter.INSTALLED,
                favoritesOnly = true,
            )
        val cleared = clearLibrarySearchQuery(original)
        assertEquals("", cleared.query)
        assertEquals(SortMode.NAME_ASC, cleared.sortMode)
        assertEquals(InstallFilter.INSTALLED, cleared.installFilter)
        assertTrue(cleared.favoritesOnly)

        val allGames = ConsoleNavState(activeTab = ConsoleTab.ALL_GAMES)
        val systems = ConsoleNavReducer.selectTab(allGames, ConsoleTab.SYSTEMS)
        val ps2 = ConsoleNavReducer.openSystemCatalog(systems, "ps2")
        val gc = ConsoleNavReducer.openSystemCatalog(ps2, "gc")
        val detail = ConsoleNavReducer.openGameDetail(allGames, "g1")

        assertTrue(shouldClearLibrarySearchOnNav(allGames, systems))
        assertTrue(shouldClearLibrarySearchOnNav(ps2, gc))
        assertTrue(shouldClearLibrarySearchOnNav(ps2, allGames))
        assertFalse(shouldClearLibrarySearchOnNav(allGames, detail))
        assertFalse(shouldClearLibrarySearchOnNav(ps2, ps2))
    }

    @Test
    fun mediaAndDiscoverSearchClearWhenLeavingTabOrSwitchingSubTab() {
        val mediaDiscover = ConsoleNavState(activeTab = ConsoleTab.MEDIA, mediaSubTab = MediaSubTab.DISCOVER)
        val mediaMovies = ConsoleSubTabReducer.selectMediaSubTab(mediaDiscover, MediaSubTab.MOVIES)
        val home = ConsoleNavReducer.selectTab(mediaMovies, ConsoleTab.HOME)

        assertTrue(shouldResetMediaFilterOnNav(mediaDiscover, mediaMovies))
        assertTrue(shouldResetMediaFilterOnNav(mediaMovies, home))
        assertFalse(shouldResetMediaFilterOnNav(mediaMovies, mediaMovies))

        val mediaFilter =
            dev.odindeck.launcher.ui.jellyfin.MediaFilterState(
                query = "matrix",
                watchFilter = dev.odindeck.launcher.ui.jellyfin.MediaWatchFilter.UNWATCHED,
                sortMode = dev.odindeck.launcher.ui.jellyfin.MediaSortMode.YEAR_DESC,
            )
        val clearedMedia = clearMediaSearchQuery(mediaFilter)
        assertEquals("", clearedMedia.query)
        assertEquals(dev.odindeck.launcher.ui.jellyfin.MediaWatchFilter.UNWATCHED, clearedMedia.watchFilter)
        assertEquals(dev.odindeck.launcher.ui.jellyfin.MediaSortMode.YEAR_DESC, clearedMedia.sortMode)

        val discoverMovies =
            ConsoleNavState(
                activeTab = ConsoleTab.DISCOVER,
                discoverSubTab = DiscoverSubTab.MOVIES_TV,
            )
        val discoverRoms = ConsoleSubTabReducer.selectDiscoverSubTab(discoverMovies, DiscoverSubTab.ROMS)
        val discoverRequests = ConsoleSubTabReducer.selectDiscoverSubTab(discoverRoms, DiscoverSubTab.REQUESTS)

        assertTrue(shouldClearSeerrSearchOnNav(discoverMovies, discoverRoms))
        assertTrue(shouldClearSeerrSearchOnNav(discoverMovies, home))
        assertFalse(shouldClearSeerrSearchOnNav(discoverMovies, discoverMovies))
        assertTrue(shouldClearSeerrSearchOnNav(discoverRoms, discoverRequests))
        assertFalse(shouldClearSeerrSearchOnNav(discoverRequests, discoverMovies))

        assertTrue(shouldClearRedumpSearchOnNav(discoverRoms, discoverMovies))
        assertTrue(shouldClearRedumpSearchOnNav(discoverRoms, discoverRequests))
        assertTrue(shouldClearRedumpSearchOnNav(discoverRoms, home))
        assertFalse(shouldClearRedumpSearchOnNav(discoverRoms, discoverRoms))
        assertTrue(shouldClearRedumpSearchOnNav(discoverMovies, discoverRequests))
        assertFalse(shouldClearRedumpSearchOnNav(discoverRequests, discoverRoms))
    }

    @Test
    fun mediaPosterCardWidthMatchesGridColumnsAcrossLandscapeAndPortrait() {
        val landscapeWidth = resolveMediaPosterCardWidth(availableWidth = 784.dp, gridColumns = 5, isCompactPortrait = false)
        assertEquals((784f - 48f) / 5f, landscapeWidth.value, 0.01f)

        val portraitWidth = resolveMediaPosterCardWidth(availableWidth = 360.dp, gridColumns = 6, isCompactPortrait = true)
        assertEquals((360f - 24f) / 3f, portraitWidth.value, 0.01f)
    }

    @Test
    fun compactPortraitHintBudgetAndPopupHintLabelsAvoidClipping() {
        val rightPinned =
            listOf(
                GamepadHint("START", "Menu", GamepadAction.QUICK_MENU),
                GamepadHint("L3", "Apps", GamepadAction.APP_DRAWER),
            )
        assertTrue(resolveRightPinnedHints(rightPinned, screenWidthDp = 412, fontScale = 1.0f, hasActiveMedia = false).isEmpty())
        assertEquals(2, resolveContextualHintBudgetForPinned(screenWidthDp = 412, fontScale = 1.0f, pinnedCount = 2))

        val mediaPopup = ConsoleNavState(activeTab = ConsoleTab.MEDIA, showFilterBar = true)
        val mediaLayout =
            resolveHintBarLayout(
                navState = mediaPopup,
                settingsFocusState = SettingsFocusReducer.initial(),
                filterEditingFieldKey = null,
                hasVisibleSubTabs = true,
            )
        assertEquals(listOf("Close Filter", "Filter"), mediaLayout.contextual.map { it.label })

        val discover = ConsoleNavState(activeTab = ConsoleTab.DISCOVER, discoverSubTab = DiscoverSubTab.MOVIES_TV)
        val discoverLayout =
            resolveHintBarLayout(
                navState = discover,
                settingsFocusState = SettingsFocusReducer.initial(),
                filterEditingFieldKey = null,
                hasVisibleSubTabs = true,
            )
        assertTrue(discoverLayout.contextual.any { it.action == GamepadAction.FILTER_BAR && it.label == "Filter" })
    }

    @Test
    fun visibleTabsIncludeDiscoverWhenSeerrOrRedumpIsEnabled() {
        val enabled = PluginId.DEFAULT_UPGRADE_ENABLED + PluginId.JELLYFIN + PluginId.SEERR
        val tabs =
            PluginRegistry.visibleTabs(
                enabledPluginIds = enabled,
                hasLocalMedia = false,
                hasSeerrConfigured = true,
                hasRedumpConfigured = false,
            )
        assertTrue(ConsoleTab.DISCOVER in tabs)
    }

    @Test
    fun mediaAndDownloadsTabAndSubTabVisibilityRespectPluginAndLocalMediaRules() {
        val noMediaOrDownloadPlugins = setOf(PluginId.PC_STREAMING, PluginId.STREAMING_HUB)

        // Turning off Jellyfin (with no detected local media) hides Media tab;
        // turning off Jellyfin + Redump + RomM (+ Seerr) hides Downloads tab.
        val allOffTabs =
            PluginRegistry.visibleTabs(
                enabledPluginIds = noMediaOrDownloadPlugins,
                hasLocalMedia = false,
                hasSeerrConfigured = false,
                hasRedumpConfigured = false,
            )
        assertFalse(ConsoleTab.MEDIA in allOffTabs)
        assertFalse(ConsoleTab.DOWNLOADS in allOffTabs)

        // Detected local media keeps Media tab visible, while Downloads stays hidden if RomM/Jellyfin/Redump/Seerr are off.
        val localOnlyTabs =
            PluginRegistry.visibleTabs(
                enabledPluginIds = noMediaOrDownloadPlugins,
                hasLocalMedia = true,
            )
        assertTrue(ConsoleTab.MEDIA in localOnlyTabs)
        assertFalse(ConsoleTab.DOWNLOADS in localOnlyTabs)

        // When Jellyfin is off, only Media subtabs with detected local media are visible.
        assertEquals(
            listOf(MediaSubTab.MOVIES),
            dev.odindeck.launcher.ui.jellyfin.resolveVisibleMediaSubTabs(
                isJellyfinEnabled = false,
                hasLocalMovies = true,
                hasLocalTvShows = false,
            ),
        )
        assertEquals(
            listOf(MediaSubTab.TV_SHOWS),
            dev.odindeck.launcher.ui.jellyfin.resolveVisibleMediaSubTabs(
                isJellyfinEnabled = false,
                hasLocalMovies = false,
                hasLocalTvShows = true,
            ),
        )
        assertEquals(
            listOf(MediaSubTab.MOVIES, MediaSubTab.TV_SHOWS),
            dev.odindeck.launcher.ui.jellyfin.resolveVisibleMediaSubTabs(
                isJellyfinEnabled = false,
                hasLocalMovies = true,
                hasLocalTvShows = true,
            ),
        )
        assertEquals(
            MediaSubTab.MOVIES,
            dev.odindeck.launcher.ui.jellyfin.sanitizeSelectedMediaSubTab(
                selected = MediaSubTab.DISCOVER,
                visible = listOf(MediaSubTab.MOVIES, MediaSubTab.TV_SHOWS),
            ),
        )

        // Redump requires RomM and Seerr requires Jellyfin, so enabling them without their
        // parent services keeps Discover and Downloads hidden.
        val orphanedAddonsTabs =
            PluginRegistry.visibleTabs(
                enabledPluginIds = noMediaOrDownloadPlugins + PluginId.REDUMP_IMPORTER + PluginId.SEERR,
                hasRedumpConfigured = true,
                hasSeerrConfigured = true,
            )
        assertFalse(ConsoleTab.DISCOVER in orphanedAddonsTabs)
        assertFalse(ConsoleTab.DOWNLOADS in orphanedAddonsTabs)

        // Downloads sub-tab helper hides Device Downloads when both RomM and Jellyfin are off.
        val downloadsSubTabs =
            dev.odindeck.launcher.ui.downloads.resolveVisibleDownloadsSubTabs(
                isRedumpActive = true,
                isSeerrActive = false,
                isRommEnabled = false,
                isJellyfinEnabled = false,
            )
        assertEquals(listOf(DownloadsSubTab.QBITTORRENT), downloadsSubTabs)
        assertEquals(
            DownloadsSubTab.QBITTORRENT,
            dev.odindeck.launcher.ui.downloads
                .sanitizeSelectedDownloadsSubTab(DownloadsSubTab.DEVICE, downloadsSubTabs),
        )
    }
}
