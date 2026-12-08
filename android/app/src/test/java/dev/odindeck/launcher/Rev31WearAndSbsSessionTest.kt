package dev.odindeck.launcher

import dev.odindeck.launcher.core.display.WEAR_OFF_DEBOUNCE_MS
import dev.odindeck.launcher.core.display.WEAR_ON_DEBOUNCE_MS
import dev.odindeck.launcher.core.display.isDoubleWideSbsDisplay
import dev.odindeck.launcher.core.display.resolveEffectiveWornState
import dev.odindeck.launcher.core.display.resolveWearDebounceDelayMs
import dev.odindeck.launcher.core.display.shouldShowExternalMainActivity
import dev.odindeck.launcher.core.display.shouldShowExternalMainPresentation
import dev.odindeck.plugin.XrDeviceStateDto
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Rev31WearAndSbsSessionTest {
    @Test
    fun `isDoubleWideSbsDisplay detects 3840x1080 and 3840x1200 and rejects standard ratios`() {
        assertTrue(isDoubleWideSbsDisplay(3840, 1080))
        assertTrue(isDoubleWideSbsDisplay(3840, 1200))

        assertFalse(isDoubleWideSbsDisplay(1920, 1200))
        assertFalse(isDoubleWideSbsDisplay(1920, 1080))
        assertFalse(isDoubleWideSbsDisplay(2560, 1440))
        assertFalse(isDoubleWideSbsDisplay(3840, 2160))
        assertFalse(isDoubleWideSbsDisplay(3840, 0))
    }

    @Test
    fun `resolveEffectiveWornState returns true unless connected, supported, auto-flip enabled, and not worn`() {
        assertTrue(resolveEffectiveWornState(xrState = null, wearAutoFlipEnabled = true))
        assertTrue(
            resolveEffectiveWornState(
                xrState = XrDeviceStateDto(isConnected = false, wearStatusSupported = true, isWorn = false),
                wearAutoFlipEnabled = true,
            ),
        )
        assertTrue(
            resolveEffectiveWornState(
                xrState = XrDeviceStateDto(isConnected = true, wearStatusSupported = false, isWorn = false),
                wearAutoFlipEnabled = true,
            ),
        )
        assertTrue(
            resolveEffectiveWornState(
                xrState = XrDeviceStateDto(isConnected = true, wearStatusSupported = true, isWorn = false),
                wearAutoFlipEnabled = false,
            ),
        )
        assertTrue(
            resolveEffectiveWornState(
                xrState = XrDeviceStateDto(isConnected = true, wearStatusSupported = true, isWorn = true),
                wearAutoFlipEnabled = true,
            ),
        )
        assertFalse(
            resolveEffectiveWornState(
                xrState = XrDeviceStateDto(isConnected = true, wearStatusSupported = true, isWorn = false),
                wearAutoFlipEnabled = true,
            ),
        )
    }

    @Test
    fun `resolveWearDebounceDelayMs uses 1500ms for wear-off and 400ms for wear-on`() {
        assertEquals(1_500L, WEAR_OFF_DEBOUNCE_MS)
        assertEquals(400L, WEAR_ON_DEBOUNCE_MS)
        assertEquals(1_500L, resolveWearDebounceDelayMs(targetWorn = false))
        assertEquals(400L, resolveWearDebounceDelayMs(targetWorn = true))
    }

    @Test
    fun `external main routing respects isGlassesWorn`() {
        assertFalse(
            shouldShowExternalMainActivity(
                externalDisplayId = 13,
                autoRouteEnabled = true,
                hasActiveGame = false,
                isGlassesWorn = false,
            ),
        )
        assertTrue(
            shouldShowExternalMainActivity(
                externalDisplayId = 13,
                autoRouteEnabled = true,
                hasActiveGame = false,
                isGlassesWorn = true,
            ),
        )

        assertFalse(
            shouldShowExternalMainPresentation(
                externalDisplayId = 13,
                autoRouteEnabled = true,
                hasActiveGame = false,
                hasActiveCompanionApp = false,
                isGlassesWorn = false,
            ),
        )
        assertTrue(
            shouldShowExternalMainPresentation(
                externalDisplayId = 13,
                autoRouteEnabled = true,
                hasActiveGame = false,
                hasActiveCompanionApp = false,
                isGlassesWorn = true,
            ),
        )
    }
}
