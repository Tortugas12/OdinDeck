package dev.odindeck.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.odindeck.launcher.core.display.HandheldExternalMode
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.theme.ThemePack
import dev.odindeck.launcher.ui.QuickConsoleDrawerCallbacks
import dev.odindeck.launcher.ui.companion.SbsStereoViewport
import dev.odindeck.launcher.ui.components.Launch3dModeDialog
import dev.odindeck.launcher.ui.components.QuickConsoleDrawer
import dev.odindeck.launcher.ui.components.QuickConsoleXrUiState
import dev.odindeck.launcher.ui.theme.OdinDeckTheme
import dev.odindeck.plugin.Xr3DofMode
import dev.odindeck.plugin.XrCommandDto
import dev.odindeck.plugin.XrDeviceStateDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class XrConnectedUiTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val testTheme = ThemePack(id = "dark", name = "Dark")

    private fun baseXrState() =
        XrDeviceStateDto(
            isConnected = true,
            deviceName = "VITURE Beast",
            wearStatusSupported = true,
            isWorn = true,
            is3dSbsActive = false,
            threeDofMode = Xr3DofMode.ZERO_DOF,
            displaySizePercent = 100,
            displayDistanceLevel = 5,
            dimmingLevel = 4,
            isManualTransparent = false,
            isAutoTransparent = false,
        )

    @Test
    fun quickConsoleDrawer_connectedXr_rendersControlsAndDispatchesCommands() {
        val dispatchedCommands = mutableListOf<XrCommandDto>()
        val ultraWideToggles = mutableListOf<Boolean>()
        val glanceDownToggles = mutableListOf<Boolean>()
        val sbsDepthSteps = mutableListOf<Int>()

        var xrUi by mutableStateOf(
            QuickConsoleXrUiState(
                xrState = baseXrState(),
                ultraWideEnabled = false,
                handheldMode = HandheldExternalMode.COMPANION_DECK,
                glanceDownEnabled = true,
                sbsDepthStep = 1,
            ),
        )

        composeTestRule.setContent {
            OdinDeckTheme(themePack = testTheme) {
                Box(modifier = Modifier.fillMaxSize()) {
                    QuickConsoleDrawer(
                        visible = true,
                        tailscaleConnected = false,
                        quickActions = emptySet(),
                        activeDownloadCount = 0,
                        freeStorageBytes = 64L * 1024L * 1024L * 1024L,
                        xrUi = xrUi,
                        callbacks =
                            QuickConsoleDrawerCallbacks(
                                onToggleTailscale = {},
                                onWakePc = {},
                                onXrCommand = { dispatchedCommands += it },
                                onToggleUltraWide = { ultraWideToggles += it },
                                onToggleGlanceDown = { glanceDownToggles += it },
                                onSetSbsDepthStep = { sbsDepthSteps += it },
                                onCancelScrape = {},
                                onOpenDownloads = {},
                                onOpenStats = {},
                                onOpenSettings = {},
                                onOpenDeviceSettings = {},
                                onDismiss = {},
                            ),
                    )
                }
            }
        }

        // Default Device tab shows XR Quick tiles and dispatches commands.
        composeTestRule
            .onNodeWithText("Mode: 0DoF")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(
            XrCommandDto(XrCommandDto.SET_3DOF_MODE, stringValue = Xr3DofMode.ANCHOR.name),
            dispatchedCommands.last(),
        )
        composeTestRule
            .onNodeWithText("Transparent")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(
            XrCommandDto(XrCommandDto.SET_MANUAL_TRANSPARENT, boolValue = true),
            dispatchedCommands.last(),
        )
        composeTestRule
            .onNodeWithText("Ultrawide")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(listOf(true), ultraWideToggles)
        dispatchedCommands.clear()
        ultraWideToggles.clear()

        // Switch to XR & Displays rail tab for full VITURE Beast Controls.
        composeTestRule.onNodeWithContentDescription("XR & Displays").performClick()

        // Connected header and 3DoF mode pills render without raw enum names.
        composeTestRule.onNodeWithText("VITURE Beast Controls").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("0DoF").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Anchor").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Follow").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("ZERO_DOF").assertDoesNotExist()
        composeTestRule.onNodeWithText("SMOOTH_FOLLOW").assertDoesNotExist()

        // Switch 3DoF mode to Anchor and verify Recenter Anchor becomes available.
        composeTestRule.onNodeWithText("Anchor").performScrollTo().performClick()
        assertEquals(
            XrCommandDto(XrCommandDto.SET_3DOF_MODE, stringValue = Xr3DofMode.ANCHOR.name),
            dispatchedCommands.last(),
        )
        composeTestRule.runOnIdle {
            xrUi = xrUi.copy(xrState = xrUi.xrState.copy(threeDofMode = Xr3DofMode.ANCHOR))
        }
        composeTestRule
            .onNodeWithText("Recenter Anchor")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(XrCommandDto(XrCommandDto.RECENTER_DOF), dispatchedCommands.last())

        // Toggle 3D SBS on and verify 3D SBS Depth stepper appears and steps.
        composeTestRule.onNodeWithText("3D SBS (3840×1080)").performScrollTo().performClick()
        assertEquals(
            XrCommandDto(XrCommandDto.SET_3D_SBS, boolValue = true),
            dispatchedCommands.last(),
        )
        composeTestRule.runOnIdle {
            xrUi = xrUi.copy(xrState = xrUi.xrState.copy(is3dSbsActive = true))
        }
        composeTestRule.onNodeWithText("3D SBS Depth").performScrollTo().assertIsDisplayed()
        composeTestRule
            .onAllNodesWithText("+")[0]
            .performScrollTo()
            .performClick()
        assertEquals(listOf(2), sbsDepthSteps)

        // UltraWide 32:9 toggle.
        composeTestRule.onNodeWithText("UltraWide 32:9").performScrollTo().performClick()
        assertEquals(listOf(true), ultraWideToggles)

        // Screen Size & Distance steppers (order: 3D SBS Depth [0], Display Size [1], Distance [2], Dimming [3]).
        composeTestRule
            .onAllNodesWithText("+")[1]
            .performScrollTo()
            .performClick()
        assertEquals(
            XrCommandDto(XrCommandDto.SET_DISPLAY_SIZE, intValue = 110),
            dispatchedCommands.last(),
        )

        composeTestRule
            .onAllNodesWithText("−")[2]
            .performScrollTo()
            .performClick()
        assertEquals(
            XrCommandDto(XrCommandDto.SET_DISPLAY_DISTANCE, intValue = 4),
            dispatchedCommands.last(),
        )

        // Lens Tint controls: Glance-Down toggle, Instant Clear Lenses, and Dimming stepper.
        composeTestRule.onNodeWithText("Auto-Transparency (Glance-Down)").performScrollTo().performClick()
        assertEquals(listOf(false), glanceDownToggles)

        composeTestRule.onNodeWithText("Instant Clear Lenses").performScrollTo().performClick()
        assertEquals(
            XrCommandDto(XrCommandDto.SET_MANUAL_TRANSPARENT, boolValue = true),
            dispatchedCommands.last(),
        )

        composeTestRule
            .onAllNodesWithText("+")[3]
            .performScrollTo()
            .performClick()
        assertEquals(
            XrCommandDto(XrCommandDto.SET_DIMMING_LEVEL, intValue = 5),
            dispatchedCommands.last(),
        )
    }

    @Test
    fun launch3dModeDialog_rendersOptionsAndInvokesCallbacks() {
        val launches = mutableListOf<Pair<Boolean, Boolean>>()
        var dismissed = false
        val game =
            GameItem(
                id = "3ds-samus",
                remoteId = "3ds-samus",
                platformId = "3ds",
                platformSlug = "3ds",
                sourceType = SourceType.LOCAL_ROM,
                title = "Metroid: Samus Returns",
                sortTitle = "Metroid: Samus Returns",
                isInstalled = true,
            )

        composeTestRule.setContent {
            OdinDeckTheme(themePack = testTheme) {
                Launch3dModeDialog(
                    game = game,
                    onLaunch = { use3dSbs, rememberChoice -> launches += use3dSbs to rememberChoice },
                    onDismiss = { dismissed = true },
                )
            }
        }

        composeTestRule.onNodeWithText("Choose Display Mode — Metroid: Samus Returns").assertIsDisplayed()
        composeTestRule.onNodeWithText("Launch in 2D (Default)").assertIsDisplayed().performClick()
        assertEquals(listOf(false to false), launches)

        composeTestRule.onNodeWithText("Remember choice for this game").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithText("Launch in 3D SBS (3840×1080)").assertIsDisplayed().performClick()
        assertEquals(listOf(false to false, true to true), launches)

        composeTestRule.onNodeWithText("Cancel").assertIsDisplayed().performClick()
        assertTrue(dismissed)
    }

    @Test
    fun sbsStereoViewport_renders2dAndActive3dSbsWithoutCrash() {
        var active by mutableStateOf(false)
        var depthStep by mutableStateOf(0)

        composeTestRule.setContent {
            OdinDeckTheme(themePack = testTheme) {
                SbsStereoViewport(
                    active = active,
                    depthStep = depthStep,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Text("Stereo Content")
                    }
                }
            }
        }

        composeTestRule.onNodeWithText("Stereo Content").assertIsDisplayed()

        composeTestRule.runOnIdle {
            active = true
            depthStep = 2
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Stereo Content").assertIsDisplayed()
    }
}
