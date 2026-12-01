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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Snackbar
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
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.odindeck.launcher.data.saves.ConflictResolution
import dev.odindeck.launcher.data.saves.SaveConflict
import dev.odindeck.launcher.ui.apps.AndroidAppsScreen
import dev.odindeck.launcher.ui.components.GamepadHintBar
import dev.odindeck.launcher.ui.components.HeroBackdrop
import dev.odindeck.launcher.ui.detail.GameDetailScreen
import dev.odindeck.launcher.ui.downloads.DownloadQueueScreen
import dev.odindeck.launcher.ui.home.HomeScreen
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.library.SystemLibraryScreen
import dev.odindeck.launcher.ui.onboarding.OnboardingWizard
import dev.odindeck.launcher.ui.settings.SettingsScreen
import dev.odindeck.launcher.ui.theme.OdinDeckTheme
import kotlinx.coroutines.flow.SharedFlow

private object Routes {
    const val HOME = "home"
    const val LIBRARY = "library"
    const val DETAIL = "detail/{gameId}"
    const val DOWNLOADS = "downloads"
    const val APPS = "apps"
    const val SETTINGS = "settings"
    const val ONBOARDING = "onboarding"
}

private data class NavGraphDeps(
    val navController: NavHostController,
    val showFilterBar: Boolean,
    val onToggleFilterBar: () -> Unit,
    val onLaunchIntent: (Intent) -> Unit,
    val onRequestHomeRole: () -> Unit,
    val onRequestStoragePermission: () -> Unit,
    val launcherViewModel: LauncherViewModel,
    val settingsViewModel: SettingsViewModel,
)

@Composable
fun OdinDeckAppHost(
    gamepadActions: SharedFlow<GamepadAction>,
    onLaunchIntent: (Intent) -> Unit,
    onRequestHomeRole: () -> Unit,
    onRequestStoragePermission: () -> Unit,
    launcherViewModel: LauncherViewModel = hiltViewModel(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
) {
    val prefs by settingsViewModel.preferences.collectAsStateWithLifecycle()
    val themePack by settingsViewModel.activeThemePack.collectAsStateWithLifecycle()
    val heroUrl by launcherViewModel.heroUrl.collectAsStateWithLifecycle()
    val launcherMsg by launcherViewModel.statusMessage.collectAsStateWithLifecycle()
    val settingsMsg by settingsViewModel.settingsMessage.collectAsStateWithLifecycle()
    val activeConflict by launcherViewModel.activeSaveConflict.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val currentBackStack by navController.currentBackStackEntryAsState()
    val currentRoute = currentBackStack?.destination?.route ?: Routes.HOME
    var showFilterBar by remember { mutableStateOf(false) }

    BackHandler(enabled = currentRoute == Routes.HOME) { /* Consumed on Home root */ }

    LaunchedEffect(gamepadActions, currentRoute) {
        gamepadActions.collect { action ->
            when (action) {
                GamepadAction.FILTER_BAR -> showFilterBar = !showFilterBar
                GamepadAction.QUICK_SETTINGS -> if (currentRoute != Routes.SETTINGS) navController.navigate(Routes.SETTINGS)
                GamepadAction.QUICK_MENU -> if (currentRoute != Routes.APPS) navController.navigate(Routes.APPS)
                GamepadAction.BACK -> if (currentRoute != Routes.HOME) navController.popBackStack()
                else -> Unit
            }
        }
    }

    val deps =
        NavGraphDeps(
            navController = navController,
            showFilterBar = showFilterBar,
            onToggleFilterBar = { showFilterBar = !showFilterBar },
            onLaunchIntent = onLaunchIntent,
            onRequestHomeRole = onRequestHomeRole,
            onRequestStoragePermission = onRequestStoragePermission,
            launcherViewModel = launcherViewModel,
            settingsViewModel = settingsViewModel,
        )

    OdinDeckTheme(themePack = themePack) {
        Box(modifier = Modifier.fillMaxSize()) {
            HeroBackdrop(heroUrl = heroUrl)
            Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                NavHost(
                    navController = navController,
                    startDestination = if (prefs.onboardingCompleted) Routes.HOME else Routes.ONBOARDING,
                    modifier = Modifier.weight(1f),
                ) {
                    addPrimaryRoutes(deps)
                    addUtilityRoutes(deps)
                }
                GamepadHintBar(
                    swapNintendoButtons = prefs.swapNintendoButtons,
                    hints =
                        listOf(
                            "CONFIRM" to "Select",
                            "BACK" to "Back",
                            "Y" to "Filter",
                            "Select" to "Apps",
                            "Start" to "Settings",
                        ),
                )
            }

            (launcherMsg ?: settingsMsg)?.let { msg ->
                Snackbar(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp, start = 24.dp, end = 24.dp),
                    action = {
                        TextButton(
                            onClick = {
                                launcherViewModel.clearStatusMessage()
                                settingsViewModel.clearMessage()
                            },
                        ) { Text("Dismiss") }
                    },
                ) { Text(msg) }
            }

            activeConflict?.let { conflict ->
                SaveConflictDialog(
                    conflict = conflict,
                    onResolve = { res ->
                        launcherViewModel.resolveSaveConflict(conflict, res, prefs.allowRootSaves, prefs.allowShizukuSaves)
                    },
                )
            }
        }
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
            pinnedApps = apps.filter { it.isPinned },
            isSyncing = isSyncing,
            actions =
                HomeActions(
                    onOpenPlatform = { p ->
                        deps.launcherViewModel.selectPlatform(p.id)
                        deps.navController.navigate(Routes.LIBRARY)
                    },
                    onOpenGame = { g -> deps.navController.navigate("detail/${g.id}") },
                    onFocusHero = deps.launcherViewModel::updateFocusedHero,
                    onLaunchApp = { pkg -> deps.settingsViewModel.buildAppLaunchIntent(pkg)?.let(deps.onLaunchIntent) },
                    onOpenAppsDrawer = { deps.navController.navigate(Routes.APPS) },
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
            onFocusGame = { g -> deps.launcherViewModel.updateFocusedHero(g.effectiveHero ?: g.effectiveCover) },
            onSyncNow = { deps.launcherViewModel.syncAllLibraries(prefs.allowRootSaves, prefs.allowShizukuSaves) },
            onBack = { deps.navController.popBackStack() },
        )
    }
    composable(Routes.DETAIL) { entry ->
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
        OnboardingWizard(
            detectedEmulatorCount = emulators.count { it.isInstalled },
            onRequestHomeRole = deps.onRequestHomeRole,
            onRequestStoragePermission = deps.onRequestStoragePermission,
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
            onPause = deps.launcherViewModel::pauseDownload,
            onResume = deps.launcherViewModel::resumeDownload,
            onCancel = deps.launcherViewModel::cancelDownload,
            onBack = { deps.navController.popBackStack() },
        )
    }
    composable(Routes.APPS) {
        val apps by deps.settingsViewModel.installedApps.collectAsStateWithLifecycle()
        AndroidAppsScreen(
            apps = apps,
            onLaunchApp = { pkg -> deps.settingsViewModel.buildAppLaunchIntent(pkg)?.let(deps.onLaunchIntent) },
            onTogglePin = deps.settingsViewModel::togglePinnedApp,
            onBack = { deps.navController.popBackStack() },
        )
    }
    composable(Routes.SETTINGS) {
        val prefs by deps.settingsViewModel.preferences.collectAsStateWithLifecycle()
        val themes by deps.settingsViewModel.availableThemes.collectAsStateWithLifecycle()
        val emulators by deps.settingsViewModel.detectedEmulators.collectAsStateWithLifecycle()
        SettingsScreen(
            prefs = prefs,
            availableThemes = themes,
            emulators = emulators,
            diagnostics = deps.settingsViewModel.storageDiagnostics(),
            actions =
                SettingsActions(
                    onSaveRomm = deps.settingsViewModel::saveRommConfig,
                    onPairRommCode = deps.settingsViewModel::pairRommWithCode,
                    onSavePcStreaming = deps.settingsViewModel::savePcStreamingConfig,
                    onSaveScraperRa = deps.settingsViewModel::saveScraperAndRaKeys,
                    onSelectTheme = deps.settingsViewModel::selectTheme,
                    onUpdatePrefs = deps.settingsViewModel::updatePreferences,
                    onRequestHomeRole = deps.onRequestHomeRole,
                    onRequestStoragePermission = deps.onRequestStoragePermission,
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
