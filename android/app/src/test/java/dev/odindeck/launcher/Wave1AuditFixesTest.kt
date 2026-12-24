package dev.odindeck.launcher

import android.content.Context
import android.content.Intent
import dev.odindeck.launcher.core.display.DisplayClassifier
import dev.odindeck.launcher.core.display.DisplayDescriptor
import dev.odindeck.launcher.core.display.DisplayOrchestrator
import dev.odindeck.launcher.core.display.DisplayRole
import dev.odindeck.launcher.core.display.ExternalAppSessionCoordinator
import dev.odindeck.launcher.core.display.XrSessionController
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.ui.ConsoleNavState
import dev.odindeck.launcher.ui.HostFocusState
import dev.odindeck.launcher.ui.HostModalState
import dev.odindeck.launcher.ui.HostNavCoordinator
import dev.odindeck.launcher.ui.ActiveDrawer
import dev.odindeck.launcher.ui.input.GamepadAction
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class Wave1AuditFixesTest {
    @Test
    fun `MD-01 non-Thor dual-screen handheld with isInternalSink classifies as BUILTIN_COMPANION`() {
        val mainDisplay =
            DisplayDescriptor(
                displayId = 0,
                name = "Built-in Screen",
                widthPx = 1920,
                heightPx = 1080,
                refreshHz = 60f,
                flags = 0,
                isInternalSink = true,
                isDirectExternalSink = null,
            )
        val flipDsBottom =
            DisplayDescriptor(
                displayId = 1,
                name = "Built-in Screen",
                widthPx = 960,
                heightPx = 640,
                refreshHz = 60f,
                flags = 0,
                isInternalSink = true,
                isDirectExternalSink = null,
            )

        assertEquals(DisplayRole.BUILTIN_COMPANION, DisplayClassifier.classify(flipDsBottom, "AYANEO Flip DS"))
        val inventory = DisplayClassifier.buildInventory(listOf(mainDisplay, flipDsBottom), deviceModel = "AYANEO Flip DS")
        assertEquals(1, inventory.selectedCompanion?.descriptor?.displayId)
        assertNull(inventory.selectedExternal)
    }

    @Test
    fun `CAST-01 wireless Cast or Miracast presentation TV is classified as WIRELESS_CAST and never hijacks external`() {
        val mainDisplay =
            DisplayDescriptor(
                displayId = 0,
                name = "Built-in Screen",
                widthPx = 1920,
                heightPx = 1080,
                refreshHz = 60f,
                flags = 0,
                isInternalSink = true,
                isDirectExternalSink = null,
            )
        val wirelessTv =
            DisplayDescriptor(
                displayId = 7,
                name = "Living Room TV",
                widthPx = 1920,
                heightPx = 1080,
                refreshHz = 60f,
                flags = DisplayClassifier.DISPLAY_FLAG_PRESENTATION,
                isInternalSink = null,
                isDirectExternalSink = null,
                isWirelessCastPresentation = true,
            )
        val miracastDisplay =
            DisplayDescriptor(
                displayId = 8,
                name = "Miracast Living Room",
                widthPx = 1920,
                heightPx = 1080,
                refreshHz = 60f,
                flags = DisplayClassifier.DISPLAY_FLAG_PRESENTATION,
                isInternalSink = null,
                isDirectExternalSink = null,
            )

        assertEquals(DisplayRole.WIRELESS_CAST, DisplayClassifier.classify(wirelessTv, "AYN Odin 2"))
        assertEquals(DisplayRole.VIRTUAL_OVERLAY, DisplayClassifier.classify(miracastDisplay, "AYN Odin 2"))

        val inventory = DisplayClassifier.buildInventory(listOf(mainDisplay, wirelessTv, miracastDisplay), "AYN Odin 2")
        assertNull(inventory.selectedExternal)
        assertNull(inventory.selectedCompanion)
    }

    @Test
    fun `CAST-02 ExternalAppSessionCoordinator falls back to default display without external session when display disallows launch`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val context = mockk<Context>(relaxed = true)
            val xrSession = mockk<XrSessionController>(relaxed = true)
            val orchestrator = mockk<DisplayOrchestrator>(relaxed = true)
            coEvery { xrSession.prepareSbsBeforeLaunch(any(), any()) } returns Unit
            every { orchestrator.resolveGameLaunchDisplayId() } returns 9
            every { orchestrator.activeHostActivity } returns null

            val startedDisplayIds = mutableListOf<Int?>()
            val coordinator =
                ExternalAppSessionCoordinator(
                    context = context,
                    xrSession = xrSession,
                    orchestrator = orchestrator,
                    scope = this,
                    mainDispatcher = dispatcher,
                    intentStarter = { _, _, displayId -> startedDisplayIds += displayId },
                    isDisplayLaunchAllowed = { _, _, _ -> false },
                )

            val game = mockk<GameItem>(relaxed = true)
            val intent = mockk<Intent>(relaxed = true)

            coordinator.launchGame(game, intent, "org.ppsspp.ppsspp", use3dSbs = false).join()
            assertEquals(listOf<Int?>(null), startedDisplayIds)
            verify(exactly = 0) { orchestrator.enterInGameMode(any(), any(), any()) }
        }

    @Test
    fun `GF-02 onboarding BACK dismisses open Settings drawer and skips onboarding when no modal is open`() {
        val onboardingNav = ConsoleNavState(showOnboarding = true)
        var backCalled = false
        var skipCalled = false

        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.BACK,
            navState = onboardingNav,
            focusState = HostFocusState(),
            modalState = HostModalState(activeDrawer = ActiveDrawer.SETTINGS),
            onUpdateNav = {},
            onUpdateModal = {},
            onResetSettingsFocus = {},
            onBack = { backCalled = true },
            onTabFeedback = {},
            onConfirmFeedback = {},
            onSkipOnboarding = { skipCalled = true },
        )
        assertTrue("BACK should dismiss open Settings drawer during onboarding", backCalled)
        assertTrue("BACK should not skip onboarding while a modal is open", !skipCalled)

        backCalled = false
        HostNavCoordinator.handleGlobalGamepadAction(
            action = GamepadAction.BACK,
            navState = onboardingNav,
            focusState = HostFocusState(),
            modalState = HostModalState(),
            onUpdateNav = {},
            onUpdateModal = {},
            onResetSettingsFocus = {},
            onBack = { backCalled = true },
            onTabFeedback = {},
            onConfirmFeedback = {},
            onSkipOnboarding = { skipCalled = true },
        )
        assertTrue("BACK with no modal open should skip onboarding", skipCalled)
        assertTrue("onBack should not be called when skipping onboarding", !backCalled)
    }
}
