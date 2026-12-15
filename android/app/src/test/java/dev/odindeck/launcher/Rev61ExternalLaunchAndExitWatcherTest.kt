package dev.odindeck.launcher

import android.content.Context
import android.content.Intent
import dev.odindeck.launcher.core.display.CompanionDisplayState
import dev.odindeck.launcher.core.display.DisplayOrchestrator
import dev.odindeck.launcher.core.display.ExternalAppSessionCoordinator
import dev.odindeck.launcher.core.display.XrSessionController
import dev.odindeck.launcher.core.display.enterExternalAppMode
import dev.odindeck.launcher.core.display.isPackageResumedInActivityDump
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.ui.companion.shouldFinishExternalMainActivity
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev61ExternalLaunchAndExitWatcherTest {
    @Test
    fun `isPackageResumedInActivityDump distinguishes resumed emulator from lingering background task and fails safe on blank`() {
        val activeMultiDisplayDump =
            """
            mResumedActivity: ActivityRecord{abc u0 dev.odindeck.launcher/.MainActivity t12}
            mResumedActivity: ActivityRecord{def u0 com.armsx2.app/.MainActivity t44}
            topResumedActivity=ActivityRecord{def u0 com.armsx2.app/.MainActivity t44}
            """.trimIndent()
        val exitedWithLingeringTaskDump =
            """
            Task{44 #44 type=standard A=10240:com.armsx2.app}
              Hist #0: ActivityRecord{def u0 com.armsx2.app/.MainActivity t44}
            mResumedActivity: ActivityRecord{abc u0 dev.odindeck.launcher/.MainActivity t12}
            topResumedActivity=ActivityRecord{abc u0 dev.odindeck.launcher/.MainActivity t12}
            """.trimIndent()

        assertTrue(isPackageResumedInActivityDump(activeMultiDisplayDump, "com.armsx2.app"))
        assertFalse(isPackageResumedInActivityDump(exitedWithLingeringTaskDump, "com.armsx2.app"))
        assertTrue(isPackageResumedInActivityDump("", "com.armsx2.app"))
        assertTrue(isPackageResumedInActivityDump("   ", "com.armsx2.app"))
        assertTrue(isPackageResumedInActivityDump(exitedWithLingeringTaskDump, ""))
    }

    @Test
    fun `CompanionDisplayState treats activeExternalAppPackage as active external session`() {
        val idle = CompanionDisplayState(activeExternalDisplayId = 2)
        assertFalse(idle.isInGameOnExternalDisplay)
        assertFalse(shouldFinishExternalMainActivity(idle, hostedDisplayId = 2, autoRouteEnabled = true))

        val externalApp = idle.copy(activeExternalAppPackage = "com.spotify.music")
        assertTrue(externalApp.isInGameOnExternalDisplay)
        assertTrue(shouldFinishExternalMainActivity(externalApp, hostedDisplayId = 2, autoRouteEnabled = true))

        val cleared = externalApp.copy(activeExternalAppPackage = null)
        assertFalse(cleared.isInGameOnExternalDisplay)
        assertFalse(shouldFinishExternalMainActivity(cleared, hostedDisplayId = 2, autoRouteEnabled = true))
    }

    @Test
    fun `ExternalAppSessionCoordinator prepares SBS before resolving fresh displayId and launching with NEW_TASK`() =
        runBlocking {
            mockkStatic("dev.odindeck.launcher.core.display.ExternalAppSessionCoordinatorKt")
            try {
                val events = mutableListOf<String>()
                val context = mockk<Context>(relaxed = true)
                val xrSession = mockk<XrSessionController>(relaxed = true)
                val orchestrator = mockk<DisplayOrchestrator>(relaxed = true)
                val game = mockk<GameItem>(relaxed = true)
                val gameIntent = mockk<Intent>(relaxed = true)
                val appIntent = mockk<Intent>(relaxed = true)

                coEvery { xrSession.prepareSbsBeforeLaunch(any(), any()) } answers {
                    events += "prepareSbs:${firstArg<Boolean>()}:${secondArg<Boolean>()}"
                }
                every { orchestrator.resolveGameLaunchDisplayId() } answers {
                    events += "resolveDisplayId"
                    7
                }
                every { orchestrator.enterInGameMode(any(), any(), any()) } answers {
                    events += "enterInGameMode:${secondArg<String?>()}"
                }
                every { orchestrator.enterExternalAppMode(any()) } answers {
                    events += "enterExternalAppMode:${secondArg<String?>()}"
                }

                val coordinator =
                    ExternalAppSessionCoordinator(
                        context = context,
                        xrSession = xrSession,
                        orchestrator = orchestrator,
                        scope = this,
                        mainDispatcher = Dispatchers.Unconfined,
                        intentStarter = { _, _, displayId -> events += "startActivity:$displayId" },
                    )

                coordinator.launchGame(game, gameIntent, "com.armsx2.app", use3dSbs = false).join()
                assertEquals(
                    listOf(
                        "prepareSbs:false:true",
                        "resolveDisplayId",
                        "enterInGameMode:com.armsx2.app",
                        "startActivity:7",
                    ),
                    events,
                )
                verify { gameIntent.removeExtra(DisplayOrchestrator.EXTRA_TARGET_DISPLAY_ID) }
                verify { gameIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

                events.clear()
                coordinator.launchExternalApp(appIntent, "com.spotify.music").join()
                assertEquals(
                    listOf(
                        "prepareSbs:false:true",
                        "resolveDisplayId",
                        "enterExternalAppMode:com.spotify.music",
                        "startActivity:7",
                    ),
                    events,
                )
                verify { appIntent.removeExtra(DisplayOrchestrator.EXTRA_TARGET_DISPLAY_ID) }
                verify { appIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            } finally {
                unmockkStatic("dev.odindeck.launcher.core.display.ExternalAppSessionCoordinatorKt")
            }
        }
}
