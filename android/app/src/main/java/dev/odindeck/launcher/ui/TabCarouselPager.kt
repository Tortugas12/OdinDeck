package dev.odindeck.launcher.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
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
 * Swipeable HorizontalPager wrapping root tab screens. Inner horizontal rows (e.g. LazyRow shelves)
 * naturally consume horizontal drag deltas first; vertical space and edge overshoot switch tabs cleanly.
 * Gamepad L1/R1 switching drives [navState.activeTab] and syncs the pager smoothly.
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
    val currentActiveTab by rememberUpdatedState(navState.activeTab)
    val latestOnSelectTab by rememberUpdatedState(onSelectTab)
    val initialIndex = resolveSafePagerPage(navState.activeTab, safeTabs)
    val pagerState =
        rememberPagerState(
            initialPage = initialIndex,
            pageCount = { safeTabs.size },
        )

    LaunchedEffect(navState.activeTab, safeTabs) {
        val target = resolveSafePagerPage(navState.activeTab, safeTabs, pagerState.currentPage)
        if (target != pagerState.currentPage) {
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
                val tab = safeTabs.getOrNull(settled) ?: return@collect
                if (tab != currentActiveTab) {
                    latestOnSelectTab(tab)
                }
            }
    }

    val swipeEnabled = shouldEnableTabPagerSwipe(safeTabs.size, navState, hasModalOpen, spatial3dActive)
    HorizontalPager(
        state = pagerState,
        userScrollEnabled = swipeEnabled,
        beyondViewportPageCount = 0,
        key = { index -> safeTabs.getOrNull(index)?.name ?: index },
        modifier = modifier.fillMaxSize(),
    ) { pageIndex ->
        val pageTab = safeTabs.getOrNull(pageIndex) ?: return@HorizontalPager
        pageContent(pageTab)
    }
}
