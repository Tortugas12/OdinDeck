package dev.odindeck.launcher.core.display

import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class Rev73DisplayTopologyContractTest {
    private val mainDisplay =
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

    private val thorBottomDisplay =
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

    private val externalMonitorDisplay =
        DisplayDescriptor(
            displayId = 10,
            name = "DP Screen",
            widthPx = 1920,
            heightPx = 1080,
            refreshHz = 60f,
            flags = DisplayClassifier.DISPLAY_FLAG_PRESENTATION,
            isInternalSink = null,
            isDirectExternalSink = true,
        )

    private val vitureBeastSbsDisplay =
        DisplayDescriptor(
            displayId = 12,
            name = "VITURE Beast",
            widthPx = 3840,
            heightPx = 1080,
            refreshHz = 120f,
            flags = DisplayClassifier.DISPLAY_FLAG_PRESENTATION,
            isInternalSink = true,
            isDirectExternalSink = null,
        )

    private val vitureUsbVidPids = setOf(UsbDisplayDetector.VITURE_USB_VENDOR_ID to 0x1201)

    @Test
    fun `topology 1 - single screen Odin 3 Pro has no companion or external display`() {
        val inventory =
            DisplayClassifier.buildInventory(
                descriptors = listOf(mainDisplay),
                deviceModel = "AYN Odin 3 Pro",
            )

        assertNull(inventory.selectedCompanion)
        assertNull(inventory.selectedExternal)
        assertEquals(ExternalDisplayKind.NONE, inventory.externalKind)
        assertFalse(
            shouldAllowBuiltInCompanion(
                pluginEnabled = true,
                dualScreenAutoLaunch = true,
                selectedCompanion = inventory.selectedCompanion,
                selectedExternal = inventory.selectedExternal,
            ),
        )
        assertFalse(
            shouldForceHandheldOledBlack(
                CompanionDisplayState(
                    activeCompanionDisplayId = inventory.selectedCompanion?.descriptor?.displayId,
                    activeExternalDisplayId = inventory.selectedExternal?.descriptor?.displayId,
                ),
            ),
        )
    }

    @Test
    fun `topology 2 - dual screen built-in Thor Pro selects companion and routes surfaces by mode`() {
        val inventory =
            DisplayClassifier.buildInventory(
                descriptors = listOf(mainDisplay, thorBottomDisplay),
                deviceModel = "AYN Thor Pro",
            )

        val companion = inventory.selectedCompanion
        assertNotNull(companion)
        assertEquals(DisplayRole.BUILTIN_COMPANION, companion?.role)
        assertNull(inventory.selectedExternal)
        assertEquals(ExternalDisplayKind.NONE, inventory.externalKind)
        assertTrue(
            shouldAllowBuiltInCompanion(
                pluginEnabled = true,
                dualScreenAutoLaunch = true,
                selectedCompanion = companion,
                selectedExternal = inventory.selectedExternal,
            ),
        )
        assertFalse(
            shouldForceHandheldOledBlack(
                CompanionDisplayState(
                    activeCompanionDisplayId = companion?.descriptor?.displayId,
                    activeExternalDisplayId = null,
                ),
            ),
        )
        assertEquals(
            CompanionSurfaceKind.ACTIVITY,
            resolveDesiredCompanionSurface(mode = CompanionMode.IN_GAME, hasActiveGame = true),
        )
        assertEquals(
            CompanionSurfaceKind.PRESENTATION,
            resolveDesiredCompanionSurface(mode = CompanionMode.BROWSING, hasActiveGame = false),
        )
    }

    @Test
    fun `topology 3 - single screen Odin 3 Pro plus external monitor selects external without companion`() {
        val inventory =
            DisplayClassifier.buildInventory(
                descriptors = listOf(mainDisplay, externalMonitorDisplay),
                deviceModel = "AYN Odin 3 Pro",
            )

        val external = inventory.selectedExternal
        assertNotNull(external)
        assertEquals(DisplayRole.EXTERNAL_DISPLAY, external?.role)
        assertNull(inventory.selectedCompanion)
        assertFalse(
            shouldAllowBuiltInCompanion(
                pluginEnabled = true,
                dualScreenAutoLaunch = true,
                selectedCompanion = inventory.selectedCompanion,
                selectedExternal = external,
            ),
        )
        assertFalse(
            shouldForceHandheldOledBlack(
                CompanionDisplayState(
                    activeCompanionDisplayId = null,
                    activeExternalDisplayId = external?.descriptor?.displayId,
                ),
            ),
        )
    }

    @Test
    fun `topology 4 - dual screen Thor Pro plus external monitor keeps companion active and blacks out display 0`() {
        val inventory =
            DisplayClassifier.buildInventory(
                descriptors = listOf(mainDisplay, thorBottomDisplay, externalMonitorDisplay),
                deviceModel = "AYN Thor Pro",
            )

        val companion = inventory.selectedCompanion
        val external = inventory.selectedExternal
        assertNotNull(companion)
        assertNotNull(external)
        assertEquals(DisplayRole.BUILTIN_COMPANION, companion?.role)
        assertEquals(DisplayRole.EXTERNAL_DISPLAY, external?.role)
        assertTrue(
            shouldAllowBuiltInCompanion(
                pluginEnabled = true,
                dualScreenAutoLaunch = true,
                selectedCompanion = companion,
                selectedExternal = external,
            ),
        )
        assertTrue(
            shouldForceHandheldOledBlack(
                CompanionDisplayState(
                    activeCompanionDisplayId = companion?.descriptor?.displayId,
                    activeExternalDisplayId = external?.descriptor?.displayId,
                ),
            ),
        )
    }

    @Test
    fun `topology 5 - single screen Odin 3 Pro plus XR glasses selects double-wide SBS external`() {
        val inventory =
            DisplayClassifier.buildInventory(
                descriptors = listOf(mainDisplay, vitureBeastSbsDisplay),
                deviceModel = "AYN Odin 3 Pro",
                attachedUsbVidPids = vitureUsbVidPids,
            )

        val external = inventory.selectedExternal
        assertNotNull(external)
        assertEquals(DisplayRole.EXTERNAL_DISPLAY, external?.role)
        assertEquals(ExternalDisplayKind.VITURE_BEAST, inventory.externalKind)
        assertTrue(isDoubleWideSbsDisplay(3840, 1080))
        assertNull(inventory.selectedCompanion)
        assertFalse(
            shouldForceHandheldOledBlack(
                CompanionDisplayState(
                    activeCompanionDisplayId = null,
                    activeExternalDisplayId = external?.descriptor?.displayId,
                ),
            ),
        )
    }

    @Test
    fun `topology 6 - dual screen Thor Pro plus XR glasses keeps companion and blacks out display 0`() {
        val inventory =
            DisplayClassifier.buildInventory(
                descriptors = listOf(mainDisplay, thorBottomDisplay, vitureBeastSbsDisplay),
                deviceModel = "AYN Thor Pro",
                attachedUsbVidPids = vitureUsbVidPids,
            )

        val companion = inventory.selectedCompanion
        val external = inventory.selectedExternal
        assertNotNull(companion)
        assertNotNull(external)
        assertEquals(DisplayRole.BUILTIN_COMPANION, companion?.role)
        assertEquals(DisplayRole.EXTERNAL_DISPLAY, external?.role)
        assertEquals(ExternalDisplayKind.VITURE_BEAST, inventory.externalKind)
        assertTrue(isDoubleWideSbsDisplay(3840, 1080))
        assertTrue(
            shouldAllowBuiltInCompanion(
                pluginEnabled = true,
                dualScreenAutoLaunch = true,
                selectedCompanion = companion,
                selectedExternal = external,
            ),
        )
        assertTrue(
            shouldForceHandheldOledBlack(
                CompanionDisplayState(
                    activeCompanionDisplayId = companion?.descriptor?.displayId,
                    activeExternalDisplayId = external?.descriptor?.displayId,
                ),
            ),
        )
    }

    @Test
    fun `focus contract - rev_69 split keeps Presentation non-focusable and Activity focusable`() {
        // Explicitly locks the rev_69 (2e5aee4) divergence:
        // - SecondaryDisplayPresentation sets FLAG_NOT_FOCUSABLE | FLAG_ALT_FOCUSABLE_IM (dialog on MainActivity)
        // - SecondaryDisplayActivity intentionally clears FLAG_NOT_FOCUSABLE | FLAG_ALT_FOCUSABLE_IM and keeps
        //   decorView focusable to prevent Android 13 5s InputDispatcher ANRs on Thor Pro secondary displays.
        val source = readMainSource("ui/companion/SecondaryDisplayActivity.kt")
        val presentationIdx = source.indexOf("class SecondaryDisplayPresentation")
        assertTrue(presentationIdx > 0, "SecondaryDisplayPresentation must exist")

        val activitySource = source.substring(0, presentationIdx)
        val presentationSource = source.substring(presentationIdx)

        val clearNotFocusableRegex =
            Regex(
                """window\.clearFlags\s*\([^)]*FLAG_NOT_FOCUSABLE[^)]*FLAG_ALT_FOCUSABLE_IM""",
                RegexOption.DOT_MATCHES_ALL,
            )
        val addActivityNotFocusableRegex =
            Regex("""window\.addFlags\s*\([^)]*FLAG_NOT_FOCUSABLE""", RegexOption.DOT_MATCHES_ALL)
        val addPresentationNotFocusableRegex =
            Regex(
                """window\?\.addFlags\s*\([^)]*FLAG_NOT_FOCUSABLE[^)]*FLAG_ALT_FOCUSABLE_IM""",
                RegexOption.DOT_MATCHES_ALL,
            )

        assertTrue(
            clearNotFocusableRegex.containsMatchIn(activitySource),
            "SecondaryDisplayActivity must clear FLAG_NOT_FOCUSABLE | FLAG_ALT_FOCUSABLE_IM per rev_69",
        )
        assertFalse(
            addActivityNotFocusableRegex.containsMatchIn(activitySource),
            "SecondaryDisplayActivity must never add FLAG_NOT_FOCUSABLE per rev_69",
        )
        assertTrue(
            activitySource.contains("window.decorView.isFocusable = true"),
            "SecondaryDisplayActivity must set decorView.isFocusable = true per rev_69",
        )
        assertTrue(
            addPresentationNotFocusableRegex.containsMatchIn(presentationSource),
            "SecondaryDisplayPresentation must retain FLAG_NOT_FOCUSABLE | FLAG_ALT_FOCUSABLE_IM",
        )
        assertTrue(
            presentationSource.contains("isFocusable = false"),
            "SecondaryDisplayPresentation must keep decorView isFocusable = false",
        )
    }

    @Test
    fun `disconnect recovery policy - grace hold vs bypass eviction and reconnect`() {
        // Explicitly locks ExternalDisplayGracePolicy divergence:
        // bypassGrace = false holds for 3_000L ms (normal) or clamped 3_000L..5_000L ms (mode switch),
        // while bypassGrace = true or reconnect immediately stops holding.
        assertTrue(
            shouldHoldExternalDisplayDuringDisconnect(
                previousExternalDisplayId = 4,
                inventoryExternalDisplayId = null,
                bypassGrace = false,
            ),
        )
        assertEquals(
            EXTERNAL_DISCONNECT_UNIVERSAL_GRACE_MS,
            resolveExternalDisconnectGraceMs(
                isModeSwitchInProgress = false,
                nowMs = 1_000L,
                modeSwitchDeadlineMs = 0L,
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
        assertEquals(
            4_200L,
            resolveExternalDisconnectGraceMs(
                isModeSwitchInProgress = true,
                nowMs = 1_000L,
                modeSwitchDeadlineMs = 5_200L,
            ),
        )
        assertEquals(
            EXTERNAL_DISCONNECT_MODE_SWITCH_GRACE_MS,
            resolveExternalDisconnectGraceMs(
                isModeSwitchInProgress = true,
                nowMs = 1_000L,
                modeSwitchDeadlineMs = 9_000L,
            ),
        )
        assertFalse(
            shouldHoldExternalDisplayDuringDisconnect(
                previousExternalDisplayId = 4,
                inventoryExternalDisplayId = null,
                bypassGrace = true,
            ),
        )
        assertFalse(
            shouldHoldExternalDisplayDuringDisconnect(
                previousExternalDisplayId = 4,
                inventoryExternalDisplayId = 4,
                bypassGrace = false,
            ),
        )
    }

    @Test
    fun `disconnect grace controller - expires after grace window and cancels on reconnect`() =
        runTest {
            val xrSession = mockk<XrSessionController>(relaxed = true)
            every { xrSession.isModeSwitchInProgress } returns false
            every { xrSession.modeSwitchGraceUntilMs } returns 0L

            val controller = ExternalDisconnectGraceController(this, xrSession)
            var expiredCount = 0

            // Holds during disconnect when bypassGrace = false
            assertTrue(
                controller.shouldHoldDisconnect(
                    previousExternalDisplayId = 12,
                    inventoryExternalDisplayId = null,
                    bypassGrace = false,
                    onGraceExpired = { expiredCount += 1 },
                ),
            )
            advanceTimeBy(EXTERNAL_DISCONNECT_UNIVERSAL_GRACE_MS - 1L)
            runCurrent()
            assertEquals(0, expiredCount)

            // Reconnect cancels the pending grace timer
            assertFalse(
                controller.shouldHoldDisconnect(
                    previousExternalDisplayId = 12,
                    inventoryExternalDisplayId = 13,
                    bypassGrace = false,
                    onGraceExpired = { expiredCount += 1 },
                ),
            )
            advanceTimeBy(EXTERNAL_DISCONNECT_MODE_SWITCH_GRACE_MS)
            runCurrent()
            assertEquals(0, expiredCount)

            // Second disconnect without reconnect fires onGraceExpired after 3_000L ms
            assertTrue(
                controller.shouldHoldDisconnect(
                    previousExternalDisplayId = 13,
                    inventoryExternalDisplayId = null,
                    bypassGrace = false,
                    onGraceExpired = { expiredCount += 1 },
                ),
            )
            advanceTimeBy(EXTERNAL_DISCONNECT_UNIVERSAL_GRACE_MS)
            runCurrent()
            assertEquals(1, expiredCount)

            // Immediate eviction when bypassGrace = true
            assertFalse(
                controller.shouldHoldDisconnect(
                    previousExternalDisplayId = 13,
                    inventoryExternalDisplayId = null,
                    bypassGrace = true,
                    onGraceExpired = { expiredCount += 1 },
                ),
            )
        }

    private fun readMainSource(relativePath: String): String {
        val candidates =
            listOf(
                File("src/main/java/dev/odindeck/launcher/$relativePath"),
                File("android/app/src/main/java/dev/odindeck/launcher/$relativePath"),
            )
        val file = candidates.firstOrNull { it.exists() }
        assertNotNull(file, "$relativePath should exist from test working directory")
        return file!!.readText()
    }
}
