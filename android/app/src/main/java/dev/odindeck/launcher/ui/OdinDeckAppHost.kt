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
import dev.odindeck.launcher.ui.theme.OdinDeckTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow

private object Routes {
    const val HOME = "home"
    const val LIBRARY = "library"
    const val DETAIL = "detail/{gameId}"
    const val DOWNLOADS = "downloads"
    const val APPS = "apps?category={category}"
    const val BIOS = "bios"
    const val SETTINGS = "settings"
    const val ONBOARDING = "onboarding"

    fun appsRoute(category: AppCategory? = null): String = if (category == null) "apps?category=ALL" else "apps?category=${category.name}"

    val HUD_VISIBLE_ROUTES = setOf(HOME, LIBRARY, APPS, BIOS, DOWNLOADS)
}

private data class NavGraphDeps(
    val navController: NavHostController,
    val showFilterBar: Boolean,
    val onToggleFilterBar: () -> Unit,
    val onLaunchIntent: (Intent) -> Unit,
    val onRequestHomeRole: () -> Unit,
    val onPickRomFolder: () -> Unit,
    val onPickBiosFolder: () -> Unit,
    val onPickThemesFolder: () -> Unit,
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
    launcherViewModel: LauncherViewModel = hiltViewModel(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
    val prefs by settingsViewModel.preferences.collectAsStateWithLifecycle()
    val themePack by settingsViewModel.activeThemePack.collectAsStateWithLifecycle()
    val heroUrl by launcherViewModel.heroUrl.collectAsStateWithLifecycle()
    val focusedGame by launcherViewModel.focusedGame.collectAsStateWithLifecycle()
    val platforms by launcherViewModel.platforms.collectAsStateWithLifecycle()
    val selectedPlatformId by launcherViewModel.selectedPlatformId.collectAsStateWithLifecycle()
    val isSyncing by launcherViewModel.isSyncing.collectAsStateWithLifecycle()
    val liveDownloads by launcherViewModel.liveDownloadProgress.collectAsStateWithLifecycle()
    val launcherBanner by launcherViewModel.statusBanner.collectAsStateWithLifecycle()
    val settingsBanner by settingsViewModel.statusBanner.collectAsStateWithLifecycle()
    val activeConflict by launcherViewModel.activeSaveConflict.collectAsStateWithLifecycle()

    val feedback = remember { ConsoleFeedbackManager() }
    val rootView = LocalView.current
    val navController = rememberNavController()
    val currentBackStack by navController.currentBackStackEntryAsState()
    val currentRoute = currentBackStack?.destination?.route ?: Routes.HOME
    var showFilterBar by remember { mutableStateOf(false) }
    var quickActionsGame by remember { mutableStateOf<GameItem?>(null) }

    val pcPlatformId = remember(platforms) { platforms.firstOrNull { it.sourceType == SourceType.PLAYNITE_PC }?.id }
    val activeTab = resolveActiveTab(currentRoute, selectedPlatformId, pcPlatformId)
    val activeBanner = selectLatestBanner(launcherBanner, settingsBanner)
    val navigateTab: (ConsoleTab) -> Unit = { tab ->
        feedback.onTabSwitch(rootView, prefs.hapticsEnabled, prefs.sfxEnabled)
        navigateToConsoleTab(tab, pcPlatformId, launcherViewModel, navController)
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
            launcherViewModel,
            settingsViewModel,
        )
    val shellState =
        ShellUiState(
            heroUrl = heroUrl,
            startDestination = if (prefs.onboardingCompleted) Routes.HOME else Routes.ONBOARDING,
            currentRoute = currentRoute,
            activeTab = activeTab,
            isSyncing = isSyncing,
            activeDownloadCount = liveDownloads.size,
            swapNintendoButtons = prefs.swapNintendoButtons,
            activeBanner = activeBanner,
            activeConflict = activeConflict,
            quickActionsGame = quickActionsGame,
        )

    BackHandler(enabled = currentRoute == Routes.HOME && quickActionsGame == null) { /* Home root */ }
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
    )

    OdinDeckTheme(themePack = themePack) {
        OdinDeckShell(
            deps = deps,
            state = shellState,
            onSelectTab = navigateTab,
            onOpenSettings = { navController.navigate(Routes.SETTINGS) },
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
    LaunchedEffect(gamepadActions, shellState.currentRoute, shellState.activeTab, focusedGame) {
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
                onBackFeedback = { feedback.onBack(rootView, prefs.hapticsEnabled, prefs.sfxEnabled) },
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
                if (state.currentRoute in Routes.HUD_VISIBLE_ROUTES) {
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

private fun resolveActiveTab(
    currentRoute: String,
    selectedPlatformId: String?,
    pcPlatformId: String?,
): ConsoleTab =
    when (currentRoute) {
        Routes.HOME -> ConsoleTab.HOME
        Routes.LIBRARY ->
            if (!pcPlatformId.isNullOrBlank() && selectedPlatformId == pcPlatformId) {
                ConsoleTab.PC
            } else {
                ConsoleTab.SYSTEMS
            }
        Routes.APPS -> ConsoleTab.APPS
        Routes.BIOS -> ConsoleTab.BIOS
        Routes.DOWNLOADS -> ConsoleTab.DOWNLOADS
        else -> ConsoleTab.HOME
    }

private fun navigateToConsoleTab(
    tab: ConsoleTab,
    pcPlatformId: String?,
    launcherViewModel: LauncherViewModel,
    navController: NavHostController,
) {
    val dest =
        when (tab) {
            ConsoleTab.HOME -> Routes.HOME
            ConsoleTab.SYSTEMS -> {
                launcherViewModel.selectPlatform(null)
                Routes.LIBRARY
            }
            ConsoleTab.PC -> {
                launcherViewModel.selectPlatform(pcPlatformId)
                Routes.LIBRARY
            }
            ConsoleTab.APPS -> Routes.appsRoute(null)
            ConsoleTab.BIOS -> Routes.BIOS
            ConsoleTab.DOWNLOADS -> Routes.DOWNLOADS
        }
    navController.navigate(dest) {
        popUpTo(Routes.HOME) { saveState = true }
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
    onBackFeedback: () -> Unit,
    onConfirmFeedback: () -> Unit,
) {
    when (action) {
        GamepadAction.FILTER_BAR -> {
            onConfirmFeedback()
            onToggleFilter()
        }
        GamepadAction.QUICK_SETTINGS -> {
            onConfirmFeedback()
            if (currentRoute != Routes.SETTINGS) navController.navigate(Routes.SETTINGS)
        }
        GamepadAction.QUICK_MENU -> {
            onConfirmFeedback()
            if (currentRoute != Routes.APPS) navController.navigate(Routes.appsRoute(null))
        }
        GamepadAction.PREV_TAB, GamepadAction.NEXT_TAB -> {
            if (currentRoute in Routes.HUD_VISIBLE_ROUTES) {
                val tabs = ConsoleTab.entries
                val delta = if (action == GamepadAction.NEXT_TAB) 1 else -1
                val next = tabs[(activeTab.ordinal + delta + tabs.size) % tabs.size]
                onSelectTab(next)
            }
        }
        GamepadAction.QUICK_ACTIONS -> {
            if (focusedGame != null && currentRoute != Routes.DETAIL) {
                onConfirmFeedback()
                onOpenQuickActions(focusedGame)
            }
        }
        GamepadAction.BACK -> {
            if (currentRoute != Routes.HOME) {
                onBackFeedback()
                navController.popBackStack()
            }
        }
        GamepadAction.CONFIRM -> Unit
    }
}

private fun NavGraphBuilder.addPrimaryRoutes(deps: NavGraphDeps) {
    composable(Routes.HOME) {
        val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
        val platforms by deps.launcherViewModel.platforms.collectAsStateWithLifecycle()
        val recentGames by deps.launcherViewModel.recentGames.collectAsStateWithLifecycle()
        val apps by deps.settingsViewModel.installedApps.collectAsStateWithLifecycle()
        val isSyncing by deps.launcherViewModel.isSyncing.collectAsStateWithLifecycle()
        HomeScreen(
            platforms = platforms,
            recentGames = recentGames,
            installedApps = apps,
            isSyncing = isSyncing,
            actions =
                HomeActions(
                    onOpenPlatform = { p ->
                        deps.launcherViewModel.selectPlatform(p.id)
                        deps.navController.navigate(Routes.LIBRARY)
                    },
                    onOpenGame = { g -> deps.navController.navigate("detail/${g.id}") },
                    onQuickResumeGame = { g -> deps.launcherViewModel.launchOrDownloadGame(g, deps.onLaunchIntent) },
                    onFocusGame = deps.launcherViewModel::updateFocusedGame,
                    onFocusHero = deps.launcherViewModel::updateFocusedHero,
                    onLaunchApp = { pkg -> deps.settingsViewModel.buildAppLaunchIntent(pkg)?.let(deps.onLaunchIntent) },
                    onOpenAppsCategory = { cat -> deps.navController.navigate(Routes.appsRoute(cat)) },
                    onOpenDownloads = { deps.navController.navigate(Routes.DOWNLOADS) },
                    onOpenSettings = { deps.navController.navigate(Routes.SETTINGS) },
                    onSyncNow = { deps.launcherViewModel.syncAllLibraries(prefs.allowRootSaves, prefs.allowShizukuSaves) },
                    onWakePc = deps.launcherViewModel::wakePcHost,
                ),
        )
    }
    composable(Routes.LIBRARY) {
        val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
        val platforms by deps.launcherViewModel.platforms.collectAsStateWithLifecycle()
        val selectedPlatformId by deps.launcherViewModel.selectedPlatformId.collectAsStateWithLifecycle()
        val games by deps.launcherViewModel.filteredPlatformGames.collectAsStateWithLifecycle()
        val filter by deps.launcherViewModel.filterState.collectAsStateWithLifecycle()
        SystemLibraryScreen(
            platform = platforms.firstOrNull { it.id == selectedPlatformId },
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
    composable(
        route = Routes.DETAIL,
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
            GameDetailScreen(
                game = current,
                achievements = achievements,
                artworkCandidates = artworkCandidates,
                actions =
                    GameDetailActions(
                        onPrimaryAction = { deps.launcherViewModel.launchOrDownloadGame(current, deps.onLaunchIntent) },
                        onDeleteLocalRom = { deps.launcherViewModel.deleteLocalRom(current.id) },
                        onToggleFavorite = { deps.launcherViewModel.toggleFavorite(current) },
                        onToggleHidden = { deps.launcherViewModel.toggleHidden(current) },
                        onSearchArtwork = { kind -> deps.launcherViewModel.searchArtwork(current, kind) },
                        onSelectArtwork = { cand -> deps.launcherViewModel.applyArtwork(current.id, cand) },
                        onRefreshRa = { deps.launcherViewModel.refreshRaForGame(current) },
                        onBack = { deps.navController.popBackStack() },
                    ),
            )
        }
    }
}

private fun NavGraphBuilder.addUtilityRoutes(deps: NavGraphDeps) {
    composable(Routes.ONBOARDING) {
        val emulators by deps.settingsViewModel.detectedEmulators.collectAsStateWithLifecycle()
        val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
        OnboardingWizard(
            detectedEmulatorCount = emulators.count { it.isInstalled },
            selectedRomFolder = prefs.baseRomDisplayName,
            onRequestHomeRole = deps.onRequestHomeRole,
            onPickRomFolder = deps.onPickRomFolder,
            onOpenSettings = { deps.navController.navigate(Routes.SETTINGS) },
            onFinish = {
                deps.settingsViewModel.updatePreferences { it.copy(onboardingCompleted = true) }
                deps.navController.navigate(Routes.HOME) { popUpTo(Routes.ONBOARDING) { inclusive = true } }
            },
        )
    }
    composable(Routes.DOWNLOADS) {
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
        route = Routes.APPS,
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
    composable(Routes.BIOS) {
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
    composable(Routes.SETTINGS) {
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
                    onOpenBiosManager = { deps.navController.navigate(Routes.BIOS) },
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
