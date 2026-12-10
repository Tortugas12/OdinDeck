package dev.odindeck.launcher.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.ui.home.HomeScreen
import dev.odindeck.launcher.ui.library.SystemLibraryScreen
import dev.odindeck.launcher.ui.settings.SettingsFocusState
import dev.odindeck.launcher.ui.systems.SystemsScreen

@Composable
internal fun ConsoleScreenStage(
    state: ShellUiState,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
    onUpdateSettingsFocus: (SettingsFocusState) -> Unit,
    onUpdateFilterEditing: (String?) -> Unit,
    onFocusPlatform: (PlatformItem?) -> Unit,
    onBack: () -> Unit,
    onExitSettings: () -> Unit = onBack,
) {
    val navState = state.navState
    when {
        navState.showOnboarding -> OnboardingStage(navState, deps, onUpdateNav)
        navState.isSettingsOpen ->
            SettingsStage(
                navState = navState,
                focusState = state.settingsFocusState,
                deps = deps,
                onUpdateNav = onUpdateNav,
                onUpdateFocusState = onUpdateSettingsFocus,
                onBack = onExitSettings,
            )
        else ->
            when (val dest = navState.currentDestination) {
                is TabDestination.GameDetail -> GameDetailStage(dest.gameId, deps, onUpdateModal, onBack)
                TabDestination.StatsDashboard -> StatsDashboardStage(navState, deps, onUpdateNav, onBack)
                TabDestination.BiosBrowser -> BiosStage(navState, deps, onUpdateNav, onBack)
                is TabDestination.SystemCatalog ->
                    SystemCatalogStage(
                        platformId = dest.platformId,
                        navState = navState,
                        filterEditingFieldKey = state.filterEditingFieldKey,
                        gridColumns = state.effectiveGridColumns,
                        deps = deps,
                        onUpdateNav = onUpdateNav,
                        onUpdateModal = onUpdateModal,
                        onUpdateFilterEditing = onUpdateFilterEditing,
                        onBack = onBack,
                    )
                is TabDestination.Root ->
                    TabRootStage(
                        tab = dest.tab,
                        state = state,
                        deps = deps,
                        onUpdateNav = onUpdateNav,
                        onUpdateModal = onUpdateModal,
                        onUpdateFilterEditing = onUpdateFilterEditing,
                        onFocusPlatform = onFocusPlatform,
                        onBack = onBack,
                    )
            }
    }
}

@Composable
private fun TabRootStage(
    tab: ConsoleTab,
    state: ShellUiState,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
    onUpdateFilterEditing: (String?) -> Unit,
    onFocusPlatform: (PlatformItem?) -> Unit,
    onBack: () -> Unit,
) {
    val navState = state.navState
    when (tab) {
        ConsoleTab.HOME -> HomeStage(navState, deps, onUpdateNav, onUpdateModal)
        ConsoleTab.ALL_GAMES ->
            AllGamesStage(
                navState = navState,
                filterEditingFieldKey = state.filterEditingFieldKey,
                gridColumns = state.effectiveGridColumns,
                deps = deps,
                onUpdateNav = onUpdateNav,
                onUpdateModal = onUpdateModal,
                onUpdateFilterEditing = onUpdateFilterEditing,
                onBack = onBack,
            )
        ConsoleTab.SYSTEMS ->
            SystemsStage(
                navState = navState,
                modalState = state.modalState,
                gridColumns = state.effectiveGridColumns,
                deps = deps,
                onUpdateNav = onUpdateNav,
                onUpdateModal = onUpdateModal,
                onFocusPlatform = onFocusPlatform,
            )
        ConsoleTab.STREAMING ->
            StreamingStage(
                navState = navState,
                gridColumns = state.effectiveGridColumns,
                deps = deps,
                onUpdateNav = onUpdateNav,
            )
        ConsoleTab.BIOS -> BiosStage(navState, deps, onUpdateNav, onBack)
        ConsoleTab.DOWNLOADS -> DownloadsStage(deps)
    }
}

@Composable
private fun HomeStage(
    navState: ConsoleNavState,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
) {
    val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
    val recentGames by deps.launcherViewModel.recentGames.collectAsStateWithLifecycle()
    val favoriteGames by deps.launcherViewModel.favoriteGames.collectAsStateWithLifecycle()
    val favoritePlatforms by deps.launcherViewModel.favoritePlatforms.collectAsStateWithLifecycle()
    val homeStats by deps.launcherViewModel.homeStats.collectAsStateWithLifecycle()
    val collections by deps.launcherViewModel.collections.collectAsStateWithLifecycle()
    val apps by deps.settingsViewModel.installedApps.collectAsStateWithLifecycle()
    val isSyncing by deps.launcherViewModel.isSyncing.collectAsStateWithLifecycle()
    HomeScreen(
        recentGames = recentGames,
        favoriteGames = favoriteGames,
        installedApps = apps,
        homeStats = homeStats,
        isSyncing = isSyncing,
        collections = collections,
        favoritePlatforms = favoritePlatforms,
        actions =
            HomeActions(
                onOpenPlatform = { p ->
                    deps.launcherViewModel.selectPlatform(p.id)
                    onUpdateNav(ConsoleNavReducer.openSystemCatalog(navState, p.id))
                },
                onOpenGame = { g -> onUpdateNav(ConsoleNavReducer.openGameDetail(navState, g.id)) },
                onQuickResumeGame = { g -> deps.launchOrDownload(g) },
                onOpenQuickActions = { g -> onUpdateModal(HostModalState(quickActionsGame = g)) },
                onFocusGame = { g -> deps.launcherViewModel.updateFocusedGame(g) },
                onFocusHero = { url -> deps.launcherViewModel.updateFocusedGame(null, url) },
                onLaunchApp = { pkg -> deps.settingsViewModel.buildAppLaunchIntent(pkg)?.let(deps.onLaunchIntent) },
                onOpenAppsCategory = { cat ->
                    onUpdateModal(HostModalState(showAppDrawer = true, appDrawerCategory = cat, lastOpenedDrawer = ActiveDrawer.APPS))
                },
                onOpenDownloads = { onUpdateNav(ConsoleNavReducer.selectTab(navState, ConsoleTab.DOWNLOADS)) },
                onOpenSettings = { onUpdateNav(ConsoleNavReducer.openSettings(navState)) },
                onOpenStats = { onUpdateNav(ConsoleNavReducer.openStatsDashboard(navState)) },
                onSelectCollection = { colId ->
                    val current = deps.launcherViewModel.filterState.value
                    deps.launcherViewModel.updateFilter(current.copy(collectionId = colId))
                    onUpdateNav(ConsoleNavReducer.selectTab(navState, ConsoleTab.ALL_GAMES))
                },
                onSyncNow = { deps.launcherViewModel.syncAllLibraries(prefs.allowRootSaves, prefs.allowShizukuSaves) },
                onWakePc = deps.launcherViewModel::wakePcHost,
            ),
    )
}

@Composable
private fun AllGamesStage(
    navState: ConsoleNavState,
    filterEditingFieldKey: String?,
    gridColumns: Int,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
    onUpdateFilterEditing: (String?) -> Unit,
    onBack: () -> Unit,
) {
    val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
    val games by deps.launcherViewModel.allFilteredGames.collectAsStateWithLifecycle()
    val filter by deps.launcherViewModel.filterState.collectAsStateWithLifecycle()
    val collections by deps.launcherViewModel.collections.collectAsStateWithLifecycle()
    SystemLibraryScreen(
        platform = null,
        games = games,
        filter = filter,
        showFilterBar = navState.showFilterBar,
        onToggleFilterBar = { onUpdateNav(ConsoleNavReducer.toggleFilterBar(navState)) },
        onFilterChange = deps.launcherViewModel::updateFilter,
        onOpenGame = { g -> onUpdateNav(ConsoleNavReducer.openGameDetail(navState, g.id)) },
        onFocusGame = { g -> deps.launcherViewModel.updateFocusedGame(g) },
        onSyncNow = { deps.launcherViewModel.syncAllLibraries(prefs.allowRootSaves, prefs.allowShizukuSaves) },
        onBack = onBack,
        showBackButton = false,
        gridColumns = gridColumns,
        libraryLayoutMode = prefs.libraryLayoutMode,
        collections = collections,
        onManageCollections = { onUpdateModal(HostModalState(showManageCollections = true)) },
        onOpenQuickActions = { g -> onUpdateModal(HostModalState(quickActionsGame = g)) },
        activeFilterEditingFieldKey = filterEditingFieldKey,
        onFilterEditingFieldChange = onUpdateFilterEditing,
    )
}

@Composable
private fun SystemsStage(
    navState: ConsoleNavState,
    modalState: HostModalState,
    gridColumns: Int,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
    onFocusPlatform: (PlatformItem?) -> Unit,
) {
    val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
    val platforms by deps.launcherViewModel.platforms.collectAsStateWithLifecycle()
    val liveEditingPlatform =
        modalState.editingPlatform?.let { target -> platforms.firstOrNull { it.id == target.id } ?: target }
    SystemsScreen(
        platforms = platforms,
        onOpenPlatform = { p ->
            deps.launcherViewModel.selectPlatform(p.id)
            onUpdateNav(ConsoleNavReducer.openSystemCatalog(navState, p.id))
        },
        onPickSystemIcon = { p -> deps.onPickSystemIcon(p.id, p.fsSlug.ifBlank { p.slug }) },
        onResetSystemIcon = deps.launcherViewModel::resetCustomSystemIcon,
        onSyncNow = { deps.launcherViewModel.syncAllLibraries(prefs.allowRootSaves, prefs.allowShizukuSaves) },
        onOpenSettings = { onUpdateNav(ConsoleNavReducer.openSettings(navState)) },
        gridColumns = gridColumns,
        libraryLayoutMode = prefs.libraryLayoutMode,
        onScrapeSystemArtwork = { p ->
            deps.launcherViewModel.dispatchScrape(
                ScrapeCommand.Platform(p.fsSlug.ifBlank { p.slug }, p.name, prefs.enabledScraperIds),
            )
        },
        onToggleFavoritePlatform = deps.launcherViewModel::togglePlatformFavorite,
        onFocusPlatform = onFocusPlatform,
        externalEditingPlatform = liveEditingPlatform,
        onRequestEditPlatform = { p -> onUpdateModal(HostModalState(editingPlatform = p)) },
        onDismissExternalEdit = { onUpdateModal(HostModalState()) },
    )
}

@Composable
private fun SystemCatalogStage(
    platformId: String,
    navState: ConsoleNavState,
    filterEditingFieldKey: String?,
    gridColumns: Int,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
    onUpdateFilterEditing: (String?) -> Unit,
    onBack: () -> Unit,
) {
    LaunchedEffect(platformId) { deps.launcherViewModel.selectPlatform(platformId) }
    val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
    val platforms by deps.launcherViewModel.platforms.collectAsStateWithLifecycle()
    val games by deps.launcherViewModel.filteredPlatformGames.collectAsStateWithLifecycle()
    val filter by deps.launcherViewModel.filterState.collectAsStateWithLifecycle()
    val collections by deps.launcherViewModel.collections.collectAsStateWithLifecycle()
    val activePlatform = platforms.firstOrNull { it.id == platformId }
    SystemLibraryScreen(
        platform = activePlatform,
        games = games,
        filter = filter,
        showFilterBar = navState.showFilterBar,
        onToggleFilterBar = { onUpdateNav(ConsoleNavReducer.toggleFilterBar(navState)) },
        onFilterChange = deps.launcherViewModel::updateFilter,
        onOpenGame = { g -> onUpdateNav(ConsoleNavReducer.openGameDetail(navState, g.id)) },
        onFocusGame = { g -> deps.launcherViewModel.updateFocusedGame(g) },
        onSyncNow = { deps.launcherViewModel.syncAllLibraries(prefs.allowRootSaves, prefs.allowShizukuSaves) },
        onBack = onBack,
        showBackButton = true,
        gridColumns = gridColumns,
        libraryLayoutMode = prefs.libraryLayoutMode,
        collections = collections,
        onManageCollections = { onUpdateModal(HostModalState(showManageCollections = true)) },
        onScrapeSystemArtwork =
            activePlatform?.let { p ->
                {
                    deps.launcherViewModel.dispatchScrape(
                        ScrapeCommand.Platform(
                            platformSlug = p.fsSlug.ifBlank { p.slug },
                            platformName = p.name,
                            enabledScraperIds = prefs.enabledScraperIds,
                        ),
                    )
                }
            },
        onToggleFavoritePlatform = activePlatform?.let { p -> { deps.launcherViewModel.togglePlatformFavorite(p) } },
        onWakePc = if (activePlatform?.sourceType == SourceType.PLAYNITE_PC) deps.launcherViewModel::wakePcHost else null,
        onOpenQuickActions = { g -> onUpdateModal(HostModalState(quickActionsGame = g)) },
        activeFilterEditingFieldKey = filterEditingFieldKey,
        onFilterEditingFieldChange = onUpdateFilterEditing,
    )
}
