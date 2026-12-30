package dev.odindeck.launcher.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.odindeck.launcher.MainActivity
import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.plugin.PluginHudBadgeId
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.input.ConsoleFeedbackManager
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.SystemBackAction
import dev.odindeck.launcher.ui.input.resolveSystemBackAction
import dev.odindeck.launcher.ui.input.shouldTriggerOverlayFocusRecovery
import dev.odindeck.launcher.ui.input.shouldTriggerStageFocusRecovery
import dev.odindeck.launcher.ui.settings.SettingsFocusReducer
import dev.odindeck.launcher.ui.settings.SettingsFocusState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

@Composable
internal fun rememberActiveConsoleSlug(
    navState: ConsoleNavState,
    focusedPlatform: PlatformItem?,
    deps: HostDeps,
): String? {
    var lastConsoleSlug by remember { mutableStateOf<String?>(null) }
    val slug: String? =
        when (val dest = navState.currentDestination) {
            is TabDestination.GameDetail ->
                remember(dest.gameId) { deps.launcherViewModel.observeGamePlatformSlug(dest.gameId) }
                    .collectAsStateWithLifecycle(initialValue = null)
                    .value
            is TabDestination.SystemCatalog ->
                remember(dest.platformId) {
                    deps.launcherViewModel.platforms
                        .map { PlatformCanonicalizer.resolveCanonicalSlugForPlatformId(dest.platformId, it) }
                        .distinctUntilChanged()
                }.collectAsStateWithLifecycle(initialValue = null).value
            TabDestination.StatsDashboard,
            TabDestination.BiosBrowser,
            TabDestination.GpuDriverManager,
            -> null
            is TabDestination.Root -> {
                val focusedGameSlug by
                    remember(deps.launcherViewModel) {
                        deps.launcherViewModel.focusedGame
                            .map { it?.platformSlug }
                            .distinctUntilChanged()
                    }.collectAsStateWithLifecycle(initialValue = null)
                focusedPlatform?.let { it.fsSlug.ifBlank { it.slug } } ?: focusedGameSlug
            }
        }
    return (slug?.takeIf(String::isNotBlank)?.let(PlatformCanonicalizer::canonicalSlug) ?: lastConsoleSlug)
        .also { if (it != null) lastConsoleSlug = it }
}

@Composable
internal fun rememberHostCallbacks(
    deps: HostDeps,
    inputs: HostCallbackInputs,
    setters: HostStateSetters,
): HostSideEffectCallbacks {
    val feedback = deps.launcherViewModel.companionRuntime.feedbackManager
    val xrSession = deps.launcherViewModel.companionRuntime.xrSession
    val rootView = LocalView.current
    val latest = rememberUpdatedState(inputs)
    val applyNav: (ConsoleNavState) -> Unit =
        remember(deps) {
            { updated ->
                val cur = latest.value
                if (updated.isSettingsOpen && !cur.navState.isSettingsOpen) {
                    val category = resolveSettingsCategoryForSection(updated.settingsSection)
                    setters.onModalChanged(HostNavCoordinator.toggleSettingsDrawerModal(cur.modalState, category))
                    return@remember
                }
                if (updated.activeTab != cur.navState.activeTab) deps.launcherViewModel.updateFocusedGame(null)
                if (updated.screenKey != cur.navState.screenKey || updated.activeTab != cur.navState.activeTab) {
                    setters.onInlineFilterVisibleChanged(false)
                    setters.onInlineFilterFocusedChanged(false)
                }
                val subTabChanged =
                    updated.mediaSubTab != cur.navState.mediaSubTab ||
                        updated.discoverSubTab != cur.navState.discoverSubTab ||
                        updated.downloadsSubTab != cur.navState.downloadsSubTab ||
                        updated.xrHomeCategory != cur.navState.xrHomeCategory
                val shouldClearFilterEdit =
                    updated.screenKey != cur.navState.screenKey ||
                        subTabChanged ||
                        (cur.navState.showFilterBar && !updated.showFilterBar) ||
                        (cur.navState.inlineFilterExpanded && !updated.inlineFilterExpanded)
                if (shouldClearFilterEdit) {
                    cur.consoleOskController?.close()
                    setters.onFilterEditingChanged(null)
                }
                setters.onTransformSettingsFocus { currentFocus ->
                    HostNavCoordinator.syncSettingsFocus(cur.navState, updated, currentFocus)
                }
                setters.onNavChanged(updated)
            }
        }
    val performBack: () -> Unit =
        remember(deps, feedback, rootView) {
            { performHostBack(latest.value, deps, xrSession, setters, applyNav, feedback, rootView) }
        }
    val recenterXrAnchor: () -> Unit =
        remember(deps, xrSession, feedback, rootView, setters) {
            {
                if (HostNavCoordinator.recenterXrAnchorIfAnchored(deps, xrSession)) {
                    val p = latest.value.prefs
                    feedback.onXrRecenter(rootView, p.hapticsEnabled, p.sfxEnabled)
                    setters.onXrRecentered()
                }
            }
        }
    val onResetSettings = remember { { setters.onSettingsFocusChanged(SettingsFocusReducer.initial()) } }
    val dispatchGamepadAction =
        rememberGamepadActionDispatcher(deps, latest, applyNav, setters.onModalChanged, onResetSettings, performBack, recenterXrAnchor)
    val onTabFeedback: () -> Unit =
        remember(feedback, rootView) {
            { feedback.onTabSwitch(rootView, latest.value.prefs.hapticsEnabled, latest.value.prefs.sfxEnabled) }
        }
    val onExitSettings: () -> Unit =
        remember(applyNav, feedback, rootView) {
            {
                val cur = latest.value
                onResetSettings()
                feedback.onBack(rootView, cur.prefs.hapticsEnabled, cur.prefs.sfxEnabled)
                applyNav(ConsoleNavReducer.onBack(cur.navState, hasModalOpen = false).state)
            }
        }
    return remember(applyNav, performBack, recenterXrAnchor, dispatchGamepadAction, onTabFeedback, onExitSettings) {
        HostSideEffectCallbacks(
            setters.onClearPcStreamLaunch,
            applyNav,
            setters.onModalChanged,
            onResetSettings,
            performBack,
            setters.onRecoverStageFocus,
            setters.onRecoverOverlayFocus,
            recenterXrAnchor,
            dispatchGamepadAction,
            onTabFeedback,
            onExitSettings,
        )
    }
}

private fun performHostBack(
    cur: HostCallbackInputs,
    deps: HostDeps,
    xrSession: dev.odindeck.launcher.core.display.XrSessionController,
    setters: HostStateSetters,
    applyNav: (ConsoleNavState) -> Unit,
    feedback: ConsoleFeedbackManager,
    rootView: android.view.View,
) {
    if (cur.consoleOskController?.dismissActive() == true) {
        feedback.onBack(rootView, cur.prefs.hapticsEnabled, cur.prefs.sfxEnabled)
        return
    }
    if (cur.inTreeDialogController?.dismissTop() == true) {
        feedback.onBack(rootView, cur.prefs.hapticsEnabled, cur.prefs.sfxEnabled)
        return
    }
    val hasLiveMediaDetail = hasOpenMediaOrDiscoverDetail(deps)
    val effectiveModal =
        if (hasLiveMediaDetail && !cur.modalState.hasMediaDetailOpen) {
            cur.modalState.copy(hasMediaDetailOpen = true)
        } else {
            cur.modalState
        }
    val dismiss = {
        val overlay =
            HostNavCoordinator.dismissTopOverlay(
                cur.shellState.activeConflict,
                xrSession.pendingGame.value,
                xrSession::clearPrompt,
                effectiveModal,
            )
        if (HostNavCoordinator.shouldClearMediaDetailOnDismiss(effectiveModal, overlay)) {
            deps.jellyfinViewModel?.selectMediaItem(null)
            deps.seerrViewModel?.dismissDetail()
        }
        setters.onModalChanged(overlay)
    }
    val backFx = { feedback.onBack(rootView, cur.prefs.hapticsEnabled, cur.prefs.sfxEnabled) }
    HostNavCoordinator.dispatchBack(
        cur.shellState.copy(modalState = effectiveModal),
        { setters.onFilterEditingChanged(null) },
        setters.onSettingsFocusChanged,
        dismiss,
        applyNav,
        backFx,
    )
}

@Composable
private fun rememberGamepadActionDispatcher(
    deps: HostDeps,
    latest: State<HostCallbackInputs>,
    applyNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
    onResetSettingsFocus: () -> Unit,
    onBack: () -> Unit,
    recenterXrAnchor: () -> Unit,
): (GamepadAction) -> Unit {
    val feedback = deps.launcherViewModel.companionRuntime.feedbackManager
    val rootView = LocalView.current
    return remember(deps, applyNav, onBack, recenterXrAnchor, feedback, rootView) {
        { action ->
            val cur = latest.value
            if (cur.consoleOskController?.isOpen == true) return@remember
            val focus =
                HostFocusState(
                    focusedGame = deps.launcherViewModel.focusedGame.value,
                    focusedPlatform = cur.focusedPlatform,
                    focusedApp = cur.focusedApp,
                    focusedMedia = deps.jellyfinViewModel?.focusedMediaItem?.value,
                )
            val tabs = resolveDispatcherVisibleTabs(cur, deps)
            val sections = PluginRegistry.visibleSettingsSections(cur.prefs.enabledPluginIds)
            val xr = deps.launcherViewModel.companionRuntime.sessionBus.state.value.xrState
            val isXrAnchorActive = xr?.isConnected == true && xr.threeDofMode == dev.odindeck.plugin.Xr3DofMode.ANCHOR
            val hasInTreeDialog = cur.inTreeDialogController?.hasOpenDialog == true
            val tabFx = { feedback.onTabSwitch(rootView, cur.prefs.hapticsEnabled, cur.prefs.sfxEnabled) }
            val confirmFx = { feedback.onConfirm(rootView, cur.prefs.hapticsEnabled, cur.prefs.sfxEnabled) }
            HostNavCoordinator.handleGlobalGamepadAction(
                action,
                cur.shellState.navState,
                focus,
                cur.shellState.modalState,
                tabs,
                sections,
                applyNav,
                onUpdateModal,
                onResetSettingsFocus,
                onBack,
                tabFx,
                confirmFx,
                recenterXrAnchor,
                onMediaPrevTrack = {
                    deps.launcherViewModel.companionRuntime.mediaController
                        .skipToPrevious()
                },
                onMediaNextTrack = {
                    deps.launcherViewModel.companionRuntime.mediaController
                        .skipToNext()
                },
                onOpenGameDetails = { g ->
                    applyNav(ConsoleNavReducer.openGameDetail(cur.shellState.navState, g.id))
                },
                onOpenMediaDetails = { unified ->
                    deps.jellyfinViewModel?.pendingDetailUnifiedItem?.value = unified
                    if (unified.isStreaming) deps.jellyfinViewModel?.selectMediaItem(unified.item)
                    if (cur.shellState.navState.currentDestination != TabDestination.Root(ConsoleTab.MEDIA)) {
                        applyNav(ConsoleNavReducer.selectTab(cur.shellState.navState, ConsoleTab.MEDIA))
                    }
                },
                onSkipOnboarding = {
                    deps.settingsViewModel.updatePreferences { it.copy(onboardingCompleted = true) }
                    applyNav(
                        ConsoleNavReducer.finishOnboarding(
                            cur.shellState.navState,
                            cur.prefs.defaultStartupTab,
                            tabs,
                        ),
                    )
                },
                isXrAnchorActive = isXrAnchorActive,
                hasInTreeDialog = hasInTreeDialog,
                subTabContext = cur.shellState.subTabContext,
                isInlineFilterVisible = cur.shellState.isInlineFilterVisible,
            )
        }
    }
}

private fun resolveDispatcherVisibleTabs(
    cur: HostCallbackInputs,
    deps: HostDeps,
): List<ConsoleTab> {
    val baseTabs =
        PluginRegistry.visibleTabs(
            enabledPluginIds = cur.prefs.enabledPluginIds,
            hasLocalMedia =
                deps.jellyfinDownloadsViewModel
                    ?.uiState
                    ?.value
                    ?.localVideos
                    ?.isNotEmpty() == true,
            hasSeerrConfigured =
                deps.seerrViewModel
                    ?.uiState
                    ?.value
                    ?.isConfigured == true,
            hasRedumpConfigured =
                deps.redumpImporterViewModel
                    ?.uiState
                    ?.value
                    ?.isConfigured == true,
        )
    val hasSeerr =
        deps.seerrViewModel
            ?.uiState
            ?.value
            ?.isConfigured == true
    val hasRedump =
        deps.redumpImporterViewModel
            ?.uiState
            ?.value
            ?.isConfigured == true
    return dev.odindeck.launcher.core.config.StreamingOnlyPolicy.filterTabs(
        baseTabs = baseTabs,
        streamingOnlyActive = cur.shellState.streamingOnlyActive,
        hasJellyfinDownloads = cur.shellState.hasJellyfinDownloads,
        hasSeerrActive = PluginRegistry.isSeerrActive(cur.prefs.enabledPluginIds, hasSeerr),
        hasRedumpActive = PluginRegistry.isRedumpActive(cur.prefs.enabledPluginIds, hasRedump),
    )
}

@Composable
internal fun collectShellUiState(
    navState: ConsoleNavState,
    prefs: LauncherPreferences,
    modalState: HostModalState,
    settingsFocusState: SettingsFocusState,
    filterEditingFieldKey: String?,
    deps: HostDeps,
    spatial3dActive: Boolean = false,
    isInlineFilterVisible: Boolean = false,
    isInlineFilterFocused: Boolean = false,
    isOskOpen: Boolean = false,
): ShellUiState {
    val isSyncing by deps.launcherViewModel.isSyncing.collectAsStateWithLifecycle()
    val activeDownloadCount by deps.launcherViewModel.activeDownloadCount.collectAsStateWithLifecycle()
    val hasDownloadTasks by
        remember(deps.launcherViewModel) {
            deps.launcherViewModel.downloads
                .map { it.isNotEmpty() }
                .distinctUntilChanged()
        }.collectAsStateWithLifecycle(initialValue = false)
    val launcherBanner by deps.launcherViewModel.statusBanner.collectAsStateWithLifecycle()
    val settingsBanner by deps.settingsViewModel.statusBanner.collectAsStateWithLifecycle()
    val (isRedumpConfigured, canViewTrash, redumpBanner) = collectRedumpShellSignals(deps)
    val (isSeerrConfigured, seerrBanner) = collectSeerrShellSignals(deps)
    ConnectionTestBannerEffects(deps)
    val localMediaPresence = collectLocalMediaPresence(deps)
    val (hasJellyfinDownloads, isJellyfinConnected, isXrAnchorActive) = collectShellConnectivityFlags(deps)
    val activeConflict by deps.launcherViewModel.activeSaveConflict.collectAsStateWithLifecycle()
    val tailscaleStatus by deps.settingsViewModel.tailscaleStatus.collectAsStateWithLifecycle()
    val freeStorageBytes by deps.launcherViewModel.freeStorageBytes.collectAsStateWithLifecycle()
    val subTabContext =
        rememberSubTabCycleContext(
            prefs = prefs,
            isSeerrConfigured = isSeerrConfigured,
            isRedumpConfigured = isRedumpConfigured,
            canViewTrash = canViewTrash,
            isJellyfinConnected = isJellyfinConnected,
            hasJellyfinDownloads = hasJellyfinDownloads,
            localMediaPresence = localMediaPresence,
            spatial3dActive = spatial3dActive,
        )
    val streamingOnlyActive = rememberStreamingOnlyActive(prefs, deps)
    val adaptiveGridColumns = rememberAdaptiveGridColumns(prefs.gridColumns)
    val hasJellyfinDownloadsResolved =
        dev.odindeck.launcher.core.plugin.PluginId.JELLYFIN in prefs.enabledPluginIds &&
            (hasJellyfinDownloads || prefs.hasAnyJellyfinLocalFolder())
    val isSeerrActive = PluginRegistry.isSeerrActive(prefs.enabledPluginIds, isSeerrConfigured)
    val isRedumpActive = PluginRegistry.isRedumpActive(prefs.enabledPluginIds, isRedumpConfigured)
    val filteredVisibleTabs =
        rememberFilteredVisibleTabs(
            prefs = prefs,
            hasLocalMedia = localMediaPresence.hasAny,
            isSeerrConfigured = isSeerrConfigured,
            isRedumpConfigured = isRedumpConfigured,
            streamingOnlyActive = streamingOnlyActive,
            hasJellyfinDownloads = hasJellyfinDownloadsResolved,
            isSeerrActive = isSeerrActive,
            isRedumpActive = isRedumpActive,
        )
    val activeBanner =
        selectLatestBanner(selectLatestBanner(selectLatestBanner(launcherBanner, settingsBanner), redumpBanner), seerrBanner)
    val showTailscaleBadge =
        remember(prefs.enabledPluginIds) {
            PluginRegistry.isHudBadgeEnabled(PluginHudBadgeId.TAILSCALE_ACTIVE, prefs.enabledPluginIds)
        }
    return ShellUiState(
        navState = navState,
        isSyncing = isSyncing,
        activeDownloadCount = activeDownloadCount,
        swapNintendoButtons = prefs.swapNintendoButtons,
        activeBanner = activeBanner,
        activeConflict = activeConflict,
        modalState = modalState,
        settingsFocusState = settingsFocusState,
        filterEditingFieldKey = filterEditingFieldKey,
        tailscaleConnected = tailscaleStatus.isConnected,
        visibleTabs = filteredVisibleTabs,
        showTailscaleBadge = showTailscaleBadge,
        freeStorageBytes = freeStorageBytes,
        effectiveGridColumns = adaptiveGridColumns,
        hasDownloadTasks = hasDownloadTasks,
        isRedumpImporterConfigured = isRedumpActive || isSeerrActive,
        hasJellyfinDownloads = hasJellyfinDownloadsResolved,
        isXrAnchorActive = isXrAnchorActive,
        subTabContext = subTabContext,
        isInlineFilterVisible = if (spatial3dActive) false else isInlineFilterVisible,
        isInlineFilterFocused = if (spatial3dActive) false else isInlineFilterFocused,
        isOskOpen = isOskOpen,
        streamingOnlyActive = streamingOnlyActive,
    )
}

@Composable
private fun rememberStreamingOnlyActive(
    prefs: LauncherPreferences,
    deps: HostDeps,
): Boolean {
    val context = androidx.compose.ui.platform.LocalContext.current
    val mode by
        dev.odindeck.launcher.core.config.StreamingOnlyModeStore
            .mode
            .collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(context) {
        dev.odindeck.launcher.core.config.StreamingOnlyModeStore
            .ensureLoaded(context)
    }
    val rommState by deps.settingsViewModel.rommConnectionState.collectAsStateWithLifecycle()
    val hasRomSources by deps.launcherViewModel.hasRomSources.collectAsStateWithLifecycle()
    val hasRommConfigured = rommState.baseUrl.isNotBlank() || rommState.isConnected
    val hasLocalRoms = !prefs.baseRomTreeUri.isNullOrBlank() || hasRomSources == true
    val hasEmulatorsConfigured = dev.odindeck.launcher.core.plugin.PluginId.ROMM in prefs.enabledPluginIds && hasRommConfigured
    return dev.odindeck.launcher.core.config.StreamingOnlyPolicy.isStreamingOnlyActive(
        mode = mode,
        hasRommConfigured = hasRommConfigured,
        hasLocalRoms = hasLocalRoms,
        hasEmulatorsConfigured = hasEmulatorsConfigured,
        sourcesLoaded = hasRomSources != null,
    )
}

@Composable
private fun rememberFilteredVisibleTabs(
    prefs: LauncherPreferences,
    hasLocalMedia: Boolean,
    isSeerrConfigured: Boolean,
    isRedumpConfigured: Boolean,
    streamingOnlyActive: Boolean,
    hasJellyfinDownloads: Boolean,
    isSeerrActive: Boolean,
    isRedumpActive: Boolean,
): List<ConsoleTab> {
    val baseTabs = rememberVisibleTabsForShell(prefs, hasLocalMedia, isSeerrConfigured, isRedumpConfigured)
    return remember(baseTabs, streamingOnlyActive, hasJellyfinDownloads, isSeerrActive, isRedumpActive) {
        dev.odindeck.launcher.core.config.StreamingOnlyPolicy.filterTabs(
            baseTabs = baseTabs,
            streamingOnlyActive = streamingOnlyActive,
            hasJellyfinDownloads = hasJellyfinDownloads,
            hasSeerrActive = isSeerrActive,
            hasRedumpActive = isRedumpActive,
        )
    }
}

@Composable
private fun rememberAdaptiveGridColumns(preferredColumns: Int): Int {
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    return dev.odindeck.launcher.ui.components.resolveAdaptiveGridColumns(
        screenWidthDp = config.screenWidthDp,
        isLandscape = config.screenWidthDp >= config.screenHeightDp,
        preferredColumns = preferredColumns,
    )
}

private data class LocalMediaPresence(
    val hasMovies: Boolean = false,
    val hasTvShows: Boolean = false,
) {
    val hasAny: Boolean get() = hasMovies || hasTvShows
}

@Composable
private fun collectLocalMediaPresence(deps: HostDeps): LocalMediaPresence {
    val presence by
        remember(deps.jellyfinDownloadsViewModel) {
            deps.jellyfinDownloadsViewModel
                ?.uiState
                ?.map { state ->
                    val hasMovies =
                        state.localVideos.any {
                            val type =
                                dev.odindeck.launcher.ui.jellyfin
                                    .classifyLocalVideo(it)
                            type != dev.odindeck.launcher.data.jellyfin.JellyfinMediaType.EPISODE
                        }
                    val hasTvShows =
                        state.localVideos.any {
                            val type =
                                dev.odindeck.launcher.ui.jellyfin
                                    .classifyLocalVideo(it)
                            type == dev.odindeck.launcher.data.jellyfin.JellyfinMediaType.EPISODE
                        }
                    LocalMediaPresence(hasMovies = hasMovies, hasTvShows = hasTvShows)
                }?.distinctUntilChanged()
        }?.collectAsStateWithLifecycle(initialValue = LocalMediaPresence()) ?: remember { mutableStateOf(LocalMediaPresence()) }
    return presence
}

@Composable
private fun rememberVisibleTabsForShell(
    prefs: LauncherPreferences,
    hasDetectedLocalMedia: Boolean,
    isSeerrConfigured: Boolean,
    isRedumpConfigured: Boolean,
): List<ConsoleTab> =
    remember(
        prefs.enabledPluginIds,
        hasDetectedLocalMedia,
        isSeerrConfigured,
        isRedumpConfigured,
    ) {
        PluginRegistry.visibleTabs(
            enabledPluginIds = prefs.enabledPluginIds,
            hasLocalMedia = hasDetectedLocalMedia,
            hasSeerrConfigured = isSeerrConfigured,
            hasRedumpConfigured = isRedumpConfigured,
        )
    }

@Composable
private fun rememberSubTabCycleContext(
    prefs: LauncherPreferences,
    isSeerrConfigured: Boolean,
    isRedumpConfigured: Boolean,
    canViewTrash: Boolean,
    isJellyfinConnected: Boolean,
    hasJellyfinDownloads: Boolean,
    localMediaPresence: LocalMediaPresence,
    spatial3dActive: Boolean,
): SubTabCycleContext {
    val isSeerrActive = PluginRegistry.isSeerrActive(prefs.enabledPluginIds, isSeerrConfigured)
    val isRedumpActive = PluginRegistry.isRedumpActive(prefs.enabledPluginIds, isRedumpConfigured)
    val visibleDiscoverSubTabs =
        remember(isSeerrActive, isRedumpActive) {
            dev.odindeck.launcher.ui.discover
                .resolveVisibleDiscoverSubTabs(isSeerrActive, isRedumpActive)
        }
    val isRommEnabled = dev.odindeck.launcher.core.plugin.PluginId.ROMM in prefs.enabledPluginIds
    val isJellyfinEnabled = dev.odindeck.launcher.core.plugin.PluginId.JELLYFIN in prefs.enabledPluginIds
    val visibleDownloadsSubTabs =
        remember(isRedumpActive, isSeerrActive, isRommEnabled, isJellyfinEnabled, canViewTrash) {
            dev.odindeck.launcher.ui.downloads.resolveVisibleDownloadsSubTabs(
                isRedumpActive = isRedumpActive,
                isSeerrActive = isSeerrActive,
                isRommEnabled = isRommEnabled,
                isJellyfinEnabled = isJellyfinEnabled,
                canViewTrash = canViewTrash,
            )
        }
    val visibleMediaSubTabs =
        remember(isJellyfinEnabled, localMediaPresence) {
            dev.odindeck.launcher.ui.jellyfin.resolveVisibleMediaSubTabs(
                isJellyfinEnabled = isJellyfinEnabled,
                hasLocalMovies = localMediaPresence.hasMovies,
                hasLocalTvShows = localMediaPresence.hasTvShows,
            )
        }
    val hasMediaAccess =
        localMediaPresence.hasAny ||
            (isJellyfinEnabled && (isJellyfinConnected || hasJellyfinDownloads || prefs.hasAnyJellyfinLocalFolder()))
    return remember(spatial3dActive, visibleDiscoverSubTabs, visibleDownloadsSubTabs, visibleMediaSubTabs, hasMediaAccess) {
        SubTabCycleContext(
            spatial3dActive = spatial3dActive,
            visibleDiscoverSubTabs = visibleDiscoverSubTabs,
            visibleDownloadsSubTabs = visibleDownloadsSubTabs,
            visibleMediaSubTabs = visibleMediaSubTabs,
            hasMediaAccess = hasMediaAccess,
        )
    }
}

@Composable
internal fun OdinDeckSideEffects(
    deps: HostDeps,
    shellState: ShellUiState,
    lastLaunchWasPcStream: Boolean,
    streams: HostEventStreams,
    mainStageHasFocus: Boolean,
    prefs: LauncherPreferences,
    feedback: ConsoleFeedbackManager,
    callbacks: HostSideEffectCallbacks,
) {
    val rootView = LocalView.current
    val context = LocalContext.current
    val latestShellState by rememberUpdatedState(shellState)
    val latestLastLaunchWasPcStream by rememberUpdatedState(lastLaunchWasPcStream)
    val latestMainStageHasFocus by rememberUpdatedState(mainStageHasFocus)
    val latestPrefs by rememberUpdatedState(prefs)
    val latestCallbacks by rememberUpdatedState(callbacks)
    val sessionBus = deps.launcherViewModel.companionRuntime.sessionBus
    BackHandler(enabled = !shellState.navState.showOnboarding) {
        when (resolveSystemBackAction()) {
            SystemBackAction.NAVIGATE_BACK -> latestCallbacks.onBack()
        }
    }
    LaunchedEffect(streams.focusRecoveryEvents, sessionBus) {
        val tabChanges =
            sessionBus.state
                .map { it.activeCardIndex }
                .distinctUntilChanged()
                .map { Unit }
        merge(streams.focusRecoveryEvents, tabChanges).collect {
            if (latestShellState.isOskOpen) return@collect
            val inGameExternal = sessionBus.state.value.isInGameOnExternalDisplay
            val hasModal = latestShellState.modalState.hasAnyOpen
            val hasFilterBar = latestShellState.navState.showFilterBar
            val hasDetailSheet = hasOpenMediaOrDiscoverDetail(deps)
            val hasTopOverlay = hasModal || hasFilterBar || hasDetailSheet
            if (shouldTriggerStageFocusRecovery(hasTopOverlay, latestMainStageHasFocus, inGameExternal)) {
                latestCallbacks.onRecoverStageFocus()
            } else if (shouldTriggerOverlayFocusRecovery(hasModal, inGameExternal, hasFilterBar, hasDetailSheet)) {
                latestCallbacks.onRecoverOverlayFocus()
            }
        }
    }
    LaunchedEffect(deps.launcherViewModel.companionEffects) {
        deps.launcherViewModel.companionEffects.collect { effect ->
            when (effect) {
                is CompanionHostEffect.LaunchIntent -> deps.onLaunchIntent(effect.intent)
                CompanionHostEffect.ReturnToLauncher -> {
                    val flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    runCatching { context.startActivity(Intent(context, MainActivity::class.java).addFlags(flags)) }
                }
            }
        }
    }
    LaunchedEffect(shellState.activeBanner?.id) {
        val banner = shellState.activeBanner ?: return@LaunchedEffect
        if (banner.isError) feedback.onError(rootView, latestPrefs.hapticsEnabled, latestPrefs.sfxEnabled)
        delay(if (banner.isError) ERROR_BANNER_MS else INFO_BANNER_MS)
        clearAllHostBanners(deps)
    }
    JellyfinPendingSyncEffect(deps)
    LaunchedEffect(streams.resumeEvents) {
        streams.resumeEvents.collect { nowMs ->
            deps.streamingServicesViewModel.refresh()
            flushJellyfinSyncIfConnected(deps)
            if (latestLastLaunchWasPcStream) {
                latestCallbacks.onClearPcStreamLaunch()
                deps.launcherViewModel.triggerUsbAnywhereUndoIfNeeded()
            }
            deps.launcherViewModel.onAppResumedFromGame(
                nowMs,
                latestPrefs.allowRootSaves,
                latestPrefs.allowShizukuSaves,
                latestPrefs.raHardcoreGuard,
            )
        }
    }
    LaunchedEffect(streams.gamepadActions) {
        streams.gamepadActions.collect { latestCallbacks.onGamepadAction(it) }
    }
}

@Composable
private fun JellyfinPendingSyncEffect(deps: HostDeps) {
    LaunchedEffect(deps.jellyfinViewModel, deps.jellyfinDownloadsViewModel) {
        val jfVm = deps.jellyfinViewModel ?: return@LaunchedEffect
        val dlVm = deps.jellyfinDownloadsViewModel ?: return@LaunchedEffect
        jfVm.connectionState
            .map { it.isConnected }
            .distinctUntilChanged()
            .collect { connected ->
                if (connected) {
                    dlVm.flushPendingSyncToServer()
                }
            }
    }
}

internal fun clearAllHostBanners(deps: HostDeps) {
    deps.launcherViewModel.postBanner(null)
    deps.settingsViewModel.emitBanner(null)
    deps.redumpImporterViewModel?.clearActionBanner()
    deps.seerrViewModel?.clearActionBanner()
}

private fun hasOpenMediaOrDiscoverDetail(deps: HostDeps): Boolean {
    val hasJellyfin = deps.jellyfinViewModel?.selectedMediaItem?.value != null
    val hasSeerr =
        deps.seerrViewModel
            ?.uiState
            ?.value
            ?.selectedDetail != null
    return hasJellyfin || hasSeerr
}

private fun flushJellyfinSyncIfConnected(deps: HostDeps) {
    val isConnected =
        deps.jellyfinViewModel
            ?.connectionState
            ?.value
            ?.isConnected == true
    if (isConnected) {
        deps.jellyfinDownloadsViewModel?.flushPendingSyncToServer()
    }
}

@Composable
private fun collectRedumpShellSignals(deps: HostDeps): Triple<Boolean, Boolean, StatusBanner?> {
    val access by
        remember(deps.redumpImporterViewModel) {
            deps.redumpImporterViewModel
                ?.uiState
                ?.map { it.isConfigured to it.permissions.canViewTrash }
                ?.distinctUntilChanged()
        }?.collectAsStateWithLifecycle(initialValue = false to false) ?: remember { mutableStateOf(false to false) }
    val banner by
        remember(deps.redumpImporterViewModel) {
            deps.redumpImporterViewModel
                ?.uiState
                ?.map { st ->
                    when {
                        !st.actionError.isNullOrBlank() ->
                            StatusBanner(id = System.nanoTime(), message = st.actionError, isError = true)
                        !st.actionMessage.isNullOrBlank() ->
                            StatusBanner(id = System.nanoTime(), message = st.actionMessage, isError = false)
                        else -> null
                    }
                }?.distinctUntilChanged { old, new -> old?.message == new?.message && old?.isError == new?.isError }
        }?.collectAsStateWithLifecycle(initialValue = null) ?: remember { mutableStateOf<StatusBanner?>(null) }
    return Triple(access.first, access.second, banner)
}

@Composable
private fun collectSeerrShellSignals(deps: HostDeps): Pair<Boolean, StatusBanner?> {
    val isConfigured by
        remember(deps.seerrViewModel) {
            deps.seerrViewModel
                ?.uiState
                ?.map { it.isConfigured }
                ?.distinctUntilChanged()
        }?.collectAsStateWithLifecycle(initialValue = false) ?: remember { mutableStateOf(false) }
    val banner by
        remember(deps.seerrViewModel) {
            deps.seerrViewModel
                ?.uiState
                ?.map { st ->
                    when {
                        !st.actionError.isNullOrBlank() ->
                            StatusBanner(id = System.nanoTime(), message = st.actionError, isError = true)
                        !st.actionMessage.isNullOrBlank() ->
                            StatusBanner(id = System.nanoTime(), message = st.actionMessage, isError = false)
                        else -> null
                    }
                }?.distinctUntilChanged { old, new -> old?.message == new?.message && old?.isError == new?.isError }
        }?.collectAsStateWithLifecycle(initialValue = null) ?: remember { mutableStateOf<StatusBanner?>(null) }
    return isConfigured to banner
}

@Composable
private fun ConnectionTestBannerEffects(deps: HostDeps) {
    RedumpConnectionBannerEffect(deps)
    SeerrConnectionBannerEffect(deps)
    JellyfinConnectionBannerEffect(deps)
}

@Composable
private fun SeerrConnectionBannerEffect(deps: HostDeps) {
    val seerrState by (deps.seerrViewModel?.uiState?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) })
    var wasTesting by remember { mutableStateOf(false) }
    LaunchedEffect(seerrState?.isTestingConnection, seerrState?.connectionStatusMessage, seerrState?.isConnected) {
        val st = seerrState ?: return@LaunchedEffect
        val finished = wasTesting && !st.isTestingConnection
        wasTesting = st.isTestingConnection
        if (finished) {
            val detail = st.connectionStatusMessage?.takeIf { it.isNotBlank() }
            val msg =
                if (st.isConnected) {
                    detail ?: "Seerr connected"
                } else {
                    detail?.let { "Seerr connection failed: $it" } ?: "Seerr connection failed"
                }
            deps.launcherViewModel.postBanner(msg, isError = !st.isConnected)
        }
    }
}

@Composable
private fun RedumpConnectionBannerEffect(deps: HostDeps) {
    val redumpState by (deps.redumpImporterViewModel?.uiState?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) })
    var wasTesting by remember { mutableStateOf(false) }
    LaunchedEffect(redumpState?.isTestingConnection, redumpState?.connectionStatusMessage, redumpState?.isConnected) {
        val st = redumpState ?: return@LaunchedEffect
        val finished = wasTesting && !st.isTestingConnection
        wasTesting = st.isTestingConnection
        if (finished) {
            val detail = st.connectionStatusMessage?.takeIf { it.isNotBlank() }
            val msg =
                if (st.isConnected) {
                    detail ?: "Importer connected"
                } else {
                    detail?.let { "Importer connection failed: $it" } ?: "Importer connection failed"
                }
            deps.launcherViewModel.postBanner(msg, isError = !st.isConnected)
        }
    }
}

@Composable
private fun JellyfinConnectionBannerEffect(deps: HostDeps) {
    val jellyfinConn by (deps.jellyfinViewModel?.connectionState?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) })
    var wasBusy by remember { mutableStateOf(false) }
    LaunchedEffect(jellyfinConn?.isBusy, jellyfinConn?.errorMessage, jellyfinConn?.statusMessage) {
        val st = jellyfinConn ?: return@LaunchedEffect
        val finished = wasBusy && !st.isBusy
        wasBusy = st.isBusy
        if (finished) {
            val err = st.errorMessage?.takeIf { it.isNotBlank() }
            val ok = st.statusMessage?.takeIf { it.isNotBlank() }
            when {
                err != null -> deps.launcherViewModel.postBanner(err, isError = true)
                ok != null && !ok.startsWith("Testing") && !ok.startsWith("Connecting") ->
                    deps.launcherViewModel.postBanner(ok, isError = false)
            }
        }
    }
}

@Composable
private fun collectShellConnectivityFlags(deps: HostDeps): Triple<Boolean, Boolean, Boolean> {
    val hasJellyfinDownloads by
        remember(deps.jellyfinDownloadsViewModel) {
            deps.jellyfinDownloadsViewModel
                ?.uiState
                ?.map { it.hasAnyDownloadsOrLocalFolder }
                ?.distinctUntilChanged()
        }?.collectAsStateWithLifecycle(initialValue = false) ?: remember { mutableStateOf(false) }
    val isJellyfinConnected by
        remember(deps.jellyfinViewModel) {
            deps.jellyfinViewModel
                ?.connectionState
                ?.map { it.isConnected }
                ?.distinctUntilChanged()
        }?.collectAsStateWithLifecycle(initialValue = false) ?: remember { mutableStateOf(false) }
    val isXrAnchorActive by
        remember(deps.launcherViewModel) {
            deps.launcherViewModel.companionRuntime.sessionBus.state
                .map { it.xrState?.isConnected == true && it.xrState.threeDofMode == dev.odindeck.plugin.Xr3DofMode.ANCHOR }
                .distinctUntilChanged()
        }.collectAsStateWithLifecycle(initialValue = false)
    return Triple(hasJellyfinDownloads, isJellyfinConnected, isXrAnchorActive)
}

private const val INFO_BANNER_MS = 4_000L

/** Errors take longer to read, and often appear while the user is looking elsewhere. */
private const val ERROR_BANNER_MS = 10_000L
