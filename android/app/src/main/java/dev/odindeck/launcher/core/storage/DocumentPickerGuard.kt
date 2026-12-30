package dev.odindeck.launcher.core.storage

import android.app.Activity
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner

/**
 * Single-flight + debounce guard for Android SAF document/folder pickers.
 *
 * Prevents rapid gamepad `A` mashing from stacking multiple `DocumentsUI` activities
 * over a live Compose modal or panel. Pure Kotlin clock injection keeps unit tests
 * deterministic on the JVM.
 */
class DocumentPickerGuard(
    private val cooldownMs: Long = DEFAULT_COOLDOWN_MS,
    private val uptimeClockMs: () -> Long = { SystemClock.uptimeMillis() },
) {
    private var inFlight: Boolean = false
    private var lastEventUptimeMs: Long = -cooldownMs
    private var activeTag: String? = null

    val isInFlight: Boolean
        get() = inFlight

    val currentTag: String?
        get() = activeTag

    fun tryAcquire(tag: String): Boolean {
        val now = uptimeClockMs()
        if (inFlight || (now - lastEventUptimeMs) < cooldownMs) {
            return false
        }
        inFlight = true
        lastEventUptimeMs = now
        activeTag = tag
        return true
    }

    fun onResult(tag: String? = null): Long {
        val now = uptimeClockMs()
        val delta = (now - lastEventUptimeMs).coerceAtLeast(0L)
        if (tag == null || activeTag == null || activeTag == tag) {
            inFlight = false
            activeTag = null
        }
        lastEventUptimeMs = now
        return delta
    }

    /**
     * Clears a stale in-flight flag when the host returns to `ON_RESUME` after a grace window
     * (e.g., if Android cancelled the picker without invoking the result callback).
     */
    fun onHostResumed(graceWindowMs: Long = DEFAULT_RESUME_GRACE_MS): Boolean {
        if (!inFlight) return false
        val now = uptimeClockMs()
        if ((now - lastEventUptimeMs) >= graceWindowMs) {
            inFlight = false
            activeTag = null
            lastEventUptimeMs = now
            return true
        }
        return false
    }

    fun elapsedSinceLastEventMs(): Long = (uptimeClockMs() - lastEventUptimeMs).coerceAtLeast(0L)

    companion object {
        const val DEFAULT_COOLDOWN_MS = 500L
        const val DEFAULT_RESUME_GRACE_MS = 1_500L
    }
}

/**
 * Concise, zero-PII diagnostic breadcrumbs for SAF picker transitions so any future
 * ANR or SurfaceFlinger freeze captures exact OdinDeck lifecycle and display state.
 */
object DocumentPickerDiagnostics {
    private const val TAG = "OdinDeckPicker"

    fun logBreadcrumb(
        event: String,
        pickerTag: String,
        displayId: Int,
        lifecycleState: Lifecycle.State,
        deltaMs: Long,
        extra: String? = null,
    ) {
        val suffix = if (extra.isNullOrBlank()) "" else " $extra"
        runCatching {
            Log.i(
                TAG,
                "event=$event picker=$pickerTag displayId=$displayId state=$lifecycleState deltaMs=$deltaMs$suffix",
            )
        }
    }
}

/**
 * Safely launches an Android SAF picker from an Activity host with single-flight debounce,
 * one-frame yield (`decorView.post`) so detaching transient surfaces settle before `DocumentsUI`,
 * `Lifecycle.State.RESUMED` verification, `runCatching` launch protection, and breadcrumbs.
 */
fun Activity.launchDocumentPickerSafely(
    lifecycleOwner: LifecycleOwner,
    guard: DocumentPickerGuard,
    pickerTag: String,
    displayId: Int,
    onUnavailable: () -> Unit,
    launchAction: () -> Unit,
) {
    val state = lifecycleOwner.lifecycle.currentState
    if (!state.isAtLeast(Lifecycle.State.RESUMED)) {
        DocumentPickerDiagnostics.logBreadcrumb("blocked_not_resumed", pickerTag, displayId, state, guard.elapsedSinceLastEventMs())
        onUnavailable()
        return
    }
    if (!guard.tryAcquire(pickerTag)) {
        DocumentPickerDiagnostics.logBreadcrumb("debounced", pickerTag, displayId, state, guard.elapsedSinceLastEventMs())
        return
    }
    val decor = window?.decorView
    val performLaunch: () -> Unit = {
        val resumedState = lifecycleOwner.lifecycle.currentState
        if (isFinishing || isDestroyed || !resumedState.isAtLeast(Lifecycle.State.RESUMED)) {
            val delta = guard.onResult(pickerTag)
            DocumentPickerDiagnostics.logBreadcrumb("aborted_before_launch", pickerTag, displayId, resumedState, delta)
        } else {
            DocumentPickerDiagnostics.logBreadcrumb("launch", pickerTag, displayId, resumedState, guard.elapsedSinceLastEventMs())
            runCatching(launchAction).onFailure { err ->
                val delta = guard.onResult(pickerTag)
                DocumentPickerDiagnostics.logBreadcrumb(
                    event = "launch_failed",
                    pickerTag = pickerTag,
                    displayId = displayId,
                    lifecycleState = resumedState,
                    deltaMs = delta,
                    extra = "error=${err::class.java.simpleName}",
                )
                onUnavailable()
            }
        }
    }
    if (decor != null) {
        decor.post(performLaunch)
    } else {
        performLaunch()
    }
}

fun Activity.recordDocumentPickerResult(
    lifecycleOwner: LifecycleOwner,
    guard: DocumentPickerGuard,
    pickerTag: String,
    displayId: Int,
    hasUri: Boolean,
) {
    val delta = guard.onResult(pickerTag)
    DocumentPickerDiagnostics.logBreadcrumb(
        event = "result",
        pickerTag = pickerTag,
        displayId = displayId,
        lifecycleState = lifecycleOwner.lifecycle.currentState,
        deltaMs = delta,
        extra = "hasUri=$hasUri",
    )
}

fun Activity.resetDocumentPickerOnResume(
    lifecycleOwner: LifecycleOwner,
    guard: DocumentPickerGuard,
    pickerTag: String,
    displayId: Int,
) {
    if (guard.onHostResumed()) {
        DocumentPickerDiagnostics.logBreadcrumb(
            event = "resume_reset",
            pickerTag = pickerTag,
            displayId = displayId,
            lifecycleState = lifecycleOwner.lifecycle.currentState,
            deltaMs = guard.elapsedSinceLastEventMs(),
        )
    }
}
