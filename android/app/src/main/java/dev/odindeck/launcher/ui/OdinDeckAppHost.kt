package dev.odindeck.launcher.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.odindeck.launcher.core.display.XrLaunchPolicy
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.core.plugin.PluginHudBadgeId
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.data.apps.AppCategory
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.data.db.DownloadStatus
import dev.odindeck.launcher.data.saves.SaveConflict
import dev.odindeck.launcher.data.scraper.LibraryScrapeProgress
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.resolveCouchModeScale
import dev.odindeck.launcher.ui.bios.BiosBrowserScreen
import dev.odindeck.launcher.ui.components.AppDrawerOverlay
import dev.odindeck.launcher.ui.components.AssignGameCollectionsDialog
import dev.odindeck.launcher.ui.components.ConsoleHudBar
import dev.odindeck.launcher.ui.components.GamepadHintBar
import dev.odindeck.launcher.ui.components.HeroBackdrop
import dev.odindeck.launcher.ui.components.Launch3dModeDialog
import dev.odindeck.launcher.ui.components.LocalShowRetroAchievements
import dev.odindeck.launcher.ui.components.LocalXrAnchorRecenter
import dev.odindeck.launcher.ui.components.ManageCollectionsDialog
import dev.odindeck.launcher.ui.components.QuickActionsModal
import dev.odindeck.launcher.ui.components.QuickConsoleDrawer
import dev.odindeck.launcher.ui.components.QuickConsoleXrUiState
import dev.odindeck.launcher.ui.detail.GameDetailScreen
import dev.odindeck.launcher.ui.downloads.DownloadQueueScreen
import dev.odindeck.launcher.ui.home.HomeScreen
import dev.odindeck.launcher.ui.input.ConsoleFeedbackManager
import dev.odindeck.launcher.ui.input.FocusMemoryStore
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.LocalFocusMemoryStore
import dev.odindeck.launcher.ui.input.LocalShowSystemBadgeOnTiles
import dev.odindeck.launcher.ui.input.LocalStageFocusRestoreEpoch
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import dev.odindeck.launcher.ui.input.LocalSystemIconPack
import dev.odindeck.launcher.ui.input.mainStageFocusBarrier
import dev.odindeck.launcher.ui.input.rememberStageFocusRestoreEpoch
import dev.odindeck.launcher.ui.input.shouldTriggerStageFocusRecovery
import dev.odindeck.launcher.ui.library.SystemLibraryScreen
import dev.odindeck.launcher.ui.motion.OdinDeckMotion
import dev.odindeck.launcher.ui.onboarding.OnboardingWizard
import dev.odindeck.launcher.ui.settings.SettingsBackOutcome
import dev.odindeck.launcher.ui.settings.SettingsFocusReducer
import dev.odindeck.launcher.ui.settings.SettingsFocusState
import dev.odindeck.launcher.ui.settings.SettingsScreen
import dev.odindeck.launcher.ui.stats.StatsDashboardScreen
import dev.odindeck.launcher.ui.streaming.StreamingScreen
import dev.odindeck.launcher.ui.streaming.StreamingServicesViewModel
import dev.odindeck.launcher.ui.systems.SystemIconPack
import dev.odindeck.launcher.ui.systems.SystemsScreen
import dev.odindeck.launcher.ui.theme.OdinDeckTheme
import dev.odindeck.plugin.Xr3DofMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

private data class HostModalState(
    val quickActionsGame: GameItem? = null,
    val assignCollectionsGame: GameItem? = null,
    val showManageCollections: Boolean = false,
    val showAppDrawer: Boolean = false,
    val appDrawerCategory: AppCategory? = null,
    val showQuickDrawer: Boolean = false,
    val lastOpenedDrawer: ActiveDrawer? = null,
    val editingPlatform: PlatformItem? = null,
    val menuApp: InstalledAppItem? = null,
    val hasPending3dDialog: Boolean = false,
    val hasActiveConflict: Boolean = false,
) {
    val hasBlockingDialog: Boolean
        get() =
            quickActionsGame != null ||
                assignCollectionsGame != null ||
                showManageCollections ||
                editingPlatform != null ||
                menuApp != null ||
                hasPending3dDialog ||
                hasActiveConflict

    val hasDrawerOpen: Boolean
        get() = showAppDrawer || showQuickDrawer

    val hasAnyOpen: Boolean
        get() = hasBlockingDialog || hasDrawerOpen

    fun clearDrawers(): HostModalState =
        copy(
            showAppDrawer = false,
            appDrawerCategory = null,
            showQuickDrawer = false,
            lastOpenedDrawer = null,
            menuApp = null,
        )
}

private data class HostFocusState(
    val focusedGame: GameItem? = null,
    val focusedPlatform: PlatformItem? = null,
    val focusedApp: InstalledAppItem? = null,
)

private data class ShellUiState(
    val navState: ConsoleNavState,
    val heroUrl: String?,
    val isSyncing: Boolean,
    val activeDownloadCount: Int,
    val swapNintendoButtons: Boolean,
    val activeBanner: StatusBanner?,
    val activeConflict: SaveConflict?,
    val modalState: HostModalState,
    val settingsFocusState: SettingsFocusState,
    val filterEditingFieldKey: String?,
    val activeConsoleSlug: String?,
    val tailscaleConnected: Boolean = false,
    val visibleTabs: List<ConsoleTab> = ConsoleTab.entries,
    val showTailscaleBadge: Boolean = true,
    val scrapeProgress: LibraryScrapeProgress = LibraryScrapeProgress(),
    val freeStorageBytes: Long = 0L,
    val effectiveGridColumns: Int = LauncherPreferences.DEFAULT_GRID_COLUMNS,
)

private object HostNavCoordinator {
    fun syncSettingsFocus(
        previous: ConsoleNavState,
        updated: ConsoleNavState,
        currentSettingsFocus: SettingsFocusState,
    ): SettingsFocusState =
        when {
            updated.isSettingsOpen && !previous.isSettingsOpen ->
                SettingsFocusReducer.initial(updated.settingsSection)
            updated.isSettingsOpen && updated.settingsSection != previous.settingsSection ->
                SettingsFocusReducer.onCategoryCycled(
                    currentSettingsFocus,
                    updated.settingsSection ?: SettingsFocusState.DEFAULT_CATEGORY,
                )
            else -> currentSettingsFocus
        }

    fun dispatchBack(
        state: ShellUiState,
        onClearFilterEdit: () -> Unit,
        onUpdateSettingsFocus: (SettingsFocusState) -> Unit,
        onDismissModal: () -> Unit,
        onApplyNav: (ConsoleNavState) -> Unit,
        onBackFeedback: () -> Unit,
    ) {
        val navState = state.navState
        val hasModalOpen = state.modalState.hasAnyOpen
        if (!hasModalOpen && navState.showFilterBar && state.filterEditingFieldKey != null) {
            onClearFilterEdit()
            onBackFeedback()
            return
        }
        if (!hasModalOpen && navState.isSettingsOpen) {
            val settingsBack = SettingsFocusReducer.onBack(state.settingsFocusState)
            onUpdateSettingsFocus(settingsBack.state)
            onBackFeedback()
            if (settingsBack.outcome == SettingsBackOutcome.EXIT_SETTINGS) {
                onApplyNav(ConsoleNavReducer.onBack(navState, false).state)
            }
            return
        }
        val result = ConsoleNavReducer.onBack(navState, hasModalOpen)
        if (result.effect != BackEffect.CONSUMED_AT_TAB_ROOT) onBackFeedback()
        if (result.effect == BackEffect.DISMISS_MODAL) onDismissModal() else onApplyNav(result.state)
    }

    fun dismissTopOverlay(
        activeConflict: SaveConflict?,
        pending3dGame: GameItem?,
        onClear3dPrompt: () -> Unit,
        modalState: HostModalState,
    ): HostModalState =
        when {
            activeConflict != null -> modalState
            pending3dGame != null -> modalState.also { onClear3dPrompt() }
            else -> dismissTopModalLayer(modalState)
        }

    fun resolveActiveConsoleSlug(
        navState: ConsoleNavState,
        platforms: List<PlatformItem>,
        allGames: List<GameItem>,
        focusedPlatform: PlatformItem?,
        focusedGame: GameItem?,
        lastResolved: String?,
    ): String? {
        val candidate =
            when (val dest = navState.currentDestination) {
                is TabDestination.SystemCatalog ->
                    PlatformCanonicalizer.resolveCanonicalSlugForPlatformId(dest.platformId, platforms)
                is TabDestination.GameDetail ->
                    allGames.firstOrNull { it.id == dest.gameId }?.platformSlug
                TabDestination.StatsDashboard -> null
                is TabDestination.Root ->
                    focusedPlatform?.let { it.fsSlug.ifBlank { it.slug } } ?: focusedGame?.platformSlug
            }
        return candidate?.takeIf(String::isNotBlank)?.let(PlatformCanonicalizer::canonicalSlug) ?: lastResolved
    }

    fun dismissTopModalLayer(modal: HostModalState): HostModalState =
        when {
            modal.menuApp != null -> modal.copy(menuApp = null)
            modal.hasBlockingDialog ->
                modal.copy(
                    quickActionsGame = null,
                    assignCollectionsGame = null,
                    showManageCollections = false,
                    editingPlatform = null,
                    menuApp = null,
                    hasPending3dDialog = false,
                )
            modal.showAppDrawer && modal.showQuickDrawer ->
                if (modal.lastOpenedDrawer == ActiveDrawer.APPS) {
                    modal.copy(
                        showAppDrawer = false,
                        appDrawerCategory = null,
                        lastOpenedDrawer = ActiveDrawer.QUICK_CONSOLE,
                    )
                } else {
                    modal.copy(showQuickDrawer = false, lastOpenedDrawer = ActiveDrawer.APPS)
                }
            modal.showAppDrawer -> modal.copy(showAppDrawer = false, appDrawerCategory = null, lastOpenedDrawer = null)
            modal.showQuickDrawer -> modal.copy(showQuickDrawer = false, lastOpenedDrawer = null)
            else -> HostModalState()
        }

    fun toggleAppDrawerModal(modal: HostModalState): HostModalState {
        val opening = !modal.showAppDrawer
        return modal.copy(
            showAppDrawer = opening,
            appDrawerCategory = if (opening) modal.appDrawerCategory else null,
            lastOpenedDrawer =
                when {
                    opening -> ActiveDrawer.APPS
                    modal.showQuickDrawer -> ActiveDrawer.QUICK_CONSOLE
                    else -> null
                },
        )
    }

    fun toggleQuickDrawerModal(modal: HostModalState): HostModalState {
        val opening = !modal.showQuickDrawer
        return modal.copy(
            showQuickDrawer = opening,
            lastOpenedDrawer =
                when {
                    opening -> ActiveDrawer.QUICK_CONSOLE
                    modal.showAppDrawer -> ActiveDrawer.APPS
                    else -> null
                },
        )
    }

    fun handleGlobalGamepadAction(
        action: GamepadAction,
        navState: ConsoleNavState,
        focusState: HostFocusState,
        modalState: HostModalState,
        visibleTabs: List<ConsoleTab> = ConsoleTab.entries,
        visibleSettingsSections: List<String> = ConsoleNavState.SETTINGS_SECTIONS,
        onUpdateNav: (ConsoleNavState) -> Unit,
        onUpdateModal: (HostModalState) -> Unit,
        onResetSettingsFocus: () -> Unit,
        onBack: () -> Unit,
        onTabFeedback: () -> Unit,
        onConfirmFeedback: () -> Unit,
        onRecenterXrAnchor: () -> Unit = {},
    ) {
        if (navState.showOnboarding) return
        when (action) {
            GamepadAction.GO_HOME -> {
                onConfirmFeedback()
                onUpdateModal(HostModalState())
                onResetSettingsFocus()
                onUpdateNav(ConsoleNavReducer.goHome(navState))
            }
            GamepadAction.APP_DRAWER ->
                if (!modalState.hasBlockingDialog) {
                    onConfirmFeedback()
                    onUpdateModal(toggleAppDrawerModal(modalState))
                }
            GamepadAction.QUICK_MENU ->
                if (!modalState.hasBlockingDialog) {
                    onConfirmFeedback()
                    onUpdateModal(toggleQuickDrawerModal(modalState))
                }
            GamepadAction.QUICK_ACTIONS ->
                triggerContextAction(navState, focusState, modalState, onConfirmFeedback, onUpdateModal)
            GamepadAction.BACK -> onBack()
            GamepadAction.RECENTER_XR_ANCHOR -> onRecenterXrAnchor()
            GamepadAction.FILTER_BAR ->
                if (!modalState.hasAnyOpen && navState.supportsFilterBar) {
                    onConfirmFeedback()
                    onUpdateNav(ConsoleNavReducer.toggleFilterBar(navState))
                }
            GamepadAction.PREV_TAB, GamepadAction.NEXT_TAB ->
                if (!modalState.hasAnyOpen) {
                    handleTabCycle(
                        navState = navState,
                        forward = action == GamepadAction.NEXT_TAB,
                        visibleTabs = visibleTabs,
                        visibleSettingsSections = visibleSettingsSections,
                        onTabFeedback = onTabFeedback,
                        onUpdateNav = onUpdateNav,
                    )
                }
            GamepadAction.CONFIRM -> Unit
        }
    }

    fun recenterXrAnchorIfAnchored(
        deps: HostDeps,
        xrSession: dev.odindeck.launcher.core.display.XrSessionController,
    ) {
        val xr = deps.launcherViewModel.companionRuntime.sessionBus.state.value.xrState
        if (xr?.isConnected == true && xr.threeDofMode == Xr3DofMode.ANCHOR) {
            xrSession.recenterAnchor()
            deps.launcherViewModel.postBanner("VITURE Anchor recentered")
        }
    }

    private fun handleTabCycle(
        navState: ConsoleNavState,
        forward: Boolean,
        visibleTabs: List<ConsoleTab>,
        visibleSettingsSections: List<String>,
        onTabFeedback: () -> Unit,
        onUpdateNav: (ConsoleNavState) -> Unit,
    ) {
        when {
            navState.isSettingsOpen -> {
                onTabFeedback()
                onUpdateNav(ConsoleNavReducer.cycleSettingsSection(navState, forward, visibleSettingsSections))
            }
            navState.isHudVisible -> {
                onTabFeedback()
                onUpdateNav(ConsoleNavReducer.cycleTab(navState, forward, visibleTabs))
            }
        }
    }

    private fun triggerContextAction(
        navState: ConsoleNavState,
        focusState: HostFocusState,
        modalState: HostModalState,
        onConfirmFeedback: () -> Unit,
        onUpdateModal: (HostModalState) -> Unit,
    ) {
        if (modalState.showAppDrawer && !modalState.hasBlockingDialog && focusState.focusedApp != null) {
            onConfirmFeedback()
            onUpdateModal(modalState.copy(menuApp = focusState.focusedApp))
            return
        }
        if (modalState.hasAnyOpen || navState.isSettingsOpen || navState.currentDestination is TabDestination.GameDetail) return
        val dest = navState.currentDestination
        when {
            dest == TabDestination.Root(ConsoleTab.SYSTEMS) && focusState.focusedPlatform != null -> {
                onConfirmFeedback()
                onUpdateModal(HostModalState(editingPlatform = focusState.focusedPlatform))
            }
            focusState.focusedGame != null -> {
                onConfirmFeedback()
                onUpdateModal(HostModalState(quickActionsGame = focusState.focusedGame))
            }
        }
    }
}

@Composable
fun OdinDeckAppHost(
    gamepadActions: SharedFlow<GamepadAction>,
    resumeEvents: SharedFlow<Long>,
    onLaunchIntent: (Intent) -> Unit,
    onRequestHomeRole: () -> Unit,
    onPickRomFolder: () -> Unit,
    onPickBiosFolder: () -> Unit,
    onPickThemesFolder: () -> Unit,
    focusRecoveryEvents: SharedFlow<Unit> = remember { MutableSharedFlow() },
    onEnsureNotificationPermission: () -> Unit = {},
    onOpenDeviceSettings: () -> Unit = {},
    onOpenOverlayPermissionSettings: () -> Unit = {},
    onPickSystemIcon: (platformId: String, slug: String) -> Unit = { _, _ -> },
    launcherViewModel: LauncherViewModel = hiltViewModel(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    streamingServicesViewModel: StreamingServicesViewModel = hiltViewModel(),
) {
    val preferencesLoaded by settingsViewModel.preferencesLoaded.collectAsStateWithLifecycle()
    val prefs by settingsViewModel.preferences.collectAsStateWithLifecycle()
    val themePack by settingsViewModel.activeThemePack.collectAsStateWithLifecycle()
    if (!preferencesLoaded) {
        OdinDeckTheme(themePack = themePack) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {}
        }
        return
    }
    val deps =
        HostDeps(
            onLaunchIntent = onLaunchIntent,
            onRequestHomeRole = onRequestHomeRole,
            onOpenDeviceSettings = onOpenDeviceSettings,
            onOpenOverlayPermissionSettings = onOpenOverlayPermissionSettings,
            onPickRomFolder = onPickRomFolder,
            onPickBiosFolder = onPickBiosFolder,
            onPickThemesFolder = onPickThemesFolder,
            onEnsureNotificationPermission = onEnsureNotificationPermission,
            onPickSystemIcon = onPickSystemIcon,
            launcherViewModel = launcherViewModel,
            settingsViewModel = settingsViewModel,
            streamingServicesViewModel = streamingServicesViewModel,
        )
    val couchFlow =
        remember(launcherViewModel) {
            launcherViewModel.companionRuntime.sessionBus.state
                .map { it.couchModeActive }
                .distinctUntilChanged()
        }
    val couchModeActive by couchFlow.collectAsStateWithLifecycle(initialValue = false)
    val (couchFontScale, couchGridColumns) = resolveCouchModeScale(couchModeActive, themePack.fontScale, prefs.gridColumns)
    OdinDeckLoadedHost(
        deps = deps,
        prefs = if (couchModeActive) prefs.copy(gridColumns = couchGridColumns) else prefs,
        themePack = if (couchModeActive) themePack.copy(fontScale = couchFontScale) else themePack,
        gamepadActions = gamepadActions,
        resumeEvents = resumeEvents,
        focusRecoveryEvents = focusRecoveryEvents,
    )
}

private fun buildGamepadActionDispatcher(
    shellState: ShellUiState,
    focusState: HostFocusState,
    callbacks: HostSideEffectCallbacks,
    feedback: ConsoleFeedbackManager,
    rootView: android.view.View,
    prefs: LauncherPreferences,
): (GamepadAction) -> Unit =
    { action ->
        HostNavCoordinator.handleGlobalGamepadAction(
            action = action,
            navState = shellState.navState,
            focusState = focusState,
            modalState = shellState.modalState,
            visibleTabs = PluginRegistry.visibleTabs(prefs.enabledPluginIds),
            visibleSettingsSections = PluginRegistry.visibleSettingsSections(prefs.enabledPluginIds),
            onUpdateNav = callbacks.onUpdateNav,
            onUpdateModal = callbacks.onUpdateModal,
            onResetSettingsFocus = callbacks.onResetSettingsFocus,
            onBack = callbacks.onBack,
            onTabFeedback = { feedback.onTabSwitch(rootView, prefs.hapticsEnabled, prefs.sfxEnabled) },
            onConfirmFeedback = { feedback.onConfirm(rootView, prefs.hapticsEnabled, prefs.sfxEnabled) },
            onRecenterXrAnchor = callbacks.onRecenterXrAnchor,
        )
    }

@Composable
private fun OdinDeckLoadedLocals(
    themePack: dev.odindeck.launcher.data.theme.ThemePack,
    activeConsoleSlug: String?,
    prefs: LauncherPreferences,
    focusMemoryStore: FocusMemoryStore,
    stageFocusRestoreEpoch: Int,
    onRecenterXrAnchor: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    OdinDeckTheme(themePack = themePack, activeConsoleSlug = activeConsoleSlug) {
        CompositionLocalProvider(
            LocalSwapNintendoButtons provides prefs.swapNintendoButtons,
            LocalFocusMemoryStore provides focusMemoryStore,
            LocalShowSystemBadgeOnTiles provides prefs.showSystemBadgeOnTiles,
            LocalSystemIconPack provides SystemIconPack.fromId(prefs.systemIconPack),
            LocalShowRetroAchievements provides prefs.isPluginEnabled(PluginId.RETROACHIEVEMENTS),
            LocalStageFocusRestoreEpoch provides stageFocusRestoreEpoch,
            LocalXrAnchorRecenter provides onRecenterXrAnchor,
            content = content,
        )
    }
}

private data class HostEventStreams(
    val gamepadActions: SharedFlow<GamepadAction>,
    val resumeEvents: SharedFlow<Long>,
    val focusRecoveryEvents: SharedFlow<Unit>,
)

@Composable
private fun OdinDeckLoadedHost(
    deps: HostDeps,
    prefs: LauncherPreferences,
    themePack: dev.odindeck.launcher.data.theme.ThemePack,
    gamepadActions: SharedFlow<GamepadAction>,
    resumeEvents: SharedFlow<Long>,
    focusRecoveryEvents: SharedFlow<Unit>,
) {
    val focusedGame by deps.launcherViewModel.focusedGame.collectAsStateWithLifecycle()
    val xrSession = deps.launcherViewModel.companionRuntime.xrSession
    val pending3dGame by xrSession.pendingGame.collectAsStateWithLifecycle()
    val activeConflict by deps.launcherViewModel.activeSaveConflict.collectAsStateWithLifecycle()
    val feedback = deps.launcherViewModel.companionRuntime.feedbackManager
    val rootView = LocalView.current
    var navState by remember {
        val tabs = PluginRegistry.visibleTabs(prefs.enabledPluginIds)
        mutableStateOf(ConsoleNavReducer.initial(prefs.onboardingCompleted, prefs.defaultStartupTab, tabs))
    }
    var modalState by remember { mutableStateOf(HostModalState()) }
    var fromPcStream by remember { mutableStateOf(false) }
    var focusedPlatform by remember { mutableStateOf<PlatformItem?>(null) }
    var focusedApp by remember { mutableStateOf<InstalledAppItem?>(null) }
    var settingsFocusState by remember { mutableStateOf(SettingsFocusReducer.initial()) }
    var filterEditingFieldKey by remember { mutableStateOf<String?>(null) }
    var mainStageHasFocus by remember { mutableStateOf(false) }
    var recoveryCount by remember { mutableIntStateOf(0) }
    val trackedDeps = remember(deps) { deps.copy(onMarkPcStreamLaunch = { fromPcStream = true }) }
    val applyNav: (ConsoleNavState) -> Unit = { updated ->
        if (updated.activeTab != navState.activeTab) {
            trackedDeps.launcherViewModel.updateFocusedGame(null)
            focusedPlatform = null
            focusedApp = null
        }
        if (!updated.showFilterBar) filterEditingFieldKey = null
        settingsFocusState = HostNavCoordinator.syncSettingsFocus(navState, updated, settingsFocusState)
        navState = updated
    }
    val focusState = HostFocusState(focusedGame, focusedPlatform, focusedApp)
    val effectiveModalState = modalState.copy(hasPending3dDialog = pending3dGame != null, hasActiveConflict = activeConflict != null)
    val stageFocusRestoreEpoch = rememberStageFocusRestoreEpoch(effectiveModalState.hasAnyOpen, recoveryCount)
    val shellState =
        collectShellUiState(navState, prefs, effectiveModalState, settingsFocusState, filterEditingFieldKey, focusState, trackedDeps)
    LaunchedEffect(shellState.visibleTabs) {
        ConsoleNavReducer.sanitizeActiveTab(navState, shellState.visibleTabs).let { if (it != navState) navState = it }
    }
    val performBack: () -> Unit = {
        HostNavCoordinator.dispatchBack(
            state = shellState,
            onClearFilterEdit = { filterEditingFieldKey = null },
            onUpdateSettingsFocus = { settingsFocusState = it },
            onDismissModal = {
                modalState = HostNavCoordinator.dismissTopOverlay(activeConflict, pending3dGame, xrSession::clearPrompt, modalState)
            },
            onApplyNav = applyNav,
            onBackFeedback = { feedback.onBack(rootView, prefs.hapticsEnabled, prefs.sfxEnabled) },
        )
    }
    val recenterXrAnchor: () -> Unit = { HostNavCoordinator.recenterXrAnchorIfAnchored(deps, xrSession) }
    val sideCallbacks =
        HostSideEffectCallbacks(
            onClearPcStreamLaunch = { fromPcStream = false },
            onUpdateNav = applyNav,
            onUpdateModal = { modalState = it },
            onResetSettingsFocus = { settingsFocusState = SettingsFocusReducer.initial() },
            onBack = performBack,
            onRecoverStageFocus = { recoveryCount += 1 },
            onRecenterXrAnchor = recenterXrAnchor,
        )
    val dispatchGamepadAction = buildGamepadActionDispatcher(shellState, focusState, sideCallbacks, feedback, rootView, prefs)
    val streams = HostEventStreams(gamepadActions, resumeEvents, focusRecoveryEvents)
    OdinDeckSideEffects(trackedDeps, shellState, focusState, fromPcStream, streams, mainStageHasFocus, prefs, feedback, sideCallbacks)
    val memoryStore = remember { FocusMemoryStore() }
    OdinDeckLoadedLocals(themePack, shellState.activeConsoleSlug, prefs, memoryStore, stageFocusRestoreEpoch, recenterXrAnchor) {
        OdinDeckShell(
            deps = trackedDeps,
            state = shellState,
            onUpdateNav = applyNav,
            onUpdateModal = { modalState = it },
            onUpdateSettingsFocus = { settingsFocusState = it },
            onUpdateFilterEditing = { filterEditingFieldKey = it },
            onFocusPlatform = { focusedPlatform = it },
            onFocusApp = { focusedApp = it },
            onMainStageFocusChanged = { mainStageHasFocus = it },
            onBack = performBack,
            onTabFeedback = { feedback.onTabSwitch(rootView, prefs.hapticsEnabled, prefs.sfxEnabled) },
            onGamepadAction = dispatchGamepadAction,
            onExitSettings = {
                settingsFocusState = SettingsFocusReducer.initial()
                feedback.onBack(rootView, prefs.hapticsEnabled, prefs.sfxEnabled)
                applyNav(ConsoleNavReducer.onBack(navState, hasModalOpen = false).state)
            },
        )
    }
}

private data class HostSideEffectCallbacks(
    val onClearPcStreamLaunch: () -> Unit,
    val onUpdateNav: (ConsoleNavState) -> Unit,
    val onUpdateModal: (HostModalState) -> Unit,
    val onResetSettingsFocus: () -> Unit,
    val onBack: () -> Unit,
    val onRecoverStageFocus: () -> Unit = {},
    val onRecenterXrAnchor: () -> Unit = {},
)

@Composable
private fun collectShellUiState(
    navState: ConsoleNavState,
    prefs: LauncherPreferences,
    modalState: HostModalState,
    settingsFocusState: SettingsFocusState,
    filterEditingFieldKey: String?,
    focusState: HostFocusState,
    deps: HostDeps,
): ShellUiState {
    val heroUrl by deps.launcherViewModel.heroUrl.collectAsStateWithLifecycle()
    val isSyncing by deps.launcherViewModel.isSyncing.collectAsStateWithLifecycle()
    val liveDownloads by deps.launcherViewModel.liveDownloadProgress.collectAsStateWithLifecycle()
    val scrapeProgress by deps.launcherViewModel.libraryScrapeProgress.collectAsStateWithLifecycle()
    val launcherBanner by deps.launcherViewModel.statusBanner.collectAsStateWithLifecycle()
    val settingsBanner by deps.settingsViewModel.statusBanner.collectAsStateWithLifecycle()
    val activeConflict by deps.launcherViewModel.activeSaveConflict.collectAsStateWithLifecycle()
    val platforms by deps.launcherViewModel.platforms.collectAsStateWithLifecycle()
    val allGames by deps.launcherViewModel.allGames.collectAsStateWithLifecycle()
    val tailscaleStatus by deps.settingsViewModel.tailscaleStatus.collectAsStateWithLifecycle()
    val freeStorageBytes by deps.launcherViewModel.freeStorageBytes.collectAsStateWithLifecycle()
    var lastConsoleSlug by remember { mutableStateOf<String?>(null) }
    val activeConsoleSlug =
        HostNavCoordinator
            .resolveActiveConsoleSlug(navState, platforms, allGames, focusState.focusedPlatform, focusState.focusedGame, lastConsoleSlug)
            .also { if (it != null) lastConsoleSlug = it }
    val activeDownloadCount =
        liveDownloads.values.count { progress ->
            progress.status == DownloadStatus.QUEUED ||
                progress.status == DownloadStatus.DOWNLOADING ||
                progress.status == DownloadStatus.EXTRACTING
        }
    return ShellUiState(
        navState = navState,
        heroUrl = heroUrl,
        isSyncing = isSyncing,
        activeDownloadCount = activeDownloadCount,
        swapNintendoButtons = prefs.swapNintendoButtons,
        activeBanner = selectLatestBanner(launcherBanner, settingsBanner),
        activeConflict = activeConflict,
        modalState = modalState,
        settingsFocusState = settingsFocusState,
        filterEditingFieldKey = filterEditingFieldKey,
        activeConsoleSlug = activeConsoleSlug,
        tailscaleConnected = tailscaleStatus.isConnected,
        visibleTabs = remember(prefs.enabledPluginIds) { PluginRegistry.visibleTabs(prefs.enabledPluginIds) },
        showTailscaleBadge =
            remember(prefs.enabledPluginIds) {
                PluginRegistry.isHudBadgeEnabled(PluginHudBadgeId.TAILSCALE_ACTIVE, prefs.enabledPluginIds)
            },
        scrapeProgress = scrapeProgress,
        freeStorageBytes = freeStorageBytes,
        effectiveGridColumns = prefs.gridColumns,
    )
}

@Composable
private fun OdinDeckSideEffects(
    deps: HostDeps,
    shellState: ShellUiState,
    focusState: HostFocusState,
    lastLaunchWasPcStream: Boolean,
    streams: HostEventStreams,
    mainStageHasFocus: Boolean,
    prefs: LauncherPreferences,
    feedback: ConsoleFeedbackManager,
    callbacks: HostSideEffectCallbacks,
) {
    val rootView = LocalView.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val latestShellState by androidx.compose.runtime.rememberUpdatedState(shellState)
    val latestFocusState by androidx.compose.runtime.rememberUpdatedState(focusState)
    val latestLastLaunchWasPcStream by androidx.compose.runtime.rememberUpdatedState(lastLaunchWasPcStream)
    val latestMainStageHasFocus by androidx.compose.runtime.rememberUpdatedState(mainStageHasFocus)
    val latestPrefs by androidx.compose.runtime.rememberUpdatedState(prefs)
    val latestCallbacks by androidx.compose.runtime.rememberUpdatedState(callbacks)
    val companionRuntime = deps.launcherViewModel.companionRuntime
    val sessionBus = companionRuntime.sessionBus
    BackHandler(enabled = !shellState.navState.showOnboarding) { latestCallbacks.onRecenterXrAnchor() }
    LaunchedEffect(focusState.focusedGame) {
        sessionBus.updateFocusedGame(focusState.focusedGame)
    }
    LaunchedEffect(streams.focusRecoveryEvents, sessionBus) {
        val tabChanges =
            sessionBus.state
                .map { it.activeCardIndex }
                .distinctUntilChanged()
                .map { Unit }
        merge(streams.focusRecoveryEvents, tabChanges).collect {
            val inGameExternal = sessionBus.state.value.isInGameOnExternalDisplay
            if (shouldTriggerStageFocusRecovery(latestShellState.modalState.hasAnyOpen, latestMainStageHasFocus, inGameExternal)) {
                latestCallbacks.onRecoverStageFocus()
            }
        }
    }
    LaunchedEffect(deps.launcherViewModel.companionEffects) {
        deps.launcherViewModel.companionEffects.collect { effect ->
            when (effect) {
                is CompanionHostEffect.LaunchIntent -> deps.onLaunchIntent(effect.intent)
                CompanionHostEffect.ReturnToLauncher -> {
                    val intent =
                        Intent(context, dev.odindeck.launcher.MainActivity::class.java).apply {
                            addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
                            )
                        }
                    runCatching { context.startActivity(intent) }
                }
            }
        }
    }
    LaunchedEffect(shellState.activeBanner?.id) {
        val banner = shellState.activeBanner ?: return@LaunchedEffect
        if (banner.isError) feedback.onError(rootView, latestPrefs.hapticsEnabled, latestPrefs.sfxEnabled)
        delay(4_000L)
        deps.launcherViewModel.postBanner(null)
        deps.settingsViewModel.emitBanner(null)
    }
    LaunchedEffect(streams.resumeEvents) {
        streams.resumeEvents.collect { nowMs ->
            deps.streamingServicesViewModel.refresh()
            if (latestLastLaunchWasPcStream) {
                latestCallbacks.onClearPcStreamLaunch()
                deps.launcherViewModel.triggerUsbAnywhereUndoIfNeeded()
            }
            deps.launcherViewModel.onAppResumedFromGame(
                nowMs = nowMs,
                allowRoot = latestPrefs.allowRootSaves,
                allowShizuku = latestPrefs.allowShizukuSaves,
                isRaHardcoreActive = latestPrefs.raHardcoreGuard,
            )
        }
    }
    LaunchedEffect(streams.gamepadActions) {
        streams.gamepadActions.collect { action ->
            HostNavCoordinator.handleGlobalGamepadAction(
                action = action,
                navState = latestShellState.navState,
                focusState = latestFocusState,
                modalState = latestShellState.modalState,
                visibleTabs = PluginRegistry.visibleTabs(latestPrefs.enabledPluginIds),
                visibleSettingsSections = PluginRegistry.visibleSettingsSections(latestPrefs.enabledPluginIds),
                onUpdateNav = latestCallbacks.onUpdateNav,
                onUpdateModal = latestCallbacks.onUpdateModal,
                onResetSettingsFocus = latestCallbacks.onResetSettingsFocus,
                onBack = latestCallbacks.onBack,
                onTabFeedback = { feedback.onTabSwitch(rootView, latestPrefs.hapticsEnabled, latestPrefs.sfxEnabled) },
                onConfirmFeedback = { feedback.onConfirm(rootView, latestPrefs.hapticsEnabled, latestPrefs.sfxEnabled) },
                onRecenterXrAnchor = latestCallbacks.onRecenterXrAnchor,
            )
        }
    }
}

@Composable
private fun OdinDeckShell(
    deps: HostDeps,
    state: ShellUiState,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
    onUpdateSettingsFocus: (SettingsFocusState) -> Unit,
    onUpdateFilterEditing: (String?) -> Unit,
    onFocusPlatform: (PlatformItem?) -> Unit,
    onFocusApp: (InstalledAppItem?) -> Unit,
    onBack: () -> Unit,
    onTabFeedback: () -> Unit,
    onMainStageFocusChanged: (Boolean) -> Unit = {},
    onGamepadAction: (GamepadAction) -> Unit = {},
    onExitSettings: () -> Unit = onBack,
) {
    val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
    val navState = state.navState

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            HeroBackdrop(heroUrl = state.heroUrl)
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .mainStageFocusBarrier(state.modalState.hasAnyOpen, onMainStageFocusChanged),
            ) {
                if (navState.isHudVisible) {
                    ConsoleHudBar(
                        activeTab = navState.activeTab,
                        isSyncing = state.isSyncing,
                        activeDownloadCount = state.activeDownloadCount,
                        visibleTabs = state.visibleTabs,
                        scrapeProgress = state.scrapeProgress,
                        tailscaleConnected = state.tailscaleConnected,
                        showTailscaleBadge = state.showTailscaleBadge,
                        onSelectTab = { tab ->
                            onTabFeedback()
                            onUpdateNav(ConsoleNavReducer.selectTab(navState, tab))
                        },
                        onOpenSettings = { onUpdateNav(ConsoleNavReducer.openSettings(navState)) },
                        onPrevTab = { onGamepadAction(GamepadAction.PREV_TAB) },
                        onNextTab = { onGamepadAction(GamepadAction.NEXT_TAB) },
                    )
                }
                AnimatedContent(
                    targetState = navState,
                    contentKey = { it.screenKey },
                    transitionSpec = {
                        val isSub = { k: String -> k.startsWith("detail:") || k == "stats_dashboard" }
                        if (isSub(targetState.screenKey) || isSub(initialState.screenKey)) {
                            OdinDeckMotion.detailEnter() togetherWith OdinDeckMotion.detailExit()
                        } else {
                            OdinDeckMotion.tabEnter(targetState.lastTransitionForward) togetherWith
                                OdinDeckMotion.tabExit(targetState.lastTransitionForward)
                        }
                    },
                    label = "console_screen_stage",
                    modifier = Modifier.weight(1f),
                ) { stageNavState ->
                    ConsoleScreenStage(
                        state.copy(navState = stageNavState),
                        deps,
                        onUpdateNav,
                        onUpdateModal,
                        onUpdateSettingsFocus,
                        onUpdateFilterEditing,
                        onFocusPlatform,
                        onBack,
                        onExitSettings,
                    )
                }
                if (!navState.showOnboarding) {
                    val hintLayout = resolveHintBarLayout(navState, state.settingsFocusState, state.filterEditingFieldKey)
                    GamepadHintBar(state.swapNintendoButtons, hintLayout, onGamepadAction)
                }
            }
            ShellOverlays(
                state = state,
                prefs = prefs,
                deps = deps,
                onUpdateNav = onUpdateNav,
                onUpdateModal = onUpdateModal,
                onFocusApp = onFocusApp,
                onDismissModal = {
                    if (state.modalState.hasPending3dDialog) {
                        deps.launcherViewModel.companionRuntime.xrSession
                            .clearPrompt()
                    } else {
                        onUpdateModal(HostNavCoordinator.dismissTopModalLayer(state.modalState))
                    }
                },
                onDismissDrawers = { onUpdateModal(state.modalState.clearDrawers()) },
            )
        }
    }
}

@Composable
private fun ConsoleScreenStage(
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
        ConsoleTab.BIOS -> BiosStage(deps, onBack)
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
                    onUpdateModal(
                        HostModalState(
                            showAppDrawer = true,
                            appDrawerCategory = cat,
                            lastOpenedDrawer = ActiveDrawer.APPS,
                        ),
                    )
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
        gridColumns = gridColumns,
        libraryLayoutMode = prefs.libraryLayoutMode,
        onScrapeSystemArtwork = { p ->
            deps.launcherViewModel.dispatchScrape(
                ScrapeCommand.Platform(
                    platformSlug = p.fsSlug.ifBlank { p.slug },
                    platformName = p.name,
                    enabledScraperIds = prefs.enabledScraperIds,
                ),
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
    LaunchedEffect(platformId) {
        deps.launcherViewModel.selectPlatform(platformId)
    }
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

@Composable
private fun StreamingStage(
    navState: ConsoleNavState,
    gridColumns: Int,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
) {
    val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
    val isPcConfigured by deps.settingsViewModel.pcStreamingConfigured.collectAsStateWithLifecycle()
    val tailscaleStatus by deps.settingsViewModel.tailscaleStatus.collectAsStateWithLifecycle()
    val allStreamingServices by deps.streamingServicesViewModel.services.collectAsStateWithLifecycle()
    val visibleServices =
        remember(allStreamingServices, prefs.enabledStreamingServiceIds) {
            dev.odindeck.launcher.data.pc.StreamingServicesRegistry.filterVisibleForStreamingTab(
                services = allStreamingServices,
                enabledIds = prefs.enabledStreamingServiceIds,
            )
        }
    StreamingScreen(
        isPcConfigured = isPcConfigured,
        streamingServices = visibleServices,
        tailscaleConnected = tailscaleStatus.isConnected,
        gridColumns = gridColumns,
        actions =
            StreamingActions(
                onWakePc = deps.launcherViewModel::wakePcHost,
                onOpenStreamingSettings = {
                    onUpdateNav(ConsoleNavReducer.openSettings(navState, ConsoleNavState.SECTION_STREAMING_SERVICES))
                },
                onOpenPcSettings = {
                    onUpdateNav(ConsoleNavReducer.openSettings(navState, ConsoleNavState.SECTION_PC_STREAMING))
                },
                onLaunchStreamingService = { service ->
                    deps.streamingServicesViewModel.launchService(
                        service = service,
                        onLaunchIntent = deps.onLaunchIntent,
                        onBanner = deps.settingsViewModel::emitBanner,
                    )
                },
            ),
    )
}

@Composable
private fun BiosStage(
    deps: HostDeps,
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
                onBack = onBack,
            ),
    )
}

@Composable
private fun DownloadsStage(deps: HostDeps) {
    val downloads by deps.launcherViewModel.downloads.collectAsStateWithLifecycle()
    val liveProgress by deps.launcherViewModel.liveDownloadProgress.collectAsStateWithLifecycle()
    val freeStorageBytes by deps.launcherViewModel.freeStorageBytes.collectAsStateWithLifecycle()
    DownloadQueueScreen(
        tasks = downloads,
        liveProgress = liveProgress,
        freeStorageBytes = freeStorageBytes,
        onPause = { deps.launcherViewModel.manageDownload(it, "pause") },
        onResume = { deps.launcherViewModel.manageDownload(it, "resume") },
        onCancel = { deps.launcherViewModel.manageDownload(it, "cancel") },
    )
}

@Composable
private fun GameDetailStage(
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
            actions =
                GameDetailActions(
                    onPrimaryAction = { deps.launchOrDownload(current) },
                    onLaunchViaArtemis = { deps.launchOrDownload(current) },
                    onSetCompletionStatus = { status -> deps.launcherViewModel.setCompletionStatus(current.id, status) },
                    onOpenCollections = { onUpdateModal(HostModalState(assignCollectionsGame = current)) },
                    onDeleteLocalRom = { deps.launcherViewModel.offloadLocalRom(current.id) },
                    onToggle3dSbsCapable = {
                        deps.launcherViewModel.companionRuntime.xrSession
                            .toggleGame3dCapable(current.id)
                    },
                    onToggleFavorite = { deps.launcherViewModel.updateGameFlag(current, toggleFavorite = true) },
                    onToggleHidden = { deps.launcherViewModel.updateGameFlag(current, toggleHidden = true) },
                    onSearchArtwork = { kind ->
                        deps.launcherViewModel.performArtwork(ArtworkCommand.Search(current, kind, prefs.enabledScraperIds))
                    },
                    onSelectArtwork = { cand ->
                        deps.launcherViewModel.performArtwork(ArtworkCommand.Apply(current.id, cand))
                    },
                    onAutoScrape = {
                        deps.launcherViewModel.performArtwork(ArtworkCommand.AutoScrape(current, prefs.enabledScraperIds))
                    },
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
                    onResetEmulatorToDefault = { deps.settingsViewModel.updateGameEmulatorOverride(current, null) },
                    onBack = onBack,
                ),
        )
    }
}

@Composable
private fun StatsDashboardStage(
    navState: ConsoleNavState,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onBack: () -> Unit,
) {
    val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
    val snapshot by deps.launcherViewModel.statsSnapshot.collectAsStateWithLifecycle()
    StatsDashboardScreen(
        snapshot = snapshot,
        onOpenGame = { g -> onUpdateNav(ConsoleNavReducer.openGameDetail(navState, g.id)) },
        onSyncNow = { deps.launcherViewModel.syncAllLibraries(prefs.allowRootSaves, prefs.allowShizukuSaves) },
        onBack = onBack,
    )
}

@Composable
private fun SettingsStage(
    navState: ConsoleNavState,
    focusState: SettingsFocusState,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateFocusState: (SettingsFocusState) -> Unit,
    onBack: () -> Unit,
) {
    val settingsVm = deps.settingsViewModel
    val launcherVm = deps.launcherViewModel
    val sessionBus = launcherVm.companionRuntime.sessionBus
    val prefs by settingsVm.preferences.collectAsStateWithLifecycle()
    val themes by settingsVm.availableThemes.collectAsStateWithLifecycle()
    val emulators by settingsVm.detectedEmulators.collectAsStateWithLifecycle()
    val streamingServices by deps.streamingServicesViewModel.services.collectAsStateWithLifecycle()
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
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    SettingsScreen(
        prefs = prefs,
        availableThemes = themes,
        emulators = emulators,
        diagnostics = storageDiagnostics,
        streamingServices = streamingServices,
        rommState = rommState,
        pcStreamingState = pcStreamingState,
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
private fun OnboardingStage(
    navState: ConsoleNavState,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
) {
    val emulators by deps.settingsViewModel.detectedEmulators.collectAsStateWithLifecycle()
    val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
    val visibleTabs = remember(prefs.enabledPluginIds) { PluginRegistry.visibleTabs(prefs.enabledPluginIds) }
    OnboardingWizard(
        detectedEmulatorCount = emulators.count { it.isInstalled },
        selectedRomFolder = prefs.baseRomDisplayName,
        onRequestHomeRole = deps.onRequestHomeRole,
        onPickRomFolder = deps.onPickRomFolder,
        onOpenSettings = {
            deps.settingsViewModel.updatePreferences { it.copy(onboardingCompleted = true) }
            onUpdateNav(
                ConsoleNavReducer.openSettings(
                    ConsoleNavReducer.finishOnboarding(navState, prefs.defaultStartupTab, visibleTabs),
                ),
            )
        },
        onFinish = {
            deps.settingsViewModel.updatePreferences { it.copy(onboardingCompleted = true) }
            onUpdateNav(ConsoleNavReducer.finishOnboarding(navState, prefs.defaultStartupTab, visibleTabs))
        },
    )
}

@Composable
private fun ShellOverlays(
    state: ShellUiState,
    prefs: LauncherPreferences,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
    onFocusApp: (InstalledAppItem?) -> Unit,
    onDismissModal: () -> Unit,
    onDismissDrawers: () -> Unit,
) {
    val collections by deps.launcherViewModel.collections.collectAsStateWithLifecycle()
    Box(modifier = Modifier.fillMaxSize()) {
        state.activeBanner?.let { banner ->
            ConsoleSnackbarOverlay(
                banner = banner,
                onDismiss = {
                    deps.launcherViewModel.postBanner(null)
                    deps.settingsViewModel.emitBanner(null)
                },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp, start = 24.dp, end = 24.dp),
            )
        }
        state.activeConflict?.let { conflict ->
            SaveConflictDialog(
                conflict = conflict,
                onResolve = { res ->
                    deps.launcherViewModel.syncSaves(prefs.allowRootSaves, prefs.allowShizukuSaves, conflict, res)
                },
            )
        }
        HostDialogOverlays(state, prefs, collections, deps, onUpdateNav, onUpdateModal, onDismissModal)
        val activeDrawer =
            resolveActiveDrawerFocusTarget(
                showAppDrawer = state.modalState.showAppDrawer,
                showQuickDrawer = state.modalState.showQuickDrawer,
                lastOpenedDrawer = state.modalState.lastOpenedDrawer,
            )
        AnimatedVisibility(
            visible = state.modalState.hasDrawerOpen,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150)),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.48f))
                        .pointerInput(Unit) { detectTapGestures { onDismissDrawers() } }
                        .focusProperties { canFocus = false },
            )
        }
        HostAppDrawerOverlay(
            state = state,
            deps = deps,
            isActiveDrawer = activeDrawer == ActiveDrawer.APPS && !state.modalState.hasBlockingDialog,
            onUpdateModal = onUpdateModal,
            onFocusApp = onFocusApp,
        )
        HostQuickDrawerOverlay(
            state = state,
            prefs = prefs,
            deps = deps,
            isActiveDrawer = activeDrawer == ActiveDrawer.QUICK_CONSOLE && !state.modalState.hasBlockingDialog,
            onUpdateNav = onUpdateNav,
            onUpdateModal = onUpdateModal,
            onDismissDrawers = onDismissDrawers,
        )
    }
}

@Composable
private fun HostDialogOverlays(
    state: ShellUiState,
    prefs: LauncherPreferences,
    collections: List<dev.odindeck.launcher.core.model.GameCollection>,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
    onDismissModal: () -> Unit,
) {
    val allGames by deps.launcherViewModel.allGames.collectAsStateWithLifecycle()
    val companionState by
        deps.launcherViewModel.companionRuntime.sessionBus.state
            .collectAsStateWithLifecycle()
    val xrSession = deps.launcherViewModel.companionRuntime.xrSession
    val pending3dGame by xrSession.pendingGame.collectAsStateWithLifecycle()
    pending3dGame?.let { target ->
        Launch3dModeDialog(
            game = target,
            onLaunch = { use3d, remember ->
                xrSession.clearPrompt()
                if (remember) xrSession.rememberChoice(target.id, use3d)
                deps.launchOrDownload(target, launchIn3dSbs = use3d)
            },
            onDismiss = xrSession::clearPrompt,
        )
    }
    state.modalState.quickActionsGame?.let { target ->
        val liveGame = allGames.firstOrNull { it.id == target.id } ?: target
        QuickActionsModal(
            game = liveGame,
            callbacks =
                QuickActionsCallbacks(
                    onLaunchOrDownload = { g -> deps.launchOrDownload(g) },
                    onLaunchIn3dSbs =
                        if (companionState.xrState?.isConnected == true) {
                            { g -> deps.launchOrDownload(g, launchIn3dSbs = true) }
                        } else {
                            null
                        },
                    onOpenDetails = { g -> onUpdateNav(ConsoleNavReducer.openGameDetail(state.navState, g.id)) },
                    onSyncSavesNow = { deps.launcherViewModel.syncSaves(prefs.allowRootSaves, prefs.allowShizukuSaves) },
                    onToggleFavorite = { g -> deps.launcherViewModel.updateGameFlag(g, toggleFavorite = true) },
                    onCycleCompletionStatus = { g ->
                        deps.launcherViewModel.setCompletionStatus(g.id, g.completionStatus.next())
                    },
                    onOpenCollections = { g -> onUpdateModal(HostModalState(assignCollectionsGame = g)) },
                    onDeleteLocalRom = { g -> deps.launcherViewModel.offloadLocalRom(g.id) },
                    onToggleHidden = { g -> deps.launcherViewModel.updateGameFlag(g, toggleHidden = true) },
                    onToggle3dSbsCapable = { g ->
                        deps.launcherViewModel.companionRuntime.xrSession
                            .toggleGame3dCapable(g.id)
                    },
                    onDismiss = onDismissModal,
                ),
            is3dSbsCapable = XrLaunchPolicy.isGame3dCapable(liveGame.platformSlug, liveGame.id, prefs.sbs3dGameIds),
        )
    }
    state.modalState.assignCollectionsGame?.let { target ->
        AssignGameCollectionsDialog(
            game = target,
            collections = collections,
            onToggleGameInCollection = deps.launcherViewModel::toggleGameInCollection,
            onCreateCollection = { name, gameId -> deps.launcherViewModel.createCollection(name, gameId) },
            onManageCollections = { onUpdateModal(HostModalState(showManageCollections = true)) },
            onDismiss = onDismissModal,
        )
    }
    if (state.modalState.showManageCollections) {
        ManageCollectionsDialog(
            collections = collections,
            onCreateCollection = { name -> deps.launcherViewModel.createCollection(name) },
            onRenameCollection = deps.launcherViewModel::renameCollection,
            onDeleteCollection = deps.launcherViewModel::deleteCollection,
            onDismiss = onDismissModal,
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.HostAppDrawerOverlay(
    state: ShellUiState,
    deps: HostDeps,
    isActiveDrawer: Boolean,
    onUpdateModal: (HostModalState) -> Unit,
    onFocusApp: (InstalledAppItem?) -> Unit,
) {
    val apps by deps.settingsViewModel.installedApps.collectAsStateWithLifecycle()
    AppDrawerOverlay(
        visible = state.modalState.showAppDrawer,
        isActiveDrawer = isActiveDrawer,
        apps = apps,
        initialCategory = state.modalState.appDrawerCategory,
        actions =
            AppsDrawerActions(
                onLaunchApp = { pkg -> deps.settingsViewModel.buildAppLaunchIntent(pkg)?.let(deps.onLaunchIntent) },
                onTogglePin = { pkg -> deps.settingsViewModel.updateAppMetadata(pkg, togglePin = true) },
                onToggleHidden = { pkg -> deps.settingsViewModel.updateAppMetadata(pkg, toggleHidden = true) },
                onSetCategory = { pkg, cat -> deps.settingsViewModel.updateAppMetadata(pkg, category = cat) },
                onBack = {
                    onUpdateModal(
                        state.modalState.copy(
                            showAppDrawer = false,
                            appDrawerCategory = null,
                            lastOpenedDrawer =
                                if (state.modalState.showQuickDrawer) ActiveDrawer.QUICK_CONSOLE else null,
                        ),
                    )
                },
            ),
        onFocusApp = onFocusApp,
        externalMenuApp = state.modalState.menuApp,
        onRequestAppOptions = { app -> onUpdateModal(state.modalState.copy(menuApp = app)) },
        onDismissExternalMenu = { onUpdateModal(state.modalState.copy(menuApp = null)) },
    )
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.HostQuickDrawerOverlay(
    state: ShellUiState,
    prefs: LauncherPreferences,
    deps: HostDeps,
    isActiveDrawer: Boolean,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
    onDismissDrawers: () -> Unit,
) {
    val quickActions = remember(prefs.enabledPluginIds) { PluginRegistry.resolveQuickActions(prefs.enabledPluginIds) }
    val companionRuntime = deps.launcherViewModel.companionRuntime
    val sessionBus = companionRuntime.sessionBus
    val companionState by sessionBus.state.collectAsStateWithLifecycle()
    QuickConsoleDrawer(
        visible = state.modalState.showQuickDrawer,
        isActiveDrawer = isActiveDrawer,
        hasCompanionDisplay = companionState.activeCompanionDisplayId != null,
        isCompanionBlackedOut = companionState.isBlackedOut,
        hasExternalDisplay = companionState.activeExternalDisplayId != null,
        handheldExternalMode = companionState.handheldExternalMode,
        xrUi =
            companionState.xrState?.takeIf { it.isConnected }?.let {
                QuickConsoleXrUiState(
                    xrState = it,
                    ultraWideEnabled = prefs.xrUltraWideModeEnabled,
                    handheldMode = companionState.handheldExternalMode,
                    glanceDownEnabled = prefs.xrGlanceDownEnabled,
                    sbsDepthStep = prefs.xrSbsUiDepthStep,
                )
            },
        tailscaleConnected = state.tailscaleConnected,
        quickActions = quickActions,
        scrapeProgress = state.scrapeProgress,
        activeDownloadCount = state.activeDownloadCount,
        freeStorageBytes = state.freeStorageBytes,
        callbacks =
            QuickConsoleDrawerCallbacks(
                onToggleTailscale = { connect ->
                    deps.settingsViewModel.manageTailscale(
                        action = if (connect) "connect" else "disconnect",
                        onLaunchIntent = deps.onLaunchIntent,
                    )
                },
                onWakePc = deps.launcherViewModel::wakePcHost,
                onOpenUsbAnywhere = { deps.launcherViewModel.launchUsbAnywhere(deps.onLaunchIntent) },
                onToggleCompanionBlackout = companionRuntime.orchestrator::toggleBlackout,
                onXrCommand = companionRuntime.xrSession::sendCommand,
                onToggleUltraWide = companionRuntime.xrSession::setUltraWide,
                onToggleGlanceDown = companionRuntime.xrSession::setGlanceDownEnabled,
                onSetSbsDepthStep = companionRuntime.xrSession::setSbsDepthStep,
                onToggleHandheldScreen = companionRuntime.orchestrator::toggleHandheldExternalMode,
                onCancelScrape = { deps.launcherViewModel.dispatchScrape(ScrapeCommand.Cancel) },
                onOpenDownloads = {
                    onDismissDrawers()
                    onUpdateNav(ConsoleNavReducer.selectTab(state.navState, ConsoleTab.DOWNLOADS))
                },
                onOpenStats = {
                    onDismissDrawers()
                    onUpdateNav(ConsoleNavReducer.openStatsDashboard(state.navState))
                },
                onOpenSettings = {
                    onDismissDrawers()
                    onUpdateNav(ConsoleNavReducer.openSettings(state.navState))
                },
                onOpenDeviceSettings = deps.onOpenDeviceSettings,
                onDismiss = {
                    onUpdateModal(
                        state.modalState.copy(
                            showQuickDrawer = false,
                            lastOpenedDrawer = if (state.modalState.showAppDrawer) ActiveDrawer.APPS else null,
                        ),
                    )
                },
            ),
    )
}
