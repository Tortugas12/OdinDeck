package dev.odindeck.launcher

import android.content.res.Configuration
import android.view.Surface
import dev.odindeck.launcher.core.device.SystemRotationMode
import dev.odindeck.launcher.core.device.isNaturalLandscape
import dev.odindeck.launcher.core.device.nextSystemRotationMode
import dev.odindeck.launcher.core.device.resolveRotationModeFromSystem
import dev.odindeck.launcher.core.device.targetUserRotation
import dev.odindeck.launcher.ui.BackEffect
import dev.odindeck.launcher.ui.ConsoleNavReducer
import dev.odindeck.launcher.ui.TabDestination
import dev.odindeck.launcher.ui.input.SystemBackAction
import dev.odindeck.launcher.ui.input.resolveSystemBackAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Rev38OrientationAndBiosTest {
    @Test
    fun `isNaturalLandscape distinguishes phone natural portrait from handheld natural landscape`() {
        // Phone: ROTATION_0 is portrait, ROTATION_90 is landscape
        assertFalse(isNaturalLandscape(Surface.ROTATION_0, Configuration.ORIENTATION_PORTRAIT))
        assertFalse(isNaturalLandscape(Surface.ROTATION_90, Configuration.ORIENTATION_LANDSCAPE))

        // Handheld (Odin 3 Pro / Thor Pro): ROTATION_0 is landscape, ROTATION_90 is portrait
        assertTrue(isNaturalLandscape(Surface.ROTATION_0, Configuration.ORIENTATION_LANDSCAPE))
        assertTrue(isNaturalLandscape(Surface.ROTATION_90, Configuration.ORIENTATION_PORTRAIT))
    }

    @Test
    fun `resolveRotationModeFromSystem and targetUserRotation handle both phone and handheld`() {
        assertEquals(
            SystemRotationMode.AUTO,
            resolveRotationModeFromSystem(accelerometerRotation = 1, userRotation = Surface.ROTATION_90, naturalLandscape = false),
        )
        // Phone (natural portrait)
        assertEquals(
            SystemRotationMode.PORTRAIT,
            resolveRotationModeFromSystem(accelerometerRotation = 0, userRotation = Surface.ROTATION_0, naturalLandscape = false),
        )
        assertEquals(
            SystemRotationMode.LANDSCAPE,
            resolveRotationModeFromSystem(accelerometerRotation = 0, userRotation = Surface.ROTATION_90, naturalLandscape = false),
        )
        assertEquals(Surface.ROTATION_0, targetUserRotation(SystemRotationMode.PORTRAIT, naturalLandscape = false))
        assertEquals(Surface.ROTATION_90, targetUserRotation(SystemRotationMode.LANDSCAPE, naturalLandscape = false))

        // Handheld (natural landscape)
        assertEquals(
            SystemRotationMode.LANDSCAPE,
            resolveRotationModeFromSystem(accelerometerRotation = 0, userRotation = Surface.ROTATION_0, naturalLandscape = true),
        )
        assertEquals(
            SystemRotationMode.PORTRAIT,
            resolveRotationModeFromSystem(accelerometerRotation = 0, userRotation = Surface.ROTATION_90, naturalLandscape = true),
        )
        assertEquals(Surface.ROTATION_0, targetUserRotation(SystemRotationMode.LANDSCAPE, naturalLandscape = true))
        assertEquals(Surface.ROTATION_90, targetUserRotation(SystemRotationMode.PORTRAIT, naturalLandscape = true))
    }

    @Test
    fun `nextSystemRotationMode cycles Auto to Landscape to Portrait to Auto`() {
        assertEquals(SystemRotationMode.LANDSCAPE, nextSystemRotationMode(SystemRotationMode.AUTO))
        assertEquals(SystemRotationMode.PORTRAIT, nextSystemRotationMode(SystemRotationMode.LANDSCAPE))
        assertEquals(SystemRotationMode.AUTO, nextSystemRotationMode(SystemRotationMode.PORTRAIT))
    }

    @Test
    fun `resolveSystemBackAction always returns NAVIGATE_BACK after L3+R3 recenter migration`() {
        assertEquals(SystemBackAction.NAVIGATE_BACK, resolveSystemBackAction(isXrAnchorActive = true, hasPhysicalGamepad = true))
        assertEquals(SystemBackAction.NAVIGATE_BACK, resolveSystemBackAction(isXrAnchorActive = true, hasPhysicalGamepad = false))
        assertEquals(SystemBackAction.NAVIGATE_BACK, resolveSystemBackAction(isXrAnchorActive = false, hasPhysicalGamepad = true))
        assertEquals(SystemBackAction.NAVIGATE_BACK, resolveSystemBackAction(isXrAnchorActive = false, hasPhysicalGamepad = false))
    }

    @Test
    fun `ConsoleNavReducer openBiosBrowser pushes BiosBrowser, hides HUD, and pops cleanly onBack`() {
        val initial = ConsoleNavReducer.initial(onboardingCompleted = true, defaultStartupTab = "HOME")
        assertTrue(initial.isHudVisible)

        val opened = ConsoleNavReducer.openBiosBrowser(initial)
        assertEquals(TabDestination.BiosBrowser, opened.currentDestination)
        assertFalse(opened.isHudVisible)
        assertFalse(opened.supportsFilterBar)
        assertEquals("bios_browser", opened.screenKey)

        val backed = ConsoleNavReducer.onBack(opened, hasModalOpen = false)
        assertEquals(BackEffect.POPPED_SUBSCREEN, backed.effect)
        assertTrue(backed.state.isHudVisible)
        assertEquals(initial.currentDestination, backed.state.currentDestination)
    }
}
