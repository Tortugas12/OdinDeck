package dev.odindeck.launcher.core.display

import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.plugin.ExternalPluginBridge
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import dev.odindeck.plugin.XrCommandDto
import dev.odindeck.plugin.XrDeviceStateDto
import dev.odindeck.plugin.XrDisplayAspectMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

internal const val WEAR_OFF_DEBOUNCE_MS = 1_500L
internal const val WEAR_ON_DEBOUNCE_MS = 400L

internal fun resolveEffectiveWornState(
    xrState: XrDeviceStateDto?,
    wearAutoFlipEnabled: Boolean,
): Boolean {
    if (!wearAutoFlipEnabled) return true
    if (xrState == null || !xrState.isConnected || !xrState.wearStatusSupported) return true
    return xrState.isWorn
}

internal fun resolveWearDebounceDelayMs(targetWorn: Boolean): Long = if (targetWorn) WEAR_ON_DEBOUNCE_MS else WEAR_OFF_DEBOUNCE_MS

internal const val SBS_MODE_SWITCH_TIMEOUT_MS = 4_500L
internal const val SBS_MODE_SETTLE_DELAY_MS = 300L

internal fun resolveSbsLaunchSwitchNeeded(
    isXrConnected: Boolean,
    isExternalDisplaySbsWide: Boolean,
    pluginReportedSbsActive: Boolean,
    target3dSbs: Boolean,
): Boolean = isXrConnected && (isExternalDisplaySbsWide != target3dSbs || pluginReportedSbsActive != target3dSbs)

internal fun resolveSbsExitRestoreTarget(
    savedLauncherSbs: Boolean?,
    isExternalDisplaySbsWide: Boolean,
    pluginReportedSbsActive: Boolean,
): Boolean? {
    val target = savedLauncherSbs ?: return null
    return target.takeIf { isExternalDisplaySbsWide != target || pluginReportedSbsActive != target }
}

internal fun reconcileSession3dSbsActive(
    plugin3dSbsActive: Boolean,
    hasExternalDisplay: Boolean,
    isExternalDisplaySbsWide: Boolean,
    pluginConnected: Boolean = true,
): Boolean =
    if (hasExternalDisplay) {
        if (pluginConnected) {
            plugin3dSbsActive && isExternalDisplaySbsWide
        } else {
            isExternalDisplaySbsWide
        }
    } else {
        plugin3dSbsActive
    }

/**
 * Coordinates XR glasses sessions: 2D-default / 3D SBS launch decisions, auto-revert to 2D on return,
 * Quick Console XR commands, and handheld external-screen mode persistence.
 */
@Singleton
class XrSessionController
    @Inject
    constructor(
        private val bridge: ExternalPluginBridge,
        private val themePackRepository: ThemePackRepository,
        private val sessionBus: CompanionSessionBus,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val _pendingGame = MutableStateFlow<GameItem?>(null)
        private var stateJob: Job? = null
        private var glanceJob: Job? = null
        private var wearJob: Job? = null
        private var depthPrefJob: Job? = null
        private var displaySyncJob: Job? = null
        private var sessionActive = false

        @Volatile private var launcherSbsBeforeGame: Boolean? = null

        @Volatile private var sbsSwitchPendingUntilMs: Long = 0L

        @Volatile private var mediaPlaybackPausedSbs: Boolean = false

        private var wasXrConnected: Boolean = false

        val pendingGame: StateFlow<GameItem?> = _pendingGame.asStateFlow()

        fun start() {
            if (stateJob != null) return
            stateJob =
                scope.launch {
                    bridge.xrState.collect { state ->
                        val prevConnected = wasXrConnected
                        val nowConnected = state?.isConnected == true
                        wasXrConnected = nowConnected
                        if (!nowConnected) {
                            sbsSwitchPendingUntilMs = 0L
                            mediaPlaybackPausedSbs = false
                        }
                        sessionBus.updateState { current ->
                            if (state?.is3dSbsActive == true && current.isExternalDisplaySbsWide) {
                                sbsSwitchPendingUntilMs = 0L
                            }
                            val isPending = System.currentTimeMillis() < sbsSwitchPendingUntilMs
                            val reconciled =
                                reconcileSession3dSbsActive(
                                    plugin3dSbsActive = state?.is3dSbsActive == true,
                                    hasExternalDisplay = current.activeExternalDisplayId != null,
                                    isExternalDisplaySbsWide = current.isExternalDisplaySbsWide,
                                    pluginConnected = nowConnected,
                                )
                            current.copy(
                                xrState = state,
                                isSession3dSbsActive = if (isPending) true else reconciled,
                            )
                        }
                        if (nowConnected && !prevConnected) maybeAutoEnable3dSbsOnConnect(state)
                    }
                }
            glanceJob =
                scope.launch {
                    combine(
                        themePackRepository.observePreferences().map { p ->
                            Triple(p.xrGlanceDownEnabled, p.xrGlanceDownTriggerPitchDeg, p.xrGlanceDownDebounceMs)
                        },
                        bridge.xrState.map { it?.isConnected == true }.distinctUntilChanged(),
                    ) { cfg, connected -> cfg to connected }
                        .distinctUntilChanged()
                        .collect { (cfg, connected) ->
                            sessionBus.updateState { it.copy(xrGlanceDownEnabled = cfg.first) }
                            if (!connected) return@collect
                            bridge.sendXrCommand(
                                XrCommandDto(
                                    type = XrCommandDto.SET_GLANCE_DOWN_CONFIG,
                                    boolValue = cfg.first,
                                    intValue = cfg.second,
                                    stringValue = cfg.third.toString(),
                                ),
                            )
                        }
                }
            depthPrefJob =
                scope.launch {
                    themePackRepository
                        .observePreferences()
                        .map { it.xrSbsUiDepthStep }
                        .distinctUntilChanged()
                        .collect { step ->
                            sessionBus.updateState { it.copy(xrSbsUiDepthStep = step) }
                        }
                }
            wearJob =
                scope.launch {
                    combine(
                        bridge.xrState,
                        themePackRepository.observePreferences().map { it.xrWearAutoFlipEnabled }.distinctUntilChanged(),
                        sessionBus.state.map { it.activeGame != null }.distinctUntilChanged(),
                    ) { xrState, enabled, hasActiveGame ->
                        Triple(resolveEffectiveWornState(xrState, enabled), hasActiveGame, enabled)
                    }.distinctUntilChanged().collectLatest { (desiredWorn, hasActiveGame, _) ->
                        if (hasActiveGame) return@collectLatest
                        if (desiredWorn == sessionBus.state.value.isGlassesWornDebounced) return@collectLatest
                        delay(resolveWearDebounceDelayMs(desiredWorn))
                        if (sessionBus.state.value.activeGame == null) {
                            sessionBus.updateState { it.copy(isGlassesWornDebounced = desiredWorn) }
                        }
                    }
                }
            displaySyncJob = launchDisplaySyncJob()
        }

        private fun launchDisplaySyncJob(): Job =
            scope.launch {
                combine(
                    sessionBus.state.map {
                        Triple(it.isExternalDisplaySbsWide, it.activeGame != null, it.activeExternalDisplayId != null)
                    },
                    bridge.xrState.map { it?.isConnected == true },
                ) { displayInfo, xrConnected -> displayInfo to xrConnected }
                    .distinctUntilChanged()
                    .collect { (displayInfo, xrConnected) ->
                        val (isSbsWide, hasActiveGame, hasExternal) = displayInfo
                        if (!hasExternal) {
                            if (!xrConnected && sessionBus.state.value.isSession3dSbsActive) {
                                sessionBus.updateState { it.copy(isSession3dSbsActive = false) }
                            }
                            return@collect
                        }
                        if (hasActiveGame) return@collect
                        if (!xrConnected) {
                            if (sessionBus.state.value.isSession3dSbsActive != isSbsWide) {
                                sessionBus.updateState { it.copy(isSession3dSbsActive = isSbsWide) }
                            }
                            return@collect
                        }
                        if (isSbsWide) sbsSwitchPendingUntilMs = 0L
                        val isPending = System.currentTimeMillis() < sbsSwitchPendingUntilMs
                        if (!isPending && sessionBus.state.value.isSession3dSbsActive != isSbsWide) {
                            sessionBus.updateState { it.copy(isSession3dSbsActive = isSbsWide) }
                        }
                        if (
                            XrLaunchPolicy.shouldDisplaySyncRevertStaleSbs(
                                isExternalDisplaySbsWide = isSbsWide,
                                pluginReportedSbsActive = bridge.xrState.value?.is3dSbsActive == true,
                                isSbsSwitchPending = isPending,
                            )
                        ) {
                            bridge.sendXrCommand(XrCommandDto(type = XrCommandDto.SET_3D_SBS, boolValue = false))
                        }
                    }
            }

        private fun maybeAutoEnable3dSbsOnConnect(state: XrDeviceStateDto?) {
            scope.launch {
                val prefs = themePackRepository.observePreferences().first()
                val bus = sessionBus.state.value
                val shouldEnable =
                    XrLaunchPolicy.shouldAutoEnable3dSbsOnConnect(
                        wasConnected = false,
                        isConnected = true,
                        default3dSbsOnConnect = prefs.xrDefault3dSbsOnConnect,
                        ultraWideEnabled = prefs.xrUltraWideModeEnabled,
                        hasActiveGame = bus.activeGame != null,
                        isAlreadySbsWide = bus.isExternalDisplaySbsWide,
                        pluginAlreadySbs = state?.is3dSbsActive == true,
                    )
                if (!shouldEnable) return@launch
                sbsSwitchPendingUntilMs = System.currentTimeMillis() + SBS_MODE_SWITCH_TIMEOUT_MS
                bridge.sendXrCommand(
                    XrCommandDto(
                        type = XrCommandDto.SET_ASPECT_MODE,
                        stringValue = XrDisplayAspectMode.STANDARD.name,
                    ),
                )
                val result = bridge.sendXrCommand(XrCommandDto(type = XrCommandDto.SET_3D_SBS, boolValue = true))
                if (result.ok) {
                    sessionBus.updateState { it.copy(isSession3dSbsActive = true) }
                } else {
                    sbsSwitchPendingUntilMs = 0L
                }
            }
        }

        fun stop() {
            stateJob?.cancel()
            stateJob = null
            glanceJob?.cancel()
            glanceJob = null
            wearJob?.cancel()
            wearJob = null
            depthPrefJob?.cancel()
            depthPrefJob = null
            displaySyncJob?.cancel()
            displaySyncJob = null
            wasXrConnected = false
            sbsSwitchPendingUntilMs = 0L
            mediaPlaybackPausedSbs = false
        }

        suspend fun resolveLaunch(game: GameItem): Launch3dResolution {
            val prefs = themePackRepository.observePreferences().first()
            return XrLaunchPolicy.resolve3dLaunchAction(
                isXrConnected = bridge.xrState.value?.isConnected == true,
                is3dCapable = XrLaunchPolicy.isGame3dCapable(game.platformSlug, game.id, prefs.sbs3dGameIds),
                gameId = game.id,
                always3dIds = prefs.sbs3dAlwaysGameIds,
                neverPromptIds = prefs.sbs3dNeverPromptGameIds,
            )
        }

        suspend fun ultraWideAppUuidOrNull(): String? {
            val prefs = themePackRepository.observePreferences().first()
            val connected = bridge.xrState.value?.isConnected == true
            return if (prefs.xrUltraWideModeEnabled && connected) prefs.apolloUltraWideAppUuid else null
        }

        fun requestPrompt(game: GameItem) {
            _pendingGame.value = game
        }

        fun clearPrompt() {
            _pendingGame.value = null
        }

        fun rememberChoice(
            gameId: String,
            use3d: Boolean,
        ) {
            scope.launch {
                themePackRepository.updatePreferences { prefs ->
                    if (use3d) {
                        prefs.copy(
                            sbs3dAlwaysGameIds = prefs.sbs3dAlwaysGameIds + gameId,
                            sbs3dNeverPromptGameIds = prefs.sbs3dNeverPromptGameIds - gameId,
                        )
                    } else {
                        prefs.copy(
                            sbs3dNeverPromptGameIds = prefs.sbs3dNeverPromptGameIds + gameId,
                            sbs3dAlwaysGameIds = prefs.sbs3dAlwaysGameIds - gameId,
                        )
                    }
                }
            }
        }

        fun toggleGame3dCapable(gameId: String) {
            scope.launch {
                themePackRepository.updatePreferences { prefs ->
                    prefs.copy(
                        sbs3dGameIds =
                            if (gameId in prefs.sbs3dGameIds) prefs.sbs3dGameIds - gameId else prefs.sbs3dGameIds + gameId,
                    )
                }
            }
        }

        fun sendCommand(command: XrCommandDto) {
            scope.launch {
                if (command.type == XrCommandDto.SET_3D_SBS) {
                    if (command.boolValue == true) {
                        sbsSwitchPendingUntilMs = System.currentTimeMillis() + SBS_MODE_SWITCH_TIMEOUT_MS
                        themePackRepository.updatePreferences { it.copy(xrUltraWideModeEnabled = false) }
                        bridge.sendXrCommand(
                            XrCommandDto(
                                type = XrCommandDto.SET_ASPECT_MODE,
                                stringValue = XrDisplayAspectMode.STANDARD.name,
                            ),
                        )
                    } else {
                        sbsSwitchPendingUntilMs = 0L
                    }
                }
                val result = bridge.sendXrCommand(command)
                if (result.ok && command.type == XrCommandDto.SET_3D_SBS) {
                    sessionBus.updateState { it.copy(isSession3dSbsActive = command.boolValue == true) }
                } else if (!result.ok && command.type == XrCommandDto.SET_3D_SBS && command.boolValue == true) {
                    sbsSwitchPendingUntilMs = 0L
                }
            }
        }

        fun setUltraWide(enabled: Boolean) {
            scope.launch {
                themePackRepository.updatePreferences { it.copy(xrUltraWideModeEnabled = enabled) }
                if (enabled) {
                    sbsSwitchPendingUntilMs = 0L
                    bridge.sendXrCommand(XrCommandDto(type = XrCommandDto.SET_3D_SBS, boolValue = false))
                    sessionBus.updateState { it.copy(isSession3dSbsActive = false) }
                }
                bridge.sendXrCommand(
                    XrCommandDto(
                        type = XrCommandDto.SET_ASPECT_MODE,
                        stringValue = (if (enabled) XrDisplayAspectMode.ULTRAWIDE_32_9 else XrDisplayAspectMode.STANDARD).name,
                    ),
                )
            }
        }

        fun setGlanceDownEnabled(enabled: Boolean) {
            scope.launch {
                themePackRepository.updatePreferences { it.copy(xrGlanceDownEnabled = enabled) }
            }
        }

        fun setSbsDepthStep(step: Int) {
            val clamped =
                step.coerceIn(
                    LauncherPreferences.MIN_SBS_UI_DEPTH_STEP,
                    LauncherPreferences.MAX_SBS_UI_DEPTH_STEP,
                )
            sessionBus.updateState { it.copy(xrSbsUiDepthStep = clamped) }
            scope.launch {
                themePackRepository.updatePreferences { it.copy(xrSbsUiDepthStep = clamped) }
            }
        }

        fun recenterAnchor() {
            sendCommand(XrCommandDto(type = XrCommandDto.RECENTER_DOF))
        }

        fun toggleHandheldMode(current: HandheldExternalMode) {
            val next =
                if (current == HandheldExternalMode.OLED_BLACKOUT) {
                    HandheldExternalMode.COMPANION_DECK
                } else {
                    HandheldExternalMode.OLED_BLACKOUT
                }
            sessionBus.updateState { it.copy(handheldExternalMode = next) }
            scope.launch {
                themePackRepository.updatePreferences { it.copy(handheldExternalScreenMode = next.name) }
            }
        }

        suspend fun prepareSbsBeforeLaunch(target3dSbs: Boolean) {
            val xrConnected = bridge.xrState.value?.isConnected == true
            val busState = sessionBus.state.value
            val pluginSbs = bridge.xrState.value?.is3dSbsActive == true
            if (launcherSbsBeforeGame == null) {
                launcherSbsBeforeGame = busState.isExternalDisplaySbsWide || pluginSbs
            }
            val needsSwitch =
                resolveSbsLaunchSwitchNeeded(
                    isXrConnected = xrConnected,
                    isExternalDisplaySbsWide = busState.isExternalDisplaySbsWide,
                    pluginReportedSbsActive = pluginSbs,
                    target3dSbs = target3dSbs,
                )
            if (!needsSwitch) return
            if (target3dSbs) {
                sbsSwitchPendingUntilMs = System.currentTimeMillis() + SBS_MODE_SWITCH_TIMEOUT_MS
                themePackRepository.updatePreferences { it.copy(xrUltraWideModeEnabled = false) }
                bridge.sendXrCommand(
                    XrCommandDto(type = XrCommandDto.SET_ASPECT_MODE, stringValue = XrDisplayAspectMode.STANDARD.name),
                )
            } else {
                sbsSwitchPendingUntilMs = 0L
            }
            bridge.sendXrCommand(XrCommandDto(type = XrCommandDto.SET_3D_SBS, boolValue = target3dSbs))
            sessionBus.updateState { it.copy(isSession3dSbsActive = target3dSbs) }
            withTimeoutOrNull(SBS_MODE_SWITCH_TIMEOUT_MS) {
                sessionBus.state.first { state ->
                    state.activeExternalDisplayId != null && state.isExternalDisplaySbsWide == target3dSbs
                }
            }
            delay(SBS_MODE_SETTLE_DELAY_MS)
        }

        fun onGameLaunched(
            game: GameItem,
            targetPackage: String?,
            launchIn3dSbs: Boolean,
            ultraWideRequested: Boolean,
        ) {
            sessionActive = true
            if (launcherSbsBeforeGame == null) {
                launcherSbsBeforeGame =
                    sessionBus.state.value.isExternalDisplaySbsWide ||
                    (bridge.xrState.value?.is3dSbsActive == true)
            }
            bridge.onGameLaunched(game, targetPackage, launchIn3dSbs, ultraWideRequested)
        }

        /** Reverts 3D SBS to 2D 1200p and notifies plugins when an XR-aware session ends. */
        fun onGameExited() {
            if (!sessionActive) return
            sessionActive = false
            val savedLauncherSbs = launcherSbsBeforeGame
            launcherSbsBeforeGame = null
            bridge.onGameExited()
            val restoreTarget =
                resolveSbsExitRestoreTarget(
                    savedLauncherSbs = savedLauncherSbs,
                    isExternalDisplaySbsWide = sessionBus.state.value.isExternalDisplaySbsWide,
                    pluginReportedSbsActive = bridge.xrState.value?.is3dSbsActive == true,
                )
            if (restoreTarget != null) {
                scope.launch {
                    sbsSwitchPendingUntilMs =
                        if (restoreTarget) System.currentTimeMillis() + SBS_MODE_SWITCH_TIMEOUT_MS else 0L
                    if (restoreTarget) {
                        bridge.sendXrCommand(
                            XrCommandDto(type = XrCommandDto.SET_ASPECT_MODE, stringValue = XrDisplayAspectMode.STANDARD.name),
                        )
                    }
                    val result = bridge.sendXrCommand(XrCommandDto(type = XrCommandDto.SET_3D_SBS, boolValue = restoreTarget))
                    if (result.ok) {
                        sessionBus.updateState { it.copy(isSession3dSbsActive = restoreTarget) }
                    } else if (restoreTarget) {
                        sbsSwitchPendingUntilMs = 0L
                    }
                }
            }
        }

        fun setMediaPlayback2dOverride(active: Boolean) {
            if (active) {
                val xrConnected = bridge.xrState.value?.isConnected == true
                if (!xrConnected || !sessionBus.state.value.isSession3dSbsActive || mediaPlaybackPausedSbs) return
                mediaPlaybackPausedSbs = true
                sbsSwitchPendingUntilMs = 0L
                scope.launch {
                    val result = bridge.sendXrCommand(XrCommandDto(type = XrCommandDto.SET_3D_SBS, boolValue = false))
                    if (result.ok) {
                        sessionBus.updateState { it.copy(isSession3dSbsActive = false) }
                    }
                }
            } else {
                if (!mediaPlaybackPausedSbs) return
                mediaPlaybackPausedSbs = false
                sbsSwitchPendingUntilMs = System.currentTimeMillis() + SBS_MODE_SWITCH_TIMEOUT_MS
                scope.launch {
                    bridge.sendXrCommand(
                        XrCommandDto(type = XrCommandDto.SET_ASPECT_MODE, stringValue = XrDisplayAspectMode.STANDARD.name),
                    )
                    val result = bridge.sendXrCommand(XrCommandDto(type = XrCommandDto.SET_3D_SBS, boolValue = true))
                    if (result.ok) {
                        sessionBus.updateState { it.copy(isSession3dSbsActive = true) }
                    } else {
                        sbsSwitchPendingUntilMs = 0L
                    }
                }
            }
        }
    }
