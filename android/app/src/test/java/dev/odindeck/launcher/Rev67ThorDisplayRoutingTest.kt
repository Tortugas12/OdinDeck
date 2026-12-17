package dev.odindeck.launcher

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.view.Display
import dev.odindeck.launcher.core.display.ClassifiedDisplay
import dev.odindeck.launcher.core.display.CompanionDisplayState
import dev.odindeck.launcher.core.display.DisplayClassifier
import dev.odindeck.launcher.core.display.DisplayDescriptor
import dev.odindeck.launcher.core.display.DisplayOrchestrator
import dev.odindeck.launcher.core.display.DisplayRole
import dev.odindeck.launcher.core.display.ExternalAppSessionCoordinator
import dev.odindeck.launcher.core.display.ExternalDisplayKind
import dev.odindeck.launcher.core.display.UsbDisplayDetector
import dev.odindeck.launcher.core.display.XrSessionController
import dev.odindeck.launcher.core.display.enterExternalAppMode
import dev.odindeck.launcher.core.display.isDoubleWideSbsDisplay
import dev.odindeck.launcher.core.display.resolveCompanionTargetDisplayId
import dev.odindeck.launcher.core.display.resolveLaunchTargetDisplayId
import dev.odindeck.launcher.core.display.resolvePhysicalDisplayDimensions
import dev.odindeck.launcher.core.display.shouldAllowBuiltInCompanion
import dev.odindeck.launcher.core.display.shouldForceHandheldOledBlack
import dev.odindeck.launcher.core.model.GameItem
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class Rev67ThorDisplayRoutingTest {
    private val thorMain =
        DisplayDescriptor(
            displayId = 0,
            name = "Built-in Screen",
            widthPx = 1920,
            heightPx = 1080,
            refreshHz = 120f,
            flags = 0,
            isInternalSink = true,
            isDirectExternalSink = null,
        )

    private val thorBottom =
        DisplayDescriptor(
            displayId = 4,
            name = "Screen-2",
            widthPx = 1240,
            heightPx = 1080,
            refreshHz = 120f,
            flags = DisplayClassifier.DISPLAY_FLAG_PRESENTATION,
            isInternalSink = true,
            isDirectExternalSink = null,
        )

    @Test
    fun `Thor standalone 2-display classifies main and built-in companion without external`() {
        val inventory =
            DisplayClassifier.buildInventory(
                descriptors = listOf(thorMain, thorBottom),
                deviceModel = "AYN Thor Pro",
            )

        assertEquals(DisplayRole.MAIN, DisplayClassifier.classify(thorMain, "AYN Thor Pro"))
        assertEquals(DisplayRole.BUILTIN_COMPANION, DisplayClassifier.classify(thorBottom, "AYN Thor Pro"))
        assertEquals(4, inventory.selectedCompanion?.descriptor?.displayId)
        assertNull(inventory.selectedExternal)
        assertEquals(ExternalDisplayKind.NONE, inventory.externalKind)
    }

    @Test
    fun `Thor 3-display classifies DP Screen with Qualcomm isInternalSink as EXTERNAL_DISPLAY VITURE_BEAST`() {
        val dpGlasses =
            DisplayDescriptor(
                displayId = 12,
                name = "DP Screen",
                widthPx = 1920,
                heightPx = 1200,
                refreshHz = 60f,
                flags = DisplayClassifier.DISPLAY_FLAG_PRESENTATION,
                isInternalSink = true,
                isDirectExternalSink = null,
            )

        val inventory =
            DisplayClassifier.buildInventory(
                descriptors = listOf(thorMain, thorBottom, dpGlasses),
                deviceModel = "AYN Thor Pro",
                attachedUsbVidPids = setOf(UsbDisplayDetector.VITURE_USB_VENDOR_ID to 0x1201),
            )

        assertEquals(DisplayRole.EXTERNAL_DISPLAY, DisplayClassifier.classify(dpGlasses, "AYN Thor Pro"))
        assertEquals(4, inventory.selectedCompanion?.descriptor?.displayId)
        assertEquals(12, inventory.selectedExternal?.descriptor?.displayId)
        assertEquals(ExternalDisplayKind.VITURE_BEAST, inventory.externalKind)
    }

    @Test
    fun `Thor 3-display SBS 3840x1080 resolves dynamically across monotonic display ID bounces`() {
        val vitureVidPid = setOf(UsbDisplayDetector.VITURE_USB_VENDOR_ID to 0x1201)
        for (dynamicId in listOf(12, 13, 14)) {
            val sbsGlasses =
                DisplayDescriptor(
                    displayId = dynamicId,
                    name = "DP Screen",
                    widthPx = 3840,
                    heightPx = 1080,
                    refreshHz = 60f,
                    flags = DisplayClassifier.DISPLAY_FLAG_PRESENTATION,
                    isInternalSink = true,
                    isDirectExternalSink = null,
                )
            val inventory =
                DisplayClassifier.buildInventory(
                    descriptors = listOf(thorMain, thorBottom, sbsGlasses),
                    deviceModel = "AYN Thor Pro",
                    attachedUsbVidPids = vitureVidPid,
                )

            assertEquals(DisplayRole.EXTERNAL_DISPLAY, DisplayClassifier.classify(sbsGlasses, "AYN Thor Pro"))
            assertEquals(dynamicId, inventory.selectedExternal?.descriptor?.displayId)
            assertEquals(4, inventory.selectedCompanion?.descriptor?.displayId)
            assertTrue(isDoubleWideSbsDisplay(sbsGlasses.widthPx, sbsGlasses.heightPx))
        }
    }

    @Test
    fun `Thor classifies generic TV monitor dock and full-HD displays with isInternalSink as EXTERNAL_DISPLAY`() {
        val candidates =
            listOf(
                DisplayDescriptor(7, "Living Room TV", 3840, 2160, 60f, 8, isInternalSink = true, isDirectExternalSink = null),
                DisplayDescriptor(8, "Dell Monitor", 2560, 1440, 60f, 8, isInternalSink = true, isDirectExternalSink = null),
                DisplayDescriptor(9, "USB-C Dock", 1920, 1080, 60f, 8, isInternalSink = true, isDirectExternalSink = null),
                DisplayDescriptor(10, "Built-in Output", 1920, 1080, 60f, 8, isInternalSink = true, isDirectExternalSink = null),
                DisplayDescriptor(11, "Secondary Display", 1920, 1080, 60f, 8, isInternalSink = true, isDirectExternalSink = null),
            )

        candidates.forEach { descriptor ->
            assertEquals(
                "Expected ${descriptor.name} to classify as EXTERNAL_DISPLAY",
                DisplayRole.EXTERNAL_DISPLAY,
                DisplayClassifier.classify(descriptor, "AYN Thor Pro"),
            )
        }

        val narrowSecondaryName =
            DisplayDescriptor(5, "Secondary OLED", 1600, 1080, 60f, 8, isInternalSink = true, isDirectExternalSink = null)
        assertEquals(DisplayRole.BUILTIN_COMPANION, DisplayClassifier.classify(narrowSecondaryName, "AYN Thor Pro"))
    }

    @Test
    fun `Odin 3 Pro single handheld plus external display behavior is preserved`() {
        val odinMain = thorMain.copy(name = "Built-in Screen")
        val dpGlasses =
            DisplayDescriptor(
                displayId = 6,
                name = "DP Screen",
                widthPx = 1920,
                heightPx = 1200,
                refreshHz = 60f,
                flags = DisplayClassifier.DISPLAY_FLAG_PRESENTATION,
                isInternalSink = true,
                isDirectExternalSink = null,
            )

        val inventory =
            DisplayClassifier.buildInventory(
                descriptors = listOf(odinMain, dpGlasses),
                deviceModel = "AYN Odin 3 Pro",
                attachedUsbVidPids = setOf(UsbDisplayDetector.VITURE_USB_VENDOR_ID to 0x1201),
            )

        assertNull(inventory.selectedCompanion)
        assertEquals(6, inventory.selectedExternal?.descriptor?.displayId)
        assertEquals(ExternalDisplayKind.VITURE_BEAST, inventory.externalKind)
    }

    @Test
    fun `resolvePhysicalDisplayDimensions swaps on 90 and 270 rotation and ignores poisoned fallback`() {
        assertEquals(
            1920 to 1080,
            resolvePhysicalDisplayDimensions(
                physicalWidthPx = 1920,
                physicalHeightPx = 1080,
                rotation = 0,
                fallbackWidthPx = 1240,
                fallbackHeightPx = 1080,
            ),
        )
        assertEquals(
            1920 to 1080,
            resolvePhysicalDisplayDimensions(
                physicalWidthPx = 1080,
                physicalHeightPx = 1920,
                rotation = 1,
                fallbackWidthPx = 1240,
                fallbackHeightPx = 1080,
            ),
        )
        assertEquals(
            1920 to 1080,
            resolvePhysicalDisplayDimensions(
                physicalWidthPx = 1080,
                physicalHeightPx = 1920,
                rotation = 3,
                fallbackWidthPx = 1240,
                fallbackHeightPx = 1080,
            ),
        )
        assertEquals(
            1240 to 1080,
            resolvePhysicalDisplayDimensions(
                physicalWidthPx = 1240,
                physicalHeightPx = 1080,
                rotation = 2,
                fallbackWidthPx = 0,
                fallbackHeightPx = 0,
            ),
        )
        assertEquals(
            1920 to 1200,
            resolvePhysicalDisplayDimensions(
                physicalWidthPx = 0,
                physicalHeightPx = 0,
                rotation = 1,
                fallbackWidthPx = 1920,
                fallbackHeightPx = 1200,
            ),
        )
    }

    @Test
    fun `shouldAllowBuiltInCompanion keeps Thor bottom OLED active in 3-display mode`() {
        val companion = ClassifiedDisplay(thorBottom, DisplayRole.BUILTIN_COMPANION)
        val external =
            ClassifiedDisplay(
                DisplayDescriptor(12, "DP Screen", 1920, 1200, 60f, 8, true, null),
                DisplayRole.EXTERNAL_DISPLAY,
            )
        val overriddenExternalAsCompanion =
            ClassifiedDisplay(
                DisplayDescriptor(9, "HDMI Monitor", 1920, 1080, 60f, 8, null, true),
                DisplayRole.EXTERNAL_DISPLAY,
            )

        assertTrue(shouldAllowBuiltInCompanion(true, true, companion, null))
        assertTrue(shouldAllowBuiltInCompanion(true, true, companion, external))
        assertFalse(shouldAllowBuiltInCompanion(true, true, overriddenExternalAsCompanion, external))
        assertFalse(shouldAllowBuiltInCompanion(false, true, companion, external))
        assertFalse(shouldAllowBuiltInCompanion(true, false, companion, external))
        assertFalse(shouldAllowBuiltInCompanion(true, true, null, external))
    }

    @Test
    fun `shouldForceHandheldOledBlack is true only when both external and companion displays are active`() {
        assertTrue(
            shouldForceHandheldOledBlack(
                CompanionDisplayState(activeExternalDisplayId = 12, activeCompanionDisplayId = 4),
            ),
        )
        assertFalse(
            shouldForceHandheldOledBlack(
                CompanionDisplayState(activeExternalDisplayId = 12, activeCompanionDisplayId = null),
            ),
        )
        assertFalse(
            shouldForceHandheldOledBlack(
                CompanionDisplayState(activeExternalDisplayId = null, activeCompanionDisplayId = 4),
            ),
        )
        assertFalse(shouldForceHandheldOledBlack(CompanionDisplayState()))
    }

    @Test
    fun `resolveLaunchTargetDisplayId pins null external display to Display DEFAULT_DISPLAY`() {
        assertEquals(Display.DEFAULT_DISPLAY, resolveLaunchTargetDisplayId(null))
        assertEquals(12, resolveLaunchTargetDisplayId(12))
        assertEquals(14, resolveLaunchTargetDisplayId(14))
    }

    @Test
    fun `ExternalAppSessionCoordinator prefers activeHostActivity on Display 0 and keeps ApplicationContext on external`() =
        runBlocking {
            mockkStatic("dev.odindeck.launcher.core.display.ExternalAppSessionCoordinatorKt")
            try {
                val appContext = mockk<Context>(relaxed = true)
                val hostActivity = mockk<Activity>(relaxed = true)
                val xrSession = mockk<XrSessionController>(relaxed = true)
                val orchestrator = mockk<DisplayOrchestrator>(relaxed = true)
                val game = mockk<GameItem>(relaxed = true)
                val gameIntent = mockk<Intent>(relaxed = true)
                val appIntent = mockk<Intent>(relaxed = true)
                val launched = mutableListOf<Pair<Context, Int?>>()

                coEvery { xrSession.prepareSbsBeforeLaunch(any(), any()) } returns Unit
                every { orchestrator.enterInGameMode(any(), any(), any()) } returns Unit
                every { orchestrator.enterExternalAppMode(any()) } returns Unit

                val coordinator =
                    ExternalAppSessionCoordinator(
                        context = appContext,
                        xrSession = xrSession,
                        orchestrator = orchestrator,
                        scope = this,
                        mainDispatcher = Dispatchers.Unconfined,
                        intentStarter = { ctx, _, displayId -> launched += ctx to displayId },
                    )

                // Standalone Display #0 with alive host Activity -> uses hostActivity
                every { orchestrator.resolveGameLaunchDisplayId() } returns null
                every { orchestrator.activeHostActivity } returns hostActivity
                coordinator.launchGame(game, gameIntent, "com.retroarch.aarch64", use3dSbs = false).join()
                coordinator.launchExternalApp(appIntent, "com.spotify.music").join()
                assertEquals(2, launched.size)
                assertSame(hostActivity, launched[0].first)
                assertNull(launched[0].second)
                assertSame(hostActivity, launched[1].first)
                assertNull(launched[1].second)

                // Standalone Display #0 with null host Activity -> falls back to appContext
                launched.clear()
                every { orchestrator.activeHostActivity } returns null
                coordinator.launchGame(game, gameIntent, "com.retroarch.aarch64", use3dSbs = false).join()
                assertEquals(1, launched.size)
                assertSame(appContext, launched[0].first)
                assertNull(launched[0].second)

                // External display launch -> always uses appContext even when hostActivity is alive
                launched.clear()
                every { orchestrator.resolveGameLaunchDisplayId() } returns 12
                every { orchestrator.activeHostActivity } returns hostActivity
                coordinator.launchGame(game, gameIntent, "com.retroarch.aarch64", use3dSbs = false).join()
                coordinator.launchExternalApp(appIntent, "com.spotify.music").join()
                assertEquals(2, launched.size)
                assertSame(appContext, launched[0].first)
                assertEquals(12, launched[0].second)
                assertSame(appContext, launched[1].first)
                assertEquals(12, launched[1].second)
            } finally {
                unmockkStatic("dev.odindeck.launcher.core.display.ExternalAppSessionCoordinatorKt")
            }
        }

    @Test
    fun `resolveCompanionTargetDisplayId routes 3-display Thor to bottom screen while preserving Odin 3 Pro`() {
        val thor3DisplayBrowsing =
            CompanionDisplayState(
                activeCompanionDisplayId = 4,
                activeExternalDisplayId = 12,
                isExternalMainActivityShowing = true,
            )
        assertTrue(thor3DisplayBrowsing.isHandheldExternalOverlayActive)
        assertEquals(4, resolveCompanionTargetDisplayId(thor3DisplayBrowsing))

        val thor3DisplayInGame =
            CompanionDisplayState(
                activeCompanionDisplayId = 4,
                activeExternalDisplayId = 12,
                activeGame = mockk(relaxed = true),
            )
        assertTrue(thor3DisplayInGame.isHandheldExternalOverlayActive)
        assertEquals(4, resolveCompanionTargetDisplayId(thor3DisplayInGame))

        val odin3External =
            CompanionDisplayState(
                activeCompanionDisplayId = null,
                activeExternalDisplayId = 12,
                isExternalMainActivityShowing = true,
            )
        assertTrue(odin3External.isHandheldExternalOverlayActive)
        assertEquals(Display.DEFAULT_DISPLAY, resolveCompanionTargetDisplayId(odin3External))
    }
}
