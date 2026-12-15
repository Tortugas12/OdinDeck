package dev.odindeck.launcher

import android.content.Context
import android.content.Intent
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.display.DisplayOrchestrator
import dev.odindeck.launcher.core.display.ExternalAppSessionCoordinator
import dev.odindeck.launcher.core.display.XrSessionController
import dev.odindeck.launcher.core.display.isSbsDisplayReadyForLaunch
import dev.odindeck.launcher.core.display.resolveSbsLaunchSwitchNeeded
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev63XrHardwareRegressionTest {
    @Test
    fun `LauncherPreferences defaults xrWearAutoFlipEnabled to false`() {
        assertFalse(LauncherPreferences().xrWearAutoFlipEnabled)
    }

    @Test
    fun `isSbsDisplayReadyForLaunch rejects stale preSwitchDisplayId until new display ID arrives`() {
        assertFalse(
            isSbsDisplayReadyForLaunch(
                activeDisplayId = null,
                preSwitchDisplayId = 47,
                isExternalDisplaySbsWide = false,
                target3dSbs = false,
                switchedMode = true,
            ),
        )
        assertFalse(
            isSbsDisplayReadyForLaunch(
                activeDisplayId = 47,
                preSwitchDisplayId = 47,
                isExternalDisplaySbsWide = false,
                target3dSbs = false,
                switchedMode = true,
            ),
        )
        assertFalse(
            isSbsDisplayReadyForLaunch(
                activeDisplayId = 48,
                preSwitchDisplayId = 47,
                isExternalDisplaySbsWide = true,
                target3dSbs = false,
                switchedMode = true,
            ),
        )
        assertTrue(
            isSbsDisplayReadyForLaunch(
                activeDisplayId = 48,
                preSwitchDisplayId = 47,
                isExternalDisplaySbsWide = false,
                target3dSbs = false,
                switchedMode = true,
            ),
        )
        assertTrue(
            isSbsDisplayReadyForLaunch(
                activeDisplayId = 47,
                preSwitchDisplayId = 47,
                isExternalDisplaySbsWide = false,
                target3dSbs = false,
                switchedMode = false,
            ),
        )
    }

    @Test
    fun `resolveSbsLaunchSwitchNeeded triggers 2D switch on SBS display even with stale isXrConnected false`() {
        assertTrue(
            resolveSbsLaunchSwitchNeeded(
                isXrConnected = false,
                isExternalDisplaySbsWide = true,
                pluginReportedSbsActive = false,
                target3dSbs = false,
            ),
        )
        assertFalse(
            resolveSbsLaunchSwitchNeeded(
                isXrConnected = false,
                isExternalDisplaySbsWide = false,
                pluginReportedSbsActive = true,
                target3dSbs = false,
            ),
        )
    }

    @Test
    fun `ExternalAppSessionCoordinator launchGame waits for new 2D display ID 47 to 48 before starting intent`() =
        runBlocking {
            val sessionBus = CompanionSessionBus()
            sessionBus.updateState {
                it.copy(
                    activeExternalDisplayId = 47,
                    isExternalDisplaySbsWide = true,
                    isSession3dSbsActive = true,
                )
            }
            val xrStateFlow = MutableStateFlow<XrDeviceStateDto?>(XrDeviceStateDto(isConnected = false, is3dSbsActive = false))
            val bridge = mockk<ExternalPluginBridge>(relaxed = true)
            every { bridge.xrState } returns xrStateFlow
            coEvery { bridge.sendXrCommand(any()) } answers {
                val cmd = firstArg<XrCommandDto>()
                if (cmd.type == XrCommandDto.SET_3D_SBS && cmd.boolValue == false) {
                    launch {
                        // Brief stale update still on dying Display 47 must not unblock launch.
                        delay(20L)
                        sessionBus.updateState { it.copy(activeExternalDisplayId = 47, isExternalDisplaySbsWide = false) }
                        delay(20L)
                        sessionBus.updateState { it.copy(activeExternalDisplayId = null, isExternalDisplaySbsWide = false) }
                        delay(20L)
                        sessionBus.updateState { it.copy(activeExternalDisplayId = 48, isExternalDisplaySbsWide = false) }
                    }
                }
                PluginCommandResultDto(ok = true)
            }

            val repo = mockk<ThemePackRepository>(relaxed = true)
            every { repo.observePreferences() } returns flowOf(LauncherPreferences())

            val xrSession = XrSessionController(bridge = bridge, themePackRepository = repo, sessionBus = sessionBus)
            val orchestrator = mockk<DisplayOrchestrator>(relaxed = true)
            every { orchestrator.resolveGameLaunchDisplayId() } answers {
                sessionBus.state.value.activeExternalDisplayId
            }

            val launchedDisplayIds = mutableListOf<Int?>()
            val coordinator =
                ExternalAppSessionCoordinator(
                    context = mockk<Context>(relaxed = true),
                    xrSession = xrSession,
                    orchestrator = orchestrator,
                    scope = this,
                    mainDispatcher = Dispatchers.Unconfined,
                    intentStarter = { _, _, displayId -> launchedDisplayIds += displayId },
                )

            coordinator
                .launchGame(
                    game = mockk<GameItem>(relaxed = true),
                    intent = mockk<Intent>(relaxed = true),
                    targetPackage = "com.armsx2",
                    use3dSbs = false,
                ).join()

            assertEquals(listOf<Int?>(48), launchedDisplayIds)
        }
}
