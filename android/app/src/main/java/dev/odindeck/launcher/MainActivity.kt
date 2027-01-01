package dev.odindeck.launcher

import android.Manifest
import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import dagger.hilt.android.AndroidEntryPoint
import dev.odindeck.launcher.core.display.CompanionRuntime
import dev.odindeck.launcher.core.display.DisplayOrchestrator
import dev.odindeck.launcher.core.display.ExternalHomeDoublePressTracker
import dev.odindeck.launcher.core.display.shouldPreserveExternalSessionOnHomeIntent
import dev.odindeck.launcher.core.display.verifyExternalGameStillActive
import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import dev.odindeck.launcher.core.storage.DocumentPickerGuard
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.core.storage.StorageReserve
import dev.odindeck.launcher.core.storage.launchDocumentPickerSafely
import dev.odindeck.launcher.core.storage.recordDocumentPickerResult
import dev.odindeck.launcher.core.storage.resetDocumentPickerOnResume
import dev.odindeck.launcher.data.apps.InstalledAppsRepository
import dev.odindeck.launcher.data.db.OdinDeckDatabase
import dev.odindeck.launcher.data.db.PlatformDao
import dev.odindeck.launcher.data.download.DownloadQueueManager
import dev.odindeck.launcher.data.drivers.GpuDriverUpdateCadence
import dev.odindeck.launcher.data.drivers.GpuDriverUpdateWorker
import dev.odindeck.launcher.data.jellyfin.offline.JellyfinDownloadQueueManager
import dev.odindeck.launcher.data.telemetry.DeviceTelemetryReader
import dev.odindeck.launcher.data.theme.ThemePackRepository
import dev.odindeck.launcher.ui.LauncherViewModel
import dev.odindeck.launcher.ui.OdinDeckAppHost
import dev.odindeck.launcher.ui.SettingsViewModel
import dev.odindeck.launcher.ui.companion.ExternalMainPresentation
import dev.odindeck.launcher.ui.companion.HandheldExternalScreenOverlay
import dev.odindeck.launcher.ui.companion.SecondaryDisplayPresentation
import dev.odindeck.launcher.ui.input.AnalogDeflectionEdgeTracker
import dev.odindeck.launcher.ui.input.DirectionalRepeatGate
import dev.odindeck.launcher.ui.input.DualButtonChordTracker
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.GamepadTriggerRouter
import dev.odindeck.launcher.ui.input.InputModalityTracker
import dev.odindeck.launcher.ui.input.KeyDispatchDecision
import dev.odindeck.launcher.ui.input.KeyDispatchHelper
import dev.odindeck.launcher.ui.input.OpeningDialogGate
import dev.odindeck.launcher.ui.input.applyImmersiveFullscreen
import dev.odindeck.launcher.ui.input.configureImmersiveEdgeToEdge
import dev.odindeck.launcher.ui.input.installImmersiveInsetsGuard
import dev.odindeck.launcher.ui.input.isAnalogStickDeflected
import dev.odindeck.launcher.ui.input.isDirectionalNavigationKey
import dev.odindeck.launcher.ui.jellyfin.AnalogTriggerHysteresis
import dev.odindeck.launcher.ui.jellyfin.LocalPlayerKeyFallbackEvents
import dev.odindeck.launcher.ui.jellyfin.LocalPlayerTriggerEvents
import dev.odindeck.launcher.ui.jellyfin.LocalSetMediaPlayerActive
import dev.odindeck.launcher.ui.jellyfin.PlayerTrigger
import dev.odindeck.launcher.ui.jellyfin.PlayerTriggerEvent
import dev.odindeck.launcher.ui.jellyfin.resolveMediaPlayerFallbackKeyCode
import dev.odindeck.launcher.ui.jellyfin.resolveMediaPlayerTrigger
import dev.odindeck.launcher.ui.onRomFolderPicked
import dev.odindeck.launcher.ui.storage.StorageFullActivity
import dev.odindeck.launcher.ui.streaming.StreamingServicesViewModel
import dev.odindeck.launcher.ui.systems.SystemIconCatalog
import dev.odindeck.plugin.Xr3DofMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Single-activity Android 15 Home Launcher host.
 * Guardrails:
 * - Edge-to-edge WindowInsets respected via Compose statusBarsPadding / navigationBarsPadding.
 * - Never mutates Android lock-screen wallpaper before launching emulators (avoids AYN Quickstep crashes).
 * - Uses least-privilege SAF OpenDocumentTree grants for Base ROM, Base BIOS, and Themes folders (zero MANAGE_EXTERNAL_STORAGE).
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var themePackRepository: ThemePackRepository

    @Inject
    lateinit var safHelper: SafDirectoryHelper

    @Inject
    lateinit var platformDao: PlatformDao

    @Inject
    lateinit var companionRuntime: CompanionRuntime

    @Inject
    lateinit var database: OdinDeckDatabase

    @Inject
    lateinit var telemetryReader: DeviceTelemetryReader

    @Inject
    lateinit var installedAppsRepository: InstalledAppsRepository

    @Inject
    lateinit var downloadQueueManager: DownloadQueueManager

    @Inject
    lateinit var jellyfinDownloadQueueManager: JellyfinDownloadQueueManager

    private val launcherViewModel: LauncherViewModel by viewModels()
    private val settingsViewModel: SettingsViewModel by viewModels()
    private val streamingServicesViewModel: StreamingServicesViewModel by viewModels()

    private val gamepadActions = MutableSharedFlow<GamepadAction>(extraBufferCapacity = 16)
    private val playerTriggerEvents = MutableSharedFlow<PlayerTriggerEvent>(extraBufferCapacity = 16)
    private val playerKeyFallbackEvents = MutableSharedFlow<Int>(extraBufferCapacity = 16)
    private val l2TriggerHysteresis = AnalogTriggerHysteresis()
    private val r2TriggerHysteresis = AnalogTriggerHysteresis()
    private var isMediaPlayerOpen: Boolean = false
    private val resumeEvents = MutableSharedFlow<Long>(extraBufferCapacity = 4)
    private val focusRecoveryEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    private val directionalRepeatGate = DirectionalRepeatGate()
    private val analogDeflectionEdgeTracker = AnalogDeflectionEdgeTracker()
    private val bumperChordTracker =
        DualButtonChordTracker(
            leftKeyCode = KeyEvent.KEYCODE_BUTTON_L1,
            rightKeyCode = KeyEvent.KEYCODE_BUTTON_R1,
            leftAction = GamepadAction.PREV_TAB,
            rightAction = GamepadAction.NEXT_TAB,
            chordAction = GamepadAction.GLOBAL_SEARCH,
        )
    private val thumbstickChordTracker =
        DualButtonChordTracker(
            leftKeyCode = KeyEvent.KEYCODE_BUTTON_THUMBL,
            rightKeyCode = KeyEvent.KEYCODE_BUTTON_THUMBR,
            leftAction = GamepadAction.APP_DRAWER,
            rightAction = GamepadAction.MEDIA_OVERLAY,
            chordAction = GamepadAction.RECENTER_XR_ANCHOR,
        )
    private val shellTriggerRouter = GamepadTriggerRouter()
    private val openGpuDriverEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    private var swapNintendoButtons: Boolean = false
    private var lastExternalRefocusMs: Long = 0L
    private var pendingSystemIconTarget: Pair<String, String>? = null
    private val externalHomeDoublePressTracker = ExternalHomeDoublePressTracker()
    private val homeKeyReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context?,
                intent: Intent?,
            ) {
                if (intent?.getStringExtra("reason") == "homekey") {
                    handleMainHomeKeyPress(
                        companionRuntime,
                        externalHomeDoublePressTracker,
                        resumeEvents,
                        gamepadActions,
                        "close_system_dialogs",
                    )
                }
            }
        }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* OS state updated */ }

    private val roleLauncher =
        registerForActivityResult(
            ActivityResultContracts.StartActivityForResult(),
        ) { /* Result handled automatically by OS role state */ }

    private val documentPickerGuard = DocumentPickerGuard()

    private val pickRomFolderLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            recordDocumentPickerResult(this, documentPickerGuard, "rom_folder", currentDisplayId(), uri != null)
            if (uri != null) {
                safHelper.persistTreePermission(uri)
                val displayName = safHelper.resolveTreeDisplayName(uri)
                lifecycleScope.launch {
                    themePackRepository.updatePreferences {
                        it.copy(baseRomTreeUri = uri.toString(), baseRomDisplayName = displayName)
                    }
                    launcherViewModel.onRomFolderPicked(chosen = true)
                }
            } else {
                launcherViewModel.onRomFolderPicked(chosen = false)
            }
        }

    private val pickBiosFolderLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            recordDocumentPickerResult(this, documentPickerGuard, "bios_folder", currentDisplayId(), uri != null)
            if (uri != null) {
                safHelper.persistTreePermission(uri)
                val displayName = safHelper.resolveTreeDisplayName(uri)
                lifecycleScope.launch {
                    themePackRepository.updatePreferences {
                        it.copy(baseBiosTreeUri = uri.toString(), baseBiosDisplayName = displayName)
                    }
                }
            }
        }

    private val pickThemesFolderLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            recordDocumentPickerResult(this, documentPickerGuard, "themes_folder", currentDisplayId(), uri != null)
            if (uri != null) {
                safHelper.persistTreePermission(uri)
                lifecycleScope.launch {
                    themePackRepository.updatePreferences {
                        it.copy(themesTreeUri = uri.toString())
                    }
                }
            }
        }

    private val pickDriversFolderLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            recordDocumentPickerResult(this, documentPickerGuard, "drivers_folder", currentDisplayId(), uri != null)
            if (uri != null) {
                safHelper.persistTreePermission(uri)
                settingsViewModel.updatePreferences {
                    it.copy(gpuDriverSafTreeUri = uri.toString())
                }
            }
        }

    private val pickSystemIconLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            recordDocumentPickerResult(this, documentPickerGuard, "system_icon", currentDisplayId(), uri != null)
            val target = pendingSystemIconTarget ?: return@registerForActivityResult
            pendingSystemIconTarget = null
            if (uri != null) {
                val (platformId, slug) = target
                lifecycleScope.launch(Dispatchers.IO) {
                    runCatching {
                        contentResolver.openInputStream(uri)?.use { stream ->
                            val targetSlug = PlatformCanonicalizer.canonicalSlug(slug)
                            val saved = SystemIconCatalog.saveCustomIconStream(filesDir, targetSlug, stream)
                            val matchingIds =
                                platformDao
                                    .getAll()
                                    .filter {
                                        PlatformCanonicalizer.canonicalSlug(it.fsSlug.ifBlank { it.slug }) == targetSlug
                                    }.map { it.id }
                            if (matchingIds.isNotEmpty()) {
                                platformDao.updateCustomIconForIds(matchingIds, saved.absolutePath)
                            } else {
                                platformDao.updateCustomIcon(platformId, saved.absolutePath)
                            }
                        }
                    }
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!StorageReserve.hasRoomForDatabase(this)) {
            startActivity(Intent(this, StorageFullActivity::class.java))
            finish()
            return
        }
        configureImmersiveEdgeToEdge(this)
        applyImmersiveFullscreen(window)
        installImmersiveInsetsGuard(window)
        companionRuntime.externalPluginBridge.start()
        companionRuntime.orchestrator.attachHostActivity(this)
        registerPresentationFactories()
        @Suppress("DEPRECATION")
        val closeSystemDialogsFilter = IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)
        ContextCompat.registerReceiver(
            this,
            homeKeyReceiver,
            closeSystemDialogsFilter,
            ContextCompat.RECEIVER_EXPORTED,
        )

        resumeInterruptedDownloads()
        lifecycleScope.launch {
            val rawCadence = themePackRepository.observePreferences().first().gpuDriverUpdateCadence
            val cadence =
                GpuDriverUpdateCadence.entries.firstOrNull {
                    it.name.equals(rawCadence, ignoreCase = true)
                } ?: GpuDriverUpdateCadence.DAILY
            runCatching { GpuDriverUpdateWorker.schedule(applicationContext, cadence) }
        }
        lifecycleScope.launch {
            var notificationPrompted = false
            themePackRepository.observePreferences().collect { prefs ->
                swapNintendoButtons = prefs.swapNintendoButtons
                if (prefs.onboardingCompleted && !notificationPrompted) {
                    notificationPrompted = true
                    ensureNotificationPermission()
                }
            }
        }
        lifecycleScope.launch {
            companionRuntime.sessionBus.state
                .map { it.isInGameOnExternalDisplay || it.isExternalMainActivityShowing }
                .distinctUntilChanged()
                .collect { externalOwnsFocus ->
                    applyExternalGameTouchOnlyWindowMode()
                    if (!externalOwnsFocus) {
                        focusRecoveryEvents.tryEmit(Unit)
                    }
                }
        }

        setContent {
            val isHandheldExternalOverlayActive by remember {
                companionRuntime.sessionBus.state
                    .map {
                        it.isHandheldExternalOverlayActive ||
                            it.isExternalMainActive ||
                            it.isInGameOnExternalDisplay ||
                            it.isExternalMainActivityShowing
                    }.distinctUntilChanged()
            }.collectAsStateWithLifecycle(initialValue = false)
            Box(modifier = Modifier.fillMaxSize()) {
                if (!isHandheldExternalOverlayActive) {
                    RenderMainAppHost()
                }
                HandheldExternalScreenOverlay(
                    sessionBus = companionRuntime.sessionBus,
                    themePackRepository = themePackRepository,
                    database = database,
                    telemetryReader = telemetryReader,
                    retroArchUdpClient = companionRuntime.retroArchUdpClient,
                    installedAppsRepository = installedAppsRepository,
                    mediaController = companionRuntime.mediaController,
                    onRefocusMainDisplay = { companionRuntime.companionAppLauncher.refocusActiveMainDisplay() },
                )
            }
        }

        window.decorView.post {
            if (!isFinishing && !isDestroyed) {
                applyImmersiveFullscreen(window)
                companionRuntime.orchestrator.start()
                if (intent?.getBooleanExtra(EXTRA_OPEN_GPU_DRIVERS, false) == true) {
                    openGpuDriverEvents.tryEmit(Unit)
                }
            }
        }
    }

    private fun resumeInterruptedDownloads() {
        lifecycleScope.launch {
            // Downloads cut off by a force stop or a crash have no job left to continue them. Starting
            // one needs the app on screen, so wait until it is.
            withResumed { }
            withContext(Dispatchers.IO) {
                downloadQueueManager.resumeInterrupted()
                jellyfinDownloadQueueManager.pumpQueue()
            }
        }
    }

    private fun registerPresentationFactories() {
        companionRuntime.orchestrator.registerPresentationFactory { ctx, display ->
            SecondaryDisplayPresentation(
                context = ctx,
                display = display,
                sessionBus = companionRuntime.sessionBus,
                themePackRepository = themePackRepository,
                database = database,
                telemetryReader = telemetryReader,
                retroArchUdpClient = companionRuntime.retroArchUdpClient,
                installedAppsRepository = installedAppsRepository,
                mediaController = companionRuntime.mediaController,
            )
        }
        companionRuntime.orchestrator.registerExternalMainPresentationFactory { activity, display ->
            ExternalMainPresentation(
                hostActivity = activity as ComponentActivity,
                display = display,
                content = { RenderMainAppHost() },
                sessionBus = companionRuntime.sessionBus,
            )
        }
    }

    private fun emitMediaPlayerFallbackKeyIfNeeded(
        event: KeyEvent,
        decision: KeyDispatchDecision,
    ) {
        resolveMediaPlayerFallbackKeyCode(
            isMediaPlayerOpen = isMediaPlayerOpen,
            eventAction = event.action,
            repeatCount = event.repeatCount,
            eventKeyCode = event.keyCode,
            decision = decision,
        )?.let { playerKeyFallbackEvents.tryEmit(it) }
    }

    private fun tryHandleMediaPlayerTriggerKey(event: KeyEvent): Boolean {
        val trigger = resolveMediaPlayerTrigger(isMediaPlayerOpen, event.keyCode) ?: return false
        val isFreshDown = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
        val isUp = event.action == KeyEvent.ACTION_UP
        if (isFreshDown || isUp) {
            playerTriggerEvents.tryEmit(PlayerTriggerEvent(trigger, isPressed = isFreshDown, isAnalog = false))
        }
        return true
    }

    private fun isXrAnchorActive(): Boolean {
        val xr = companionRuntime.sessionBus.state.value.xrState
        return xr?.isConnected == true && xr.threeDofMode == Xr3DofMode.ANCHOR
    }

    private fun resetInputTrackers() {
        bumperChordTracker.reset()
        thumbstickChordTracker.reset()
        shellTriggerRouter.reset()
    }

    private fun setMediaPlayerActive(active: Boolean) {
        isMediaPlayerOpen = active
        resetInputTrackers()
        if (!active) {
            l2TriggerHysteresis.reset()
            r2TriggerHysteresis.reset()
            playerTriggerEvents.tryEmit(PlayerTriggerEvent(PlayerTrigger.L2, isPressed = false, isAnalog = true))
            playerTriggerEvents.tryEmit(PlayerTriggerEvent(PlayerTrigger.R2, isPressed = false, isAnalog = true))
            playerTriggerEvents.tryEmit(PlayerTriggerEvent(PlayerTrigger.L2, isPressed = false, isAnalog = false))
            playerTriggerEvents.tryEmit(PlayerTriggerEvent(PlayerTrigger.R2, isPressed = false, isAnalog = false))
        }
    }

    @Composable
    private fun RenderMainAppHost() {
        CompositionLocalProvider(
            LocalPlayerKeyFallbackEvents provides playerKeyFallbackEvents,
            LocalPlayerTriggerEvents provides playerTriggerEvents,
            LocalSetMediaPlayerActive provides ::setMediaPlayerActive,
        ) {
            val openSaf: (String, () -> Unit) -> Unit = { tag, action ->
                launchDocumentPickerSafely(this, documentPickerGuard, tag, currentDisplayId(), {
                    launcherViewModel.postBanner(getString(R.string.picker_error_unavailable), isError = true)
                }, action)
            }
            OdinDeckAppHost(
                gamepadActions = gamepadActions,
                resumeEvents = resumeEvents,
                focusRecoveryEvents = focusRecoveryEvents,
                openGpuDriverEvents = openGpuDriverEvents,
                onLaunchIntent = { launchIntentSafely(this, it) },
                onRequestHomeRole = { requestHomeRole(this, roleLauncher) },
                onOpenDeviceSettings = { openDeviceSettings(this) },
                onOpenOverlayPermissionSettings = { openOverlayPermission(this) },
                onPickRomFolder = { openSaf("rom_folder") { pickRomFolderLauncher.launch(null) } },
                onPickBiosFolder = { openSaf("bios_folder") { pickBiosFolderLauncher.launch(null) } },
                onPickThemesFolder = { openSaf("themes_folder") { pickThemesFolderLauncher.launch(null) } },
                onPickDriversFolder = { openSaf("drivers_folder") { pickDriversFolderLauncher.launch(null) } },
                onEnsureNotificationPermission = ::ensureNotificationPermission,
                onPickSystemIcon = { platformId, slug ->
                    openSaf("system_icon") {
                        pendingSystemIconTarget = platformId to slug
                        pickSystemIconLauncher.launch(arrayOf("image/*"))
                    }
                },
                launcherViewModel = launcherViewModel,
                settingsViewModel = settingsViewModel,
                streamingServicesViewModel = streamingServicesViewModel,
            )
        }
    }

    override fun onPause() {
        resetInputTrackers()
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) {
            resetInputTrackers()
            return
        }
        applyImmersiveFullscreen(window)
        val snapshot = companionRuntime.sessionBus.state.value
        if (snapshot.isInGameOnExternalDisplay &&
            isHostActivityOnExternalDisplay(currentDisplayId(), snapshot.activeExternalDisplayId)
        ) {
            companionRuntime.orchestrator.endExternalDisplaySession()
            applyExternalGameTouchOnlyWindowMode()
            focusRecoveryEvents.tryEmit(Unit)
        } else if (snapshot.isInGameOnExternalDisplay || snapshot.isExternalMainActivityShowing) {
            applyExternalGameTouchOnlyWindowMode()
        } else {
            focusRecoveryEvents.tryEmit(Unit)
        }
    }

    private fun applyExternalGameTouchOnlyWindowMode() {
        // Keep Display 0 window focusable at all times to prevent 5s InputDispatcher ANRs;
        // stray Display 0 gamepad events are routed or consumed in dispatchKeyEvent/dispatchGenericMotionEvent.
        window.clearFlags(
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM,
        )
        window.decorView.isFocusable = true
        window.decorView.isFocusableInTouchMode = true
    }

    private fun maybeRefocusExternalDisplay(repeatCount: Int = 0) {
        val nowMs = SystemClock.elapsedRealtime()
        if (!shouldThrottleExternalRefocus(nowMs, lastExternalRefocusMs, repeatCount)) {
            lastExternalRefocusMs = nowMs
            companionRuntime.companionAppLauncher.refocusActiveMainDisplay()
        }
    }

    private fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onResume() {
        super.onResume()
        resetDocumentPickerOnResume(this, documentPickerGuard, "main_activity", currentDisplayId())
        applyImmersiveFullscreen(window)
        companionRuntime.orchestrator.attachHostActivity(this)
        companionRuntime.externalPluginBridge.refresh()
        companionRuntime.mediaController.refreshSessions()
        val preClearState = companionRuntime.sessionBus.state.value
        val hadCompanionOnDefault = preClearState.activeCompanionAppDisplayId == Display.DEFAULT_DISPLAY
        companionRuntime.companionAppLauncher.clearActiveCompanionApp(onlyIfOnDisplayId = Display.DEFAULT_DISPLAY)
        val snapshot = companionRuntime.sessionBus.state.value
        when {
            snapshot.isInGameOnExternalDisplay &&
                isHostActivityOnExternalDisplay(currentDisplayId(), snapshot.activeExternalDisplayId) -> {
                companionRuntime.orchestrator.endExternalDisplaySession()
                resumeEvents.tryEmit(System.currentTimeMillis())
            }
            snapshot.isInGameOnExternalDisplay && !hadCompanionOnDefault ->
                companionRuntime.orchestrator.verifyExternalGameStillActive {
                    companionRuntime.companionAppLauncher.onHostResumedDuringExternalSession()
                }
            snapshot.isInGameOnExternalDisplay || snapshot.isExternalMainActivityShowing ->
                companionRuntime.companionAppLauncher.onHostResumedDuringExternalSession()
            else -> {
                companionRuntime.orchestrator.returnToBrowsingMode()
                resumeEvents.tryEmit(System.currentTimeMillis())
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun currentDisplayId(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display?.displayId ?: Display.DEFAULT_DISPLAY
        } else {
            windowManager.defaultDisplay.displayId
        }

    override fun onDestroy() {
        runCatching { unregisterReceiver(homeKeyReceiver) }
        companionRuntime.orchestrator.detachHostActivity(this)
        if (
            shouldStopCompanionRuntimeOnHostDestroy(
                isChangingConfigurations = isChangingConfigurations,
                isExternalMainActivityShowing = companionRuntime.sessionBus.state.value.isExternalMainActivityShowing,
            )
        ) {
            companionRuntime.orchestrator.stop()
            companionRuntime.externalPluginBridge.stop()
        }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_GPU_DRIVERS, false)) {
            openGpuDriverEvents.tryEmit(Unit)
            return
        }
        if (intent.getBooleanExtra(EXTRA_REFOCUS_MAIN_DISPLAY, false)) {
            focusRecoveryEvents.tryEmit(Unit)
            return
        }
        if (intent.getBooleanExtra(EXTRA_REFOCUS_EXTERNAL_GAME, false)) {
            companionRuntime.companionAppLauncher.refocusActiveMainDisplay()
            return
        }
        if (intent.getBooleanExtra(EXTRA_RETURN_TO_COMPANION, false)) {
            companionRuntime.companionAppLauncher.clearActiveCompanionApp(onlyIfOnDisplayId = Display.DEFAULT_DISPLAY)
            return
        }
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) {
            handleMainHomeKeyPress(companionRuntime, externalHomeDoublePressTracker, resumeEvents, gamepadActions, "new_intent")
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            InputModalityTracker.onTouchInput()
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun recordGamepadModalityIfNeeded(event: KeyEvent) {
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount != 0) return
        val isGamepadSource = (event.source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
        if (isDirectionalNavigationKey(event.keyCode) || isGamepadSource) {
            InputModalityTracker.onGamepadInput()
        }
    }

    private fun dispatchKeyDecision(
        event: KeyEvent,
        decision: KeyDispatchDecision,
    ): Boolean =
        when (decision) {
            is KeyDispatchDecision.RemapToDpadCenter -> {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    focusRecoveryEvents.tryEmit(Unit)
                }
                val remapped = KeyDispatchHelper.buildRemappedDpadCenterEvent(event)
                if (!companionRuntime.orchestrator.dispatchExternalMainKeyEvent(remapped)) {
                    super.dispatchKeyEvent(remapped)
                }
                true
            }
            is KeyDispatchDecision.EmitAndConsume -> {
                if (decision.shouldEmit) gamepadActions.tryEmit(decision.action)
                true
            }
            is KeyDispatchDecision.PassThrough ->
                if (companionRuntime.orchestrator.hasActiveExternalMainPresentation()) {
                    companionRuntime.orchestrator.dispatchExternalMainKeyEvent(event) || super.dispatchKeyEvent(event)
                } else {
                    super.dispatchKeyEvent(event)
                }
        }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        recordGamepadModalityIfNeeded(event)
        if (OpeningDialogGate.shared.holdsBack(event.keyCode, event.action, event.repeatCount)) return true
        val forwarded =
            forwardKeyToExternalDisplay(
                snapshot = companionRuntime.sessionBus.state.value,
                event = event,
                orchestrator = companionRuntime.orchestrator,
                maybeRefocus = { maybeRefocusExternalDisplay(repeatCount = event.repeatCount) },
            )
        if (forwarded) return true
        val handledChord =
            dev.odindeck.launcher.ui.input.routeChordOrShellTriggerKey(
                keyCode = event.keyCode,
                action = event.action,
                repeatCount = event.repeatCount,
                thumbstickChordTracker = thumbstickChordTracker,
                bumperChordTracker = bumperChordTracker,
                shellTriggerRouter = shellTriggerRouter,
                isXrAnchorActive = isXrAnchorActive(),
                isMediaPlayerOpen = isMediaPlayerOpen,
                emitAction = gamepadActions::tryEmit,
            )
        if (handledChord || tryHandleMediaPlayerTriggerKey(event)) return true
        if (!directionalRepeatGate.shouldPass(event.keyCode, event.action, event.repeatCount, event.eventTime)) {
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && isDirectionalNavigationKey(event.keyCode)) {
            focusRecoveryEvents.tryEmit(Unit)
        }
        val decision =
            KeyDispatchHelper.decide(
                keyCode = event.keyCode,
                action = event.action,
                repeatCount = event.repeatCount,
                swapNintendoButtons = swapNintendoButtons,
                isCtrlPressed = event.isCtrlPressed,
            )
        emitMediaPlayerFallbackKeyIfNeeded(event, decision)
        return dispatchKeyDecision(event, decision)
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        val snapshot = companionRuntime.sessionBus.state.value
        val isJoystickMove =
            ev.action == MotionEvent.ACTION_MOVE &&
                (ev.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        if (snapshot.isInGameOnExternalDisplay) {
            if ((ev.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK) {
                maybeRefocusExternalDisplay()
                return true
            }
        }
        if (snapshot.isExternalMainActivityShowing) {
            if ((ev.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK) {
                maybeRefocusExternalDisplay()
            }
            if (companionRuntime.orchestrator.dispatchExternalMainMotionEvent(ev)) {
                return true
            }
        }
        if (isMediaPlayerOpen && isJoystickMove) {
            l2TriggerHysteresis.update(ev.getAxisValue(MotionEvent.AXIS_LTRIGGER))?.let { pressed ->
                playerTriggerEvents.tryEmit(PlayerTriggerEvent(PlayerTrigger.L2, isPressed = pressed, isAnalog = true))
            }
            r2TriggerHysteresis.update(ev.getAxisValue(MotionEvent.AXIS_RTRIGGER))?.let { pressed ->
                playerTriggerEvents.tryEmit(PlayerTriggerEvent(PlayerTrigger.R2, isPressed = pressed, isAnalog = true))
            }
        } else if (isJoystickMove) {
            val leftValue = maxOf(ev.getAxisValue(MotionEvent.AXIS_LTRIGGER), ev.getAxisValue(MotionEvent.AXIS_BRAKE))
            val rightValue = maxOf(ev.getAxisValue(MotionEvent.AXIS_RTRIGGER), ev.getAxisValue(MotionEvent.AXIS_GAS))
            shellTriggerRouter.onAnalogTriggers(leftValue, rightValue).forEach { gamepadActions.tryEmit(it) }
        }
        if (isJoystickMove) {
            val deflected =
                isAnalogStickDeflected(
                    axisX = ev.getAxisValue(MotionEvent.AXIS_X),
                    axisY = ev.getAxisValue(MotionEvent.AXIS_Y),
                    hatX = ev.getAxisValue(MotionEvent.AXIS_HAT_X),
                    hatY = ev.getAxisValue(MotionEvent.AXIS_HAT_Y),
                )
            if (analogDeflectionEdgeTracker.onDeflectionSample(deflected)) {
                InputModalityTracker.onGamepadInput()
                focusRecoveryEvents.tryEmit(Unit)
            }
        }
        if (companionRuntime.orchestrator.hasActiveExternalMainPresentation() &&
            companionRuntime.orchestrator.dispatchExternalMainMotionEvent(ev)
        ) {
            return true
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    companion object {
        const val EXTRA_RETURN_TO_COMPANION = "dev.odindeck.launcher.extra.RETURN_TO_COMPANION"
        const val EXTRA_REFOCUS_EXTERNAL_GAME = "dev.odindeck.launcher.extra.REFOCUS_EXTERNAL_GAME"
        const val EXTRA_REFOCUS_MAIN_DISPLAY = "dev.odindeck.launcher.extra.REFOCUS_MAIN_DISPLAY"
        const val EXTRA_OPEN_GPU_DRIVERS = "dev.odindeck.launcher.OPEN_GPU_DRIVERS"
    }
}

internal fun shouldStopCompanionRuntimeOnHostDestroy(
    isChangingConfigurations: Boolean,
    isExternalMainActivityShowing: Boolean,
): Boolean = !isChangingConfigurations && !isExternalMainActivityShowing

internal fun isHostActivityOnExternalDisplay(
    hostDisplayId: Int,
    externalDisplayId: Int?,
): Boolean = externalDisplayId != null && hostDisplayId == externalDisplayId

internal const val EXTERNAL_REFOCUS_COOLDOWN_MS = 500L

internal fun shouldThrottleExternalRefocus(
    nowMs: Long,
    lastRefocusMs: Long,
    repeatCount: Int = 0,
    cooldownMs: Long = EXTERNAL_REFOCUS_COOLDOWN_MS,
): Boolean = repeatCount > 0 || (lastRefocusMs > 0L && (nowMs - lastRefocusMs) in 0 until cooldownMs)

private fun handleMainHomeKeyPress(
    companionRuntime: dev.odindeck.launcher.core.display.CompanionRuntime,
    tracker: dev.odindeck.launcher.core.display.ExternalHomeDoublePressTracker,
    resumeEvents: MutableSharedFlow<Long>,
    gamepadActions: MutableSharedFlow<GamepadAction>,
    source: String,
) {
    val snapshot = companionRuntime.sessionBus.state.value
    if (shouldPreserveExternalSessionOnHomeIntent(snapshot)) {
        companionRuntime.companionAppLauncher.clearActiveCompanionApp(onlyIfOnDisplayId = Display.DEFAULT_DISPLAY)
        tracker.reset()
        return
    }
    if (snapshot.isInGameOnExternalDisplay) {
        val triggered = tracker.onHomePress(SystemClock.elapsedRealtime())
        Log.d("OdinDeckDisplay", "Home key ($source) during external session triggered=$triggered")
        if (triggered) {
            companionRuntime.orchestrator.endExternalDisplaySession(closeExternalApp = true)
            resumeEvents.tryEmit(System.currentTimeMillis())
            gamepadActions.tryEmit(GamepadAction.GO_HOME)
        }
        return
    }
    tracker.reset()
    if (source == "new_intent") {
        gamepadActions.tryEmit(GamepadAction.GO_HOME)
    }
}

private fun forwardKeyToExternalDisplay(
    snapshot: dev.odindeck.launcher.core.display.CompanionDisplayState,
    event: KeyEvent,
    orchestrator: DisplayOrchestrator,
    maybeRefocus: () -> Unit,
): Boolean {
    if (snapshot.isInGameOnExternalDisplay) {
        if (event.action == KeyEvent.ACTION_DOWN) maybeRefocus()
        return true
    }
    if (snapshot.isExternalMainActivityShowing) {
        if (event.action == KeyEvent.ACTION_DOWN) maybeRefocus()
        return orchestrator.dispatchExternalMainKeyEvent(event)
    }
    return false
}

private fun launchIntentSafely(
    activity: ComponentActivity,
    intent: Intent,
) {
    // Game launches carry an internal target-display extra; strip it so emulators never see it.
    val targetDisplayId =
        intent
            .getIntExtra(DisplayOrchestrator.EXTRA_TARGET_DISPLAY_ID, NO_DISPLAY)
            .takeIf { it != NO_DISPLAY }
    intent.removeExtra(DisplayOrchestrator.EXTRA_TARGET_DISPLAY_ID)
    // Never mutate lockscreen/system wallpaper before launching an emulator or Artemis.
    val resolvedDisplayId = targetDisplayId ?: Display.DEFAULT_DISPLAY
    val am = activity.getSystemService(ActivityManager::class.java)
    val allowed =
        resolvedDisplayId == Display.DEFAULT_DISPLAY ||
            am?.isActivityStartAllowedOnDisplay(activity, resolvedDisplayId, intent) == true
    if (allowed) {
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(resolvedDisplayId)
        if (runCatching { activity.startActivity(intent, options.toBundle()) }.isSuccess) return
    }
    runCatching { activity.startActivity(intent) }
}

private fun openDeviceSettings(activity: ComponentActivity) {
    runCatching { activity.startActivity(Intent(Settings.ACTION_SETTINGS)) }
}

private fun openOverlayPermission(activity: ComponentActivity) {
    val intent =
        Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${activity.packageName}"),
        )
    runCatching { activity.startActivity(intent) }.onFailure { openDeviceSettings(activity) }
}

private fun requestHomeRole(
    activity: ComponentActivity,
    roleLauncher: androidx.activity.result.ActivityResultLauncher<Intent>,
) {
    val roleManager = activity.getSystemService(RoleManager::class.java)
    if (roleManager != null &&
        roleManager.isRoleAvailable(RoleManager.ROLE_HOME) &&
        !roleManager.isRoleHeld(RoleManager.ROLE_HOME)
    ) {
        roleLauncher.launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME))
    } else {
        runCatching { activity.startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
    }
}

private const val NO_DISPLAY = -1
