package dev.odindeck.launcher

import dev.odindeck.launcher.data.drivers.DriverCompatibility
import dev.odindeck.launcher.data.drivers.GpuDriverInstallRecord
import dev.odindeck.launcher.data.drivers.GpuDriverRelease
import dev.odindeck.launcher.ui.BackEffect
import dev.odindeck.launcher.ui.ConsoleNavReducer
import dev.odindeck.launcher.ui.ConsoleNavState
import dev.odindeck.launcher.ui.ConsoleTab
import dev.odindeck.launcher.ui.DriverFilterTab
import dev.odindeck.launcher.ui.TabDestination
import dev.odindeck.launcher.ui.filterGpuDriverReleases
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev41GpuDriverNavTest {
    @Test
    fun `openGpuDriverManager pushes destination, hides HUD, and pops cleanly on Back`() {
        val initial =
            ConsoleNavReducer.openSettings(
                ConsoleNavState(activeTab = ConsoleTab.HOME),
                ConsoleNavState.SECTION_EMULATORS,
            )
        val opened = ConsoleNavReducer.openGpuDriverManager(initial)

        assertEquals(TabDestination.GpuDriverManager, opened.currentDestination)
        assertFalse(opened.isSettingsOpen)
        assertFalse(opened.isHudVisible)
        assertFalse(opened.supportsFilterBar)
        assertEquals("gpu_driver_manager", opened.screenKey)

        val back = ConsoleNavReducer.onBack(opened, hasModalOpen = false)
        assertEquals(BackEffect.POPPED_SUBSCREEN, back.effect)
        assertEquals(TabDestination.Root(ConsoleTab.HOME), back.state.currentDestination)
        assertTrue(back.state.isHudVisible)
    }

    @Test
    fun `filterGpuDriverReleases respects filter tabs and opt-in untagged toggle`() {
        val rec = release("r1", DriverCompatibility.RECOMMENDED)
        val comp = release("r2", DriverCompatibility.COMPATIBLE)
        val untagged = release("r3", DriverCompatibility.UNTAGGED)
        val incompat = release("r4", DriverCompatibility.INCOMPATIBLE)
        val all = listOf(rec, comp, untagged, incompat)
        val history =
            listOf(
                GpuDriverInstallRecord(
                    releaseId = "r2",
                    feedId = "feed",
                    assetName = "r2.zip",
                    tagName = "v2",
                    targetEmulatorPackage = "dev.eden.eden_emulator",
                    installedPath = "/sdcard/r2.zip",
                ),
            )

        assertEquals(
            listOf("r1"),
            filterGpuDriverReleases(all, history, DriverFilterTab.RECOMMENDED, showUntagged = false).map { it.id },
        )
        assertEquals(
            listOf("r1", "r3"),
            filterGpuDriverReleases(all, history, DriverFilterTab.RECOMMENDED, showUntagged = true).map { it.id },
        )
        assertEquals(
            listOf("r1", "r2"),
            filterGpuDriverReleases(all, history, DriverFilterTab.COMPATIBLE, showUntagged = false).map { it.id },
        )
        assertEquals(
            listOf("r2"),
            filterGpuDriverReleases(all, history, DriverFilterTab.INSTALLED, showUntagged = false).map { it.id },
        )
        assertEquals(
            listOf("r1", "r2", "r3", "r4"),
            filterGpuDriverReleases(all, history, DriverFilterTab.ALL, showUntagged = true).map { it.id },
        )
    }

    private fun release(
        id: String,
        compatibility: DriverCompatibility,
    ): GpuDriverRelease =
        GpuDriverRelease(
            id = id,
            feedId = "feed",
            feedRepo = "owner/repo",
            tagName = id,
            title = id,
            assetName = "$id.zip",
            downloadUrl = "https://example.test/$id.zip",
            sizeBytes = 1024L,
            publishedAt = "2026-12-10T00:00:00Z",
            compatibility = compatibility,
        )
}
