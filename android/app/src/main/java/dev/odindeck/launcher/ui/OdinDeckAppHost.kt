package dev.odindeck.launcher.ui

import android.content.Intent
import android.os.Build
import android.view.View
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.odindeck.launcher.core.config.LocalBottomDockClearanceDp
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePack
import dev.odindeck.launcher.data.theme.resolveCouchModeScale
import dev.odindeck.launcher.ui.companion.LocalSbsStereoActive
import dev.odindeck.launcher.ui.companion.SbsDepthPlane
import dev.odindeck.launcher.ui.companion.resolveSpatial3dLayoutActive
import dev.odindeck.launcher.ui.companion.sbsDepthPlane
import dev.odindeck.launcher.ui.components.ConsoleHudBar
import dev.odindeck.launcher.ui.components.GamepadHintBar
import dev.odindeck.launcher.ui.components.LocalCouchModeActive
import dev.odindeck.launcher.ui.components.LocalIsXrAnchorActive
import dev.odindeck.launcher.ui.components.LocalShowRetroAchievements
import dev.odindeck.launcher.ui.components.LocalXrAnchorRecenter
import dev.odindeck.launcher.ui.components.XrRecenterToastOverlay
import dev.odindeck.launcher.ui.components.resolveBannerBottomPaddingDp
import dev.odindeck.launcher.ui.input.FocusMemoryStore
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.InputModalityTracker
import dev.odindeck.launcher.ui.input.LocalFocusMemoryStore
import dev.odindeck.launcher.ui.input.LocalInputModality
import dev.odindeck.launcher.ui.input.LocalOverlayFocusRecoveryEpoch
import dev.odindeck.launcher.ui.input.LocalShowSystemBadgeOnTiles
import dev.odindeck.launcher.ui.input.LocalStageFocusRestoreEpoch
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import dev.odindeck.launcher.ui.input.LocalSystemIconPack
import dev.odindeck.launcher.ui.input.blockFocusEntry
import dev.odindeck.launcher.ui.input.horizontalTabSwipeGesture
import dev.odindeck.launcher.ui.input.mainStageFocusBarrier
import dev.odindeck.launcher.ui.input.rememberHasPhysicalGamepad
import dev.odindeck.launcher.ui.input.rememberStageFocusRestoreEpoch
import dev.odindeck.launcher.ui.input.shouldShowGamepadHintBar
import dev.odindeck.launcher.ui.input.topmostFocusClamp
import dev.odindeck.launcher.ui.motion.OdinDeckMotion
import dev.odindeck.launcher.ui.settings.SettingsFocusReducer
import dev.odindeck.launcher.ui.settings.SettingsFocusState
import dev.odindeck.launcher.ui.streaming.StreamingServicesViewModel
import dev.odindeck.launcher.ui.systems.SystemIconPack
import dev.odindeck.launcher.ui.theme.OdinDeckTheme
import dev.odindeck.launcher.ui.xr.XrSpatialHudPill
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Stable
internal data class HostEventStreams(
    val gamepadActions: SharedFlow<GamepadAction>,
    val resumeEvents: SharedFlow<Long>,
    val focusRecoveryEvents: SharedFlow<Unit>,
)

@Immutable
internal data class HostStateSetters(
    val onClearPcStreamLaunch: () -> Unit,
    val onNavChanged: (ConsoleNavState) -> Unit,
    val onModalChanged: (HostModalState) -> Unit,
    val onSettingsFocusChanged: (SettingsFocusState) -> Unit,
    val onTransformSettingsFocus: ((SettingsFocusState) -> SettingsFocusState) -> Unit = {},
    val onFilterEditingChanged: (String?) -> Unit,
    val onFocusPlatform: (PlatformItem?) -> Unit,
    val onFocusApp: (InstalledAppItem?) -> Unit,
    val onMainStageFocusChanged: (Boolean) -> Unit,
    val onRecoverStageFocus: () -> Unit,
    val onRecoverOverlayFocus: () -> Unit = {},
    val onInlineFilterVisibleChanged: (Boolean) -> Unit = {},
    val onInlineFilterFocusedChanged: (Boolean) -> Unit = {},
    val onXrRecentered: () -> Unit = {},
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
    focusRecoveryEvents: SharedFlow<Unit> = remember { MutableSharedFlow() },
    openGpuDriverEvents: SharedFlow<Unit> = remember { MutableSharedFlow() },
    onPickDriversFolder: () -> Unit = {},
    onEnsureNotificationPermission: () -> Unit = {},
    onOpenDeviceSettings: () -> Unit = {},
    onOpenOverlayPermissionSettings: () -> Unit = {},
    onPickSystemIcon: (platformId: String, slug: String) -> Unit = { _, _ -> },
    launcherViewModel: LauncherViewModel = hiltViewModel(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    streamingServicesViewModel: StreamingServicesViewModel = hiltViewModel(),
    jellyfinViewModel: dev.odindeck.launcher.ui.jellyfin.JellyfinViewModel = hiltViewModel(),
    jellyfinDownloadsViewModel: dev.odindeck.launcher.ui.jellyfin.JellyfinDownloadsViewModel = hiltViewModel(),
    redumpImporterViewModel: dev.odindeck.launcher.ui.downloads.RedumpImporterViewModel = hiltViewModel(),
    seerrViewModel: dev.odindeck.launcher.ui.discover.SeerrViewModel = hiltViewModel(),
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
            onPickDriversFolder = onPickDriversFolder,
            onEnsureNotificationPermission = onEnsureNotificationPermission,
            onPickSystemIcon = onPickSystemIcon,
            launcherViewModel = launcherViewModel,
            settingsViewModel = settingsViewModel,
            streamingServicesViewModel = streamingServicesViewModel,
            jellyfinViewModel = jellyfinViewModel,
            jellyfinDownloadsViewModel = jellyfinDownloadsViewModel,
            redumpImporterViewModel = redumpImporterViewModel,
            seerrViewModel = seerrViewModel,
        )
    val couchModeActive by
        remember(launcherViewModel) {
            launcherViewModel.companionRuntime.sessionBus.state
                .map { it.couchModeActive }
                .distinctUntilChanged()
        }.collectAsStateWithLifecycle(initialValue = false)
    val (couchFontScale, couchGridColumns) = resolveCouchModeScale(couchModeActive, themePack.fontScale, prefs.gridColumns)
    OdinDeckLoadedHost(
        deps = deps,
        prefs = if (couchModeActive) prefs.copy(gridColumns = couchGridColumns) else prefs,
        themePack = if (couchModeActive) themePack.copy(fontScale = couchFontScale) else themePack,
        couchModeActive = couchModeActive,
        gamepadActions = gamepadActions,
        resumeEvents = resumeEvents,
        focusRecoveryEvents = focusRecoveryEvents,
        openGpuDriverEvents = openGpuDriverEvents,
    )
}

internal fun shouldIncrementStageFocusOnDisplayChange(
    previousSignature: String?,
    currentSignature: String,
    hasModalOpen: Boolean,
): Boolean = previousSignature != null && previousSignature != currentSignature && !hasModalOpen

internal fun shouldFadeHintBarForOverlay(hasModalOpen: Boolean): Boolean = hasModalOpen

@Composable
private fun OdinDeckLoadedHost(
    deps: HostDeps,
    prefs: LauncherPreferences,
    themePack: ThemePack,
    couchModeActive: Boolean = false,
    gamepadActions: SharedFlow<GamepadAction>,
    resumeEvents: SharedFlow<Long>,
    focusRecoveryEvents: SharedFlow<Unit>,
    openGpuDriverEvents: SharedFlow<Unit>,
) {
    val xrSession = deps.launcherViewModel.companionRuntime.xrSession
    val pending3dGame by xrSession.pendingGame.collectAsStateWithLifecycle()
    val romFolderRequest by deps.launcherViewModel.romFolderPrompt.request
        .collectAsStateWithLifecycle()
    val activeConflict by deps.launcherViewModel.activeSaveConflict.collectAsStateWithLifecycle()
    val (activePlaybackPlan, activePlaybackItem) = collectActiveJellyfinPlayback(deps.jellyfinViewModel)
    val feedback = deps.launcherViewModel.companionRuntime.feedbackManager
    val navStateStore = deps.launcherViewModel.companionRuntime.navStateStore
    var navState by rememberSaveable(stateSaver = ConsoleNavStateSaver) {
        val tabs = resolveInitialHostTabs(prefs, deps)
        mutableStateOf(navStateStore.resolveOrInit { ConsoleNavReducer.initial(prefs.onboardingCompleted, prefs.defaultStartupTab, tabs) })
    }
    val applyNav: (ConsoleNavState) -> Unit = { updated ->
        applyHostNavigationSideEffects(navState, updated, deps)
        navState = updated
        navStateStore.update(updated)
    }
    val ui = rememberLoadedHostUiHolders(navStateProvider = { navState }, applyNav = applyNav)
    val trackedDeps = remember(deps) { deps.copy(onMarkPcStreamLaunch = { ui.fromPcStream = true }) }
    val effectiveModalState =
        ui.modalState.copy(
            hasPendingLaunchDialog = pending3dGame != null || romFolderRequest != null,
            hasActiveConflict = activeConflict != null,
            hasActiveMediaPlayer = activePlaybackPlan != null,
        )
    val stageFocusRestoreEpoch = rememberStageFocusRestoreEpoch(effectiveModalState.hasAnyOpen, ui.recoveryCount)
    DisplayTopologyFocusEffect(deps, couchModeActive, effectiveModalState.hasAnyOpen, ui.setters.onRecoverStageFocus)
    val spatial3dActive = resolveSpatial3dLayoutActive(LocalSbsStereoActive.current, prefs.xrSpatial3dLayoutEnabled)
    val shellState =
        collectShellUiState(
            navState = navState,
            prefs = prefs,
            modalState = effectiveModalState,
            settingsFocusState = ui.settingsFocusState,
            filterEditingFieldKey = ui.filterEditingFieldKey,
            deps = trackedDeps,
            spatial3dActive = spatial3dActive,
            isInlineFilterVisible = ui.isInlineFilterVisible,
            isInlineFilterFocused = ui.isInlineFilterFocused,
            isOskOpen = ui.consoleOskController.isOpen,
        )
    LaunchedEffect(shellState.visibleTabs) {
        ConsoleNavReducer.sanitizeActiveTab(navState, shellState.visibleTabs).let { if (it != navState) applyNav(it) }
    }
    LaunchedEffect(openGpuDriverEvents) {
        openGpuDriverEvents.collect { applyNav(ConsoleNavReducer.openGpuDriverManager(navState)) }
    }
    val callbackInputs = ui.buildCallbackInputs(prefs, navState, shellState)
    val cb = rememberHostCallbacks(trackedDeps, callbackInputs, ui.setters)
    val streams =
        remember(gamepadActions, resumeEvents, focusRecoveryEvents) { HostEventStreams(gamepadActions, resumeEvents, focusRecoveryEvents) }
    OdinDeckSideEffects(trackedDeps, shellState, ui.fromPcStream, streams, ui.mainStageHasFocus, prefs, feedback, cb)
    ClearMainStageFocusEffect(effectiveModalState.hasAnyOpen || activePlaybackPlan != null, ui.mainStageHasFocus)
    val activeConsoleSlug = rememberActiveConsoleSlug(navState, ui.focusedPlatform, trackedDeps)
    val memoryStore = remember { FocusMemoryStore() }
    OdinDeckTheme(themePack = themePack, activeConsoleSlug = activeConsoleSlug) {
        HostCompositionLocals(
            prefs = prefs,
            couchModeActive = couchModeActive,
            memoryStore = memoryStore,
            stageFocusRestoreEpoch = stageFocusRestoreEpoch,
            overlayRecoveryCount = ui.overlayRecoveryCount,
            feedback = feedback,
            onRecenterXrAnchor = cb.onRecenterXrAnchor,
            isXrAnchorActive = shellState.isXrAnchorActive,
            inTreeDialogController = ui.inTreeDialogController,
            consoleOskController = ui.consoleOskController,
        ) {
            OdinDeckShell(
                deps = trackedDeps,
                state = shellState,
                prefs = prefs,
                cb = cb,
                setters = ui.setters,
                activePlaybackPlan = activePlaybackPlan,
                activePlaybackItem = activePlaybackItem,
                gamepadActions = gamepadActions,
                consoleOskController = ui.consoleOskController,
                recenterToastEpoch = ui.recenterToastEpoch,
            )
        }
    }
}

private class LoadedHostUiHolders(
    navStateProvider: () -> ConsoleNavState,
    applyNav: (ConsoleNavState) -> Unit,
) {
    var modalState by mutableStateOf(HostModalState())
    var fromPcStream by mutableStateOf(false)
    var focusedPlatform by mutableStateOf<PlatformItem?>(null)
    var focusedApp by mutableStateOf<InstalledAppItem?>(null)
    var settingsFocusState by mutableStateOf(SettingsFocusReducer.initial())
    var filterEditingFieldKey by mutableStateOf<String?>(null)
    var mainStageHasFocus by mutableStateOf(false)
    var recoveryCount by mutableIntStateOf(0)
    var overlayRecoveryCount by mutableIntStateOf(0)
    var isInlineFilterVisible by mutableStateOf(false)
    var isInlineFilterFocused by mutableStateOf(false)
    var recenterToastEpoch by mutableIntStateOf(0)
    val inTreeDialogController =
        dev.odindeck.launcher.ui.components
            .InTreeDialogBackStack()
    val consoleOskController =
        dev.odindeck.launcher.ui.components
            .ConsoleOskController()

    fun buildCallbackInputs(
        prefs: LauncherPreferences,
        navState: ConsoleNavState,
        shellState: ShellUiState,
    ): HostCallbackInputs =
        HostCallbackInputs(
            prefs,
            navState,
            modalState,
            settingsFocusState,
            shellState,
            focusedPlatform,
            focusedApp,
            inTreeDialogController,
            consoleOskController,
        )

    val setters =
        HostStateSetters(
            onClearPcStreamLaunch = { fromPcStream = false },
            onNavChanged = { updated ->
                if (updated.activeTab != navStateProvider().activeTab) {
                    focusedPlatform = null
                    focusedApp = null
                }
                applyNav(updated)
            },
            onModalChanged = { modalState = it },
            onSettingsFocusChanged = { settingsFocusState = it },
            onTransformSettingsFocus = { transform -> settingsFocusState = transform(settingsFocusState) },
            onFilterEditingChanged = { filterEditingFieldKey = it },
            onFocusPlatform = { focusedPlatform = it },
            onFocusApp = { focusedApp = it },
            onMainStageFocusChanged = { mainStageHasFocus = it },
            onRecoverStageFocus = { recoveryCount += 1 },
            onRecoverOverlayFocus = { overlayRecoveryCount += 1 },
            onInlineFilterVisibleChanged = { isInlineFilterVisible = it },
            onInlineFilterFocusedChanged = { isInlineFilterFocused = it },
            onXrRecentered = { recenterToastEpoch += 1 },
        )
}

@Composable
private fun rememberLoadedHostUiHolders(
    navStateProvider: () -> ConsoleNavState,
    applyNav: (ConsoleNavState) -> Unit,
): LoadedHostUiHolders = remember { LoadedHostUiHolders(navStateProvider, applyNav) }

@Composable
private fun HostCompositionLocals(
    prefs: LauncherPreferences,
    couchModeActive: Boolean = false,
    memoryStore: FocusMemoryStore,
    stageFocusRestoreEpoch: Int,
    overlayRecoveryCount: Int,
    feedback: dev.odindeck.launcher.ui.input.ConsoleFeedbackManager? = null,
    onRecenterXrAnchor: () -> Unit,
    isXrAnchorActive: Boolean,
    inTreeDialogController: dev.odindeck.launcher.ui.components.InTreeDialogBackStack,
    consoleOskController: dev.odindeck.launcher.ui.components.ConsoleOskController,
    content: @Composable () -> Unit,
) {
    val rootView = LocalView.current
    val lastInputModality by InputModalityTracker.lastModality.collectAsStateWithLifecycle()
    val onFocusTick =
        remember(feedback, rootView, prefs.hapticsEnabled, prefs.sfxEnabled) {
            {
                feedback?.onFocusMovedDebounced(rootView, prefs.hapticsEnabled, prefs.sfxEnabled)
                Unit
            }
        }
    CompositionLocalProvider(
        LocalSwapNintendoButtons provides prefs.swapNintendoButtons,
        LocalCouchModeActive provides couchModeActive,
        LocalFocusMemoryStore provides memoryStore,
        LocalInputModality provides lastInputModality,
        dev.odindeck.launcher.ui.input.LocalConsoleFocusTick provides onFocusTick,
        LocalShowSystemBadgeOnTiles provides prefs.showSystemBadgeOnTiles,
        LocalSystemIconPack provides SystemIconPack.fromId(prefs.systemIconPack),
        LocalShowRetroAchievements provides prefs.isPluginEnabled(PluginId.RETROACHIEVEMENTS),
        LocalStageFocusRestoreEpoch provides stageFocusRestoreEpoch,
        LocalOverlayFocusRecoveryEpoch provides overlayRecoveryCount,
        LocalXrAnchorRecenter provides onRecenterXrAnchor,
        LocalIsXrAnchorActive provides isXrAnchorActive,
        dev.odindeck.launcher.ui.components.LocalInTreeDialogController provides inTreeDialogController,
        dev.odindeck.launcher.ui.components.LocalConsoleOskController provides consoleOskController,
        content = content,
    )
}

@Composable
private fun collectActiveJellyfinPlayback(
    jellyfinViewModel: dev.odindeck.launcher.ui.jellyfin.JellyfinViewModel?,
): Pair<
    dev.odindeck.launcher.data.jellyfin.JellyfinPlaybackPlan?,
    dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem?,
> {
    val plan =
        jellyfinViewModel
            ?.activePlaybackPlan
            ?.collectAsStateWithLifecycle()
            ?.value
    val item =
        jellyfinViewModel
            ?.activePlaybackItem
            ?.collectAsStateWithLifecycle()
            ?.value
    return plan to item
}

internal fun shouldClearMainStageFocus(
    blockMain: Boolean,
    mainStageHasFocus: Boolean,
): Boolean = blockMain && mainStageHasFocus

@Composable
private fun ClearMainStageFocusEffect(
    blockMain: Boolean,
    mainStageHasFocus: Boolean,
) {
    val focusManager = LocalFocusManager.current
    LaunchedEffect(blockMain, mainStageHasFocus) {
        if (shouldClearMainStageFocus(blockMain, mainStageHasFocus)) {
            focusManager.clearFocus(force = true)
        }
    }
}

@Composable
private fun DisableDefaultFocusHighlight() {
    val rootView = LocalView.current
    LaunchedEffect(rootView) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            var current: View? = rootView
            while (current != null) {
                current.defaultFocusHighlightEnabled = false
                current = current.parent as? View
            }
        }
    }
}

/** Behind an open panel, the main screen can neither take focus nor be read by a screen reader. */
private fun Modifier.behindPanel(
    isPanelOpen: Boolean,
    onFocusChanged: (Boolean) -> Unit,
): Modifier = mainStageFocusBarrier(isPanelOpen, onFocusChanged).then(if (isPanelOpen) Modifier.clearAndSetSemantics { } else Modifier)

@Composable
private fun OdinDeckShell(
    deps: HostDeps,
    state: ShellUiState,
    prefs: LauncherPreferences,
    cb: HostSideEffectCallbacks,
    setters: HostStateSetters,
    activePlaybackPlan: dev.odindeck.launcher.data.jellyfin.JellyfinPlaybackPlan?,
    activePlaybackItem: dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem?,
    gamepadActions: SharedFlow<GamepadAction>,
    consoleOskController: dev.odindeck.launcher.ui.components.ConsoleOskController,
    recenterToastEpoch: Int = 0,
) {
    val navState = state.navState
    val spatial3dActive = resolveSpatial3dLayoutActive(LocalSbsStereoActive.current, prefs.xrSpatial3dLayoutEnabled)
    DisableDefaultFocusHighlight()
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = if (spatial3dActive) Color.Transparent else MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            ShellBackdrop(heroUrlFlow = deps.launcherViewModel.heroUrl, spatial3dActive = spatial3dActive)
            val (safeZoneHorizDp, safeZoneVertDp) = rememberShellSafeZonePaddingDp(deps)
            val ultraWideMaxDp = rememberUltraWideMaxWidthDp()
            val frameMod =
                (
                    if (ultraWideMaxDp != null) {
                        Modifier.align(Alignment.Center).widthIn(max = ultraWideMaxDp.dp)
                    } else {
                        Modifier
                    }
                ).displayCutoutPadding().padding(horizontal = safeZoneHorizDp.dp, vertical = safeZoneVertDp.dp)
            val oskOpen = consoleOskController.isOpen
            val showHintBarOnMain =
                shouldShowHintBar(navState, spatial3dActive) &&
                    shouldShowGamepadHintBar(prefs.hideControlHintsWithGamepad, rememberHasPhysicalGamepad())
            val dockMetrics =
                rememberShellDockMetrics(
                    deps = deps,
                    navState = navState,
                    modalState = state.modalState,
                    isMediaPlayerActive = activePlaybackPlan != null,
                    isOskOpen = oskOpen,
                    spatial3dActive = spatial3dActive,
                    showHintBarOnMain = showHintBarOnMain,
                    onModalChanged = setters.onModalChanged,
                )
            val blockMain = state.modalState.hasAnyOpen || activePlaybackPlan != null || oskOpen
            val (hudDisplayState, onPagerTabChanged) = rememberHudDisplayTab(navState.activeTab, navState.lastTransitionForward)
            CompositionLocalProvider(LocalBottomDockClearanceDp provides dockMetrics.clearanceDp) {
                Column(Modifier.fillMaxSize().then(frameMod).behindPanel(blockMain, setters.onMainStageFocusChanged)) {
                    if (HostNavCoordinator.shouldShowShellHud(navState, state.modalState)) {
                        ShellHudBar(
                            navState = navState,
                            state = state,
                            deps = deps,
                            cb = cb,
                            spatial3dActive = spatial3dActive,
                            hudActiveTab = hudDisplayState.tab,
                            hudTransitionForward = hudDisplayState.transitionForward,
                        )
                        ShellDockedSubBar(navState, state, deps, cb, spatial3dActive)
                    }
                    NonFocusableFallbackNotices()
                    ShellAnimatedStage(navState, state, deps, cb, setters, spatial3dActive, onPagerTabChanged, Modifier.weight(1f))
                    ShellHintBar(
                        navState = navState,
                        state = state,
                        prefs = prefs,
                        spatial3dActive = spatial3dActive,
                        mediaStateFlow = deps.launcherViewModel.companionRuntime.mediaController.state,
                        focusedGameFlow = deps.launcherViewModel.focusedGame,
                        onGamepadAction = cb.onGamepadAction,
                    )
                }
            }
            ShellOverlayAndToastLayer(
                deps = deps,
                state = state,
                prefs = prefs,
                cb = cb,
                setters = setters,
                frameMod = frameMod,
                dockMetrics = dockMetrics,
                activePlaybackPlan = activePlaybackPlan,
                activePlaybackItem = activePlaybackItem,
                gamepadActions = gamepadActions,
                consoleOskController = consoleOskController,
            )
            val hasDockedSubBar =
                HostNavCoordinator.shouldShowShellHud(navState, state.modalState) &&
                    hasShellDockedSubBar(navState, state, spatial3dActive)
            XrRecenterToastOverlay(
                recenterEpoch = recenterToastEpoch,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = if (hasDockedSubBar) 114.dp else 72.dp),
            )
        }
    }
}

@Composable
private fun BoxScope.ShellOverlayAndToastLayer(
    deps: HostDeps,
    state: ShellUiState,
    prefs: LauncherPreferences,
    cb: HostSideEffectCallbacks,
    setters: HostStateSetters,
    frameMod: Modifier,
    dockMetrics: ShellDockMetrics,
    activePlaybackPlan: dev.odindeck.launcher.data.jellyfin.JellyfinPlaybackPlan?,
    activePlaybackItem: dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem?,
    gamepadActions: SharedFlow<GamepadAction>,
    consoleOskController: dev.odindeck.launcher.ui.components.ConsoleOskController,
) {
    val oskOpen = consoleOskController.isOpen
    Box(modifier = Modifier.fillMaxSize().then(frameMod).blockFocusEntry(activePlaybackPlan != null || oskOpen)) {
        ShellOverlays(
            state = state,
            prefs = prefs,
            deps = deps,
            onUpdateNav = cb.onUpdateNav,
            onUpdateModal = setters.onModalChanged,
            onFocusApp = setters.onFocusApp,
            onDismissModal = { dismissHostModal(deps, state.modalState, setters.onModalChanged) },
            onDismissDrawers = { setters.onModalChanged(state.modalState.clearDrawers()) },
            bannerBottomPaddingDp = resolveBannerBottomPaddingDp(dockMetrics.clearanceDp),
        )
    }
    dev.odindeck.launcher.ui.components.ConsoleOskOverlay(
        controller = consoleOskController,
        gamepadActions = gamepadActions,
        modifier = Modifier.fillMaxSize().then(frameMod),
    )
    ShellFloatingBottomDock(dockMetrics.showDock, state.modalState, setters.onModalChanged, dockMetrics.bottomOffsetDp)
    HostJellyfinPlayerOverlay(activePlaybackPlan, activePlaybackItem, deps, gamepadActions)
}

@Composable
private fun DisplayTopologyFocusEffect(
    deps: HostDeps,
    couchModeActive: Boolean,
    hasModalOpen: Boolean,
    onRecoverStageFocus: () -> Unit,
) {
    val displayTopology by
        remember(deps.launcherViewModel) {
            deps.launcherViewModel.companionRuntime.sessionBus.state
                .map { Triple(it.activeExternalDisplayId, it.externalDisplayKind, it.couchModeActive) }
                .distinctUntilChanged()
        }.collectAsStateWithLifecycle(
            initialValue = Triple(null, dev.odindeck.launcher.core.display.ExternalDisplayKind.NONE, couchModeActive),
        )
    val config = LocalConfiguration.current
    val displayTopologySignature =
        "${displayTopology.first}:${displayTopology.second}:${displayTopology.third}:${config.screenWidthDp}x${config.screenHeightDp}"
    var lastDisplaySignature by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(displayTopologySignature) {
        if (shouldIncrementStageFocusOnDisplayChange(lastDisplaySignature, displayTopologySignature, hasModalOpen)) {
            onRecoverStageFocus()
        }
        lastDisplaySignature = displayTopologySignature
    }
}

@Composable
private fun rememberShellSafeZonePaddingDp(deps: HostDeps): Pair<Int, Int> {
    val displayState by
        remember(deps.launcherViewModel) {
            deps.launcherViewModel.companionRuntime.sessionBus.state
                .map { it.couchModeActive to it.externalDisplayKind }
                .distinctUntilChanged()
        }.collectAsStateWithLifecycle(initialValue = false to dev.odindeck.launcher.core.display.ExternalDisplayKind.NONE)
    val isXr2dActive =
        !LocalSbsStereoActive.current &&
            (
                displayState.second == dev.odindeck.launcher.core.display.ExternalDisplayKind.VITURE_BEAST ||
                    displayState.second == dev.odindeck.launcher.core.display.ExternalDisplayKind.XR_GLASSES
            )
    return dev.odindeck.launcher.ui.components.resolveDisplaySafeZonePaddingDp(
        couchModeActive = displayState.first,
        isXr2dActive = isXr2dActive,
    )
}

@Composable
private fun rememberUltraWideMaxWidthDp(): Int? {
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    return dev.odindeck.launcher.ui.components.resolveUltraWideMaxWidthDp(
        screenWidthDp = config.screenWidthDp,
        screenHeightDp = config.screenHeightDp,
        isSbsActive = LocalSbsStereoActive.current,
    )
}

@Composable
private fun ShellAnimatedStage(
    navState: ConsoleNavState,
    state: ShellUiState,
    deps: HostDeps,
    cb: HostSideEffectCallbacks,
    setters: HostStateSetters,
    spatial3dActive: Boolean,
    onPagerCurrentTabChanged: (ConsoleTab, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isRootTabMode =
        !spatial3dActive &&
            !navState.showOnboarding &&
            !navState.isSettingsOpen &&
            navState.currentDestination is TabDestination.Root
    if (isRootTabMode) {
        // Virtual page numbers only map to tabs for one tab count, so a changed tab list needs a fresh pager
        // opened on the active tab. Reusing the old one would show, or even select, an unrelated tab.
        key(state.visibleTabs) {
            TabCarouselPager(
                navState = navState,
                visibleTabs = state.visibleTabs,
                hasModalOpen = state.modalState.hasAnyOpen,
                spatial3dActive = spatial3dActive,
                onSelectTab = { tab, movedForward ->
                    cb.onTabFeedback()
                    cb.onUpdateNav(
                        ConsoleNavReducer.selectTab(
                            state = navState,
                            target = tab,
                            visibleTabs = state.visibleTabs,
                            transitionForward = movedForward,
                        ),
                    )
                },
                onCurrentPageTabChanged = onPagerCurrentTabChanged,
                modifier = modifier,
            ) { pageTab ->
                val pageNavState =
                    if (pageTab == navState.activeTab) {
                        navState
                    } else {
                        ConsoleNavReducer.selectTab(navState, pageTab, visibleTabs = state.visibleTabs)
                    }
                RenderStageForNavState(pageNavState, state, deps, cb, setters, spatial3dActive)
            }
        }
    } else {
        val catalogSwipeMod =
            Modifier.horizontalTabSwipeGesture(
                enabled =
                    shouldEnableCatalogTabSwipe(state.visibleTabs.size, navState, state.modalState.hasAnyOpen, spatial3dActive),
                onPrevTab = { cb.onGamepadAction(GamepadAction.PREV_TAB) },
                onNextTab = { cb.onGamepadAction(GamepadAction.NEXT_TAB) },
            )
        AnimatedContent(
            targetState = navState,
            contentKey = { it.screenKey },
            transitionSpec = {
                if (spatial3dActive) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    val isSub = { k: String -> k.startsWith("detail:") || k == "stats_dashboard" }
                    if (isSub(targetState.screenKey) || isSub(initialState.screenKey)) {
                        OdinDeckMotion.detailEnter() togetherWith OdinDeckMotion.detailExit()
                    } else {
                        OdinDeckMotion.tabEnter(targetState.lastTransitionForward) togetherWith
                            OdinDeckMotion.tabExit(targetState.lastTransitionForward)
                    }
                }
            },
            label = "console_screen_stage",
            modifier = modifier.then(catalogSwipeMod),
        ) { stageNavState ->
            RenderStageForNavState(stageNavState, state, deps, cb, setters, spatial3dActive)
        }
    }
}

private fun dismissHostModal(
    deps: HostDeps,
    currentModal: HostModalState,
    onModalChanged: (HostModalState) -> Unit,
) {
    if (currentModal.hasPendingLaunchDialog) {
        deps.launcherViewModel.romFolderPrompt.dismiss()
        deps.launcherViewModel.companionRuntime.xrSession
            .clearPrompt()
        return
    }
    val nextModal = HostNavCoordinator.dismissTopModalLayer(currentModal)
    if (HostNavCoordinator.shouldClearMediaDetailOnDismiss(currentModal, nextModal)) {
        deps.jellyfinViewModel?.selectMediaItem(null)
        deps.seerrViewModel?.dismissDetail()
    }
    onModalChanged(nextModal)
}

@Composable
private fun HostJellyfinPlayerOverlay(
    activePlaybackPlan: dev.odindeck.launcher.data.jellyfin.JellyfinPlaybackPlan?,
    activePlaybackItem: dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem?,
    deps: HostDeps,
    gamepadActions: SharedFlow<GamepadAction>,
) {
    val jfVm = deps.jellyfinViewModel ?: return
    if (activePlaybackPlan != null) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .sbsDepthPlane(SbsDepthPlane.OVERLAY_SCRIM)
                        .background(Color.Black),
            )
            Box(modifier = Modifier.fillMaxSize().sbsDepthPlane(SbsDepthPlane.OVERLAY).topmostFocusClamp(true)) {
                dev.odindeck.launcher.ui.jellyfin.JellyfinPlayerOverlay(
                    plan = activePlaybackPlan,
                    item = activePlaybackItem,
                    jellyfinViewModel = jfVm,
                    gamepadActions = gamepadActions,
                    onLaunchIntent = deps.onLaunchIntent,
                    onDismiss = jfVm::clearPlayback,
                    downloadsViewModel = deps.jellyfinDownloadsViewModel,
                )
            }
        }
    }
}

private fun isSpatialXmbDestination(dest: TabDestination): Boolean =
    dest is TabDestination.SystemCatalog ||
        (dest is TabDestination.Root && dest.tab == ConsoleTab.ALL_GAMES)

private fun shouldShowHintBar(
    navState: ConsoleNavState,
    spatial3dActive: Boolean,
): Boolean = !navState.showOnboarding && !spatial3dActive

@Composable
private fun ShellHintBar(
    navState: ConsoleNavState,
    state: ShellUiState,
    prefs: LauncherPreferences,
    spatial3dActive: Boolean,
    mediaStateFlow: kotlinx.coroutines.flow.StateFlow<dev.odindeck.launcher.core.media.MediaSessionSnapshot>?,
    focusedGameFlow: kotlinx.coroutines.flow.StateFlow<dev.odindeck.launcher.core.model.GameItem?>,
    onGamepadAction: (GamepadAction) -> Unit,
) {
    val hasPhysicalGamepad = rememberHasPhysicalGamepad()
    if (shouldShowHintBar(navState, spatial3dActive) &&
        shouldShowGamepadHintBar(prefs.hideControlHintsWithGamepad, hasPhysicalGamepad)
    ) {
        val hasActiveMedia = mediaStateFlow?.collectAsStateWithLifecycle()?.value?.activeSession != null
        val focusedGameIsInstalled =
            focusedGameFlow
                .collectAsStateWithLifecycle()
                .value
                ?.isInstalled != false
        val hasVisibleSubTabs = ConsoleSubTabReducer.hasVisibleSubTabs(navState, state.subTabContext)
        val hintLayout =
            resolveHintBarLayout(
                navState = navState,
                settingsFocusState = state.settingsFocusState,
                filterEditingFieldKey = state.filterEditingFieldKey,
                hasDownloads = state.hasDownloadTasks,
                hasRedumpImporter = state.isRedumpImporterConfigured,
                hasJellyfinDownloads = state.hasJellyfinDownloads,
                focusedGameIsInstalled = focusedGameIsInstalled,
                hasVisibleSubTabs = hasVisibleSubTabs,
                isXrAnchorActive = state.isXrAnchorActive,
            )
        val hintBarAlpha by animateFloatAsState(
            targetValue = if (shouldFadeHintBarForOverlay(state.modalState.hasAnyOpen)) 0f else 1f,
            animationSpec = tween(durationMillis = 150),
            label = "hint_bar_overlay_alpha",
        )
        GamepadHintBar(
            swapNintendoButtons = state.swapNintendoButtons,
            layout = hintLayout,
            onHintAction = onGamepadAction,
            hasActiveMedia = hasActiveMedia,
            modifier = Modifier.graphicsLayer { alpha = hintBarAlpha },
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.ShellHudBar(
    navState: ConsoleNavState,
    state: ShellUiState,
    deps: HostDeps,
    cb: HostSideEffectCallbacks,
    spatial3dActive: Boolean,
    hudActiveTab: ConsoleTab = navState.activeTab,
    hudTransitionForward: Boolean = navState.lastTransitionForward,
) {
    if (spatial3dActive) {
        XrSpatialHudPill(
            tabs = state.visibleTabs,
            activeTab = hudActiveTab,
            receded = isSpatialXmbDestination(navState.currentDestination),
            transitionForward = hudTransitionForward,
            onSelectTab = { tab ->
                cb.onTabFeedback()
                cb.onUpdateNav(ConsoleNavReducer.selectTab(navState, tab, visibleTabs = state.visibleTabs))
            },
            onPrevTab = { cb.onGamepadAction(GamepadAction.PREV_TAB) },
            onNextTab = { cb.onGamepadAction(GamepadAction.NEXT_TAB) },
            mediaStateFlow = deps.launcherViewModel.companionRuntime.mediaController.state,
            onOpenQuickDrawer = { cb.onGamepadAction(GamepadAction.QUICK_MENU) },
            onOpenMediaDrawer = { cb.onGamepadAction(GamepadAction.MEDIA_OVERLAY) },
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp, bottom = 4.dp),
        )
        return
    }
    ConsoleHudBar(
        activeTab = hudActiveTab,
        isSyncing = state.isSyncing,
        activeDownloadCount =
            if (
                dev.odindeck.launcher.core.config.StreamingOnlyPolicy.shouldShowDownloadQueueBadge(
                    activeDownloadCount = state.activeDownloadCount,
                    streamingOnlyActive = state.streamingOnlyActive,
                    hasJellyfinDownloads = state.hasJellyfinDownloads,
                )
            ) {
                state.activeDownloadCount
            } else {
                0
            },
        visibleTabs = state.visibleTabs,
        scrapeProgressFlow = deps.launcherViewModel.libraryScrapeProgress,
        mediaStateFlow = deps.launcherViewModel.companionRuntime.mediaController.state,
        tailscaleConnected = state.tailscaleConnected,
        showTailscaleBadge = state.showTailscaleBadge,
        transitionForward = hudTransitionForward,
        onSelectTab = { tab ->
            cb.onTabFeedback()
            cb.onUpdateNav(ConsoleNavReducer.selectTab(navState, tab, visibleTabs = state.visibleTabs))
        },
        onOpenSettings = { cb.onUpdateNav(ConsoleNavReducer.openSettings(navState)) },
        onPrevTab = { cb.onGamepadAction(GamepadAction.PREV_TAB) },
        onNextTab = { cb.onGamepadAction(GamepadAction.NEXT_TAB) },
        onOpenAppDrawer = { cb.onGamepadAction(GamepadAction.APP_DRAWER) },
        onOpenGlobalSearch = { cb.onGamepadAction(GamepadAction.GLOBAL_SEARCH) },
        onOpenQuickDrawer = { cb.onGamepadAction(GamepadAction.QUICK_MENU) },
        onOpenMediaDrawer = { cb.onGamepadAction(GamepadAction.MEDIA_OVERLAY) },
    )
}

@Immutable
private data class HudDisplayState(
    val tab: ConsoleTab,
    val transitionForward: Boolean,
)

@Composable
private fun rememberHudDisplayTab(
    activeTab: ConsoleTab,
    navTransitionForward: Boolean,
): Pair<HudDisplayState, (ConsoleTab, Boolean) -> Unit> {
    var displayState by remember { mutableStateOf(HudDisplayState(activeTab, navTransitionForward)) }
    LaunchedEffect(activeTab, navTransitionForward) {
        displayState = HudDisplayState(activeTab, navTransitionForward)
    }
    return displayState to { tab, forward ->
        displayState = HudDisplayState(tab, forward)
    }
}
