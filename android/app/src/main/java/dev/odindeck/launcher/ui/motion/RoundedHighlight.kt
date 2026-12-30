package dev.odindeck.launcher.ui.motion

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch

/** Lights up a pressed, focused, or hovered item. A ripple would fill the square corners behind a rounded card. */
internal data class RoundedHighlight(
    private val cornerRadius: Dp,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = RoundedHighlightNode(interactionSource, cornerRadius)
}

private class RoundedHighlightNode(
    private val interactionSource: InteractionSource,
    private val cornerRadius: Dp,
) : Modifier.Node(),
    DrawModifierNode {
    private val active = mutableListOf<Interaction>()
    private var alpha = 0f

    override fun onAttach() {
        coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press, is FocusInteraction.Focus, is HoverInteraction.Enter -> active += interaction
                    is PressInteraction.Release -> active -= interaction.press
                    is PressInteraction.Cancel -> active -= interaction.press
                    is FocusInteraction.Unfocus -> active -= interaction.focus
                    is HoverInteraction.Exit -> active -= interaction.enter
                }
                val next = highlightAlpha(active)
                if (next != alpha) {
                    alpha = next
                    invalidateDraw()
                }
            }
        }
    }

    override fun onDetach() {
        active.clear()
        alpha = 0f
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (alpha > 0f) drawRoundRect(color = Color.White, alpha = alpha, cornerRadius = CornerRadius(cornerRadius.toPx()))
    }
}

internal fun highlightAlpha(active: List<Interaction>): Float =
    when {
        active.any { it is PressInteraction.Press } -> 0.18f
        active.any { it is FocusInteraction.Focus } -> 0.10f
        active.any { it is HoverInteraction.Enter } -> 0.08f
        else -> 0f
    }
