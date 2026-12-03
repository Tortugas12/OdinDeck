package dev.odindeck.launcher.core.display

import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.Presentation
import android.content.Context
import android.content.Intent
import android.hardware.display.DeviceProductInfo
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display
import com.topjohnwu.superuser.Shell
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.core.storage.RootLibsuAdapter
import dev.odindeck.launcher.core.storage.ShizukuAdapter
import dev.odindeck.launcher.data.telemetry.RetroArchUdpClient
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CompanionRuntime
    @Inject
    constructor(
        val sessionBus: CompanionSessionBus,
        val orchestrator: DisplayOrchestrator,
        val retroArchUdpClient: RetroArchUdpClient,
    )

@Singleton
class DisplayOrchestrator
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val themePackRepository: ThemePackRepository,
        private val sessionBus: CompanionSessionBus,
        private val rootAdapter: RootLibsuAdapter,
        private val shizukuAdapter: ShizukuAdapter,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val displayManager: DisplayManager? by lazy {
            context.getSystemService(DisplayManager::class.java)
        }
        private var prefsJob: Job? = null
        private var latestPrefs: LauncherPreferences = LauncherPreferences()
        private var activePresentation: Presentation? = null
        private var presentationFactory: ((Context, Display) -> Presentation)? = null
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
                    refreshDisplays()
                }
            }

        fun registerPresentationFactory(factory: (Context, Display) -> Presentation) {
            presentationFactory = factory
        }

        fun start() {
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
        }

        fun stop() {
            if (listenerRegistered) {
                displayManager?.unregisterDisplayListener(displayListener)
                listenerRegistered = false
            }
            prefsJob?.cancel()
            prefsJob = null
            stopCompanionSurface()
        }

        fun refreshDisplays() {
            val dm = displayManager ?: return
            val descriptors = dm.displays.map(::toDescriptor)
            val inventory =
                DisplayClassifier.buildInventory(
                    descriptors = descriptors,
                    deviceModel = Build.MODEL.orEmpty(),
                    overrideDisplayId = latestPrefs.dualScreenDisplayOverrideId,
                )
            val pluginEnabled = PluginId.DUAL_SCREEN_COMPANION in latestPrefs.enabledPluginIds
            val elevatedReady =
                (latestPrefs.allowRootSaves && rootAdapter.isAvailable()) ||
                    (latestPrefs.allowShizukuSaves && shizukuAdapter.isAvailable())
            val selected = inventory.selectedCompanion
            if (!pluginEnabled || !latestPrefs.dualScreenAutoLaunch || selected == null) {
                stopCompanionSurface()
                sessionBus.updateState { current ->
                    current.copy(
                        mode = CompanionMode.DISCONNECTED,
                        detectedDisplays = inventory.displays,
                        activeCompanionDisplayId = null,
                        oledShiftEnabled = latestPrefs.dualScreenOledShift,
                        retroArchPort = latestPrefs.dualScreenRetroArchPort,
                        elevatedInputAvailable = elevatedReady,
                    )
                }
                return
            }

            val targetDisplay = dm.getDisplay(selected.descriptor.displayId) ?: return
            val targetId = selected.descriptor.displayId
            val previousId = sessionBus.state.value.activeCompanionDisplayId
            sessionBus.updateState { current ->
                val resolvedMode =
                    when {
                        current.mode == CompanionMode.DISCONNECTED && latestPrefs.dualScreenBlackoutOnIdle ->
                            CompanionMode.BLACKOUT
                        current.mode == CompanionMode.DISCONNECTED -> CompanionMode.BROWSING
                        else -> current.mode
                    }
                current.copy(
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
                    elevatedInputAvailable = elevatedReady,
                )
            }
            if (previousId != targetId || activePresentation?.display?.displayId != targetId) {
                launchOrAttachSurface(targetDisplay)
            }
        }

        fun enterInGameMode(
            game: GameItem,
            targetPackage: String?,
        ) {
            if (sessionBus.state.value.activeCompanionDisplayId == null) return
            val yieldReason =
                DualScreenAutoYieldPolicy.resolveYieldReason(
                    platformSlug = game.platformSlug,
                    packageName = targetPackage,
                    userExclusions = latestPrefs.dualScreenYieldExclusions,
                )
            val isPcStreaming =
                game.sourceType == SourceType.PLAYNITE_PC ||
                    targetPackage?.contains("artemis", ignoreCase = true) == true ||
                    targetPackage?.contains("moonlight", ignoreCase = true) == true
            val isRetroArch = targetPackage?.contains("retroarch", ignoreCase = true) == true
            sessionBus.updateState { current ->
                val nextMode =
                    when {
                        yieldReason != null -> CompanionMode.YIELDED
                        current.isBlackedOut -> CompanionMode.BLACKOUT
                        else -> CompanionMode.IN_GAME
                    }
                current.copy(
                    mode = nextMode,
                    activeGame = game,
                    activeEmulatorPackage = targetPackage,
                    isPcStreamingSession = isPcStreaming,
                    isRetroArchSession = isRetroArch,
                    yieldReason = yieldReason,
                )
            }
        }

        fun returnToBrowsingMode() {
            sessionBus.updateState { current ->
                if (current.activeCompanionDisplayId == null) {
                    current.copy(
                        mode = CompanionMode.DISCONNECTED,
                        activeGame = null,
                        activeEmulatorPackage = null,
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
                        isPcStreamingSession = false,
                        isRetroArchSession = false,
                        yieldReason = null,
                        isBlackedOut = blackout,
                    )
                }
            }
        }

        fun toggleBlackout() {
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

        fun stopCompanion() {
            stopCompanionSurface()
            sessionBus.updateState { current ->
                current.copy(
                    mode = CompanionMode.DISCONNECTED,
                    activeCompanionDisplayId = null,
                    activeGame = null,
                    activeEmulatorPackage = null,
                    yieldReason = null,
                )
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

        private fun launchOrAttachSurface(targetDisplay: Display) {
            val intent =
                Intent().apply {
                    setClassName(context.packageName, COMPANION_ACTIVITY_CLASS)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                }
            val am = context.getSystemService(ActivityManager::class.java)
            val allowedOnDisplay =
                am?.isActivityStartAllowedOnDisplay(context, targetDisplay.displayId, intent) == true
            if (allowedOnDisplay) {
                activePresentation?.dismiss()
                activePresentation = null
                val options = ActivityOptions.makeBasic().setLaunchDisplayId(targetDisplay.displayId)
                runCatching { context.startActivity(intent, options.toBundle()) }
            } else {
                showPresentationFallback(targetDisplay)
            }
        }

        private fun showPresentationFallback(targetDisplay: Display) {
            if (activePresentation?.display?.displayId == targetDisplay.displayId && activePresentation?.isShowing == true) {
                return
            }
            activePresentation?.dismiss()
            activePresentation =
                runCatching {
                    presentationFactory?.invoke(context, targetDisplay)?.also { it.show() }
                }.getOrNull()
        }

        private fun stopCompanionSurface() {
            activePresentation?.dismiss()
            activePresentation = null
        }

        @Suppress("DEPRECATION")
        private fun toDescriptor(display: Display): DisplayDescriptor {
            val metrics = DisplayMetrics()
            display.getRealMetrics(metrics)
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
                widthPx = metrics.widthPixels,
                heightPx = metrics.heightPixels,
                refreshHz = display.refreshRate,
                flags = display.flags,
                isInternalSink = isInternalSink,
                isDirectExternalSink = isDirectExternal,
            )
        }

        companion object {
            const val COMPANION_ACTIVITY_CLASS = "dev.odindeck.launcher.ui.companion.SecondaryDisplayActivity"
        }
    }
