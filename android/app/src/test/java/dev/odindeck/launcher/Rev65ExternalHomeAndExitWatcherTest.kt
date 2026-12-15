package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.CompanionDisplayState
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.display.DisplayOrchestrator
import dev.odindeck.launcher.core.display.ExternalHomeDoublePressTracker
import dev.odindeck.launcher.core.display.launchExternalGameExitWatcher
import dev.odindeck.launcher.core.display.queryVisibleWindowDump
import dev.odindeck.launcher.core.storage.RootLibsuAdapter
import dev.odindeck.launcher.core.storage.ShizukuAdapter
import dev.odindeck.launcher.data.theme.LauncherPreferences
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev65ExternalHomeAndExitWatcherTest {
    @Test
    fun `single press and duplicate event within dedupe window do not trigger`() {
        val tracker = ExternalHomeDoublePressTracker()

        assertFalse(tracker.onHomePress(1_000L))
        assertFalse(tracker.onHomePress(1_030L))
        assertFalse(tracker.onHomePress(1_119L))
    }

    @Test
    fun `second press within double press window triggers and resets state`() {
        val tracker = ExternalHomeDoublePressTracker()

        assertFalse(tracker.onHomePress(1_000L))
        assertFalse(tracker.onHomePress(1_030L))
        assertTrue(tracker.onHomePress(1_400L))
        assertFalse(tracker.onHomePress(1_700L))
        assertTrue(tracker.onHomePress(2_000L))
    }

    @Test
    fun `second press after double press window starts a fresh press sequence`() {
        val tracker = ExternalHomeDoublePressTracker()

        assertFalse(tracker.onHomePress(1_000L))
        assertFalse(tracker.onHomePress(2_600L))
        assertTrue(tracker.onHomePress(3_000L))
    }

    @Test
    fun `reset clears any pending first press`() {
        val tracker = ExternalHomeDoublePressTracker()

        assertFalse(tracker.onHomePress(1_000L))
        tracker.reset()
        assertFalse(tracker.onHomePress(1_400L))
        assertTrue(tracker.onHomePress(1_800L))
    }

    @Test
    fun `queryVisibleWindowDump queries Shizuku without save-sync toggles`() =
        runBlocking {
            val rootAdapter = mockk<RootLibsuAdapter>()
            val shizukuAdapter = mockk<ShizukuAdapter>()
            val expectedDump =
                "mResumedActivity: ActivityRecord{abc u0 dev.odindeck.launcher/.MainActivity t12}"
            every { rootAdapter.isAvailable() } returns false
            every { shizukuAdapter.isAvailable() } returns true
            every { shizukuAdapter.queryResumedActivities() } returns expectedDump

            val dump = queryVisibleWindowDump(rootAdapter = rootAdapter, shizukuAdapter = shizukuAdapter)

            assertEquals(expectedDump, dump)
            verify(exactly = 1) { shizukuAdapter.queryResumedActivities() }
        }

    @Test
    fun `launchExternalGameExitWatcher detects exit when save-sync toggles are off and Shizuku is available`() =
        runBlocking {
            val expectedPkg = "com.limelight.noir"
            val rootAdapter = mockk<RootLibsuAdapter>()
            val shizukuAdapter = mockk<ShizukuAdapter>()
            val sessionBus = mockk<CompanionSessionBus>()
            val orchestrator = mockk<DisplayOrchestrator>()

            every { rootAdapter.isAvailable() } returns false
            every { shizukuAdapter.isAvailable() } returns true
            every { shizukuAdapter.queryResumedActivities() } returns
                "mResumedActivity: ActivityRecord{abc u0 dev.odindeck.launcher/.MainActivity t12}"
            every { sessionBus.state } returns
                MutableStateFlow(
                    CompanionDisplayState(
                        activeExternalDisplayId = 73,
                        activeExternalAppPackage = expectedPkg,
                    ),
                )
            every { orchestrator.latestPrefs } returns
                LauncherPreferences(
                    allowRootSaves = false,
                    allowShizukuSaves = false,
                )
            every { orchestrator.rootAdapter } returns rootAdapter
            every { orchestrator.shizukuAdapter } returns shizukuAdapter

            var exitDetected = false
            val job =
                launchExternalGameExitWatcher(
                    scope = this,
                    sessionBus = sessionBus,
                    expectedPackage = expectedPkg,
                    orchestrator = orchestrator,
                    onExitDetected = { exitDetected = true },
                )
            job.join()

            assertTrue(exitDetected)
            verify(atLeast = 2) { shizukuAdapter.queryResumedActivities() }
        }
}
