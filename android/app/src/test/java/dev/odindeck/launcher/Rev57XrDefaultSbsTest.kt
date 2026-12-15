package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.XrLaunchPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Rev57XrDefaultSbsTest {
    @Test
    fun `shouldAutoEnable3dSbsOnConnect returns true on connect edge when enabled and eligible`() {
        assertTrue(
            XrLaunchPolicy.shouldAutoEnable3dSbsOnConnect(
                wasConnected = false,
                isConnected = true,
                default3dSbsOnConnect = true,
                ultraWideEnabled = false,
                hasActiveGame = false,
                isAlreadySbsWide = false,
                pluginAlreadySbs = false,
            ),
        )
    }

    @Test
    fun `shouldAutoEnable3dSbsOnConnect returns false when already connected to preserve manual 2D override`() {
        assertFalse(
            XrLaunchPolicy.shouldAutoEnable3dSbsOnConnect(
                wasConnected = true,
                isConnected = true,
                default3dSbsOnConnect = true,
                ultraWideEnabled = false,
                hasActiveGame = false,
                isAlreadySbsWide = false,
                pluginAlreadySbs = false,
            ),
        )
    }

    @Test
    fun `shouldAutoEnable3dSbsOnConnect returns false when preference disabled, ultrawide active, game active, or already in SBS`() {
        assertFalse(
            XrLaunchPolicy.shouldAutoEnable3dSbsOnConnect(
                wasConnected = false,
                isConnected = true,
                default3dSbsOnConnect = false,
                ultraWideEnabled = false,
                hasActiveGame = false,
                isAlreadySbsWide = false,
                pluginAlreadySbs = false,
            ),
        )
        assertFalse(
            XrLaunchPolicy.shouldAutoEnable3dSbsOnConnect(
                wasConnected = false,
                isConnected = true,
                default3dSbsOnConnect = true,
                ultraWideEnabled = true,
                hasActiveGame = false,
                isAlreadySbsWide = false,
                pluginAlreadySbs = false,
            ),
        )
        assertFalse(
            XrLaunchPolicy.shouldAutoEnable3dSbsOnConnect(
                wasConnected = false,
                isConnected = true,
                default3dSbsOnConnect = true,
                ultraWideEnabled = false,
                hasActiveGame = true,
                isAlreadySbsWide = false,
                pluginAlreadySbs = false,
            ),
        )
        assertFalse(
            XrLaunchPolicy.shouldAutoEnable3dSbsOnConnect(
                wasConnected = false,
                isConnected = true,
                default3dSbsOnConnect = true,
                ultraWideEnabled = false,
                hasActiveGame = false,
                isAlreadySbsWide = true,
                pluginAlreadySbs = true,
            ),
        )
    }

    @Test
    fun `shouldDisplaySyncRevertStaleSbs suppresses revert while SBS switch is pending and reverts once expired`() {
        assertFalse(
            XrLaunchPolicy.shouldDisplaySyncRevertStaleSbs(
                isExternalDisplaySbsWide = false,
                pluginReportedSbsActive = true,
                isSbsSwitchPending = true,
            ),
        )
        assertTrue(
            XrLaunchPolicy.shouldDisplaySyncRevertStaleSbs(
                isExternalDisplaySbsWide = false,
                pluginReportedSbsActive = true,
                isSbsSwitchPending = false,
            ),
        )
        assertFalse(
            XrLaunchPolicy.shouldDisplaySyncRevertStaleSbs(
                isExternalDisplaySbsWide = true,
                pluginReportedSbsActive = true,
                isSbsSwitchPending = false,
            ),
        )
    }
}
