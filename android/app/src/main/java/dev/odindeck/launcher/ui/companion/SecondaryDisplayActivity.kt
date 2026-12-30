package dev.odindeck.launcher.ui.companion

import android.app.Presentation
import android.content.Context
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.KeyEvent
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dagger.hilt.android.AndroidEntryPoint
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.display.CompanionAppLauncher
import dev.odindeck.launcher.core.display.CompanionCommand
import dev.odindeck.launcher.core.display.CompanionDisplayState
import dev.odindeck.launcher.core.display.CompanionMediaInspectorState
import dev.odindeck.launcher.core.display.CompanionMode
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.display.DisplayOrchestrator
import dev.odindeck.launcher.core.media.CompanionMediaController
import dev.odindeck.launcher.core.media.MediaSessionSnapshot
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.data.apps.InstalledAppsRepository
import dev.odindeck.launcher.data.db.OdinDeckDatabase
import dev.odindeck.launcher.data.db.RetroAchievementEntity
import dev.odindeck.launcher.data.telemetry.DeviceTelemetryReader
import dev.odindeck.launcher.data.telemetry.DeviceTelemetrySnapshot
import dev.odindeck.launcher.data.telemetry.RetroArchStatus
import dev.odindeck.launcher.data.telemetry.RetroArchUdpClient
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import dev.odindeck.launcher.ui.components.isCompanionHostingDock
import dev.odindeck.launcher.ui.input.applyImmersiveFullscreen
import dev.odindeck.launcher.ui.input.configureImmersiveEdgeToEdge
import dev.odindeck.launcher.ui.input.installImmersiveInsetsGuard
import dev.odindeck.launcher.ui.theme.OdinDeckTheme
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class SecondaryDisplayActivity : ComponentActivity() {
    @Inject
    lateinit var sessionBus: CompanionSessionBus

    @Inject
    lateinit var displayOrchestrator: DisplayOrchestrator

    @Inject
    lateinit var themePackRepository: ThemePackRepository

    @Inject
    lateinit var database: OdinDeckDatabase

    @Inject
    lateinit var telemetryReader: DeviceTelemetryReader

    @Inject
    lateinit var retroArchUdpClient: RetroArchUdpClient

    @Inject
    lateinit var installedAppsRepository: InstalledAppsRepository

    @Inject
    lateinit var companionAppLauncher: CompanionAppLauncher

    @Inject
    lateinit var mediaController: CompanionMediaController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureImmersiveEdgeToEdge(this)
        // Keep SecondaryDisplayActivity focusable at all times to prevent 5s InputDispatcher
        // "Application does not have a focused window" ANRs on Android 13+ secondary displays.
        window.clearFlags(
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM,
        )
        window.decorView.isFocusable = true
        window.decorView.isFocusableInTouchMode = true
        applyCleanCompanionWindowAttributes(window)
        applyImmersiveFullscreen(window)
        installImmersiveInsetsGuard(window)
        displayOrchestrator.onCompanionActivityAttached(currentDisplayId())

        lifecycleScope.launch {
            sessionBus.state
                .map { it.mode == CompanionMode.IN_GAME }
                .distinctUntilChanged()
                .collect { keepOn ->
                    if (keepOn) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }
        }

        setContent {
            var touchUpEpoch by remember { androidx.compose.runtime.mutableIntStateOf(0) }
            LaunchedEffect(touchUpEpoch) {
                val s = sessionBus.state.value
                if (touchUpEpoch > 0 && (s.isExternalMainActive || s.mode == CompanionMode.IN_GAME)) {
                    delay(150L)
                    if (!companionAppLauncher.isImeVisible()) {
                        companionAppLauncher.refocusActiveMainDisplay()
                    } else {
                        companionAppLauncher.startImeDismissWatcher()
                    }
                }
            }
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .focusProperties { canFocus = false }
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Final)
                                    if (event.changes.any {
                                            it.pressed.not() && it.previousPressed
                                        }
                                    ) {
                                        touchUpEpoch += 1
                                    }
                                }
                            }
                        },
            ) {
                CompanionScreenHost(
                    sessionBus = sessionBus,
                    themePackRepository = themePackRepository,
                    database = database,
                    telemetryReader = telemetryReader,
                    retroArchUdpClient = retroArchUdpClient,
                    installedAppsRepository = installedAppsRepository,
                    mediaController = mediaController,
                    isActivityHost = true,
                    onDisconnectFinish = { finish() },
                )
            }
        }
        window.decorView.post {
            if (!isFinishing && !isDestroyed) applyImmersiveFullscreen(window)
        }
    }

    override fun onResume() {
        super.onResume()
        applyCleanCompanionWindowAttributes(window)
        applyImmersiveFullscreen(window)
        mediaController.refreshSessions()
        companionAppLauncher.clearActiveCompanionAppIfSettled(onlyIfOnDisplayId = currentDisplayId())
    }

    override fun onDestroy() {
        companionAppLauncher.cancelImeDismissWatcher()
        displayOrchestrator.onCompanionActivityDetached(currentDisplayId())
        super.onDestroy()
    }

    private var lastGamepadRefocusMs: Long = 0L

    private fun maybeRefocusMainOnStrayGamepadInput() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastGamepadRefocusMs >= 500L) {
            lastGamepadRefocusMs = now
            companionAppLauncher.refocusActiveMainDisplay()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            maybeRefocusMainOnStrayGamepadInput()
        }
        return false
    }

    override fun dispatchGenericMotionEvent(ev: android.view.MotionEvent): Boolean {
        if ((ev.source and android.view.InputDevice.SOURCE_JOYSTICK) == android.view.InputDevice.SOURCE_JOYSTICK) {
            maybeRefocusMainOnStrayGamepadInput()
        }
        return false
    }

    @Suppress("DEPRECATION")
    private fun currentDisplayId(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display?.displayId ?: Display.DEFAULT_DISPLAY
        } else {
            windowManager.defaultDisplay.displayId
        }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyCleanCompanionWindowAttributes(window)
            applyImmersiveFullscreen(window)
        }
    }
}

class SecondaryDisplayPresentation(
    context: Context,
    display: Display,
    private val sessionBus: CompanionSessionBus,
    private val themePackRepository: ThemePackRepository,
    private val database: OdinDeckDatabase,
    private val telemetryReader: DeviceTelemetryReader,
    private val retroArchUdpClient: RetroArchUdpClient,
    private val installedAppsRepository: InstalledAppsRepository? = null,
    private val mediaController: CompanionMediaController? = null,
) : Presentation(context, display),
    LifecycleOwner,
    SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedStateRegistryController.performRestore(savedInstanceState)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        window?.let { applyCleanCompanionWindowAttributes(it) }
        window?.addFlags(
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM,
        )
        window?.decorView?.apply {
            isFocusable = false
            isFocusableInTouchMode = false
        }
        val composeView =
            ComposeView(context).apply {
                setViewTreeLifecycleOwner(this@SecondaryDisplayPresentation)
                setViewTreeSavedStateRegistryOwner(this@SecondaryDisplayPresentation)
                setContent {
                    val state by sessionBus.state.collectAsStateWithLifecycle()
                    LaunchedEffect(state.mode) {
                        if (state.mode == CompanionMode.IN_GAME) {
                            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        } else {
                            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        }
                    }
                    CompanionScreenHost(
                        sessionBus = sessionBus,
                        themePackRepository = themePackRepository,
                        database = database,
                        telemetryReader = telemetryReader,
                        retroArchUdpClient = retroArchUdpClient,
                        installedAppsRepository = installedAppsRepository,
                        mediaController = mediaController,
                        isActivityHost = false,
                        onDisconnectFinish = { dismiss() },
                    )
                }
            }
        setContentView(composeView)
    }

    private var isDestroyed = false

    override fun onStart() {
        super.onStart()
        if (!isDestroyed) {
            window?.let { applyCleanCompanionWindowAttributes(it) }
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
    }

    override fun onStop() {
        if (!isDestroyed) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        }
        super.onStop()
    }

    override fun dismiss() {
        markDestroyedOnce()
        super.dismiss()
    }

    override fun onDetachedFromWindow() {
        markDestroyedOnce()
        super.onDetachedFromWindow()
    }

    private fun markDestroyedOnce() {
        if (isDestroyed) return
        isDestroyed = true
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.CREATED)) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }
    }
}

internal data class CompanionWindowAppearance(
    val clearDimBehindFlag: Boolean = true,
    val dimAmount: Float = 0f,
    val screenBrightness: Float = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE,
    val colorMode: Int = ActivityInfo.COLOR_MODE_DEFAULT,
    val decorAlpha: Float = 1f,
)

internal fun resolveCleanCompanionWindowAppearance(): CompanionWindowAppearance = CompanionWindowAppearance()

internal fun applyCleanCompanionWindowAttributes(window: Window) {
    val appearance = resolveCleanCompanionWindowAppearance()
    if (appearance.clearDimBehindFlag) {
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
    }
    val params = window.attributes
    params.dimAmount = appearance.dimAmount
    params.screenBrightness = appearance.screenBrightness
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        params.colorMode = appearance.colorMode
    }
    window.attributes = params
    window.decorView.alpha = appearance.decorAlpha
}

internal fun shouldFinishCompanionHost(
    isActivityHost: Boolean,
    state: CompanionDisplayState,
): Boolean =
    if (isActivityHost) {
        state.mode == CompanionMode.DISCONNECTED ||
            state.mode == CompanionMode.YIELDED ||
            state.mode == CompanionMode.BROWSING ||
            (state.mode == CompanionMode.BLACKOUT && state.activeGame == null)
    } else {
        state.mode == CompanionMode.DISCONNECTED ||
            state.mode == CompanionMode.YIELDED ||
            (state.mode == CompanionMode.IN_GAME && state.activeCompanionDisplayId != null)
    }

internal fun resolveCompanionContentAlpha(
    mode: CompanionMode,
    isDimmed: Boolean,
): Float = if (isDimmed && (mode == CompanionMode.BROWSING || mode == CompanionMode.IN_GAME)) 0.45f else 1f

internal fun resolveCompanionTelemetryIntervalMs(
    mode: CompanionMode,
    activeCardLabel: String?,
): Long? =
    when {
        mode != CompanionMode.IN_GAME -> null
        activeCardLabel.equals("Telemetry", ignoreCase = true) -> 1_000L
        activeCardLabel.equals("Artwork", ignoreCase = true) -> 5_000L
        else -> null
    }

@Composable
private fun CompanionTelemetryPollingEffect(
    state: CompanionDisplayState,
    prefs: LauncherPreferences,
    telemetryReader: DeviceTelemetryReader,
    retroArchUdpClient: RetroArchUdpClient,
    onTelemetry: (DeviceTelemetrySnapshot) -> Unit,
    onRetroArchStatus: (RetroArchStatus) -> Unit,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val hasXrBeast = state.xrState?.isConnected == true
    val activeCardLabel =
        if (state.mode == CompanionMode.IN_GAME) {
            val labels = cardLabelsFor(hasXrBeast)
            labels.getOrNull(state.activeCardIndex.coerceIn(0, labels.lastIndex))
        } else {
            null
        }
    LaunchedEffect(
        lifecycleOwner,
        state.mode,
        activeCardLabel,
        state.isRetroArchSession,
        state.retroArchPort,
        prefs.allowRootSaves,
        prefs.allowShizukuSaves,
    ) {
        val intervalMs = resolveCompanionTelemetryIntervalMs(state.mode, activeCardLabel) ?: return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                onTelemetry(telemetryReader.readSnapshot(prefs.allowRootSaves, prefs.allowShizukuSaves))
                if (state.isRetroArchSession) {
                    onRetroArchStatus(retroArchUdpClient.queryStatus(state.retroArchPort))
                }
                delay(intervalMs)
            }
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@Composable
internal fun CompanionScreenHost(
    sessionBus: CompanionSessionBus,
    themePackRepository: ThemePackRepository,
    database: OdinDeckDatabase,
    telemetryReader: DeviceTelemetryReader,
    retroArchUdpClient: RetroArchUdpClient,
    isActivityHost: Boolean,
    onDisconnectFinish: () -> Unit,
    installedAppsRepository: InstalledAppsRepository? = null,
    mediaController: CompanionMediaController? = null,
    modeOverride: CompanionMode? = null,
    onBlackoutNow: (() -> Unit)? = null,
) {
    val busState by sessionBus.state.collectAsStateWithLifecycle()
    val state = if (modeOverride != null) busState.copy(mode = modeOverride) else busState
    val mediaSnapshot = mediaController?.state?.collectAsStateWithLifecycle()?.value ?: MediaSessionSnapshot()
    val prefsFlow = remember(themePackRepository) { themePackRepository.observePreferences() }
    val prefs by prefsFlow.collectAsStateWithLifecycle(initialValue = LauncherPreferences())
    val themePack = remember(prefs, themePackRepository) { themePackRepository.resolveThemePack(prefs) }
    val companionThemePack = remember(themePack) { ThemePackRepository.resolveOledCompanionFallback(themePack) }
    val raFlow =
        remember(database, sessionBus) {
            sessionBus.state
                .map { it.activeGame?.raGameId }
                .flatMapLatest { raId ->
                    if (raId != null) database.retroAchievementDao().observeForGame(raId) else flowOf(emptyList())
                }
        }
    val achievements by raFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    var telemetry by remember { mutableStateOf(DeviceTelemetrySnapshot()) }
    var retroArchStatus by remember { mutableStateOf(RetroArchStatus()) }
    var isAppDrawerOpen by remember { mutableStateOf(false) }
    var installedApps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }

    LaunchedEffect(installedAppsRepository, isAppDrawerOpen) {
        val repo = installedAppsRepository ?: return@LaunchedEffect
        installedApps = repo.loadLaunchableApps()
    }

    LaunchedEffect(state.mode) {
        if (state.mode == CompanionMode.BLACKOUT || state.mode == CompanionMode.DISCONNECTED) {
            isAppDrawerOpen = false
        }
    }

    LaunchedEffect(state.mode, state.activeCompanionDisplayId, state.activeGame) {
        if (shouldFinishCompanionHost(isActivityHost, state)) {
            onDisconnectFinish()
        }
    }

    CompanionTelemetryPollingEffect(
        state = state,
        prefs = prefs,
        telemetryReader = telemetryReader,
        retroArchUdpClient = retroArchUdpClient,
        onTelemetry = { telemetry = it },
        onRetroArchStatus = { retroArchStatus = it },
    )

    val focusedGame by sessionBus.focusedGame.collectAsStateWithLifecycle()
    val activeConsoleSlug = state.activeGame?.platformSlug ?: focusedGame?.platformSlug
    OdinDeckTheme(themePack = companionThemePack, activeConsoleSlug = activeConsoleSlug) {
        val dispatchCommand: (CompanionCommand) -> Unit = { cmd ->
            if (cmd == CompanionCommand.ToggleBlackout && onBlackoutNow != null) {
                onBlackoutNow()
            } else {
                sessionBus.dispatchCommand(cmd)
            }
        }
        CompanionRootScreen(
            state = state,
            telemetry = telemetry,
            retroArchStatus = retroArchStatus,
            achievements = achievements,
            focusedGameFlow = sessionBus.focusedGame,
            focusedMediaFlow = sessionBus.focusedMedia,
            isAppDrawerOpen = isAppDrawerOpen,
            installedApps = installedApps,
            recentAppPackages = prefs.recentCompanionAppPackages,
            mediaSnapshot = mediaSnapshot,
            mediaController = mediaController,
            onPageChanged = sessionBus::updateActiveCardIndex,
            onCommand = dispatchCommand,
            onOpenAppDrawer = { isAppDrawerOpen = true },
            onDismissAppDrawer = { isAppDrawerOpen = false },
            onLaunchCompanionApp = { pkg ->
                isAppDrawerOpen = false
                dispatchCommand(CompanionCommand.LaunchCompanionApp(pkg))
            },
        )
    }
}

@Composable
internal fun CompanionRootScreen(
    state: CompanionDisplayState,
    telemetry: DeviceTelemetrySnapshot,
    retroArchStatus: RetroArchStatus,
    achievements: List<RetroAchievementEntity>,
    onPageChanged: (Int) -> Unit,
    onCommand: (CompanionCommand) -> Unit,
    focusedGameFlow: StateFlow<GameItem?>? = null,
    focusedMediaFlow: StateFlow<CompanionMediaInspectorState?>? = null,
    isAppDrawerOpen: Boolean = false,
    installedApps: List<InstalledAppItem> = emptyList(),
    recentAppPackages: List<String> = emptyList(),
    mediaSnapshot: MediaSessionSnapshot = MediaSessionSnapshot(),
    mediaController: CompanionMediaController? = null,
    onOpenAppDrawer: () -> Unit = {},
    onDismissAppDrawer: () -> Unit = {},
    onLaunchCompanionApp: (String) -> Unit = {},
) {
    val contentAlpha = resolveCompanionContentAlpha(state.mode, state.isDimmed)
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .displayCutoutPadding()
                .focusProperties {
                    canFocus = false
                    onEnter = { cancelFocusChange() }
                }.focusGroup(),
    ) {
        when (state.mode) {
            CompanionMode.BLACKOUT, CompanionMode.DISCONNECTED ->
                CompanionBlackoutSurface(onTapToWake = { onCommand(CompanionCommand.ToggleBlackout) })
            CompanionMode.YIELDED -> Unit
            CompanionMode.BROWSING -> {
                val focusedGame = focusedGameFlow?.collectAsStateWithLifecycle()?.value
                val focusedMedia = focusedMediaFlow?.collectAsStateWithLifecycle()?.value
                Column(modifier = Modifier.fillMaxSize().alpha(contentAlpha)) {
                    CompanionBrowsingHost(
                        state = state,
                        focusedGame = focusedGame,
                        focusedMedia = focusedMedia,
                        onCommand = onCommand,
                        onOpenAppDrawer = onOpenAppDrawer,
                        mediaSnapshot = mediaSnapshot,
                        mediaController = mediaController,
                        installedApps = installedApps,
                        modifier = Modifier.weight(1f),
                    )
                    CompanionFloatingDock(
                        isHostingDock = isCompanionHostingDock(state),
                        onCommand = onCommand,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
            }
            CompanionMode.IN_GAME ->
                Box(modifier = Modifier.fillMaxSize().alpha(contentAlpha)) {
                    CompanionInGameDeck(
                        state = state,
                        telemetry = telemetry,
                        retroArchStatus = retroArchStatus,
                        achievements = achievements,
                        onPageChanged = onPageChanged,
                        onCommand = onCommand,
                        onOpenAppDrawer = onOpenAppDrawer,
                        mediaSnapshot = mediaSnapshot,
                        mediaController = mediaController,
                        installedApps = installedApps,
                    )
                }
        }
        CompanionAppDrawerSheet(
            isOpen = isAppDrawerOpen,
            apps = installedApps,
            recentAppPackages = recentAppPackages,
            onDismiss = onDismissAppDrawer,
            onLaunchApp = { app -> onLaunchCompanionApp(app.packageName) },
        )
    }
}

@Composable
internal fun CompanionBlackoutSurface(onTapToWake: () -> Unit) {
    Surface(
        color = Color.Black,
        modifier =
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { onTapToWake() } },
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Text(
                text = stringResource(R.string.ui_tap_to_wake_companion),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.15f),
                modifier = Modifier.padding(bottom = 16.dp),
            )
        }
    }
}

@Composable
private fun CompanionFloatingDock(
    isHostingDock: Boolean,
    onCommand: (CompanionCommand) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dockCtx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(dockCtx) {
        dev.odindeck.launcher.core.config.FloatingDockPrefsStore
            .ensureLoaded(dockCtx)
    }
    val companionDockEnabled by
        dev.odindeck.launcher.core.config.FloatingDockPrefsStore
            .enabled
            .collectAsStateWithLifecycle()
    dev.odindeck.launcher.ui.components.FloatingBottomDock(
        visible = isHostingDock && companionDockEnabled,
        activeDrawer = null,
        onSelectDrawer = { drawer ->
            onCommand(CompanionCommand.OpenDockDrawer(drawer.name))
        },
        modifier = modifier,
    )
}
