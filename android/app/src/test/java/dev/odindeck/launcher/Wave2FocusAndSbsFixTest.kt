package dev.odindeck.launcher

import android.content.res.Configuration
import android.view.KeyEvent
import android.view.Surface
import androidx.compose.ui.focus.FocusDirection
import dev.odindeck.launcher.core.device.SystemRotationMode
import dev.odindeck.launcher.core.device.resolveNaturalLandscapeForDefaultDisplay
import dev.odindeck.launcher.core.device.resolveRotationModeFromSystem
import dev.odindeck.launcher.ui.components.resolveConsoleTextFieldVerticalFocusDirection
import dev.odindeck.launcher.ui.components.resolveDrawerStereoHorizontalPaddingDp
import dev.odindeck.launcher.ui.components.resolveQuickDrawerMaxWidthDp
import dev.odindeck.launcher.ui.xr.SpatialXmbNavState
import dev.odindeck.launcher.ui.xr.computeCarouselEdgeFadeAlpha
import dev.odindeck.launcher.ui.xr.reconcileSpatialXmbNavForCatalogChange
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Wave2FocusAndSbsFixTest {
    @Test
    fun `resolveNaturalLandscapeForDefaultDisplay uses default display geometry and falls back to physical size`() {
        val phoneDefaultNaturalLandscape =
            resolveNaturalLandscapeForDefaultDisplay(
                defaultRotation = Surface.ROTATION_90,
                defaultConfigOrientation = Configuration.ORIENTATION_LANDSCAPE,
                physicalWidth = 1080,
                physicalHeight = 2400,
            )
        assertFalse(phoneDefaultNaturalLandscape)
        assertEquals(
            SystemRotationMode.LANDSCAPE,
            resolveRotationModeFromSystem(
                accelerometerRotation = 0,
                userRotation = Surface.ROTATION_90,
                naturalLandscape = phoneDefaultNaturalLandscape,
            ),
        )

        val handheldDefaultNaturalLandscape =
            resolveNaturalLandscapeForDefaultDisplay(
                defaultRotation = Surface.ROTATION_0,
                defaultConfigOrientation = Configuration.ORIENTATION_LANDSCAPE,
                physicalWidth = 1920,
                physicalHeight = 1080,
            )
        assertTrue(handheldDefaultNaturalLandscape)
        assertEquals(
            SystemRotationMode.LANDSCAPE,
            resolveRotationModeFromSystem(
                accelerometerRotation = 0,
                userRotation = Surface.ROTATION_0,
                naturalLandscape = handheldDefaultNaturalLandscape,
            ),
        )

        assertTrue(
            resolveNaturalLandscapeForDefaultDisplay(
                defaultRotation = Surface.ROTATION_0,
                defaultConfigOrientation = Configuration.ORIENTATION_UNDEFINED,
                physicalWidth = 1920,
                physicalHeight = 1080,
            ),
        )
        assertFalse(
            resolveNaturalLandscapeForDefaultDisplay(
                defaultRotation = Surface.ROTATION_0,
                defaultConfigOrientation = Configuration.ORIENTATION_UNDEFINED,
                physicalWidth = 1080,
                physicalHeight = 1920,
            ),
        )
    }

    @Test
    fun `quick drawer max width and stereo padding tighten safely in SBS mode`() {
        assertEquals(340, resolveQuickDrawerMaxWidthDp(sbsStereoActive = false))
        assertEquals(304, resolveQuickDrawerMaxWidthDp(sbsStereoActive = true))
        assertEquals(12, resolveDrawerStereoHorizontalPaddingDp(sbsStereoActive = false, defaultDp = 12))
        assertEquals(28, resolveDrawerStereoHorizontalPaddingDp(sbsStereoActive = true, defaultDp = 12))
        assertEquals(32, resolveDrawerStereoHorizontalPaddingDp(sbsStereoActive = true, defaultDp = 32))
    }

    @Test
    fun `computeCarouselEdgeFadeAlpha fades outer cards before viewport center seam`() {
        assertEquals(1f, computeCarouselEdgeFadeAlpha(0f, 100f, 400f, 24f), 0.001f)
        assertEquals(1f, computeCarouselEdgeFadeAlpha(250f, 100f, 400f, 24f), 0.001f)

        val midFade = computeCarouselEdgeFadeAlpha(326f, 100f, 400f, 24f)
        assertTrue(midFade in 0.01f..0.99f)
        assertEquals(0.5f, midFade, 0.001f)

        assertEquals(0f, computeCarouselEdgeFadeAlpha(376f, 100f, 400f, 24f), 0.001f)
        assertEquals(0f, computeCarouselEdgeFadeAlpha(-420f, 100f, 400f, 24f), 0.001f)
    }

    @Test
    fun `reconcileSpatialXmbNavForCatalogChange resets filter focus after async load and clamps shrink`() {
        assertEquals(
            SpatialXmbNavState(filterFocused = false, itemIndex = 0),
            reconcileSpatialXmbNavForCatalogChange(
                nav = SpatialXmbNavState(filterFocused = true, itemIndex = 0),
                wasEmpty = true,
                itemCount = 24,
            ),
        )
        assertEquals(
            SpatialXmbNavState(filterFocused = true, itemIndex = 3),
            reconcileSpatialXmbNavForCatalogChange(
                nav = SpatialXmbNavState(filterFocused = true, itemIndex = 3),
                wasEmpty = false,
                itemCount = 24,
            ),
        )
        assertEquals(
            SpatialXmbNavState(filterFocused = false, itemIndex = 4),
            reconcileSpatialXmbNavForCatalogChange(
                nav = SpatialXmbNavState(filterFocused = false, itemIndex = 12),
                wasEmpty = false,
                itemCount = 5,
            ),
        )
        assertEquals(
            SpatialXmbNavState(filterFocused = true, itemIndex = 0),
            reconcileSpatialXmbNavForCatalogChange(
                nav = SpatialXmbNavState(filterFocused = false, itemIndex = 2),
                wasEmpty = false,
                itemCount = 0,
            ),
        )
    }

    @Test
    fun `resolveConsoleTextFieldVerticalFocusDirection only releases single-line DOWN events for up and down`() {
        assertEquals(
            FocusDirection.Up,
            resolveConsoleTextFieldVerticalFocusDirection(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP, singleLine = true),
        )
        assertEquals(
            FocusDirection.Down,
            resolveConsoleTextFieldVerticalFocusDirection(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, singleLine = true),
        )
        assertNull(
            resolveConsoleTextFieldVerticalFocusDirection(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP, singleLine = false),
        )
        assertNull(
            resolveConsoleTextFieldVerticalFocusDirection(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_DOWN, singleLine = true),
        )
        assertNull(
            resolveConsoleTextFieldVerticalFocusDirection(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, singleLine = true),
        )
        assertNull(
            resolveConsoleTextFieldVerticalFocusDirection(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, singleLine = true),
        )
    }
}
