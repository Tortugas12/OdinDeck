package dev.odindeck.launcher.core.display

import android.util.Log
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.plugin.ExternalPluginBridge
import dev.odindeck.launcher.data.jellyfin.JellyfinPlaybackSessionStore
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
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG_XR = "OdinDeckXr"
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
): Boolean =
    if (isExternalDisplaySbsWide != target3dSbs) {
        true
    } else {
        isXrConnected && pluginReportedSbsActive != target3dSbs
    }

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
        private val jellyfinPlaybackStore: JellyfinPlaybackSessionStore = JellyfinPlaybackSessionStore(),
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val _pendingGame = MutableStateFlow<GameItem?>(null)
        private var stateJob: Job? = null
        private var glanceJob: Job? = null
        private var wearJob: Job? = null
        private var depthPrefJob: Job? = null
        private var displaySyncJob: Job? = null
        private var mediaPlaybackJob: Job? = null
        private var sessionActive = false

        @Volatile private var savedDisplayModeBeforeExternal: XrDisplayModeSnapshot? = null

        @Volatile private var sbsSwitchPendingUntilMs: Long = 0L

        @Volatile internal var modeSwitchGraceUntilMs: Long = 0L

        private val launchPreparationCount = AtomicInteger(0)

        /**
         * Ref-counted guard held across concurrent external launch preparations.
         * Assigning `true` increments the count; assigning `false` decrements it (clamped at 0).
         */
        var isLaunchPreparationInProgress: Boolean
            get() = launchPreparationCount.get() > 0
            set(value) {
                if (value) {
                    launchPreparationCount.incrementAndGet()
                } else {
                    launchPreparationCount.updateAndGet { current -> (current - 1).coerceAtLeast(0) }
                }
            }

        val isModeSwitchInProgress: Boolean
            get() = System.currentTimeMillis() < modeSwitchGraceUntilMs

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
                        sessionBus.state.map { it.activeGame != null || it.activeExternalAppPackage != null }.distinctUntilChanged(),
                    ) { xrState, enabled, hasActiveGame ->
                        Triple(resolveEffectiveWornState(xrState, enabled), hasActiveGame, enabled)
                    }.distinctUntilChanged().collectLatest { (desiredWorn, hasActiveGame, _) ->
                        if (hasActiveGame) return@collectLatest
                        if (desiredWorn == sessionBus.state.value.isGlassesWornDebounced) return@collectLatest
                        delay(resolveWearDebounceDelayMs(desiredWorn))
                        if (sessionBus.state.value.activeGame == null && sessionBus.state.value.activeExternalAppPackage == null) {
                            sessionBus.updateState { it.copy(isGlassesWornDebounced = desiredWorn) }
                        }
                    }
                }
            displaySyncJob = launchDisplaySyncJob()
            mediaPlaybackJob = scope.observeJellyfinPlayback2dOverride(jellyfinPlaybackStore, ::setMediaPlayback2dOverride)
        }

        private fun launchDisplaySyncJob(): Job =
            scope.launch {
                combine(
                    sessionBus.state.map {
                        Triple(
                            it.isExternalDisplaySbsWide,
                            it.activeGame != null || it.activeExternalAppPackage != null,
                            it.activeExternalDisplayId != null,
                        )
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
                if (bus.activeGame != null || bus.activeExternalAppPackage != null) return@launch
                val commands =
                    resolveConnectDefaultCommands(
                        default3dSbsOnConnect = prefs.xrDefault3dSbsOnConnect,
                        ultraWideEnabled = prefs.xrUltraWideModeEnabled,
                        currentXrState = state,
                        isExternalDisplaySbsWide = bus.isExternalDisplaySbsWide,
                    )
                if (commands.isEmpty()) return@launch
                if (commands.any { it.isDisplayModeSwitchCommand() }) {
                    modeSwitchGraceUntilMs = System.currentTimeMillis() + EXTERNAL_DISCONNECT_MODE_SWITCH_GRACE_MS
                }
                val enablesSbs = commands.any { it.type == XrCommandDto.SET_3D_SBS && it.boolValue == true }
                if (enablesSbs) {
                    sbsSwitchPendingUntilMs = System.currentTimeMillis() + SBS_MODE_SWITCH_TIMEOUT_MS
                }
                var sbsOk = true
                for (cmd in commands) {
                    val result = bridge.sendXrCommand(cmd)
                    if (cmd.type == XrCommandDto.SET_3D_SBS && !result.ok) {
                        sbsOk = false
                    }
                }
                if (enablesSbs) {
                    if (sbsOk) {
                        sessionBus.updateState { it.copy(isSession3dSbsActive = true) }
                    } else {
                        sbsSwitchPendingUntilMs = 0L
                    }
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
            mediaPlaybackJob?.cancel()
            mediaPlaybackJob = null
            wasXrConnected = false
            sbsSwitchPendingUntilMs = 0L
            modeSwitchGraceUntilMs = 0L
            launchPreparationCount.set(0)
            savedDisplayModeBeforeExternal = null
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
                if (command.isDisplayModeSwitchCommand()) {
                    modeSwitchGraceUntilMs = System.currentTimeMillis() + EXTERNAL_DISCONNECT_MODE_SWITCH_GRACE_MS
                }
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
                modeSwitchGraceUntilMs = System.currentTimeMillis() + EXTERNAL_DISCONNECT_MODE_SWITCH_GRACE_MS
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

        suspend fun prepareSbsBeforeLaunch(
            target3dSbs: Boolean,
            markSessionActive: Boolean = false,
        ) {
            val xrConnected = bridge.xrState.value?.isConnected == true
            val busState = sessionBus.state.value
            val pluginSbs = bridge.xrState.value?.is3dSbsActive == true
            val preSwitchDisplayId = busState.activeExternalDisplayId
            if (markSessionActive && xrConnected) {
                sessionActive = true
            }
            if (savedDisplayModeBeforeExternal == null) {
                val prefs = themePackRepository.observePreferences().first()
                savedDisplayModeBeforeExternal =
                    captureXrDisplayModeSnapshot(
                        xrState = bridge.xrState.value,
                        isExternalDisplaySbsWide = busState.isExternalDisplaySbsWide,
                        ultraWidePrefEnabled = prefs.xrUltraWideModeEnabled,
                    )
            }
            val needsSwitch =
                resolveSbsLaunchSwitchNeeded(
                    isXrConnected = xrConnected,
                    isExternalDisplaySbsWide = busState.isExternalDisplaySbsWide,
                    pluginReportedSbsActive = pluginSbs,
                    target3dSbs = target3dSbs,
                )
            Log.d(
                TAG_XR,
                "prepareSbsBeforeLaunch target3dSbs=$target3dSbs needsSwitch=$needsSwitch " +
                    "preSwitchDisplayId=$preSwitchDisplayId sbsWide=${busState.isExternalDisplaySbsWide} " +
                    "xrConnected=$xrConnected pluginSbs=$pluginSbs",
            )
            if (!needsSwitch) return
            modeSwitchGraceUntilMs = System.currentTimeMillis() + EXTERNAL_DISCONNECT_MODE_SWITCH_GRACE_MS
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
            val matched =
                withTimeoutOrNull(SBS_MODE_SWITCH_TIMEOUT_MS) {
                    sessionBus.state.first { state ->
                        isSbsDisplayReadyForLaunch(
                            activeDisplayId = state.activeExternalDisplayId,
                            preSwitchDisplayId = preSwitchDisplayId,
                            isExternalDisplaySbsWide = state.isExternalDisplaySbsWide,
                            target3dSbs = target3dSbs,
                            switchedMode = true,
                        )
                    }
                }
            if (matched == null) {
                Log.w(
                    TAG_XR,
                    "prepareSbsBeforeLaunch timed out waiting for display switch " +
                        "preSwitchDisplayId=$preSwitchDisplayId target3dSbs=$target3dSbs " +
                        "currentDisplayId=${sessionBus.state.value.activeExternalDisplayId}",
                )
            } else {
                Log.d(
                    TAG_XR,
                    "prepareSbsBeforeLaunch switched display $preSwitchDisplayId -> " +
                        "${matched.activeExternalDisplayId} sbsWide=${matched.isExternalDisplaySbsWide}",
                )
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
            if (savedDisplayModeBeforeExternal == null) {
                savedDisplayModeBeforeExternal =
                    captureXrDisplayModeSnapshot(
                        xrState = bridge.xrState.value,
                        isExternalDisplaySbsWide = sessionBus.state.value.isExternalDisplaySbsWide,
                        ultraWidePrefEnabled = ultraWideRequested,
                    )
            }
            bridge.onGameLaunched(game, targetPackage, launchIn3dSbs, ultraWideRequested)
        }

        /** Restores the pre-launch XR display mode snapshot and notifies plugins when an XR-aware session ends. */
        fun onGameExited() {
            if (isLaunchPreparationInProgress) {
                Log.d(TAG_XR, "onGameExited suppressed during launch preparation")
                return
            }
            if (!sessionActive) return
            sessionActive = false
            val snapshot = savedDisplayModeBeforeExternal
            savedDisplayModeBeforeExternal = null
            Log.d(
                TAG_XR,
                "onGameExited displayId=${sessionBus.state.value.activeExternalDisplayId} " +
                    "restoreSbs=${snapshot?.is3dSbs}",
            )
            bridge.onGameExited()
            if (snapshot == null) return
            val commands =
                resolveRestoreCommands(
                    snapshot = snapshot,
                    currentXrState = bridge.xrState.value,
                    isExternalDisplaySbsWide = sessionBus.state.value.isExternalDisplaySbsWide,
                )
            if (commands.isEmpty()) return
            scope.launch {
                if (commands.any { it.isDisplayModeSwitchCommand() }) {
                    modeSwitchGraceUntilMs = System.currentTimeMillis() + EXTERNAL_DISCONNECT_MODE_SWITCH_GRACE_MS
                }
                sbsSwitchPendingUntilMs =
                    if (snapshot.is3dSbs) System.currentTimeMillis() + SBS_MODE_SWITCH_TIMEOUT_MS else 0L
                var sbsOk = true
                for (cmd in commands) {
                    val result = bridge.sendXrCommand(cmd)
                    if (cmd.type == XrCommandDto.SET_3D_SBS && !result.ok) sbsOk = false
                }
                if (sbsOk) {
                    sessionBus.updateState { it.copy(isSession3dSbsActive = snapshot.is3dSbs) }
                } else if (snapshot.is3dSbs) {
                    sbsSwitchPendingUntilMs = 0L
                }
            }
        }

        fun setMediaPlayback2dOverride(active: Boolean) {
            if (active) {
                val xrConnected = bridge.xrState.value?.isConnected == true
                if (!xrConnected || !sessionBus.state.value.isSession3dSbsActive || mediaPlaybackPausedSbs) return
                mediaPlaybackPausedSbs = true
                if (savedDisplayModeBeforeExternal == null) {
                    savedDisplayModeBeforeExternal =
                        captureXrDisplayModeSnapshot(
                            xrState = bridge.xrState.value,
                            isExternalDisplaySbsWide = sessionBus.state.value.isExternalDisplaySbsWide,
                            ultraWidePrefEnabled = false,
                        )
                }
                sbsSwitchPendingUntilMs = 0L
                modeSwitchGraceUntilMs = System.currentTimeMillis() + EXTERNAL_DISCONNECT_MODE_SWITCH_GRACE_MS
                scope.launch {
                    val result = bridge.sendXrCommand(XrCommandDto(type = XrCommandDto.SET_3D_SBS, boolValue = false))
                    if (result.ok) {
                        sessionBus.updateState { it.copy(isSession3dSbsActive = false) }
                    }
                }
            } else {
                if (!mediaPlaybackPausedSbs) return
                mediaPlaybackPausedSbs = false
                val snapshot =
                    savedDisplayModeBeforeExternal ?: captureXrDisplayModeSnapshot(
                        xrState = bridge.xrState.value,
                        isExternalDisplaySbsWide = true,
                        ultraWidePrefEnabled = false,
                    )
                savedDisplayModeBeforeExternal = null
                val commands =
                    resolveRestoreCommands(
                        snapshot = snapshot,
                        currentXrState = bridge.xrState.value,
                        isExternalDisplaySbsWide = sessionBus.state.value.isExternalDisplaySbsWide,
                    )
                if (commands.isEmpty()) return
                modeSwitchGraceUntilMs = System.currentTimeMillis() + EXTERNAL_DISCONNECT_MODE_SWITCH_GRACE_MS
                sbsSwitchPendingUntilMs =
                    if (snapshot.is3dSbs) System.currentTimeMillis() + SBS_MODE_SWITCH_TIMEOUT_MS else 0L
                scope.launch {
                    var sbsOk = true
                    for (cmd in commands) {
                        val result = bridge.sendXrCommand(cmd)
                        if (cmd.type == XrCommandDto.SET_3D_SBS && !result.ok) sbsOk = false
                    }
                    if (sbsOk) {
                        sessionBus.updateState { it.copy(isSession3dSbsActive = snapshot.is3dSbs) }
                    } else if (snapshot.is3dSbs) {
                        sbsSwitchPendingUntilMs = 0L
                    }
                }
            }
        }
    }
