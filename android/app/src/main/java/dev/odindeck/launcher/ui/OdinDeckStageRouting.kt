package dev.odindeck.launcher.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.model.SmartCollectionType
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.ui.home.HomeScreen
import dev.odindeck.launcher.ui.library.SystemLibraryScreen
import dev.odindeck.launcher.ui.settings.SettingsFocusState
import dev.odindeck.launcher.ui.systems.SystemsScreen
import dev.odindeck.launcher.ui.xr.SpatialMediaStage
import dev.odindeck.launcher.ui.xr.XrCarouselItem
import dev.odindeck.launcher.ui.xr.XrHomeCategory
import dev.odindeck.launcher.ui.xr.XrSpatialCarouselActions
import dev.odindeck.launcher.ui.xr.XrSpatialCarouselStage
import dev.odindeck.launcher.ui.xr.XrSpatialCarouselState
import dev.odindeck.launcher.ui.xr.XrSpatialGlassWindow
import dev.odindeck.launcher.ui.xr.XrSpatialXmbActions
import dev.odindeck.launcher.ui.xr.XrSpatialXmbAnchor
import dev.odindeck.launcher.ui.xr.XrSpatialXmbStage
import dev.odindeck.launcher.ui.xr.XrSpatialXmbState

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
    spatial3dActive: Boolean = false,
    inlineFilter: InlineFilterCallbacks = InlineFilterCallbacks(),
) {
    val navState = state.navState
    val hasModalOpen = state.modalState.hasAnyOpen
    when {
        navState.showOnboarding ->
            SpatialGlassIfActive(spatial3dActive) {
                OnboardingStage(navState, deps, onUpdateNav)
            }
        navState.isSettingsOpen ->
            SpatialGlassIfActive(spatial3dActive) {
                SettingsStage(
                    navState = navState,
                    focusState = state.settingsFocusState,
                    deps = deps,
                    onUpdateNav = onUpdateNav,
                    onUpdateFocusState = onUpdateSettingsFocus,
                    onBack = onExitSettings,
                )
            }
        else ->
            when (val dest = navState.currentDestination) {
                is TabDestination.GameDetail ->
                    SpatialGlassIfActive(spatial3dActive) {
                        GameDetailStage(dest.gameId, deps, onUpdateModal, onBack)
                    }
                TabDestination.StatsDashboard ->
                    SpatialGlassIfActive(spatial3dActive) {
                        StatsDashboardStage(navState, deps, onUpdateNav, onBack)
                    }
                TabDestination.BiosBrowser ->
                    SpatialGlassIfActive(spatial3dActive) {
                        BiosStage(navState, deps, onUpdateNav, onBack)
                    }
                TabDestination.GpuDriverManager ->
                    SpatialGlassIfActive(spatial3dActive) {
                        GpuDriverStage(deps, onBack)
                    }
                is TabDestination.SystemCatalog ->
                    if (spatial3dActive) {
                        SpatialSystemCatalogStage(
                            platformId = dest.platformId,
                            navState = navState,
                            filterEditingFieldKey = state.filterEditingFieldKey,
                            gridColumns = state.effectiveGridColumns,
                            isActiveLayer = !hasModalOpen,
                            deps = deps,
                            onUpdateNav = onUpdateNav,
                            onUpdateModal = onUpdateModal,
                            onUpdateFilterEditing = onUpdateFilterEditing,
                            onBack = onBack,
                        )
                    } else {
                        SystemCatalogStage(
                            platformId = dest.platformId,
                            navState = navState,
                            filterEditingFieldKey = state.filterEditingFieldKey,
                            gridColumns = state.effectiveGridColumns,
                            isActiveLayer = !hasModalOpen,
                            deps = deps,
                            onUpdateNav = onUpdateNav,
                            onUpdateModal = onUpdateModal,
                            onUpdateFilterEditing = onUpdateFilterEditing,
                            onBack = onBack,
                            isInlineFilterVisible = state.isInlineFilterVisible,
                            inlineFilter = inlineFilter,
                        )
                    }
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
                        spatial3dActive = spatial3dActive,
                        inlineFilter = inlineFilter,
                    )
            }
    }
}

@Composable
private fun SpatialGlassIfActive(
    spatial3dActive: Boolean,
    content: @Composable () -> Unit,
) {
    if (spatial3dActive) {
        XrSpatialGlassWindow { content() }
    } else {
        content()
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
    spatial3dActive: Boolean,
    inlineFilter: InlineFilterCallbacks = InlineFilterCallbacks(),
) {
    val navState = state.navState
    val hasModalOpen = state.modalState.hasAnyOpen
    val onMediaDetailOpenChanged: (Boolean) -> Unit = { open ->
        if (state.modalState.hasMediaDetailOpen != open) {
            onUpdateModal(
                state.modalState.copy(
                    hasMediaDetailOpen = open,
                    hasMediaDetailDialogOpen = if (open) state.modalState.hasMediaDetailDialogOpen else false,
                ),
            )
        }
    }
    val onMediaDetailDialogOpenChanged: (Boolean) -> Unit = { open ->
        if (state.modalState.hasMediaDetailDialogOpen != open) {
            onUpdateModal(state.modalState.copy(hasMediaDetailDialogOpen = open))
        }
    }
    when (tab) {
        ConsoleTab.HOME ->
            if (spatial3dActive) {
                SpatialHomeStage(navState, !hasModalOpen, deps, onUpdateNav)
            } else {
                HomeStage(navState, deps, onUpdateNav, onUpdateModal)
            }
        ConsoleTab.ALL_GAMES ->
            AllGamesTabRoute(
                state,
                deps,
                spatial3dActive,
                hasModalOpen,
                onUpdateNav,
                onUpdateModal,
                onUpdateFilterEditing,
                onBack,
                inlineFilter,
            )
        ConsoleTab.SYSTEMS ->
            if (spatial3dActive) {
                SpatialSystemsStage(navState, !hasModalOpen, deps, onUpdateNav, onFocusPlatform)
            } else {
                SystemsStage(navState, state.modalState, state.effectiveGridColumns, deps, onUpdateNav, onUpdateModal, onFocusPlatform)
            }
        ConsoleTab.STREAMING ->
            SpatialGlassIfActive(spatial3dActive) {
                StreamingStage(navState, state.effectiveGridColumns, deps, onUpdateNav)
            }
        ConsoleTab.MEDIA ->
            MediaTabRoute(
                state,
                deps,
                spatial3dActive,
                hasModalOpen,
                onUpdateNav,
                onUpdateFilterEditing,
                onMediaDetailOpenChanged,
                onMediaDetailDialogOpenChanged,
                inlineFilter,
            )
        ConsoleTab.DISCOVER ->
            DiscoverTabRoute(
                state,
                deps,
                spatial3dActive,
                hasModalOpen,
                onUpdateNav,
                onUpdateFilterEditing,
                onMediaDetailOpenChanged,
                onMediaDetailDialogOpenChanged,
                inlineFilter,
            )
        ConsoleTab.BIOS -> SpatialGlassIfActive(spatial3dActive) { BiosStage(navState, deps, onUpdateNav, onBack) }
        ConsoleTab.DOWNLOADS ->
            SpatialGlassIfActive(spatial3dActive) {
                DownloadsStage(
                    deps = deps,
                    navState = navState,
                )
            }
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
    val hasLoadedInitialLibrary by deps.launcherViewModel.hasLoadedInitialLibrary.collectAsStateWithLifecycle()
    val jellyfinLibState by
        deps.jellyfinViewModel?.libraryState?.collectAsStateWithLifecycle()
            ?: remember {
                mutableStateOf(
                    dev.odindeck.launcher.ui.jellyfin
                        .JellyfinLibraryUiState(),
                )
            }
    val pcStreamingState by deps.settingsViewModel.pcStreamingState.collectAsStateWithLifecycle()
    val allStreamingServices by deps.streamingServicesViewModel.services.collectAsStateWithLifecycle()
    val remotePlayEnabled =
        dev.odindeck.launcher.core.plugin.PluginId.STREAMING_HUB in prefs.enabledPluginIds
    val pcStreamingEnabled =
        dev.odindeck.launcher.core.plugin.PluginRegistry
            .isPcStreamingActive(prefs.enabledPluginIds)
    val streamingServices =
        remember(allStreamingServices, prefs.enabledStreamingServiceIds, remotePlayEnabled) {
            if (!remotePlayEnabled) {
                emptyList()
            } else {
                dev.odindeck.launcher.data.pc.StreamingServicesRegistry
                    .filterInstalledRemotePlayServices(allStreamingServices, prefs.enabledStreamingServiceIds)
            }
        }
    val lastArtemisHostLabel =
        if (pcStreamingEnabled) {
            pcStreamingState.hostIp.ifBlank { pcStreamingState.tailscaleHost }.takeIf { it.isNotBlank() }
        } else {
            null
        }
    val hasGamingSourcesEnabled =
        dev.odindeck.launcher.ui.home.hasEnabledGamingSources(
            enabledPluginIds = prefs.enabledPluginIds,
            baseRomTreeUri = prefs.baseRomTreeUri,
            totalGamesCount = homeStats.totalGamesCount,
        )
    val showMediaCw =
        dev.odindeck.launcher.core.plugin.PluginId.JELLYFIN in prefs.enabledPluginIds &&
            prefs.jellyfinShowContinueWatchingOnHome
    DisposableEffect(deps.jellyfinViewModel) {
        onDispose { deps.jellyfinViewModel?.focusedMediaItem?.value = null }
    }
    val actions = buildHomeActions(navState, prefs, deps, onUpdateNav, onUpdateModal)
    HomeScreen(
        recentGames = recentGames,
        favoriteGames = favoriteGames,
        installedApps = apps,
        homeStats = homeStats,
        isSyncing = isSyncing,
        hasLoadedInitialLibrary = hasLoadedInitialLibrary,
        collections = collections,
        favoritePlatforms = favoritePlatforms,
        continueWatchingMedia = if (showMediaCw) jellyfinLibState.continueWatching else emptyList(),
        lastArtemisHostLabel = lastArtemisHostLabel,
        streamingServices = streamingServices,
        hasGamingSourcesEnabled = hasGamingSourcesEnabled,
        actions = actions,
    )
}

private fun buildHomeActions(
    navState: ConsoleNavState,
    prefs: dev.odindeck.launcher.data.theme.LauncherPreferences,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
): HomeActions =
    HomeActions(
        onOpenPlatform = { p ->
            deps.launcherViewModel.selectPlatform(p.id)
            onUpdateNav(ConsoleNavReducer.openSystemCatalog(navState, p.id))
        },
        onOpenGame = { g -> onUpdateNav(ConsoleNavReducer.openGameDetail(navState, g.id)) },
        onQuickResumeGame = { g ->
            if (dev.odindeck.launcher.ui.detail
                    .resolveGamePrimaryAction(g) ==
                dev.odindeck.launcher.ui.detail.GamePrimaryAction.LAUNCH
            ) {
                deps.launchOrDownload(g)
            } else {
                onUpdateNav(ConsoleNavReducer.openGameDetail(navState, g.id))
            }
        },
        onFocusGame = { g ->
            deps.jellyfinViewModel?.focusedMediaItem?.value = null
            deps.launcherViewModel.updateFocusedGame(g)
        },
        onFocusHero = { url ->
            deps.jellyfinViewModel?.focusedMediaItem?.value = null
            deps.launcherViewModel.updateFocusedGame(null, url)
        },
        onLaunchApp = { pkg -> deps.settingsViewModel.buildAppLaunchIntent(pkg)?.let(deps.onLaunchIntent) },
        onOpenAppsCategory = { cat ->
            onUpdateModal(HostModalState(activeDrawer = ActiveDrawer.APPS, appDrawerCategory = cat))
        },
        onOpenDownloads = { onUpdateNav(ConsoleNavReducer.selectTab(navState, ConsoleTab.DOWNLOADS)) },
        onOpenSettings = { onUpdateNav(ConsoleNavReducer.openSettings(navState)) },
        onOpenStats = { onUpdateNav(ConsoleNavReducer.openStatsDashboard(navState)) },
        onSelectCollection = { colId ->
            val current = deps.launcherViewModel.filterState.value
            deps.launcherViewModel.updateFilter(current.copy(collectionId = colId))
            onUpdateNav(ConsoleNavReducer.selectTab(navState, ConsoleTab.ALL_GAMES))
        },
        onOpenMediaItem = { mediaItem ->
            handleHomeMediaPrimaryAction(mediaItem, navState, deps, prefs.jellyfinUseExternalPlayer, onUpdateNav)
        },
        onOpenMediaDetails = { mediaItem ->
            openHomeMediaDetails(mediaItem, navState, deps, onUpdateNav)
        },
        onFocusMediaItem = { mediaItem ->
            if (mediaItem != null) {
                deps.launcherViewModel.updateFocusedGame(null)
            }
            deps.jellyfinViewModel?.focusedMediaItem?.value = mediaItem?.let { buildHomeUnifiedMediaItem(it, deps) }
        },
        onSyncNow = { deps.launcherViewModel.syncAllLibraries(prefs.allowRootSaves, prefs.allowShizukuSaves) },
        onWakePc = deps.launcherViewModel::wakePcHost,
        onLaunchStreamingService = { service ->
            deps.streamingServicesViewModel.launchService(
                service = service,
                onLaunchIntent = deps.onLaunchIntent,
                onBanner = deps.launcherViewModel::postBanner,
            )
        },
    )

private fun buildHomeUnifiedMediaItem(
    mediaItem: dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem,
    deps: HostDeps,
): dev.odindeck.launcher.ui.jellyfin.UnifiedMediaItem {
    val localVideos =
        deps.jellyfinDownloadsViewModel
            ?.uiState
            ?.value
            ?.localVideos
            .orEmpty()
    val matchedLocal = localVideos.firstOrNull { it.jellyfinItemId == mediaItem.id }
    return dev.odindeck.launcher.ui.jellyfin.UnifiedMediaItem(
        item = mediaItem,
        isStreaming = true,
        isLocal = matchedLocal != null,
        localFile = matchedLocal,
    )
}

private fun openHomeMediaDetails(
    mediaItem: dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem,
    navState: ConsoleNavState,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
) {
    val unified = buildHomeUnifiedMediaItem(mediaItem, deps)
    deps.jellyfinViewModel?.pendingDetailUnifiedItem?.value = unified
    deps.jellyfinViewModel?.selectMediaItem(mediaItem)
    onUpdateNav(ConsoleNavReducer.selectTab(navState, ConsoleTab.MEDIA))
}

private fun handleHomeMediaPrimaryAction(
    mediaItem: dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem,
    navState: ConsoleNavState,
    deps: HostDeps,
    useExternalPlayer: Boolean,
    onUpdateNav: (ConsoleNavState) -> Unit,
) {
    val jfVm = deps.jellyfinViewModel
    val jfDlVm = deps.jellyfinDownloadsViewModel
    val unified = buildHomeUnifiedMediaItem(mediaItem, deps)
    if (jfVm != null) {
        jfVm.playMediaImmediately(
            unified = unified,
            useExternalPlayer = useExternalPlayer,
            onLaunchIntent = deps.onLaunchIntent,
            onPlayLocal = jfDlVm?.let { dl -> { video -> dl.playLocalVideo(video) } },
            onFallbackOpenDetails = { u ->
                jfVm.pendingDetailUnifiedItem.value = u
                jfVm.selectMediaItem(u.item)
                onUpdateNav(ConsoleNavReducer.selectTab(navState, ConsoleTab.MEDIA))
            },
        )
    } else {
        onUpdateNav(ConsoleNavReducer.selectTab(navState, ConsoleTab.MEDIA))
    }
}

@Composable
private fun AllGamesStage(
    navState: ConsoleNavState,
    filterEditingFieldKey: String?,
    gridColumns: Int,
    isActiveLayer: Boolean,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
    onUpdateFilterEditing: (String?) -> Unit,
    onBack: () -> Unit,
    isInlineFilterVisible: Boolean = false,
    inlineFilter: InlineFilterCallbacks = InlineFilterCallbacks(),
) {
    val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
    val games by deps.launcherViewModel.allFilteredGames.collectAsStateWithLifecycle()
    val filter by deps.launcherViewModel.filterState.collectAsStateWithLifecycle()
    val collections by deps.launcherViewModel.collections.collectAsStateWithLifecycle()
    val hiddenGamesCount by deps.launcherViewModel.hiddenGamesCount.collectAsStateWithLifecycle()
    val isSyncing by deps.launcherViewModel.isSyncing.collectAsStateWithLifecycle()
    SystemLibraryScreen(
        platform = null,
        games = games,
        filter = filter,
        showFilterBar = navState.showFilterBar,
        onToggleFilterBar = { onUpdateNav(ConsoleNavReducer.toggleFilterBar(navState, isInlineFilterVisible)) },
        onFilterChange = deps.launcherViewModel::updateFilter,
        onOpenGame = { g ->
            if (dev.odindeck.launcher.ui.detail
                    .resolveGamePrimaryAction(g) ==
                dev.odindeck.launcher.ui.detail.GamePrimaryAction.LAUNCH
            ) {
                deps.launchOrDownload(g)
            } else {
                onUpdateNav(ConsoleNavReducer.openGameDetail(navState, g.id))
            }
        },
        onFocusGame = { g -> deps.launcherViewModel.updateFocusedGame(g) },
        onSyncNow = { deps.launcherViewModel.syncAllLibraries(prefs.allowRootSaves, prefs.allowShizukuSaves) },
        onBack = onBack,
        showBackButton = false,
        gridColumns = gridColumns,
        libraryLayoutMode = prefs.libraryLayoutMode,
        collections = collections,
        onManageCollections = { onUpdateModal(HostModalState(showManageCollections = true)) },
        onOpenQuickActions = { g -> onUpdateNav(ConsoleNavReducer.openGameDetail(navState, g.id)) },
        activeFilterEditingFieldKey = filterEditingFieldKey,
        onFilterEditingFieldChange = onUpdateFilterEditing,
        isActiveLayer = isActiveLayer,
        inlineFilter = inlineFilter,
        hiddenGamesCount = hiddenGamesCount,
        isRefreshing = isSyncing,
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
    isActiveLayer: Boolean,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
    onUpdateFilterEditing: (String?) -> Unit,
    onBack: () -> Unit,
    isInlineFilterVisible: Boolean = false,
    inlineFilter: InlineFilterCallbacks = InlineFilterCallbacks(),
) {
    LaunchedEffect(platformId) { deps.launcherViewModel.selectPlatform(platformId) }
    val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
    val platforms by deps.launcherViewModel.platforms.collectAsStateWithLifecycle()
    val games by deps.launcherViewModel.filteredPlatformGames.collectAsStateWithLifecycle()
    val filter by deps.launcherViewModel.filterState.collectAsStateWithLifecycle()
    val collections by deps.launcherViewModel.collections.collectAsStateWithLifecycle()
    val hiddenGamesCount by deps.launcherViewModel.hiddenGamesCount.collectAsStateWithLifecycle()
    val isSyncing by deps.launcherViewModel.isSyncing.collectAsStateWithLifecycle()
    val activePlatform = platforms.firstOrNull { it.id == platformId }
    SystemLibraryScreen(
        platform = activePlatform,
        games = games,
        filter = filter,
        showFilterBar = navState.showFilterBar,
        onToggleFilterBar = { onUpdateNav(ConsoleNavReducer.toggleFilterBar(navState, isInlineFilterVisible)) },
        onFilterChange = deps.launcherViewModel::updateFilter,
        onOpenGame = { g ->
            if (dev.odindeck.launcher.ui.detail
                    .resolveGamePrimaryAction(g) ==
                dev.odindeck.launcher.ui.detail.GamePrimaryAction.LAUNCH
            ) {
                deps.launchOrDownload(g)
            } else {
                onUpdateNav(ConsoleNavReducer.openGameDetail(navState, g.id))
            }
        },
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
        onOpenQuickActions = { g -> onUpdateNav(ConsoleNavReducer.openGameDetail(navState, g.id)) },
        activeFilterEditingFieldKey = filterEditingFieldKey,
        onFilterEditingFieldChange = onUpdateFilterEditing,
        isActiveLayer = isActiveLayer,
        inlineFilter = inlineFilter,
        hiddenGamesCount = hiddenGamesCount,
        isRefreshing = isSyncing,
    )
}

@Composable
private fun SpatialHomeStage(
    navState: ConsoleNavState,
    isActiveLayer: Boolean,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
) {
    val recentGames by deps.launcherViewModel.recentGames.collectAsStateWithLifecycle()
    val favoriteGames by deps.launcherViewModel.favoriteGames.collectAsStateWithLifecycle()
    val favoritePlatforms by deps.launcherViewModel.favoritePlatforms.collectAsStateWithLifecycle()
    val collections by deps.launcherViewModel.collections.collectAsStateWithLifecycle()
    val selectedCategory = navState.xrHomeCategory
    var focusedIndex by remember(selectedCategory) { mutableIntStateOf(0) }
    val items: List<XrCarouselItem> =
        when (selectedCategory) {
            XrHomeCategory.RECENT -> recentGames.map { XrCarouselItem.Game(it) }
            XrHomeCategory.FAVORITES -> favoriteGames.map { XrCarouselItem.Game(it) }
            XrHomeCategory.PLATFORMS -> favoritePlatforms.map { XrCarouselItem.Platform(it) }
            XrHomeCategory.COLLECTIONS ->
                SmartCollectionType.entries.map { XrCarouselItem.Collection(it.id, it.label, 0) } +
                    collections.map { XrCarouselItem.Collection(it.id, it.name, it.gameIds.size) }
        }
    val focusedItem = items.getOrNull(focusedIndex)
    val heroUrl = (focusedItem as? XrCarouselItem.Game)?.game?.effectiveHero
    LaunchedEffect(focusedItem) {
        deps.launcherViewModel.updateFocusedGame((focusedItem as? XrCarouselItem.Game)?.game, heroUrl)
    }
    XrSpatialCarouselStage(
        state =
            XrSpatialCarouselState(
                items = items,
                focusedIndex = focusedIndex,
                homeCategory = selectedCategory,
                heroUrl = heroUrl,
            ),
        actions =
            XrSpatialCarouselActions(
                onFocusIndexChanged = { focusedIndex = it },
                onSelectItem = { item ->
                    when (item) {
                        is XrCarouselItem.Game ->
                            if (dev.odindeck.launcher.ui.detail
                                    .resolveGamePrimaryAction(item.game) ==
                                dev.odindeck.launcher.ui.detail.GamePrimaryAction.LAUNCH
                            ) {
                                deps.launchOrDownload(item.game)
                            } else {
                                onUpdateNav(ConsoleNavReducer.openGameDetail(navState, item.game.id))
                            }
                        is XrCarouselItem.Platform -> {
                            deps.launcherViewModel.selectPlatform(item.platform.id)
                            onUpdateNav(ConsoleNavReducer.openSystemCatalog(navState, item.platform.id))
                        }
                        is XrCarouselItem.Collection -> {
                            val current = deps.launcherViewModel.filterState.value
                            deps.launcherViewModel.updateFilter(current.copy(collectionId = item.id))
                            onUpdateNav(ConsoleNavReducer.selectTab(navState, ConsoleTab.ALL_GAMES))
                        }
                    }
                },
                onQuickActionGame = { g -> onUpdateNav(ConsoleNavReducer.openGameDetail(navState, g.id)) },
                onSelectHomeCategory = { onUpdateNav(ConsoleSubTabReducer.selectXrHomeCategory(navState, it)) },
                onEmptyAction = { onUpdateNav(ConsoleNavReducer.openSettings(navState)) },
            ),
        isActiveLayer = isActiveLayer,
    )
}

@Composable
private fun SpatialSystemsStage(
    navState: ConsoleNavState,
    isActiveLayer: Boolean,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onFocusPlatform: (PlatformItem?) -> Unit,
) {
    val platforms by deps.launcherViewModel.platforms.collectAsStateWithLifecycle()
    var focusedIndex by remember { mutableIntStateOf(0) }
    val items = platforms.map { XrCarouselItem.Platform(it) }
    LaunchedEffect(focusedIndex, platforms) {
        onFocusPlatform(platforms.getOrNull(focusedIndex))
    }
    XrSpatialCarouselStage(
        state =
            XrSpatialCarouselState(
                items = items,
                focusedIndex = focusedIndex,
                emptyTitle = "No systems configured yet",
            ),
        actions =
            XrSpatialCarouselActions(
                onFocusIndexChanged = { focusedIndex = it },
                onSelectItem = { item ->
                    if (item is XrCarouselItem.Platform) {
                        deps.launcherViewModel.selectPlatform(item.platform.id)
                        onUpdateNav(ConsoleNavReducer.openSystemCatalog(navState, item.platform.id))
                    }
                },
                onEmptyAction = { onUpdateNav(ConsoleNavReducer.openSettings(navState)) },
            ),
        isActiveLayer = isActiveLayer,
    )
}

@Composable
private fun SpatialAllGamesStage(
    navState: ConsoleNavState,
    filterEditingFieldKey: String?,
    gridColumns: Int,
    isActiveLayer: Boolean,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
    onUpdateFilterEditing: (String?) -> Unit,
    onBack: () -> Unit,
) {
    val games by deps.launcherViewModel.allFilteredGames.collectAsStateWithLifecycle()
    val filter by deps.launcherViewModel.filterState.collectAsStateWithLifecycle()
    val collections by deps.launcherViewModel.collections.collectAsStateWithLifecycle()
    XrSpatialXmbStage(
        state =
            XrSpatialXmbState(
                anchor = null,
                games = games,
                gridColumns = gridColumns,
                filter = filter,
                collections = collections,
                showFilterBar = navState.showFilterBar,
                activeFilterEditingFieldKey = filterEditingFieldKey,
                isFilterBarActiveLayer = isActiveLayer,
            ),
        actions =
            XrSpatialXmbActions(
                onOpenGame = { g ->
                    if (dev.odindeck.launcher.ui.detail
                            .resolveGamePrimaryAction(g) ==
                        dev.odindeck.launcher.ui.detail.GamePrimaryAction.LAUNCH
                    ) {
                        deps.launchOrDownload(g)
                    } else {
                        onUpdateNav(ConsoleNavReducer.openGameDetail(navState, g.id))
                    }
                },
                onQuickActionGame = { g -> onUpdateNav(ConsoleNavReducer.openGameDetail(navState, g.id)) },
                onFocusedGameChanged = { g -> deps.launcherViewModel.updateFocusedGame(g) },
                onBack = onBack,
                onEmptyAction = { onUpdateNav(ConsoleNavReducer.openSettings(navState)) },
                onToggleFilterBar = { onUpdateNav(ConsoleNavReducer.toggleFilterBar(navState)) },
                onFilterChange = deps.launcherViewModel::updateFilter,
                onManageCollections = { onUpdateModal(HostModalState(showManageCollections = true)) },
                onFilterEditingFieldChange = onUpdateFilterEditing,
            ),
    )
}

@Composable
private fun SpatialSystemCatalogStage(
    platformId: String,
    navState: ConsoleNavState,
    filterEditingFieldKey: String?,
    gridColumns: Int,
    isActiveLayer: Boolean,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
    onUpdateFilterEditing: (String?) -> Unit,
    onBack: () -> Unit,
) {
    LaunchedEffect(platformId) { deps.launcherViewModel.selectPlatform(platformId) }
    val platforms by deps.launcherViewModel.platforms.collectAsStateWithLifecycle()
    val games by deps.launcherViewModel.filteredPlatformGames.collectAsStateWithLifecycle()
    val filter by deps.launcherViewModel.filterState.collectAsStateWithLifecycle()
    val collections by deps.launcherViewModel.collections.collectAsStateWithLifecycle()
    val activePlatform = platforms.firstOrNull { it.id == platformId }
    XrSpatialXmbStage(
        state =
            XrSpatialXmbState(
                anchor =
                    XrSpatialXmbAnchor(
                        title = activePlatform?.name ?: "Library",
                        subtitle = "${games.size} games",
                        slug = activePlatform?.fsSlug?.ifBlank { activePlatform.slug } ?: activePlatform?.slug,
                        customIconPath = activePlatform?.customIconPath,
                    ),
                games = games,
                gridColumns = gridColumns,
                filter = filter,
                collections = collections,
                showFilterBar = navState.showFilterBar,
                activeFilterEditingFieldKey = filterEditingFieldKey,
                isFilterBarActiveLayer = isActiveLayer,
            ),
        actions =
            XrSpatialXmbActions(
                onOpenGame = { g ->
                    if (dev.odindeck.launcher.ui.detail
                            .resolveGamePrimaryAction(g) ==
                        dev.odindeck.launcher.ui.detail.GamePrimaryAction.LAUNCH
                    ) {
                        deps.launchOrDownload(g)
                    } else {
                        onUpdateNav(ConsoleNavReducer.openGameDetail(navState, g.id))
                    }
                },
                onQuickActionGame = { g -> onUpdateNav(ConsoleNavReducer.openGameDetail(navState, g.id)) },
                onFocusedGameChanged = { g -> deps.launcherViewModel.updateFocusedGame(g) },
                onBack = onBack,
                onEmptyAction = { onUpdateNav(ConsoleNavReducer.openSettings(navState)) },
                onToggleFilterBar = { onUpdateNav(ConsoleNavReducer.toggleFilterBar(navState)) },
                onFilterChange = deps.launcherViewModel::updateFilter,
                onManageCollections = { onUpdateModal(HostModalState(showManageCollections = true)) },
                onFilterEditingFieldChange = onUpdateFilterEditing,
            ),
    )
}

@Composable
private fun AllGamesTabRoute(
    state: ShellUiState,
    deps: HostDeps,
    spatial3dActive: Boolean,
    hasModalOpen: Boolean,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
    onUpdateFilterEditing: (String?) -> Unit,
    onBack: () -> Unit,
    inlineFilter: InlineFilterCallbacks = InlineFilterCallbacks(),
) {
    if (spatial3dActive) {
        SpatialAllGamesStage(
            state.navState,
            state.filterEditingFieldKey,
            state.effectiveGridColumns,
            !hasModalOpen,
            deps,
            onUpdateNav,
            onUpdateModal,
            onUpdateFilterEditing,
            onBack,
        )
    } else {
        AllGamesStage(
            state.navState,
            state.filterEditingFieldKey,
            state.effectiveGridColumns,
            !hasModalOpen,
            deps,
            onUpdateNav,
            onUpdateModal,
            onUpdateFilterEditing,
            onBack,
            state.isInlineFilterVisible,
            inlineFilter,
        )
    }
}

@Composable
private fun DiscoverTabRoute(
    state: ShellUiState,
    deps: HostDeps,
    spatial3dActive: Boolean,
    hasModalOpen: Boolean,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateFilterEditing: (String?) -> Unit,
    onDetailOpenChanged: (Boolean) -> Unit,
    onDetailDialogOpenChanged: (Boolean) -> Unit,
    inlineFilter: InlineFilterCallbacks = InlineFilterCallbacks(),
) {
    if (spatial3dActive) {
        dev.odindeck.launcher.ui.xr.SpatialDiscoverStage(
            navState = state.navState,
            filterEditingFieldKey = state.filterEditingFieldKey,
            gridColumns = state.effectiveGridColumns,
            hasModalOpen = hasModalOpen,
            hasDetailDialogOpen = state.modalState.hasMediaDetailDialogOpen,
            deps = deps,
            onUpdateNav = onUpdateNav,
            onUpdateFilterEditing = onUpdateFilterEditing,
            onDetailOpenChanged = onDetailOpenChanged,
            onDetailDialogOpenChanged = onDetailDialogOpenChanged,
        )
    } else {
        DiscoverStage(
            navState = state.navState,
            filterEditingFieldKey = state.filterEditingFieldKey,
            gridColumns = state.effectiveGridColumns,
            hasModalOpen = hasModalOpen,
            hasDetailDialogOpen = state.modalState.hasMediaDetailDialogOpen,
            deps = deps,
            onUpdateNav = onUpdateNav,
            onUpdateFilterEditing = onUpdateFilterEditing,
            onDetailOpenChanged = onDetailOpenChanged,
            onDetailDialogOpenChanged = onDetailDialogOpenChanged,
            isInlineFilterVisible = state.isInlineFilterVisible,
            inlineFilter = inlineFilter,
        )
    }
}

@Composable
private fun MediaTabRoute(
    state: ShellUiState,
    deps: HostDeps,
    spatial3dActive: Boolean,
    hasModalOpen: Boolean,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateFilterEditing: (String?) -> Unit,
    onMediaDetailOpenChanged: (Boolean) -> Unit,
    onMediaDetailDialogOpenChanged: (Boolean) -> Unit,
    inlineFilter: InlineFilterCallbacks = InlineFilterCallbacks(),
) {
    if (spatial3dActive) {
        SpatialMediaStage(
            state.navState,
            state.filterEditingFieldKey,
            state.effectiveGridColumns,
            deps,
            onUpdateNav,
            onUpdateFilterEditing,
            hasModalOpen,
            onMediaDetailOpenChanged,
        )
    } else {
        MediaStage(
            state.navState,
            state.filterEditingFieldKey,
            state.effectiveGridColumns,
            deps,
            onUpdateNav,
            onUpdateFilterEditing,
            hasModalOpen,
            state.modalState.hasMediaDetailOpen,
            state.modalState.hasMediaDetailDialogOpen,
            onMediaDetailOpenChanged,
            onMediaDetailDialogOpenChanged,
            state.isInlineFilterVisible,
            inlineFilter,
        )
    }
}
