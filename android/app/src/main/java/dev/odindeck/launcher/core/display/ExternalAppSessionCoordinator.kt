package dev.odindeck.launcher.core.display

import android.app.ActivityManager
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.util.Log
import android.view.Display
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.runCatchingCancellable
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "ExternalAppSession"

internal fun isPackageResumedInActivityDump(
    dumpOutput: String,
    packageName: String,
): Boolean {
    if (dumpOutput.isBlank() || packageName.isBlank()) return true
    val resumedLines =
        dumpOutput
            .lineSequence()
            .filter { line ->
                line.contains("ResumedActivity", ignoreCase = false) ||
                    line.contains("topResumedActivity", ignoreCase = false)
            }.toList()
    if (resumedLines.isEmpty()) return true
    val packageSlash = "$packageName/"
    val packageBrace = " $packageName}"
    return resumedLines.any { line ->
        line.contains(packageSlash, ignoreCase = false) || line.contains(packageBrace, ignoreCase = false)
    }
}

internal fun prepareApplicationLaunchIntent(intent: Intent): Intent =
    intent.apply {
        removeExtra(DisplayOrchestrator.EXTRA_TARGET_DISPLAY_ID)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

internal fun resolveLaunchTargetDisplayId(externalDisplayId: Int?): Int = externalDisplayId ?: Display.DEFAULT_DISPLAY

internal fun isExternalDisplayStartAllowed(
    context: Context,
    displayId: Int,
    intent: Intent,
): Boolean {
    if (displayId == Display.DEFAULT_DISPLAY) return true
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return true
    return am.isActivityStartAllowedOnDisplay(context, displayId, intent)
}

internal fun startExternalIntentOnDisplay(
    context: Context,
    intent: Intent,
    targetDisplayId: Int?,
) {
    val resolvedDisplayId = resolveLaunchTargetDisplayId(targetDisplayId)
    val am = context.getSystemService(ActivityManager::class.java)
    val allowed =
        resolvedDisplayId == Display.DEFAULT_DISPLAY ||
            am?.isActivityStartAllowedOnDisplay(context, resolvedDisplayId, intent) == true
    if (allowed) {
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(resolvedDisplayId)
        val started =
            runCatchingCancellable { context.startActivity(intent, options.toBundle()) }
                .onFailure { err -> Log.w(TAG, "startActivity failed on displayId=$resolvedDisplayId", err) }
                .isSuccess
        if (started) return
    }
    runCatchingCancellable { context.startActivity(intent) }
        .onFailure { err -> Log.w(TAG, "fallback startActivity failed", err) }
}

/**
 * Application-scoped singleton coordinator for launching games, App Drawer apps, Media Drawer apps,
 * and Streaming services across XR display mode transitions so Activity recreation during USB-C DP
 * EDID bounces (`3840x1080 <-> 1920x1200`) never cancels an in-flight launch.
 */
@Singleton
class ExternalAppSessionCoordinator internal constructor(
    private val context: Context,
    private val xrSession: XrSessionController,
    private val orchestrator: DisplayOrchestrator,
    private val scope: CoroutineScope,
    private val mainDispatcher: CoroutineDispatcher,
    private val intentStarter: (Context, Intent, Int?) -> Unit,
    private val isDisplayLaunchAllowed: (Context, Int, Intent) -> Boolean = ::isExternalDisplayStartAllowed,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        xrSession: XrSessionController,
        orchestrator: DisplayOrchestrator,
    ) : this(
        context = context,
        xrSession = xrSession,
        orchestrator = orchestrator,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        mainDispatcher = Dispatchers.Main.immediate,
        intentStarter = ::startExternalIntentOnDisplay,
        isDisplayLaunchAllowed = ::isExternalDisplayStartAllowed,
    )

    fun launchGame(
        game: GameItem,
        intent: Intent,
        targetPackage: String?,
        use3dSbs: Boolean,
    ): Job =
        scope.launch {
            xrSession.isLaunchPreparationInProgress = true
            try {
                xrSession.prepareSbsBeforeLaunch(target3dSbs = use3dSbs, markSessionActive = true)
                val rawTargetDisplayId = orchestrator.resolveGameLaunchDisplayId()
                val launchIntent = prepareApplicationLaunchIntent(intent)
                val externalDisallowed =
                    rawTargetDisplayId != null && !isDisplayLaunchAllowed(context, rawTargetDisplayId, launchIntent)
                val targetDisplayId = if (externalDisallowed) null else rawTargetDisplayId
                if (externalDisallowed) {
                    Log.w(TAG, "Activity launch disallowed on displayId=$rawTargetDisplayId; launching on default display")
                }
                withContext(mainDispatcher) {
                    if (!externalDisallowed) {
                        orchestrator.enterInGameMode(game, targetPackage, use3dSbs)
                    }
                    val launchContext =
                        if (targetDisplayId == null) orchestrator.activeHostActivity ?: context else context
                    intentStarter(launchContext, launchIntent, targetDisplayId)
                }
            } finally {
                xrSession.isLaunchPreparationInProgress = false
            }
        }

    fun launchExternalApp(
        intent: Intent,
        targetPackage: String?,
    ): Job =
        scope.launch {
            xrSession.isLaunchPreparationInProgress = true
            try {
                xrSession.prepareSbsBeforeLaunch(target3dSbs = false, markSessionActive = true)
                val rawTargetDisplayId = orchestrator.resolveGameLaunchDisplayId()
                val launchIntent = prepareApplicationLaunchIntent(intent)
                val externalDisallowed =
                    rawTargetDisplayId != null && !isDisplayLaunchAllowed(context, rawTargetDisplayId, launchIntent)
                val targetDisplayId = if (externalDisallowed) null else rawTargetDisplayId
                if (externalDisallowed) {
                    Log.w(TAG, "External app launch disallowed on displayId=$rawTargetDisplayId; launching on default display")
                }
                withContext(mainDispatcher) {
                    if (targetDisplayId != null) {
                        orchestrator.enterExternalAppMode(targetPackage)
                    }
                    val launchContext =
                        if (targetDisplayId == null) orchestrator.activeHostActivity ?: context else context
                    intentStarter(launchContext, launchIntent, targetDisplayId)
                }
            } finally {
                xrSession.isLaunchPreparationInProgress = false
            }
        }
}

fun DisplayOrchestrator.enterExternalAppMode(targetPackage: String?) {
    if (sessionBus.state.value.activeExternalDisplayId == null) return
    sessionBus.updateState { current ->
        current.copy(activeExternalAppPackage = targetPackage)
    }
    externalMainHost.stop()
    externalGameExitWatcherJob?.cancel()
    externalGameExitWatcherJob =
        if (!targetPackage.isNullOrBlank()) {
            launchExternalGameExitWatcher(
                scope = scope,
                sessionBus = sessionBus,
                expectedPackage = targetPackage,
                orchestrator = this,
                onExitDetected = ::endExternalDisplaySession,
            )
        } else {
            null
        }
}
