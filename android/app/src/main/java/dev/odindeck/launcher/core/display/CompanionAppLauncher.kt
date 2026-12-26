package dev.odindeck.launcher.core.display

import android.app.Activity
import android.app.ActivityManager
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.inputmethod.InputMethodManager
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.MainActivity
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.data.apps.AppCategory
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.data.apps.InstalledAppsRepository
import dev.odindeck.launcher.data.theme.ThemePackRepository
import dev.odindeck.launcher.ui.companion.ExternalMainActivity
import dev.odindeck.launcher.ui.companion.SecondaryDisplayActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "CompanionAppLauncher"
internal val POST_LAUNCH_REFOCUS_STEP_DELAYS_MS: List<Long> = listOf(700L, 800L)
internal const val OUTSIDE_TOUCH_REFOCUS_DEBOUNCE_MS = 350L
internal const val RESUME_REFOCUS_FOLLOWUP_DELAY_MS = 200L
internal const val IME_POLL_INTERVAL_MS = 250L
internal const val IME_WATCH_MAX_DURATION_MS = 120_000L
internal const val COMPANION_LAUNCH_RESUME_GRACE_MS = 1_000L
internal const val COMPANION_PRESENTATION_DISMISS_SETTLE_MS = 120L
private const val DEFAULT_EXTERNAL_WIDTH_PX = 1920
private const val DEFAULT_EXTERNAL_HEIGHT_PX = 1080
private const val MAX_RECENT_COMPANION_APPS = 4

internal fun shouldRefocusExternalGameOnHostResume(state: CompanionDisplayState): Boolean =
    state.isInGameOnExternalDisplay && !state.activeEmulatorPackage.isNullOrBlank()

internal fun shouldRefocusExternalDisplayOnHostResume(state: CompanionDisplayState): Boolean =
    shouldRefocusExternalGameOnHostResume(state) || state.isExternalMainActivityShowing

internal fun shouldFallbackToActivityRefocus(focusedViaRoot: Boolean): Boolean = !focusedViaRoot

internal fun resolveRefocusTargetDisplayId(state: CompanionDisplayState): Int? =
    when {
        state.isInGameOnExternalDisplay -> state.activeExternalDisplayId
        state.isExternalMainActivityShowing && state.activeExternalDisplayId != null -> state.activeExternalDisplayId
        state.activeCompanionDisplayId != null -> Display.DEFAULT_DISPLAY
        else -> null
    }

internal fun buildRootDisplayFocusCommand(
    displayId: Int,
    widthPx: Int = DEFAULT_EXTERNAL_WIDTH_PX,
    heightPx: Int = DEFAULT_EXTERNAL_HEIGHT_PX,
): String? {
    if (displayId < 0) return null
    val centerX = (widthPx / 2).coerceAtLeast(1)
    val bottomY = (heightPx - 1).coerceAtLeast(1)
    return "input -d $displayId motionevent DOWN $centerX $bottomY && " +
        "input -d $displayId motionevent CANCEL $centerX $bottomY"
}

internal const val COMPANION_APP_LAUNCH_FLAGS: Int =
    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED

internal fun applyCompanionLaunchFlags(intent: Intent): Intent =
    intent.apply {
        addFlags(COMPANION_APP_LAUNCH_FLAGS)
    }

internal fun shouldClearActiveCompanionAppOnResume(
    elapsedSinceLaunchMs: Long,
    graceMs: Long = COMPANION_LAUNCH_RESUME_GRACE_MS,
): Boolean = elapsedSinceLaunchMs < 0L || elapsedSinceLaunchMs >= graceMs

internal fun resolveLaunchDisplayContext(
    hostActivity: Activity?,
    fallbackContext: Context,
): Context = hostActivity?.takeIf { !it.isFinishing && !it.isDestroyed } ?: fallbackContext

internal fun resolveCompanionTargetDisplayId(state: CompanionDisplayState): Int? =
    when {
        state.activeCompanionDisplayId != null -> state.activeCompanionDisplayId
        state.isHandheldExternalOverlayActive -> Display.DEFAULT_DISPLAY
        else -> null
    }

internal fun sortCompanionApps(
    apps: List<InstalledAppItem>,
    category: AppCategory?,
): List<InstalledAppItem> =
    InstalledAppsRepository
        .filterApps(apps, category, includeHidden = false)
        .sortedWith(compareByDescending<InstalledAppItem> { it.isPinned }.thenBy { it.label.lowercase() })

internal fun recordRecentCompanionApp(
    current: List<String>,
    packageName: String,
    maxSize: Int = MAX_RECENT_COMPANION_APPS,
): List<String> {
    val trimmed = packageName.trim()
    if (trimmed.isBlank()) return current.take(maxSize)
    return (listOf(trimmed) + current.filterNot { it == trimmed }).take(maxSize)
}

internal fun resolveRecentCompanionApps(
    apps: List<InstalledAppItem>,
    recentPackages: List<String>,
    limit: Int = MAX_RECENT_COMPANION_APPS,
): List<InstalledAppItem> {
    val byPackage = apps.filterNot { it.isHidden }.associateBy { it.packageName }
    return recentPackages.mapNotNull { byPackage[it] }.take(limit)
}

internal fun shouldPreserveExternalGameOnHomeIntent(state: CompanionDisplayState): Boolean =
    state.isInGameOnExternalDisplay && state.activeCompanionAppPackage != null

internal fun shouldPreserveExternalSessionOnHomeIntent(state: CompanionDisplayState): Boolean =
    (state.isInGameOnExternalDisplay || state.isExternalMainActivityShowing) &&
        state.activeCompanionAppPackage != null

internal fun parseImeShownFromDumpsys(output: String): Boolean =
    output.contains("mInputShown=true") || output.contains("isInputViewShown=true")

/**
 * Tracks IME visibility transitions and fires exactly once on the `true -> false` edge.
 */
internal class ImeCloseEdgeDetector(
    initialVisible: Boolean = true,
) {
    private var wasVisible: Boolean = initialVisible

    fun onSample(isVisible: Boolean): Boolean {
        val closedEdge = wasVisible && !isVisible
        wasVisible = isVisible
        return closedEdge
    }
}

internal fun shouldRefocusOnImePollResult(
    detector: ImeCloseEdgeDetector,
    sample: Result<Boolean>,
): Boolean {
    val visible = sample.getOrNull() ?: return false
    return detector.onSample(visible)
}

@Singleton
class CompanionAppLauncher
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val appsRepository: InstalledAppsRepository,
        private val themePackRepository: ThemePackRepository,
        private val sessionBus: CompanionSessionBus,
        private val displayOrchestrator: DisplayOrchestrator,
        private val overlayController: CompanionReturnOverlayController,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private var refocusJob: Job? = null
        private var outsideTouchRefocusJob: Job? = null
        private var imeDismissWatcherJob: Job? = null

        @Volatile
        private var lastCompanionLaunchElapsedMs: Long = 0L

        fun launchOnCompanionDisplay(
            packageName: String,
            appLabel: String = packageName,
        ): Boolean {
            outsideTouchRefocusJob?.cancel()
            outsideTouchRefocusJob = null
            cancelImeDismissWatcher()

            val snapshot = sessionBus.state.value
            val targetDisplayId = resolveCompanionTargetDisplayId(snapshot) ?: return false
            val launchIntent =
                appsRepository.buildLaunchIntent(packageName)?.let(::applyCompanionLaunchFlags) ?: return false
            val am = context.getSystemService(ActivityManager::class.java)
            val allowed = am?.isActivityStartAllowedOnDisplay(context, targetDisplayId, launchIntent) == true
            if (!allowed) return false

            val dismissedPresentation =
                if (snapshot.activeCompanionDisplayId == targetDisplayId && snapshot.mode == CompanionMode.BROWSING) {
                    displayOrchestrator.suspendPresentationForCompanionApp()
                } else {
                    false
                }

            val launchContext = resolveLaunchDisplayContext(displayOrchestrator.activeHostActivity, context)
            val options = ActivityOptions.makeBasic().setLaunchDisplayId(targetDisplayId)
            val startAction = {
                runCatchingCancellable { launchContext.startActivity(launchIntent, options.toBundle()) }
                    .onFailure { err -> Log.w(TAG, "launchOnCompanionDisplay failed displayId=$targetDisplayId", err) }
                    .isSuccess
            }
            if (!dismissedPresentation) {
                val started = startAction()
                if (!started) {
                    displayOrchestrator.resumeFromCompanionApp()
                    return false
                }
            }

            lastCompanionLaunchElapsedMs = SystemClock.elapsedRealtime()
            sessionBus.updateState { current ->
                current.copy(
                    activeCompanionAppPackage = packageName,
                    activeCompanionAppDisplayId = targetDisplayId,
                )
            }

            if (dismissedPresentation) {
                scope.launch {
                    delay(COMPANION_PRESENTATION_DISMISS_SETTLE_MS)
                    if (sessionBus.state.value.activeCompanionAppPackage != packageName) return@launch
                    val started = startAction()
                    if (!started) {
                        clearActiveCompanionApp(onlyIfOnDisplayId = targetDisplayId)
                    }
                }
            }

            scope.launch {
                themePackRepository.updatePreferences { prefs ->
                    prefs.copy(recentCompanionAppPackages = recordRecentCompanionApp(prefs.recentCompanionAppPackages, packageName))
                }
                val prefs = themePackRepository.observePreferences().first()
                val current = sessionBus.state.value
                val canRefocus = resolveRefocusTargetDisplayId(current) != null
                overlayController.show(
                    targetDisplayId = targetDisplayId,
                    appLabel = appLabel,
                    pillEnabled = prefs.companionReturnPillEnabled,
                    canRefocusMainDisplay = canRefocus,
                    refocusActionLabel = if (current.isInGameOnExternalDisplay) "Refocus Game" else "Refocus Launcher",
                    onReturnToCompanion = { returnToCompanionDeck() },
                    onRefocusMainDisplay = { refocusActiveMainDisplay() },
                    onOutsideTouch = {
                        scope.launch {
                            val livePrefs = themePackRepository.observePreferences().first()
                            if (livePrefs.companionAutoRefocusGame &&
                                resolveRefocusTargetDisplayId(sessionBus.state.value) != null
                            ) {
                                scheduleDebouncedOutsideTouchRefocus(
                                    expectedCompanionPackage = packageName,
                                    delayMs = livePrefs.companionAutoRefocusDelayMs.toLong(),
                                )
                            }
                        }
                    },
                )
                if (canRefocus) {
                    schedulePostLaunchRefocus(expectedCompanionPackage = packageName)
                }
            }
            return true
        }

        private fun schedulePostLaunchRefocus(expectedCompanionPackage: String) {
            refocusJob?.cancel()
            refocusJob =
                scope.launch {
                    for (stepDelayMs in POST_LAUNCH_REFOCUS_STEP_DELAYS_MS) {
                        delay(stepDelayMs)
                        val current = sessionBus.state.value
                        if (resolveRefocusTargetDisplayId(current) == null ||
                            current.activeCompanionAppPackage != expectedCompanionPackage
                        ) {
                            return@launch
                        }
                        refocusActiveMainDisplay()
                    }
                }
        }

        private fun scheduleDebouncedOutsideTouchRefocus(
            expectedCompanionPackage: String,
            delayMs: Long = OUTSIDE_TOUCH_REFOCUS_DEBOUNCE_MS,
        ) {
            outsideTouchRefocusJob?.cancel()
            outsideTouchRefocusJob =
                scope.launch {
                    delay(delayMs)
                    val current = sessionBus.state.value
                    if (resolveRefocusTargetDisplayId(current) != null &&
                        current.activeCompanionAppPackage == expectedCompanionPackage
                    ) {
                        if (!isImeVisible()) {
                            refocusActiveMainDisplay()
                        } else {
                            startImeDismissWatcher(expectedCompanionPackage = expectedCompanionPackage)
                        }
                    }
                }
        }

        fun onHostResumedDuringExternalSession() {
            if (!shouldRefocusExternalDisplayOnHostResume(sessionBus.state.value)) return
            refocusActiveMainDisplay()
            refocusJob?.cancel()
            refocusJob =
                scope.launch {
                    delay(RESUME_REFOCUS_FOLLOWUP_DELAY_MS)
                    if (shouldRefocusExternalDisplayOnHostResume(sessionBus.state.value)) {
                        refocusActiveMainDisplay()
                    }
                }
        }

        fun onHostResumedDuringExternalGame() = onHostResumedDuringExternalSession()

        fun returnToCompanionDeck() {
            val snapshot = sessionBus.state.value
            val targetDisplayId = snapshot.activeCompanionAppDisplayId ?: resolveCompanionTargetDisplayId(snapshot)
            clearActiveCompanionApp()
            if (targetDisplayId == null) return
            if (targetDisplayId == Display.DEFAULT_DISPLAY) {
                val intent =
                    Intent(context, MainActivity::class.java).apply {
                        putExtra(MainActivity.EXTRA_RETURN_TO_COMPANION, true)
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
                        )
                    }
                runCatchingCancellable { context.startActivity(intent) }
                    .onFailure { err -> Log.w(TAG, "returnToCompanionDeck default launch failed", err) }
            } else {
                displayOrchestrator.resumeFromCompanionApp()
                if (snapshot.mode == CompanionMode.IN_GAME) {
                    val intent =
                        Intent(context, SecondaryDisplayActivity::class.java).apply {
                            addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
                            )
                        }
                    val options = ActivityOptions.makeBasic().setLaunchDisplayId(targetDisplayId)
                    runCatchingCancellable { context.startActivity(intent, options.toBundle()) }
                        .onFailure { err -> Log.w(TAG, "returnToCompanionDeck IN_GAME launch failed displayId=$targetDisplayId", err) }
                }
            }
        }

        fun clearActiveCompanionAppIfSettled(onlyIfOnDisplayId: Int? = null) {
            val launchMs = lastCompanionLaunchElapsedMs
            if (launchMs > 0L) {
                val elapsed = SystemClock.elapsedRealtime() - launchMs
                if (!shouldClearActiveCompanionAppOnResume(elapsed)) {
                    Log.d(TAG, "clearActiveCompanionAppIfSettled skipped during launch grace elapsed=${elapsed}ms")
                    return
                }
            }
            clearActiveCompanionApp(onlyIfOnDisplayId = onlyIfOnDisplayId)
        }

        fun clearActiveCompanionApp(onlyIfOnDisplayId: Int? = null) {
            val currentDisplayId = sessionBus.state.value.activeCompanionAppDisplayId
            if (onlyIfOnDisplayId != null && currentDisplayId != null && currentDisplayId != onlyIfOnDisplayId) {
                return
            }
            lastCompanionLaunchElapsedMs = 0L
            refocusJob?.cancel()
            refocusJob = null
            outsideTouchRefocusJob?.cancel()
            outsideTouchRefocusJob = null
            cancelImeDismissWatcher()
            overlayController.dismiss()
            sessionBus.updateState { current ->
                if (current.activeCompanionAppPackage == null && current.activeCompanionAppDisplayId == null) {
                    current
                } else {
                    current.copy(activeCompanionAppPackage = null, activeCompanionAppDisplayId = null)
                }
            }
            displayOrchestrator.resumeFromCompanionApp()
        }

        suspend fun isImeVisible(): Boolean =
            runCatchingCancellable {
                val imm = context.getSystemService(InputMethodManager::class.java)
                if (imm?.isAcceptingText == true) return@runCatchingCancellable true
                displayOrchestrator.queryImeVisibility()
            }.getOrDefault(false)

        fun startImeDismissWatcher(expectedCompanionPackage: String? = null) {
            imeDismissWatcherJob?.cancel()
            imeDismissWatcherJob =
                scope.launch {
                    val detector = ImeCloseEdgeDetector(initialVisible = true)
                    val maxIterations = (IME_WATCH_MAX_DURATION_MS / IME_POLL_INTERVAL_MS).toInt()
                    repeat(maxIterations) {
                        delay(IME_POLL_INTERVAL_MS)
                        val current = sessionBus.state.value
                        val sessionStillActive =
                            resolveRefocusTargetDisplayId(current) != null &&
                                (expectedCompanionPackage == null || current.activeCompanionAppPackage == expectedCompanionPackage)
                        if (!sessionStillActive) {
                            return@launch
                        }
                        val sample = runCatchingCancellable { displayOrchestrator.queryImeVisibility() }
                        if (shouldRefocusOnImePollResult(detector, sample)) {
                            refocusActiveMainDisplay()
                            return@launch
                        }
                    }
                }
        }

        fun cancelImeDismissWatcher() {
            imeDismissWatcherJob?.cancel()
            imeDismissWatcherJob = null
        }

        fun refocusActiveExternalGame() = refocusActiveMainDisplay()

        fun refocusActiveMainDisplay() {
            val snapshot = sessionBus.state.value
            val displayId = resolveRefocusTargetDisplayId(snapshot) ?: return
            if (snapshot.isInGameOnExternalDisplay) {
                displayOrchestrator.dismissExternalMainPresentation()
            }
            val targetDescriptor =
                snapshot.detectedDisplays
                    .firstOrNull { it.descriptor.displayId == displayId }
                    ?.descriptor
            val rootFocusCmd =
                buildRootDisplayFocusCommand(
                    displayId = displayId,
                    widthPx = targetDescriptor?.widthPx ?: DEFAULT_EXTERNAL_WIDTH_PX,
                    heightPx = targetDescriptor?.heightPx ?: DEFAULT_EXTERNAL_HEIGHT_PX,
                )
            scope.launch {
                val focusedViaRoot =
                    rootFocusCmd != null && displayOrchestrator.dispatchPcInputCommand(rootFocusCmd)
                if (shouldFallbackToActivityRefocus(focusedViaRoot)) {
                    refocusMainDisplayViaActivityFallback(snapshot, displayId)
                }
            }
        }

        private fun refocusMainDisplayViaActivityFallback(
            snapshot: CompanionDisplayState,
            displayId: Int,
        ) {
            val intent =
                when {
                    snapshot.isInGameOnExternalDisplay ->
                        snapshot.activeEmulatorPackage
                            ?.takeIf { it.isNotBlank() }
                            ?.let { context.packageManager.getLaunchIntentForPackage(it) }
                    snapshot.isExternalMainActivityShowing ->
                        Intent(context, ExternalMainActivity::class.java)
                    displayId == Display.DEFAULT_DISPLAY && snapshot.mode == CompanionMode.IN_GAME ->
                        snapshot.activeEmulatorPackage
                            ?.takeIf { it.isNotBlank() }
                            ?.let { context.packageManager.getLaunchIntentForPackage(it) }
                    displayId == Display.DEFAULT_DISPLAY ->
                        Intent(context, MainActivity::class.java).apply {
                            putExtra(MainActivity.EXTRA_REFOCUS_MAIN_DISPLAY, true)
                        }
                    else -> null
                }?.apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP,
                    )
                } ?: return
            val allowed =
                context
                    .getSystemService(ActivityManager::class.java)
                    ?.isActivityStartAllowedOnDisplay(context, displayId, intent) == true
            if (allowed) {
                val options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId)
                runCatchingCancellable { context.startActivity(intent, options.toBundle()) }
                    .onFailure { err -> Log.w(TAG, "refocusMainDisplayViaActivityFallback failed displayId=$displayId", err) }
            }
        }
    }
