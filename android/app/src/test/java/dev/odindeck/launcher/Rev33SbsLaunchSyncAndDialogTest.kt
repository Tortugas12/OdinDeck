package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.resolveSbsExitRestoreTarget
import dev.odindeck.launcher.core.display.resolveSbsLaunchSwitchNeeded
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Rev33SbsLaunchSyncAndDialogTest {
    @Test
    fun `resolveSbsLaunchSwitchNeeded returns true when 2D launcher targets 3D`() {
        assertTrue(
            resolveSbsLaunchSwitchNeeded(
                isXrConnected = true,
                isExternalDisplaySbsWide = false,
                pluginReportedSbsActive = false,
                target3dSbs = true,
            ),
        )
    }

    @Test
    fun `resolveSbsLaunchSwitchNeeded returns false when 2D launcher targets 2D`() {
        assertFalse(
            resolveSbsLaunchSwitchNeeded(
                isXrConnected = true,
                isExternalDisplaySbsWide = false,
                pluginReportedSbsActive = false,
                target3dSbs = false,
            ),
        )
    }

    @Test
    fun `resolveSbsLaunchSwitchNeeded returns true when 3D launcher targets 2D`() {
        assertTrue(
            resolveSbsLaunchSwitchNeeded(
                isXrConnected = true,
                isExternalDisplaySbsWide = true,
                pluginReportedSbsActive = true,
                target3dSbs = false,
            ),
        )
    }

    @Test
    fun `resolveSbsLaunchSwitchNeeded handles disconnected XR for matching 2D and mismatched SBS displays`() {
        assertFalse(
            resolveSbsLaunchSwitchNeeded(
                isXrConnected = false,
                isExternalDisplaySbsWide = false,
                pluginReportedSbsActive = false,
                target3dSbs = false,
            ),
        )
        assertTrue(
            resolveSbsLaunchSwitchNeeded(
                isXrConnected = false,
                isExternalDisplaySbsWide = true,
                pluginReportedSbsActive = false,
                target3dSbs = false,
            ),
        )
    }

    @Test
    fun `resolveSbsLaunchSwitchNeeded detects physical display drift when plugin reports 2D`() {
        assertTrue(
            resolveSbsLaunchSwitchNeeded(
                isXrConnected = true,
                isExternalDisplaySbsWide = true,
                pluginReportedSbsActive = false,
                target3dSbs = false,
            ),
        )
    }

    @Test
    fun `resolveSbsExitRestoreTarget forces 2D restore when user pressed physical 3D button in game`() {
        assertEquals(
            false,
            resolveSbsExitRestoreTarget(
                savedLauncherSbs = false,
                isExternalDisplaySbsWide = true,
                pluginReportedSbsActive = false,
            ),
        )
    }

    @Test
    fun `resolveSbsExitRestoreTarget returns null when 2D stayed 2D`() {
        assertNull(
            resolveSbsExitRestoreTarget(
                savedLauncherSbs = false,
                isExternalDisplaySbsWide = false,
                pluginReportedSbsActive = false,
            ),
        )
    }

    @Test
    fun `resolveSbsExitRestoreTarget restores 3D when 3D launcher ran a 2D game`() {
        assertEquals(
            true,
            resolveSbsExitRestoreTarget(
                savedLauncherSbs = true,
                isExternalDisplaySbsWide = false,
                pluginReportedSbsActive = false,
            ),
        )
    }

    @Test
    fun `resolveSbsExitRestoreTarget returns null when savedLauncherSbs is null`() {
        assertNull(
            resolveSbsExitRestoreTarget(
                savedLauncherSbs = null,
                isExternalDisplaySbsWide = true,
                pluginReportedSbsActive = true,
            ),
        )
    }
}
