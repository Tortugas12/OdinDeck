@file:Suppress("DEPRECATION")

package dev.odindeck.launcher.ui.components

import android.view.Choreographer
import android.view.View
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.layout.PrefetchRequest
import androidx.compose.foundation.lazy.layout.PrefetchRequestScope
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** An item left half made keeps every later change in the app in memory, so none may ever be. */
@OptIn(ExperimentalFoundationApi::class)
class WholeItemPrefetchSchedulerTest {
    private val frameCallbacks = mutableListOf<Choreographer.FrameCallback>()
    private val posted = mutableListOf<Runnable>()
    private var windowState = View.VISIBLE
    private var attached = true
    private val view =
        mockk<View>(relaxed = true) {
            every { windowVisibility } answers { windowState }
            every { isAttachedToWindow } answers { attached }
            every { post(any()) } answers { posted.add(firstArg()) }
            every { removeCallbacks(any()) } answers { posted.remove(firstArg()) }
        }

    private class Item {
        var steps = 0

        /** Compose splits an item into steps like these. */
        val request =
            mockk<PrefetchRequest> {
                every { run { any<PrefetchRequestScope>().execute() } } answers { ++steps < 3 }
            }
    }

    @BeforeEach
    fun setUp() {
        mockkStatic(Choreographer::class)
        every { Choreographer.getInstance() } returns
            mockk {
                every { postFrameCallback(any()) } answers { frameCallbacks.add(firstArg()) }
                every { removeFrameCallback(any()) } answers { frameCallbacks.remove(firstArg()) }
            }
    }

    @AfterEach
    fun tearDown() = unmockkStatic(Choreographer::class)

    private fun frame() {
        frameCallbacks.toList().also { frameCallbacks.clear() }.forEach { it.doFrame(0L) }
        posted.toList().also { posted.clear() }.forEach { it.run() }
    }

    @Test
    fun `each frame makes one whole item`() {
        val first = Item()
        val second = Item()
        val scheduler = WholeItemPrefetchScheduler(view)
        scheduler.schedulePrefetch(first.request)
        scheduler.schedulePrefetch(second.request)
        frame()
        assertEquals(listOf(3, 0), listOf(first.steps, second.steps))
        frame()
        assertEquals(listOf(3, 3), listOf(first.steps, second.steps))
    }

    @Test
    fun `nothing starts while the window is hidden and the queue recovers`() {
        val waiting = Item()
        val scheduler = WholeItemPrefetchScheduler(view)
        windowState = View.GONE
        scheduler.schedulePrefetch(waiting.request)
        frame()
        assertEquals(0, waiting.steps)

        windowState = View.VISIBLE
        scheduler.schedulePrefetch(Item().request)
        frame()
        assertEquals(3, waiting.steps)
    }

    @Test
    fun `the queue goes on after the window is taken away and put back`() {
        val waiting = Item()
        val scheduler = WholeItemPrefetchScheduler(view)
        scheduler.schedulePrefetch(waiting.request)
        attached = false
        scheduler.onViewDetachedFromWindow(view)
        frame()
        assertEquals(0, waiting.steps)

        attached = true
        scheduler.onViewAttachedToWindow(view)
        frame()
        assertEquals(3, waiting.steps)
    }
}
