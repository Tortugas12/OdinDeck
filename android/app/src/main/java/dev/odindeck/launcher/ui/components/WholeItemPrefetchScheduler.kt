@file:Suppress("DEPRECATION")

package dev.odindeck.launcher.ui.components

import android.view.Choreographer
import android.view.View
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.layout.PrefetchRequest
import androidx.compose.foundation.lazy.layout.PrefetchRequestScope
import androidx.compose.foundation.lazy.layout.PrefetchScheduler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * Prepares list items ahead of scrolling, one whole item per frame.
 *
 * Compose's own scheduler splits an item over several frames. If the window is hidden in between, the half-made item
 * is left behind, and it keeps every later state change in the app until memory runs out. An item that is never
 * left half made cannot do that.
 */
@OptIn(ExperimentalFoundationApi::class)
internal class WholeItemPrefetchScheduler(
    private val view: View,
) : PrefetchScheduler,
    PrefetchRequestScope,
    View.OnAttachStateChangeListener {
    private val requests = ArrayDeque<PrefetchRequest>()
    private var isPosted = false

    // Runs after the frame has been drawn, so that preparing the next item delays it as little as possible.
    private val work = Runnable(::prepareNext)
    private val afterFrame = Choreographer.FrameCallback { view.post(work) }

    init {
        view.addOnAttachStateChangeListener(this)
    }

    override fun availableTimeNanos(): Long = Long.MAX_VALUE

    override fun schedulePrefetch(prefetchRequest: PrefetchRequest) {
        requests.addLast(prefetchRequest)
        post()
    }

    private fun post() {
        if (isPosted || requests.isEmpty() || !view.isAttachedToWindow) return
        isPosted = true
        Choreographer.getInstance().postFrameCallback(afterFrame)
    }

    private fun prepareNext() {
        isPosted = false
        if (view.windowVisibility != View.VISIBLE) return
        val request = requests.firstOrNull() ?: return
        var hasMore = true
        var rounds = 0
        while (hasMore && rounds++ < MAX_ROUNDS) hasMore = with(request) { execute() }
        if (!hasMore) requests.removeFirst()
        post()
    }

    override fun onViewAttachedToWindow(v: View) = post()

    override fun onViewDetachedFromWindow(v: View) {
        Choreographer.getInstance().removeFrameCallback(afterFrame)
        view.removeCallbacks(work)
        isPosted = false
    }

    private companion object {
        const val MAX_ROUNDS = 16
    }
}

/** Call once per window, before its lists. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PrepareListItemsWhole() {
    val view = LocalView.current
    remember(view) {
        val key = androidx.compose.foundation.R.id.compose_prefetch_scheduler
        view.getTag(key) as? WholeItemPrefetchScheduler ?: WholeItemPrefetchScheduler(view).also { view.setTag(key, it) }
    }
}
