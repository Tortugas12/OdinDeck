package dev.odindeck.launcher

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import dev.odindeck.launcher.ui.HintBarAnchors
import dev.odindeck.launcher.ui.components.formatTilePlaytime
import dev.odindeck.launcher.ui.components.resolveContextualHintBudgetForPinned
import dev.odindeck.launcher.ui.components.resolveRightPinnedHints
import dev.odindeck.launcher.ui.components.resolveSkipIcons
import dev.odindeck.launcher.ui.input.GamepadAction
import dev.odindeck.launcher.ui.settings.resolveCompactThemeSwatchLabel
import dev.odindeck.launcher.ui.theme.OdinDeckTypography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Rev59UiAndTypographyTest {
    @Test
    fun `resolveRightPinnedHints drops Home and inactive R3 Media on 853dp and 1_25x scale`() {
        val compactNoMedia =
            resolveRightPinnedHints(
                rightPinned = HintBarAnchors.globalRight,
                screenWidthDp = 853,
                fontScale = 1.0f,
                hasActiveMedia = false,
            )
        assertFalse(compactNoMedia.any { it.action == GamepadAction.GO_HOME })
        assertFalse(compactNoMedia.any { it.action == GamepadAction.MEDIA_OVERLAY })
        assertEquals(
            listOf(GamepadAction.APP_DRAWER, GamepadAction.SETTINGS_DRAWER, GamepadAction.QUICK_MENU),
            compactNoMedia.map { it.action },
        )

        val compactWithMedia =
            resolveRightPinnedHints(
                rightPinned = HintBarAnchors.globalRight,
                screenWidthDp = 853,
                fontScale = 1.25f,
                hasActiveMedia = true,
            )
        assertFalse(compactWithMedia.any { it.action == GamepadAction.GO_HOME })
        assertTrue(compactWithMedia.any { it.action == GamepadAction.MEDIA_OVERLAY })

        val wideDesktop =
            resolveRightPinnedHints(
                rightPinned = HintBarAnchors.globalRight,
                screenWidthDp = 1280,
                fontScale = 1.0f,
                hasActiveMedia = false,
            )
        assertEquals(HintBarAnchors.globalRight, wideDesktop)
    }

    @Test
    fun `resolveContextualHintBudgetForPinned reserves room for pinned hints`() {
        assertEquals(4, resolveContextualHintBudgetForPinned(screenWidthDp = 853, fontScale = 1.0f, pinnedCount = 4))
        assertEquals(3, resolveContextualHintBudgetForPinned(screenWidthDp = 853, fontScale = 1.0f, pinnedCount = 5))
        assertEquals(3, resolveContextualHintBudgetForPinned(screenWidthDp = 1080, fontScale = 1.25f, pinnedCount = 4))
    }

    @Test
    fun `formatTilePlaytime shortens hours when compact and preserves full detail when expanded`() {
        val twentyOneHoursThirtySixMins = (21L * 3600L) + (36L * 60L)
        assertEquals("21h", formatTilePlaytime(twentyOneHoursThirtySixMins, compact = true))
        assertEquals("21h 36m", formatTilePlaytime(twentyOneHoursThirtySixMins, compact = false))
        assertEquals("45m", formatTilePlaytime(45L * 60L, compact = true))
    }

    @Test
    fun `resolveSkipIcons returns circular Refresh icon for non-10 and non-30 intervals`() {
        assertEquals(Icons.Rounded.Replay to Icons.Rounded.Refresh, resolveSkipIcons(15))
        assertEquals(Icons.Rounded.Replay to Icons.Rounded.Refresh, resolveSkipIcons(60))
    }

    @Test
    fun `OdinDeckTypography enables tabular numerals on numeric label styles`() {
        assertEquals("tnum", OdinDeckTypography.labelSmall.fontFeatureSettings)
        assertEquals("tnum", OdinDeckTypography.labelMedium.fontFeatureSettings)
        assertEquals("tnum", OdinDeckTypography.labelLarge.fontFeatureSettings)
    }

    @Test
    fun `resolveCompactThemeSwatchLabel strips redundant OdinDeck prefix`() {
        assertEquals("OLED Black", resolveCompactThemeSwatchLabel("OdinDeck OLED Black"))
        assertEquals("Dynamic Console", resolveCompactThemeSwatchLabel("OdinDeck Dynamic Console"))
        assertEquals("Solarized", resolveCompactThemeSwatchLabel("Solarized"))
    }
}
