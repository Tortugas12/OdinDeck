package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.EXTERNAL_DISCONNECT_MODE_SWITCH_GRACE_MS
import dev.odindeck.launcher.core.display.EXTERNAL_DISCONNECT_UNIVERSAL_GRACE_MS
import dev.odindeck.launcher.core.display.XrDisplayModeSnapshot
import dev.odindeck.launcher.core.display.captureXrDisplayModeSnapshot
import dev.odindeck.launcher.core.display.resolveConnectDefaultCommands
import dev.odindeck.launcher.core.display.resolveExternalDisconnectGraceMs
import dev.odindeck.launcher.core.display.resolveRestoreCommands
import dev.odindeck.launcher.core.display.shouldHoldExternalDisplayDuringDisconnect
import dev.odindeck.plugin.Xr3DofMode
import dev.odindeck.plugin.XrCommandDto
import dev.odindeck.plugin.XrDeviceStateDto
import dev.odindeck.plugin.XrDisplayAspectMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev61XrGraceAndSnapshotTest {
    @Test
    fun `captureXrDisplayModeSnapshot captures SBS, 2D Standard, UltraWide 32_9, and 3DoF modes`() {
        val sbsSnapshot =
            captureXrDisplayModeSnapshot(
                xrState =
                    XrDeviceStateDto(
                        isConnected = true,
                        is3dSbsActive = true,
                        aspectMode = XrDisplayAspectMode.ULTRAWIDE_32_9,
                        threeDofMode = Xr3DofMode.ANCHOR,
                    ),
                isExternalDisplaySbsWide = true,
                ultraWidePrefEnabled = true,
            )
        assertEquals(
            XrDisplayModeSnapshot(
                is3dSbs = true,
                aspectMode = XrDisplayAspectMode.STANDARD,
                threeDofMode = Xr3DofMode.ANCHOR,
            ),
            sbsSnapshot,
        )

        val standard2d =
            captureXrDisplayModeSnapshot(
                xrState =
                    XrDeviceStateDto(
                        isConnected = true,
                        is3dSbsActive = false,
                        aspectMode = XrDisplayAspectMode.STANDARD,
                        threeDofMode = Xr3DofMode.SMOOTH_FOLLOW,
                    ),
                isExternalDisplaySbsWide = false,
                ultraWidePrefEnabled = false,
            )
        assertEquals(
            XrDisplayModeSnapshot(
                is3dSbs = false,
                aspectMode = XrDisplayAspectMode.STANDARD,
                threeDofMode = Xr3DofMode.SMOOTH_FOLLOW,
            ),
            standard2d,
        )

        val ultraWide =
            captureXrDisplayModeSnapshot(
                xrState =
                    XrDeviceStateDto(
                        isConnected = true,
                        is3dSbsActive = false,
                        aspectMode = XrDisplayAspectMode.ULTRAWIDE_32_9,
                        threeDofMode = Xr3DofMode.ZERO_DOF,
                    ),
                isExternalDisplaySbsWide = false,
                ultraWidePrefEnabled = false,
            )
        assertEquals(
            XrDisplayModeSnapshot(
                is3dSbs = false,
                aspectMode = XrDisplayAspectMode.ULTRAWIDE_32_9,
                threeDofMode = Xr3DofMode.ZERO_DOF,
            ),
            ultraWide,
        )
    }

    @Test
    fun `resolveConnectDefaultCommands emits STANDARD aspect, 3D SBS, and ANCHOR 3DoF when enabled`() {
        val commands =
            resolveConnectDefaultCommands(
                default3dSbsOnConnect = true,
                ultraWideEnabled = false,
                currentXrState =
                    XrDeviceStateDto(
                        isConnected = true,
                        is3dSbsActive = false,
                        threeDofMode = Xr3DofMode.ZERO_DOF,
                    ),
                isExternalDisplaySbsWide = false,
            )
        assertEquals(3, commands.size)
        assertEquals(XrCommandDto.SET_ASPECT_MODE, commands[0].type)
        assertEquals(XrDisplayAspectMode.STANDARD.name, commands[0].stringValue)
        assertEquals(XrCommandDto.SET_3D_SBS, commands[1].type)
        assertEquals(true, commands[1].boolValue)
        assertEquals(XrCommandDto.SET_3DOF_MODE, commands[2].type)
        assertEquals(Xr3DofMode.ANCHOR.name, commands[2].stringValue)

        assertTrue(
            resolveConnectDefaultCommands(
                default3dSbsOnConnect = false,
                ultraWideEnabled = false,
                currentXrState = XrDeviceStateDto(isConnected = true),
                isExternalDisplaySbsWide = false,
            ).isEmpty(),
        )
        assertTrue(
            resolveConnectDefaultCommands(
                default3dSbsOnConnect = true,
                ultraWideEnabled = true,
                currentXrState = XrDeviceStateDto(isConnected = true),
                isExternalDisplaySbsWide = false,
            ).isEmpty(),
        )
    }

    @Test
    fun `resolveRestoreCommands restores SBS+Anchor, 2D+Follow, UltraWide+0DoF, and no-ops when matching`() {
        val restoreSbsAnchor =
            resolveRestoreCommands(
                snapshot =
                    XrDisplayModeSnapshot(
                        is3dSbs = true,
                        aspectMode = XrDisplayAspectMode.STANDARD,
                        threeDofMode = Xr3DofMode.ANCHOR,
                    ),
                currentXrState =
                    XrDeviceStateDto(
                        isConnected = true,
                        is3dSbsActive = false,
                        aspectMode = XrDisplayAspectMode.STANDARD,
                        threeDofMode = Xr3DofMode.ZERO_DOF,
                    ),
                isExternalDisplaySbsWide = false,
            )
        assertEquals(
            listOf(XrCommandDto.SET_ASPECT_MODE, XrCommandDto.SET_3D_SBS, XrCommandDto.SET_3DOF_MODE),
            restoreSbsAnchor.map { it.type },
        )
        assertEquals(true, restoreSbsAnchor[1].boolValue)
        assertEquals(Xr3DofMode.ANCHOR.name, restoreSbsAnchor[2].stringValue)

        val restore2dFollow =
            resolveRestoreCommands(
                snapshot =
                    XrDisplayModeSnapshot(
                        is3dSbs = false,
                        aspectMode = XrDisplayAspectMode.STANDARD,
                        threeDofMode = Xr3DofMode.SMOOTH_FOLLOW,
                    ),
                currentXrState =
                    XrDeviceStateDto(
                        isConnected = true,
                        is3dSbsActive = true,
                        aspectMode = XrDisplayAspectMode.STANDARD,
                        threeDofMode = Xr3DofMode.ANCHOR,
                    ),
                isExternalDisplaySbsWide = true,
            )
        assertEquals(
            listOf(XrCommandDto.SET_3D_SBS, XrCommandDto.SET_3DOF_MODE),
            restore2dFollow.map { it.type },
        )
        assertEquals(false, restore2dFollow[0].boolValue)
        assertEquals(Xr3DofMode.SMOOTH_FOLLOW.name, restore2dFollow[1].stringValue)

        val restoreUltraWideOff =
            resolveRestoreCommands(
                snapshot =
                    XrDisplayModeSnapshot(
                        is3dSbs = false,
                        aspectMode = XrDisplayAspectMode.ULTRAWIDE_32_9,
                        threeDofMode = Xr3DofMode.ZERO_DOF,
                    ),
                currentXrState =
                    XrDeviceStateDto(
                        isConnected = true,
                        is3dSbsActive = false,
                        aspectMode = XrDisplayAspectMode.STANDARD,
                        threeDofMode = Xr3DofMode.ANCHOR,
                    ),
                isExternalDisplaySbsWide = false,
            )
        assertEquals(
            listOf(XrCommandDto.SET_ASPECT_MODE, XrCommandDto.SET_3DOF_MODE),
            restoreUltraWideOff.map { it.type },
        )
        assertEquals(XrDisplayAspectMode.ULTRAWIDE_32_9.name, restoreUltraWideOff[0].stringValue)
        assertEquals(Xr3DofMode.ZERO_DOF.name, restoreUltraWideOff[1].stringValue)

        val alreadyMatching =
            resolveRestoreCommands(
                snapshot =
                    XrDisplayModeSnapshot(
                        is3dSbs = true,
                        aspectMode = XrDisplayAspectMode.STANDARD,
                        threeDofMode = Xr3DofMode.ANCHOR,
                    ),
                currentXrState =
                    XrDeviceStateDto(
                        isConnected = true,
                        is3dSbsActive = true,
                        aspectMode = XrDisplayAspectMode.STANDARD,
                        threeDofMode = Xr3DofMode.ANCHOR,
                    ),
                isExternalDisplaySbsWide = true,
            )
        assertTrue(alreadyMatching.isEmpty())
    }

    @Test
    fun `external disconnect grace policy uses 3s universal and 5s mode-switch ceiling`() {
        assertEquals(
            EXTERNAL_DISCONNECT_UNIVERSAL_GRACE_MS,
            resolveExternalDisconnectGraceMs(
                isModeSwitchInProgress = false,
                nowMs = 1_000L,
                modeSwitchDeadlineMs = 6_000L,
            ),
        )
        assertEquals(
            EXTERNAL_DISCONNECT_MODE_SWITCH_GRACE_MS,
            resolveExternalDisconnectGraceMs(
                isModeSwitchInProgress = true,
                nowMs = 1_000L,
                modeSwitchDeadlineMs = 10_000L,
            ),
        )
        assertEquals(
            4_200L,
            resolveExternalDisconnectGraceMs(
                isModeSwitchInProgress = true,
                nowMs = 1_000L,
                modeSwitchDeadlineMs = 5_200L,
            ),
        )
        assertEquals(
            EXTERNAL_DISCONNECT_UNIVERSAL_GRACE_MS,
            resolveExternalDisconnectGraceMs(
                isModeSwitchInProgress = true,
                nowMs = 1_000L,
                modeSwitchDeadlineMs = 2_000L,
            ),
        )

        assertTrue(shouldHoldExternalDisplayDuringDisconnect(previousExternalDisplayId = 2, inventoryExternalDisplayId = null))
        assertFalse(
            shouldHoldExternalDisplayDuringDisconnect(
                previousExternalDisplayId = 2,
                inventoryExternalDisplayId = null,
                bypassGrace = true,
            ),
        )
        assertFalse(shouldHoldExternalDisplayDuringDisconnect(previousExternalDisplayId = null, inventoryExternalDisplayId = null))
        assertFalse(shouldHoldExternalDisplayDuringDisconnect(previousExternalDisplayId = 2, inventoryExternalDisplayId = 3))
    }
}
