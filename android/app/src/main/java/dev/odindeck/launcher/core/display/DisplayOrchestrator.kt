package dev.odindeck.launcher.core.display

import android.app.Activity
import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.Presentation
import android.content.Context
import android.content.Intent
import android.hardware.display.DeviceProductInfo
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.SystemClock
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import com.topjohnwu.superuser.Shell
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.core.media.CompanionMediaController
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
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

private const val TAG_DISPLAY = "OdinDeckDisplay"
private const val LAUNCH_COOLDOWN_MS = 1_500L
internal const val EXTERNAL_GAME_WATCHER_GRACE_MS = 3_000L
internal const val EXTERNAL_GAME_WATCHER_POLL_MS = 350L
internal const val EXTERNAL_GAME_EXIT_MISS_THRESHOLD = 2
private const val EXTERNAL_WINDOW_DUMP_CMD =
    "dumpsys activity activities | grep -E \"mResumedActivity|topResumedActivity|ResumedActivity\""

internal fun isPackageVisibleInWindowDump(
    dumpOutput: String,
    packageName: String,
): Boolean {
    if (dumpOutput.isBlank() || packageName.isBlank()) return true
    return dumpOutput.contains(packageName, ignoreCase = false)
}

internal fun shouldEndExternalGameOnConsecutiveMisses(
    consecutiveMisses: Int,
    threshold: Int = EXTERNAL_GAME_EXIT_MISS_THRESHOLD,
): Boolean = consecutiveMisses >= threshold

internal fun launchExternalGameExitWatcher(
    scope: CoroutineScope,
    sessionBus: CompanionSessionBus,
    expectedPackage: String,
    orchestrator: DisplayOrchestrator,
    onExitDetected: () -> Unit,
): Job =
    scope.launch {
        delay(EXTERNAL_GAME_WATCHER_GRACE_MS)
        val elevatedReady =
            withContext(Dispatchers.IO) {
                orchestrator.rootAdapter.isAvailable() || orchestrator.shizukuAdapter.isAvailable()
            }
        Log.d(TAG_DISPLAY, "exitWatcher start pkg=$expectedPackage elevatedReady=$elevatedReady")
        if (!elevatedReady) return@launch
        var consecutiveMisses = 0
        while (true) {
            val state = sessionBus.state.value
            val activePkg = state.activeEmulatorPackage ?: state.activeExternalAppPackage
            if (!state.isInGameOnExternalDisplay || activePkg != expectedPackage) {
                return@launch
            }
            val dump =
                queryVisibleWindowDump(
                    rootAdapter = orchestrator.rootAdapter,
                    shizukuAdapter = orchestrator.shizukuAdapter,
                )
            consecutiveMisses =
                if (isPackageResumedInActivityDump(dump, expectedPackage)) 0 else consecutiveMisses + 1
            if (shouldEndExternalGameOnConsecutiveMisses(consecutiveMisses)) {
                Log.d(TAG_DISPLAY, "exitWatcher exit detected pkg=$expectedPackage misses=$consecutiveMisses")
                onExitDetected()
                return@launch
            }
            delay(EXTERNAL_GAME_WATCHER_POLL_MS)
        }
    }

internal suspend fun queryVisibleWindowDump(
    rootAdapter: RootLibsuAdapter,
    shizukuAdapter: ShizukuAdapter,
): String =
    withContext(Dispatchers.IO) {
        when {
            rootAdapter.isAvailable() -> {
                val result = Shell.cmd(EXTERNAL_WINDOW_DUMP_CMD).exec()
                if (result.isSuccess) result.out.joinToString("\n") else ""
            }
            shizukuAdapter.isAvailable() -> shizukuAdapter.queryResumedActivities()
            else -> ""
        }
    }

enum class CompanionSurfaceKind {
    NONE,
    PRESENTATION,
    ACTIVITY,
}

internal fun resolveDesiredCompanionSurface(
    mode: CompanionMode,
    hasActiveGame: Boolean,
): CompanionSurfaceKind =
    when (mode) {
        CompanionMode.DISCONNECTED, CompanionMode.YIELDED -> CompanionSurfaceKind.NONE
        CompanionMode.IN_GAME -> CompanionSurfaceKind.ACTIVITY
        CompanionMode.BROWSING -> CompanionSurfaceKind.PRESENTATION
        CompanionMode.BLACKOUT ->
            if (hasActiveGame) CompanionSurfaceKind.ACTIVITY else CompanionSurfaceKind.PRESENTATION
    }

internal fun shouldAttachCompanionSurface(
    targetDisplayId: Int,
    activeActivityDisplayId: Int?,
    activePresentationDisplayId: Int?,
    isPresentationShowing: Boolean,
    nowMs: Long,
    lastLaunchAttemptMs: Long,
    desiredSurface: CompanionSurfaceKind = CompanionSurfaceKind.ACTIVITY,
    cooldownMs: Long = LAUNCH_COOLDOWN_MS,
): Boolean =
    when (desiredSurface) {
        CompanionSurfaceKind.NONE -> false
        CompanionSurfaceKind.PRESENTATION ->
            !(activePresentationDisplayId == targetDisplayId && isPresentationShowing)
        CompanionSurfaceKind.ACTIVITY -> {
            val inCooldown = lastLaunchAttemptMs > 0L && (nowMs - lastLaunchAttemptMs) in 0 until cooldownMs
            activeActivityDisplayId != targetDisplayId && !inCooldown
        }
    }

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
        private var lastKnownDisplayShapes: Map<Int, Pair<Int, Int>> = emptyMap()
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
                            desc.displayId to (desc.widthPx to desc.heightPx)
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
                externalMainHost.stop()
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
            val descriptors = dm.displays.map(::toDescriptor)
            lastKnownDisplayShapes = descriptors.associate { it.displayId to (it.widthPx to it.heightPx) }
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
            val prevId = sessionBus.state.value.activeExternalDisplayId
            if (disconnectGrace.shouldHoldDisconnect(prevId, extId, bypassDisconnectGrace) { refreshDisplays(true) }) {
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
                )
            if (!companionAllowed || selected == null) {
                companionSurface.stop()
                applyDisconnectedCompanionState(sessionBus, inventory, latestPrefs, cachedElevatedReady)
                externalMainHost.sync(dm, extId, latestPrefs.externalDisplayAutoRoute, hostActivityRef?.get())
                return
            }

            val targetDisplay = dm.getDisplay(selected.descriptor.displayId) ?: return
            val targetId = selected.descriptor.displayId
            sessionBus.updateState { current ->
                val resolvedMode =
                    when {
                        current.mode == CompanionMode.DISCONNECTED && latestPrefs.dualScreenBlackoutOnIdle ->
                            CompanionMode.BLACKOUT
                        current.mode == CompanionMode.DISCONNECTED -> CompanionMode.BROWSING
                        else -> current.mode
                    }
                current
                    .copy(
                        mode = resolvedMode,
                        isBlackedOut =
                            if (current.mode == CompanionMode.DISCONNECTED) {
                                latestPrefs.dualScreenBlackoutOnIdle
                            } else {
                                current.isBlackedOut
                            },
                        detectedDisplays = inventory.displays,
                        activeCompanionDisplayId = targetId,
                        oledShiftEnabled = latestPrefs.dualScreenOledShift,
                        retroArchPort = latestPrefs.dualScreenRetroArchPort,
                        elevatedInputAvailable = cachedElevatedReady,
                    ).withExternalDisplay(inventory, latestPrefs)
            }
            externalMainHost.sync(dm, extId, latestPrefs.externalDisplayAutoRoute, hostActivityRef?.get())
            companionSurface.attachIfNeeded(
                targetDisplay = targetDisplay,
                desiredSurface =
                    sessionBus.state.value.let { resolveDesiredCompanionSurface(it.mode, it.activeGame != null) },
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
            val expectSbsSwitch =
                snapshot.isExternalDisplaySbsWide ||
                    snapshot.xrState?.is3dSbsActive == true ||
                    !snapshot.isSession3dSbsActive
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
                    mode = resolveUnblackedMode(current, nextBlackout),
                )
            }
        }

        fun toggleDim() {
            sessionBus.updateState { current ->
                current.copy(isDimmed = !current.isDimmed)
            }
        }

        fun wakeFromYield() {
            sessionBus.updateState { current ->
                if (current.activeCompanionDisplayId == null) return@updateState current
                current.copy(
                    mode = if (current.activeGame != null) CompanionMode.IN_GAME else CompanionMode.BROWSING,
                    yieldReason = null,
                    isBlackedOut = false,
                )
            }
        }

        fun suspendPresentationForCompanionApp() {
            companionSurface.dismissPresentationOnly()
        }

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

        companion object {
            const val EXTRA_TARGET_DISPLAY_ID = "dev.odindeck.launcher.extra.TARGET_DISPLAY_ID"
            const val COMPANION_ACTIVITY_CLASS = "dev.odindeck.launcher.ui.companion.SecondaryDisplayActivity"
            const val EXTERNAL_MAIN_ACTIVITY_CLASS = "dev.odindeck.launcher.ui.companion.ExternalMainActivity"
        }
    }

private class CompanionSurfaceHost(
    private val context: Context,
) {
    private var activePresentation: Presentation? = null
    private var presentationFactory: ((Context, Display) -> Presentation)? = null
    private var activeActivityDisplayId: Int? = null
    private var lastLaunchAttemptMs: Long = 0L

    fun registerFactory(factory: (Context, Display) -> Presentation) {
        presentationFactory = factory
    }

    fun clearFactory() {
        presentationFactory = null
    }

    fun onActivityAttached(displayId: Int) {
        activeActivityDisplayId = displayId
    }

    fun onActivityDetached(displayId: Int) {
        if (activeActivityDisplayId == displayId) {
            activeActivityDisplayId = null
        }
    }

    fun attachIfNeeded(
        targetDisplay: Display,
        desiredSurface: CompanionSurfaceKind,
        hostActivity: Activity?,
    ) {
        val shouldAttach =
            shouldAttachCompanionSurface(
                targetDisplayId = targetDisplay.displayId,
                activeActivityDisplayId = activeActivityDisplayId,
                activePresentationDisplayId = activePresentation?.display?.displayId,
                isPresentationShowing = activePresentation?.isShowing == true,
                nowMs = SystemClock.elapsedRealtime(),
                lastLaunchAttemptMs = lastLaunchAttemptMs,
                desiredSurface = desiredSurface,
            )
        if (!shouldAttach) return
        when (desiredSurface) {
            CompanionSurfaceKind.NONE -> stop()
            CompanionSurfaceKind.PRESENTATION -> showPresentationFallback(targetDisplay, hostActivity)
            CompanionSurfaceKind.ACTIVITY -> launchCompanionActivity(targetDisplay, hostActivity)
        }
    }

    private fun launchCompanionActivity(
        targetDisplay: Display,
        hostActivity: Activity?,
    ) {
        val intent =
            Intent().apply {
                setClassName(context.packageName, DisplayOrchestrator.COMPANION_ACTIVITY_CLASS)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_NO_USER_ACTION,
                )
            }
        val am = context.getSystemService(ActivityManager::class.java)
        val allowedOnDisplay =
            am?.isActivityStartAllowedOnDisplay(context, targetDisplay.displayId, intent) == true
        lastLaunchAttemptMs = SystemClock.elapsedRealtime()
        activePresentation?.dismiss()
        activePresentation = null
        if (allowedOnDisplay) {
            val options = ActivityOptions.makeBasic().setLaunchDisplayId(targetDisplay.displayId)
            val started =
                runCatchingCancellable { context.startActivity(intent, options.toBundle()) }
                    .onFailure { err -> Log.w(TAG_DISPLAY, "startActivity failed displayId=${targetDisplay.displayId}", err) }
                    .isSuccess
            activeActivityDisplayId = if (started) targetDisplay.displayId else null
            if (!started) showPresentationFallback(targetDisplay, hostActivity)
        } else {
            activeActivityDisplayId = null
            showPresentationFallback(targetDisplay, hostActivity)
        }
    }

    private fun showPresentationFallback(
        targetDisplay: Display,
        hostActivity: Activity?,
    ) {
        if (activePresentation?.display?.displayId == targetDisplay.displayId && activePresentation?.isShowing == true) {
            return
        }
        val activity = hostActivity?.takeIf { !it.isFinishing && !it.isDestroyed } ?: return
        activePresentation?.dismiss()
        activePresentation =
            runCatchingCancellable {
                presentationFactory?.invoke(activity, targetDisplay)?.also { it.show() }
            }.onFailure { err -> Log.w(TAG_DISPLAY, "showPresentationFallback failed displayId=${targetDisplay.displayId}", err) }
                .getOrNull()
    }

    fun stop() {
        activePresentation?.dismiss()
        activePresentation = null
        activeActivityDisplayId = null
    }

    fun dismissPresentationOnly() {
        activePresentation?.dismiss()
        activePresentation = null
    }
}

internal fun DisplayOrchestrator.onExternalMainActivityAttached(
    displayId: Int,
    activity: Activity? = null,
) {
    externalMainHost.onActivityAttached(displayId, activity)
}

internal fun DisplayOrchestrator.onExternalMainActivityDetached(
    displayId: Int,
    activity: Activity? = null,
) {
    externalMainHost.onActivityDetached(displayId, activity)
}

fun DisplayOrchestrator.verifyExternalGameStillActive(onStillActive: () -> Unit) {
    val snapshot = sessionBus.state.value
    val expectedPkg = snapshot.activeEmulatorPackage ?: snapshot.activeExternalAppPackage
    if (!snapshot.isInGameOnExternalDisplay || expectedPkg.isNullOrBlank()) return
    scope.launch {
        val dump =
            queryVisibleWindowDump(
                rootAdapter = rootAdapter,
                shizukuAdapter = shizukuAdapter,
            )
        if (!isPackageResumedInActivityDump(dump, expectedPkg)) {
            endExternalDisplaySession()
        } else {
            onStillActive()
        }
    }
}

internal class ExternalMainHost(
    private val context: Context,
    private val sessionBus: CompanionSessionBus,
    private val scope: CoroutineScope? = null,
    private val isLaunchPreparationInProgress: () -> Boolean = { false },
    private val onAttachRecoveryNeeded: ((Int) -> Unit)? = null,
) {
    private var activePresentation: ExternalMainPresentation? = null
    private var factory: ((Activity, Display) -> ExternalMainPresentation)? = null
    private var activeActivityDisplayId: Int? = null
    private var activeActivityRef: WeakReference<Activity>? = null
    private var lastLaunchAttemptMs: Long = 0L
    private var lastLaunchAttemptDisplayId: Int? = null
    private var pendingLaunchDisplayId: Int? = null
    private var attachWatchdogJob: Job? = null
    private var attachRetryCountForDisplay: Int = 0
    private var presentationFallbackDisplayId: Int? = null

    fun registerFactory(factory: (Activity, Display) -> ExternalMainPresentation) {
        this.factory = factory
    }

    fun clearFactory() {
        factory = null
    }

    fun isShowing(): Boolean = activePresentation?.isShowing == true || isActiveActivityAlive()

    fun evictIfDisplayStale(
        currentExternalDisplayId: Int?,
        availableDisplayIds: Set<Int>,
    ) {
        val staleActive =
            shouldEvictStaleExternalActivity(
                trackedDisplayId = activeActivityDisplayId,
                currentExternalDisplayId = currentExternalDisplayId,
                availableDisplayIds = availableDisplayIds,
            )
        val stalePending =
            shouldEvictStaleExternalActivity(
                trackedDisplayId = pendingLaunchDisplayId,
                currentExternalDisplayId = currentExternalDisplayId,
                availableDisplayIds = availableDisplayIds,
            )
        if (!staleActive && !stalePending) return
        Log.d(
            TAG_DISPLAY,
            "ExternalMainActivity evicting stale active=$activeActivityDisplayId " +
                "pending=$pendingLaunchDisplayId currentExternal=$currentExternalDisplayId",
        )
        evictTrackedActivityOnly()
    }

    fun onActivityAttached(
        displayId: Int,
        activity: Activity? = null,
    ) {
        if (displayId == Display.DEFAULT_DISPLAY) return
        attachWatchdogJob?.cancel()
        attachWatchdogJob = null
        pendingLaunchDisplayId = null
        attachRetryCountForDisplay = 0
        presentationFallbackDisplayId = null
        activeActivityDisplayId = displayId
        activeActivityRef = activity?.let { WeakReference(it) }
        Log.d(TAG_DISPLAY, "ExternalMainActivity attached displayId=$displayId")
        dismissPresentationOnly()
        sessionBus.updateState {
            if (it.isExternalMainActivityShowing && !it.isExternalMainPresentationShowing) {
                it
            } else {
                it.copy(
                    isExternalMainActivityShowing = true,
                    isExternalMainPresentationShowing = false,
                )
            }
        }
    }

    fun onActivityDetached(
        displayId: Int,
        activity: Activity? = null,
    ) {
        val currentTrackedDisplayId = activeActivityDisplayId
        val matchesTrackedDisplay = currentTrackedDisplayId == null || currentTrackedDisplayId == displayId
        val matchesTrackedActivity =
            activity == null || activeActivityRef?.get() == null || activeActivityRef?.get() === activity
        if (!matchesTrackedDisplay || !matchesTrackedActivity) {
            return
        }
        activeActivityRef = null
        activeActivityDisplayId = null
        sessionBus.updateState { current ->
            val matchesActiveExternal =
                current.activeExternalDisplayId == null || current.activeExternalDisplayId == displayId
            if (!matchesActiveExternal || !current.isExternalMainActivityShowing) {
                current
            } else {
                current.copy(isExternalMainActivityShowing = false)
            }
        }
        val state = sessionBus.state.value
        val activeExternalId = state.activeExternalDisplayId
        if (activeExternalId != null && !state.isInGameOnExternalDisplay && state.isGlassesWornDebounced) {
            lastLaunchAttemptDisplayId = null
            lastLaunchAttemptMs = 0L
            onAttachRecoveryNeeded?.invoke(activeExternalId)
        }
    }

    fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val activity = activeActivityRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
        if (activity != null) return activity.dispatchKeyEvent(event)
        val presentation = activePresentation?.takeIf { it.isShowing } ?: return false
        return presentation.dispatchForwardedKeyEvent(event)
    }

    fun dispatchMotionEvent(event: MotionEvent): Boolean {
        val activity = activeActivityRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
        if (activity != null) return activity.dispatchGenericMotionEvent(event)
        val presentation = activePresentation?.takeIf { it.isShowing } ?: return false
        return presentation.dispatchForwardedMotionEvent(event)
    }

    fun sync(
        dm: DisplayManager,
        externalDisplayId: Int?,
        autoRouteEnabled: Boolean,
        hostActivity: Activity?,
    ) {
        val snapshot = sessionBus.state.value
        val shouldShowActivity =
            shouldShowExternalMainActivity(
                externalDisplayId = externalDisplayId,
                autoRouteEnabled = autoRouteEnabled,
                hasActiveGame = snapshot.activeGame != null || snapshot.activeExternalAppPackage != null,
                isGlassesWorn = snapshot.isGlassesWornDebounced,
                isLaunchPreparationInProgress = isLaunchPreparationInProgress(),
            )
        if (!shouldShowActivity || externalDisplayId == null) {
            stop()
            return
        }
        if (isExternalMainActivityHealthyOnDisplay(activeActivityDisplayId, externalDisplayId, isActiveActivityAlive())) {
            dismissPresentationOnly()
            sessionBus.updateState {
                if (it.isExternalMainActivityShowing) it else it.copy(isExternalMainActivityShowing = true)
            }
            return
        }
        if (activeActivityDisplayId != null && activeActivityDisplayId != externalDisplayId) {
            evictTrackedActivityOnly()
        }
        if (presentationFallbackDisplayId != null && presentationFallbackDisplayId != externalDisplayId) {
            presentationFallbackDisplayId = null
            attachRetryCountForDisplay = 0
        }
        if (presentationFallbackDisplayId != externalDisplayId && tryLaunchExternalMainActivity(externalDisplayId)) {
            return
        }
        syncPresentationFallback(dm, externalDisplayId, autoRouteEnabled, hostActivity)
    }

    internal fun tryLaunchExternalMainActivity(externalDisplayId: Int): Boolean {
        val nowMs = SystemClock.elapsedRealtime()
        if (
            lastLaunchAttemptDisplayId == externalDisplayId &&
            lastLaunchAttemptMs > 0L &&
            (nowMs - lastLaunchAttemptMs) in 0 until LAUNCH_COOLDOWN_MS
        ) {
            return (pendingLaunchDisplayId == externalDisplayId && attachWatchdogJob?.isActive == true) ||
                isExternalMainActivityHealthyOnDisplay(activeActivityDisplayId, externalDisplayId, isActiveActivityAlive())
        }
        val intent =
            Intent().apply {
                setClassName(context.packageName, DisplayOrchestrator.EXTERNAL_MAIN_ACTIVITY_CLASS)
                addFlags(EXTERNAL_MAIN_LAUNCH_FLAGS)
            }
        val am = context.getSystemService(ActivityManager::class.java)
        val allowed = am?.isActivityStartAllowedOnDisplay(context, externalDisplayId, intent) == true
        if (!allowed) return false
        lastLaunchAttemptMs = nowMs
        lastLaunchAttemptDisplayId = externalDisplayId
        pendingLaunchDisplayId = externalDisplayId
        dismissPresentationOnly()
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(externalDisplayId)
        val started =
            runCatchingCancellable { context.startActivity(intent, options.toBundle()) }
                .onFailure { err -> Log.w(TAG_DISPLAY, "ExternalMainActivity launch failed displayId=$externalDisplayId", err) }
                .isSuccess
        Log.d(TAG_DISPLAY, "ExternalMainActivity launch displayId=$externalDisplayId started=$started")
        if (started) {
            scheduleAttachWatchdog(externalDisplayId)
        } else {
            pendingLaunchDisplayId = null
        }
        return started
    }

    private fun scheduleAttachWatchdog(externalDisplayId: Int) {
        attachWatchdogJob?.cancel()
        val watchdogScope = scope ?: return
        attachWatchdogJob =
            watchdogScope.launch {
                delay(EXTERNAL_MAIN_ATTACH_TIMEOUT_MS)
                if (isExternalMainActivityHealthyOnDisplay(activeActivityDisplayId, externalDisplayId, isActiveActivityAlive())) {
                    return@launch
                }
                if (sessionBus.state.value.activeExternalDisplayId != externalDisplayId) {
                    pendingLaunchDisplayId = null
                    return@launch
                }
                runCatchingCancellable { activeActivityRef?.get()?.finishAndRemoveTask() }
                    .onFailure { err -> Log.w(TAG_DISPLAY, "attach watchdog finishAndRemoveTask failed", err) }
                activeActivityRef = null
                activeActivityDisplayId = null
                pendingLaunchDisplayId = null
                lastLaunchAttemptDisplayId = null
                lastLaunchAttemptMs = 0L
                if (attachRetryCountForDisplay < EXTERNAL_MAIN_MAX_ATTACH_RETRIES) {
                    attachRetryCountForDisplay += 1
                    Log.w(TAG_DISPLAY, "ExternalMainActivity attach timeout displayId=$externalDisplayId retry=$attachRetryCountForDisplay")
                } else {
                    presentationFallbackDisplayId = externalDisplayId
                    Log.w(TAG_DISPLAY, "ExternalMainActivity attach timeout displayId=$externalDisplayId falling back to presentation")
                }
                onAttachRecoveryNeeded?.invoke(externalDisplayId)
            }
    }

    private fun evictTrackedActivityOnly() {
        runCatchingCancellable { activeActivityRef?.get()?.finishAndRemoveTask() }
            .onFailure { err -> Log.w(TAG_DISPLAY, "evictTrackedActivityOnly finishAndRemoveTask failed", err) }
        activeActivityRef = null
        activeActivityDisplayId = null
        attachWatchdogJob?.cancel()
        attachWatchdogJob = null
        pendingLaunchDisplayId = null
        attachRetryCountForDisplay = 0
        presentationFallbackDisplayId = null
        lastLaunchAttemptDisplayId = null
        lastLaunchAttemptMs = 0L
    }

    private fun isActiveActivityAlive(): Boolean = activeActivityRef?.get()?.let { !it.isFinishing && !it.isDestroyed } == true

    private fun syncPresentationFallback(
        dm: DisplayManager,
        externalDisplayId: Int,
        autoRouteEnabled: Boolean,
        hostActivity: Activity?,
    ) {
        val snapshot = sessionBus.state.value
        val shouldShow =
            shouldShowExternalMainPresentation(
                externalDisplayId = externalDisplayId,
                autoRouteEnabled = autoRouteEnabled,
                hasActiveGame = snapshot.activeGame != null || snapshot.activeExternalAppPackage != null,
                hasActiveCompanionApp = snapshot.activeCompanionAppPackage != null,
                isGlassesWorn = snapshot.isGlassesWornDebounced,
                isLaunchPreparationInProgress = isLaunchPreparationInProgress(),
            )
        if (!shouldShow) {
            dismissPresentationOnly()
            return
        }
        val current = activePresentation
        if (current?.display?.displayId == externalDisplayId && current.isShowing) {
            sessionBus.updateState {
                if (it.isExternalMainPresentationShowing) it else it.copy(isExternalMainPresentationShowing = true)
            }
            return
        }
        val activity = hostActivity?.takeIf { !it.isFinishing && !it.isDestroyed } ?: return
        val targetDisplay = dm.getDisplay(externalDisplayId) ?: return
        dismissPresentationOnly()
        val created =
            runCatchingCancellable {
                factory?.invoke(activity, targetDisplay)?.also { it.show() }
            }.onFailure { err -> Log.w(TAG_DISPLAY, "ExternalMainPresentation fallback failed displayId=$externalDisplayId", err) }
                .getOrNull()
        activePresentation = created
        if (created?.isShowing == true) {
            Log.d(TAG_DISPLAY, "ExternalMainPresentation fallback showing displayId=$externalDisplayId")
        }
        sessionBus.updateState { it.copy(isExternalMainPresentationShowing = created?.isShowing == true) }
    }

    private fun dismissPresentationOnly() {
        runCatchingCancellable { activePresentation?.dismiss() }
            .onFailure { err -> Log.w(TAG_DISPLAY, "dismissPresentationOnly failed", err) }
        activePresentation = null
        sessionBus.updateState {
            if (!it.isExternalMainPresentationShowing) it else it.copy(isExternalMainPresentationShowing = false)
        }
    }

    fun stop() {
        attachWatchdogJob?.cancel()
        attachWatchdogJob = null
        pendingLaunchDisplayId = null
        attachRetryCountForDisplay = 0
        presentationFallbackDisplayId = null
        runCatchingCancellable { activePresentation?.dismiss() }
            .onFailure { err -> Log.w(TAG_DISPLAY, "dismiss all presentation failed", err) }
        activePresentation = null
        activeActivityDisplayId = null
        activeActivityRef = null
        sessionBus.updateState {
            if (!it.isExternalMainPresentationShowing && !it.isExternalMainActivityShowing) {
                it
            } else {
                it.copy(
                    isExternalMainPresentationShowing = false,
                    isExternalMainActivityShowing = false,
                )
            }
        }
    }
}

private fun resolveUnblackedMode(
    current: CompanionDisplayState,
    blackout: Boolean,
): CompanionMode =
    when {
        blackout -> CompanionMode.BLACKOUT
        current.yieldReason != null -> CompanionMode.YIELDED
        current.activeGame != null -> CompanionMode.IN_GAME
        else -> CompanionMode.BROWSING
    }

@Suppress("DEPRECATION")
private fun toDescriptor(display: Display): DisplayDescriptor {
    val metrics = DisplayMetrics()
    display.getRealMetrics(metrics)
    val mode =
        runCatchingCancellable { display.mode }
            .onFailure { err -> Log.d(TAG_DISPLAY, "display.mode unavailable displayId=${display.displayId}", err) }
            .getOrNull()
    val rotation =
        runCatchingCancellable { display.rotation }
            .onFailure { err -> Log.d(TAG_DISPLAY, "display.rotation unavailable displayId=${display.displayId}", err) }
            .getOrDefault(0)
    val (widthPx, heightPx) =
        resolvePhysicalDisplayDimensions(
            physicalWidthPx = mode?.physicalWidth ?: 0,
            physicalHeightPx = mode?.physicalHeight ?: 0,
            rotation = rotation,
            fallbackWidthPx = metrics.widthPixels,
            fallbackHeightPx = metrics.heightPixels,
        )
    var isInternalSink: Boolean? = null
    var isDirectExternal: Boolean? = null
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        when (display.deviceProductInfo?.connectionToSinkType) {
            DeviceProductInfo.CONNECTION_TO_SINK_BUILT_IN -> isInternalSink = true
            DeviceProductInfo.CONNECTION_TO_SINK_DIRECT -> isDirectExternal = true
        }
    }
    return DisplayDescriptor(
        displayId = display.displayId,
        name = display.name.orEmpty(),
        widthPx = widthPx,
        heightPx = heightPx,
        refreshHz = display.refreshRate,
        flags = display.flags,
        isInternalSink = isInternalSink,
        isDirectExternalSink = isDirectExternal,
    )
}

internal fun shouldReturnToBrowsingOnResume(
    state: CompanionDisplayState,
    forceEndExternalSession: Boolean,
    isLaunchOrModeSwitchInProgress: Boolean = false,
): Boolean = forceEndExternalSession || (!isLaunchOrModeSwitchInProgress && !state.isInGameOnExternalDisplay)

internal fun isDoubleWideSbsDisplay(
    widthPx: Int,
    heightPx: Int,
): Boolean = widthPx >= 3200 && heightPx > 0 && widthPx >= heightPx * 2.5f

internal fun shouldShowExternalMainActivity(
    externalDisplayId: Int?,
    autoRouteEnabled: Boolean,
    hasActiveGame: Boolean,
    isGlassesWorn: Boolean = true,
    isLaunchPreparationInProgress: Boolean = false,
): Boolean = externalDisplayId != null && autoRouteEnabled && !hasActiveGame && isGlassesWorn && !isLaunchPreparationInProgress

internal fun shouldShowExternalMainPresentation(
    externalDisplayId: Int?,
    autoRouteEnabled: Boolean,
    hasActiveGame: Boolean,
    hasActiveCompanionApp: Boolean = false,
    isGlassesWorn: Boolean = true,
    isLaunchPreparationInProgress: Boolean = false,
): Boolean =
    externalDisplayId != null &&
        autoRouteEnabled &&
        !hasActiveGame &&
        !hasActiveCompanionApp &&
        isGlassesWorn &&
        !isLaunchPreparationInProgress

private fun CompanionDisplayState.withExternalDisplay(
    inventory: DisplayInventorySnapshot,
    prefs: LauncherPreferences,
): CompanionDisplayState {
    val externalId = inventory.selectedExternal?.descriptor?.displayId
    val isSbsWide =
        inventory.selectedExternal?.descriptor?.let { isDoubleWideSbsDisplay(it.widthPx, it.heightPx) } == true
    val pluginConnected = xrState?.isConnected == true
    val nextSession3dSbs =
        if (!pluginConnected) {
            externalId != null && isSbsWide
        } else {
            isSession3dSbsActive
        }
    return copy(
        activeExternalDisplayId = externalId,
        externalDisplayKind = inventory.externalKind,
        isExternalDisplaySbsWide = isSbsWide,
        isSession3dSbsActive = nextSession3dSbs,
        handheldExternalMode =
            if (prefs.handheldExternalScreenMode == LauncherPreferences.HANDHELD_MODE_OLED_BLACKOUT) {
                HandheldExternalMode.OLED_BLACKOUT
            } else {
                HandheldExternalMode.COMPANION_DECK
            },
        couchModeActive = externalId != null && inventory.externalKind == ExternalDisplayKind.TV_COUCH && prefs.couchModeTvScaling,
    )
}

private fun CompanionDisplayState.withActiveGame(
    game: GameItem,
    targetPackage: String?,
    yieldReason: String?,
    hasCompanion: Boolean,
): CompanionDisplayState {
    val isPcStreaming =
        game.sourceType == SourceType.PLAYNITE_PC ||
            targetPackage?.contains("artemis", ignoreCase = true) == true ||
            targetPackage?.contains("moonlight", ignoreCase = true) == true
    val nextMode =
        when {
            !hasCompanion -> mode
            yieldReason != null -> CompanionMode.YIELDED
            isBlackedOut -> CompanionMode.BLACKOUT
            else -> CompanionMode.IN_GAME
        }
    return copy(
        mode = nextMode,
        activeGame = game,
        activeEmulatorPackage = targetPackage,
        isPcStreamingSession = isPcStreaming,
        isRetroArchSession = targetPackage?.contains("retroarch", ignoreCase = true) == true,
        yieldReason = yieldReason,
    )
}

private fun syncElevatedAvailabilityIfNeeded(
    allowRoot: Boolean,
    allowShizuku: Boolean,
    lastFlags: Pair<Boolean, Boolean>?,
    scope: CoroutineScope,
    rootAdapter: RootLibsuAdapter,
    shizukuAdapter: ShizukuAdapter,
    sessionBus: CompanionSessionBus,
    onCachedReady: (Boolean) -> Unit,
): Pair<Pair<Boolean, Boolean>, Boolean>? {
    val flags = allowRoot to allowShizuku
    if (flags == lastFlags) return null
    if (!allowRoot && !allowShizuku) {
        onCachedReady(false)
        sessionBus.updateState { current ->
            if (!current.elevatedInputAvailable) current else current.copy(elevatedInputAvailable = false)
        }
        return flags to false
    }
    scope.launch(Dispatchers.IO) {
        val ready =
            (allowRoot && rootAdapter.isAvailable()) ||
                (allowShizuku && shizukuAdapter.isAvailable())
        onCachedReady(ready)
        sessionBus.updateState { current ->
            if (current.elevatedInputAvailable == ready) current else current.copy(elevatedInputAvailable = ready)
        }
    }
    return flags to false
}

private fun applyDisconnectedCompanionState(
    sessionBus: CompanionSessionBus,
    inventory: DisplayInventorySnapshot,
    prefs: LauncherPreferences,
    cachedElevatedReady: Boolean,
) {
    sessionBus.updateState { current ->
        current
            .copy(
                mode = CompanionMode.DISCONNECTED,
                detectedDisplays = inventory.displays,
                activeCompanionDisplayId = null,
                oledShiftEnabled = prefs.dualScreenOledShift,
                retroArchPort = prefs.dualScreenRetroArchPort,
                elevatedInputAvailable = cachedElevatedReady,
            ).withExternalDisplay(inventory, prefs)
    }
}
