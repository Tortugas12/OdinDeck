package dev.odindeck.launcher.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.apps.AppCategory
import dev.odindeck.launcher.data.saves.ConflictResolution
import dev.odindeck.launcher.data.saves.SaveConflict
import dev.odindeck.launcher.ui.apps.AndroidAppsScreen
import dev.odindeck.launcher.ui.bios.BiosBrowserScreen
import dev.odindeck.launcher.ui.components.ConsoleHudBar
import dev.odindeck.launcher.ui.components.GamepadHintBar
import dev.odindeck.launcher.ui.components.HeroBackdrop
import dev.odindeck.launcher.ui.components.QuickActionsModal
import dev.odindeck.launcher.ui.detail.GameDetailScreen
import dev.odindeck.launcher.ui.downloads.DownloadQueueScreen
import dev.odindeck.launcher.ui.home.HomeScreen
import dev.odindeck.launcher.ui.input.ConsoleFeedbackManager
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.library.SystemLibraryScreen
import dev.odindeck.launcher.ui.motion.OdinDeckMotion
import dev.odindeck.launcher.ui.onboarding.OnboardingWizard
import dev.odindeck.launcher.ui.settings.SettingsScreen
import dev.odindeck.launcher.ui.streaming.StreamingScreen
import dev.odindeck.launcher.ui.systems.SystemsScreen
import dev.odindeck.launcher.ui.theme.OdinDeckTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow

private data class NavGraphDeps(
    val navController: NavHostController,
    val showFilterBar: Boolean,
    val onToggleFilterBar: () -> Unit,
    val onLaunchIntent: (Intent) -> Unit,
    val onRequestHomeRole: () -> Unit,
    val onPickRomFolder: () -> Unit,
    val onPickBiosFolder: () -> Unit,
    val onPickThemesFolder: () -> Unit,
    val onPickSystemIcon: (platformId: String, slug: String) -> Unit,
    val launcherViewModel: LauncherViewModel,
    val settingsViewModel: SettingsViewModel,
)

private data class ShellUiState(
    val heroUrl: String?,
    val startDestination: String,
    val currentRoute: String,
    val activeTab: ConsoleTab,
    val isSyncing: Boolean,
    val activeDownloadCount: Int,
    val swapNintendoButtons: Boolean,
    val activeBanner: StatusBanner?,
    val activeConflict: SaveConflict?,
    val quickActionsGame: GameItem?,
)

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
    val prefs by settingsViewModel.preferences.collectAsStateWithLifecycle()
    val themePack by settingsViewModel.activeThemePack.collectAsStateWithLifecycle()
    val focusedGame by launcherViewModel.focusedGame.collectAsStateWithLifecycle()
    val feedback = remember { ConsoleFeedbackManager() }
    val rootView = LocalView.current
    val navController = rememberNavController()
    val currentBackStack by navController.currentBackStackEntryAsState()
    val currentRoute = currentBackStack?.destination?.route ?: ConsoleRoutes.HOME
    var showFilterBar by remember { mutableStateOf(false) }
    var quickActionsGame by remember { mutableStateOf<GameItem?>(null) }

    val navigateTab: (ConsoleTab) -> Unit = { tab ->
        showFilterBar = false
        feedback.onTabSwitch(rootView, prefs.hapticsEnabled, prefs.sfxEnabled)
        navigateToConsoleTab(tab, navController)
    }
    val performBack: () -> Unit = {
        executeBackAction(
            hasQuickActionsOpen = quickActionsGame != null,
            showFilterBar = showFilterBar,
            currentRoute = currentRoute,
            onDismissQuickActions = { quickActionsGame = null },
            onCloseFilterBar = { showFilterBar = false },
            onPopBackStack = { navController.popBackStack() },
            onBackFeedback = { feedback.onBack(rootView, prefs.hapticsEnabled, prefs.sfxEnabled) },
        )
    }
    val deps =
        NavGraphDeps(
            navController,
            showFilterBar,
            { showFilterBar = !showFilterBar },
            onLaunchIntent,
            onRequestHomeRole,
            onPickRomFolder,
            onPickBiosFolder,
            onPickThemesFolder,
            onPickSystemIcon,
            launcherViewModel,
            settingsViewModel,
        )
    val shellState =
        collectShellUiState(
            prefs = prefs,
            currentRoute = currentRoute,
            quickActionsGame = quickActionsGame,
            launcherViewModel = launcherViewModel,
            settingsViewModel = settingsViewModel,
        )

    BackHandler(enabled = currentRoute != ConsoleRoutes.ONBOARDING) { performBack() }
    OdinDeckSideEffects(
        deps = deps,
        shellState = shellState,
        resumeEvents = resumeEvents,
        gamepadActions = gamepadActions,
        focusedGame = focusedGame,
        prefs = prefs,
        feedback = feedback,
        onSelectTab = navigateTab,
        onOpenQuickActions = { quickActionsGame = it },
        onBack = performBack,
    )

    OdinDeckTheme(themePack = themePack) {
        OdinDeckShell(
            deps = deps,
            state = shellState,
            onSelectTab = navigateTab,
            onOpenSettings = { navController.navigate(ConsoleRoutes.settingsRoute()) },
            onDismissBanner = {
                launcherViewModel.clearStatusMessage()
                settingsViewModel.clearMessage()
            },
            onResolveConflict = { conflict, res ->
                launcherViewModel.resolveSaveConflict(conflict, res, prefs.allowRootSaves, prefs.allowShizukuSaves)
            },
            quickActionsCallbacks =
                buildQuickActionsCallbacks(
                    navController,
                    launcherViewModel,
                    prefs.allowRootSaves,
                    prefs.allowShizukuSaves,
                    onLaunchIntent,
                ) { quickActionsGame = null },
        )
    }
}

@Composable
private fun collectShellUiState(
    prefs: dev.odindeck.launcher.data.theme.LauncherPreferences,
    currentRoute: String,
    quickActionsGame: GameItem?,
    launcherViewModel: LauncherViewModel,
    settingsViewModel: SettingsViewModel,
): ShellUiState {
    val heroUrl by launcherViewModel.heroUrl.collectAsStateWithLifecycle()
    val isSyncing by launcherViewModel.isSyncing.collectAsStateWithLifecycle()
    val liveDownloads by launcherViewModel.liveDownloadProgress.collectAsStateWithLifecycle()
    val launcherBanner by launcherViewModel.statusBanner.collectAsStateWithLifecycle()
    val settingsBanner by settingsViewModel.statusBanner.collectAsStateWithLifecycle()
    val activeConflict by launcherViewModel.activeSaveConflict.collectAsStateWithLifecycle()
    return ShellUiState(
        heroUrl = heroUrl,
        startDestination = ConsoleNavigation.resolveStartDestination(prefs.onboardingCompleted, prefs.defaultStartupTab),
        currentRoute = currentRoute,
        activeTab = ConsoleNavigation.resolveActiveTab(currentRoute),
        isSyncing = isSyncing,
        activeDownloadCount = liveDownloads.size,
        swapNintendoButtons = prefs.swapNintendoButtons,
        activeBanner = selectLatestBanner(launcherBanner, settingsBanner),
        activeConflict = activeConflict,
        quickActionsGame = quickActionsGame,
    )
}

private fun executeBackAction(
    hasQuickActionsOpen: Boolean,
    showFilterBar: Boolean,
    currentRoute: String,
    onDismissQuickActions: () -> Unit,
    onCloseFilterBar: () -> Unit,
    onPopBackStack: () -> Unit,
    onBackFeedback: () -> Unit,
) {
    when (ConsoleNavigation.resolveBackAction(hasQuickActionsOpen, showFilterBar, currentRoute)) {
        BackResolution.DISMISS_QUICK_ACTIONS -> {
            onBackFeedback()
            onDismissQuickActions()
        }
        BackResolution.CLOSE_FILTER_BAR -> {
            onBackFeedback()
            onCloseFilterBar()
        }
        BackResolution.POP_BACK_STACK -> {
            onBackFeedback()
            onPopBackStack()
        }
        BackResolution.CONSUME_ON_TAB_ROOT -> Unit
    }
}

private fun buildQuickActionsCallbacks(
    navController: NavHostController,
    launcherViewModel: LauncherViewModel,
    allowRootSaves: Boolean,
    allowShizukuSaves: Boolean,
    onLaunchIntent: (Intent) -> Unit,
    onDismiss: () -> Unit,
): QuickActionsCallbacks =
    QuickActionsCallbacks(
        onLaunchOrDownload = { g -> launcherViewModel.launchOrDownloadGame(g, onLaunchIntent) },
        onOpenDetails = { g -> navController.navigate("detail/${g.id}") },
        onSyncSavesNow = { launcherViewModel.flushSavesNow(allowRootSaves, allowShizukuSaves) },
        onToggleFavorite = launcherViewModel::toggleFavorite,
        onDeleteLocalRom = { g -> launcherViewModel.deleteLocalRom(g.id) },
        onToggleHidden = launcherViewModel::toggleHidden,
        onDismiss = onDismiss,
    )

@Composable
private fun OdinDeckSideEffects(
    deps: NavGraphDeps,
    shellState: ShellUiState,
    resumeEvents: SharedFlow<Long>,
    gamepadActions: SharedFlow<GamepadAction>,
    focusedGame: GameItem?,
    prefs: dev.odindeck.launcher.data.theme.LauncherPreferences,
    feedback: ConsoleFeedbackManager,
    onSelectTab: (ConsoleTab) -> Unit,
    onOpenQuickActions: (GameItem) -> Unit,
    onBack: () -> Unit,
) {
    val rootView = LocalView.current
    LaunchedEffect(shellState.activeBanner?.id) {
        val banner = shellState.activeBanner ?: return@LaunchedEffect
        if (banner.isError) feedback.onError(rootView, prefs.hapticsEnabled, prefs.sfxEnabled)
        delay(4_000L)
        deps.launcherViewModel.clearStatusMessage()
        deps.settingsViewModel.clearMessage()
    }
    LaunchedEffect(resumeEvents) {
        resumeEvents.collect { nowMs ->
            deps.launcherViewModel.onAppResumedFromGame(
                nowMs = nowMs,
                allowRoot = prefs.allowRootSaves,
                allowShizuku = prefs.allowShizukuSaves,
                isRaHardcoreActive = prefs.raHardcoreGuard,
            )
        }
    }
    LaunchedEffect(
        gamepadActions,
        shellState.currentRoute,
        shellState.activeTab,
        focusedGame,
        deps.showFilterBar,
        shellState.quickActionsGame,
    ) {
        gamepadActions.collect { action ->
            handleGlobalGamepadAction(
                action = action,
                currentRoute = shellState.currentRoute,
                activeTab = shellState.activeTab,
                focusedGame = focusedGame,
                navController = deps.navController,
                onSelectTab = onSelectTab,
                onOpenQuickActions = onOpenQuickActions,
                onToggleFilter = deps.onToggleFilterBar,
                onBack = onBack,
                onConfirmFeedback = { feedback.onConfirm(rootView, prefs.hapticsEnabled, prefs.sfxEnabled) },
            )
        }
    }
}

@Composable
private fun OdinDeckShell(
    deps: NavGraphDeps,
    state: ShellUiState,
    onSelectTab: (ConsoleTab) -> Unit,
    onOpenSettings: () -> Unit,
    onDismissBanner: () -> Unit,
    onResolveConflict: (SaveConflict, ConflictResolution) -> Unit,
    quickActionsCallbacks: QuickActionsCallbacks,
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            HeroBackdrop(heroUrl = state.heroUrl)
            Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                if (state.currentRoute in ConsoleRoutes.HUD_VISIBLE_ROUTES) {
                    ConsoleHudBar(
                        activeTab = state.activeTab,
                        isSyncing = state.isSyncing,
                        activeDownloadCount = state.activeDownloadCount,
                        onSelectTab = onSelectTab,
                        onOpenSettings = onOpenSettings,
                    )
                }
                NavHost(
                    navController = deps.navController,
                    startDestination = state.startDestination,
                    enterTransition = { OdinDeckMotion.tabEnter(forward = true) },
                    exitTransition = { OdinDeckMotion.tabExit(forward = true) },
                    popEnterTransition = { OdinDeckMotion.tabEnter(forward = false) },
                    popExitTransition = { OdinDeckMotion.tabExit(forward = false) },
                    modifier = Modifier.weight(1f),
                ) {
                    addPrimaryRoutes(deps)
                    addDetailRoute(deps)
                    addStreamingAndSystemsRoutes(deps)
                    addUtilityRoutes(deps)
                    addSettingsAndBiosRoutes(deps)
                }
                GamepadHintBar(
                    swapNintendoButtons = state.swapNintendoButtons,
                    hints =
                        listOf(
                            "CONFIRM" to "Select",
                            "BACK" to "Back",
                            "L1/R1" to "Tabs",
                            "X" to "Quick Actions",
                            "Y" to "Filter",
                            "Start" to "Settings",
                        ),
                )
            }

            state.activeBanner?.let { banner ->
                ConsoleSnackbarOverlay(
                    banner = banner,
                    onDismiss = onDismissBanner,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp, start = 24.dp, end = 24.dp),
                )
            }

            state.activeConflict?.let { conflict ->
                SaveConflictDialog(conflict = conflict, onResolve = { res -> onResolveConflict(conflict, res) })
            }

            state.quickActionsGame?.let { target ->
                QuickActionsModal(game = target, callbacks = quickActionsCallbacks)
            }
        }
    }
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
        action = { TextButton(onClick = onDismiss) { Text("Dismiss") } },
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

private fun navigateToConsoleTab(
    tab: ConsoleTab,
    navController: NavHostController,
) {
    val dest = ConsoleRoutes.navigationRouteForTab(tab)
    navController.navigate(dest) {
        popUpTo(navController.graph.startDestinationId) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

private fun handleGlobalGamepadAction(
    action: GamepadAction,
    currentRoute: String,
    activeTab: ConsoleTab,
    focusedGame: GameItem?,
    navController: NavHostController,
    onSelectTab: (ConsoleTab) -> Unit,
    onOpenQuickActions: (GameItem) -> Unit,
    onToggleFilter: () -> Unit,
    onBack: () -> Unit,
    onConfirmFeedback: () -> Unit,
) {
    when (action) {
        GamepadAction.FILTER_BAR -> {
            onConfirmFeedback()
            onToggleFilter()
        }
        GamepadAction.QUICK_SETTINGS -> {
            onConfirmFeedback()
            if (currentRoute != ConsoleRoutes.SETTINGS) navController.navigate(ConsoleRoutes.settingsRoute())
        }
        GamepadAction.QUICK_MENU -> {
            onConfirmFeedback()
            if (currentRoute != ConsoleRoutes.APPS) navController.navigate(ConsoleRoutes.appsRoute(null))
        }
        GamepadAction.PREV_TAB, GamepadAction.NEXT_TAB -> {
            if (currentRoute in ConsoleRoutes.HUD_VISIBLE_ROUTES) {
                val next = ConsoleNavigation.cycleTab(activeTab, forward = action == GamepadAction.NEXT_TAB)
                onSelectTab(next)
            }
        }
        GamepadAction.QUICK_ACTIONS -> {
            if (focusedGame != null && currentRoute != ConsoleRoutes.DETAIL) {
                onConfirmFeedback()
                onOpenQuickActions(focusedGame)
            }
        }
        GamepadAction.BACK -> onBack()
        GamepadAction.CONFIRM -> Unit
    }
}

private fun NavGraphBuilder.addPrimaryRoutes(deps: NavGraphDeps) {
    composable(ConsoleRoutes.HOME) {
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
                        deps.navController.navigate(ConsoleRoutes.systemCatalogRoute(p.id))
                    },
                    onOpenGame = { g -> deps.navController.navigate("detail/${g.id}") },
                    onQuickResumeGame = { g -> deps.launcherViewModel.launchOrDownloadGame(g, deps.onLaunchIntent) },
                    onFocusGame = deps.launcherViewModel::updateFocusedGame,
                    onFocusHero = deps.launcherViewModel::updateFocusedHero,
                    onLaunchApp = { pkg -> deps.settingsViewModel.buildAppLaunchIntent(pkg)?.let(deps.onLaunchIntent) },
                    onOpenAppsCategory = { cat -> deps.navController.navigate(ConsoleRoutes.appsRoute(cat)) },
                    onOpenDownloads = { deps.navController.navigate(ConsoleRoutes.DOWNLOADS) },
                    onOpenSettings = { deps.navController.navigate(ConsoleRoutes.settingsRoute()) },
                    onSyncNow = { deps.launcherViewModel.syncAllLibraries(prefs.allowRootSaves, prefs.allowShizukuSaves) },
                    onWakePc = deps.launcherViewModel::wakePcHost,
                ),
        )
    }
    composable(ConsoleRoutes.ALL_GAMES) {
        val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
        val games by deps.launcherViewModel.allFilteredGames.collectAsStateWithLifecycle()
        val filter by deps.launcherViewModel.filterState.collectAsStateWithLifecycle()
        SystemLibraryScreen(
            platform = null,
            games = games,
            filter = filter,
            showFilterBar = deps.showFilterBar,
            onToggleFilterBar = deps.onToggleFilterBar,
            onFilterChange = deps.launcherViewModel::updateFilter,
            onOpenGame = { g -> deps.navController.navigate("detail/${g.id}") },
            onFocusGame = deps.launcherViewModel::updateFocusedGame,
            onSyncNow = { deps.launcherViewModel.syncAllLibraries(prefs.allowRootSaves, prefs.allowShizukuSaves) },
            onBack = { deps.navController.popBackStack() },
            showBackButton = false,
        )
    }
}

private fun NavGraphBuilder.addDetailRoute(deps: NavGraphDeps) {
    composable(
        route = ConsoleRoutes.DETAIL,
        enterTransition = { OdinDeckMotion.detailEnter() },
        exitTransition = { OdinDeckMotion.detailExit() },
        popEnterTransition = { OdinDeckMotion.detailEnter() },
        popExitTransition = { OdinDeckMotion.detailExit() },
    ) { entry ->
        val gameId = entry.arguments?.getString("gameId").orEmpty()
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
                        onBack = { deps.navController.popBackStack() },
                    ),
            )
        }
    }
}

private fun NavGraphBuilder.addStreamingAndSystemsRoutes(deps: NavGraphDeps) {
    composable(ConsoleRoutes.SYSTEMS) {
        val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
        val platforms by deps.launcherViewModel.platforms.collectAsStateWithLifecycle()
        SystemsScreen(
            platforms = platforms.filter { it.sourceType != SourceType.PLAYNITE_PC },
            onOpenPlatform = { p ->
                deps.launcherViewModel.selectPlatform(p.id)
                deps.navController.navigate(ConsoleRoutes.systemCatalogRoute(p.id))
            },
            onPickSystemIcon = { p ->
                deps.onPickSystemIcon(p.id, p.fsSlug.ifBlank { p.slug })
            },
            onResetSystemIcon = deps.launcherViewModel::resetCustomSystemIcon,
            onSyncNow = { deps.launcherViewModel.syncAllLibraries(prefs.allowRootSaves, prefs.allowShizukuSaves) },
        )
    }
    composable(ConsoleRoutes.SYSTEM_CATALOG) { entry ->
        val platformId = entry.arguments?.getString("platformId").orEmpty()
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
            showFilterBar = deps.showFilterBar,
            onToggleFilterBar = deps.onToggleFilterBar,
            onFilterChange = deps.launcherViewModel::updateFilter,
            onOpenGame = { g -> deps.navController.navigate("detail/${g.id}") },
            onFocusGame = deps.launcherViewModel::updateFocusedGame,
            onSyncNow = { deps.launcherViewModel.syncAllLibraries(prefs.allowRootSaves, prefs.allowShizukuSaves) },
            onBack = { deps.navController.popBackStack() },
        )
    }
    composable(ConsoleRoutes.STREAMING) {
        val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
        val isConfigured by deps.settingsViewModel.pcStreamingConfigured.collectAsStateWithLifecycle()
        val platforms by deps.launcherViewModel.platforms.collectAsStateWithLifecycle()
        val streamingGames by deps.launcherViewModel.streamingGames.collectAsStateWithLifecycle()
        val filter by deps.launcherViewModel.filterState.collectAsStateWithLifecycle()
        val pcPlatform = remember(platforms) { platforms.firstOrNull { it.sourceType == SourceType.PLAYNITE_PC } }
        StreamingScreen(
            isConfigured = isConfigured,
            pcPlatform = pcPlatform,
            games = streamingGames,
            filter = filter,
            showFilterBar = deps.showFilterBar,
            actions =
                StreamingActions(
                    onToggleFilterBar = deps.onToggleFilterBar,
                    onFilterChange = deps.launcherViewModel::updateFilter,
                    onOpenGame = { g -> deps.navController.navigate("detail/${g.id}") },
                    onFocusGame = deps.launcherViewModel::updateFocusedGame,
                    onWakePc = deps.launcherViewModel::wakePcHost,
                    onSyncNow = { deps.launcherViewModel.syncAllLibraries(prefs.allowRootSaves, prefs.allowShizukuSaves) },
                    onOpenStreamingSettings = {
                        deps.navController.navigate(ConsoleRoutes.settingsRoute(ConsoleRoutes.SECTION_PC_STREAMING))
                    },
                ),
        )
    }
}

private fun NavGraphBuilder.addUtilityRoutes(deps: NavGraphDeps) {
    composable(ConsoleRoutes.ONBOARDING) {
        val emulators by deps.settingsViewModel.detectedEmulators.collectAsStateWithLifecycle()
        val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
        OnboardingWizard(
            detectedEmulatorCount = emulators.count { it.isInstalled },
            selectedRomFolder = prefs.baseRomDisplayName,
            onRequestHomeRole = deps.onRequestHomeRole,
            onPickRomFolder = deps.onPickRomFolder,
            onOpenSettings = { deps.navController.navigate(ConsoleRoutes.settingsRoute()) },
            onFinish = {
                deps.settingsViewModel.updatePreferences { it.copy(onboardingCompleted = true) }
                val dest = ConsoleNavigation.resolveStartDestination(true, prefs.defaultStartupTab)
                deps.navController.navigate(dest) { popUpTo(ConsoleRoutes.ONBOARDING) { inclusive = true } }
            },
        )
    }
    composable(ConsoleRoutes.DOWNLOADS) {
        val downloads by deps.launcherViewModel.downloads.collectAsStateWithLifecycle()
        val liveProgress by deps.launcherViewModel.liveDownloadProgress.collectAsStateWithLifecycle()
        DownloadQueueScreen(
            tasks = downloads,
            liveProgress = liveProgress,
            freeStorageBytes = deps.launcherViewModel.freeStorageBytes(),
            onPause = { deps.launcherViewModel.manageDownload(it, "pause") },
            onResume = { deps.launcherViewModel.manageDownload(it, "resume") },
            onCancel = { deps.launcherViewModel.manageDownload(it, "cancel") },
            onBack = { deps.navController.popBackStack() },
        )
    }
    composable(
        route = ConsoleRoutes.APPS,
        arguments =
            listOf(
                navArgument("category") {
                    type = NavType.StringType
                    defaultValue = "ALL"
                },
            ),
    ) { entry ->
        val apps by deps.settingsViewModel.installedApps.collectAsStateWithLifecycle()
        val rawCat = entry.arguments?.getString("category")
        val initialCategory = rawCat?.let { runCatching { AppCategory.valueOf(it) }.getOrNull() }
        AndroidAppsScreen(
            apps = apps,
            initialCategory = initialCategory,
            actions =
                AppsDrawerActions(
                    onLaunchApp = { pkg -> deps.settingsViewModel.buildAppLaunchIntent(pkg)?.let(deps.onLaunchIntent) },
                    onTogglePin = deps.settingsViewModel::togglePinnedApp,
                    onToggleHidden = deps.settingsViewModel::toggleHiddenApp,
                    onSetCategory = deps.settingsViewModel::setAppCategory,
                    onBack = { deps.navController.popBackStack() },
                ),
        )
    }
}

private fun NavGraphBuilder.addSettingsAndBiosRoutes(deps: NavGraphDeps) {
    composable(ConsoleRoutes.BIOS) {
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
                    onBack = { deps.navController.popBackStack() },
                ),
        )
    }
    composable(
        route = ConsoleRoutes.SETTINGS,
        arguments =
            listOf(
                navArgument("section") {
                    type = NavType.StringType
                    defaultValue = ConsoleRoutes.SECTION_ROMM_BIOS
                },
            ),
    ) { entry ->
        val initialSection = entry.arguments?.getString("section")
        val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
        val themes by deps.settingsViewModel.availableThemes.collectAsStateWithLifecycle()
        val emulators by deps.settingsViewModel.detectedEmulators.collectAsStateWithLifecycle()
        val rommState by deps.settingsViewModel.rommConnectionState.collectAsStateWithLifecycle()
        SettingsScreen(
            prefs = prefs,
            availableThemes = themes,
            emulators = emulators,
            diagnostics = deps.settingsViewModel.storageDiagnostics(),
            rommState = rommState,
            initialSection = initialSection,
            actions =
                SettingsActions(
                    onSaveRomm = { url, token, trust ->
                        deps.launcherViewModel.clearStatusMessage()
                        deps.settingsViewModel.saveRommConfig(url, token, trust)
                    },
                    onPairRommCode = { url, code, trust ->
                        deps.launcherViewModel.clearStatusMessage()
                        deps.settingsViewModel.pairRommWithCode(url, code, trust)
                    },
                    onTestRomm = deps.settingsViewModel::testRommConnection,
                    onSyncRommNow = {
                        deps.launcherViewModel.syncAllLibraries(prefs.allowRootSaves, prefs.allowShizukuSaves)
                    },
                    onDisconnectRomm = deps.settingsViewModel::disconnectRomm,
                    onSavePcStreaming = deps.settingsViewModel::savePcStreamingConfig,
                    onSaveScraperRa = deps.settingsViewModel::saveScraperAndRaKeys,
                    onSelectTheme = deps.settingsViewModel::selectTheme,
                    onUpdatePrefs = deps.settingsViewModel::updatePreferences,
                    onRequestHomeRole = deps.onRequestHomeRole,
                    onPickRomFolder = deps.onPickRomFolder,
                    onPickBiosFolder = deps.onPickBiosFolder,
                    onPickThemesFolder = deps.onPickThemesFolder,
                    onScanLocalRoms = deps.launcherViewModel::scanLocalRoms,
                    onOpenBiosManager = { deps.navController.navigate(ConsoleRoutes.BIOS) },
                    onBack = { deps.navController.popBackStack() },
                ),
        )
    }
}

@Composable
private fun SaveConflictDialog(
    conflict: SaveConflict,
    onResolve: (ConflictResolution) -> Unit,
) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Save Sync Conflict Detected") },
        text = {
            Text(
                "Local and server saves diverged for slot '${conflict.slot}'. " +
                    "Rolling local backups are preserved automatically. Choose which version to keep:",
            )
        },
        confirmButton = {
            Button(onClick = { onResolve(ConflictResolution.BACKUP_BOTH_KEEP_LOCAL) }) {
                Text("Backup Both & Keep Local")
            }
        },
        dismissButton = {
            Column {
                OutlinedButton(onClick = { onResolve(ConflictResolution.USE_SERVER) }) { Text("Use Server") }
                TextButton(onClick = { onResolve(ConflictResolution.KEEP_LOCAL) }) { Text("Keep Local") }
            }
        },
    )
}
