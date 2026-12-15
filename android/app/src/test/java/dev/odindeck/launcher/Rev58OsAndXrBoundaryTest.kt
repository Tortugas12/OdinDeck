package dev.odindeck.launcher

import android.view.KeyEvent
import androidx.compose.runtime.saveable.SaverScope
import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.display.DisplayClassifier
import dev.odindeck.launcher.core.display.DisplayDescriptor
import dev.odindeck.launcher.core.display.DisplayRole
import dev.odindeck.launcher.core.display.SBS_MODE_SWITCH_TIMEOUT_MS
import dev.odindeck.launcher.core.display.XrSessionController
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.plugin.ExternalPluginBridge
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import dev.odindeck.launcher.ui.ConsoleNavState
import dev.odindeck.launcher.ui.ConsoleNavStateSaver
import dev.odindeck.launcher.ui.ConsoleTab
import dev.odindeck.launcher.ui.input.KeyDispatchDecision
import dev.odindeck.launcher.ui.input.KeyDispatchHelper
import dev.odindeck.plugin.PluginCommandResultDto
import dev.odindeck.plugin.XrCommandDto
import dev.odindeck.plugin.XrDeviceStateDto
import dev.odindeck.plugin.XrDisplayAspectMode
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev58OsAndXrBoundaryTest {
    @Test
    fun `DisplayClassifier classifies Overlay #1 as EXTERNAL_DISPLAY only when debug simulated overlays allowed`() {
        val overlay1080p =
            DisplayDescriptor(
                displayId = 2,
                name = "Overlay #1",
                widthPx = 1920,
                heightPx = 1080,
                refreshHz = 60f,
                flags = DisplayClassifier.DISPLAY_FLAG_PRESENTATION,
                isInternalSink = false,
                isDirectExternalSink = false,
            )
        val overlaySbs =
            overlay1080p.copy(
                displayId = 3,
                widthPx = 3840,
                heightPx = 1080,
            )

        assertEquals(
            DisplayRole.EXTERNAL_DISPLAY,
            DisplayClassifier.classify(overlay1080p, allowDebugSimulatedOverlays = true),
        )
        assertEquals(
            DisplayRole.EXTERNAL_DISPLAY,
            DisplayClassifier.classify(overlaySbs, allowDebugSimulatedOverlays = true),
        )
        assertEquals(
            DisplayRole.VIRTUAL_OVERLAY,
            DisplayClassifier.classify(overlay1080p, allowDebugSimulatedOverlays = false),
        )
        assertEquals(
            DisplayRole.VIRTUAL_OVERLAY,
            DisplayClassifier.classify(overlaySbs, allowDebugSimulatedOverlays = false),
        )
    }

    @Test
    fun `XrSessionController timeout is 4500ms, guards stateJob mid-switch, restores aspect on exit, and toggles 2D for media`() =
        runBlocking {
            assertEquals(4_500L, SBS_MODE_SWITCH_TIMEOUT_MS)

            val xrStateFlow =
                MutableStateFlow<XrDeviceStateDto?>(
                    XrDeviceStateDto(isConnected = true, is3dSbsActive = true),
                )
            val sentCommands = mutableListOf<XrCommandDto>()
            val bridge = mockk<ExternalPluginBridge>(relaxed = true)
            every { bridge.xrState } returns xrStateFlow
            coEvery { bridge.sendXrCommand(any()) } answers {
                sentCommands += firstArg<XrCommandDto>()
                PluginCommandResultDto(ok = true)
            }
            val themeRepo = mockk<ThemePackRepository>(relaxed = true)
            every { themeRepo.observePreferences() } returns flowOf(LauncherPreferences())
            val sessionBus = CompanionSessionBus()
            sessionBus.updateState {
                it.copy(
                    activeExternalDisplayId = 2,
                    isExternalDisplaySbsWide = true,
                    isSession3dSbsActive = true,
                )
            }

            val controller = XrSessionController(bridge, themeRepo, sessionBus)
            controller.start()
            delay(100L)

            // 1. Media playback 2D override disables 3D SBS, then restores aspect + 3D SBS on exit.
            controller.setMediaPlayback2dOverride(true)
            delay(150L)
            assertFalse(sessionBus.state.value.isSession3dSbsActive)
            assertTrue(sentCommands.any { it.type == XrCommandDto.SET_3D_SBS && it.boolValue == false })

            sentCommands.clear()
            sessionBus.updateState { it.copy(isExternalDisplaySbsWide = false) }
            controller.setMediaPlayback2dOverride(false)
            delay(150L)
            assertTrue(sessionBus.state.value.isSession3dSbsActive)
            val aspectIdx =
                sentCommands.indexOfFirst {
                    it.type == XrCommandDto.SET_ASPECT_MODE && it.stringValue == XrDisplayAspectMode.STANDARD.name
                }
            val sbsEnableIdx = sentCommands.indexOfFirst { it.type == XrCommandDto.SET_3D_SBS && it.boolValue == true }
            assertTrue(aspectIdx >= 0 && sbsEnableIdx > aspectIdx)

            // 2. While sbsSwitchPendingUntilMs is active, stale plugin is3dSbsActive == false must not revert session state.
            xrStateFlow.value = XrDeviceStateDto(isConnected = true, is3dSbsActive = false)
            delay(150L)
            assertTrue(sessionBus.state.value.isSession3dSbsActive)

            // 3. onGameExited restores STANDARD aspect before SET_3D_SBS(true).
            sentCommands.clear()
            xrStateFlow.value = XrDeviceStateDto(isConnected = true, is3dSbsActive = true)
            sessionBus.updateState { it.copy(isExternalDisplaySbsWide = true) }
            delay(100L)
            val game = mockk<GameItem>(relaxed = true)
            controller.onGameLaunched(game = game, targetPackage = "com.test", launchIn3dSbs = false, ultraWideRequested = false)
            xrStateFlow.value = XrDeviceStateDto(isConnected = true, is3dSbsActive = false)
            sessionBus.updateState { it.copy(isExternalDisplaySbsWide = false) }
            delay(100L)

            controller.onGameExited()
            delay(150L)
            val exitAspectIdx =
                sentCommands.indexOfFirst {
                    it.type == XrCommandDto.SET_ASPECT_MODE && it.stringValue == XrDisplayAspectMode.STANDARD.name
                }
            val exitSbsIdx = sentCommands.indexOfFirst { it.type == XrCommandDto.SET_3D_SBS && it.boolValue == true }
            assertTrue(exitAspectIdx >= 0 && exitSbsIdx > exitAspectIdx)

            controller.stop()
        }

    @Test
    fun `KeyDispatchHelper remaps BUTTON_A to DPAD_CENTER before external display forwarding`() {
        val decision =
            KeyDispatchHelper.decide(
                keyCode = KeyEvent.KEYCODE_BUTTON_A,
                action = KeyEvent.ACTION_DOWN,
                repeatCount = 0,
                swapNintendoButtons = false,
                isCtrlPressed = false,
            )
        assertEquals(KeyDispatchDecision.RemapToDpadCenter, decision)
    }

    @Test
    fun `ConsoleNavStateSaver round-trips active tab, onboarding, and filter state`() {
        val original =
            ConsoleNavState(
                showOnboarding = false,
                activeTab = ConsoleTab.MEDIA,
                showFilterBar = true,
                settingsSection = ConsoleNavState.SECTION_JELLYFIN,
                returnToSettingsSection = ConsoleNavState.SECTION_JELLYFIN,
                lastTransitionForward = false,
            )
        val scope = SaverScope { true }
        val saved = with(ConsoleNavStateSaver) { scope.save(original) }
        assertNotNull(saved)
        val restored = ConsoleNavStateSaver.restore(saved!!)
        assertEquals(original, restored)
    }
}
