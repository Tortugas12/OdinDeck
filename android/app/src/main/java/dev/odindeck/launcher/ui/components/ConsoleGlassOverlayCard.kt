@file:Suppress("MatchingDeclarationName")

package dev.odindeck.launcher.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

object ConsoleGlassTokens {
    val SurfaceColor = Color(0xE60B101A)
    val PopupSurfaceColor = Color(0xF2101827)
    val CyanAccent = Color(0xFF38BDF8)
    val VioletAccent = Color(0xFFA78BFA)
    val ScrimColor = Color(0x99000000)
    val PillSurfaceColor = Color(0xCC162033)
    val SelectedPillSurfaceColor = Color(0x3D38BDF8)
    val CardShape: Shape = RoundedCornerShape(22.dp)
    val PopupShape: Shape = RoundedCornerShape(20.dp)
    val PillShape: Shape = RoundedCornerShape(999.dp)

    val BorderBrush: Brush =
        Brush.linearGradient(
            colors =
                listOf(
                    CyanAccent.copy(alpha = 0.48f),
                    Color.White.copy(alpha = 0.14f),
                    VioletAccent.copy(alpha = 0.42f),
                ),
        )

    val ElevatedBorderBrush: Brush =
        Brush.linearGradient(
            colors =
                listOf(
                    CyanAccent.copy(alpha = 0.68f),
                    Color.White.copy(alpha = 0.22f),
                    VioletAccent.copy(alpha = 0.58f),
                ),
        )

    val SurfaceHighlightBrush: Brush =
        Brush.verticalGradient(
            colors =
                listOf(
                    Color.White.copy(alpha = 0.08f),
                    Color.Transparent,
                ),
        )
}

@Composable
fun ConsoleGlassOverlayCard(
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
    shape: Shape = if (elevated) ConsoleGlassTokens.PopupShape else ConsoleGlassTokens.CardShape,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = if (elevated) ConsoleGlassTokens.PopupSurfaceColor else ConsoleGlassTokens.SurfaceColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
        shadowElevation = if (elevated) 20.dp else 12.dp,
        border =
            BorderStroke(
                width = 1.dp,
                brush = if (elevated) ConsoleGlassTokens.ElevatedBorderBrush else ConsoleGlassTokens.BorderBrush,
            ),
    ) {
        Column(
            modifier =
                Modifier
                    .background(ConsoleGlassTokens.SurfaceHighlightBrush)
                    .padding(contentPadding),
            content = content,
        )
    }
}

@Composable
fun ConsoleGlassPill(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val containerColor =
        when {
            selected -> ConsoleGlassTokens.SelectedPillSurfaceColor
            focused -> ConsoleGlassTokens.CyanAccent.copy(alpha = 0.18f)
            else -> ConsoleGlassTokens.PillSurfaceColor
        }
    val borderColor =
        when {
            focused -> ConsoleGlassTokens.CyanAccent
            selected -> ConsoleGlassTokens.CyanAccent.copy(alpha = 0.72f)
            else -> Color.White.copy(alpha = 0.16f)
        }
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier =
            modifier
                .minimumInteractiveComponentSize()
                .onFocusChanged { focused = it.isFocused },
        shape = ConsoleGlassTokens.PillShape,
        color = containerColor,
        contentColor = if (selected || focused) Color.White else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(width = if (focused) 1.5.dp else 1.dp, color = borderColor),
    ) {
        Row(
            modifier = Modifier.padding(contentPadding),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}
