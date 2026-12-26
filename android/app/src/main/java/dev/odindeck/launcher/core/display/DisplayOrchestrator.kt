package dev.odindeck.launcher.core.display

import android.app.Activity
import android.app.Presentation
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import com.topjohnwu.superuser.Shell
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.core.media.CompanionMediaController
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.core.plugin.ExternalPluginBridge
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.core.storage.RootLibsuAdapter
import dev.odindeck.launcher.core.storage.ShizukuAdapter
import dev.odindeck.launcher.data.pc.PcInputDispatcher
import dev.odindeck.launcher.data.telemetry.RetroArchUdpClient
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import dev.odindeck.launcher.ui.companion.ExternalMainPresentation
import dev.odindeck.launcher.ui.input.ConsoleFeedbackManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference
import javax.inject.Inject
import javax.inject.Singleton

internal const val TAG_DISPLAY = "OdinDeckDisplay"

@Singleton
class CompanionRuntime
    @Inject
    constructor(
        val sessionBus: CompanionSessionBus,
        val orchestrator: DisplayOrchestrator,
        val retroArchUdpClient: RetroArchUdpClient,
        val externalPluginBridge: ExternalPluginBridge,
        val xrSession: XrSessionController,
        val feedbackManager: ConsoleFeedbackManager,
        val companionAppLauncher: CompanionAppLauncher,
        val companionOverlayController: CompanionReturnOverlayController,
        val pcInputDispatcher: PcInputDispatcher,
        val mediaController: CompanionMediaController,
        val navStateStore: dev.odindeck.launcher.ui.ConsoleNavStateStore,
        val externalLaunchCoordinator: ExternalAppSessionCoordinator,
    )

@Singleton
class DisplayOrchestrator
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val themePackRepository: ThemePackRepository,
        internal val sessionBus: CompanionSessionBus,
        internal val rootAdapter: RootLibsuAdapter,
        internal val shizukuAdapter: ShizukuAdapter,
        private val xrSession: XrSessionController,
    ) {
        internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        internal val launcherPackageName: String get() = context.packageName
        private val displayManager: DisplayManager? by lazy {
            context.getSystemService(DisplayManager::class.java)
        }
        private var prefsJob: Job? = null
        private var wearSyncJob: Job? = null
        internal var externalGameExitWatcherJob: Job? = null
        private var userExitJob: Job? = null
        private var defaultDisplayResurfaceJob: Job? = null
        private val disconnectGrace = ExternalDisconnectGraceController(scope, xrSession)
        internal var latestPrefs: LauncherPreferences = LauncherPreferences()
        private val companionSurface = CompanionSurfaceHost(context)
        internal val externalMainHost =
            ExternalMainHost(context, sessionBus, scope, { xrSession.isLaunchPreparationInProgress }) {
                refreshDisplays()
            }
        private var hostActivityRef: WeakReference<Activity>? = null
        internal val activeHostActivity: Activity?
            get() = hostActivityRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
        private var lastKnownDisplayShapes: Map<Int, DisplayShapeFingerprint> = emptyMap()
        private var lastElevatedPrefsFlags: Pair<Boolean, Boolean>? = null

        @Volatile
        private var cachedElevatedReady: Boolean = false
        private var listenerRegistered = false

        private val displayListener =
            object : DisplayManager.DisplayListener {
                override fun onDisplayAdded(displayId: Int) {
                    refreshDisplays()
                }

                override fun onDisplayRemoved(displayId: Int) {
                    refreshDisplays()
                }

                override fun onDisplayChanged(displayId: Int) {
                    val dm = displayManager ?: return
                    val currentShapes =
                        dm.displays.associate { display ->
                            val desc = toDescriptor(display)
                            desc.displayId to DisplayShapeFingerprint(desc.widthPx, desc.heightPx, desc.flags, desc.name)
                        }
                    if (currentShapes != lastKnownDisplayShapes) {
                        refreshDisplays()
                    }
                }
            }

        fun registerPresentationFactory(factory: (Context, Display) -> Presentation) {
            companionSurface.registerFactory(factory)
        }

        fun registerExternalMainPresentationFactory(factory: (Activity, Display) -> ExternalMainPresentation) {
            externalMainHost.registerFactory(factory)
        }

        fun hasActiveExternalMainPresentation(): Boolean = externalMainHost.isShowing()

        fun dispatchExternalMainKeyEvent(event: KeyEvent): Boolean = externalMainHost.dispatchKeyEvent(event)

        fun dispatchExternalMainMotionEvent(event: MotionEvent): Boolean = externalMainHost.dispatchMotionEvent(event)

        fun attachHostActivity(activity: Activity) {
            hostActivityRef = WeakReference(activity)
        }

        fun detachHostActivity(activity: Activity) {
            if (hostActivityRef?.get() === activity) {
                hostActivityRef = null
                companionSurface.stop()
                companionSurface.clearFactory()
                if (!sessionBus.state.value.isExternalMainActivityShowing) {
                    externalMainHost.stop()
                }
                externalMainHost.clearFactory()
            }
        }

        fun onCompanionActivityAttached(displayId: Int) {
            companionSurface.onActivityAttached(displayId)
        }

        fun onCompanionActivityDetached(displayId: Int) {
            companionSurface.onActivityDetached(displayId)
        }

        fun start() {
            xrSession.start()
            if (!listenerRegistered) {
                displayManager?.registerDisplayListener(displayListener, null)
                listenerRegistered = true
            }
            if (prefsJob == null) {
                prefsJob =
                    scope.launch {
                        themePackRepository.observePreferences().collect { prefs ->
                            latestPrefs = prefs
                            refreshDisplays()
                        }
                    }
            } else {
                refreshDisplays()
            }
            if (wearSyncJob == null) {
                wearSyncJob =
                    scope.launch {
                        sessionBus.state
                            .map { it.isGlassesWornDebounced }
                            .distinctUntilChanged()
                            .drop(1)
                            .collect {
                                val current = sessionBus.state.value
                                if (current.activeGame == null && current.activeExternalAppPackage == null) {
                                    refreshDisplays()
                                }
                            }
                    }
            }
        }

        fun stop() {
            xrSession.stop()
            if (listenerRegistered) {
                displayManager?.unregisterDisplayListener(displayListener)
                listenerRegistered = false
            }
            prefsJob?.cancel()
            prefsJob = null
            wearSyncJob?.cancel()
            wearSyncJob = null
            externalGameExitWatcherJob?.cancel()
            externalGameExitWatcherJob = null
            userExitJob?.cancel()
            userExitJob = null
            defaultDisplayResurfaceJob?.cancel()
            defaultDisplayResurfaceJob = null
            disconnectGrace.cancel()
            companionSurface.stop()
            externalMainHost.stop()
        }

        fun refreshDisplays(bypassDisconnectGrace: Boolean = false) {
            val dm = displayManager ?: return
            val wirelessCastDisplayId = resolveActiveWirelessPresentationDisplayId(context)
            val descriptors = dm.displays.map { toDescriptor(it, wirelessCastDisplayId) }
            lastKnownDisplayShapes =
                descriptors.associate { it.displayId to DisplayShapeFingerprint(it.widthPx, it.heightPx, it.flags, it.name) }
            val inventory =
                DisplayClassifier.buildInventory(
                    descriptors = descriptors,
                    deviceModel = Build.MODEL.orEmpty(),
                    overrideDisplayId = latestPrefs.dualScreenDisplayOverrideId,
                    attachedUsbVidPids = UsbDisplayDetector.queryAttachedUsbVidPids(context),
                )
            val extDesc = inventory.selectedExternal?.descriptor
            val extId = extDesc?.displayId
            externalMainHost.evictIfDisplayStale(extId, descriptors.map { it.displayId }.toSet())
            val currentState = sessionBus.state.value
            val prevId = currentState.activeExternalDisplayId
            val isXrSessionActive = isActiveXrSessionForGrace(currentState, xrSession.isModeSwitchInProgress)
            if (disconnectGrace.shouldHoldDisconnect(prevId, extId, bypassDisconnectGrace, isXrSessionActive) {
                    refreshDisplays(true)
                }
            ) {
                Log.d(TAG_DISPLAY, "refreshDisplays holding disconnect in grace prevDisplayId=$prevId")
                return
            }
            logExternalDisplayChangeIfNeeded(TAG_DISPLAY, prevId, extDesc)
            syncElevatedAvailabilityIfNeeded(
                allowRoot = latestPrefs.allowRootSaves,
                allowShizuku = latestPrefs.allowShizukuSaves,
                lastFlags = lastElevatedPrefsFlags,
                scope = scope,
                rootAdapter = rootAdapter,
                shizukuAdapter = shizukuAdapter,
                sessionBus = sessionBus,
                onCachedReady = { cachedElevatedReady = it },
            )?.let { (flags, ready) ->
                lastElevatedPrefsFlags = flags
                cachedElevatedReady = ready
            }
            if (inventory.selectedExternal == null && sessionBus.state.value.isInGameOnExternalDisplay) {
                endExternalDisplaySession()
            }
            val pluginEnabled = PluginId.DUAL_SCREEN_COMPANION in latestPrefs.enabledPluginIds
            val selected = inventory.selectedCompanion
            val companionAllowed =
                shouldAllowBuiltInCompanion(
                    pluginEnabled = pluginEnabled,
                    dualScreenAutoLaunch = latestPrefs.dualScreenAutoLaunch,
                    selectedCompanion = selected,
                    selectedExternal = inventory.selectedExternal,
                    hasExplicitCompanionOverride = latestPrefs.dualScreenDisplayOverrideId > 0,
                )
            if (!companionAllowed || selected == null) {
                companionSurface.stop()
                applyDisconnectedCompanionState(sessionBus, inventory, latestPrefs, cachedElevatedReady)
                externalMainHost.sync(dm, extId, latestPrefs.externalDisplayAutoRoute, hostActivityRef?.get())
                return
            }
            attachCompanionDisplay(
                dm = dm,
                selected = selected,
                inventory = inventory,
                extId = extId,
                sessionBus = sessionBus,
                prefs = latestPrefs,
                elevatedReady = cachedElevatedReady,
                externalMainHost = externalMainHost,
                companionSurface = companionSurface,
                hostActivity = hostActivityRef?.get(),
            )
        }

        fun enterInGameMode(
            game: GameItem,
            targetPackage: String?,
            launchIn3dSbs: Boolean = false,
        ) {
            Log.d(
                TAG_DISPLAY,
                "enterInGameMode targetPackage=$targetPackage " +
                    "targetDisplayId=${sessionBus.state.value.activeExternalDisplayId} launchIn3dSbs=$launchIn3dSbs",
            )
            userExitJob?.cancel()
            userExitJob = null
            defaultDisplayResurfaceJob?.cancel()
            defaultDisplayResurfaceJob = null
            xrSession.onGameLaunched(game, targetPackage, launchIn3dSbs, latestPrefs.xrUltraWideModeEnabled)
            val companionId = sessionBus.state.value.activeCompanionDisplayId
            if (companionId == null && sessionBus.state.value.activeExternalDisplayId == null) return
            val yieldReason =
                companionId?.let {
                    DualScreenAutoYieldPolicy.resolveYieldReason(
                        platformSlug = game.platformSlug,
                        packageName = targetPackage,
                        userExclusions = latestPrefs.dualScreenYieldExclusions,
                    )
                }
            sessionBus.updateState { current ->
                current.withActiveGame(game, targetPackage, yieldReason, hasCompanion = companionId != null)
            }
            if (sessionBus.state.value.activeExternalDisplayId != null) {
                externalMainHost.stop()
                externalGameExitWatcherJob?.cancel()
                externalGameExitWatcherJob =
                    if (!targetPackage.isNullOrBlank()) {
                        launchExternalGameExitWatcher(
                            scope = scope,
                            sessionBus = sessionBus,
                            expectedPackage = targetPackage,
                            orchestrator = this,
                            onExitDetected = { endExternalDisplaySession() },
                        )
                    } else {
                        null
                    }
            }
            if (companionId == null) return
            if (yieldReason != null) {
                companionSurface.stop()
                return
            }
            scope.launch {
                val display = displayManager?.getDisplay(companionId) ?: return@launch
                val snapshot = sessionBus.state.value
                if (snapshot.activeGame == null || snapshot.yieldReason != null) return@launch
                companionSurface.attachIfNeeded(
                    targetDisplay = display,
                    desiredSurface = resolveDesiredCompanionSurface(snapshot.mode, hasActiveGame = true),
                    hostActivity = hostActivityRef?.get(),
                )
            }
        }

        /** Display to launch emulators/Artemis onto, or null to launch on the default display. */
        fun resolveGameLaunchDisplayId(): Int? {
            if (!latestPrefs.externalDisplayAutoRoute) return null
            val candidateId = sessionBus.state.value.activeExternalDisplayId
            val dm = displayManager ?: return candidateId
            if (candidateId != null && dm.getDisplay(candidateId) != null) {
                return candidateId
            }
            val liveDescriptors = dm.displays.map(::toDescriptor)
            val liveInventory =
                DisplayClassifier.buildInventory(
                    descriptors = liveDescriptors,
                    deviceModel = Build.MODEL.orEmpty(),
                    overrideDisplayId = latestPrefs.dualScreenDisplayOverrideId,
                    attachedUsbVidPids = UsbDisplayDetector.queryAttachedUsbVidPids(context),
                )
            val liveId = liveInventory.selectedExternal?.descriptor?.displayId
            if (candidateId != liveId) {
                Log.w(TAG_DISPLAY, "resolveGameLaunchDisplayId stale=$candidateId live=$liveId")
            }
            return liveId
        }

        fun toggleHandheldExternalMode() {
            xrSession.toggleHandheldMode(sessionBus.state.value.handheldExternalMode)
        }

        fun returnToBrowsingMode(forceEndExternalSession: Boolean = false) {
            val launchOrModeSwitch = xrSession.isLaunchPreparationInProgress || xrSession.isModeSwitchInProgress
            if (!shouldReturnToBrowsingOnResume(sessionBus.state.value, forceEndExternalSession, launchOrModeSwitch)) {
                if (!forceEndExternalSession && launchOrModeSwitch) {
                    Log.d(
                        TAG_DISPLAY,
                        "returnToBrowsingMode suppressed launchPrep=${xrSession.isLaunchPreparationInProgress} " +
                            "modeSwitch=${xrSession.isModeSwitchInProgress}",
                    )
                }
                return
            }
            externalGameExitWatcherJob?.cancel()
            externalGameExitWatcherJob = null
            xrSession.onGameExited()
            sessionBus.updateState { current ->
                if (current.activeCompanionDisplayId == null) {
                    current.copy(
                        mode = CompanionMode.DISCONNECTED,
                        activeGame = null,
                        activeEmulatorPackage = null,
                        activeExternalAppPackage = null,
                        isPcStreamingSession = false,
                        isRetroArchSession = false,
                        yieldReason = null,
                        isDimmed = false,
                    )
                } else {
                    val blackout = latestPrefs.dualScreenBlackoutOnIdle || current.isBlackedOut
                    current.copy(
                        mode = if (blackout) CompanionMode.BLACKOUT else CompanionMode.BROWSING,
                        activeGame = null,
                        activeEmulatorPackage = null,
                        activeExternalAppPackage = null,
                        isPcStreamingSession = false,
                        isRetroArchSession = false,
                        yieldReason = null,
                        isBlackedOut = blackout,
                        isDimmed = false,
                    )
                }
            }
            scope.launch { refreshDisplays() }
        }

        fun endExternalDisplaySession(closeExternalApp: Boolean = false) {
            val snapshot = sessionBus.state.value
            val targetPackage = snapshot.activeEmulatorPackage ?: snapshot.activeExternalAppPackage
            val targetDisplayId = snapshot.activeExternalDisplayId
            Log.d(
                TAG_DISPLAY,
                "endExternalDisplaySession closeExternalApp=$closeExternalApp " +
                    "targetPackage=$targetPackage targetDisplayId=$targetDisplayId",
            )
            if (!closeExternalApp) {
                returnToBrowsingMode(forceEndExternalSession = true)
                return
            }
            if (userExitJob?.isActive == true) return
            val expectSbsSwitch = shouldExpectSbsSwitchOnExit(snapshot)
            externalGameExitWatcherJob?.cancel()
            externalGameExitWatcherJob = null
            userExitJob =
                scope.launch {
                    if (targetDisplayId != null) {
                        bringExternalMainToFrontForStop(context, targetDisplayId)
                    }
                    val canForceStop =
                        isSafeForceStopPackage(targetPackage, launcherPackageName) &&
                            withContext(Dispatchers.IO) {
                                rootAdapter.isAvailable() || shizukuAdapter.isAvailable()
                            }
                    var forceStopped = false
                    if (canForceStop) {
                        delay(EXTERNAL_APP_STOP_GRACE_MS)
                        forceStopped =
                            forceStopExternalPackage(
                                packageName = targetPackage,
                                launcherPackageName = launcherPackageName,
                                rootAdapter = rootAdapter,
                                shizukuAdapter = shizukuAdapter,
                            )
                        Log.d(TAG_DISPLAY, "endExternalDisplaySession forceStop pkg=$targetPackage ok=$forceStopped")
                    }
                    returnToBrowsingMode(forceEndExternalSession = true)
                    if (!forceStopped || expectSbsSwitch) {
                        defaultDisplayResurfaceJob?.cancel()
                        defaultDisplayResurfaceJob =
                            scheduleDefaultDisplayResurface(
                                scope = scope,
                                shouldResurface = {
                                    !sessionBus.state.value.isInGameOnExternalDisplay &&
                                        !xrSession.isLaunchPreparationInProgress
                                },
                                resurface = { bringMainActivityToFrontOnDefaultDisplay(context) },
                            )
                    }
                }
        }

        fun toggleBlackout() {
            val snapshot = sessionBus.state.value
            if (snapshot.activeCompanionDisplayId == null) {
                if (snapshot.activeExternalDisplayId != null) toggleHandheldExternalMode()
                return
            }
            sessionBus.updateState { current ->
                if (current.activeCompanionDisplayId == null) return@updateState current
                val nextBlackout = !current.isBlackedOut
                current.copy(
                    isBlackedOut = nextBlackout,
                    isDimmed = resolveDimmedAfterBlackoutToggle(current.isDimmed, nextBlackout),
                    mode = resolveUnblackedMode(current, nextBlackout),
                )
            }
        }

        fun toggleDim() {
            sessionBus.updateState { current ->
                current.copy(isDimmed = !current.isDimmed)
            }
        }

        fun suspendPresentationForCompanionApp(): Boolean = companionSurface.dismissPresentationOnly()

        fun dismissExternalMainPresentation() = externalMainHost.stop()

        fun resumeFromCompanionApp() {
            if (sessionBus.state.value.activeCompanionDisplayId != null) {
                refreshDisplays()
            }
        }

        suspend fun dispatchPcInputCommand(shellCommand: String): Boolean =
            withContext(Dispatchers.IO) {
                if (latestPrefs.allowRootSaves && rootAdapter.isAvailable()) {
                    Shell.cmd(shellCommand).exec().isSuccess
                } else {
                    false
                }
            }

        suspend fun queryImeVisibility(): Boolean =
            withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    val output =
                        when {
                            latestPrefs.allowRootSaves && rootAdapter.isAvailable() ->
                                Shell
                                    .cmd("dumpsys input_method")
                                    .exec()
                                    .out
                                    .joinToString("\n")
                            latestPrefs.allowShizukuSaves && shizukuAdapter.isAvailable() ->
                                shizukuAdapter.queryImeStatus()
                            else -> ""
                        }
                    parseImeShownFromDumpsys(output)
                }.getOrDefault(false)
            }

        companion object {
            const val EXTRA_TARGET_DISPLAY_ID = "dev.odindeck.launcher.extra.TARGET_DISPLAY_ID"
            const val COMPANION_ACTIVITY_CLASS = "dev.odindeck.launcher.ui.companion.SecondaryDisplayActivity"
            const val EXTERNAL_MAIN_ACTIVITY_CLASS = "dev.odindeck.launcher.ui.companion.ExternalMainActivity"
        }
    }

private fun isActiveXrSessionForGrace(
    currentState: CompanionDisplayState,
    isModeSwitchInProgress: Boolean,
): Boolean =
    currentState.xrState?.isConnected == true ||
        isModeSwitchInProgress ||
        currentState.externalDisplayKind == ExternalDisplayKind.VITURE_BEAST ||
        currentState.externalDisplayKind == ExternalDisplayKind.XR_GLASSES

@Suppress("LongParameterList")
private fun attachCompanionDisplay(
    dm: DisplayManager,
    selected: ClassifiedDisplay,
    inventory: DisplayInventorySnapshot,
    extId: Int?,
    sessionBus: CompanionSessionBus,
    prefs: LauncherPreferences,
    elevatedReady: Boolean,
    externalMainHost: ExternalMainHost,
    companionSurface: CompanionSurfaceHost,
    hostActivity: Activity?,
) {
    val targetDisplay = dm.getDisplay(selected.descriptor.displayId) ?: return
    val targetId = selected.descriptor.displayId
    sessionBus.updateState { current ->
        val resolvedMode =
            when {
                current.mode == CompanionMode.DISCONNECTED && prefs.dualScreenBlackoutOnIdle ->
                    CompanionMode.BLACKOUT
                current.mode == CompanionMode.DISCONNECTED -> CompanionMode.BROWSING
                else -> current.mode
            }
        current
            .copy(
                mode = resolvedMode,
                isBlackedOut =
                    if (current.mode == CompanionMode.DISCONNECTED) {
                        prefs.dualScreenBlackoutOnIdle
                    } else {
                        current.isBlackedOut
                    },
                detectedDisplays = inventory.displays,
                activeCompanionDisplayId = targetId,
                oledShiftEnabled = prefs.dualScreenOledShift,
                retroArchPort = prefs.dualScreenRetroArchPort,
                elevatedInputAvailable = elevatedReady,
            ).withExternalDisplay(inventory, prefs)
    }
    externalMainHost.sync(dm, extId, prefs.externalDisplayAutoRoute, hostActivity)
    companionSurface.attachIfNeeded(
        targetDisplay = targetDisplay,
        desiredSurface =
            sessionBus.state.value.let { resolveDesiredCompanionSurface(it.mode, it.activeGame != null) },
        hostActivity = hostActivity,
    )
}

private data class DisplayShapeFingerprint(
    val widthPx: Int,
    val heightPx: Int,
    val flags: Int,
    val name: String,
)
