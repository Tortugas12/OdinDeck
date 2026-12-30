package dev.odindeck.launcher

import androidx.compose.ui.graphics.Color
import dev.odindeck.launcher.data.theme.BUILTIN_THEME_PACKS
import dev.odindeck.launcher.ui.components.GamepadHint
import dev.odindeck.launcher.ui.components.resolveContextualHintBudget
import dev.odindeck.launcher.ui.components.resolveVisibleContextualHints
import dev.odindeck.launcher.ui.theme.LightOdinSemanticColors
import dev.odindeck.launcher.ui.theme.buildOdinDeckColorScheme
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.pow

class Rev58ThemeAndHintsTest {
    private fun linearizeChannel(channel: Float): Double =
        if (channel <= 0.04045f) {
            channel / 12.92
        } else {
            ((channel + 0.055) / 1.055).pow(2.4)
        }

    private fun relativeLuminance(color: Color): Double =
        0.2126 * linearizeChannel(color.red) +
            0.7152 * linearizeChannel(color.green) +
            0.0722 * linearizeChannel(color.blue)

    private fun contrastRatio(
        foreground: Color,
        background: Color,
    ): Double {
        val l1 = maxOf(relativeLuminance(foreground), relativeLuminance(background))
        val l2 = minOf(relativeLuminance(foreground), relativeLuminance(background))
        return (l1 + 0.05) / (l2 + 0.05)
    }

    @Test
    fun lightSemanticColorsMeetWcagAaContrastOnLightSurfaces() {
        val lightCanvas = Color(0xFFF8FAFC)
        val pureWhite = Color.White
        val tokens =
            mapOf(
                "trophyGold" to LightOdinSemanticColors.trophyGold,
                "statusCompleted" to LightOdinSemanticColors.statusCompleted,
                "statusPlaying" to LightOdinSemanticColors.statusPlaying,
                "statusBacklog" to LightOdinSemanticColors.statusBacklog,
                "statusOnline" to LightOdinSemanticColors.statusOnline,
            )

        tokens.forEach { (name, color) ->
            val canvasContrast = contrastRatio(color, lightCanvas)
            val whiteContrast = contrastRatio(color, pureWhite)
            assertTrue(canvasContrast >= 4.5, "$name contrast on #F8FAFC was $canvasContrast (< 4.5)")
            assertTrue(whiteContrast >= 4.5, "$name contrast on #FFFFFF was $whiteContrast (< 4.5)")
        }
    }

    @Test
    fun contextualHintBudgetAdaptsToWidthAndFontScale() {
        assertEquals(4, resolveContextualHintBudget(screenWidthDp = 800, fontScale = 1.0f))
        assertEquals(6, resolveContextualHintBudget(screenWidthDp = 960, fontScale = 1.0f))
        assertEquals(3, resolveContextualHintBudget(screenWidthDp = 960, fontScale = 1.25f))
        assertEquals(3, resolveContextualHintBudget(screenWidthDp = 720, fontScale = 1.2f))
    }

    @Test
    fun resolveVisibleContextualHintsPreservesPriorityOrderAndCapsCleanly() {
        val hints =
            listOf(
                GamepadHint("A", "Open"),
                GamepadHint("B", "Back"),
                GamepadHint("Y", "Filter"),
                GamepadHint("X", "Favorite"),
                GamepadHint("R1", "Next"),
                GamepadHint("L1", "Prev"),
                GamepadHint("Start", "Menu"),
            )

        assertEquals(
            listOf("Open", "Back", "Filter"),
            resolveVisibleContextualHints(hints, maxContextualHints = 3).map { it.label },
        )
        assertEquals(
            listOf("Open", "Back", "Filter", "Favorite"),
            resolveVisibleContextualHints(hints, maxContextualHints = 4).map { it.label },
        )
        assertEquals(
            listOf("Open", "Back", "Filter", "Favorite", "Next", "Prev"),
            resolveVisibleContextualHints(hints, maxContextualHints = 6).map { it.label },
        )
        assertEquals(emptyList<GamepadHint>(), resolveVisibleContextualHints(hints, maxContextualHints = 0))
    }

    @Test
    fun accentColorsOfEveryThemeAreReadableAsText() {
        for (pack in BUILTIN_THEME_PACKS) {
            val colors = buildOdinDeckColorScheme(pack)
            for ((name, surface) in mapOf("background" to colors.background, "surface" to colors.surface)) {
                val ratio = contrastRatio(colors.primary, surface)
                assertTrue(ratio >= 4.5, "${pack.name}: accent on $name is $ratio")
            }
            val onAccent = contrastRatio(colors.onPrimary, colors.primary)
            assertTrue(onAccent >= 4.5, "${pack.name}: text on the accent is $onAccent")
        }
    }
}
