package dev.odindeck.launcher

import android.content.Context
import android.content.Intent
import dev.odindeck.launcher.core.display.CompanionDisplayState
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.display.DisplayOrchestrator
import dev.odindeck.launcher.core.display.ExternalAppSessionCoordinator
import dev.odindeck.launcher.core.display.XrSessionController
import dev.odindeck.launcher.core.display.shouldReturnToBrowsingOnResume
import dev.odindeck.launcher.core.display.shouldShowExternalMainActivity
import dev.odindeck.launcher.core.display.shouldShowExternalMainPresentation
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.plugin.ExternalPluginBridge
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import dev.odindeck.plugin.PluginCommandResultDto
import dev.odindeck.plugin.XrCommandDto
import dev.odindeck.plugin.XrDeviceStateDto
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CopyOnWriteArrayList

class Rev64LaunchPreparationGuardTest {
    @Test
    fun `shouldReturnToBrowsingOnResume suppresses resume during launch or mode switch unless forced`() {
        val browsingState = CompanionDisplayState(activeExternalDisplayId = 56, activeGame = null)
        assertFalse(browsingState.isInGameOnExternalDisplay)
        assertFalse(
            shouldReturnToBrowsingOnResume(
                state = browsingState,
                forceEndExternalSession = false,
                isLaunchOrModeSwitchInProgress = true,
            ),
        )
        assertTrue(
            shouldReturnToBrowsingOnResume(
                state = browsingState,
                forceEndExternalSession = true,
                isLaunchOrModeSwitchInProgress = true,
            ),
        )
        assertTrue(
            shouldReturnToBrowsingOnResume(
                state = browsingState,
                forceEndExternalSession = false,
                isLaunchOrModeSwitchInProgress = false,
            ),
        )
    }

    @Test
    fun `XrSessionController onGameExited is suppressed during launch preparation and restores SBS afterwards`() =
        runBlocking {
            val sessionBus = CompanionSessionBus()
            sessionBus.updateState {
                it.copy(
                    activeExternalDisplayId = 56,
                    isExternalDisplaySbsWide = true,
                    isSession3dSbsActive = true,
                )
            }
            val xrStateFlow = MutableStateFlow<XrDeviceStateDto?>(XrDeviceStateDto(isConnected = true, is3dSbsActive = true))
            val sentCommands = CopyOnWriteArrayList<XrCommandDto>()
            val sbsRestoreDeferred = CompletableDeferred<XrCommandDto>()
            val bridge = mockk<ExternalPluginBridge>(relaxed = true)
            every { bridge.xrState } returns xrStateFlow
            coEvery { bridge.sendXrCommand(any()) } answers {
                val cmd = firstArg<XrCommandDto>()
                sentCommands += cmd
                if (cmd.type == XrCommandDto.SET_3D_SBS && cmd.boolValue == false) {
                    xrStateFlow.value = XrDeviceStateDto(isConnected = true, is3dSbsActive = false)
                    launch {
                        delay(15L)
                        sessionBus.updateState { it.copy(activeExternalDisplayId = 57, isExternalDisplaySbsWide = false) }
                    }
                } else if (cmd.type == XrCommandDto.SET_3D_SBS && cmd.boolValue == true) {
                    sbsRestoreDeferred.complete(cmd)
                }
                PluginCommandResultDto(ok = true)
            }
            val repo = mockk<ThemePackRepository>(relaxed = true)
            every { repo.observePreferences() } returns flowOf(LauncherPreferences())

            val xrSession = XrSessionController(bridge = bridge, themePackRepository = repo, sessionBus = sessionBus)
            xrSession.isLaunchPreparationInProgress = true
            xrSession.prepareSbsBeforeLaunch(target3dSbs = false, markSessionActive = true)

            xrSession.onGameExited()
            verify(exactly = 0) { bridge.onGameExited() }
            assertFalse(sentCommands.any { it.type == XrCommandDto.SET_3D_SBS && it.boolValue == true })

            xrSession.isLaunchPreparationInProgress = false
            xrSession.onGameExited()
            verify(exactly = 1) { bridge.onGameExited() }
            val restoredCmd = withTimeout(2_000L) { sbsRestoreDeferred.await() }
            assertEquals(true, restoredCmd.boolValue)
            xrSession.stop()
        }

    @Test
    fun `ExternalMainActivity and Presentation are blocked while launch preparation is in progress`() {
        assertFalse(
            shouldShowExternalMainActivity(
                externalDisplayId = 57,
                autoRouteEnabled = true,
                hasActiveGame = false,
                isGlassesWorn = true,
                isLaunchPreparationInProgress = true,
            ),
        )
        assertFalse(
            shouldShowExternalMainPresentation(
                externalDisplayId = 57,
                autoRouteEnabled = true,
                hasActiveGame = false,
                hasActiveCompanionApp = false,
                isGlassesWorn = true,
                isLaunchPreparationInProgress = true,
            ),
        )
        assertTrue(
            shouldShowExternalMainActivity(
                externalDisplayId = 57,
                autoRouteEnabled = true,
                hasActiveGame = false,
                isGlassesWorn = true,
                isLaunchPreparationInProgress = false,
            ),
        )
    }

    @Test
    fun `ExternalAppSessionCoordinator holds isLaunchPreparationInProgress across launch and resets on completion or failure`() =
        runBlocking {
            val sessionBus = CompanionSessionBus()
            sessionBus.updateState {
                it.copy(activeExternalDisplayId = 56, isExternalDisplaySbsWide = true, isSession3dSbsActive = true)
            }
            val xrStateFlow = MutableStateFlow<XrDeviceStateDto?>(XrDeviceStateDto(isConnected = true, is3dSbsActive = true))
            val bridge = mockk<ExternalPluginBridge>(relaxed = true)
            every { bridge.xrState } returns xrStateFlow
            val repo = mockk<ThemePackRepository>(relaxed = true)
            every { repo.observePreferences() } returns flowOf(LauncherPreferences())

            val xrSession = XrSessionController(bridge = bridge, themePackRepository = repo, sessionBus = sessionBus)
            var observedDuringPrepare = false
            var observedDuringEnterInGame = false
            var observedDuringIntentStart = false
            coEvery { bridge.sendXrCommand(any()) } answers {
                observedDuringPrepare = xrSession.isLaunchPreparationInProgress
                launch {
                    delay(15L)
                    sessionBus.updateState { it.copy(activeExternalDisplayId = 57, isExternalDisplaySbsWide = false) }
                }
                PluginCommandResultDto(ok = true)
            }
            val orchestrator = mockk<DisplayOrchestrator>(relaxed = true)
            every { orchestrator.resolveGameLaunchDisplayId() } returns 57
            every { orchestrator.enterInGameMode(any(), any(), any()) } answers {
                observedDuringEnterInGame = xrSession.isLaunchPreparationInProgress
            }

            val coordinator =
                ExternalAppSessionCoordinator(
                    context = mockk<Context>(relaxed = true),
                    xrSession = xrSession,
                    orchestrator = orchestrator,
                    scope = this,
                    mainDispatcher = Dispatchers.Unconfined,
                    intentStarter = { _, _, _ -> observedDuringIntentStart = xrSession.isLaunchPreparationInProgress },
                )

            coordinator
                .launchGame(
                    game = mockk<GameItem>(relaxed = true),
                    intent = mockk<Intent>(relaxed = true),
                    targetPackage = "com.armsx2",
                    use3dSbs = false,
                ).join()

            assertTrue(observedDuringPrepare)
            assertTrue(observedDuringEnterInGame)
            assertTrue(observedDuringIntentStart)
            assertFalse(xrSession.isLaunchPreparationInProgress)

            // Failure path: exception inside prepareSbsBeforeLaunch still resets flag in finally.
            val failingXrSession = mockk<XrSessionController>(relaxed = true)
            var flagValue = false
            every { failingXrSession.isLaunchPreparationInProgress = any() } answers { flagValue = firstArg() }
            every { failingXrSession.isLaunchPreparationInProgress } answers { flagValue }
            coEvery { failingXrSession.prepareSbsBeforeLaunch(any(), any()) } throws IllegalStateException("boom")
            val safeScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined + CoroutineExceptionHandler { _, _ -> })
            val failingCoordinator =
                ExternalAppSessionCoordinator(
                    context = mockk<Context>(relaxed = true),
                    xrSession = failingXrSession,
                    orchestrator = orchestrator,
                    scope = safeScope,
                    mainDispatcher = Dispatchers.Unconfined,
                    intentStarter = { _, _, _ -> },
                )
            failingCoordinator
                .launchGame(
                    game = mockk<GameItem>(relaxed = true),
                    intent = mockk<Intent>(relaxed = true),
                    targetPackage = "com.armsx2",
                    use3dSbs = false,
                ).join()
            assertFalse(flagValue)
        }
}
