package dev.odindeck.launcher.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.data.theme.ThemePack
import dev.odindeck.launcher.ui.motion.consoleFocusRing
import dev.odindeck.launcher.ui.theme.parseHexColor

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThemeSwatchGrid(
    themes: List<ThemePack>,
    activeThemeId: String,
    firstControlFocus: FocusRequester,
    onSelectTheme: (ThemePack) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        themes.forEachIndexed { index, pack ->
            ThemeSwatchCard(
                pack = pack,
                selected = activeThemeId == pack.id,
                onClick = { onSelectTheme(pack) },
                focusRequester = if (index == 0) firstControlFocus else null,
            )
        }
    }
}

@Composable
fun ThemeSwatchCard(
    pack: ThemePack,
    selected: Boolean,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val bgColor = parseHexColor(pack.backgroundHex, Color(0xFF0B101A))
    val surfaceColor = parseHexColor(pack.surfaceHex, Color(0xFF131C2E))
    val accent = parseHexColor(pack.accentHex, Color(0xFF5CA8FF))
    val secondary = parseHexColor(pack.secondaryAccentHex, Color(0xFF7CE8FF))
    val onSurface = parseHexColor(pack.onSurfaceHex, Color.White)
    val isOled = pack.backgroundHex.equals("#000000", ignoreCase = true)
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = dev.odindeck.launcher.ui.motion.OdinDeckMotion.focusScaleSpring,
        label = "swatch_focus_scale",
    )

    val border =
        when {
            focused -> null
            selected -> BorderStroke(1.5.dp, accent.copy(alpha = 0.72f))
            else -> BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f))
        }

    val cardModifier =
        Modifier
            .width(156.dp)
            .height(76.dp)
            .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { event ->
                val isSelectKey =
                    event.key == Key.Enter ||
                        event.key == Key.NumPadEnter ||
                        event.key == Key.ButtonA ||
                        event.key == Key.DirectionCenter
                if (event.type == KeyEventType.KeyDown && isSelectKey) {
                    onClick()
                    true
                } else {
                    false
                }
            }.clickable(onClick = onClick)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }.consoleFocusRing(
                isFocused = focused,
                cornerRadius = 14.dp,
                primaryColor = accent,
                secondaryColor = secondary,
            )

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        border = border,
        shadowElevation = if (focused) 10.dp else 0.dp,
        modifier = cardModifier,
    ) {
        ThemeSwatchPreviewContent(
            name = resolveCompactThemeSwatchLabel(pack.name),
            surfaceColor = surfaceColor,
            accent = accent,
            secondary = secondary,
            onSurface = onSurface,
            isOled = isOled,
            selected = selected,
            focused = focused,
        )
    }
}

internal fun resolveCompactThemeSwatchLabel(name: String): String = name.removePrefix("OdinDeck ").trim().ifBlank { name }

@Composable
private fun ThemeSwatchPreviewContent(
    name: String,
    surfaceColor: Color,
    accent: Color,
    secondary: Color,
    onSurface: Color,
    isOled: Boolean,
    selected: Boolean,
    focused: Boolean,
) {
    Column(
        modifier = Modifier.fillMaxWidth().height(76.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(Brush.horizontalGradient(listOf(accent, secondary))),
        )
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(accent))
                Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(secondary))
                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(surfaceColor),
                )
                if (isOled) {
                    Text(
                        text = stringResource(R.string.ui_oled),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = secondary,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Medium,
                    color = onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (selected) {
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.ui_selected),
                        tint = accent,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}
