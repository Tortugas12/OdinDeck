package dev.odindeck.launcher.ui

import android.content.Intent
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.saves.ConflictResolution
import dev.odindeck.launcher.data.saves.SaveConflict
import dev.odindeck.launcher.data.telemetry.RetroArchPlayState
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.components.ConsoleAlertDialog
import dev.odindeck.launcher.ui.components.ConsoleButton
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleTextButton
import dev.odindeck.launcher.ui.components.GamepadHint
import dev.odindeck.launcher.ui.components.consoleDialogKeys
import dev.odindeck.launcher.ui.components.rememberDialogInitialFocusRequester
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.LocalSwapNintendoButtons
import dev.odindeck.launcher.ui.settings.SettingsFocusState
import dev.odindeck.launcher.ui.settings.SettingsFocusZone
import dev.odindeck.launcher.ui.streaming.StreamingServicesViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Stable
internal data class HostDeps(
    val onLaunchIntent: (Intent) -> Unit,
    val onRequestHomeRole: () -> Unit,
    val onOpenDeviceSettings: () -> Unit,
    val onOpenOverlayPermissionSettings: () -> Unit = {},
    val onPickRomFolder: () -> Unit,
    val onPickBiosFolder: () -> Unit,
    val onPickThemesFolder: () -> Unit,
    val onPickDriversFolder: () -> Unit = {},
    val onEnsureNotificationPermission: () -> Unit,
    val onPickSystemIcon: (platformId: String, slug: String) -> Unit,
    val onMarkPcStreamLaunch: () -> Unit = {},
    val launcherViewModel: LauncherViewModel,
    val settingsViewModel: SettingsViewModel,
    val streamingServicesViewModel: StreamingServicesViewModel,
    val jellyfinViewModel: dev.odindeck.launcher.ui.jellyfin.JellyfinViewModel? = null,
    val jellyfinDownloadsViewModel: dev.odindeck.launcher.ui.jellyfin.JellyfinDownloadsViewModel? = null,
    val redumpImporterViewModel: dev.odindeck.launcher.ui.downloads.RedumpImporterViewModel? = null,
    val seerrViewModel: dev.odindeck.launcher.ui.discover.SeerrViewModel? = null,
) {
    fun launchOrDownload(
        game: GameItem,
        launchIn3dSbs: Boolean? = null,
    ) {
        if (!game.isInstalled && game.sourceType != SourceType.PLAYNITE_PC) {
            onEnsureNotificationPermission()
        }
        if (game.sourceType == SourceType.PLAYNITE_PC) {
            onMarkPcStreamLaunch()
        }
        launcherViewModel.launchGame(game, onLaunchIntent, launchIn3dSbs = launchIn3dSbs)
    }
}

internal enum class ActiveDrawer {
    MEDIA,
    APPS,
    QUICK_CONSOLE,
    SETTINGS,
}

internal fun resolveActiveDrawerFocusTarget(
    activeDrawer: ActiveDrawer?,
    hasBlockingDialog: Boolean = false,
): ActiveDrawer? = if (hasBlockingDialog) null else activeDrawer

@Immutable
data class GamepadHintBarLayout(
    val leftPinned: List<GamepadHint> = emptyList(),
    val contextual: List<GamepadHint> = emptyList(),
    val rightPinned: List<GamepadHint> = emptyList(),
) {
    val allHints: List<GamepadHint> get() = leftPinned + contextual + rightPinned
}

internal object HintBarAnchors {
    val tabNav = GamepadHint("L1", "Tabs", GamepadAction.PREV_TAB, "R1", GamepadAction.NEXT_TAB)
    val subTabNav = GamepadHint("L2", "Sub-Tabs", GamepadAction.PREV_SUB_TAB, "R2", GamepadAction.NEXT_SUB_TAB)
    val globalSearch = GamepadHint("L1+R1", "Search", GamepadAction.GLOBAL_SEARCH)
    val xrRecenter = GamepadHint("L3+R3", "Recenter", GamepadAction.RECENTER_XR_ANCHOR)
    val settingsNav = GamepadHint("L1", "Categories", GamepadAction.PREV_TAB, "R1", GamepadAction.NEXT_TAB)
    val globalRight =
        listOf(
            globalSearch,
            GamepadHint("L3", "Apps", GamepadAction.APP_DRAWER),
            GamepadHint("R3", "Audio", GamepadAction.MEDIA_OVERLAY),
            GamepadHint("Select", "Settings", GamepadAction.SETTINGS_DRAWER),
            GamepadHint("Start", "Menu", GamepadAction.QUICK_MENU),
            GamepadHint("Home", "Dashboard", GamepadAction.GO_HOME),
        )

    fun globalRightFor(
        destination: TabDestination,
        isXrAnchorActive: Boolean = false,
    ): List<GamepadHint> {
        val base =
            if (destination == TabDestination.Root(ConsoleTab.HOME)) {
                globalRight.filterNot { it.action == GamepadAction.GO_HOME }
            } else {
                globalRight
            }
        return if (isXrAnchorActive) base + xrRecenter else base
    }

    fun leftPinnedFor(hasVisibleSubTabs: Boolean): List<GamepadHint> = if (hasVisibleSubTabs) listOf(tabNav, subTabNav) else listOf(tabNav)
}

internal fun resolveHintBarLayout(
    navState: ConsoleNavState,
    settingsFocusState: SettingsFocusState,
    filterEditingFieldKey: String?,
    hasDownloads: Boolean = false,
    hasRedumpImporter: Boolean = false,
    hasJellyfinDownloads: Boolean = false,
    focusedGameIsInstalled: Boolean = true,
    hasVisibleSubTabs: Boolean = false,
    isXrAnchorActive: Boolean = false,
): GamepadHintBarLayout =
    when {
        navState.isSettingsOpen -> resolveSettingsHintBarLayout(settingsFocusState)
        filterEditingFieldKey != null ->
            GamepadHintBarLayout(leftPinned = listOf(GamepadHint("BACK", "Done", GamepadAction.BACK)))
        navState.currentDestination is TabDestination.GameDetail ||
            navState.currentDestination == TabDestination.StatsDashboard ||
            navState.currentDestination == TabDestination.BiosBrowser ||
            navState.currentDestination == TabDestination.GpuDriverManager ->
            GamepadHintBarLayout(
                leftPinned = listOf(GamepadHint("BACK", "Back", GamepadAction.BACK)),
                contextual = listOf(GamepadHint("CONFIRM", "Select")),
                rightPinned = HintBarAnchors.globalRightFor(navState.currentDestination, isXrAnchorActive),
            )
        navState.currentDestination == TabDestination.Root(ConsoleTab.SYSTEMS) ->
            GamepadHintBarLayout(
                leftPinned = HintBarAnchors.leftPinnedFor(hasVisibleSubTabs),
                contextual =
                    listOf(
                        GamepadHint("CONFIRM", "Open System"),
                        GamepadHint("X", "System Options", GamepadAction.QUICK_ACTIONS),
                    ),
                rightPinned = HintBarAnchors.globalRightFor(navState.currentDestination, isXrAnchorActive),
            )
        navState.currentDestination == TabDestination.Root(ConsoleTab.STREAMING) ->
            GamepadHintBarLayout(
                leftPinned = HintBarAnchors.leftPinnedFor(hasVisibleSubTabs),
                contextual = listOf(GamepadHint("CONFIRM", "Launch")),
                rightPinned = HintBarAnchors.globalRightFor(navState.currentDestination, isXrAnchorActive),
            )
        navState.currentDestination == TabDestination.Root(ConsoleTab.MEDIA) ->
            resolveMediaHintBarLayout(navState, hasVisibleSubTabs, isXrAnchorActive)
        navState.currentDestination == TabDestination.Root(ConsoleTab.DISCOVER) ->
            resolveDiscoverHintBarLayout(navState, hasVisibleSubTabs, isXrAnchorActive)
        navState.currentDestination == TabDestination.Root(ConsoleTab.BIOS) ->
            GamepadHintBarLayout(
                leftPinned = HintBarAnchors.leftPinnedFor(hasVisibleSubTabs),
                contextual = listOf(GamepadHint("CONFIRM", "Select")),
                rightPinned = HintBarAnchors.globalRightFor(navState.currentDestination, isXrAnchorActive),
            )
        navState.currentDestination == TabDestination.Root(ConsoleTab.DOWNLOADS) ->
            resolveDownloadsHintBarLayout(
                navState,
                hasDownloads,
                hasRedumpImporter,
                hasJellyfinDownloads,
                hasVisibleSubTabs,
                isXrAnchorActive,
            )
        navState.supportsFilterBar ->
            resolveFilterableHintBarLayout(navState, focusedGameIsInstalled, hasVisibleSubTabs, isXrAnchorActive)
        else ->
            GamepadHintBarLayout(
                leftPinned = HintBarAnchors.leftPinnedFor(hasVisibleSubTabs),
                contextual =
                    listOf(
                        GamepadHint("CONFIRM", if (focusedGameIsInstalled) "Play" else "Details"),
                        GamepadHint("X", "Details", GamepadAction.QUICK_ACTIONS),
                    ),
                rightPinned = HintBarAnchors.globalRightFor(navState.currentDestination, isXrAnchorActive),
            )
    }

private fun resolveMediaHintBarLayout(
    navState: ConsoleNavState,
    hasVisibleSubTabs: Boolean,
    isXrAnchorActive: Boolean,
): GamepadHintBarLayout =
    GamepadHintBarLayout(
        leftPinned = HintBarAnchors.leftPinnedFor(hasVisibleSubTabs),
        contextual =
            buildList {
                if (navState.showFilterBar) {
                    add(GamepadHint("BACK", "Close Filter", GamepadAction.BACK))
                    add(GamepadHint("Y", "Filter", GamepadAction.FILTER_BAR))
                } else {
                    add(GamepadHint("CONFIRM", "Play"))
                    add(GamepadHint("X", "Details", GamepadAction.QUICK_ACTIONS))
                    add(GamepadHint("Y", "Filter", GamepadAction.FILTER_BAR))
                }
            },
        rightPinned = HintBarAnchors.globalRightFor(navState.currentDestination, isXrAnchorActive),
    )

private fun resolveDiscoverHintBarLayout(
    navState: ConsoleNavState,
    hasVisibleSubTabs: Boolean,
    isXrAnchorActive: Boolean,
): GamepadHintBarLayout =
    GamepadHintBarLayout(
        leftPinned = HintBarAnchors.leftPinnedFor(hasVisibleSubTabs),
        contextual =
            buildList {
                if (navState.showFilterBar) {
                    add(GamepadHint("BACK", "Close Filter", GamepadAction.BACK))
                    if (navState.supportsFilterBar) {
                        add(GamepadHint("Y", "Filter", GamepadAction.FILTER_BAR))
                    }
                } else {
                    add(GamepadHint("CONFIRM", "Select"))
                    if (navState.supportsFilterBar) {
                        add(GamepadHint("Y", "Filter", GamepadAction.FILTER_BAR))
                    }
                }
            },
        rightPinned = HintBarAnchors.globalRightFor(navState.currentDestination, isXrAnchorActive),
    )

private fun resolveDownloadsHintBarLayout(
    navState: ConsoleNavState,
    hasDownloads: Boolean,
    hasRedumpImporter: Boolean,
    hasJellyfinDownloads: Boolean,
    hasVisibleSubTabs: Boolean,
    isXrAnchorActive: Boolean,
): GamepadHintBarLayout =
    GamepadHintBarLayout(
        leftPinned = HintBarAnchors.leftPinnedFor(hasVisibleSubTabs),
        contextual =
            buildList {
                if (hasDownloads || hasRedumpImporter || hasJellyfinDownloads) {
                    add(GamepadHint("CONFIRM", "Select"))
                }
            },
        rightPinned = HintBarAnchors.globalRightFor(navState.currentDestination, isXrAnchorActive),
    )

private fun resolveSettingsHintBarLayout(settingsFocusState: SettingsFocusState): GamepadHintBarLayout =
    when {
        settingsFocusState.editingFieldKey != null ->
            GamepadHintBarLayout(leftPinned = listOf(GamepadHint("BACK", "Done", GamepadAction.BACK)))
        settingsFocusState.zone == SettingsFocusZone.DETAIL_PANE ->
            GamepadHintBarLayout(
                leftPinned = listOf(HintBarAnchors.settingsNav),
                contextual =
                    listOf(
                        GamepadHint("CONFIRM", "Select / Edit"),
                        GamepadHint("BACK", "Categories", GamepadAction.BACK),
                    ),
            )
        else ->
            GamepadHintBarLayout(
                leftPinned = listOf(HintBarAnchors.settingsNav),
                contextual =
                    listOf(
                        GamepadHint("CONFIRM", "Open"),
                        GamepadHint("BACK", "Close Settings", GamepadAction.BACK),
                    ),
            )
    }

private fun resolveFilterableHintBarLayout(
    navState: ConsoleNavState,
    focusedGameIsInstalled: Boolean = true,
    hasVisibleSubTabs: Boolean = false,
    isXrAnchorActive: Boolean = false,
): GamepadHintBarLayout =
    GamepadHintBarLayout(
        leftPinned = HintBarAnchors.leftPinnedFor(hasVisibleSubTabs),
        contextual =
            buildList {
                if (navState.showFilterBar) {
                    add(GamepadHint("BACK", "Close Filter", GamepadAction.BACK))
                    add(GamepadHint("Y", "Filter", GamepadAction.FILTER_BAR))
                } else {
                    add(GamepadHint("CONFIRM", if (focusedGameIsInstalled) "Play" else "Details"))
                    if (navState.currentDestination is TabDestination.SystemCatalog) {
                        add(GamepadHint("BACK", "Back", GamepadAction.BACK))
                    }
                    add(GamepadHint("X", "Details", GamepadAction.QUICK_ACTIONS))
                    add(GamepadHint("Y", "Filter", GamepadAction.FILTER_BAR))
                }
            },
        rightPinned = HintBarAnchors.globalRightFor(navState.currentDestination, isXrAnchorActive),
    )

internal fun resolveHintsForState(
    navState: ConsoleNavState,
    settingsFocusState: SettingsFocusState,
    filterEditingFieldKey: String?,
    hasDownloads: Boolean = false,
    hasRedumpImporter: Boolean = false,
    hasJellyfinDownloads: Boolean = false,
    focusedGameIsInstalled: Boolean = true,
    hasVisibleSubTabs: Boolean = false,
    isXrAnchorActive: Boolean = false,
): List<GamepadHint> =
    resolveHintBarLayout(
        navState,
        settingsFocusState,
        filterEditingFieldKey,
        hasDownloads,
        hasRedumpImporter,
        hasJellyfinDownloads,
        focusedGameIsInstalled,
        hasVisibleSubTabs,
        isXrAnchorActive,
    ).allHints

@Composable
internal fun ConsoleSnackbarOverlay(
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
        modifier =
            modifier
                .focusProperties {
                    canFocus = false
                    onEnter = { cancelFocusChange() }
                }.focusGroup(),
        action = {
            Text(
                text = stringResource(R.string.ui_dismiss),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .focusProperties { canFocus = false }
                        .pointerInput(onDismiss) { detectTapGestures { onDismiss() } }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        },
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
internal fun SaveConflictDialog(
    conflict: SaveConflict,
    problem: String?,
    onResolve: (ConflictResolution) -> Unit,
    onPostpone: () -> Unit,
) {
    val swapNintendo = LocalSwapNintendoButtons.current
    val primaryFocus = rememberDialogInitialFocusRequester(conflict.slot)
    ConsoleAlertDialog(
        onDismissRequest = onPostpone,
        modifier = Modifier.consoleDialogKeys(swapNintendo, onPostpone),
        title = { Text(stringResource(R.string.ui_save_sync_conflict_detected)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Local and server saves diverged for slot '${conflict.slot}'. " +
                        "Rolling local backups are preserved automatically. Choose which version to keep:",
                )
                // The banner is dimmed behind this dialog, so say here why the last choice did not work.
                problem?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        },
        confirmButton = {
            ConsoleButton(
                onClick = { onResolve(ConflictResolution.BACKUP_BOTH_KEEP_LOCAL) },
                focusRequester = primaryFocus,
            ) {
                Text(stringResource(R.string.ui_backup_both_keep_local))
            }
        },
        dismissButton = {
            Column {
                ConsoleOutlinedButton(
                    onClick = { onResolve(ConflictResolution.USE_SERVER) },
                ) { Text(stringResource(R.string.ui_use_server)) }
                ConsoleTextButton(onClick = { onResolve(ConflictResolution.KEEP_LOCAL) }) { Text(stringResource(R.string.ui_keep_local)) }
                ConsoleTextButton(onClick = onPostpone) { Text(stringResource(R.string.ui_decide_later)) }
            }
        },
    )
}

internal fun buildHostSettingsActions(
    navState: ConsoleNavState,
    prefs: LauncherPreferences,
    deps: HostDeps,
    scope: CoroutineScope,
    onUpdateNav: (ConsoleNavState) -> Unit,
    onBack: () -> Unit,
): SettingsActions {
    val launcherVm = deps.launcherViewModel
    val settingsVm = deps.settingsViewModel
    val companion = launcherVm.companionRuntime
    return SettingsActions(
        onSaveRomm = { url, token, trust, tsUrl ->
            launcherVm.postBanner(null)
            settingsVm.saveRommConfig(url, token, trust, tsUrl)
        },
        onPairRommCode = { url, code, trust, tsUrl ->
            launcherVm.postBanner(null)
            settingsVm.pairRommWithCode(url, code, trust, tsUrl)
        },
        onTestRomm = settingsVm::testRommConnection,
        onSyncRommNow = { launcherVm.syncAllLibraries(prefs.allowRootSaves, prefs.allowShizukuSaves) },
        onDisconnectRomm = settingsVm::disconnectRomm,
        onSaveRedumpImporter = { u, t, trust, ts -> deps.redumpImporterViewModel?.saveAndTestConnection(u, t, trust, ts) },
        onTestRedumpImporter = { deps.redumpImporterViewModel?.refreshSession() },
        onDisconnectRedumpImporter = { deps.redumpImporterViewModel?.disconnect() },
        onSaveSeerr = { u, key, trust, ts, mode -> deps.seerrViewModel?.saveAndTestConnection(u, key, trust, ts, mode) },
        onTestSeerr = { deps.seerrViewModel?.testConnection() },
        onSetServerTrust = settingsVm::setServerTrust,
        onDisconnectSeerr = { deps.seerrViewModel?.disconnect() },
        onSavePcStreaming = settingsVm::savePcStreamingConfig,
        onDiscoverPc = settingsVm::discoverPcOnLan,
        onPairPcCode = settingsVm::pairPcWithCode,
        onTestPcConnection = settingsVm::testPcStreamingConnection,
        onSelectPcStreamingClient = deps.streamingServicesViewModel::selectPcStreamingClient,
        onLaunchStreamingService = { service -> launchHostStreamingService(deps, service) },
        onOpenUsbAnywhere = { launcherVm.launchUsbAnywhere(deps.onLaunchIntent) },
        onConnectTailscale = { settingsVm.manageTailscale("connect", deps.onLaunchIntent) },
        onDisconnectTailscale = { settingsVm.manageTailscale("disconnect") },
        onOpenTailscaleApp = { settingsVm.manageTailscale("open", deps.onLaunchIntent) },
        onSaveScrapers = settingsVm::saveScraperConfig,
        onSaveRa = settingsVm::saveRaConfig,
        onTestScraperConnections = settingsVm::testScraperAndRaConnections,
        onStartLibraryScrape = { forceAll ->
            launcherVm.dispatchScrape(ScrapeCommand.Library(forceAll, prefs.enabledScraperIds))
        },
        onCancelLibraryScrape = { launcherVm.dispatchScrape(ScrapeCommand.Cancel) },
        onSelectTheme = settingsVm::selectTheme,
        onUpdatePrefs = settingsVm::updatePreferences,
        onRequestHomeRole = deps.onRequestHomeRole,
        onOpenDeviceSettings = deps.onOpenDeviceSettings,
        onOpenOverlayPermissionSettings = deps.onOpenOverlayPermissionSettings,
        onOffloadSystemRoms = { slug -> launcherVm.offloadLocalRom(canonicalSlug = slug) },
        onPickRomFolder = deps.onPickRomFolder,
        onPickBiosFolder = deps.onPickBiosFolder,
        onPickThemesFolder = deps.onPickThemesFolder,
        onScanLocalRoms = { launcherVm.syncAllLibraries(localOnly = true) },
        onOpenBiosManager = {
            onUpdateNav(ConsoleNavReducer.openBiosBrowser(navState, returnToSettingsSection = navState.settingsSection))
        },
        onOpenGpuDriverManager = {
            onUpdateNav(
                ConsoleNavReducer.openGpuDriverManager(navState, returnToSettingsSection = navState.settingsSection),
            )
        },
        onTogglePlugin = settingsVm::togglePlugin,
        onResetPluginsToDefault = settingsVm::resetPluginsToDefault,
        onToggleExternalPlugin = { pluginId, enabled ->
            settingsVm.updatePreferences { it.withExternalPluginEnabled(pluginId, enabled) }
        },
        onRefreshExternalPlugins = companion.externalPluginBridge::refresh,
        onSetUltraWide = companion.xrSession::setUltraWide,
        onSet3dSbsActive = {
            companion.xrSession.sendCommand(dev.odindeck.plugin.XrCommandDto(dev.odindeck.plugin.XrCommandDto.SET_3D_SBS, boolValue = it))
        },
        onSetImuTelemetryEnabled = companion.externalPluginBridge::setImuTelemetryEnabled,
        onTestRetroArchUdp = { port ->
            scope.launch {
                val st = companion.retroArchUdpClient.queryStatus(port)
                launcherVm.postBanner("RetroArch UDP :$port → ${st.state.name}", isError = st.state == RetroArchPlayState.OFFLINE)
            }
        },
        onRefreshDisplays = companion.orchestrator::refreshDisplays,
        onConnectJellyfin = { url, user, pass, trust, tsUrl, mode ->
            deps.jellyfinViewModel?.connectWithPassword(url, user, pass, trust, tsUrl, mode)
        },
        onStartJellyfinQuickConnect = { url, trust, tsUrl, mode ->
            deps.jellyfinViewModel?.startQuickConnect(url, trust, tsUrl, mode)
        },
        onCancelJellyfinQuickConnect = { deps.jellyfinViewModel?.cancelQuickConnect() },
        onTestJellyfin = { deps.jellyfinViewModel?.testConnection() },
        onDisconnectJellyfin = { deps.jellyfinViewModel?.disconnect() },
        onBack = onBack,
    )
}

private fun launchHostStreamingService(
    deps: HostDeps,
    service: dev.odindeck.launcher.data.pc.ResolvedStreamingService,
) {
    val companion = deps.launcherViewModel.companionRuntime
    deps.streamingServicesViewModel.launchService(
        service = service,
        onLaunchIntent = { intent ->
            companion.externalLaunchCoordinator.launchExternalApp(
                intent = intent,
                targetPackage = intent.component?.packageName ?: intent.`package`,
            )
        },
        onBanner = { msg, err -> deps.settingsViewModel.emitBanner(msg, err) },
    )
}
