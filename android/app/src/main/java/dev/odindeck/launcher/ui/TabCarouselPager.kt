package dev.odindeck.launcher.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.distinctUntilChanged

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
 * Guards programmatic pager scrolls so an in-progress user drag/fling never fights a
 * state-driven tab update.
 */
internal fun shouldAnimatePagerToTarget(
    targetPage: Int,
    currentPage: Int,
    isScrollInProgress: Boolean,
): Boolean = targetPage != currentPage && !isScrollInProgress

/**
 * Swipeable HorizontalPager wrapping root tab screens. Uses a bidirectional sync guard
 * ([isScrollInProgress] + [rememberUpdatedState]) and caps flings to 1 tab at a time.
 */
@Composable
internal fun TabCarouselPager(
    navState: ConsoleNavState,
    visibleTabs: List<ConsoleTab>,
    hasModalOpen: Boolean,
    spatial3dActive: Boolean,
    onSelectTab: (ConsoleTab) -> Unit,
    modifier: Modifier = Modifier,
    pageContent: @Composable (ConsoleTab) -> Unit,
) {
    val safeTabs = visibleTabs.ifEmpty { listOf(ConsoleTab.HOME) }
    val latestNavState by rememberUpdatedState(navState)
    val latestOnSelectTab by rememberUpdatedState(onSelectTab)
    val initialIndex = resolveSafePagerPage(navState.activeTab, safeTabs)
    val pagerState =
        rememberPagerState(
            initialPage = initialIndex,
            pageCount = { safeTabs.size },
        )

    LaunchedEffect(navState.activeTab, safeTabs) {
        val target = resolveSafePagerPage(navState.activeTab, safeTabs, pagerState.currentPage)
        if (shouldAnimatePagerToTarget(target, pagerState.currentPage, pagerState.isScrollInProgress)) {
            if (spatial3dActive) {
                pagerState.scrollToPage(target)
            } else {
                pagerState.animateScrollToPage(target)
            }
        }
    }

    LaunchedEffect(pagerState, safeTabs) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settled ->
                if (pagerState.isScrollInProgress) return@collect
                val tab = safeTabs.getOrNull(settled) ?: return@collect
                if (tab != latestNavState.activeTab) {
                    latestOnSelectTab(tab)
                }
            }
    }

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
        key = { index -> safeTabs.getOrNull(index)?.name ?: index },
        modifier = modifier.fillMaxSize(),
    ) { pageIndex ->
        val pageTab = safeTabs.getOrNull(pageIndex) ?: return@HorizontalPager
        pageContent(pageTab)
    }
}
