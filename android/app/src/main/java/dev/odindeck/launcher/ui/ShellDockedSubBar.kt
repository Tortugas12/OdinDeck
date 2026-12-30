package dev.odindeck.launcher.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.odindeck.launcher.ui.components.DockedSubBar
import dev.odindeck.launcher.ui.components.DockedSubBarAction
import dev.odindeck.launcher.ui.components.DockedSubBarModel
import dev.odindeck.launcher.ui.components.SubTabPillEntry
import dev.odindeck.launcher.ui.discover.DiscoverSubTab
import dev.odindeck.launcher.ui.discover.SeerrRequestFilter
import dev.odindeck.launcher.ui.discover.buildRedumpRequestedRoms
import dev.odindeck.launcher.ui.discover.filterDisplayedSeerrRequests
import dev.odindeck.launcher.ui.downloads.DownloadsSubTab
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.xr.XrHomeCategory
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal fun resolveInitialHostTabs(
    prefs: dev.odindeck.launcher.data.theme.LauncherPreferences,
    deps: HostDeps,
): List<ConsoleTab> {
    val hasLocalMedia =
        deps.jellyfinDownloadsViewModel
            ?.uiState
            ?.value
            ?.localVideos
            ?.isNotEmpty() == true
    return dev.odindeck.launcher.core.plugin.PluginRegistry.visibleTabs(
        enabledPluginIds = prefs.enabledPluginIds,
        hasLocalMedia = hasLocalMedia,
    )
}

internal fun applyHostNavigationSideEffects(
    previous: ConsoleNavState,
    updated: ConsoleNavState,
    deps: HostDeps,
) {
    if (shouldClearLibrarySearchOnNav(previous, updated)) {
        val current = deps.launcherViewModel.filterState.value
        val cleared = clearLibrarySearchQuery(current)
        if (cleared != current) deps.launcherViewModel.updateFilter(cleared)
    }
    if (shouldResetMediaFilterOnNav(previous, updated)) {
        val jfVm = deps.jellyfinViewModel
        if (jfVm != null) {
            val current = jfVm.mediaFilterState.value
            val cleared = clearMediaSearchQuery(current)
            if (cleared != current) jfVm.mediaFilterState.value = cleared
        }
    }
    if (shouldClearSeerrSearchOnNav(previous, updated)) {
        deps.seerrViewModel?.clearSearch(preserveTypeFilter = true)
    }
    if (shouldClearRedumpSearchOnNav(previous, updated)) {
        deps.redumpImporterViewModel?.clearBrowseQuery()
    }
}

internal fun hasShellDockedSubBar(
    navState: ConsoleNavState,
    state: ShellUiState,
    spatial3dActive: Boolean,
): Boolean =
    when (val dest = navState.currentDestination) {
        is TabDestination.SystemCatalog -> true
        is TabDestination.Root ->
            when (dest.tab) {
                ConsoleTab.MEDIA ->
                    state.subTabContext.hasMediaAccess && state.subTabContext.visibleMediaSubTabs.isNotEmpty()
                ConsoleTab.DISCOVER -> state.subTabContext.visibleDiscoverSubTabs.size > 1
                ConsoleTab.DOWNLOADS -> state.subTabContext.visibleDownloadsSubTabs.size > 1
                ConsoleTab.HOME -> spatial3dActive
                else -> false
            }
        else -> false
    }

@Composable
internal fun ShellDockedSubBar(
    navState: ConsoleNavState,
    state: ShellUiState,
    deps: HostDeps,
    cb: HostSideEffectCallbacks,
    spatial3dActive: Boolean,
) {
    val model =
        when (val dest = navState.currentDestination) {
            is TabDestination.SystemCatalog -> rememberSystemBreadcrumbModel(dest.platformId, deps, cb)
            is TabDestination.Root ->
                when (dest.tab) {
                    ConsoleTab.MEDIA ->
                        if (state.subTabContext.hasMediaAccess && state.subTabContext.visibleMediaSubTabs.isNotEmpty()) {
                            rememberMediaSubBarModel(navState, state, deps, cb)
                        } else {
                            DockedSubBarModel.None
                        }
                    ConsoleTab.DISCOVER ->
                        if (state.subTabContext.visibleDiscoverSubTabs.size > 1) {
                            rememberDiscoverSubBarModel(navState, state, deps, cb)
                        } else {
                            DockedSubBarModel.None
                        }
                    ConsoleTab.DOWNLOADS ->
                        if (state.subTabContext.visibleDownloadsSubTabs.size > 1) {
                            rememberDownloadsSubBarModel(navState, state, deps, cb)
                        } else {
                            DockedSubBarModel.None
                        }
                    ConsoleTab.HOME ->
                        if (spatial3dActive) rememberXrHomeSubBarModel(navState, cb) else DockedSubBarModel.None
                    else -> DockedSubBarModel.None
                }
            else -> DockedSubBarModel.None
        }
    DockedSubBar(model = model, spatial3dActive = spatial3dActive)
}

@Composable
private fun rememberSystemBreadcrumbModel(
    platformId: String,
    deps: HostDeps,
    cb: HostSideEffectCallbacks,
): DockedSubBarModel.Breadcrumb {
    val platforms by deps.launcherViewModel.platforms.collectAsStateWithLifecycle()
    val activePlatform = platforms.firstOrNull { it.id == platformId }
    val slug = activePlatform?.let { it.fsSlug.ifBlank { it.slug } }
    val countLabel = activePlatform?.takeIf { it.romCount > 0 }?.let { "${it.romCount} games" }
    return DockedSubBarModel.Breadcrumb(
        parentLabel = ConsoleTab.SYSTEMS.label,
        currentLabel = activePlatform?.name ?: "Library",
        platformSlug = slug,
        customIconPath = activePlatform?.customIconPath,
        itemCountLabel = countLabel,
        onBack = cb.onBack,
    )
}

@Composable
private fun rememberMediaSubBarModel(
    navState: ConsoleNavState,
    state: ShellUiState,
    deps: HostDeps,
    cb: HostSideEffectCallbacks,
): DockedSubBarModel.SubTabs {
    val jfVm = deps.jellyfinViewModel
    val visible = state.subTabContext.visibleMediaSubTabs
    val current =
        dev.odindeck.launcher.ui.jellyfin
            .sanitizeSelectedMediaSubTab(navState.mediaSubTab, visible)
    val isFilterActive by
        remember(jfVm) {
            jfVm?.mediaFilterState?.map { it.isActive }?.distinctUntilChanged()
        }?.collectAsStateWithLifecycle(initialValue = false) ?: remember { mutableStateOf(false) }
    val isLoading by
        remember(jfVm) {
            jfVm?.libraryState?.map { it.isLoading }?.distinctUntilChanged()
        }?.collectAsStateWithLifecycle(initialValue = false) ?: remember { mutableStateOf(false) }
    val entries =
        visible.map { tab ->
            SubTabPillEntry(
                id = tab.name,
                label = tab.label,
                selected = tab == current,
                onSelect = {
                    if (tab != current) {
                        cb.onTabFeedback()
                        cb.onUpdateNav(ConsoleSubTabReducer.selectMediaSubTab(navState, tab))
                    }
                },
            )
        }
    return DockedSubBarModel.SubTabs(
        items = entries,
        onPrevSubTab = { cb.onGamepadAction(GamepadAction.PREV_SUB_TAB) },
        onNextSubTab = { cb.onGamepadAction(GamepadAction.NEXT_SUB_TAB) },
        trailingAction =
            DockedSubBarAction(
                label = "Filter",
                icon = Icons.Rounded.Tune,
                active = navState.showFilterBar || navState.inlineFilterExpanded || isFilterActive,
                onClick = { cb.onGamepadAction(GamepadAction.FILTER_BAR) },
            ),
        onRefresh = {
            jfVm?.refreshLibrary()
            deps.jellyfinDownloadsViewModel?.refreshLocalVideos()
        },
        isRefreshing = isLoading,
    )
}

@Composable
private fun rememberDiscoverSubBarModel(
    navState: ConsoleNavState,
    state: ShellUiState,
    deps: HostDeps,
    cb: HostSideEffectCallbacks,
): DockedSubBarModel.SubTabs {
    val visible = state.subTabContext.visibleDiscoverSubTabs
    val seerrState by (deps.seerrViewModel?.uiState?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) })
    val redumpState by (deps.redumpImporterViewModel?.uiState?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) })
    val seerrActiveCount =
        remember(seerrState?.requests) {
            seerrState?.requests?.let { filterDisplayedSeerrRequests(it, SeerrRequestFilter.ACTIVE).size } ?: 0
        }
    val redumpActiveCount =
        remember(redumpState?.liveItems, redumpState?.browseItems) {
            redumpState?.let { buildRedumpRequestedRoms(it.liveItems, it.browseItems).size } ?: 0
        }
    val activeRequestsCount = seerrActiveCount + redumpActiveCount
    val current = if (navState.discoverSubTab in visible) navState.discoverSubTab else visible.first()
    val isSearchActive = seerrState?.searchQuery?.isNotBlank() == true
    val isRomFilterActive = hasActiveRedumpBrowseFilter(redumpState)
    val trailingAction = resolveDiscoverTrailingAction(current, navState, isSearchActive, isRomFilterActive, cb)
    val isLoading = resolveDiscoverLoading(current, seerrState, redumpState)
    return DockedSubBarModel.SubTabs(
        items =
            visible.map { tab ->
                SubTabPillEntry(
                    id = tab.name,
                    label = tab.label,
                    badgeCount = if (tab == DiscoverSubTab.REQUESTS) activeRequestsCount else 0,
                    selected = tab == current,
                    onSelect = {
                        if (tab != current) {
                            cb.onTabFeedback()
                            cb.onUpdateNav(ConsoleSubTabReducer.selectDiscoverSubTab(navState, tab))
                        }
                    },
                )
            },
        onPrevSubTab = { cb.onGamepadAction(GamepadAction.PREV_SUB_TAB) },
        onNextSubTab = { cb.onGamepadAction(GamepadAction.NEXT_SUB_TAB) },
        trailingAction = trailingAction,
        onRefresh = { refreshDiscoverSubTab(current, isSearchActive, seerrState, deps) },
        isRefreshing = isLoading,
    )
}

private fun hasActiveRedumpBrowseFilter(redumpState: dev.odindeck.launcher.ui.downloads.RedumpImporterUiState?): Boolean {
    if (redumpState == null) return false
    return redumpState.browseQuery.isNotBlank() ||
        redumpState.browseSystem.isNotBlank() ||
        redumpState.browseStatus.isNotBlank() ||
        redumpState.browseLetter.isNotBlank()
}

private fun resolveDiscoverTrailingAction(
    current: DiscoverSubTab,
    navState: ConsoleNavState,
    isSearchActive: Boolean,
    isRomFilterActive: Boolean,
    cb: HostSideEffectCallbacks,
): DockedSubBarAction? {
    val barOpen = navState.showFilterBar || navState.inlineFilterExpanded
    return when (current) {
        DiscoverSubTab.MOVIES_TV ->
            DockedSubBarAction(
                label = "Search",
                icon = Icons.Rounded.Search,
                active = barOpen || isSearchActive,
                onClick = { cb.onGamepadAction(GamepadAction.FILTER_BAR) },
            )
        DiscoverSubTab.ROMS ->
            DockedSubBarAction(
                label = "Filter",
                icon = Icons.Rounded.Tune,
                active = barOpen || isRomFilterActive,
                onClick = { cb.onGamepadAction(GamepadAction.FILTER_BAR) },
            )
        DiscoverSubTab.REQUESTS -> null
    }
}

private fun resolveDiscoverLoading(
    current: DiscoverSubTab,
    seerrState: dev.odindeck.launcher.ui.discover.SeerrUiState?,
    redumpState: dev.odindeck.launcher.ui.downloads.RedumpImporterUiState?,
): Boolean =
    when (current) {
        DiscoverSubTab.MOVIES_TV -> seerrState?.isBrowseLoading == true || seerrState?.isSearchLoading == true
        DiscoverSubTab.ROMS -> redumpState?.isBrowseLoading == true
        DiscoverSubTab.REQUESTS -> seerrState?.isRequestsLoading == true || redumpState?.isLiveLoading == true
    }

private fun refreshDiscoverSubTab(
    current: DiscoverSubTab,
    isSearchActive: Boolean,
    seerrState: dev.odindeck.launcher.ui.discover.SeerrUiState?,
    deps: HostDeps,
) {
    when (current) {
        DiscoverSubTab.ROMS -> deps.redumpImporterViewModel?.refreshBrowse()
        DiscoverSubTab.MOVIES_TV ->
            if (isSearchActive && seerrState != null) {
                deps.seerrViewModel?.updateSearch(seerrState.searchQuery, seerrState.searchTypeFilter)
            } else {
                deps.seerrViewModel?.refreshBrowseShelves(force = true)
            }
        DiscoverSubTab.REQUESTS -> {
            deps.seerrViewModel?.refreshRequests()
            deps.redumpImporterViewModel?.refreshLiveStatus()
        }
    }
}

@Composable
private fun rememberDownloadsSubBarModel(
    navState: ConsoleNavState,
    state: ShellUiState,
    deps: HostDeps,
    cb: HostSideEffectCallbacks,
): DockedSubBarModel.SubTabs {
    val visible = state.subTabContext.visibleDownloadsSubTabs
    val current = if (navState.downloadsSubTab in visible) navState.downloadsSubTab else visible.first()
    val rommActive by
        remember(deps.launcherViewModel) {
            deps.launcherViewModel.downloads
                .map { list -> list.count { it.status == "DOWNLOADING" } }
                .distinctUntilChanged()
        }.collectAsStateWithLifecycle(initialValue = 0)
    val jfActive by
        remember(deps.jellyfinDownloadsViewModel) {
            deps.jellyfinDownloadsViewModel
                ?.uiState
                ?.map { it.activeDownloadCount }
                ?.distinctUntilChanged()
        }?.collectAsStateWithLifecycle(initialValue = 0) ?: remember { mutableStateOf(0) }
    val redumpActive by
        remember(deps.redumpImporterViewModel) {
            deps.redumpImporterViewModel
                ?.uiState
                ?.map { it.activeDownloadCount }
                ?.distinctUntilChanged()
        }?.collectAsStateWithLifecycle(initialValue = 0) ?: remember { mutableStateOf(0) }
    val seerrActive by
        remember(deps.seerrViewModel) {
            deps.seerrViewModel
                ?.uiState
                ?.map { it.activeDownloadCount }
                ?.distinctUntilChanged()
        }?.collectAsStateWithLifecycle(initialValue = 0) ?: remember { mutableStateOf(0) }
    return DockedSubBarModel.SubTabs(
        items =
            visible.map { tab ->
                val count =
                    when (tab) {
                        DownloadsSubTab.DEVICE -> rommActive + jfActive
                        DownloadsSubTab.QBITTORRENT -> redumpActive + seerrActive
                        DownloadsSubTab.TRASH -> 0
                    }
                SubTabPillEntry(
                    id = tab.name,
                    label = tab.label,
                    badgeCount = count,
                    selected = tab == current,
                    onSelect = {
                        if (tab != current) {
                            cb.onTabFeedback()
                            cb.onUpdateNav(ConsoleSubTabReducer.selectDownloadsSubTab(navState, tab))
                        }
                    },
                )
            },
        onPrevSubTab = { cb.onGamepadAction(GamepadAction.PREV_SUB_TAB) },
        onNextSubTab = { cb.onGamepadAction(GamepadAction.NEXT_SUB_TAB) },
        trailingSubtitle = current.subtitle,
    )
}

@Composable
private fun rememberXrHomeSubBarModel(
    navState: ConsoleNavState,
    cb: HostSideEffectCallbacks,
): DockedSubBarModel.SubTabs =
    DockedSubBarModel.SubTabs(
        items =
            XrHomeCategory.entries.map { category ->
                SubTabPillEntry(
                    id = category.name,
                    label = category.label,
                    selected = category == navState.xrHomeCategory,
                    onSelect = {
                        if (category != navState.xrHomeCategory) {
                            cb.onTabFeedback()
                            cb.onUpdateNav(ConsoleSubTabReducer.selectXrHomeCategory(navState, category))
                        }
                    },
                )
            },
        onPrevSubTab = { cb.onGamepadAction(GamepadAction.PREV_SUB_TAB) },
        onNextSubTab = { cb.onGamepadAction(GamepadAction.NEXT_SUB_TAB) },
    )
