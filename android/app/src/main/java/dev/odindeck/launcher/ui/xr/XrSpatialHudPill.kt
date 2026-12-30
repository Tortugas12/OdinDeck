package dev.odindeck.launcher.ui.xr

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.media.MediaSessionSnapshot
import dev.odindeck.launcher.ui.ConsoleTab
import dev.odindeck.launcher.ui.companion.SbsDepthPlane
import dev.odindeck.launcher.ui.companion.sbsDepthPlane
import dev.odindeck.launcher.ui.components.ConsoleGlassTokens
import dev.odindeck.launcher.ui.components.resolveCarouselTabSlots
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private val HudBadgeColor = Color(0x3340C4FF)
private const val CLOCK_REFRESH_INTERVAL_MS = 30_000L
private const val XR_HUD_MAX_VISIBLE_TABS = 5

@Composable
fun XrSpatialHudPill(
    tabs: List<ConsoleTab>,
    activeTab: ConsoleTab,
    receded: Boolean,
    onSelectTab: (ConsoleTab) -> Unit,
    modifier: Modifier = Modifier,
    transitionForward: Boolean = true,
    mediaStateFlow: StateFlow<MediaSessionSnapshot>? = null,
    onOpenQuickDrawer: () -> Unit = {},
    onOpenMediaDrawer: () -> Unit = onOpenQuickDrawer,
    onPrevTab: () -> Unit = {},
    onNextTab: () -> Unit = {},
) {
    val animatedAlpha by animateFloatAsState(
        targetValue = if (receded) 0.42f else 1f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
        label = "xr_hud_pill_alpha",
    )
    val plane = if (receded) SbsDepthPlane.HUD_ANCHOR else SbsDepthPlane.FOCUSED_ROW
    val clockText = rememberSpatialClockText()
    val pillShape = RoundedCornerShape(999.dp)
    val borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.32f)

    Box(
        modifier = modifier.fillMaxWidth().padding(top = 14.dp, start = 24.dp, end = 24.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Row(
            modifier =
                Modifier
                    .sbsDepthPlane(plane)
                    .graphicsLayer { alpha = animatedAlpha }
                    .height(48.dp)
                    .clip(pillShape)
                    .background(ConsoleGlassTokens.surfaceColor())
                    .border(BorderStroke(1.dp, borderColor), pillShape)
                    .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ShoulderHintChip("L1", onClick = onPrevTab)
            AnimatedContent(
                targetState = activeTab,
                transitionSpec = {
                    val sign = if (transitionForward) 1 else -1
                    (
                        slideInHorizontally(tween(180, easing = FastOutSlowInEasing)) { sign * (it / 6) } +
                            fadeIn(tween(160))
                    ) togetherWith (
                        slideOutHorizontally(tween(140, easing = FastOutSlowInEasing)) { -sign * (it / 6) } +
                            fadeOut(tween(120))
                    )
                },
                contentAlignment = Alignment.Center,
                modifier = Modifier.widthIn(min = 340.dp, max = 440.dp),
                label = "xr_hud_tab_carousel",
            ) { currentActive ->
                val slots = resolveCarouselTabSlots(tabs, currentActive, XR_HUD_MAX_VISIBLE_TABS)
                val centerIndex = if (slots.size == 2) 0 else slots.size / 2
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                ) {
                    slots.forEachIndexed { index, tab ->
                        val distance = abs(index - centerIndex)
                        val itemAlpha =
                            when (distance) {
                                0 -> 1f
                                1 -> 0.80f
                                else -> 0.48f
                            }
                        SpatialTabPill(
                            label = tab.label,
                            selected = distance == 0,
                            itemAlpha = itemAlpha,
                            onClick = { onSelectTab(tab) },
                        )
                    }
                }
            }
            ShoulderHintChip("R1", onClick = onNextTab)
            XrMediaPlayingPill(mediaStateFlow = mediaStateFlow, onClick = onOpenMediaDrawer)
            Xr3dBadge()
            Text(
                text = clockText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(start = 2.dp),
            )
        }
    }
}

@Composable
fun XrHomeCategoryPillRow(
    selected: XrHomeCategory,
    onSelect: (XrHomeCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rowShape = RoundedCornerShape(999.dp)
    Row(
        modifier =
            modifier
                .sbsDepthPlane(SbsDepthPlane.FOCUSED_ROW)
                .clip(rowShape)
                .background(ConsoleGlassTokens.pillSurfaceColor())
                .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)), rowShape)
                .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        XrHomeCategory.entries.forEach { category ->
            SpatialTabPill(category.label, category == selected) { onSelect(category) }
        }
    }
}

@Composable
private fun SpatialTabPill(
    label: String,
    selected: Boolean,
    itemAlpha: Float = 1f,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(999.dp)
    val bgColor = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.26f) else Color.Transparent
    val textColor = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier =
            Modifier
                .alpha(itemAlpha)
                .clip(shape)
                .background(bgColor)
                .focusProperties { canFocus = false }
                .clickable(onClick = onClick)
                .padding(horizontal = 11.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = textColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ShoulderHintChip(
    label: String,
    onClick: () -> Unit = {},
) {
    Surface(
        shape = ConsoleGlassTokens.PillShape,
        color = ConsoleGlassTokens.pillSurfaceColor(),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier =
            Modifier
                .clip(ConsoleGlassTokens.PillShape)
                .focusProperties { canFocus = false }
                .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun XrMediaPlayingPill(
    mediaStateFlow: StateFlow<MediaSessionSnapshot>?,
    onClick: () -> Unit,
) {
    val active = mediaStateFlow?.collectAsStateWithLifecycle()?.value?.activeSession
    if (active?.isPlaying != true) return
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier =
            Modifier
                .clip(shape)
                .background(HudBadgeColor)
                .border(BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)), shape)
                .focusProperties { canFocus = false }
                .clickable(onClick = onClick)
                .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            text = "♪",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun Xr3dBadge() {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier =
            Modifier
                .clip(shape)
                .background(HudBadgeColor)
                .border(BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)), shape)
                .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = stringResource(R.string.ui_xr_3d),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun rememberSpatialClockText(): String {
    val formatter = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    var text by remember { mutableStateOf(formatter.format(Date())) }
    LaunchedEffect(Unit) {
        while (true) {
            text = formatter.format(Date())
            delay(CLOCK_REFRESH_INTERVAL_MS)
        }
    }
    return text
}
