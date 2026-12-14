package dev.odindeck.launcher.ui.xr

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.ui.companion.SbsDepthPlane
import dev.odindeck.launcher.ui.companion.sbsDepthPlane
import dev.odindeck.launcher.ui.input.LocalStageFocusRestoreEpoch
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.systems.SystemIconBadge
import kotlin.math.roundToInt

private val CarouselCardSize = 248.dp
private val CarouselCardSpacing = 296.dp
private val CarouselCardBg = Color(0xFF141A26)

@Composable
fun XrSpatialCarouselStage(
    state: XrSpatialCarouselState,
    actions: XrSpatialCarouselActions,
    modifier: Modifier = Modifier,
    isActiveLayer: Boolean = true,
) {
    val focusRestoreEpoch = LocalStageFocusRestoreEpoch.current
    val inputModeManager = LocalInputModeManager.current
    val focusRequester = remember { FocusRequester() }
    val safeIndex = state.focusedIndex.coerceIn(0, (state.items.size - 1).coerceAtLeast(0))
    val focusedItem = state.items.getOrNull(safeIndex)
    LaunchedEffect(isActiveLayer, focusRestoreEpoch) {
        if (isActiveLayer) {
            acquireFocusWithRetry(focusRequester, inputModeManager)
        }
    }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { handleCarouselKey(it, state, safeIndex, focusedItem, actions) },
    ) {
        SpatialBackdropAura(heroUrl = state.heroUrl)
        if (state.homeCategory != null) {
            Box(Modifier.fillMaxWidth().padding(top = 60.dp), contentAlignment = Alignment.TopCenter) {
                XrHomeCategoryPillRow(selected = state.homeCategory, onSelect = actions.onSelectHomeCategory)
            }
        }
        if (state.items.isEmpty()) {
            SpatialEmptyGlassCard(
                title = state.emptyTitle,
                actionLabel = state.emptyActionLabel,
                onAction = actions.onEmptyAction,
                modifier = Modifier.align(Alignment.Center).padding(top = 104.dp),
            )
        } else {
            CarouselCardDeck(state.items, safeIndex, focusedItem, actions)
        }
    }
}

@Composable
private fun CarouselCardDeck(
    items: List<XrCarouselItem>,
    focusedIndex: Int,
    focusedItem: XrCarouselItem?,
    actions: XrSpatialCarouselActions,
) {
    val density = LocalDensity.current
    val spacingPx = with(density) { CarouselCardSpacing.toPx() }
    val cameraDist = 12f * density.density
    val visibleStart = (focusedIndex - 3).coerceAtLeast(0)
    val visibleEnd = (focusedIndex + 3).coerceAtMost(items.lastIndex)

    Column(
        modifier = Modifier.fillMaxSize().padding(top = 104.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            for (index in visibleStart..visibleEnd) {
                val item = items[index]
                CarouselCard(item, index - focusedIndex, index == focusedIndex, spacingPx, cameraDist) {
                    if (index == focusedIndex) actions.onSelectItem(item) else actions.onFocusIndexChanged(index)
                }
            }
        }
        if (focusedItem != null) {
            Column(
                modifier = Modifier.sbsDepthPlane(SbsDepthPlane.FOCUSED_ROW).padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = focusedItem.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = focusedItem.subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun CarouselCard(
    item: XrCarouselItem,
    offset: Int,
    isFocused: Boolean,
    spacingPx: Float,
    cameraDist: Float,
    onClick: () -> Unit,
) {
    val pose = computeCarouselCardPose(offset = offset, isFocused = isFocused)
    val motion = spring<Float>(dampingRatio = 0.82f, stiffness = 360f)
    val tx by animateFloatAsState(offset * spacingPx, motion, label = "xr_card_tx")
    val scale by animateFloatAsState(pose.scale, motion, label = "xr_card_scale")
    val rotY by animateFloatAsState(pose.rotationYDeg, motion, label = "xr_card_rotY")
    val alpha by animateFloatAsState(pose.alpha, motion, label = "xr_card_alpha")
    val shape = RoundedCornerShape(22.dp)
    val border =
        if (isFocused) {
            BorderStroke(2.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
        }

    Box(
        modifier =
            Modifier
                .offset { IntOffset(tx.roundToInt(), 0) }
                .sbsDepthPlane(pose.depthPlane)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    rotationY = rotY
                    this.alpha = alpha
                    cameraDistance = cameraDist
                }.size(CarouselCardSize)
                .clip(shape)
                .background(CarouselCardBg)
                .border(border, shape)
                .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        when (item) {
            is XrCarouselItem.Game ->
                SpatialArtworkOrTitle(item.game.effectiveCover ?: item.game.effectiveHero, item.title)
            is XrCarouselItem.Platform ->
                SystemIconBadge(slug = item.platform.slug, customIconPath = item.platform.customIconPath, size = 124.dp)
            is XrCarouselItem.Collection ->
                SpatialArtworkOrTitle(item.coverUrl, item.name)
        }
    }
}

private fun handleCarouselKey(
    event: KeyEvent,
    state: XrSpatialCarouselState,
    safeIndex: Int,
    focusedItem: XrCarouselItem?,
    actions: XrSpatialCarouselActions,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    return when (event.key) {
        Key.DirectionLeft -> stepCarousel(safeIndex, -1, state.items.size, actions)
        Key.DirectionRight -> stepCarousel(safeIndex, 1, state.items.size, actions)
        Key.DirectionUp -> stepCategoryIfPresent(state.homeCategory, -1, actions)
        Key.DirectionDown -> stepCategoryIfPresent(state.homeCategory, 1, actions)
        Key.Enter, Key.DirectionCenter, Key.ButtonA ->
            true.also {
                if (focusedItem != null) {
                    actions.onSelectItem(focusedItem)
                } else if (state.items.isEmpty()) {
                    actions.onEmptyAction()
                }
            }
        Key.ButtonX -> true.also { (focusedItem as? XrCarouselItem.Game)?.let { actions.onQuickActionGame(it.game) } }
        else -> false
    }
}

private fun stepCarousel(
    safeIndex: Int,
    delta: Int,
    itemCount: Int,
    actions: XrSpatialCarouselActions,
): Boolean {
    actions.onFocusIndexChanged(stepCarouselIndex(safeIndex, delta, itemCount))
    return true
}

private fun stepCategoryIfPresent(
    category: XrHomeCategory?,
    delta: Int,
    actions: XrSpatialCarouselActions,
): Boolean {
    if (category == null) return false
    actions.onSelectHomeCategory(stepHomeCategory(category, delta))
    return true
}
