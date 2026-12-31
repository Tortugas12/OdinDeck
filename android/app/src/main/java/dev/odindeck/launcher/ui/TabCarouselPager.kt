package dev.odindeck.launcher.ui

import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import dev.odindeck.launcher.ui.input.HandFocusToOpenPage
import dev.odindeck.launcher.ui.input.KeepPagerInPlaceOnFocus
import dev.odindeck.launcher.ui.input.LocalPagerPageActive
import dev.odindeck.launcher.ui.input.TabSwitchFocus
import dev.odindeck.launcher.ui.input.blockFocusEntry
import dev.odindeck.launcher.ui.input.holdKeysWhileSwitchingTabs
import dev.odindeck.launcher.ui.input.reportPageFocus
import dev.odindeck.launcher.ui.motion.OdinDeckMotion
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive

internal const val INFINITE_PAGER_PAGE_COUNT = Int.MAX_VALUE

/**
 * Safely clamps an active tab index into the live [visibleTabs] bounds so dynamic
 * streaming-only filtering or plugin toggles never trigger a HorizontalPager out-of-bounds crash.
 */
internal fun resolveSafePagerPage(
    activeTab: ConsoleTab,
    visibleTabs: List<ConsoleTab>,
    fallbackPage: Int = 0,
): Int {
    if (visibleTabs.isEmpty()) return 0
    val found = visibleTabs.indexOf(activeTab)
    if (found >= 0) return found
    return fallbackPage.coerceIn(0, visibleTabs.lastIndex)
}

internal fun resolveInfinitePagerPageCount(visibleTabCount: Int): Int =
    if (visibleTabCount <= 1) visibleTabCount.coerceAtLeast(1) else INFINITE_PAGER_PAGE_COUNT

internal fun resolveInfinitePagerInitialPage(
    initialTabIndex: Int,
    visibleTabCount: Int,
): Int {
    if (visibleTabCount <= 1) return 0
    val safeIndex = Math.floorMod(initialTabIndex, visibleTabCount)
    val midpoint = INFINITE_PAGER_PAGE_COUNT / 2
    return midpoint - Math.floorMod(midpoint, visibleTabCount) + safeIndex
}

internal fun mapVirtualPageToTabIndex(
    virtualPage: Int,
    visibleTabCount: Int,
): Int {
    if (visibleTabCount <= 0) return 0
    return Math.floorMod(virtualPage, visibleTabCount)
}

/**
 * Computes the target virtual page for smooth circular wrap-around without snapping back.
 *
 * Always selects the shortest circular signed delta in `(-N/2, +N/2]` so direct top-bar
 * taps match the visual circular carousel position (e.g., tapping `Downloads` to the left
 * of `Home` slides `-1` left) and `L1`/`R1` wraps cleanly at the ends. Uses [preferForward]
 * to break exact half-circle ties (e.g., 2-tab carousels or even `N` at `N/2`).
 */
internal fun resolveCircularTargetVirtualPage(
    currentVirtualPage: Int,
    targetTabIndex: Int,
    visibleTabCount: Int,
    preferForward: Boolean? = null,
): Int {
    if (visibleTabCount <= 1) return 0
    val currentTabIdx = mapVirtualPageToTabIndex(currentVirtualPage, visibleTabCount)
    val safeTargetIdx = mapVirtualPageToTabIndex(targetTabIndex, visibleTabCount)
    if (currentTabIdx == safeTargetIdx) return currentVirtualPage
    val forwardDist = Math.floorMod(safeTargetIdx - currentTabIdx, visibleTabCount)
    val backwardDist = Math.floorMod(currentTabIdx - safeTargetIdx, visibleTabCount)
    val delta =
        when {
            forwardDist < backwardDist -> forwardDist
            backwardDist < forwardDist -> -backwardDist
            else ->
                when (preferForward) {
                    true -> forwardDist
                    false -> -backwardDist
                    null -> safeTargetIdx - currentTabIdx
                }
        }
    return currentVirtualPage + delta
}

internal fun shouldEnableTabPagerSwipe(
    visibleTabCount: Int,
    navState: ConsoleNavState,
    hasModalOpen: Boolean,
    spatial3dActive: Boolean,
): Boolean =
    visibleTabCount > 1 &&
        !spatial3dActive &&
        !hasModalOpen &&
        !navState.showOnboarding &&
        !navState.isSettingsOpen &&
        navState.currentDestination is TabDestination.Root

/**
 * A console folder is not a pager page, so it switches tabs with the same swipe through
 * [dev.odindeck.launcher.ui.input.horizontalTabSwipeGesture] instead.
 */
internal fun shouldEnableCatalogTabSwipe(
    visibleTabCount: Int,
    navState: ConsoleNavState,
    hasModalOpen: Boolean,
    spatial3dActive: Boolean,
): Boolean =
    visibleTabCount > 1 &&
        !spatial3dActive &&
        !hasModalOpen &&
        !navState.showOnboarding &&
        !navState.isSettingsOpen &&
        navState.currentDestination is TabDestination.SystemCatalog

/**
 * Guards programmatic pager scrolls so an in-progress user drag/fling never fights a
 * state-driven tab update.
 */
internal fun shouldAnimatePagerToTarget(
    targetPage: Int,
    currentPage: Int,
    isScrollInProgress: Boolean,
): Boolean = targetPage != currentPage && !isScrollInProgress

/** Whether the pager still has to slide, or is sliding, to a tab chosen by button, tap or shortcut. */
internal fun isPagerSyncPending(
    syncedTab: ConsoleTab,
    activeTab: ConsoleTab,
): Boolean = syncedTab != activeTab

/**
 * Only the currently settled active pager page may acquire focus; prefetched or off-screen
 * pages are blocked so `RequestInitialFocus` cannot trigger `HorizontalPager` BringIntoView
 * jumps to adjacent tabs.
 */
internal fun isPagerPageFocusActive(
    virtualIndex: Int,
    settledPage: Int,
    isScrollInProgress: Boolean,
    pageTab: ConsoleTab,
    activeTab: ConsoleTab,
): Boolean = virtualIndex == settledPage && !isScrollInProgress && pageTab == activeTab

/**
 * True virtual infinite circular HorizontalPager wrapping root tab screens.
 *
 * HorizontalPager alone owns horizontal slide transitions for root tabs (no outer
 * AnimatedContent wrapper), uses `pagerState` as the single source of truth during drags,
 * and caps flings strictly to 1 tab at a time.
 */
@Composable
internal fun TabCarouselPager(
    navState: ConsoleNavState,
    visibleTabs: List<ConsoleTab>,
    hasModalOpen: Boolean,
    spatial3dActive: Boolean,
    onSelectTab: (ConsoleTab, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onCurrentPageTabChanged: (ConsoleTab, Boolean) -> Unit = { _, _ -> },
    pageContent: @Composable (ConsoleTab) -> Unit,
) {
    val safeTabs = remember(visibleTabs) { visibleTabs.ifEmpty { listOf(ConsoleTab.HOME) } }
    val latestNavState by rememberUpdatedState(navState)
    val latestOnSelectTab by rememberUpdatedState(onSelectTab)
    val latestOnCurrentPageTabChanged by rememberUpdatedState(onCurrentPageTabChanged)
    val initialIndex = resolveSafePagerPage(navState.activeTab, safeTabs)
    val initialVirtualPage =
        remember(safeTabs.size) {
            resolveInfinitePagerInitialPage(initialIndex, safeTabs.size)
        }
    val pagerState =
        rememberPagerState(
            initialPage = initialVirtualPage,
            pageCount = { resolveInfinitePagerPageCount(safeTabs.size) },
        )

    val isUserDragged by pagerState.interactionSource.collectIsDraggedAsState()
    val switchFocus = remember(pagerState) { TabSwitchFocus() }
    var syncedTab by remember(pagerState) { mutableStateOf(navState.activeTab) }
    SyncPagerWithNavStateEffect(pagerState, navState, safeTabs, isUserDragged, spatial3dActive) { syncedTab = it }
    ObservePagerTabTransitionsEffect(
        pagerState = pagerState,
        initialVirtualPage = initialVirtualPage,
        safeTabs = safeTabs,
        latestNavState = latestNavState,
        syncedTab = { syncedTab },
        latestOnSelectTab = latestOnSelectTab,
        latestOnCurrentPageTabChanged = latestOnCurrentPageTabChanged,
    )

    val swipeEnabled = shouldEnableTabPagerSwipe(safeTabs.size, navState, hasModalOpen, spatial3dActive)
    val flingBehavior =
        PagerDefaults.flingBehavior(
            state = pagerState,
            snapPositionalThreshold = 0.35f,
            pagerSnapDistance = PagerSnapDistance.atMost(1),
        )
    HorizontalPager(
        state = pagerState,
        userScrollEnabled = swipeEnabled,
        flingBehavior = flingBehavior,
        beyondViewportPageCount = 0,
        key = { virtualIndex -> virtualIndex },
        bringIntoViewSpec = KeepPagerInPlaceOnFocus,
        modifier =
            modifier.fillMaxSize().holdKeysWhileSwitchingTabs(switchFocus, pagerState) {
                pagerState.isScrollInProgress || isPagerSyncPending(syncedTab, latestNavState.activeTab)
            },
    ) { virtualIndex ->
        val tabIdx = mapVirtualPageToTabIndex(virtualIndex, safeTabs.size)
        val pageTab = safeTabs.getOrNull(tabIdx) ?: return@HorizontalPager
        val isPageActive =
            isPagerPageFocusActive(
                virtualIndex = virtualIndex,
                settledPage = pagerState.settledPage,
                isScrollInProgress = pagerState.isScrollInProgress,
                pageTab = pageTab,
                activeTab = navState.activeTab,
            )
        CompositionLocalProvider(LocalPagerPageActive provides isPageActive) {
            val pageRequester = HandFocusToOpenPage(switchFocus, virtualIndex, isPageActive)
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .reportPageFocus(switchFocus, virtualIndex)
                        .focusRequester(pageRequester)
                        .blockFocusEntry(!isPageActive),
            ) {
                pageContent(pageTab)
            }
        }
    }
}

@Composable
private fun SyncPagerWithNavStateEffect(
    pagerState: androidx.compose.foundation.pager.PagerState,
    navState: ConsoleNavState,
    safeTabs: List<ConsoleTab>,
    isUserDragged: Boolean,
    spatial3dActive: Boolean,
    onSynced: (ConsoleTab) -> Unit,
) {
    LaunchedEffect(navState.activeTab, navState.lastTransitionForward, safeTabs) {
        if (isUserDragged) {
            onSynced(navState.activeTab)
            return@LaunchedEffect
        }
        val currentTabIdx = mapVirtualPageToTabIndex(pagerState.currentPage, safeTabs.size)
        val targetTabIdx = resolveSafePagerPage(navState.activeTab, safeTabs, currentTabIdx)
        val targetVirtualPage =
            resolveCircularTargetVirtualPage(
                currentVirtualPage = pagerState.currentPage,
                targetTabIndex = targetTabIdx,
                visibleTabCount = safeTabs.size,
                preferForward = navState.lastTransitionForward,
            )
        try {
            if (shouldAnimatePagerToTarget(targetVirtualPage, pagerState.currentPage, isUserDragged)) {
                if (spatial3dActive) {
                    pagerState.scrollToPage(targetVirtualPage)
                } else {
                    pagerState.animateScrollToPage(targetVirtualPage, animationSpec = tween(OdinDeckMotion.TAB_TRANSITION_MS))
                }
            }
        } finally {
            // A finger that stops the slide decides where it ends. A newer tab change does its own sync instead.
            if (currentCoroutineContext().isActive) onSynced(navState.activeTab)
        }
    }
}

@Composable
private fun ObservePagerTabTransitionsEffect(
    pagerState: androidx.compose.foundation.pager.PagerState,
    initialVirtualPage: Int,
    safeTabs: List<ConsoleTab>,
    latestNavState: ConsoleNavState,
    syncedTab: () -> ConsoleTab,
    latestOnSelectTab: (ConsoleTab, Boolean) -> Unit,
    latestOnCurrentPageTabChanged: (ConsoleTab, Boolean) -> Unit,
) {
    var lastCurrentVirtualPage by remember(pagerState) { mutableIntStateOf(initialVirtualPage) }
    var lastSettledVirtualPage by remember(pagerState) { mutableIntStateOf(initialVirtualPage) }
    val currentNavState by rememberUpdatedState(latestNavState)

    LaunchedEffect(pagerState, safeTabs) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { virtualPage ->
                val movedForward =
                    if (virtualPage == lastCurrentVirtualPage) {
                        currentNavState.lastTransitionForward
                    } else {
                        virtualPage > lastCurrentVirtualPage
                    }
                lastCurrentVirtualPage = virtualPage
                val tabIdx = mapVirtualPageToTabIndex(virtualPage, safeTabs.size)
                val tab = safeTabs.getOrNull(tabIdx) ?: return@collect
                latestOnCurrentPageTabChanged(tab, movedForward)
            }
    }

    LaunchedEffect(pagerState, safeTabs) {
        snapshotFlow { pagerState.settledPage to pagerState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { (settled, scrolling) ->
                // Between two quick presses the slide stops for a moment, on a tab that nobody chose.
                if (scrolling || isPagerSyncPending(syncedTab(), currentNavState.activeTab)) return@collect
                val movedForward =
                    if (settled == lastSettledVirtualPage) {
                        currentNavState.lastTransitionForward
                    } else {
                        settled > lastSettledVirtualPage
                    }
                lastSettledVirtualPage = settled
                val tabIdx = mapVirtualPageToTabIndex(settled, safeTabs.size)
                val tab = safeTabs.getOrNull(tabIdx) ?: return@collect
                if (tab != currentNavState.activeTab) {
                    latestOnSelectTab(tab, movedForward)
                }
            }
    }
}
