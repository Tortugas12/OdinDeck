package dev.odindeck.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.display.HandheldExternalMode
import dev.odindeck.launcher.core.media.MediaSessionSnapshot
import dev.odindeck.launcher.core.model.GameCollection
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.companion.SbsDepthPlane
import dev.odindeck.launcher.ui.companion.sbsDepthPlane
import dev.odindeck.launcher.ui.components.AppDrawerOverlay
import dev.odindeck.launcher.ui.components.AssignGameCollectionsDialog
import dev.odindeck.launcher.ui.components.ConsoleGlassTokens
import dev.odindeck.launcher.ui.components.EditMediaSourcesPopup
import dev.odindeck.launcher.ui.components.Launch3dModeDialog
import dev.odindeck.launcher.ui.components.ManageCollectionsDialog
import dev.odindeck.launcher.ui.components.MediaOverlayCard
import dev.odindeck.launcher.ui.components.QuickConsoleDrawer
import dev.odindeck.launcher.ui.input.drawerDismissSwipe
import dev.odindeck.launcher.ui.search.GlobalSearchOverlay
import dev.odindeck.launcher.ui.settings.SettingsCategory
import dev.odindeck.launcher.ui.settings.SettingsDrawerOverlay
import dev.odindeck.launcher.ui.settings.SettingsFocusReducer
import dev.odindeck.launcher.ui.systems.SystemIconActionDialog
import dev.odindeck.plugin.XrDeviceStateDto
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Composable
internal fun ShellOverlays(
    state: ShellUiState,
    prefs: LauncherPreferences,
    deps: HostDeps,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
    onFocusApp: (InstalledAppItem?) -> Unit,
    onDismissModal: () -> Unit,
    onDismissDrawers: () -> Unit,
    bannerBottomPaddingDp: Int,
) {
    val collections by deps.launcherViewModel.collections.collectAsStateWithLifecycle()
    val perfHudTelemetry = rememberLiveQuickTelemetry(prefs.showPerformanceHud)
    val swipeMod =
        Modifier.drawerDismissSwipe(
            activeDrawer = state.modalState.activeDrawer,
            hasBlockingOverlay = state.modalState.hasBlockingDialog || state.modalState.showEditMediaSources,
            onDismissDrawer = onDismissDrawers,
        )
    Box(modifier = Modifier.fillMaxSize().then(swipeMod)) {
        if (prefs.showPerformanceHud && perfHudTelemetry != null) {
            dev.odindeck.launcher.ui.components.PerformanceHudPill(
                snapshot = perfHudTelemetry,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 56.dp, end = 16.dp),
            )
        }
        state.activeConflict?.let { conflict ->
            SaveConflictDialog(
                conflict = conflict,
                problem = state.activeBanner?.takeIf { it.isError }?.message,
                onResolve = { res ->
                    deps.launcherViewModel.syncSaves(prefs.allowRootSaves, prefs.allowShizukuSaves, conflict, res)
                },
                onPostpone = {
                    deps.launcherViewModel.syncSaves(prefs.allowRootSaves, prefs.allowShizukuSaves, conflict)
                },
            )
        }
        HostDialogOverlays(state, prefs, collections, deps, onUpdateModal, onDismissModal)
        val activeDrawer =
            resolveActiveDrawerFocusTarget(
                activeDrawer = state.modalState.activeDrawer,
                hasBlockingDialog = state.modalState.hasBlockingDialog,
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
                        .sbsDepthPlane(SbsDepthPlane.OVERLAY_SCRIM)
                        .background(ConsoleGlassTokens.ScrimColor)
                        .pointerInput(Unit) { detectTapGestures { onDismissDrawers() } }
                        .focusProperties { canFocus = false },
            )
        }
        Box(modifier = Modifier.fillMaxSize().sbsDepthPlane(SbsDepthPlane.OVERLAY)) {
            HostEdgeDrawersOverlay(
                state = state,
                prefs = prefs,
                deps = deps,
                activeDrawer = activeDrawer,
                onUpdateNav = onUpdateNav,
                onUpdateModal = onUpdateModal,
                onFocusApp = onFocusApp,
                onDismissDrawers = onDismissDrawers,
            )
            if (state.modalState.showGlobalSearch) {
                GlobalSearchOverlay(
                    deps = deps,
                    navState = state.navState,
                    prefs = prefs,
                    isEditingSearch = state.modalState.isGlobalSearchEditing,
                    onEditingSearchChange = { editing ->
                        onUpdateModal(state.modalState.copy(isGlobalSearchEditing = editing))
                    },
                    onUpdateNav = onUpdateNav,
                    onDismiss = {
                        onUpdateModal(state.modalState.copy(showGlobalSearch = false, isGlobalSearchEditing = false))
                    },
                )
            }
            state.activeBanner?.let { banner ->
                ConsoleSnackbarOverlay(
                    banner = banner,
                    onDismiss = { clearAllHostBanners(deps) },
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .imePadding()
                            .padding(bottom = bannerBottomPaddingDp.dp, start = 24.dp, end = 24.dp),
                )
            }
        }
    }
}

@Composable
private fun BoxScope.HostEdgeDrawersOverlay(
    state: ShellUiState,
    prefs: LauncherPreferences,
    deps: HostDeps,
    activeDrawer: ActiveDrawer?,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
    onFocusApp: (InstalledAppItem?) -> Unit,
    onDismissDrawers: () -> Unit,
) {
    HostMediaDrawerOverlay(
        state = state,
        prefs = prefs,
        deps = deps,
        isActiveDrawer =
            activeDrawer == ActiveDrawer.MEDIA &&
                !state.modalState.hasBlockingDialog &&
                !state.modalState.showEditMediaSources,
        onUpdateModal = onUpdateModal,
    )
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
    HostSettingsDrawerOverlay(
        state = state,
        prefs = prefs,
        deps = deps,
        isActiveDrawer = activeDrawer == ActiveDrawer.SETTINGS && !state.modalState.hasBlockingDialog,
        onUpdateNav = onUpdateNav,
        onUpdateModal = onUpdateModal,
        onDismissDrawers = onDismissDrawers,
    )
}

@Composable
private fun HostDialogOverlays(
    state: ShellUiState,
    prefs: LauncherPreferences,
    collections: List<GameCollection>,
    deps: HostDeps,
    onUpdateModal: (HostModalState) -> Unit,
    onDismissModal: () -> Unit,
) {
    val xrSession = deps.launcherViewModel.companionRuntime.xrSession
    val pending3dGame by xrSession.pendingGame.collectAsStateWithLifecycle()
    pending3dGame?.let { target ->
        Launch3dModeDialog(
            game = target,
            onLaunch = { use3d, rememberChoice ->
                xrSession.clearPrompt()
                if (rememberChoice) xrSession.rememberChoice(target.id, use3d)
                deps.launchOrDownload(target, launchIn3dSbs = use3d)
            },
            onDismiss = xrSession::clearPrompt,
        )
    }
    val romFolderRequest by deps.launcherViewModel.romFolderPrompt.request
        .collectAsStateWithLifecycle()
    romFolderRequest?.let { request ->
        RomFolderDialog(
            gameTitle = request.game.title,
            isDownloaded = request.game.isInstalled,
            onChoose = {
                deps.launcherViewModel.romFolderPrompt.accept()
                deps.onPickRomFolder()
            },
            onDismiss = deps.launcherViewModel.romFolderPrompt::dismiss,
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
    state.modalState.editingPlatform?.let { target ->
        HostSystemIconActionDialog(target, prefs, deps, onDismissModal)
    }
    state.modalState.menuApp?.let { target ->
        HostAppOptionsDialog(target, deps) { onUpdateModal(state.modalState.copy(menuApp = null)) }
    }
}

@Composable
private fun HostAppOptionsDialog(
    target: InstalledAppItem,
    deps: HostDeps,
    onDismiss: () -> Unit,
) {
    dev.odindeck.launcher.ui.apps.AppOptionsDialog(
        app = target,
        onDismiss = onDismiss,
        onTogglePin = { deps.settingsViewModel.updateAppMetadata(target.packageName, togglePin = true).also { onDismiss() } },
        onToggleHidden = { deps.settingsViewModel.updateAppMetadata(target.packageName, toggleHidden = true).also { onDismiss() } },
        onSelectCategory = { cat -> deps.settingsViewModel.updateAppMetadata(target.packageName, category = cat).also { onDismiss() } },
    )
}

@Composable
private fun HostSystemIconActionDialog(
    target: dev.odindeck.launcher.core.model.PlatformItem,
    prefs: LauncherPreferences,
    deps: HostDeps,
    onDismissModal: () -> Unit,
) {
    val platforms by deps.launcherViewModel.platforms.collectAsStateWithLifecycle()
    val liveTarget = platforms.firstOrNull { it.id == target.id } ?: target
    val slug =
        liveTarget.fsSlug
            .ifBlank { liveTarget.slug }
            .lowercase()
    val repo = deps.launcherViewModel.emulatorRepository
    val overrides by remember(repo) { repo.observeOverrides() }.collectAsStateWithLifecycle(initialValue = emptyList())
    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()
    var showEmulatorPicker by remember(slug) { mutableStateOf(false) }
    var activeEmulator by remember(slug) { mutableStateOf<dev.odindeck.launcher.data.emulator.ResolvedEmulator?>(null) }
    var compatibleEmulators by remember(slug) { mutableStateOf<List<dev.odindeck.launcher.data.emulator.ResolvedEmulator>>(emptyList()) }
    var otherEmulators by remember(slug) { mutableStateOf<List<dev.odindeck.launcher.data.emulator.ResolvedEmulator>>(emptyList()) }
    androidx.compose.runtime.LaunchedEffect(slug, overrides) {
        activeEmulator = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { repo.resolveForPlatform(slug) }
        compatibleEmulators =
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { repo.getCandidateEmulatorsForPlatform(slug) }
        otherEmulators =
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { repo.getOtherInstalledEmulators(slug) }
    }
    if (showEmulatorPicker) {
        val currentOverride = overrides.firstOrNull { it.key == slug }
        SystemDefaultEmulatorDialog(
            platformName = liveTarget.name,
            activeEmulator = activeEmulator,
            hasExplicitSystemOverride = currentOverride != null,
            compatibleEmulators = compatibleEmulators,
            otherInstalledEmulators = otherEmulators,
            onUseAuto = {
                coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) { repo.clearOverride(slug) }
                showEmulatorPicker = false
            },
            onSelectEmulator = { emu ->
                val entity =
                    dev.odindeck.launcher.data.db.EmulatorOverrideEntity(
                        key = slug,
                        emulatorId = emu.spec.id,
                        customPackageName = emu.installedPackage,
                    )
                coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) { repo.saveOverride(entity) }
                showEmulatorPicker = false
            },
            onDismiss = { showEmulatorPicker = false },
        )
        return
    }
    SystemIconActionDialog(
        platform = liveTarget,
        defaultEmulatorLabel = activeEmulator?.spec?.displayName,
        onPickDefaultEmulator = { showEmulatorPicker = true },
        onToggleFavorite = {
            onDismissModal()
            deps.launcherViewModel.togglePlatformFavorite(liveTarget)
        },
        onPickCustom = {
            onDismissModal()
            deps.onPickSystemIcon(liveTarget.id, liveTarget.fsSlug.ifBlank { liveTarget.slug })
        },
        onScrapeArtwork = {
            onDismissModal()
            deps.launcherViewModel.dispatchScrape(
                ScrapeCommand.Platform(
                    liveTarget.fsSlug.ifBlank { liveTarget.slug },
                    liveTarget.name,
                    prefs.enabledScraperIds,
                ),
            )
        },
        onResetDefault = {
            onDismissModal()
            deps.launcherViewModel.resetCustomSystemIcon(liveTarget)
        },
        onDismiss = onDismissModal,
    )
}

@Composable
private fun SystemDefaultEmulatorDialog(
    platformName: String,
    activeEmulator: dev.odindeck.launcher.data.emulator.ResolvedEmulator?,
    hasExplicitSystemOverride: Boolean,
    compatibleEmulators: List<dev.odindeck.launcher.data.emulator.ResolvedEmulator>,
    otherInstalledEmulators: List<dev.odindeck.launcher.data.emulator.ResolvedEmulator>,
    onUseAuto: () -> Unit,
    onSelectEmulator: (dev.odindeck.launcher.data.emulator.ResolvedEmulator) -> Unit,
    onDismiss: () -> Unit,
) {
    val initialFocus =
        dev.odindeck.launcher.ui.components
            .rememberDialogInitialFocusRequester(platformName)
    dev.odindeck.launcher.ui.components.ConsoleAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ui_default_emulator, platformName)) },
        text = {
            androidx.compose.foundation.layout.Column(
                modifier =
                    Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement =
                    androidx.compose.foundation.layout.Arrangement
                        .spacedBy(8.dp),
            ) {
                dev.odindeck.launcher.ui.components.ConsoleOutlinedButton(
                    onClick = onUseAuto,
                    focusRequester = initialFocus,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val autoSuffix = if (!hasExplicitSystemOverride) " (Current)" else ""
                    Text(stringResource(R.string.ui_auto_recommended, autoSuffix), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val options = compatibleEmulators + otherInstalledEmulators
                options.forEach { emu ->
                    val isSelected = hasExplicitSystemOverride && activeEmulator?.spec?.id == emu.spec.id
                    val statusTag =
                        when {
                            isSelected -> " (Current)"
                            emu.isInstalled -> " (Installed)"
                            else -> " (Not Installed)"
                        }
                    dev.odindeck.launcher.ui.components.ConsoleTonalButton(
                        onClick = { onSelectEmulator(emu) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("${emu.spec.displayName}$statusTag", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = {
            dev.odindeck.launcher.ui.components
                .ConsoleTextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_close)) }
        },
    )
}

@Composable
private fun BoxScope.HostAppDrawerOverlay(
    state: ShellUiState,
    deps: HostDeps,
    isActiveDrawer: Boolean,
    onUpdateModal: (HostModalState) -> Unit,
    onFocusApp: (InstalledAppItem?) -> Unit,
) {
    val apps =
        if (state.modalState.showAppDrawer) {
            deps.settingsViewModel.installedApps
                .collectAsStateWithLifecycle()
                .value
        } else {
            emptyList()
        }
    AppDrawerOverlay(
        visible = state.modalState.showAppDrawer,
        isActiveDrawer = isActiveDrawer,
        apps = apps,
        initialCategory = state.modalState.appDrawerCategory,
        actions =
            AppsDrawerActions(
                onLaunchApp = { pkg ->
                    deps.settingsViewModel.buildAppLaunchIntent(pkg)?.let { intent ->
                        onUpdateModal(state.modalState.clearDrawers())
                        deps.launcherViewModel.companionRuntime.externalLaunchCoordinator
                            .launchExternalApp(intent, pkg)
                    }
                },
                onTogglePin = { pkg -> deps.settingsViewModel.updateAppMetadata(pkg, togglePin = true) },
                onToggleHidden = { pkg -> deps.settingsViewModel.updateAppMetadata(pkg, toggleHidden = true) },
                onSetCategory = { pkg, cat -> deps.settingsViewModel.updateAppMetadata(pkg, category = cat) },
                onBack = { onUpdateModal(state.modalState.clearDrawers()) },
            ),
        onFocusApp = onFocusApp,
        externalMenuApp = state.modalState.menuApp,
        onRequestAppOptions = { app -> onUpdateModal(state.modalState.copy(menuApp = app)) },
        onDismissExternalMenu = { onUpdateModal(state.modalState.copy(menuApp = null)) },
    )
}

private data class QuickDrawerCompanionSlice(
    val hasCompanionDisplay: Boolean = false,
    val isCompanionBlackedOut: Boolean = false,
    val hasExternalDisplay: Boolean = false,
    val handheldExternalMode: HandheldExternalMode = HandheldExternalMode.COMPANION_DECK,
    val connectedXrState: XrDeviceStateDto? = null,
    val xrGlanceDownEnabled: Boolean = true,
    val xrSbsUiDepthStep: Int = LauncherPreferences.DEFAULT_SBS_UI_DEPTH_STEP,
)

@Composable
private fun BoxScope.HostQuickDrawerOverlay(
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
    val liveTelemetry = rememberLiveQuickTelemetry(state.modalState.showQuickDrawer)
    val companionSlice = rememberQuickDrawerCompanionSlice(state.modalState.showQuickDrawer, companionRuntime)
    val xrUiState =
        companionSlice.connectedXrState?.let { xrState ->
            dev.odindeck.launcher.ui.components.QuickConsoleXrUiState(
                xrState = xrState,
                ultraWideEnabled = prefs.xrUltraWideModeEnabled,
                handheldMode = companionSlice.handheldExternalMode,
                glanceDownEnabled = companionSlice.xrGlanceDownEnabled,
                sbsDepthStep = companionSlice.xrSbsUiDepthStep,
            )
        }
    QuickConsoleDrawer(
        visible = state.modalState.showQuickDrawer,
        isActiveDrawer = isActiveDrawer,
        hasCompanionDisplay = companionSlice.hasCompanionDisplay,
        isCompanionBlackedOut = companionSlice.isCompanionBlackedOut,
        hasExternalDisplay = companionSlice.hasExternalDisplay || companionSlice.connectedXrState != null,
        handheldExternalMode = companionSlice.handheldExternalMode,
        xrUiState = xrUiState,
        tailscaleConnected = state.tailscaleConnected,
        quickActions = quickActions,
        scrapeProgressFlow = deps.launcherViewModel.libraryScrapeProgress,
        activeDownloadCount = state.activeDownloadCount,
        freeStorageBytes = state.freeStorageBytes,
        allowRootHardware = prefs.allowRootSaves,
        allowShizuku = prefs.allowShizukuSaves,
        perfHudEnabled = prefs.showPerformanceHud,
        telemetry = liveTelemetry,
        showMediaStrip = prefs.showQuickConsoleMediaStrip,
        mediaSnapshot =
            if (state.modalState.showQuickDrawer && prefs.showQuickConsoleMediaStrip) {
                companionRuntime.mediaController.state
                    .collectAsStateWithLifecycle()
                    .value
            } else {
                MediaSessionSnapshot()
            },
        mediaController = companionRuntime.mediaController,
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
                onOpenSettings = { onUpdateModal(HostNavCoordinator.openDrawer(state.modalState, ActiveDrawer.SETTINGS)) },
                onOpenDeviceSettings = deps.onOpenDeviceSettings,
                onTogglePerformanceHud = {
                    deps.settingsViewModel.updatePreferences { it.copy(showPerformanceHud = !it.showPerformanceHud) }
                },
                onStatusBanner = { msg -> deps.launcherViewModel.postBanner(msg, isError = true) },
                onDismiss = { onUpdateModal(state.modalState.clearDrawers()) },
            ),
    )
}

@Composable
private fun rememberQuickDrawerCompanionSlice(
    visible: Boolean,
    companionRuntime: dev.odindeck.launcher.core.display.CompanionRuntime,
): QuickDrawerCompanionSlice =
    if (visible) {
        val sessionBus = companionRuntime.sessionBus
        remember(sessionBus) {
            sessionBus.state
                .map { bus ->
                    QuickDrawerCompanionSlice(
                        hasCompanionDisplay = bus.activeCompanionDisplayId != null,
                        isCompanionBlackedOut = bus.isBlackedOut,
                        hasExternalDisplay = bus.activeExternalDisplayId != null,
                        handheldExternalMode = bus.handheldExternalMode,
                        connectedXrState = bus.xrState?.takeIf { it.isConnected },
                        xrGlanceDownEnabled = bus.xrGlanceDownEnabled,
                        xrSbsUiDepthStep = bus.xrSbsUiDepthStep,
                    )
                }.distinctUntilChanged()
        }.collectAsStateWithLifecycle(initialValue = QuickDrawerCompanionSlice()).value
    } else {
        QuickDrawerCompanionSlice()
    }

@Composable
private fun rememberLiveQuickTelemetry(active: Boolean): dev.odindeck.launcher.data.telemetry.DeviceTelemetrySnapshot? {
    val context = androidx.compose.ui.platform.LocalContext.current
    var snapshot by remember { mutableStateOf<dev.odindeck.launcher.data.telemetry.DeviceTelemetrySnapshot?>(null) }
    androidx.compose.runtime.LaunchedEffect(active) {
        if (!active) {
            snapshot = null
            return@LaunchedEffect
        }
        while (true) {
            snapshot =
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    dev.odindeck.launcher.data.telemetry.DeviceTelemetryReader
                        .readQuickBatterySnapshot(context)
                }
            kotlinx.coroutines.delay(2_000L)
        }
    }
    return snapshot
}

@Composable
private fun BoxScope.HostMediaDrawerOverlay(
    state: ShellUiState,
    prefs: LauncherPreferences,
    deps: HostDeps,
    isActiveDrawer: Boolean,
    onUpdateModal: (HostModalState) -> Unit,
) {
    val mediaController = deps.launcherViewModel.companionRuntime.mediaController
    val mediaSnapshot =
        if (state.modalState.showMediaDrawer) {
            mediaController.state.collectAsStateWithLifecycle().value
        } else {
            MediaSessionSnapshot()
        }
    MediaOverlayCard(
        visible = state.modalState.showMediaDrawer,
        isActiveDrawer = isActiveDrawer,
        snapshot = mediaSnapshot,
        mediaController = mediaController,
        skipIntervalsByPackage = prefs.mediaSkipIntervalsByPackage,
        onEditSources = { onUpdateModal(state.modalState.copy(showEditMediaSources = true)) },
        onLaunchSource = { pkg ->
            val intent = deps.settingsViewModel.buildAppLaunchIntent(pkg)
            if (intent != null) {
                deps.launcherViewModel.companionRuntime.externalLaunchCoordinator
                    .launchExternalApp(intent, pkg)
            } else {
                mediaController.launchPinnedApp(pkg)
            }
        },
    )
    EditMediaSourcesPopup(
        visible = state.modalState.showMediaDrawer && state.modalState.showEditMediaSources,
        storedPinnedPackages = prefs.pinnedCompanionMediaPackages,
        skipIntervalsByPackage = prefs.mediaSkipIntervalsByPackage,
        activePackageName = mediaSnapshot.activeSession?.packageName,
        onUpdatePinnedPackages = { packages ->
            deps.settingsViewModel.updatePreferences { it.copy(pinnedCompanionMediaPackages = packages) }
        },
        onUpdateSkipInterval = { pkg, seconds ->
            deps.settingsViewModel.updatePreferences { p ->
                p.copy(mediaSkipIntervalsByPackage = p.mediaSkipIntervalsByPackage + (pkg to seconds))
            }
        },
        onSelectFallbackSource = { pkg -> mediaController.selectSession(pkg) },
        onShowLastSourceGuardBanner = {
            deps.launcherViewModel.postBanner("Keep at least one media source enabled", isError = true)
        },
        onDismiss = { onUpdateModal(state.modalState.copy(showEditMediaSources = false)) },
    )
}

@Composable
private fun BoxScope.HostSettingsDrawerOverlay(
    state: ShellUiState,
    prefs: LauncherPreferences,
    deps: HostDeps,
    isActiveDrawer: Boolean,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onUpdateModal: (HostModalState) -> Unit,
    onDismissDrawers: () -> Unit,
) {
    SettingsDrawerOverlay(
        visible = state.modalState.showSettingsDrawer,
        isActiveDrawer = isActiveDrawer,
        selectedCategory = state.modalState.settingsSubmenuCategory,
        isEditingText = state.modalState.isSettingsDrawerEditing,
        onEditingTextChange = { editing ->
            onUpdateModal(state.modalState.copy(isSettingsDrawerEditing = editing))
        },
        rememberData = { rememberHostSettingsScreenData(prefs = prefs, deps = deps) },
        rememberActions = {
            val scope = rememberCoroutineScope()
            val settingsVm = deps.settingsViewModel
            buildHostSettingsActions(
                navState = state.navState,
                prefs = prefs,
                deps = deps,
                scope = scope,
                onUpdateNav = { updated ->
                    onDismissDrawers()
                    onUpdateNav(updated)
                },
                onBack = {
                    if (state.modalState.settingsSubmenuCategory != null) {
                        onUpdateModal(state.modalState.copy(settingsSubmenuCategory = null))
                    } else {
                        onDismissDrawers()
                    }
                },
            ).copy(
                onTestRootAccess = { settingsVm.verifyElevatedSaveAccess(probeRoot = true) },
                onRequestShizukuPermission = { settingsVm.verifyElevatedSaveAccess(probeRoot = false) },
            )
        },
        onSelectCategory = { cat -> onUpdateModal(state.modalState.copy(settingsSubmenuCategory = cat)) },
        onCollapseSubmenu = { onUpdateModal(state.modalState.copy(settingsSubmenuCategory = null)) },
        onDismiss = onDismissDrawers,
    )
}

internal fun resolveSettingsCategoryForSection(sectionKey: String?): SettingsCategory? {
    val normalized = SettingsFocusReducer.normalizeCategory(sectionKey)
    return SettingsCategory.entries.firstOrNull { it.name.equals(normalized, ignoreCase = true) }
}
