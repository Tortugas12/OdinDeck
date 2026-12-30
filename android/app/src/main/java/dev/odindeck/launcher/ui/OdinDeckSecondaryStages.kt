package dev.odindeck.launcher.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.odindeck.launcher.core.display.CompanionMediaInspectorState
import dev.odindeck.launcher.core.display.XrLaunchPolicy
import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.data.pc.StreamingServicesRegistry
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.bios.BiosBrowserScreen
import dev.odindeck.launcher.ui.detail.GameDetailScreen
import dev.odindeck.launcher.ui.discover.DiscoverFilterUiState
import dev.odindeck.launcher.ui.discover.DiscoverHubScreen
import dev.odindeck.launcher.ui.discover.DiscoverRomsCallbacks
import dev.odindeck.launcher.ui.discover.SeerrDetailActions
import dev.odindeck.launcher.ui.discover.SeerrDetailSheet
import dev.odindeck.launcher.ui.discover.SeerrHubCallbacks
import dev.odindeck.launcher.ui.discover.SeerrUiState
import dev.odindeck.launcher.ui.discover.findMatchingJellyfinItem
import dev.odindeck.launcher.ui.downloads.DownloadsHubScreen
import dev.odindeck.launcher.ui.downloads.JellyfinDownloadsCallbacks
import dev.odindeck.launcher.ui.downloads.RedumpHubCallbacks
import dev.odindeck.launcher.ui.downloads.RedumpImporterUiState
import dev.odindeck.launcher.ui.downloads.SeerrDownloadsCallbacks
import dev.odindeck.launcher.ui.drivers.GpuDriverManagerScreen
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.jellyfin.JellyfinConnectionUiState
import dev.odindeck.launcher.ui.jellyfin.JellyfinDownloadFormatDialog
import dev.odindeck.launcher.ui.jellyfin.JellyfinDownloadsUiState
import dev.odindeck.launcher.ui.jellyfin.JellyfinLibraryUiState
import dev.odindeck.launcher.ui.jellyfin.MediaFilterConfig
import dev.odindeck.launcher.ui.jellyfin.MediaFilterState
import dev.odindeck.launcher.ui.jellyfin.MediaItemDetailSheet
import dev.odindeck.launcher.ui.jellyfin.MediaScreen
import dev.odindeck.launcher.ui.onboarding.OnboardingChecklistStatus
import dev.odindeck.launcher.ui.onboarding.OnboardingWizard
import dev.odindeck.launcher.ui.onboarding.isDefaultHomeRoleHeld
import dev.odindeck.launcher.ui.settings.SettingsFocusState
import dev.odindeck.launcher.ui.settings.SettingsScreen
import dev.odindeck.launcher.ui.stats.StatsDashboardScreen
import dev.odindeck.launcher.ui.streaming.StreamingScreen
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Immutable
internal data class HostSideEffectCallbacks(
    val onClearPcStreamLaunch: () -> Unit,
    val onUpdateNav: (ConsoleNavState) -> Unit,
    val onUpdateModal: (HostModalState) -> Unit,
    val onResetSettingsFocus: () -> Unit,
    val onBack: () -> Unit,
    val onRecoverStageFocus: () -> Unit = {},
    val onRecoverOverlayFocus: () -> Unit = {},
    val onRecenterXrAnchor: () -> Unit = {},
    val onGamepadAction: (GamepadAction) -> Unit = {},
    val onTabFeedback: () -> Unit = {},
    val onExitSettings: () -> Unit = {},
)

@Immutable
internal data class HostCallbackInputs(
    val prefs: LauncherPreferences,
    val navState: ConsoleNavState,
    val modalState: HostModalState,
    val settingsFocusState: SettingsFocusState,
    val shellState: ShellUiState,
    val focusedPlatform: dev.odindeck.launcher.core.model.PlatformItem?,
    val focusedApp: InstalledAppItem?,
    val inTreeDialogController: dev.odindeck.launcher.ui.components.InTreeDialogBackStack? = null,
    val consoleOskController: dev.odindeck.launcher.ui.components.ConsoleOskController? = null,
)

@Composable
internal fun StreamingStage(
    navState: ConsoleNavState,
    gridColumns: Int,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
) {
    val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
    val isPcConfigured by deps.settingsViewModel.pcStreamingConfigured.collectAsStateWithLifecycle()
    val tailscaleStatus by deps.settingsViewModel.tailscaleStatus.collectAsStateWithLifecycle()
    val allStreamingServices by deps.streamingServicesViewModel.services.collectAsStateWithLifecycle()
    val isRefreshing by deps.streamingServicesViewModel.isRefreshing.collectAsStateWithLifecycle()
    val visibleServices =
        remember(allStreamingServices, prefs.enabledStreamingServiceIds) {
            StreamingServicesRegistry.filterInstalledRemotePlayServices(allStreamingServices, prefs.enabledStreamingServiceIds)
        }
    StreamingScreen(
        isPcConfigured = isPcConfigured,
        streamingServices = visibleServices,
        tailscaleConnected = tailscaleStatus.isConnected,
        gridColumns = gridColumns,
        isRefreshing = isRefreshing,
        actions =
            StreamingActions(
                onWakePc = deps.launcherViewModel::wakePcHost,
                onOpenStreamingSettings = {
                    onUpdateNav(
                        ConsoleNavReducer.openSettings(navState, ConsoleNavState.SECTION_STREAMING_SERVICES),
                    )
                },
                onOpenPcSettings = { onUpdateNav(ConsoleNavReducer.openSettings(navState, ConsoleNavState.SECTION_PC_STREAMING)) },
                onLaunchStreamingService = { service ->
                    val coordinator = deps.launcherViewModel.companionRuntime.externalLaunchCoordinator
                    deps.streamingServicesViewModel.launchService(
                        service = service,
                        onLaunchIntent = { intent ->
                            coordinator.launchExternalApp(
                                intent = intent,
                                targetPackage = intent.component?.packageName ?: intent.`package`,
                            )
                        },
                        onBanner = deps.settingsViewModel::emitBanner,
                    )
                },
                onRefresh = deps.streamingServicesViewModel::refresh,
            ),
    )
}

@Composable
internal fun BiosStage(
    navState: ConsoleNavState,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onBack: () -> Unit,
) {
    val biosVm: BiosViewModel = hiltViewModel()
    val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
    val items by biosVm.items.collectAsStateWithLifecycle()
    val selectedPlatform by biosVm.selectedPlatform.collectAsStateWithLifecycle()
    val isLoading by biosVm.isLoading.collectAsStateWithLifecycle()
    val downloadingIds by biosVm.downloadingIds.collectAsStateWithLifecycle()
    val errorMessage by biosVm.errorMessage.collectAsStateWithLifecycle()
    BiosBrowserScreen(
        items = items,
        selectedPlatform = selectedPlatform,
        biosFolderDisplayName = prefs.baseBiosDisplayName,
        isLoading = isLoading,
        downloadingIds = downloadingIds,
        errorMessage = errorMessage,
        actions =
            BiosActions(
                onSelectPlatform = biosVm::selectPlatform,
                onPickBiosFolder = deps.onPickBiosFolder,
                onRefresh = biosVm::refresh,
                onDownload = biosVm::downloadBios,
                onDeleteLocal = biosVm::deleteLocalBios,
                onOpenSettings = {
                    onUpdateNav(ConsoleNavReducer.openSettings(navState, ConsoleNavState.SECTION_ROMM))
                },
                onBack = onBack,
            ),
    )
}

@Composable
internal fun GpuDriverStage(
    deps: HostDeps,
    onBack: () -> Unit,
) {
    val driverVm: GpuDriverViewModel = hiltViewModel()
    val uiState by driverVm.uiState.collectAsStateWithLifecycle()
    GpuDriverManagerScreen(
        state = uiState,
        actions =
            GpuDriverActions(
                onSelectFilter = driverVm::selectFilter,
                onToggleUntagged = driverVm::toggleShowUntagged,
                onRefresh = driverVm::refresh,
                onPruneOld = driverVm::pruneOldDownloads,
                onPickDriversFolder = deps.onPickDriversFolder,
                onOpenFeedsEditor = driverVm::openFeedsEditor,
                onDismissFeedsEditor = driverVm::dismissFeedsEditor,
                onToggleFeed = driverVm::toggleFeed,
                onAddFeed = driverVm::addCustomFeed,
                onRemoveFeed = driverVm::removeFeed,
                onSelectUpdateCadence = driverVm::setUpdateCadence,
                onDownloadOnly = driverVm::downloadOnly,
                onRequestInstall = driverVm::openTargetPicker,
                onConfirmInstallTargets = driverVm::installToTargets,
                onDismissTargetPicker = driverVm::dismissTargetPicker,
                onDismissSafHandoff = driverVm::dismissSafHandoff,
                onLaunchEmulatorPackage = { pkg ->
                    deps.settingsViewModel.buildAppLaunchIntent(pkg)?.let(deps.onLaunchIntent)
                },
                onUninstallRecord = driverVm::uninstallRecord,
                onRollbackRecord = driverVm::rollbackRecord,
                onBack = onBack,
            ),
    )
}

@Composable
internal fun DiscoverStage(
    navState: ConsoleNavState,
    filterEditingFieldKey: String?,
    gridColumns: Int,
    hasModalOpen: Boolean,
    hasDetailDialogOpen: Boolean,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateFilterEditing: (String?) -> Unit,
    onDetailOpenChanged: (Boolean) -> Unit,
    onDetailDialogOpenChanged: (Boolean) -> Unit,
    isInlineFilterVisible: Boolean = false,
    inlineFilter: InlineFilterCallbacks = InlineFilterCallbacks(),
) {
    val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
    val seerrState by
        deps.seerrViewModel?.uiState?.collectAsStateWithLifecycle()
            ?: remember { mutableStateOf(SeerrUiState()) }
    val redumpState by
        deps.redumpImporterViewModel?.uiState?.collectAsStateWithLifecycle()
            ?: remember { mutableStateOf(RedumpImporterUiState()) }
    val activeDetail = seerrState.selectedDetail
    var dismissDialogEpoch by remember { mutableIntStateOf(0) }
    var wasDialogOpen by remember { mutableStateOf(false) }

    LaunchedEffect(activeDetail != null) { onDetailOpenChanged(activeDetail != null) }
    LaunchedEffect(hasDetailDialogOpen) {
        if (wasDialogOpen && !hasDetailDialogOpen) dismissDialogEpoch += 1
        wasDialogOpen = hasDetailDialogOpen
    }
    DisposableEffect(Unit) {
        onDispose {
            onDetailOpenChanged(false)
            onDetailDialogOpenChanged(false)
        }
    }

    val seerrCallbacks = rememberDiscoverSeerrCallbacks(deps.seerrViewModel, navState, onUpdateNav)
    val romsCallbacks = rememberDiscoverRomsCallbacks(deps.redumpImporterViewModel)

    Box(modifier = Modifier.fillMaxSize()) {
        if (activeDetail == null) {
            DiscoverHubScreen(
                isSeerrActive = PluginRegistry.isSeerrActive(prefs.enabledPluginIds, seerrState.isConfigured),
                isRedumpActive = PluginRegistry.isRedumpActive(prefs.enabledPluginIds, redumpState.isConfigured),
                seerrState = seerrState,
                seerrCallbacks = seerrCallbacks,
                redumpState = redumpState,
                romsCallbacks = romsCallbacks,
                gridColumns = gridColumns,
                filterUi =
                    DiscoverFilterUiState(
                        showFilterBar = navState.showFilterBar,
                        onToggleFilterBar = {
                            onUpdateNav(ConsoleNavReducer.toggleFilterBar(navState, isInlineFilterVisible))
                        },
                        activeEditingFieldKey = filterEditingFieldKey,
                        onEditingFieldChange = onUpdateFilterEditing,
                        isActiveLayer = !hasModalOpen,
                    ),
                selectedSubTabOverride = navState.discoverSubTab,
                subTabTransitionForward = navState.lastSubTabTransitionForward,
                onSelectSubTabOverride = { onUpdateNav(ConsoleSubTabReducer.selectDiscoverSubTab(navState, it)) },
                inlineFilter = inlineFilter,
            )
        } else {
            DiscoverSeerrDetailOverlay(
                detail = activeDetail,
                seerrState = seerrState,
                navState = navState,
                deps = deps,
                dismissDialogEpoch = dismissDialogEpoch,
                onUpdateNav = onUpdateNav,
                onDetailDialogOpenChanged = onDetailDialogOpenChanged,
            )
        }
    }
}

@Composable
private fun rememberDiscoverSeerrCallbacks(
    seerrVm: dev.odindeck.launcher.ui.discover.SeerrViewModel?,
    navState: ConsoleNavState,
    onUpdateNav: (ConsoleNavState) -> Unit,
): SeerrHubCallbacks =
    remember(seerrVm, navState, onUpdateNav) {
        SeerrHubCallbacks(
            onRefreshSession = { seerrVm?.refreshSession() },
            onRefreshBrowse = { force -> seerrVm?.refreshBrowseShelves(force) },
            onLoadMoreBrowse = { nextPage -> seerrVm?.refreshBrowseShelves(force = true, page = nextPage) },
            onSetViewMode = { seerrVm?.setViewMode(it) },
            onSetRequestFilter = { seerrVm?.setRequestFilter(it) },
            onRefreshRequests = { seerrVm?.refreshRequests() },
            onLoadMoreRequests = { nextPage -> seerrVm?.refreshRequests(page = nextPage) },
            onUpdateSearch = { q, type -> seerrVm?.updateSearch(q, type) },
            onSetSearchTypeFilter = { seerrVm?.setSearchTypeFilter(it) },
            onSetSearchPage = { seerrVm?.setSearchPage(it) },
            onClearSearch = { seerrVm?.clearSearch() },
            onOpenDetail = { type, id, card -> seerrVm?.openDetail(type, id, card) },
            onCancelRequest = { id, title -> seerrVm?.cancelRequest(id, title) },
            onApproveRequest = { id, title -> seerrVm?.approveRequest(id, title) },
            onDeclineRequest = { id, title -> seerrVm?.declineRequest(id, title) },
            onOpenSettings = { onUpdateNav(ConsoleNavReducer.openSettings(navState, ConsoleNavState.SECTION_JELLYFIN)) },
        )
    }

@Composable
private fun rememberDiscoverRomsCallbacks(redumpVm: dev.odindeck.launcher.ui.downloads.RedumpImporterViewModel?): DiscoverRomsCallbacks =
    remember(redumpVm) {
        DiscoverRomsCallbacks(
            onRefreshSession = { redumpVm?.refreshSession() },
            onRefreshBrowse = { redumpVm?.refreshBrowse() },
            onRefreshLive = { redumpVm?.refreshLiveStatus(isBackgroundPoll = false) },
            onPollLive = { redumpVm?.refreshLiveStatus(isBackgroundPoll = true) },
            onUpdateBrowseFilters = { q, sys, st, letter -> redumpVm?.updateBrowseFilters(q, sys, st, letter) },
            onSetBrowsePage = { page -> redumpVm?.setBrowsePage(page) },
            onQueueGame = { game -> redumpVm?.queueGameDownload(game) },
            onCancelPriority = { item -> redumpVm?.cancelPriority(item) },
        )
    }

@Composable
internal fun DiscoverSeerrDetailOverlay(
    detail: dev.odindeck.launcher.ui.discover.SeerrDetailUi,
    seerrState: SeerrUiState,
    navState: ConsoleNavState,
    deps: HostDeps,
    dismissDialogEpoch: Int,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onDetailDialogOpenChanged: (Boolean) -> Unit,
) {
    val jfConn by
        deps.jellyfinViewModel?.connectionState?.collectAsStateWithLifecycle()
            ?: remember { mutableStateOf(JellyfinConnectionUiState()) }
    val jfLib by
        deps.jellyfinViewModel?.libraryState?.collectAsStateWithLifecycle()
            ?: remember { mutableStateOf(JellyfinLibraryUiState()) }
    val matchedJellyfin =
        remember(detail, jfConn.isConnected, jfLib.movies, jfLib.tvShows) {
            if (jfConn.isConnected) findMatchingJellyfinItem(detail, jfLib.movies, jfLib.tvShows) else null
        }
    val seerrVm = deps.seerrViewModel
    SeerrDetailSheet(
        detail = detail,
        permissions = seerrState.permissions,
        isLoading = seerrState.isDetailLoading,
        errorMessage = seerrState.detailError,
        isBusy = seerrState.busyActionKey != null,
        matchedJellyfinItem = matchedJellyfin,
        dismissDialogEpoch = dismissDialogEpoch,
        actions =
            SeerrDetailActions(
                onRequestMovie = { id, title, is4k -> seerrVm?.requestMovie(id, title, is4k) },
                onRequestTvSeasons = { id, title, seasons, is4k -> seerrVm?.requestTvSeasons(id, title, seasons, is4k) },
                onCancelRequest = { id, title -> seerrVm?.cancelRequest(id, title) },
                onApproveRequest = { id, title -> seerrVm?.approveRequest(id, title) },
                onDeclineRequest = { id, title -> seerrVm?.declineRequest(id, title) },
                onOpenInJellyfin =
                    if (matchedJellyfin != null && deps.jellyfinViewModel != null) {
                        { jfItem ->
                            seerrVm?.dismissDetail()
                            val unified =
                                dev.odindeck.launcher.ui.jellyfin.UnifiedMediaItem(
                                    item = jfItem,
                                    isStreaming = true,
                                    isLocal = false,
                                )
                            deps.jellyfinViewModel.pendingDetailUnifiedItem.value = unified
                            deps.jellyfinViewModel.selectMediaItem(jfItem)
                            onUpdateNav(ConsoleNavReducer.selectTab(navState, ConsoleTab.MEDIA))
                        }
                    } else {
                        null
                    },
                onDismiss = { seerrVm?.dismissDetail() },
                onDialogOpenChanged = onDetailDialogOpenChanged,
            ),
    )
}

@Composable
internal fun DownloadsStage(
    deps: HostDeps,
    navState: ConsoleNavState = ConsoleNavState(),
) {
    val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
    val downloads by deps.launcherViewModel.downloads.collectAsStateWithLifecycle()
    val liveProgress by deps.launcherViewModel.liveDownloadProgress.collectAsStateWithLifecycle()
    val telemetry by deps.launcherViewModel.downloadTelemetry.collectAsStateWithLifecycle()
    val freeStorageBytes by deps.launcherViewModel.freeStorageBytes.collectAsStateWithLifecycle()
    val redumpVm = deps.redumpImporterViewModel
    val redumpState by
        redumpVm?.uiState?.collectAsStateWithLifecycle()
            ?: remember { mutableStateOf(RedumpImporterUiState()) }
    val seerrVm = deps.seerrViewModel
    val seerrState by
        seerrVm?.uiState?.collectAsStateWithLifecycle()
            ?: remember { mutableStateOf(SeerrUiState()) }
    val isRedumpActive = PluginRegistry.isRedumpActive(prefs.enabledPluginIds, redumpState.isConfigured)
    val isSeerrActive = PluginRegistry.isSeerrActive(prefs.enabledPluginIds, seerrState.isConfigured)
    val isRommEnabled = dev.odindeck.launcher.core.plugin.PluginId.ROMM in prefs.enabledPluginIds
    val isJellyfinEnabled = dev.odindeck.launcher.core.plugin.PluginId.JELLYFIN in prefs.enabledPluginIds
    val redumpCallbacks =
        remember(redumpVm) {
            RedumpHubCallbacks(
                onRefreshSession = { redumpVm?.refreshSession() },
                onRefreshLive = { isPoll -> redumpVm?.refreshLiveStatus(isBackgroundPoll = isPoll) },
                onCancelPriority = { item -> redumpVm?.cancelPriority(item) },
                onStopTorrent = { hash -> redumpVm?.stopTorrent(hash) },
                onRefreshTrash = { redumpVm?.refreshTrash() },
                onRestoreTrash = { id -> redumpVm?.restoreTrashItem(id) },
                onEmptyTrash = { redumpVm?.emptyTrash() },
            )
        }
    val seerrCallbacks =
        remember(seerrVm) {
            SeerrDownloadsCallbacks(
                onRefreshSession = { seerrVm?.refreshSession() },
                onRefreshActiveDownloads = { isPoll -> seerrVm?.refreshActiveDownloads(isBackgroundPoll = isPoll) },
                onCancelRequest = { id, title -> seerrVm?.cancelRequest(id, title) },
            )
        }
    val jfDownloadsVm = deps.jellyfinDownloadsViewModel
    val jfDownloadsState by
        jfDownloadsVm?.uiState?.collectAsStateWithLifecycle()
            ?: remember { mutableStateOf(JellyfinDownloadsUiState()) }
    val jfCallbacks =
        remember(jfDownloadsVm) {
            JellyfinDownloadsCallbacks(
                onPause = { jfDownloadsVm?.pauseDownload(it) },
                onResume = { jfDownloadsVm?.resumeDownload(it) },
                onCancel = { jfDownloadsVm?.cancelDownload(it) },
                onRemove = { jfDownloadsVm?.removeDownload(it) },
                onPlayOffline = { jfDownloadsVm?.playCompletedDownload(it) },
                onClearFinished = { jfDownloadsVm?.clearFinishedDownloads() },
            )
        }
    val maxConcurrentRommDownloads by deps.launcherViewModel.maxConcurrentRommDownloads.collectAsStateWithLifecycle()
    DownloadsHubScreen(
        tasks = downloads,
        liveProgress = liveProgress,
        telemetry = telemetry,
        freeStorageBytes = freeStorageBytes,
        onPause = { deps.launcherViewModel.manageDownload(it, "pause") },
        onResume = { deps.launcherViewModel.manageDownload(it, "resume") },
        onPrioritize = { deps.launcherViewModel.manageDownload(it, "prioritize") },
        onCancel = { deps.launcherViewModel.manageDownload(it, "cancel") },
        onClearFinished = { deps.launcherViewModel.manageDownload("", "clear_finished") },
        onRemove = { deps.launcherViewModel.manageDownload(it, "remove") },
        isRedumpActive = isRedumpActive,
        redumpState = redumpState,
        redumpCallbacks = redumpCallbacks,
        isSeerrActive = isSeerrActive,
        seerrState = seerrState,
        seerrCallbacks = seerrCallbacks,
        isRommEnabled = isRommEnabled,
        isJellyfinEnabled = isJellyfinEnabled,
        jellyfinDownloadsState = jfDownloadsState,
        jellyfinCallbacks = jfCallbacks,
        maxConcurrentRommDownloads = maxConcurrentRommDownloads,
        onMaxConcurrentRommDownloadsChange = { deps.launcherViewModel.manageDownload(it.toString(), "set_max_concurrent") },
        selectedSubTabOverride = navState.downloadsSubTab,
        subTabTransitionForward = navState.lastSubTabTransitionForward,
    )
}

@Composable
internal fun GameDetailStage(
    gameId: String,
    deps: HostDeps,
    onUpdateModal: (HostModalState) -> Unit,
    onBack: () -> Unit,
) {
    val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
    val game by deps.launcherViewModel.observeGame(gameId).collectAsStateWithLifecycle(initialValue = null)
    val achievements by deps.launcherViewModel
        .observeAchievements(game?.raGameId)
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val artworkCandidates by deps.launcherViewModel.artworkCandidates.collectAsStateWithLifecycle()
    game?.let { current ->
        val sessionBus = deps.launcherViewModel.companionRuntime.sessionBus
        val isXrConnected by
            remember(sessionBus) {
                sessionBus.state
                    .map { it.xrState?.isConnected == true }
                    .distinctUntilChanged()
            }.collectAsStateWithLifecycle(initialValue = false)
        val emulatorState by
            remember(current.platformSlug, current.id) {
                deps.settingsViewModel.observeGameEmulatorState(current.platformSlug, current.id)
            }.collectAsStateWithLifecycle(initialValue = GameEmulatorUiState())
        GameDetailScreen(
            game = current,
            achievements = achievements,
            artworkCandidates = artworkCandidates,
            emulatorState = emulatorState,
            showRetroAchievements = prefs.isPluginEnabled(PluginId.RETROACHIEVEMENTS),
            is3dSbsCapable = XrLaunchPolicy.isGame3dCapable(current.platformSlug, current.id, prefs.sbs3dGameIds),
            isXrConnected = isXrConnected,
            actions =
                GameDetailActions(
                    onPrimaryAction = { deps.launchOrDownload(current) },
                    onLaunchViaArtemis = { deps.launchOrDownload(current) },
                    onSetCompletionStatus = { status -> deps.launcherViewModel.setCompletionStatus(current.id, status) },
                    onOpenCollections = { onUpdateModal(HostModalState(assignCollectionsGame = current)) },
                    onSyncSavesNow = {
                        deps.launcherViewModel.syncSaves(
                            allowRoot = prefs.allowRootSaves,
                            allowShizuku = prefs.allowShizukuSaves,
                            game = current,
                        )
                    },
                    onDeleteLocalRom = { deps.launcherViewModel.offloadLocalRom(current.id) },
                    onToggle3dSbsCapable = {
                        deps.launcherViewModel.companionRuntime.xrSession
                            .toggleGame3dCapable(current.id)
                    },
                    onLaunchIn3dSbs = { deps.launchOrDownload(current, launchIn3dSbs = true) },
                    onToggleFavorite = { deps.launcherViewModel.updateGameFlag(current, toggleFavorite = true) },
                    onToggleHidden = { deps.launcherViewModel.updateGameFlag(current, toggleHidden = true) },
                    onSearchArtwork = {
                        deps.launcherViewModel.performArtwork(
                            ArtworkCommand.Search(current, it, prefs.enabledScraperIds),
                        )
                    },
                    onSelectArtwork = { deps.launcherViewModel.performArtwork(ArtworkCommand.Apply(current.id, it)) },
                    onAutoScrape = { deps.launcherViewModel.performArtwork(ArtworkCommand.AutoScrape(current, prefs.enabledScraperIds)) },
                    onScrapeSystem = {
                        val (displayName, _) = PlatformCanonicalizer.displayNameAndAbbreviation(current.platformSlug)
                        deps.launcherViewModel.dispatchScrape(
                            ScrapeCommand.Platform(
                                platformSlug = current.platformSlug,
                                platformName = displayName,
                                enabledScraperIds = prefs.enabledScraperIds,
                            ),
                        )
                    },
                    onRefreshRa = { deps.launcherViewModel.refreshRaForGame(current) },
                    onSelectEmulator = { emu -> deps.settingsViewModel.updateGameEmulatorOverride(current, emu) },
                    onSaveEmulatorOverride = { entity ->
                        deps.settingsViewModel.updateGameEmulatorOverride(current, null, customOverride = entity)
                    },
                    onResetEmulatorToDefault = { deps.settingsViewModel.updateGameEmulatorOverride(current, null) },
                    onSaveMetadata = { meta -> deps.launcherViewModel.updateGameFlag(current, metadata = meta) },
                    onBack = onBack,
                ),
        )
    }
}

@Composable
internal fun MediaStage(
    navState: ConsoleNavState,
    filterEditingFieldKey: String?,
    gridColumns: Int,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateFilterEditing: (String?) -> Unit,
    hasModalOpen: Boolean = false,
    hasMediaDetailOpen: Boolean = false,
    hasMediaDetailDialogOpen: Boolean = false,
    onMediaDetailOpenChanged: (Boolean) -> Unit = {},
    onMediaDetailDialogOpenChanged: (Boolean) -> Unit = {},
    isInlineFilterVisible: Boolean = false,
    inlineFilter: InlineFilterCallbacks = InlineFilterCallbacks(),
) {
    val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
    val jellyfinVm = deps.jellyfinViewModel
    val jfDownloadsVm = deps.jellyfinDownloadsViewModel
    val ui = collectMediaStageState(jellyfinVm, jfDownloadsVm)
    val jfDownloadsState = ui.downloadsState
    val connectionState = ui.connectionState
    val libraryState = ui.libraryState
    val selectedItem = ui.selectedItem
    val filterState = ui.filterState
    var pendingDownloadItem by remember { mutableStateOf<dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem?>(null) }
    var selectedUnifiedItem by remember { mutableStateOf<dev.odindeck.launcher.ui.jellyfin.UnifiedMediaItem?>(null) }
    var focusedEpisode by remember { mutableStateOf<dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem?>(null) }
    PendingMediaDetailSyncEffect(jellyfinVm) { pending -> selectedUnifiedItem = pending }
    var hasDeleteDialogOpen by remember { mutableStateOf(false) }
    var dismissDeleteDialogEpoch by remember { mutableIntStateOf(0) }
    val activeDetailItem = selectedUnifiedItem?.item ?: selectedItem
    val sessionBus = deps.launcherViewModel.companionRuntime.sessionBus
    MediaDetailOpenSyncEffect(
        hasMediaDetailOpen,
        activeDetailItem != null,
        selectedUnifiedItem != null,
        {
            selectedUnifiedItem = null
            focusedEpisode = null
        },
        onMediaDetailOpenChanged,
    )
    MediaDetailDialogSyncEffect(
        hasMediaDetailDialogOpen,
        pendingDownloadItem != null || hasDeleteDialogOpen,
        { pendingDownloadItem = null },
        { dismissDeleteDialogEpoch += 1 },
        onMediaDetailDialogOpenChanged,
    )
    CompanionMediaSyncEffect(sessionBus, activeDetailItem, selectedUnifiedItem, focusedEpisode)
    val (discoverListState, mediaGridState) = rememberMediaScrollStates()
    Box(modifier = Modifier.fillMaxSize()) {
        if (activeDetailItem == null) {
            val openDetails: (dev.odindeck.launcher.ui.jellyfin.UnifiedMediaItem) -> Unit = { u ->
                selectedUnifiedItem = u
                if (u.isStreaming) jellyfinVm?.selectMediaItem(u.item)
            }
            MediaStageGridContent(
                buildMediaStageGridParams(
                    navState = navState,
                    ui = ui,
                    gridColumns = gridColumns,
                    filterEditingFieldKey = filterEditingFieldKey,
                    hasModalOpen = hasModalOpen,
                    scrollStates = discoverListState to mediaGridState,
                    deps = deps,
                    prefs = prefs,
                    onUpdateNav = onUpdateNav,
                    onUpdateFilterEditing = onUpdateFilterEditing,
                    onOpenDetails = openDetails,
                    isInlineFilterVisible = isInlineFilterVisible,
                    inlineFilter = inlineFilter,
                ),
            )
        }
        val overlayCallbacks =
            MediaStageOverlayCallbacks(
                onLaunchIntent = deps.onLaunchIntent,
                onClearDetail = {
                    selectedUnifiedItem = null
                    focusedEpisode = null
                    pendingDownloadItem = null
                    jellyfinVm?.selectMediaItem(null)
                },
                onRequestDownload = { pendingDownloadItem = it },
                onDismissDownload = { pendingDownloadItem = null },
                onClearUnifiedIfDeleted = { selectedUnifiedItem = null },
                onFocusedEpisodeChanged = { focusedEpisode = it },
                onDeleteDialogOpenChanged = { hasDeleteDialogOpen = it },
            )
        MediaStageOverlays(
            activeDetailItem,
            selectedUnifiedItem,
            pendingDownloadItem,
            libraryState,
            prefs.jellyfinUseExternalPlayer,
            jellyfinVm,
            jfDownloadsVm,
            overlayCallbacks,
            dismissDeleteDialogEpoch,
        )
    }
}

@Composable
internal fun StatsDashboardStage(
    navState: ConsoleNavState,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onBack: () -> Unit,
) {
    val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
    val snapshot by deps.launcherViewModel.statsSnapshot.collectAsStateWithLifecycle()
    val platforms by deps.launcherViewModel.platforms.collectAsStateWithLifecycle()
    StatsDashboardScreen(
        snapshot = snapshot,
        onOpenGame = { g -> onUpdateNav(ConsoleNavReducer.openGameDetail(navState, g.id)) },
        onSyncNow = { deps.launcherViewModel.syncAllLibraries(prefs.allowRootSaves, prefs.allowShizukuSaves) },
        onOpenSystem = { slug ->
            val match = platforms.firstOrNull { it.slug == slug || it.fsSlug == slug }
            if (match != null) {
                onUpdateNav(ConsoleNavReducer.openSystemCatalog(navState, match.id))
            }
        },
        onBack = onBack,
    )
}

@Composable
internal fun rememberHostSettingsScreenData(
    prefs: LauncherPreferences,
    deps: HostDeps,
): dev.odindeck.launcher.ui.settings.SettingsScreenData {
    val settingsVm = deps.settingsViewModel
    val launcherVm = deps.launcherViewModel
    val sessionBus = launcherVm.companionRuntime.sessionBus
    val themes by settingsVm.availableThemes.collectAsStateWithLifecycle()
    val emulators by settingsVm.detectedEmulators.collectAsStateWithLifecycle()
    val streamingServices by deps.streamingServicesViewModel.services.collectAsStateWithLifecycle()
    val pcStreamingClientState by deps.streamingServicesViewModel.pcStreamingClientState.collectAsStateWithLifecycle()
    val rommState by settingsVm.rommConnectionState.collectAsStateWithLifecycle()
    val pcStreamingState by settingsVm.pcStreamingState.collectAsStateWithLifecycle()
    val scraperState by settingsVm.scraperState.collectAsStateWithLifecycle()
    val raState by settingsVm.raState.collectAsStateWithLifecycle()
    val tailscaleStatus by settingsVm.tailscaleStatus.collectAsStateWithLifecycle()
    val storageBreakdown by launcherVm.storageBreakdown.collectAsStateWithLifecycle()
    val scraperConnectionStates by settingsVm.scraperConnectionStates.collectAsStateWithLifecycle()
    val libraryScrapeProgress by launcherVm.libraryScrapeProgress.collectAsStateWithLifecycle()
    val companionState by sessionBus.state.collectAsStateWithLifecycle()
    val externalPlugins by launcherVm.companionRuntime.externalPluginBridge.plugins
        .collectAsStateWithLifecycle()
    val storageDiagnostics by settingsVm.storageDiagnostics.collectAsStateWithLifecycle()
    val jellyfinState by
        deps.jellyfinViewModel?.connectionState?.collectAsStateWithLifecycle()
            ?: remember { androidx.compose.runtime.mutableStateOf(JellyfinConnectionUiState()) }
    val seerrState by
        deps.seerrViewModel?.uiState?.collectAsStateWithLifecycle()
            ?: remember { mutableStateOf(SeerrUiState()) }
    val redumpImporterState by
        deps.redumpImporterViewModel?.uiState?.collectAsStateWithLifecycle()
            ?: remember { mutableStateOf(RedumpImporterUiState()) }
    return dev.odindeck.launcher.ui.settings.SettingsScreenData(
        prefs = prefs,
        availableThemes = themes,
        emulators = emulators,
        streamingServices = streamingServices,
        diagnostics = storageDiagnostics,
        rommState = rommState,
        pcStreamingState = pcStreamingState,
        pcStreamingClientState = pcStreamingClientState,
        scraperState = scraperState,
        raState = raState,
        tailscaleStatus = tailscaleStatus,
        storageBreakdown = storageBreakdown,
        scraperConnectionStates = scraperConnectionStates,
        libraryScrapeProgress = libraryScrapeProgress,
        detectedDisplays = companionState.detectedDisplays,
        externalPlugins = externalPlugins,
        xrState = companionState.xrState,
        liveImuFlow = launcherVm.companionRuntime.externalPluginBridge.liveImuSample,
        jellyfinState = jellyfinState,
        seerrState = seerrState,
        redumpImporterState = redumpImporterState,
    )
}

@Composable
internal fun SettingsStage(
    navState: ConsoleNavState,
    focusState: SettingsFocusState,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateFocusState: (SettingsFocusState) -> Unit,
    onBack: () -> Unit,
) {
    val settingsVm = deps.settingsViewModel
    val prefs by settingsVm.preferences.collectAsStateWithLifecycle()
    val data = rememberHostSettingsScreenData(prefs = prefs, deps = deps)
    val scope = rememberCoroutineScope()
    SettingsScreen(
        prefs = data.prefs,
        availableThemes = data.availableThemes,
        emulators = data.emulators,
        diagnostics = data.diagnostics,
        streamingServices = data.streamingServices,
        rommState = data.rommState,
        pcStreamingState = data.pcStreamingState,
        pcStreamingClientState = data.pcStreamingClientState,
        scraperState = data.scraperState,
        raState = data.raState,
        tailscaleStatus = data.tailscaleStatus,
        storageBreakdown = data.storageBreakdown,
        scraperConnectionStates = data.scraperConnectionStates,
        libraryScrapeProgress = data.libraryScrapeProgress,
        detectedDisplays = data.detectedDisplays,
        externalPlugins = data.externalPlugins,
        xrState = data.xrState,
        liveImuFlow = data.liveImuFlow,
        jellyfinState = data.jellyfinState,
        seerrState = data.seerrState,
        redumpImporterState = data.redumpImporterState,
        initialSection = navState.settingsSection,
        onSelectSection = { section -> onUpdateNav(ConsoleNavReducer.selectSettingsSection(navState, section)) },
        focusState = focusState,
        onUpdateFocusState = onUpdateFocusState,
        actions =
            buildHostSettingsActions(navState, prefs, deps, scope, onUpdateNav, onBack).copy(
                onTestRootAccess = { settingsVm.verifyElevatedSaveAccess(probeRoot = true) },
                onRequestShizukuPermission = { settingsVm.verifyElevatedSaveAccess(probeRoot = false) },
            ),
    )
}

@Composable
internal fun OnboardingStage(
    navState: ConsoleNavState,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val emulators by deps.settingsViewModel.detectedEmulators.collectAsStateWithLifecycle()
    val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
    val rommState by deps.settingsViewModel.rommConnectionState.collectAsStateWithLifecycle()
    val pcState by deps.settingsViewModel.pcStreamingState.collectAsStateWithLifecycle()
    val isSyncing by deps.launcherViewModel.isSyncing.collectAsStateWithLifecycle()
    val homeStats by deps.launcherViewModel.homeStats.collectAsStateWithLifecycle()
    val visibleTabs = remember(prefs.enabledPluginIds) { PluginRegistry.visibleTabs(prefs.enabledPluginIds) }
    var isDefaultHome by remember { mutableStateOf(isDefaultHomeRoleHeld(context)) }

    DisposableEffect(lifecycleOwner, context) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    isDefaultHome = isDefaultHomeRoleHeld(context)
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isServerPaired =
        rommState.isConnected ||
            rommState.baseUrl.isNotBlank() ||
            pcState.hostIp.isNotBlank() ||
            pcState.playniteConnected
    val serverSummary =
        when {
            rommState.isConnected && pcState.playniteConnected -> "RomM & PC Streaming connected"
            rommState.isConnected -> "RomM connected"
            pcState.playniteConnected -> "PC Streaming connected"
            rommState.baseUrl.isNotBlank() || pcState.hostIp.isNotBlank() -> "Server configured"
            else -> ""
        }
    val themes by deps.settingsViewModel.availableThemes.collectAsStateWithLifecycle()
    val jellyfinConnected =
        deps.jellyfinViewModel
            ?.connectionState
            ?.collectAsStateWithLifecycle()
            ?.value
            ?.isConnected == true
    val checklist =
        OnboardingChecklistStatus(
            isDefaultHome = isDefaultHome,
            hasRomFolder = !prefs.baseRomTreeUri.isNullOrBlank(),
            selectedRomFolder = prefs.baseRomDisplayName,
            hasBiosFolder = !prefs.baseBiosTreeUri.isNullOrBlank(),
            selectedBiosFolder = prefs.baseBiosDisplayName,
            isServerPaired = isServerPaired,
            serverSummary = serverSummary,
            isJellyfinPaired = jellyfinConnected,
            isPcPaired = pcState.playniteConnected || pcState.hostIp.isNotBlank(),
            isScanningLocalRoms = isSyncing,
            localGamesCount = homeStats.installedCount,
        )

    OnboardingWizard(
        detectedEmulatorCount = emulators.count { it.isInstalled },
        checklist = checklist,
        prefs = prefs,
        availableThemes = themes,
        onSelectTheme = deps.settingsViewModel::selectTheme,
        onUpdatePrefs = deps.settingsViewModel::updatePreferences,
        onRequestHomeRole = deps.onRequestHomeRole,
        onPickRomFolder = deps.onPickRomFolder,
        onPickBiosFolder = deps.onPickBiosFolder,
        onOpenSettings = {
            deps.settingsViewModel.updatePreferences { it.copy(onboardingCompleted = true) }
            val finished = ConsoleNavReducer.finishOnboarding(navState, prefs.defaultStartupTab, visibleTabs)
            onUpdateNav(ConsoleNavReducer.openSettings(finished, ConsoleNavState.SECTION_ROMM))
        },
        onOpenSettingsSection = { section ->
            deps.settingsViewModel.updatePreferences { it.copy(onboardingCompleted = true) }
            val finished = ConsoleNavReducer.finishOnboarding(navState, prefs.defaultStartupTab, visibleTabs)
            onUpdateNav(ConsoleNavReducer.openSettings(finished, section))
        },
        onScanLocalRoms = { deps.launcherViewModel.syncAllLibraries(localOnly = true) },
        onFinish = {
            deps.settingsViewModel.updatePreferences { it.copy(onboardingCompleted = true) }
            onUpdateNav(ConsoleNavReducer.finishOnboarding(navState, prefs.defaultStartupTab, visibleTabs))
        },
    )
}

private data class MediaStageCollectedState(
    val downloadsState: JellyfinDownloadsUiState,
    val connectionState: JellyfinConnectionUiState,
    val libraryState: JellyfinLibraryUiState,
    val selectedItem: dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem?,
    val filterState: MediaFilterState,
)

@Composable
private fun collectMediaStageState(
    jellyfinVm: dev.odindeck.launcher.ui.jellyfin.JellyfinViewModel?,
    jfDownloadsVm: dev.odindeck.launcher.ui.jellyfin.JellyfinDownloadsViewModel?,
): MediaStageCollectedState {
    val downloadsState by
        jfDownloadsVm?.uiState?.collectAsStateWithLifecycle()
            ?: remember { mutableStateOf(JellyfinDownloadsUiState()) }
    val connectionState by
        jellyfinVm?.connectionState?.collectAsStateWithLifecycle()
            ?: remember { mutableStateOf(JellyfinConnectionUiState()) }
    val libraryState by
        jellyfinVm?.libraryState?.collectAsStateWithLifecycle()
            ?: remember { mutableStateOf(JellyfinLibraryUiState()) }
    val selectedItem by
        jellyfinVm?.selectedMediaItem?.collectAsStateWithLifecycle()
            ?: remember { mutableStateOf(null) }
    val filterState by
        jellyfinVm?.mediaFilterState?.collectAsStateWithLifecycle()
            ?: remember { mutableStateOf(MediaFilterState()) }
    return MediaStageCollectedState(downloadsState, connectionState, libraryState, selectedItem, filterState)
}

private data class MediaStageGridParams(
    val navState: ConsoleNavState,
    val connectionState: JellyfinConnectionUiState,
    val libraryState: JellyfinLibraryUiState,
    val filterState: MediaFilterState,
    val jfDownloadsState: JellyfinDownloadsUiState,
    val gridColumns: Int,
    val filterEditingFieldKey: String?,
    val hasModalOpen: Boolean,
    val discoverListState: LazyListState,
    val mediaGridState: LazyGridState,
    val jellyfinVm: dev.odindeck.launcher.ui.jellyfin.JellyfinViewModel?,
    val jfDownloadsVm: dev.odindeck.launcher.ui.jellyfin.JellyfinDownloadsViewModel?,
    val onUpdateNav: (ConsoleNavState) -> Unit,
    val onUpdateFilterEditing: (String?) -> Unit,
    val onSelectUnified: (dev.odindeck.launcher.ui.jellyfin.UnifiedMediaItem) -> Unit,
    val onOpenUnifiedDetails: (dev.odindeck.launcher.ui.jellyfin.UnifiedMediaItem) -> Unit,
    val onFocusUnifiedItem: (dev.odindeck.launcher.ui.jellyfin.UnifiedMediaItem?) -> Unit,
    val isInlineFilterVisible: Boolean = false,
    val inlineFilter: InlineFilterCallbacks = InlineFilterCallbacks(),
    val isJellyfinEnabled: Boolean = true,
)

@Composable
private fun MediaStageGridContent(p: MediaStageGridParams) {
    MediaScreen(
        connectionState = p.connectionState,
        libraryState = p.libraryState,
        gridColumns = p.gridColumns,
        onSelectItem = { item -> p.jellyfinVm?.selectMediaItem(item) },
        onRefresh = { p.jellyfinVm?.refreshLibrary() },
        onOpenSettings = { p.onUpdateNav(ConsoleNavReducer.openSettings(p.navState, ConsoleNavState.SECTION_JELLYFIN)) },
        filterConfig =
            MediaFilterConfig(
                filterState = p.filterState,
                showFilterBar = p.navState.showFilterBar,
                activeEditingFieldKey = p.filterEditingFieldKey,
                onToggleFilterBar = {
                    p.onUpdateNav(ConsoleNavReducer.toggleFilterBar(p.navState, p.isInlineFilterVisible))
                },
                onFilterChange = { updated -> p.jellyfinVm?.mediaFilterState?.value = updated },
                onEditingFieldChange = p.onUpdateFilterEditing,
                isActiveLayer = !p.hasModalOpen,
            ),
        downloadsState = p.jfDownloadsState,
        onPlayLocalVideo = { video -> p.jfDownloadsVm?.playLocalVideo(video) },
        onRefreshLocal = { p.jfDownloadsVm?.refreshLocalVideos() },
        onSelectUnifiedItem = p.onSelectUnified,
        onOpenUnifiedDetails = p.onOpenUnifiedDetails,
        onFocusUnifiedItem = p.onFocusUnifiedItem,
        discoverListState = p.discoverListState,
        gridState = p.mediaGridState,
        selectedTabOverride = p.navState.mediaSubTab,
        subTabTransitionForward = p.navState.lastSubTabTransitionForward,
        inlineFilter = p.inlineFilter,
        isJellyfinEnabled = p.isJellyfinEnabled,
    )
}

private data class MediaStageOverlayCallbacks(
    val onLaunchIntent: (android.content.Intent) -> Unit,
    val onClearDetail: () -> Unit,
    val onRequestDownload: (dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem) -> Unit,
    val onDismissDownload: () -> Unit,
    val onClearUnifiedIfDeleted: () -> Unit,
    val onFocusedEpisodeChanged: (dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem?) -> Unit,
    val onDeleteDialogOpenChanged: (Boolean) -> Unit,
)

@Composable
private fun MediaStageOverlays(
    activeDetailItem: dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem?,
    selectedUnifiedItem: dev.odindeck.launcher.ui.jellyfin.UnifiedMediaItem?,
    pendingDownloadItem: dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem?,
    libraryState: JellyfinLibraryUiState,
    useExternalPlayer: Boolean,
    jellyfinVm: dev.odindeck.launcher.ui.jellyfin.JellyfinViewModel?,
    jfDownloadsVm: dev.odindeck.launcher.ui.jellyfin.JellyfinDownloadsViewModel?,
    callbacks: MediaStageOverlayCallbacks,
    dismissDialogEpoch: Int = 0,
) {
    activeDetailItem?.let { item ->
        MediaItemDetailSheet(
            item = item,
            seasons = libraryState.seasons,
            episodes = libraryState.episodes,
            isLoadingSeries = libraryState.isLoading,
            onPlay = { target, startOver ->
                if (useExternalPlayer) {
                    jellyfinVm?.launchExternalPlayer(target, startOver, callbacks.onLaunchIntent)
                } else {
                    jellyfinVm?.startPlayback(target, startOver)
                }
            },
            onOpenExternalPlayer = { target, startOver ->
                jellyfinVm?.launchExternalPlayer(target, startOver, callbacks.onLaunchIntent)
            },
            onTogglePlayed = { target -> jellyfinVm?.togglePlayed(target) },
            onDismiss = callbacks.onClearDetail,
            onDownloadOffline = if (jfDownloadsVm != null) callbacks.onRequestDownload else null,
            unifiedItem = selectedUnifiedItem,
            onPlayLocal = if (jfDownloadsVm != null) ({ video, _ -> jfDownloadsVm.playLocalVideo(video) }) else null,
            onFocusedEpisodeChanged = callbacks.onFocusedEpisodeChanged,
            onDeleteDialogOpenChanged = callbacks.onDeleteDialogOpenChanged,
            dismissDialogEpoch = dismissDialogEpoch,
            onDeleteLocal =
                if (jfDownloadsVm != null) {
                    { video ->
                        jfDownloadsVm.deleteLocalVideo(video)
                        val isSeries = item.type == dev.odindeck.launcher.data.jellyfin.JellyfinMediaType.SERIES
                        if (selectedUnifiedItem?.isStreaming != true && !isSeries) {
                            callbacks.onClearUnifiedIfDeleted()
                        }
                    }
                } else {
                    null
                },
        )
    }
    pendingDownloadItem?.let { target ->
        JellyfinDownloadFormatDialog(
            title = target.title,
            sizeBytes = target.sizeBytes,
            runtimeMs = target.runtimeMs,
            onSelectFormat = { format -> jfDownloadsVm?.enqueueDownload(target, format) },
            onDismiss = callbacks.onDismissDownload,
        )
    }
}

private fun buildMediaStageGridParams(
    navState: ConsoleNavState,
    ui: MediaStageCollectedState,
    gridColumns: Int,
    filterEditingFieldKey: String?,
    hasModalOpen: Boolean,
    scrollStates: Pair<LazyListState, LazyGridState>,
    deps: HostDeps,
    prefs: dev.odindeck.launcher.data.theme.LauncherPreferences,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateFilterEditing: (String?) -> Unit,
    onOpenDetails: (dev.odindeck.launcher.ui.jellyfin.UnifiedMediaItem) -> Unit,
    isInlineFilterVisible: Boolean = false,
    inlineFilter: InlineFilterCallbacks = InlineFilterCallbacks(),
): MediaStageGridParams =
    MediaStageGridParams(
        navState = navState,
        connectionState = ui.connectionState,
        libraryState = ui.libraryState,
        filterState = ui.filterState,
        jfDownloadsState = ui.downloadsState,
        gridColumns = gridColumns,
        filterEditingFieldKey = filterEditingFieldKey,
        hasModalOpen = hasModalOpen,
        discoverListState = scrollStates.first,
        mediaGridState = scrollStates.second,
        jellyfinVm = deps.jellyfinViewModel,
        jfDownloadsVm = deps.jellyfinDownloadsViewModel,
        onUpdateNav = onUpdateNav,
        onUpdateFilterEditing = onUpdateFilterEditing,
        onSelectUnified = { u ->
            dispatchMediaPrimarySelect(
                u,
                prefs.jellyfinUseExternalPlayer,
                deps.jellyfinViewModel,
                deps.jellyfinDownloadsViewModel,
                deps.onLaunchIntent,
                onOpenDetails,
            )
        },
        onOpenUnifiedDetails = onOpenDetails,
        onFocusUnifiedItem = { u -> deps.jellyfinViewModel?.focusedMediaItem?.value = u },
        isInlineFilterVisible = isInlineFilterVisible,
        inlineFilter = inlineFilter,
        isJellyfinEnabled = dev.odindeck.launcher.core.plugin.PluginId.JELLYFIN in prefs.enabledPluginIds,
    )

private fun dispatchMediaPrimarySelect(
    unified: dev.odindeck.launcher.ui.jellyfin.UnifiedMediaItem,
    useExternalPlayer: Boolean,
    jellyfinVm: dev.odindeck.launcher.ui.jellyfin.JellyfinViewModel?,
    jfDownloadsVm: dev.odindeck.launcher.ui.jellyfin.JellyfinDownloadsViewModel?,
    onLaunchIntent: (android.content.Intent) -> Unit,
    onOpenDetails: (dev.odindeck.launcher.ui.jellyfin.UnifiedMediaItem) -> Unit,
) {
    when {
        jellyfinVm != null ->
            jellyfinVm.playMediaImmediately(
                unified = unified,
                useExternalPlayer = useExternalPlayer,
                onLaunchIntent = onLaunchIntent,
                onPlayLocal = jfDownloadsVm?.let { dl -> { video -> dl.playLocalVideo(video) } },
                onFallbackOpenDetails = onOpenDetails,
            )
        unified.isLocal && unified.localFile != null && jfDownloadsVm != null ->
            jfDownloadsVm.playLocalVideo(unified.localFile)
        else -> onOpenDetails(unified)
    }
}

@Composable
private fun PendingMediaDetailSyncEffect(
    jellyfinVm: dev.odindeck.launcher.ui.jellyfin.JellyfinViewModel?,
    onOpenUnified: (dev.odindeck.launcher.ui.jellyfin.UnifiedMediaItem) -> Unit,
) {
    val pendingDetailUnified by
        jellyfinVm?.pendingDetailUnifiedItem?.collectAsStateWithLifecycle()
            ?: remember { mutableStateOf(null) }
    LaunchedEffect(pendingDetailUnified) {
        pendingDetailUnified?.let { pending ->
            onOpenUnified(pending)
            if (pending.isStreaming) jellyfinVm?.selectMediaItem(pending.item)
            jellyfinVm?.pendingDetailUnifiedItem?.value = null
        }
    }
    DisposableEffect(jellyfinVm) {
        onDispose { jellyfinVm?.focusedMediaItem?.value = null }
    }
}

@Composable
private fun rememberMediaScrollStates(): Pair<LazyListState, LazyGridState> = rememberLazyListState() to rememberLazyGridState()

@Composable
private fun MediaDetailOpenSyncEffect(
    hasMediaDetailOpen: Boolean,
    isDetailActive: Boolean,
    hasSelectedUnified: Boolean,
    onClearUnified: () -> Unit,
    onMediaDetailOpenChanged: (Boolean) -> Unit,
) {
    var wasDetailModalOpen by remember { mutableStateOf(false) }
    LaunchedEffect(hasMediaDetailOpen) {
        if (wasDetailModalOpen && !hasMediaDetailOpen && hasSelectedUnified) {
            onClearUnified()
        }
        wasDetailModalOpen = hasMediaDetailOpen
    }
    LaunchedEffect(isDetailActive) { onMediaDetailOpenChanged(isDetailActive) }
    DisposableEffect(Unit) { onDispose { onMediaDetailOpenChanged(false) } }
}

@Composable
private fun CompanionMediaSyncEffect(
    sessionBus: dev.odindeck.launcher.core.display.CompanionSessionBus,
    activeDetailItem: dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem?,
    selectedUnifiedItem: dev.odindeck.launcher.ui.jellyfin.UnifiedMediaItem?,
    focusedEpisode: dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem?,
) {
    LaunchedEffect(activeDetailItem, selectedUnifiedItem, focusedEpisode) {
        val state =
            activeDetailItem?.let { item ->
                CompanionMediaInspectorState(
                    item = item,
                    isStreaming = selectedUnifiedItem?.isStreaming ?: true,
                    isLocal = selectedUnifiedItem?.isLocal ?: false,
                    focusedEpisode = focusedEpisode,
                )
            }
        sessionBus.updateFocusedMedia(state)
    }
    DisposableEffect(sessionBus) {
        onDispose { sessionBus.updateFocusedMedia(null) }
    }
}

@Composable
private fun MediaDetailDialogSyncEffect(
    hasMediaDetailDialogOpen: Boolean,
    isAnyDetailDialogOpen: Boolean,
    onDismissDownload: () -> Unit,
    onRequestDismissDelete: () -> Unit,
    onMediaDetailDialogOpenChanged: (Boolean) -> Unit,
) {
    var wasDialogOpen by remember { mutableStateOf(false) }
    LaunchedEffect(hasMediaDetailDialogOpen) {
        if (wasDialogOpen && !hasMediaDetailDialogOpen && isAnyDetailDialogOpen) {
            onDismissDownload()
            onRequestDismissDelete()
        }
        wasDialogOpen = hasMediaDetailDialogOpen
    }
    LaunchedEffect(isAnyDetailDialogOpen) { onMediaDetailDialogOpenChanged(isAnyDetailDialogOpen) }
    DisposableEffect(Unit) { onDispose { onMediaDetailDialogOpenChanged(false) } }
}
