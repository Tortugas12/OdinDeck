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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.ui.theme.LocalThemePack

object ConsoleGlassTokens {
    val SurfaceColor = Color(0xE60B101A)
    val PopupSurfaceColor = Color(0xF2101827)
    val CyanAccent = Color(0xFF38BDF8)
    val VioletAccent = Color(0xFFA78BFA)
    val ScrimColor = Color(0x99000000)
    val PopupScrimColor = Color(0xCC000000)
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

    @Composable
    fun surfaceColor(): Color {
        val opacity = LocalThemePack.current.surfaceOpacity.coerceIn(0.78f, 0.96f)
        return MaterialTheme.colorScheme.surface.copy(alpha = opacity)
    }

    @Composable
    fun popupSurfaceColor(): Color {
        val opacity = (LocalThemePack.current.surfaceOpacity + 0.12f).coerceIn(0.95f, 0.99f)
        return MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = opacity)
    }

    @Composable
    fun pillSurfaceColor(): Color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.80f)

    @Composable
    fun selectedPillSurfaceColor(): Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)

    @Composable
    fun primaryAccent(): Color = MaterialTheme.colorScheme.primary

    @Composable
    fun secondaryAccent(): Color = MaterialTheme.colorScheme.secondary

    @Composable
    fun borderBrush(): Brush =
        Brush.linearGradient(
            colors =
                listOf(
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.48f),
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.42f),
                ),
        )

    @Composable
    fun elevatedBorderBrush(): Brush =
        Brush.linearGradient(
            colors =
                listOf(
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.68f),
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f),
                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.58f),
                ),
        )

    @Composable
    fun accentGradientBrush(): Brush =
        Brush.linearGradient(
            colors = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary),
        )

    @Composable
    fun surfaceHighlightBrush(): Brush =
        Brush.verticalGradient(
            colors =
                listOf(
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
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
        color = if (elevated) ConsoleGlassTokens.popupSurfaceColor() else ConsoleGlassTokens.surfaceColor(),
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
        shadowElevation = if (elevated) 20.dp else 12.dp,
        border =
            BorderStroke(
                width = 1.dp,
                brush = if (elevated) ConsoleGlassTokens.elevatedBorderBrush() else ConsoleGlassTokens.borderBrush(),
            ),
    ) {
        Column(
            modifier =
                Modifier
                    .background(ConsoleGlassTokens.surfaceHighlightBrush())
                    .padding(contentPadding),
            content = content,
        )
    }
}

@Composable
fun consoleFocusGradientBrush(): Brush {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    return remember(primary, secondary) {
        Brush.linearGradient(colors = listOf(primary, secondary))
    }
}

@Composable
fun consoleSelectedBorderBrush(): Brush {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    return remember(primary, secondary) {
        Brush.linearGradient(
            colors =
                listOf(
                    primary.copy(alpha = 0.72f),
                    secondary.copy(alpha = 0.62f),
                ),
        )
    }
}

@Composable
fun ConsoleGlassPill(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    focusedOverride: Boolean = false,
    focusRequester: FocusRequester? = null,
    onFocused: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val isFocused = focused || focusedOverride
    val themePrimary = MaterialTheme.colorScheme.primary
    val focusBrush = consoleFocusGradientBrush()
    val selectedBrush = consoleSelectedBorderBrush()
    val containerColor =
        when {
            selected -> ConsoleGlassTokens.selectedPillSurfaceColor()
            isFocused -> themePrimary.copy(alpha = 0.18f)
            else -> ConsoleGlassTokens.pillSurfaceColor()
        }
    val border =
        when {
            isFocused -> BorderStroke(width = 2.dp, brush = focusBrush)
            selected -> BorderStroke(width = 1.dp, brush = selectedBrush)
            else -> BorderStroke(width = 1.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
        }
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier =
            modifier
                .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
                .minimumInteractiveComponentSize()
                .onFocusChanged { state ->
                    focused = state.isFocused
                    if (state.isFocused) onFocused?.invoke()
                },
        shape = ConsoleGlassTokens.PillShape,
        color = containerColor,
        contentColor = if (selected || isFocused) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        border = border,
    ) {
        Row(
            modifier = Modifier.padding(contentPadding),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}
