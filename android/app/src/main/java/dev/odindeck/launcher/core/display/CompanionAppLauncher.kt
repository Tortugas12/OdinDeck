package dev.odindeck.launcher.core.display

import android.app.ActivityManager
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.view.Display
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.MainActivity
import dev.odindeck.launcher.data.apps.AppCategory
import dev.odindeck.launcher.data.apps.InstalledAppItem
import dev.odindeck.launcher.data.apps.InstalledAppsRepository
import dev.odindeck.launcher.data.theme.ThemePackRepository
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

internal val POST_LAUNCH_REFOCUS_STEP_DELAYS_MS: List<Long> = listOf(700L, 800L)
internal const val OUTSIDE_TOUCH_REFOCUS_DEBOUNCE_MS = 2_500L
private const val MAX_RECENT_COMPANION_APPS = 4
private val SAFE_COMPONENT_REGEX = Regex("^[A-Za-z0-9._/$]+$")

internal fun buildRootDisplayFocusCommand(displayId: Int): String? = if (displayId > 0) "input -d $displayId tap 1 1" else null

internal fun buildRootRefocusCommand(
    displayId: Int,
    componentShortName: String?,
): String? {
    if (displayId < 0 || componentShortName.isNullOrBlank()) return null
    val trimmed = componentShortName.trim()
    if (!SAFE_COMPONENT_REGEX.matches(trimmed) || !trimmed.contains('/')) return null
    return "am start --display $displayId --activity-reorder-to-front --activity-single-top -n $trimmed"
}

internal fun resolveCompanionTargetDisplayId(state: CompanionDisplayState): Int? =
    when {
        state.isHandheldExternalOverlayActive -> Display.DEFAULT_DISPLAY
        state.activeCompanionDisplayId != null -> state.activeCompanionDisplayId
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

        fun launchOnCompanionDisplay(
            packageName: String,
            appLabel: String = packageName,
        ): Boolean {
            outsideTouchRefocusJob?.cancel()
            outsideTouchRefocusJob = null

            val snapshot = sessionBus.state.value
            val targetDisplayId = resolveCompanionTargetDisplayId(snapshot) ?: return false
            val launchIntent = appsRepository.buildLaunchIntent(packageName) ?: return false
            val am = context.getSystemService(ActivityManager::class.java)
            val allowed = am?.isActivityStartAllowedOnDisplay(context, targetDisplayId, launchIntent) == true
            if (!allowed) return false

            if (snapshot.activeCompanionDisplayId == targetDisplayId && snapshot.mode == CompanionMode.BROWSING) {
                displayOrchestrator.suspendPresentationForCompanionApp()
            }

            val options = ActivityOptions.makeBasic().setLaunchDisplayId(targetDisplayId)
            val started = runCatching { context.startActivity(launchIntent, options.toBundle()) }.isSuccess
            if (!started) {
                displayOrchestrator.resumeFromCompanionApp()
                return false
            }

            sessionBus.updateState { current ->
                current.copy(
                    activeCompanionAppPackage = packageName,
                    activeCompanionAppDisplayId = targetDisplayId,
                )
            }

            scope.launch {
                themePackRepository.updatePreferences { prefs ->
                    prefs.copy(recentCompanionAppPackages = recordRecentCompanionApp(prefs.recentCompanionAppPackages, packageName))
                }
                val prefs = themePackRepository.observePreferences().first()
                val canRefocus = sessionBus.state.value.isInGameOnExternalDisplay
                overlayController.show(
                    targetDisplayId = targetDisplayId,
                    appLabel = appLabel,
                    pillEnabled = prefs.companionReturnPillEnabled,
                    canRefocusGame = canRefocus,
                    onReturnToCompanion = { returnToCompanionDeck() },
                    onRefocusGame = { refocusActiveExternalGame() },
                    onOutsideTouch = {
                        if (prefs.companionAutoRefocusGame && canRefocus) {
                            scheduleDebouncedOutsideTouchRefocus(expectedCompanionPackage = packageName)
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
                        if (!current.isInGameOnExternalDisplay ||
                            current.activeCompanionAppPackage != expectedCompanionPackage
                        ) {
                            return@launch
                        }
                        refocusActiveExternalGame()
                    }
                }
        }

        private fun scheduleDebouncedOutsideTouchRefocus(expectedCompanionPackage: String) {
            outsideTouchRefocusJob?.cancel()
            outsideTouchRefocusJob =
                scope.launch {
                    delay(OUTSIDE_TOUCH_REFOCUS_DEBOUNCE_MS)
                    val current = sessionBus.state.value
                    if (current.isInGameOnExternalDisplay &&
                        current.activeCompanionAppPackage == expectedCompanionPackage
                    ) {
                        refocusActiveExternalGame()
                    }
                }
        }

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
                runCatching { context.startActivity(intent) }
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
                    runCatching { context.startActivity(intent, options.toBundle()) }
                }
            }
        }

        fun clearActiveCompanionApp() {
            refocusJob?.cancel()
            refocusJob = null
            outsideTouchRefocusJob?.cancel()
            outsideTouchRefocusJob = null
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

        fun refocusActiveExternalGame() {
            displayOrchestrator.dismissExternalMainPresentation()
            val snapshot = sessionBus.state.value
            val pkg = snapshot.activeEmulatorPackage
            val displayId = snapshot.activeExternalDisplayId
            if (pkg.isNullOrBlank() || displayId == null) return
            val intent =
                context.packageManager.getLaunchIntentForPackage(pkg)?.apply {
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
                runCatching { context.startActivity(intent, options.toBundle()) }
            }
            val componentShort = intent.component?.flattenToShortString()
            val rootStartCmd = buildRootRefocusCommand(displayId, componentShort)
            val rootFocusCmd = buildRootDisplayFocusCommand(displayId)
            if (rootStartCmd != null || rootFocusCmd != null) {
                scope.launch {
                    if (rootStartCmd != null) displayOrchestrator.dispatchPcInputCommand(rootStartCmd)
                    if (rootFocusCmd != null) displayOrchestrator.dispatchPcInputCommand(rootFocusCmd)
                }
            }
        }
    }
