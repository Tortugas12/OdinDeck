package dev.odindeck.launcher.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.data.saves.ConflictResolution
import dev.odindeck.launcher.data.saves.SaveConflict
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.apps.AndroidAppsScreen
import dev.odindeck.launcher.ui.bios.BiosBrowserScreen
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleHudBar
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleTextButton
import dev.odindeck.launcher.ui.components.GamepadHintBar
import dev.odindeck.launcher.ui.components.HeroBackdrop
import dev.odindeck.launcher.ui.components.QuickActionsModal
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.components.rememberDialogInitialFocusRequester
import dev.odindeck.launcher.ui.detail.GameDetailScreen
import dev.odindeck.launcher.ui.downloads.DownloadQueueScreen
import dev.odindeck.launcher.ui.home.HomeScreen
import dev.odindeck.launcher.ui.input.ConsoleFeedbackManager
import dev.odindeck.launcher.ui.input.FocusMemoryStore
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.LocalFocusMemoryStore
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import dev.odindeck.launcher.ui.library.SystemLibraryScreen
import dev.odindeck.launcher.ui.motion.OdinDeckMotion
import dev.odindeck.launcher.ui.onboarding.OnboardingWizard
import dev.odindeck.launcher.ui.settings.SettingsBackOutcome
import dev.odindeck.launcher.ui.settings.SettingsFocusReducer
import dev.odindeck.launcher.ui.settings.SettingsFocusState
import dev.odindeck.launcher.ui.settings.SettingsFocusZone
import dev.odindeck.launcher.ui.settings.SettingsScreen
import dev.odindeck.launcher.ui.streaming.StreamingScreen
import dev.odindeck.launcher.ui.streaming.StreamingServicesViewModel
import dev.odindeck.launcher.ui.systems.SystemsScreen
import dev.odindeck.launcher.ui.theme.OdinDeckTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow

private data class HostDeps(
    val onLaunchIntent: (Intent) -> Unit,
    val onRequestHomeRole: () -> Unit,
    val onPickRomFolder: () -> Unit,
    val onPickBiosFolder: () -> Unit,
    val onPickThemesFolder: () -> Unit,
    val onPickSystemIcon: (platformId: String, slug: String) -> Unit,
    val launcherViewModel: LauncherViewModel,
    val settingsViewModel: SettingsViewModel,
)

private data class HostModalState(
    val quickActionsGame: GameItem? = null,
    val editingPlatform: PlatformItem? = null,
    val menuApp: InstalledAppItem? = null,
) {
    val hasAnyOpen: Boolean get() = quickActionsGame != null || editingPlatform != null || menuApp != null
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
                is TabDestination.Root ->
                    focusedPlatform?.let { it.fsSlug.ifBlank { it.slug } } ?: focusedGame?.platformSlug
            }
        return candidate?.takeIf(String::isNotBlank)?.let(PlatformCanonicalizer::canonicalSlug) ?: lastResolved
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
    onPickSystemIcon: (platformId: String, slug: String) -> Unit = { _, _ -> },
    launcherViewModel: LauncherViewModel = hiltViewModel(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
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
    val focusedGame by launcherViewModel.focusedGame.collectAsStateWithLifecycle()
    val feedback = remember { ConsoleFeedbackManager() }
    val focusMemoryStore = remember { FocusMemoryStore() }
    val rootView = LocalView.current

    var navState by remember(preferencesLoaded) {
        mutableStateOf(ConsoleNavReducer.initial(prefs.onboardingCompleted, prefs.defaultStartupTab))
    }

    var modalState by remember { mutableStateOf(HostModalState()) }
    var focusedPlatform by remember { mutableStateOf<PlatformItem?>(null) }
    var focusedApp by remember { mutableStateOf<InstalledAppItem?>(null) }
    var settingsFocusState by remember { mutableStateOf(SettingsFocusReducer.initial()) }
    var filterEditingFieldKey by remember { mutableStateOf<String?>(null) }

    val applyNav: (ConsoleNavState) -> Unit = { updated ->
        if (updated.activeTab != navState.activeTab) {
            launcherViewModel.updateFocusedGame(null)
            focusedPlatform = null
            focusedApp = null
        }
        if (!updated.showFilterBar) filterEditingFieldKey = null
        settingsFocusState = HostNavCoordinator.syncSettingsFocus(navState, updated, settingsFocusState)
        navState = updated
    }
    val deps =
        HostDeps(
            onLaunchIntent,
            onRequestHomeRole,
            onPickRomFolder,
            onPickBiosFolder,
            onPickThemesFolder,
            onPickSystemIcon,
            launcherViewModel,
            settingsViewModel,
        )
    val focusState = HostFocusState(focusedGame, focusedPlatform, focusedApp)
    val shellState =
        collectShellUiState(navState, prefs, modalState, settingsFocusState, filterEditingFieldKey, focusState, deps)
    val performBack: () -> Unit = {
        HostNavCoordinator.dispatchBack(
            state = shellState,
            onClearFilterEdit = { filterEditingFieldKey = null },
            onUpdateSettingsFocus = { settingsFocusState = it },
            onDismissModal = { modalState = HostModalState() },
            onApplyNav = applyNav,
            onBackFeedback = { feedback.onBack(rootView, prefs.hapticsEnabled, prefs.sfxEnabled) },
        )
    }

    BackHandler(enabled = !navState.showOnboarding) { performBack() }
    OdinDeckSideEffects(
        deps,
        shellState,
        focusState,
        resumeEvents,
        gamepadActions,
        prefs,
        feedback,
        applyNav,
        { modalState = it },
        performBack,
    )

    OdinDeckTheme(themePack = themePack, activeConsoleSlug = shellState.activeConsoleSlug) {
        CompositionLocalProvider(
            LocalSwapNintendoButtons provides prefs.swapNintendoButtons,
            LocalFocusMemoryStore provides focusMemoryStore,
        ) {
            OdinDeckShell(
                deps,
                shellState,
                applyNav,
                { modalState = it },
                { settingsFocusState = it },
                { filterEditingFieldKey = it },
                { focusedPlatform = it },
                { focusedApp = it },
                performBack,
                { feedback.onTabSwitch(rootView, prefs.hapticsEnabled, prefs.sfxEnabled) },
            )
        }
    }
}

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
    val launcherBanner by deps.launcherViewModel.statusBanner.collectAsStateWithLifecycle()
    val settingsBanner by deps.settingsViewModel.statusBanner.collectAsStateWithLifecycle()
    val activeConflict by deps.launcherViewModel.activeSaveConflict.collectAsStateWithLifecycle()
    val platforms by deps.launcherViewModel.platforms.collectAsStateWithLifecycle()
    val allGames by deps.launcherViewModel.allGames.collectAsStateWithLifecycle()
    val tailscaleStatus by deps.settingsViewModel.tailscaleStatus.collectAsStateWithLifecycle()
    var lastConsoleSlug by remember { mutableStateOf<String?>(null) }
    val activeConsoleSlug =
        HostNavCoordinator
            .resolveActiveConsoleSlug(navState, platforms, allGames, focusState.focusedPlatform, focusState.focusedGame, lastConsoleSlug)
            .also { if (it != null) lastConsoleSlug = it }
    return ShellUiState(
        navState = navState,
        heroUrl = heroUrl,
        isSyncing = isSyncing,
        activeDownloadCount = liveDownloads.size,
        swapNintendoButtons = prefs.swapNintendoButtons,
        activeBanner = selectLatestBanner(launcherBanner, settingsBanner),
        activeConflict = activeConflict,
        modalState = modalState,
        settingsFocusState = settingsFocusState,
        filterEditingFieldKey = filterEditingFieldKey,
        activeConsoleSlug = activeConsoleSlug,
        tailscaleConnected = tailscaleStatus.isConnected,
    )
}

@Composable
private fun OdinDeckSideEffects(
    deps: HostDeps,
    shellState: ShellUiState,
    focusState: HostFocusState,
    resumeEvents: SharedFlow<Long>,
    gamepadActions: SharedFlow<GamepadAction>,
    prefs: LauncherPreferences,
    feedback: ConsoleFeedbackManager,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
    onBack: () -> Unit,
) {
    val rootView = LocalView.current
    val latestShellState by androidx.compose.runtime.rememberUpdatedState(shellState)
    val latestFocusState by androidx.compose.runtime.rememberUpdatedState(focusState)
    val latestPrefs by androidx.compose.runtime.rememberUpdatedState(prefs)
    val latestOnUpdateNav by androidx.compose.runtime.rememberUpdatedState(onUpdateNav)
    val latestOnUpdateModal by androidx.compose.runtime.rememberUpdatedState(onUpdateModal)
    val latestOnBack by androidx.compose.runtime.rememberUpdatedState(onBack)
    LaunchedEffect(shellState.activeBanner?.id) {
        val banner = shellState.activeBanner ?: return@LaunchedEffect
        if (banner.isError) feedback.onError(rootView, latestPrefs.hapticsEnabled, latestPrefs.sfxEnabled)
        delay(4_000L)
        deps.launcherViewModel.clearStatusMessage()
        deps.settingsViewModel.clearMessage()
    }
    LaunchedEffect(resumeEvents) {
        resumeEvents.collect { nowMs ->
            deps.launcherViewModel.onAppResumedFromGame(
                nowMs = nowMs,
                allowRoot = latestPrefs.allowRootSaves,
                allowShizuku = latestPrefs.allowShizukuSaves,
                isRaHardcoreActive = latestPrefs.raHardcoreGuard,
            )
        }
    }
    LaunchedEffect(gamepadActions) {
        gamepadActions.collect { action ->
            handleGlobalGamepadAction(
                action = action,
                navState = latestShellState.navState,
                focusState = latestFocusState,
                hasModalOpen = latestShellState.modalState.hasAnyOpen,
                onUpdateNav = latestOnUpdateNav,
                onUpdateModal = latestOnUpdateModal,
                onBack = latestOnBack,
                onTabFeedback = { feedback.onTabSwitch(rootView, latestPrefs.hapticsEnabled, latestPrefs.sfxEnabled) },
                onConfirmFeedback = { feedback.onConfirm(rootView, latestPrefs.hapticsEnabled, latestPrefs.sfxEnabled) },
            )
        }
    }
}

private fun handleGlobalGamepadAction(
    action: GamepadAction,
    navState: ConsoleNavState,
    focusState: HostFocusState,
    hasModalOpen: Boolean,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
    onBack: () -> Unit,
    onTabFeedback: () -> Unit,
    onConfirmFeedback: () -> Unit,
) {
    if (navState.showOnboarding) return
    if (hasModalOpen && action != GamepadAction.BACK) return

    when (action) {
        GamepadAction.BACK -> onBack()
        GamepadAction.FILTER_BAR -> {
            if (navState.supportsFilterBar) {
                onConfirmFeedback()
                onUpdateNav(ConsoleNavReducer.toggleFilterBar(navState))
            }
        }
        GamepadAction.QUICK_SETTINGS -> {
            onConfirmFeedback()
            if (!navState.isSettingsOpen) onUpdateNav(ConsoleNavReducer.openSettings(navState))
        }
        GamepadAction.QUICK_MENU -> {
            onConfirmFeedback()
            if (navState.activeTab != ConsoleTab.APPS || navState.isSettingsOpen) {
                onUpdateNav(ConsoleNavReducer.selectTab(navState, ConsoleTab.APPS, null))
            }
        }
        GamepadAction.PREV_TAB, GamepadAction.NEXT_TAB -> {
            val forward = action == GamepadAction.NEXT_TAB
            when {
                navState.isSettingsOpen -> {
                    onTabFeedback()
                    onUpdateNav(ConsoleNavReducer.cycleSettingsSection(navState, forward))
                }
                navState.isHudVisible -> {
                    onTabFeedback()
                    onUpdateNav(ConsoleNavReducer.cycleTab(navState, forward))
                }
            }
        }
        GamepadAction.QUICK_ACTIONS -> {
            triggerContextAction(navState, focusState, onConfirmFeedback, onUpdateModal)
        }
        GamepadAction.CONFIRM -> Unit
    }
}

private fun triggerContextAction(
    navState: ConsoleNavState,
    focusState: HostFocusState,
    onConfirmFeedback: () -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
) {
    if (navState.isSettingsOpen || navState.currentDestination is TabDestination.GameDetail) return
    val dest = navState.currentDestination
    when {
        dest == TabDestination.Root(ConsoleTab.SYSTEMS) && focusState.focusedPlatform != null -> {
            onConfirmFeedback()
            onUpdateModal(HostModalState(editingPlatform = focusState.focusedPlatform))
        }
        dest == TabDestination.Root(ConsoleTab.APPS) && focusState.focusedApp != null -> {
            onConfirmFeedback()
            onUpdateModal(HostModalState(menuApp = focusState.focusedApp))
        }
        focusState.focusedGame != null -> {
            onConfirmFeedback()
            onUpdateModal(HostModalState(quickActionsGame = focusState.focusedGame))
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
            Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                if (navState.isHudVisible) {
                    ConsoleHudBar(
                        activeTab = navState.activeTab,
                        isSyncing = state.isSyncing,
                        activeDownloadCount = state.activeDownloadCount,
                        tailscaleConnected = state.tailscaleConnected,
                        onSelectTab = { tab ->
                            onTabFeedback()
                            onUpdateNav(ConsoleNavReducer.selectTab(navState, tab))
                        },
                        onOpenSettings = { onUpdateNav(ConsoleNavReducer.openSettings(navState)) },
                    )
                }

                AnimatedContent(
                    targetState = navState,
                    contentKey = { it.screenKey },
                    transitionSpec = {
                        val targetKey = targetState.screenKey
                        val initialKey = initialState.screenKey
                        if (targetKey.startsWith("detail:") || initialKey.startsWith("detail:")) {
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
                        state = state.copy(navState = stageNavState),
                        deps = deps,
                        onUpdateNav = onUpdateNav,
                        onUpdateModal = onUpdateModal,
                        onUpdateSettingsFocus = onUpdateSettingsFocus,
                        onUpdateFilterEditing = onUpdateFilterEditing,
                        onFocusPlatform = onFocusPlatform,
                        onFocusApp = onFocusApp,
                        onBack = onBack,
                    )
                }

                if (!navState.showOnboarding) {
                    GamepadHintBar(
                        swapNintendoButtons = state.swapNintendoButtons,
                        hints = resolveHintsForState(navState, state.settingsFocusState, state.filterEditingFieldKey),
                    )
                }
            }

            ShellOverlays(
                state = state,
                prefs = prefs,
                deps = deps,
                onUpdateNav = onUpdateNav,
                onDismissModal = { onUpdateModal(HostModalState()) },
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
    onFocusApp: (InstalledAppItem?) -> Unit,
    onBack: () -> Unit,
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
                onBack = onBack,
            )
        else ->
            when (val dest = navState.currentDestination) {
                is TabDestination.GameDetail -> GameDetailStage(dest.gameId, deps, onBack)
                is TabDestination.SystemCatalog ->
                    SystemCatalogStage(
                        platformId = dest.platformId,
                        navState = navState,
                        filterEditingFieldKey = state.filterEditingFieldKey,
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
                        onFocusApp = onFocusApp,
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
    onFocusApp: (InstalledAppItem?) -> Unit,
    onBack: () -> Unit,
) {
    val navState = state.navState
    when (tab) {
        ConsoleTab.HOME -> HomeStage(navState, deps, onUpdateNav, onUpdateModal)
        ConsoleTab.ALL_GAMES ->
            AllGamesStage(
                navState = navState,
                filterEditingFieldKey = state.filterEditingFieldKey,
                deps = deps,
                onUpdateNav = onUpdateNav,
                onUpdateModal = onUpdateModal,
                onUpdateFilterEditing = onUpdateFilterEditing,
                onBack = onBack,
            )
        ConsoleTab.SYSTEMS -> SystemsStage(navState, state.modalState, deps, onUpdateNav, onUpdateModal, onFocusPlatform)
        ConsoleTab.STREAMING ->
            StreamingStage(
                navState = navState,
                filterEditingFieldKey = state.filterEditingFieldKey,
                deps = deps,
                onUpdateNav = onUpdateNav,
                onUpdateModal = onUpdateModal,
                onUpdateFilterEditing = onUpdateFilterEditing,
            )
        ConsoleTab.APPS -> AppsStage(navState, state.modalState, deps, onUpdateModal, onFocusApp, onBack)
        ConsoleTab.BIOS -> BiosStage(deps, onBack)
        ConsoleTab.DOWNLOADS -> DownloadsStage(deps, onBack)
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
    val homeStats by deps.launcherViewModel.homeStats.collectAsStateWithLifecycle()
    val apps by deps.settingsViewModel.installedApps.collectAsStateWithLifecycle()
    val isSyncing by deps.launcherViewModel.isSyncing.collectAsStateWithLifecycle()
    HomeScreen(
        recentGames = recentGames,
        favoriteGames = favoriteGames,
        installedApps = apps,
        homeStats = homeStats,
        isSyncing = isSyncing,
        actions =
            HomeActions(
                onOpenPlatform = { p ->
                    deps.launcherViewModel.selectPlatform(p.id)
                    onUpdateNav(ConsoleNavReducer.openSystemCatalog(navState, p.id))
                },
                onOpenGame = { g -> onUpdateNav(ConsoleNavReducer.openGameDetail(navState, g.id)) },
                onQuickResumeGame = { g -> deps.launcherViewModel.launchOrDownloadGame(g, deps.onLaunchIntent) },
                onOpenQuickActions = { g -> onUpdateModal(HostModalState(quickActionsGame = g)) },
                onFocusGame = deps.launcherViewModel::updateFocusedGame,
                onFocusHero = deps.launcherViewModel::updateFocusedHero,
                onLaunchApp = { pkg -> deps.settingsViewModel.buildAppLaunchIntent(pkg)?.let(deps.onLaunchIntent) },
                onOpenAppsCategory = { cat -> onUpdateNav(ConsoleNavReducer.selectTab(navState, ConsoleTab.APPS, cat)) },
                onOpenDownloads = { onUpdateNav(ConsoleNavReducer.selectTab(navState, ConsoleTab.DOWNLOADS)) },
                onOpenSettings = { onUpdateNav(ConsoleNavReducer.openSettings(navState)) },
                onSyncNow = { deps.launcherViewModel.syncAllLibraries(prefs.allowRootSaves, prefs.allowShizukuSaves) },
                onWakePc = deps.launcherViewModel::wakePcHost,
            ),
    )
}

@Composable
private fun AllGamesStage(
    navState: ConsoleNavState,
    filterEditingFieldKey: String?,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
    onUpdateFilterEditing: (String?) -> Unit,
    onBack: () -> Unit,
) {
    val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
    val games by deps.launcherViewModel.allFilteredGames.collectAsStateWithLifecycle()
    val filter by deps.launcherViewModel.filterState.collectAsStateWithLifecycle()
    SystemLibraryScreen(
        platform = null,
        games = games,
        filter = filter,
        showFilterBar = navState.showFilterBar,
        onToggleFilterBar = { onUpdateNav(ConsoleNavReducer.toggleFilterBar(navState)) },
        onFilterChange = deps.launcherViewModel::updateFilter,
        onOpenGame = { g -> onUpdateNav(ConsoleNavReducer.openGameDetail(navState, g.id)) },
        onFocusGame = deps.launcherViewModel::updateFocusedGame,
        onSyncNow = { deps.launcherViewModel.syncAllLibraries(prefs.allowRootSaves, prefs.allowShizukuSaves) },
        onBack = onBack,
        showBackButton = false,
        onOpenQuickActions = { g -> onUpdateModal(HostModalState(quickActionsGame = g)) },
        activeFilterEditingFieldKey = filterEditingFieldKey,
        onFilterEditingFieldChange = onUpdateFilterEditing,
    )
}

@Composable
private fun SystemsStage(
    navState: ConsoleNavState,
    modalState: HostModalState,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
    onFocusPlatform: (PlatformItem?) -> Unit,
) {
    val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
    val platforms by deps.launcherViewModel.platforms.collectAsStateWithLifecycle()
    SystemsScreen(
        platforms = platforms.filter { it.sourceType != SourceType.PLAYNITE_PC },
        onOpenPlatform = { p ->
            deps.launcherViewModel.selectPlatform(p.id)
            onUpdateNav(ConsoleNavReducer.openSystemCatalog(navState, p.id))
        },
        onPickSystemIcon = { p -> deps.onPickSystemIcon(p.id, p.fsSlug.ifBlank { p.slug }) },
        onResetSystemIcon = deps.launcherViewModel::resetCustomSystemIcon,
        onSyncNow = { deps.launcherViewModel.syncAllLibraries(prefs.allowRootSaves, prefs.allowShizukuSaves) },
        onFocusPlatform = onFocusPlatform,
        externalEditingPlatform = modalState.editingPlatform,
        onRequestEditPlatform = { p -> onUpdateModal(HostModalState(editingPlatform = p)) },
        onDismissExternalEdit = { onUpdateModal(HostModalState()) },
    )
}

@Composable
private fun SystemCatalogStage(
    platformId: String,
    navState: ConsoleNavState,
    filterEditingFieldKey: String?,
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
    SystemLibraryScreen(
        platform = platforms.firstOrNull { it.id == platformId },
        games = games,
        filter = filter,
        showFilterBar = navState.showFilterBar,
        onToggleFilterBar = { onUpdateNav(ConsoleNavReducer.toggleFilterBar(navState)) },
        onFilterChange = deps.launcherViewModel::updateFilter,
        onOpenGame = { g -> onUpdateNav(ConsoleNavReducer.openGameDetail(navState, g.id)) },
        onFocusGame = deps.launcherViewModel::updateFocusedGame,
        onSyncNow = { deps.launcherViewModel.syncAllLibraries(prefs.allowRootSaves, prefs.allowShizukuSaves) },
        onBack = onBack,
        showBackButton = true,
        onOpenQuickActions = { g -> onUpdateModal(HostModalState(quickActionsGame = g)) },
        activeFilterEditingFieldKey = filterEditingFieldKey,
        onFilterEditingFieldChange = onUpdateFilterEditing,
    )
}

@Composable
private fun StreamingStage(
    navState: ConsoleNavState,
    filterEditingFieldKey: String?,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
    onUpdateFilterEditing: (String?) -> Unit,
) {
    val servicesVm: StreamingServicesViewModel = hiltViewModel()
    val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
    val isConfigured by deps.settingsViewModel.pcStreamingConfigured.collectAsStateWithLifecycle()
    val tailscaleStatus by deps.settingsViewModel.tailscaleStatus.collectAsStateWithLifecycle()
    val streamingServices by servicesVm.services.collectAsStateWithLifecycle()
    val platforms by deps.launcherViewModel.platforms.collectAsStateWithLifecycle()
    val streamingGames by deps.launcherViewModel.streamingGames.collectAsStateWithLifecycle()
    val filter by deps.launcherViewModel.filterState.collectAsStateWithLifecycle()
    val pcPlatform = remember(platforms) { platforms.firstOrNull { it.sourceType == SourceType.PLAYNITE_PC } }
    StreamingScreen(
        isConfigured = isConfigured,
        pcPlatform = pcPlatform,
        games = streamingGames,
        filter = filter,
        showFilterBar = navState.showFilterBar,
        streamingServices = streamingServices,
        tailscaleConnected = tailscaleStatus.isConnected,
        actions =
            StreamingActions(
                onToggleFilterBar = { onUpdateNav(ConsoleNavReducer.toggleFilterBar(navState)) },
                onFilterChange = deps.launcherViewModel::updateFilter,
                onOpenGame = { g -> onUpdateNav(ConsoleNavReducer.openGameDetail(navState, g.id)) },
                onFocusGame = deps.launcherViewModel::updateFocusedGame,
                onWakePc = deps.launcherViewModel::wakePcHost,
                onSyncNow = { deps.launcherViewModel.syncAllLibraries(prefs.allowRootSaves, prefs.allowShizukuSaves) },
                onOpenStreamingSettings = {
                    onUpdateNav(ConsoleNavReducer.openSettings(navState, ConsoleRoutes.SECTION_PC_STREAMING))
                },
                onLaunchStreamingService = { service ->
                    servicesVm.launchService(
                        service = service,
                        onLaunchIntent = deps.onLaunchIntent,
                        onBanner = deps.settingsViewModel::emitBanner,
                    )
                },
            ),
        onOpenQuickActions = { g -> onUpdateModal(HostModalState(quickActionsGame = g)) },
        activeFilterEditingFieldKey = filterEditingFieldKey,
        onFilterEditingFieldChange = onUpdateFilterEditing,
    )
}

@Composable
private fun AppsStage(
    navState: ConsoleNavState,
    modalState: HostModalState,
    deps: HostDeps,
    onUpdateModal: (HostModalState) -> Unit,
    onFocusApp: (InstalledAppItem?) -> Unit,
    onBack: () -> Unit,
) {
    val apps by deps.settingsViewModel.installedApps.collectAsStateWithLifecycle()
    AndroidAppsScreen(
        apps = apps,
        initialCategory = navState.appsInitialCategory,
        actions =
            AppsDrawerActions(
                onLaunchApp = { pkg -> deps.settingsViewModel.buildAppLaunchIntent(pkg)?.let(deps.onLaunchIntent) },
                onTogglePin = deps.settingsViewModel::togglePinnedApp,
                onToggleHidden = deps.settingsViewModel::toggleHiddenApp,
                onSetCategory = deps.settingsViewModel::setAppCategory,
                onBack = onBack,
            ),
        onFocusApp = onFocusApp,
        externalMenuApp = modalState.menuApp,
        onRequestAppOptions = { app -> onUpdateModal(HostModalState(menuApp = app)) },
        onDismissExternalMenu = { onUpdateModal(HostModalState()) },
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
private fun DownloadsStage(
    deps: HostDeps,
    onBack: () -> Unit,
) {
    val downloads by deps.launcherViewModel.downloads.collectAsStateWithLifecycle()
    val liveProgress by deps.launcherViewModel.liveDownloadProgress.collectAsStateWithLifecycle()
    DownloadQueueScreen(
        tasks = downloads,
        liveProgress = liveProgress,
        freeStorageBytes = deps.launcherViewModel.freeStorageBytes(),
        onPause = { deps.launcherViewModel.manageDownload(it, "pause") },
        onResume = { deps.launcherViewModel.manageDownload(it, "resume") },
        onCancel = { deps.launcherViewModel.manageDownload(it, "cancel") },
        onBack = onBack,
    )
}

@Composable
private fun GameDetailStage(
    gameId: String,
    deps: HostDeps,
    onBack: () -> Unit,
) {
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
            actions =
                GameDetailActions(
                    onPrimaryAction = { deps.launcherViewModel.launchOrDownloadGame(current, deps.onLaunchIntent) },
                    onDeleteLocalRom = { deps.launcherViewModel.deleteLocalRom(current.id) },
                    onToggleFavorite = { deps.launcherViewModel.toggleFavorite(current) },
                    onToggleHidden = { deps.launcherViewModel.toggleHidden(current) },
                    onSearchArtwork = { kind -> deps.launcherViewModel.searchArtwork(current, kind) },
                    onSelectArtwork = { cand -> deps.launcherViewModel.applyArtwork(current.id, cand) },
                    onRefreshRa = { deps.launcherViewModel.refreshRaForGame(current) },
                    onSelectEmulator = { emu -> deps.settingsViewModel.updateGameEmulatorOverride(current, emu) },
                    onResetEmulatorToDefault = { deps.settingsViewModel.updateGameEmulatorOverride(current, null) },
                    onBack = onBack,
                ),
        )
    }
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
    val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
    val themes by deps.settingsViewModel.availableThemes.collectAsStateWithLifecycle()
    val emulators by deps.settingsViewModel.detectedEmulators.collectAsStateWithLifecycle()
    val rommState by deps.settingsViewModel.rommConnectionState.collectAsStateWithLifecycle()
    val pcStreamingState by deps.settingsViewModel.pcStreamingState.collectAsStateWithLifecycle()
    val scraperRaState by deps.settingsViewModel.scraperRaState.collectAsStateWithLifecycle()
    val tailscaleStatus by deps.settingsViewModel.tailscaleStatus.collectAsStateWithLifecycle()
    SettingsScreen(
        prefs = prefs,
        availableThemes = themes,
        emulators = emulators,
        diagnostics = deps.settingsViewModel.storageDiagnostics(),
        rommState = rommState,
        pcStreamingState = pcStreamingState,
        scraperRaState = scraperRaState,
        tailscaleStatus = tailscaleStatus,
        initialSection = navState.settingsSection,
        onSelectSection = { section -> onUpdateNav(ConsoleNavReducer.selectSettingsSection(navState, section)) },
        focusState = focusState,
        onUpdateFocusState = onUpdateFocusState,
        actions =
            SettingsActions(
                onSaveRomm = { url, token, trust, tsUrl ->
                    deps.launcherViewModel.clearStatusMessage()
                    deps.settingsViewModel.saveRommConfig(url, token, trust, tsUrl)
                },
                onPairRommCode = { url, code, trust, tsUrl ->
                    deps.launcherViewModel.clearStatusMessage()
                    deps.settingsViewModel.pairRommWithCode(url, code, trust, tsUrl)
                },
                onTestRomm = deps.settingsViewModel::testRommConnection,
                onSyncRommNow = {
                    deps.launcherViewModel.syncAllLibraries(prefs.allowRootSaves, prefs.allowShizukuSaves)
                },
                onDisconnectRomm = deps.settingsViewModel::disconnectRomm,
                onSavePcStreaming = deps.settingsViewModel::savePcStreamingConfig,
                onConnectTailscale = { deps.settingsViewModel.connectTailscale(deps.onLaunchIntent) },
                onDisconnectTailscale = deps.settingsViewModel::disconnectTailscale,
                onOpenTailscaleApp = { deps.settingsViewModel.openTailscaleApp(deps.onLaunchIntent) },
                onSaveScraperRa = deps.settingsViewModel::saveScraperAndRaKeys,
                onSelectTheme = deps.settingsViewModel::selectTheme,
                onUpdatePrefs = deps.settingsViewModel::updatePreferences,
                onRequestHomeRole = deps.onRequestHomeRole,
                onPickRomFolder = deps.onPickRomFolder,
                onPickBiosFolder = deps.onPickBiosFolder,
                onPickThemesFolder = deps.onPickThemesFolder,
                onScanLocalRoms = deps.launcherViewModel::scanLocalRoms,
                onOpenBiosManager = { onUpdateNav(ConsoleNavReducer.selectTab(navState, ConsoleTab.BIOS)) },
                onBack = onBack,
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
    OnboardingWizard(
        detectedEmulatorCount = emulators.count { it.isInstalled },
        selectedRomFolder = prefs.baseRomDisplayName,
        onRequestHomeRole = deps.onRequestHomeRole,
        onPickRomFolder = deps.onPickRomFolder,
        onOpenSettings = {
            deps.settingsViewModel.updatePreferences { it.copy(onboardingCompleted = true) }
            onUpdateNav(ConsoleNavReducer.openSettings(ConsoleNavReducer.finishOnboarding(navState, prefs.defaultStartupTab)))
        },
        onFinish = {
            deps.settingsViewModel.updatePreferences { it.copy(onboardingCompleted = true) }
            onUpdateNav(ConsoleNavReducer.finishOnboarding(navState, prefs.defaultStartupTab))
        },
    )
}

@Composable
private fun ShellOverlays(
    state: ShellUiState,
    prefs: LauncherPreferences,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onDismissModal: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        state.activeBanner?.let { banner ->
            ConsoleSnackbarOverlay(
                banner = banner,
                onDismiss = {
                    deps.launcherViewModel.clearStatusMessage()
                    deps.settingsViewModel.clearMessage()
                },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp, start = 24.dp, end = 24.dp),
            )
        }

        state.activeConflict?.let { conflict ->
            SaveConflictDialog(
                conflict = conflict,
                onResolve = { res ->
                    deps.launcherViewModel.resolveSaveConflict(conflict, res, prefs.allowRootSaves, prefs.allowShizukuSaves)
                },
            )
        }

        state.modalState.quickActionsGame?.let { target ->
            QuickActionsModal(
                game = target,
                callbacks =
                    QuickActionsCallbacks(
                        onLaunchOrDownload = { g -> deps.launcherViewModel.launchOrDownloadGame(g, deps.onLaunchIntent) },
                        onOpenDetails = { g -> onUpdateNav(ConsoleNavReducer.openGameDetail(state.navState, g.id)) },
                        onSyncSavesNow = {
                            deps.launcherViewModel.flushSavesNow(prefs.allowRootSaves, prefs.allowShizukuSaves)
                        },
                        onToggleFavorite = deps.launcherViewModel::toggleFavorite,
                        onDeleteLocalRom = { g -> deps.launcherViewModel.deleteLocalRom(g.id) },
                        onToggleHidden = deps.launcherViewModel::toggleHidden,
                        onDismiss = onDismissModal,
                    ),
            )
        }
    }
}

private fun resolveHintsForState(
    navState: ConsoleNavState,
    settingsFocusState: SettingsFocusState,
    filterEditingFieldKey: String?,
): List<Pair<String, String>> =
    when {
        navState.isSettingsOpen && settingsFocusState.editingFieldKey != null ->
            listOf("BACK" to "Done")
        navState.isSettingsOpen && settingsFocusState.zone == SettingsFocusZone.DETAIL_PANE ->
            listOf(
                "CONFIRM" to "Select / Edit",
                "BACK" to "Categories",
                "L1/R1" to "Categories",
            )
        navState.isSettingsOpen ->
            listOf(
                "CONFIRM" to "Open",
                "BACK" to "Close Settings",
                "L1/R1" to "Categories",
            )
        navState.showFilterBar && filterEditingFieldKey != null ->
            listOf("BACK" to "Done")
        navState.currentDestination is TabDestination.GameDetail ->
            listOf(
                "CONFIRM" to "Select",
                "BACK" to "Back",
                "Start" to "Settings",
            )
        navState.currentDestination == TabDestination.Root(ConsoleTab.SYSTEMS) ->
            listOf(
                "CONFIRM" to "Open System",
                "L1/R1" to "Tabs",
                "X" to "Change Icon",
                "Start" to "Settings",
            )
        navState.currentDestination == TabDestination.Root(ConsoleTab.APPS) ->
            listOf(
                "CONFIRM" to "Launch",
                "L1/R1" to "Tabs",
                "X" to "App Options",
                "Start" to "Settings",
            )
        navState.supportsFilterBar ->
            listOf(
                "CONFIRM" to "Details",
                "BACK" to if (navState.showFilterBar) "Close Filter" else "Back",
                "L1/R1" to "Tabs",
                "X" to "Quick Actions",
                "Y" to "Filter",
                "Start" to "Settings",
            )
        else ->
            listOf(
                "CONFIRM" to "Select",
                "L1/R1" to "Tabs",
                "X" to "Quick Actions",
                "Start" to "Settings",
            )
    }

@Composable
private fun ConsoleSnackbarOverlay(
    banner: StatusBanner,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Snackbar(
        containerColor =
            if (banner.isError) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        contentColor =
            if (banner.isError) {
                MaterialTheme.colorScheme.onErrorContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        modifier = modifier,
        action = { ConsoleTextButton(onClick = onDismiss) { Text("Dismiss") } },
    ) { Text(banner.message) }
}

fun selectLatestBanner(
    first: StatusBanner?,
    second: StatusBanner?,
): StatusBanner? =
    when {
        first == null -> second
        second == null -> first
        second.id >= first.id -> second
        else -> first
    }

@Composable
private fun SaveConflictDialog(
    conflict: SaveConflict,
    onResolve: (ConflictResolution) -> Unit,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val primaryFocus = rememberDialogInitialFocusRequester(conflict.slot)
    AlertDialog(
        onDismissRequest = {},
        modifier = Modifier.consoleDialogKeys(swapNintendo) {},
        title = { Text("Save Sync Conflict Detected") },
        text = {
            Text(
                "Local and server saves diverged for slot '${conflict.slot}'. " +
                    "Rolling local backups are preserved automatically. Choose which version to keep:",
            )
        },
        confirmButton = {
            ConsoleButton(
                onClick = { onResolve(ConflictResolution.BACKUP_BOTH_KEEP_LOCAL) },
                focusRequester = primaryFocus,
            ) {
                Text("Backup Both & Keep Local")
            }
        },
        dismissButton = {
            Column {
                ConsoleOutlinedButton(onClick = { onResolve(ConflictResolution.USE_SERVER) }) { Text("Use Server") }
                ConsoleTextButton(onClick = { onResolve(ConflictResolution.KEEP_LOCAL) }) { Text("Keep Local") }
            }
        },
    )
}
