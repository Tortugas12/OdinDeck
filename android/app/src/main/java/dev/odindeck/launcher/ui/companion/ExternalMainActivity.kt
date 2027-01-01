package dev.odindeck.launcher.ui.companion

import android.app.ActivityManager
import android.app.ActivityOptions
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Display
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.AbstractComposeView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import dev.odindeck.launcher.core.display.CompanionDisplayState
import dev.odindeck.launcher.core.display.CompanionRuntime
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.display.DisplayOrchestrator
import dev.odindeck.launcher.core.display.EXTRA_EXIT_STOP_SURFACE
import dev.odindeck.launcher.core.display.isValidExternalHostedDisplayId
import dev.odindeck.launcher.core.display.onExternalMainActivityAttached
import dev.odindeck.launcher.core.display.onExternalMainActivityDetached
import dev.odindeck.launcher.core.model.PlatformCanonicalizer
import dev.odindeck.launcher.core.storage.DocumentPickerDiagnostics
import dev.odindeck.launcher.core.storage.DocumentPickerGuard
import dev.odindeck.launcher.core.storage.SafDirectoryHelper
import dev.odindeck.launcher.core.storage.launchDocumentPickerSafely
import dev.odindeck.launcher.data.db.PlatformDao
import dev.odindeck.launcher.data.theme.ThemePackRepository
import dev.odindeck.launcher.ui.LauncherViewModel
import dev.odindeck.launcher.ui.OdinDeckAppHost
import dev.odindeck.launcher.ui.SettingsViewModel
import dev.odindeck.launcher.ui.bindCommandHost
import dev.odindeck.launcher.ui.input.AnalogDeflectionEdgeTracker
import dev.odindeck.launcher.ui.input.DirectionalRepeatGate
import dev.odindeck.launcher.ui.input.DualButtonChordTracker
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.input.GamepadTriggerRouter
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
import dev.odindeck.launcher.ui.streaming.StreamingServicesViewModel
import dev.odindeck.launcher.ui.systems.SystemIconCatalog
import dev.odindeck.plugin.Xr3DofMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

internal fun shouldFinishExternalMainActivity(
    state: CompanionDisplayState,
    hostedDisplayId: Int,
    autoRouteEnabled: Boolean,
    allowWhileInGame: Boolean = false,
): Boolean =
    !autoRouteEnabled ||
        (!allowWhileInGame && (state.activeGame != null || state.activeExternalAppPackage != null)) ||
        state.activeExternalDisplayId == null ||
        state.activeExternalDisplayId != hostedDisplayId ||
        !state.isGlassesWornDebounced

/**
 * Independent Activity hosting the full OdinDeck launcher on an external display
 * (VITURE Beast XR glasses or USB-C/HDMI monitor) so companion apps can run freely on
 * Display #0 without pausing or dismissing OdinDeck.
 */
@AndroidEntryPoint
class ExternalMainActivity : ComponentActivity() {
    @Inject
    lateinit var themePackRepository: ThemePackRepository

    @Inject
    lateinit var safHelper: SafDirectoryHelper

    @Inject
    lateinit var platformDao: PlatformDao

    @Inject
    lateinit var companionRuntime: CompanionRuntime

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
    private var swapNintendoButtons: Boolean = false
    private var autoRouteEnabled: Boolean = true
    private var hostedDisplayId: Int = Display.DEFAULT_DISPLAY
    private var didAttachToExternalDisplay: Boolean = false
    private var isExitStopSurface: Boolean = false
    private var pendingSystemIconTarget: Pair<String, String>? = null

    private val documentPickerGuard = DocumentPickerGuard()

    private fun recordPickerResult(
        tag: String,
        hasUri: Boolean,
    ) {
        val delta = documentPickerGuard.onResult(tag)
        DocumentPickerDiagnostics.logBreadcrumb(
            event = "result",
            pickerTag = tag,
            displayId = hostedDisplayId,
            lifecycleState = lifecycle.currentState,
            deltaMs = delta,
            extra = "hasUri=$hasUri",
        )
    }

    private fun launchSafPicker(
        tag: String,
        launch: () -> Unit,
    ) {
        launchDocumentPickerSafely(
            lifecycleOwner = this,
            guard = documentPickerGuard,
            pickerTag = tag,
            displayId = hostedDisplayId,
            onUnavailable = {
                launcherViewModel.postBanner(
                    getString(dev.odindeck.launcher.R.string.picker_error_unavailable),
                    isError = true,
                )
            },
            launchAction = launch,
        )
    }

    private val pickRomFolderLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            recordPickerResult("ext_rom_folder", uri != null)
            if (uri != null) {
                persistFolderChoice(uri, isRom = true)
            } else {
                launcherViewModel.onRomFolderPicked(chosen = false)
            }
        }

    private val pickBiosFolderLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            recordPickerResult("ext_bios_folder", uri != null)
            if (uri != null) persistFolderChoice(uri, isRom = false)
        }

    private val pickThemesFolderLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            recordPickerResult("ext_themes_folder", uri != null)
            if (uri != null) {
                safHelper.persistTreePermission(uri)
                lifecycleScope.launch {
                    themePackRepository.updatePreferences { it.copy(themesTreeUri = uri.toString()) }
                }
            }
        }

    private val pickDriversFolderLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            recordPickerResult("ext_drivers_folder", uri != null)
            if (uri != null) {
                safHelper.persistTreePermission(uri)
                settingsViewModel.updatePreferences {
                    it.copy(gpuDriverSafTreeUri = uri.toString())
                }
            }
        }

    private val pickSystemIconLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            recordPickerResult("ext_system_icon", uri != null)
            val target = pendingSystemIconTarget ?: return@registerForActivityResult
            pendingSystemIconTarget = null
            if (uri != null) saveCustomSystemIcon(target, uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isExitStopSurface = intent?.getBooleanExtra(EXTRA_EXIT_STOP_SURFACE, false) == true
        hostedDisplayId = currentDisplayId()
        val expectedExternalId = companionRuntime.sessionBus.state.value.activeExternalDisplayId
        if (!isValidExternalHostedDisplayId(hostedDisplayId, expectedExternalId)) {
            finishAndRemoveTask()
            return
        }
        didAttachToExternalDisplay = true
        window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
        configureImmersiveEdgeToEdge(this)
        applyImmersiveFullscreen(window)
        installImmersiveInsetsGuard(window)
        launcherViewModel.bindCommandHost(CompanionSessionBus.COMMAND_HOST_EXTERNAL)
        companionRuntime.sessionBus.claimCommandHost(CompanionSessionBus.COMMAND_HOST_EXTERNAL)
        companionRuntime.orchestrator.onExternalMainActivityAttached(hostedDisplayId, this)
        observeSessionFinishGuards()

        val sessionBus = companionRuntime.sessionBus
        val initialSbsSlice =
            sessionBus.state.value.let {
                Triple(it.isSession3dSbsActive, it.isExternalDisplaySbsWide, it.xrSbsUiDepthStep)
            }

        setContent {
            val sbsSlice by
                remember(sessionBus) {
                    sessionBus.state
                        .map { Triple(it.isSession3dSbsActive, it.isExternalDisplaySbsWide, it.xrSbsUiDepthStep) }
                        .distinctUntilChanged()
                }.collectAsStateWithLifecycle(initialValue = initialSbsSlice)
            val (is3dSbsActive, isExternalDisplaySbsWide, xrSbsUiDepthStep) = sbsSlice
            SbsStereoViewport(
                active =
                    resolveSbsViewportActive(
                        is3dSbsActive = is3dSbsActive,
                        isExternalDisplaySbsWide = isExternalDisplaySbsWide,
                    ),
                depthStep = xrSbsUiDepthStep,
            ) {
                CompositionLocalProvider(
                    LocalPlayerKeyFallbackEvents provides playerKeyFallbackEvents,
                    LocalPlayerTriggerEvents provides playerTriggerEvents,
                    LocalSetMediaPlayerActive provides ::setMediaPlayerActive,
                ) {
                    TransientImeWindow(window) {
                        OdinDeckAppHost(
                            gamepadActions = gamepadActions,
                            resumeEvents = resumeEvents,
                            focusRecoveryEvents = focusRecoveryEvents,
                            onLaunchIntent = ::launchExternalIntentSafely,
                            onRequestHomeRole = { runCatching { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) } },
                            onOpenDeviceSettings = { runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) } },
                            onOpenOverlayPermissionSettings = {
                                val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                                runCatching { startActivity(intent) }
                            },
                            onPickRomFolder = { launchSafPicker("ext_rom_folder") { pickRomFolderLauncher.launch(null) } },
                            onPickBiosFolder = { launchSafPicker("ext_bios_folder") { pickBiosFolderLauncher.launch(null) } },
                            onPickThemesFolder = { launchSafPicker("ext_themes_folder") { pickThemesFolderLauncher.launch(null) } },
                            onPickDriversFolder = { launchSafPicker("ext_drivers_folder") { pickDriversFolderLauncher.launch(null) } },
                            onPickSystemIcon = { platformId, slug ->
                                launchSafPicker("ext_system_icon") {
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
            }
        }
        window.decorView.post {
            if (!isFinishing && !isDestroyed) applyImmersiveFullscreen(window)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val currentId = currentDisplayId()
        val expectedExternalId = companionRuntime.sessionBus.state.value.activeExternalDisplayId
        if (!isValidExternalHostedDisplayId(currentId, expectedExternalId)) {
            finishSafely()
        }
    }

    override fun onResume() {
        super.onResume()
        if (documentPickerGuard.onHostResumed()) {
            DocumentPickerDiagnostics.logBreadcrumb(
                event = "resume_reset",
                pickerTag = "ext_activity",
                displayId = hostedDisplayId,
                lifecycleState = lifecycle.currentState,
                deltaMs = documentPickerGuard.elapsedSinceLastEventMs(),
            )
        }
        applyImmersiveFullscreen(window)
        companionRuntime.sessionBus.claimCommandHost(CompanionSessionBus.COMMAND_HOST_EXTERNAL)
        resumeEvents.tryEmit(System.currentTimeMillis())
        focusRecoveryEvents.tryEmit(Unit)
    }

    override fun onPause() {
        resetInputTrackers()
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveFullscreen(window)
            focusRecoveryEvents.tryEmit(Unit)
        } else {
            resetInputTrackers()
        }
    }

    override fun finishAndRemoveTask() {
        letGoOfWindowFocus()
        super.finishAndRemoveTask()
    }

    /**
     * Android keeps the last window that had the keyboard's attention on each display. When the display
     * is unplugged, that window has to lose focus before it closes, or it stays in memory.
     */
    private fun letGoOfWindowFocus() {
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
    }

    override fun onDestroy() {
        pendingSystemIconTarget = null
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (didAttachToExternalDisplay) {
            companionRuntime.sessionBus.releaseCommandHost(CompanionSessionBus.COMMAND_HOST_EXTERNAL)
            companionRuntime.orchestrator.onExternalMainActivityDetached(hostedDisplayId, this)
        }
        findViewById<ViewGroup>(android.R.id.content)?.let { contentRoot ->
            for (i in 0 until contentRoot.childCount) {
                (contentRoot.getChildAt(i) as? AbstractComposeView)?.disposeComposition()
            }
            contentRoot.removeAllViews()
        }
        super.onDestroy()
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

    private fun tryHandleChordOrShellTriggerKey(event: KeyEvent): Boolean =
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

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (OpeningDialogGate.shared.holdsBack(event.keyCode, event.action, event.repeatCount)) return true
        if (tryHandleChordOrShellTriggerKey(event)) return true
        if (tryHandleMediaPlayerTriggerKey(event)) return true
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
        return when (decision) {
            is KeyDispatchDecision.RemapToDpadCenter -> {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    focusRecoveryEvents.tryEmit(Unit)
                }
                super.dispatchKeyEvent(KeyDispatchHelper.buildRemappedDpadCenterEvent(event))
                true
            }
            is KeyDispatchDecision.EmitAndConsume -> {
                if (decision.shouldEmit) gamepadActions.tryEmit(decision.action)
                true
            }
            is KeyDispatchDecision.PassThrough -> super.dispatchKeyEvent(event)
        }
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        val isJoystickMove =
            ev.action == MotionEvent.ACTION_MOVE &&
                (ev.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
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
                focusRecoveryEvents.tryEmit(Unit)
            }
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    private fun observeSessionFinishGuards() {
        lifecycleScope.launch {
            themePackRepository.observePreferences().collect { prefs ->
                swapNintendoButtons = prefs.swapNintendoButtons
                autoRouteEnabled = prefs.externalDisplayAutoRoute
                if (
                    shouldFinishExternalMainActivity(
                        companionRuntime.sessionBus.state.value,
                        hostedDisplayId,
                        autoRouteEnabled,
                        allowWhileInGame = isExitStopSurface,
                    )
                ) {
                    finishSafely()
                }
            }
        }
        lifecycleScope.launch {
            companionRuntime.sessionBus.state.collect { state ->
                if (state.activeGame == null && state.activeExternalAppPackage == null) {
                    isExitStopSurface = false
                }
                if (state.isInGameOnExternalDisplay) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                if (
                    shouldFinishExternalMainActivity(
                        state,
                        hostedDisplayId,
                        autoRouteEnabled,
                        allowWhileInGame = isExitStopSurface,
                    )
                ) {
                    finishSafely()
                }
            }
        }
    }

    private fun launchExternalIntentSafely(intent: Intent) {
        val targetDisplayId =
            intent
                .getIntExtra(DisplayOrchestrator.EXTRA_TARGET_DISPLAY_ID, -1)
                .takeIf { it >= 0 } ?: currentDisplayId()
        intent.removeExtra(DisplayOrchestrator.EXTRA_TARGET_DISPLAY_ID)
        val allowed =
            getSystemService(ActivityManager::class.java)
                ?.isActivityStartAllowedOnDisplay(this, targetDisplayId, intent) == true
        if (allowed) {
            val options = ActivityOptions.makeBasic().setLaunchDisplayId(targetDisplayId)
            if (runCatching { startActivity(intent, options.toBundle()) }.isSuccess) return
        }
        runCatching { startActivity(intent) }
    }

    private fun persistFolderChoice(
        uri: Uri,
        isRom: Boolean,
    ) {
        safHelper.persistTreePermission(uri)
        val displayName = safHelper.resolveTreeDisplayName(uri)
        lifecycleScope.launch {
            themePackRepository.updatePreferences {
                if (isRom) {
                    it.copy(baseRomTreeUri = uri.toString(), baseRomDisplayName = displayName)
                } else {
                    it.copy(baseBiosTreeUri = uri.toString(), baseBiosDisplayName = displayName)
                }
            }
            if (isRom) launcherViewModel.onRomFolderPicked(chosen = true)
        }
    }

    private fun saveCustomSystemIcon(
        target: Pair<String, String>,
        uri: Uri,
    ) {
        val (platformId, slug) = target
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching {
                contentResolver.openInputStream(uri)?.use { stream ->
                    val targetSlug = PlatformCanonicalizer.canonicalSlug(slug)
                    val saved = SystemIconCatalog.saveCustomIconStream(filesDir, targetSlug, stream)
                    val matchingIds =
                        platformDao
                            .getAll()
                            .filter { PlatformCanonicalizer.canonicalSlug(it.fsSlug.ifBlank { it.slug }) == targetSlug }
                            .map { it.id }
                    if (matchingIds.isNotEmpty()) {
                        platformDao.updateCustomIconForIds(matchingIds, saved.absolutePath)
                    } else {
                        platformDao.updateCustomIcon(platformId, saved.absolutePath)
                    }
                }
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

    private fun finishSafely() {
        if (!isFinishing && !isDestroyed) finishAndRemoveTask()
    }
}
