package dev.odindeck.launcher

import android.app.Activity
import android.app.ActivityManager
import android.app.ActivityOptions
import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import android.view.Display
import android.view.KeyEvent
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.display.EXTERNAL_GAME_WATCHER_POLL_MS
import dev.odindeck.launcher.core.display.EXTERNAL_MAIN_ATTACH_TIMEOUT_MS
import dev.odindeck.launcher.core.display.ExternalMainHost
import dev.odindeck.launcher.core.display.isExternalMainActivityHealthyOnDisplay
import dev.odindeck.launcher.core.display.isPackageResumedInActivityDump
import dev.odindeck.launcher.core.display.isValidExternalHostedDisplayId
import dev.odindeck.launcher.core.display.shouldEndExternalGameOnConsecutiveMisses
import dev.odindeck.launcher.core.display.shouldEvictStaleExternalActivity
import dev.odindeck.launcher.ui.jellyfin.DirectSeekKeyAction
import dev.odindeck.launcher.ui.jellyfin.beginScrub
import dev.odindeck.launcher.ui.jellyfin.cancelScrub
import dev.odindeck.launcher.ui.jellyfin.formatDirectSeekPillLabel
import dev.odindeck.launcher.ui.jellyfin.resolveHiddenHudKeyAction
import dev.odindeck.launcher.ui.jellyfin.resolveScrubStepMs
import dev.odindeck.launcher.ui.jellyfin.stepScrub
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev62XrHandoffAndPlayerSeekTest {
    @Test
    fun `display-ID increment evicts stale ExternalMainActivity via finishAndRemoveTask while preserving reflection contracts`() {
        assertTrue(shouldEvictStaleExternalActivity(trackedDisplayId = 1, currentExternalDisplayId = null, availableDisplayIds = setOf(0)))
        assertTrue(
            shouldEvictStaleExternalActivity(trackedDisplayId = 1, currentExternalDisplayId = 2, availableDisplayIds = setOf(0, 1, 2)),
        )
        assertTrue(
            shouldEvictStaleExternalActivity(trackedDisplayId = 2, currentExternalDisplayId = 12, availableDisplayIds = setOf(0, 12)),
        )
        assertFalse(
            shouldEvictStaleExternalActivity(trackedDisplayId = 12, currentExternalDisplayId = 12, availableDisplayIds = setOf(0, 12)),
        )
        assertFalse(
            shouldEvictStaleExternalActivity(trackedDisplayId = null, currentExternalDisplayId = 12, availableDisplayIds = setOf(0, 12)),
        )

        val context = mockk<Context>(relaxed = true)
        val bus = CompanionSessionBus()
        val host = ExternalMainHost(context, bus)
        val oldActivity =
            mockk<Activity>(relaxed = true).apply {
                every { isFinishing } returns false
                every { isDestroyed } returns false
            }

        bus.updateState { it.copy(activeExternalDisplayId = 1) }
        host.onActivityAttached(displayId = 1, activity = oldActivity)
        assertTrue(host.isShowing())

        // Display #1 disappears during EDID renegotiation (only Display #0 present)
        host.evictIfDisplayStale(currentExternalDisplayId = null, availableDisplayIds = setOf(0))
        verify(exactly = 1) { oldActivity.finishAndRemoveTask() }
        assertFalse(host.isShowing())
        // Logical Companion flag stays steady during disconnect grace until stop() or new attach
        assertTrue(bus.state.value.isExternalMainActivityShowing)

        // Reflection contract preserved
        val factoryField = ExternalMainHost::class.java.getDeclaredField("factory").apply { isAccessible = true }
        val refField = ExternalMainHost::class.java.getDeclaredField("activeActivityRef").apply { isAccessible = true }
        assertNull(factoryField.get(host))
        assertNull(refField.get(host))
    }

    @Test
    fun `Display 0 reparenting guard rejects Display 0 and never flips isExternalMainActivityShowing`() {
        assertFalse(isValidExternalHostedDisplayId(Display.DEFAULT_DISPLAY, expectedExternalDisplayId = 12))
        assertFalse(isValidExternalHostedDisplayId(hostedDisplayId = 4, expectedExternalDisplayId = 12))
        assertFalse(isValidExternalHostedDisplayId(hostedDisplayId = 12, expectedExternalDisplayId = null))
        assertTrue(isValidExternalHostedDisplayId(hostedDisplayId = 12, expectedExternalDisplayId = 12))

        val bus = CompanionSessionBus()
        val host = ExternalMainHost(mockk<Context>(relaxed = true), bus)
        val reparentedActivity = mockk<Activity>(relaxed = true)

        bus.updateState { it.copy(activeExternalDisplayId = 12) }
        host.onActivityAttached(displayId = Display.DEFAULT_DISPLAY, activity = reparentedActivity)

        assertFalse(host.isShowing())
        assertFalse(bus.state.value.isExternalMainActivityShowing)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `attach watchdog fires recovery on missed attach and cancels cleanly when onActivityAttached arrives`() =
        runTest {
            mockkStatic(SystemClock::class)
            mockkStatic(ActivityOptions::class)
            try {
                var fakeNow = 10_000L
                every { SystemClock.elapsedRealtime() } answers { fakeNow }
                val options = mockk<ActivityOptions>(relaxed = true)
                every { options.setLaunchDisplayId(any()) } returns options
                every { options.toBundle() } returns mockk<Bundle>(relaxed = true)
                every { ActivityOptions.makeBasic() } returns options

                val am = mockk<ActivityManager>(relaxed = true)
                every { am.isActivityStartAllowedOnDisplay(any(), any(), any()) } returns true
                val context =
                    mockk<Context>(relaxed = true).apply {
                        every { packageName } returns "dev.odindeck.launcher"
                        every { getSystemService(ActivityManager::class.java) } returns am
                    }
                val bus = CompanionSessionBus()
                bus.updateState { it.copy(activeExternalDisplayId = 12) }

                val recoveries = mutableListOf<Int>()
                val host = ExternalMainHost(context, bus, scope = this) { recoveries += it }

                assertFalse(isExternalMainActivityHealthyOnDisplay(trackedDisplayId = null, targetDisplayId = 12, isActivityAlive = false))
                assertTrue(host.tryLaunchExternalMainActivity(12))
                // Launch does NOT optimistically mark ExternalMainActivity as attached
                assertFalse(host.isShowing())
                assertFalse(bus.state.value.isExternalMainActivityShowing)

                advanceTimeBy(EXTERNAL_MAIN_ATTACH_TIMEOUT_MS + 10L)
                runCurrent()
                assertEquals(listOf(12), recoveries)

                // Retry launch succeeds and attaches before watchdog expires -> watchdog cancels cleanly
                fakeNow += 2_000L
                assertTrue(host.tryLaunchExternalMainActivity(12))
                val liveActivity =
                    mockk<Activity>(relaxed = true).apply {
                        every { isFinishing } returns false
                        every { isDestroyed } returns false
                    }
                host.onActivityAttached(12, liveActivity)
                assertTrue(isExternalMainActivityHealthyOnDisplay(trackedDisplayId = 12, targetDisplayId = 12, isActivityAlive = true))
                assertTrue(host.isShowing())

                advanceTimeBy(EXTERNAL_MAIN_ATTACH_TIMEOUT_MS * 2)
                runCurrent()
                assertEquals(1, recoveries.size)
            } finally {
                unmockkStatic(SystemClock::class)
                unmockkStatic(ActivityOptions::class)
            }
        }

    @Test
    fun `exit watcher uses 350ms poll and does not prematurely end session when MainActivity is resumed on Display 0`() {
        assertEquals(350L, EXTERNAL_GAME_WATCHER_POLL_MS)

        val dualDisplayDump =
            """
            mResumedActivity: ActivityRecord{abc u0 dev.odindeck.launcher/.MainActivity t12}
            topResumedActivity=ActivityRecord{abc u0 dev.odindeck.launcher/.MainActivity t12}
            mResumedActivity: ActivityRecord{def u0 com.armsx2/.Main t44}
            """.trimIndent()
        val launcherOnlyDump =
            """
            mResumedActivity: ActivityRecord{abc u0 dev.odindeck.launcher/.MainActivity t12}
            topResumedActivity=ActivityRecord{abc u0 dev.odindeck.launcher/.MainActivity t12}
            """.trimIndent()

        assertTrue(isPackageResumedInActivityDump(dualDisplayDump, "com.armsx2"))
        assertFalse(shouldEndExternalGameOnConsecutiveMisses(consecutiveMisses = 0))
        assertFalse(isPackageResumedInActivityDump(launcherOnlyDump, "com.armsx2"))
        assertFalse(shouldEndExternalGameOnConsecutiveMisses(consecutiveMisses = 1))
        assertTrue(shouldEndExternalGameOnConsecutiveMisses(consecutiveMisses = 2))
    }

    @Test
    fun `Jellyfin hidden-HUD direct seek routing and scrub bar grab-step-clamp-cancel behave deterministically`() {
        assertEquals(
            DirectSeekKeyAction.SHOW_HUD,
            resolveHiddenHudKeyAction(KeyEvent.KEYCODE_DPAD_LEFT, isDown = true, repeatCount = 0),
        )
        assertEquals(
            DirectSeekKeyAction.SHOW_HUD,
            resolveHiddenHudKeyAction(KeyEvent.KEYCODE_DPAD_RIGHT, isDown = true, repeatCount = 0),
        )
        assertEquals(
            DirectSeekKeyAction.PASS_THROUGH,
            resolveHiddenHudKeyAction(KeyEvent.KEYCODE_DPAD_RIGHT, isDown = true, repeatCount = 3),
        )
        assertEquals(
            DirectSeekKeyAction.SHOW_HUD,
            resolveHiddenHudKeyAction(KeyEvent.KEYCODE_DPAD_UP, isDown = true, repeatCount = 0),
        )
        assertEquals(
            DirectSeekKeyAction.SHOW_HUD,
            resolveHiddenHudKeyAction(KeyEvent.KEYCODE_DPAD_DOWN, isDown = true, repeatCount = 0),
        )
        assertEquals(
            DirectSeekKeyAction.TOGGLE_PLAY_PAUSE,
            resolveHiddenHudKeyAction(KeyEvent.KEYCODE_BUTTON_A, isDown = true, repeatCount = 0),
        )
        assertEquals(
            DirectSeekKeyAction.PASS_THROUGH,
            resolveHiddenHudKeyAction(KeyEvent.KEYCODE_DPAD_LEFT, isDown = false, repeatCount = 0),
        )

        val durationMs = 600_000L // 10 min -> base step 10s
        assertEquals(10_000L, resolveScrubStepMs(durationMs, repeatCount = 0))
        assertEquals(30_000L, resolveScrubStepMs(durationMs, repeatCount = 5))
        assertEquals(60_000L, resolveScrubStepMs(durationMs, repeatCount = 12))

        val grabbed = beginScrub(currentPositionMs = 120_000L)
        assertTrue(grabbed.isGrabbed)
        assertEquals(120_000L, grabbed.originPositionMs)

        val steppedRight = stepScrub(grabbed, direction = 1, durationMs = durationMs, repeatCount = 0)
        assertEquals(130_000L, steppedRight.previewPositionMs)
        val accelerated = stepScrub(steppedRight, direction = 1, durationMs = durationMs, repeatCount = 12)
        assertEquals(190_000L, accelerated.previewPositionMs)
        val clampedEnd = stepScrub(grabbed.copy(previewPositionMs = 595_000L), direction = 1, durationMs = durationMs, repeatCount = 5)
        assertEquals(durationMs, clampedEnd.previewPositionMs)
        val clampedStart = stepScrub(grabbed.copy(previewPositionMs = 5_000L), direction = -1, durationMs = durationMs, repeatCount = 0)
        assertEquals(0L, clampedStart.previewPositionMs)

        val cancelled = cancelScrub(accelerated)
        assertFalse(cancelled.isGrabbed)
        assertEquals(120_000L, cancelled.originPositionMs)
        assertEquals(120_000L, cancelled.previewPositionMs)

        assertNotNull(formatDirectSeekPillLabel(-10_000L, 110_000L))
        assertTrue(formatDirectSeekPillLabel(-10_000L, 110_000L).startsWith("-10s"))
        assertTrue(formatDirectSeekPillLabel(30_000L, 150_000L).startsWith("+30s"))
    }
}
