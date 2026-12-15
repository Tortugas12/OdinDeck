package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.CompanionSessionBus
import dev.odindeck.launcher.core.display.XrSessionController
import dev.odindeck.launcher.core.plugin.ExternalPluginBridge
import dev.odindeck.launcher.data.jellyfin.JellyfinAuthManager
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaType
import dev.odindeck.launcher.data.jellyfin.JellyfinPlaybackPlan
import dev.odindeck.launcher.data.jellyfin.JellyfinPlaybackSessionStore
import dev.odindeck.launcher.data.jellyfin.JellyfinRepository
import dev.odindeck.launcher.data.jellyfin.JellyfinResult
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.data.theme.ThemePackRepository
import dev.odindeck.launcher.ui.input.shouldRecoverOverlayFocus
import dev.odindeck.launcher.ui.jellyfin.JellyfinViewModel
import dev.odindeck.plugin.PluginCommandResultDto
import dev.odindeck.plugin.Xr3DofMode
import dev.odindeck.plugin.XrCommandDto
import dev.odindeck.plugin.XrDeviceStateDto
import dev.odindeck.plugin.XrDisplayAspectMode
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev61JellyfinSessionAndPlayerFocusTest {
    private val sampleItem =
        JellyfinMediaItem(
            id = "movie-42",
            title = "Blade Runner 2049",
            type = JellyfinMediaType.MOVIE,
        )

    private val samplePlan =
        JellyfinPlaybackPlan(
            itemId = "movie-42",
            mediaSourceId = "src-1",
            playSessionId = "sess-1",
            streamUrl = "https://jellyfin.local/Videos/movie-42/stream",
            isDirectPlay = true,
            isHls = false,
            resumePositionMs = 12_000L,
            hlsFallbackUrl = "https://jellyfin.local/Videos/movie-42/master.m3u8",
        )

    @Test
    fun `JellyfinPlaybackSessionStore survives across separate JellyfinViewModel instances`() =
        runBlocking {
            val sharedStore = JellyfinPlaybackSessionStore()
            val authManager = mockk<JellyfinAuthManager>(relaxed = true)
            every { authManager.observeConfig() } returns flowOf(null)
            val repository = mockk<JellyfinRepository>(relaxed = true)
            coEvery { repository.resolvePlaybackPlan("movie-42", any()) } returns JellyfinResult.Success(samplePlan)
            val themeRepo = mockk<ThemePackRepository>(relaxed = true)

            val firstVm = JellyfinViewModel(authManager, repository, themeRepo, Dispatchers.Unconfined, sharedStore)
            firstVm.startPlayback(sampleItem, startOver = false)

            assertEquals(samplePlan, sharedStore.activePlaybackPlan.value)
            assertEquals(sampleItem, sharedStore.activePlaybackItem.value)

            // Simulate Activity recreation creating a brand-new ViewModel wired to the same @Singleton store.
            val recreatedVm = JellyfinViewModel(authManager, repository, themeRepo, Dispatchers.Unconfined, sharedStore)
            assertEquals(samplePlan, recreatedVm.activePlaybackPlan.value)
            assertEquals(sampleItem, recreatedVm.activePlaybackItem.value)

            recreatedVm.clearPlayback()
            assertNull(sharedStore.activePlaybackPlan.value)
            assertNull(sharedStore.activePlaybackItem.value)
            assertNull(firstVm.activePlaybackPlan.value)
        }

    @Test
    fun xrSessionControllerSwitchesSbsTo2dOnPlaybackAndRestoresOnClear() =
        runBlocking {
            val xrStateFlow =
                MutableStateFlow<XrDeviceStateDto?>(
                    XrDeviceStateDto(
                        isConnected = true,
                        is3dSbsActive = true,
                        aspectMode = XrDisplayAspectMode.STANDARD,
                        threeDofMode = Xr3DofMode.ANCHOR,
                    ),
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
            val playbackStore = JellyfinPlaybackSessionStore()

            val controller = XrSessionController(bridge, themeRepo, sessionBus, playbackStore)
            controller.start()
            delay(100L)

            // 1. Starting Jellyfin playback switches XR from 3D SBS -> 2D without needing an Activity DisposableEffect.
            playbackStore.startSession(samplePlan, sampleItem)
            delay(150L)
            assertFalse(sessionBus.state.value.isSession3dSbsActive)
            assertTrue(sentCommands.any { it.type == XrCommandDto.SET_3D_SBS && it.boolValue == false })

            // 2. While activePlaybackPlan remains set (e.g. during ExternalMainActivity recreation on 2D display),
            //    SBS must NOT be re-enabled.
            sentCommands.clear()
            xrStateFlow.value =
                XrDeviceStateDto(
                    isConnected = true,
                    is3dSbsActive = false,
                    aspectMode = XrDisplayAspectMode.STANDARD,
                    threeDofMode = Xr3DofMode.ZERO_DOF,
                )
            sessionBus.updateState { it.copy(activeExternalDisplayId = 3, isExternalDisplaySbsWide = false) }
            delay(150L)
            assertFalse(sessionBus.state.value.isSession3dSbsActive)
            assertFalse(sentCommands.any { it.type == XrCommandDto.SET_3D_SBS && it.boolValue == true })

            // 3. Clearing the playback session restores the full pre-launch XrDisplayModeSnapshot (STANDARD + SBS + ANCHOR).
            playbackStore.clearSession()
            delay(150L)
            assertTrue(sessionBus.state.value.isSession3dSbsActive)
            val aspectIdx =
                sentCommands.indexOfFirst {
                    it.type == XrCommandDto.SET_ASPECT_MODE && it.stringValue == XrDisplayAspectMode.STANDARD.name
                }
            val sbsEnableIdx = sentCommands.indexOfFirst { it.type == XrCommandDto.SET_3D_SBS && it.boolValue == true }
            val dofIdx =
                sentCommands.indexOfFirst {
                    it.type == XrCommandDto.SET_3DOF_MODE && it.stringValue == Xr3DofMode.ANCHOR.name
                }
            assertTrue(aspectIdx >= 0 && sbsEnableIdx > aspectIdx)
            assertTrue(dofIdx > sbsEnableIdx)

            controller.stop()
        }

    @Test
    fun `JellyfinPlayerOverlay focus recovery predicates cover HUD-visible, HUD-hidden, and track picker states`() {
        // HUD visible or HUD hidden (track picker closed), player lost focus, recovery epoch bumped -> recover.
        assertTrue(
            shouldRecoverOverlayFocus(
                isVisible = true,
                isActiveLayer = true,
                recoveryEpoch = 1,
                layerHasFocus = false,
            ),
        )
        // Player already has focus -> no redundant recovery.
        assertFalse(
            shouldRecoverOverlayFocus(
                isVisible = true,
                isActiveLayer = true,
                recoveryEpoch = 2,
                layerHasFocus = true,
            ),
        )
        // Track picker modal is active (!showTrackPicker == false) -> player root must not steal focus.
        assertFalse(
            shouldRecoverOverlayFocus(
                isVisible = true,
                isActiveLayer = false,
                recoveryEpoch = 2,
                layerHasFocus = false,
            ),
        )
        // Initial epoch 0 -> no spurious recovery before gamepad wake event.
        assertFalse(
            shouldRecoverOverlayFocus(
                isVisible = true,
                isActiveLayer = true,
                recoveryEpoch = 0,
                layerHasFocus = false,
            ),
        )
    }
}
