package dev.odindeck.launcher

import android.content.Intent
import dev.odindeck.launcher.core.display.CompanionDisplayState
import dev.odindeck.launcher.core.display.forceStopExternalPackage
import dev.odindeck.launcher.core.display.isSafeForceStopPackage
import dev.odindeck.launcher.core.display.scheduleDefaultDisplayResurface
import dev.odindeck.launcher.core.storage.RootLibsuAdapter
import dev.odindeck.launcher.core.storage.ShizukuAdapter
import dev.odindeck.launcher.core.storage.ShizukuFileUserService
import dev.odindeck.launcher.data.pc.ArtemisLauncher
import dev.odindeck.launcher.ui.companion.shouldFinishExternalMainActivity
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class Rev66ExternalExitCleanupAndArtemisFlagTest {
    @Test
    fun `isSafeForceStopPackage allows valid external emulator and Artemis packages`() {
        val launcher = "dev.odindeck.launcher"
        assertTrue(isSafeForceStopPackage("com.limelight.noir", launcher))
        assertTrue(isSafeForceStopPackage("com.limelight.root.noir", launcher))
        assertTrue(isSafeForceStopPackage("com.armsx2", launcher))
        assertTrue(isSafeForceStopPackage("com.retroarch.aarch64", launcher))
    }

    @Test
    fun `isSafeForceStopPackage rejects OdinDeck, plugins, system packages, and shell injection`() {
        val launcher = "dev.odindeck.launcher"
        assertFalse(isSafeForceStopPackage(null, launcher))
        assertFalse(isSafeForceStopPackage("", launcher))
        assertFalse(isSafeForceStopPackage("   ", launcher))
        assertFalse(isSafeForceStopPackage("dev.odindeck.launcher", launcher))
        assertFalse(isSafeForceStopPackage("dev.odindeck.launcher.debug", launcher))
        assertFalse(isSafeForceStopPackage("dev.odindeck.plugin.viturebeast", launcher))
        assertFalse(isSafeForceStopPackage("android", launcher))
        assertFalse(isSafeForceStopPackage("com.android.systemui", launcher))
        assertFalse(isSafeForceStopPackage("com.android.settings", launcher))
        assertFalse(isSafeForceStopPackage("com.odin.settings", launcher))
        assertFalse(isSafeForceStopPackage("com.foo;rm -rf /", launcher))
        assertFalse(isSafeForceStopPackage("com.foo && id", launcher))
    }

    @Test
    fun `forceStopExternalPackage uses Shizuku when root unavailable and blocks unsafe packages`() =
        runBlocking {
            val rootAdapter = mockk<RootLibsuAdapter>()
            val shizukuAdapter = mockk<ShizukuAdapter>()
            every { rootAdapter.isAvailable() } returns false
            every { shizukuAdapter.isAvailable() } returns true
            every { shizukuAdapter.forceStopPackage("com.limelight.noir") } returns true

            assertTrue(
                forceStopExternalPackage(
                    packageName = "com.limelight.noir",
                    launcherPackageName = "dev.odindeck.launcher",
                    rootAdapter = rootAdapter,
                    shizukuAdapter = shizukuAdapter,
                ),
            )
            verify(exactly = 1) { shizukuAdapter.forceStopPackage("com.limelight.noir") }

            assertFalse(
                forceStopExternalPackage(
                    packageName = "dev.odindeck.plugin.viturebeast",
                    launcherPackageName = "dev.odindeck.launcher",
                    rootAdapter = rootAdapter,
                    shizukuAdapter = shizukuAdapter,
                ),
            )
            verify(exactly = 0) { shizukuAdapter.forceStopPackage("dev.odindeck.plugin.viturebeast") }

            every { shizukuAdapter.isAvailable() } returns false
            assertFalse(
                forceStopExternalPackage(
                    packageName = "com.armsx2",
                    launcherPackageName = "dev.odindeck.launcher",
                    rootAdapter = rootAdapter,
                    shizukuAdapter = shizukuAdapter,
                ),
            )
        }

    @Test
    fun `ShizukuFileUserService forceStopPackage rejects blank, protected, and injection inputs`() {
        val service = ShizukuFileUserService()
        assertFalse(service.forceStopPackage(null))
        assertFalse(service.forceStopPackage(""))
        assertFalse(service.forceStopPackage("   "))
        assertFalse(service.forceStopPackage("com.foo;rm -rf /"))
        assertFalse(service.forceStopPackage("com.foo && id"))
        assertFalse(service.forceStopPackage("dev.odindeck.launcher"))
        assertFalse(service.forceStopPackage("dev.odindeck.plugin.viturebeast"))
        assertFalse(service.forceStopPackage("com.android.systemui"))
    }

    @Test
    fun `scheduleDefaultDisplayResurface fires at checkpoints only while shouldResurface is true`() =
        runTest {
            var allowed = true
            var calls = 0

            val job =
                scheduleDefaultDisplayResurface(
                    scope = this,
                    shouldResurface = { allowed },
                    resurface = { calls++ },
                )

            advanceTimeBy(649L)
            runCurrent()
            assertEquals(0, calls)

            advanceTimeBy(1L)
            runCurrent()
            assertEquals(1, calls)

            allowed = false
            advanceTimeBy(1_200L)
            runCurrent()
            assertEquals(1, calls)
            assertTrue(job.isCompleted)
        }

    @Test
    fun `ArtemisLauncher TRAMPOLINE_LAUNCH_FLAGS includes NEW_TASK and CLEAR_TASK`() {
        val flags = ArtemisLauncher.TRAMPOLINE_LAUNCH_FLAGS
        assertTrue((flags and Intent.FLAG_ACTIVITY_NEW_TASK) == Intent.FLAG_ACTIVITY_NEW_TASK)
        assertTrue((flags and Intent.FLAG_ACTIVITY_CLEAR_TASK) == Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }

    @Test
    fun `shouldFinishExternalMainActivity stays alive during exit-stop grace when allowWhileInGame is true`() {
        val inGameState =
            CompanionDisplayState(
                activeExternalDisplayId = 73,
                activeExternalAppPackage = "com.limelight.noir",
                isGlassesWornDebounced = true,
            )

        assertTrue(shouldFinishExternalMainActivity(inGameState, hostedDisplayId = 73, autoRouteEnabled = true))
        assertFalse(
            shouldFinishExternalMainActivity(
                inGameState,
                hostedDisplayId = 73,
                autoRouteEnabled = true,
                allowWhileInGame = true,
            ),
        )
        assertTrue(
            shouldFinishExternalMainActivity(
                inGameState,
                hostedDisplayId = 74,
                autoRouteEnabled = true,
                allowWhileInGame = true,
            ),
        )
    }
}
