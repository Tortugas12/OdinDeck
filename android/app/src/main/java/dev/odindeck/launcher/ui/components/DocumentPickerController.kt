package dev.odindeck.launcher.ui.components

import android.content.Context
import android.os.Build
import android.view.Display
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.odindeck.launcher.core.storage.DocumentPickerDiagnostics
import dev.odindeck.launcher.core.storage.DocumentPickerGuard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private fun Context.safeDisplayId(): Int =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        runCatching { display.displayId }.getOrDefault(Display.DEFAULT_DISPLAY)
    } else {
        Display.DEFAULT_DISPLAY
    }

/**
 * Compose wrapper around [DocumentPickerGuard] providing single-flight debounce,
 * `ON_RESUME` stale-guard recovery, one-frame `withFrameNanos` surface yield,
 * `runCatching` launch safety, and zero-PII diagnostic breadcrumbs.
 */
internal class DocumentPickerController(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val scope: CoroutineScope,
    private val guard: DocumentPickerGuard,
) {
    private val displayId: Int
        get() = context.safeDisplayId()

    fun recordResult(
        tag: String,
        hasUri: Boolean,
    ) {
        val delta = guard.onResult(tag)
        DocumentPickerDiagnostics.logBreadcrumb(
            event = "result",
            pickerTag = tag,
            displayId = displayId,
            lifecycleState = lifecycleOwner.lifecycle.currentState,
            deltaMs = delta,
            extra = "hasUri=$hasUri",
        )
    }

    fun launch(
        tag: String,
        onBeforeLaunch: () -> Unit = {},
        onUnavailable: () -> Unit,
        open: () -> Unit,
    ) {
        val state = lifecycleOwner.lifecycle.currentState
        if (!state.isAtLeast(Lifecycle.State.RESUMED)) {
            DocumentPickerDiagnostics.logBreadcrumb("blocked_not_resumed", tag, displayId, state, guard.elapsedSinceLastEventMs())
            return
        }
        if (!guard.tryAcquire(tag)) {
            DocumentPickerDiagnostics.logBreadcrumb(
                event = "debounced",
                pickerTag = tag,
                displayId = displayId,
                lifecycleState = state,
                deltaMs = guard.elapsedSinceLastEventMs(),
            )
            return
        }
        onBeforeLaunch()
        scope.launch {
            withFrameNanos { }
            val resumedState = lifecycleOwner.lifecycle.currentState
            if (!resumedState.isAtLeast(Lifecycle.State.RESUMED)) {
                val delta = guard.onResult(tag)
                DocumentPickerDiagnostics.logBreadcrumb("aborted_before_launch", tag, displayId, resumedState, delta)
                return@launch
            }
            DocumentPickerDiagnostics.logBreadcrumb(
                event = "launch",
                pickerTag = tag,
                displayId = displayId,
                lifecycleState = resumedState,
                deltaMs = guard.elapsedSinceLastEventMs(),
            )
            runCatching(open).onFailure { err ->
                val delta = guard.onResult(tag)
                val extra = "error=${err::class.java.simpleName}"
                DocumentPickerDiagnostics.logBreadcrumb("launch_failed", tag, displayId, resumedState, delta, extra)
                onUnavailable()
            }
        }
    }
}

@Composable
internal fun rememberDocumentPickerController(resumeTag: String): DocumentPickerController {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val guard = remember { DocumentPickerGuard() }

    LifecycleResumeEffect(guard) {
        if (guard.onHostResumed()) {
            DocumentPickerDiagnostics.logBreadcrumb(
                event = "resume_reset",
                pickerTag = resumeTag,
                displayId = context.safeDisplayId(),
                lifecycleState = lifecycleOwner.lifecycle.currentState,
                deltaMs = guard.elapsedSinceLastEventMs(),
            )
        }
        onPauseOrDispose {}
    }

    return remember(context, lifecycleOwner, scope, guard) {
        DocumentPickerController(
            context = context,
            lifecycleOwner = lifecycleOwner,
            scope = scope,
            guard = guard,
        )
    }
}
