package dev.odindeck.launcher.ui

import android.view.KeyEvent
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
}
