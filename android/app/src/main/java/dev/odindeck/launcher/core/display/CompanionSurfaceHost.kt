package dev.odindeck.launcher.core.display

import android.app.Activity
import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.Presentation
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import android.view.Display
import dev.odindeck.launcher.core.model.runCatchingCancellable

internal class CompanionSurfaceHost(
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

    fun dismissPresentationOnly(): Boolean {
        val wasShowing = activePresentation?.isShowing == true
        activePresentation?.dismiss()
        activePresentation = null
        return wasShowing
    }
}
