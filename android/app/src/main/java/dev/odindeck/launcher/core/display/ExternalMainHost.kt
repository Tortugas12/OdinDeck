package dev.odindeck.launcher.core.display

import android.app.Activity
import android.app.ActivityManager
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import dev.odindeck.launcher.core.model.runCatchingCancellable
import dev.odindeck.launcher.ui.companion.ExternalMainPresentation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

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
        activeActivityRef
            ?.get()
            ?.takeIf { !it.isFinishing && !it.isDestroyed }
            ?.let { activity ->
                runCatchingCancellable { activity.finishAndRemoveTask() }
                    .onFailure { err -> Log.w(TAG_DISPLAY, "finishAndRemoveTask in stop() failed", err) }
            }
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
