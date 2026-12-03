package dev.odindeck.launcher.core.display

import dev.odindeck.launcher.core.plugin.PluginId
import dev.odindeck.launcher.core.plugin.PluginRegistry
import dev.odindeck.launcher.data.telemetry.RetroArchPlayState
import dev.odindeck.launcher.data.telemetry.RetroArchUdpClient
import dev.odindeck.launcher.data.telemetry.TelemetryMath
import dev.odindeck.launcher.ui.ActiveDrawer
import dev.odindeck.launcher.ui.companion.shouldFinishCompanionHost
import dev.odindeck.launcher.ui.resolveActiveDrawerFocusTarget
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev14DualScreenAndDrawerFocusTest {
    @Test
    fun `DisplayClassifier separates Thor companion, VITURE external XR, and virtual overlays`() {
        val mainDisplay =
            DisplayDescriptor(
                displayId = 0,
                name = "Built-in Screen",
                widthPx = 1920,
                heightPx = 1080,
                refreshHz = 120f,
                flags = 0,
                isInternalSink = true,
                isDirectExternalSink = false,
            )
        val thorBottom =
            DisplayDescriptor(
                displayId = 1,
                name = "Secondary OLED",
                widthPx = 1240,
                heightPx = 1080,
                refreshHz = 60f,
                flags = 0,
                isInternalSink = true,
                isDirectExternalSink = false,
            )
        val vitureXr =
            DisplayDescriptor(
                displayId = 2,
                name = "VITURE Beast XR",
                widthPx = 1920,
                heightPx = 1080,
                refreshHz = 120f,
                flags = DisplayClassifier.DISPLAY_FLAG_PRESENTATION,
                isInternalSink = false,
                isDirectExternalSink = true,
            )
        val scrcpyOverlay =
            DisplayDescriptor(
                displayId = 3,
                name = "scrcpy Virtual",
                widthPx = 1240,
                heightPx = 1080,
                refreshHz = 60f,
                flags = DisplayClassifier.DISPLAY_FLAG_PRIVATE,
                isInternalSink = false,
                isDirectExternalSink = false,
            )

        assertEquals(DisplayRole.MAIN, DisplayClassifier.classify(mainDisplay, "AYN Thor Pro"))
        assertEquals(DisplayRole.BUILTIN_COMPANION, DisplayClassifier.classify(thorBottom, "AYN Thor Pro"))
        assertEquals(DisplayRole.EXTERNAL_DISPLAY, DisplayClassifier.classify(vitureXr, "AYN Odin 3 Pro"))
        assertEquals(DisplayRole.VIRTUAL_OVERLAY, DisplayClassifier.classify(scrcpyOverlay, "AYN Thor Pro"))

        val thorInventory = DisplayClassifier.buildInventory(listOf(mainDisplay, thorBottom, scrcpyOverlay), "AYN Thor Pro")
        assertEquals(1, thorInventory.selectedCompanion?.descriptor?.displayId)

        val xrInventory = DisplayClassifier.buildInventory(listOf(mainDisplay, vitureXr), "AYN Odin 3 Pro")
        assertNull(xrInventory.selectedCompanion)

        val overriddenXr = DisplayClassifier.buildInventory(listOf(mainDisplay, vitureXr), "AYN Odin 3 Pro", overrideDisplayId = 2)
        assertEquals(2, overriddenXr.selectedCompanion?.descriptor?.displayId)
    }

    @Test
    fun `DualScreenAutoYieldPolicy yields for dual-screen systems, packages, and user exclusions`() {
        assertTrue(DualScreenAutoYieldPolicy.shouldYield("nds", null))
        assertTrue(DualScreenAutoYieldPolicy.shouldYield("3ds", null))
        assertTrue(DualScreenAutoYieldPolicy.shouldYield("wiiu", null))
        assertTrue(DualScreenAutoYieldPolicy.shouldYield("android", "org.azahar_emu.azahar"))
        assertTrue(DualScreenAutoYieldPolicy.shouldYield("android", "org.citra.citra_emu"))
        assertTrue(DualScreenAutoYieldPolicy.shouldYield("android", "me.magnum.melonds"))
        assertTrue(DualScreenAutoYieldPolicy.shouldYield("android", "com.dsemu.drastic"))
        assertTrue(DualScreenAutoYieldPolicy.shouldYield("android", "info.cemu.cemu"))

        assertFalse(DualScreenAutoYieldPolicy.shouldYield("ps2", "xyz.aethersx2.android"))
        assertFalse(DualScreenAutoYieldPolicy.shouldYield("gba", "com.retroarch"))
        assertFalse(DualScreenAutoYieldPolicy.shouldYield("snes", null))

        val exclusions = setOf("ps2", "com.custom.emu")
        assertTrue(DualScreenAutoYieldPolicy.shouldYield("ps2", null, exclusions))
        assertTrue(DualScreenAutoYieldPolicy.shouldYield("arcade", "com.custom.emu", exclusions))
    }

    @Test
    fun `TelemetryMath normalizes microamp and milliamp fuel gauges into live watts`() {
        assertEquals(1850.0, TelemetryMath.normalizeCurrentMilliamps(-1_850_000), 0.001)
        assertEquals(1850.0, TelemetryMath.normalizeCurrentMilliamps(-1850), 0.001)
        assertEquals(7.4, TelemetryMath.computeWatts(-1_850_000, 4000), 0.001)
        assertEquals(7.4, TelemetryMath.computeWatts(-1850, 4000), 0.001)
        assertEquals(0.0, TelemetryMath.computeWatts(-1850, 0), 0.001)
        assertEquals(50, TelemetryMath.parseGpuBusyPercent("500 1000"))
        assertEquals(60f, TelemetryMath.parseSurfaceFlingerFps(listOf("16666666", "0\t1000000000\t0", "0\t1016666666\t0")) ?: 0f, 0.5f)
    }

    @Test
    fun `RetroArchUdpClient parses PLAYING, PAUSED, CONTENTLESS, and malformed replies`() {
        val playing = RetroArchUdpClient.parseStatusReply("GET_STATUS PLAYING super_nintendo,Super Metroid", version = "1.19.1")
        assertEquals(RetroArchPlayState.PLAYING, playing.state)
        assertEquals("super_nintendo", playing.system)
        assertEquals("Super Metroid", playing.contentName)
        assertEquals("1.19.1", playing.version)

        val paused = RetroArchUdpClient.parseStatusReply("GET_STATUS PAUSED n64,Ocarina of Time")
        assertEquals(RetroArchPlayState.PAUSED, paused.state)
        assertEquals("n64", paused.system)
        assertEquals("Ocarina of Time", paused.contentName)

        val contentless = RetroArchUdpClient.parseStatusReply("GET_STATUS CONTENTLESS")
        assertEquals(RetroArchPlayState.CONTENTLESS, contentless.state)

        val offline = RetroArchUdpClient.parseStatusReply("")
        assertEquals(RetroArchPlayState.OFFLINE, offline.state)

        val malformed = RetroArchUdpClient.parseStatusReply("GARBAGE_PAYLOAD")
        assertEquals(RetroArchPlayState.OFFLINE, malformed.state)
    }

    @Test
    fun `v1_1_0 to v1_2_0 plugin upgrade enables DUAL_SCREEN_COMPANION once and preserves opt-out`() {
        val existingV11 = setOf(PluginId.ROMM, PluginId.TAILSCALE)
        val firstUpgrade =
            PluginRegistry.resolveUpgradeDefaults(
                storedPluginIds = existingV11,
                legacyUsbAnywhereEnabled = false,
                dualScreenPluginMigrated = false,
            )
        assertTrue(PluginId.DUAL_SCREEN_COMPANION in firstUpgrade)
        assertTrue(PluginId.ROMM in firstUpgrade)

        val userOptedOut =
            PluginRegistry.resolveUpgradeDefaults(
                storedPluginIds = existingV11,
                legacyUsbAnywhereEnabled = false,
                dualScreenPluginMigrated = true,
            )
        assertFalse(PluginId.DUAL_SCREEN_COMPANION in userOptedOut)
        assertEquals(existingV11, userOptedOut)
    }

    @Test
    fun `resolveActiveDrawerFocusTarget handles single, simultaneous, and close-handoff transitions`() {
        assertNull(resolveActiveDrawerFocusTarget(showAppDrawer = false, showQuickDrawer = false, lastOpenedDrawer = null))
        assertEquals(
            ActiveDrawer.APPS,
            resolveActiveDrawerFocusTarget(showAppDrawer = true, showQuickDrawer = false, lastOpenedDrawer = ActiveDrawer.APPS),
        )
        assertEquals(
            ActiveDrawer.QUICK_CONSOLE,
            resolveActiveDrawerFocusTarget(showAppDrawer = false, showQuickDrawer = true, lastOpenedDrawer = ActiveDrawer.QUICK_CONSOLE),
        )
        assertEquals(
            ActiveDrawer.QUICK_CONSOLE,
            resolveActiveDrawerFocusTarget(showAppDrawer = true, showQuickDrawer = true, lastOpenedDrawer = ActiveDrawer.QUICK_CONSOLE),
        )
        assertEquals(
            ActiveDrawer.APPS,
            resolveActiveDrawerFocusTarget(showAppDrawer = true, showQuickDrawer = true, lastOpenedDrawer = ActiveDrawer.APPS),
        )
        assertEquals(
            ActiveDrawer.QUICK_CONSOLE,
            resolveActiveDrawerFocusTarget(showAppDrawer = false, showQuickDrawer = true, lastOpenedDrawer = ActiveDrawer.APPS),
        )
        assertEquals(
            ActiveDrawer.APPS,
            resolveActiveDrawerFocusTarget(showAppDrawer = true, showQuickDrawer = false, lastOpenedDrawer = ActiveDrawer.QUICK_CONSOLE),
        )
    }

    @Test
    fun `shouldAttachCompanionSurface prevents launch storm and enforces cooldown`() {
        // (a) Initial launch attaches cleanly
        assertTrue(
            shouldAttachCompanionSurface(
                targetDisplayId = 1,
                activeActivityDisplayId = null,
                activePresentationDisplayId = null,
                isPresentationShowing = false,
                nowMs = 100L,
                lastLaunchAttemptMs = 0L,
            ),
        )

        // (b) Once activeActivityDisplayId matches targetId, repeated refreshes never relaunch even past cooldown
        assertFalse(
            shouldAttachCompanionSurface(
                targetDisplayId = 1,
                activeActivityDisplayId = 1,
                activePresentationDisplayId = null,
                isPresentationShowing = false,
                nowMs = 10_000L,
                lastLaunchAttemptMs = 1_000L,
            ),
        )

        // (c) Cooldown suppresses rapid retries within 1500ms when not yet attached
        assertFalse(
            shouldAttachCompanionSurface(
                targetDisplayId = 1,
                activeActivityDisplayId = null,
                activePresentationDisplayId = null,
                isPresentationShowing = false,
                nowMs = 2_000L,
                lastLaunchAttemptMs = 1_000L,
            ),
        )

        // (d) Display ID change or detachment allows re-attach after cooldown
        assertTrue(
            shouldAttachCompanionSurface(
                targetDisplayId = 2,
                activeActivityDisplayId = 1,
                activePresentationDisplayId = null,
                isPresentationShowing = false,
                nowMs = 2_600L,
                lastLaunchAttemptMs = 1_000L,
            ),
        )
        assertTrue(
            shouldAttachCompanionSurface(
                targetDisplayId = 1,
                activeActivityDisplayId = null,
                activePresentationDisplayId = null,
                isPresentationShowing = false,
                nowMs = 2_600L,
                lastLaunchAttemptMs = 1_000L,
            ),
        )
    }

    @Test
    fun `resolveDesiredCompanionSurface maps modes to presentation, activity, or none`() {
        assertEquals(CompanionSurfaceKind.PRESENTATION, resolveDesiredCompanionSurface(CompanionMode.BROWSING, false))
        assertEquals(CompanionSurfaceKind.ACTIVITY, resolveDesiredCompanionSurface(CompanionMode.IN_GAME, true))
        assertEquals(CompanionSurfaceKind.NONE, resolveDesiredCompanionSurface(CompanionMode.YIELDED, true))
        assertEquals(CompanionSurfaceKind.NONE, resolveDesiredCompanionSurface(CompanionMode.DISCONNECTED, false))
        assertEquals(CompanionSurfaceKind.PRESENTATION, resolveDesiredCompanionSurface(CompanionMode.BLACKOUT, false))
        assertEquals(CompanionSurfaceKind.ACTIVITY, resolveDesiredCompanionSurface(CompanionMode.BLACKOUT, true))
    }

    @Test
    fun `shouldAttachCompanionSurface honors desired surface kind`() {
        assertFalse(
            shouldAttachCompanionSurface(1, null, null, false, 100L, 0L, CompanionSurfaceKind.NONE),
        )
        // Returning from IN_GAME to BROWSING ignores the lingering activity and attaches the Presentation.
        assertTrue(
            shouldAttachCompanionSurface(1, 1, null, false, 100L, 99L, CompanionSurfaceKind.PRESENTATION),
        )
        assertFalse(
            shouldAttachCompanionSurface(1, null, 1, true, 100L, 0L, CompanionSurfaceKind.PRESENTATION),
        )
        assertFalse(
            shouldAttachCompanionSurface(1, 1, null, false, 10_000L, 0L, CompanionSurfaceKind.ACTIVITY),
        )
    }

    @Test
    fun `shouldFinishCompanionHost closes activity on browsing and presentation on in-game`() {
        val browsing = CompanionDisplayState(mode = CompanionMode.BROWSING, activeCompanionDisplayId = 1)
        val inGame = CompanionDisplayState(mode = CompanionMode.IN_GAME, activeCompanionDisplayId = 1)
        assertTrue(shouldFinishCompanionHost(isActivityHost = true, state = browsing))
        assertFalse(shouldFinishCompanionHost(isActivityHost = true, state = inGame))
        assertFalse(shouldFinishCompanionHost(isActivityHost = false, state = browsing))
        assertTrue(shouldFinishCompanionHost(isActivityHost = false, state = inGame))
    }
}
