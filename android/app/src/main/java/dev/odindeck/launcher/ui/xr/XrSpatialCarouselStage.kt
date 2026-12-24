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
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.draw.clipToBounds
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
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.ui.companion.SbsDepthPlane
import dev.odindeck.launcher.ui.companion.sbsDepthPlane
import dev.odindeck.launcher.ui.input.LocalExternalPresentationHost
import dev.odindeck.launcher.ui.input.LocalStageFocusRestoreEpoch
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.systems.SystemIconBadge
import kotlin.math.abs
import kotlin.math.roundToInt

private val CarouselCardSize = 248.dp
private val CarouselCardSpacing = 296.dp

internal fun computeCarouselEdgeFadeAlpha(
    cardCenterOffsetPx: Float,
    cardHalfWidthPx: Float,
    viewportHalfWidthPx: Float,
    safeMarginPx: Float,
): Float {
    if (viewportHalfWidthPx <= 0f) return 1f
    val safeLimit = (viewportHalfWidthPx - safeMarginPx.coerceAtLeast(0f)).coerceAtLeast(1f)
    val absCenter = abs(cardCenterOffsetPx)
    val outerEdge = absCenter + cardHalfWidthPx.coerceAtLeast(0f)
    if (outerEdge <= safeLimit) return 1f
    if (absCenter >= safeLimit) return 0f
    val fadeSpan = cardHalfWidthPx.coerceAtLeast(1f)
    return ((safeLimit - absCenter) / fadeSpan).coerceIn(0f, 1f)
}

@Composable
fun XrSpatialCarouselStage(
    state: XrSpatialCarouselState,
    actions: XrSpatialCarouselActions,
    modifier: Modifier = Modifier,
    isActiveLayer: Boolean = true,
) {
    val focusRestoreEpoch = LocalStageFocusRestoreEpoch.current
    val inputModeManager = LocalInputModeManager.current
    val windowInfo = LocalWindowInfo.current
    val isExternalPresentation = LocalExternalPresentationHost.current
    val effectiveWindowFocused = windowInfo.isWindowFocused || isExternalPresentation
    val focusRequester = remember { FocusRequester() }
    val safeIndex = state.focusedIndex.coerceIn(0, (state.items.size - 1).coerceAtLeast(0))
    val focusedItem = state.items.getOrNull(safeIndex)
    LaunchedEffect(isActiveLayer, focusRestoreEpoch, effectiveWindowFocused) {
        if (isActiveLayer && effectiveWindowFocused) {
            acquireFocusWithRetry(
                focusRequester = focusRequester,
                inputModeManager = inputModeManager,
                isWindowFocused = { windowInfo.isWindowFocused || isExternalPresentation },
            )
        }
    }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .onPreviewKeyEvent { handleCarouselKey(it, state, safeIndex, focusedItem, actions) }
                .focusRequester(focusRequester)
                .focusable(),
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
    val cameraDist = 12f * density.density
    val visibleStart = (focusedIndex - 3).coerceAtLeast(0)
    val visibleEnd = (focusedIndex + 3).coerceAtMost(items.lastIndex)

    Column(
        modifier = Modifier.fillMaxSize().padding(top = 104.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth().weight(1f).clipToBounds(),
            contentAlignment = Alignment.Center,
        ) {
            val cardSize = if (maxWidth < 760.dp) 204.dp else CarouselCardSize
            val spacingDp = if (maxWidth < 760.dp) 224.dp else CarouselCardSpacing
            val spacingPx = with(density) { spacingDp.toPx() }
            val viewportHalfWidthPx = with(density) { (maxWidth / 2f).toPx() }
            val cardHalfWidthPx = with(density) { (cardSize / 2f).toPx() }
            val safeMarginPx = with(density) { 24.dp.toPx() }
            for (index in visibleStart..visibleEnd) {
                val item = items[index]
                val offset = index - focusedIndex
                val isFocused = index == focusedIndex
                val pose = computeCarouselCardPose(offset = offset, isFocused = isFocused)
                val edgeFadeAlpha =
                    computeCarouselEdgeFadeAlpha(
                        cardCenterOffsetPx = offset * spacingPx,
                        cardHalfWidthPx = cardHalfWidthPx * pose.scale,
                        viewportHalfWidthPx = viewportHalfWidthPx,
                        safeMarginPx = safeMarginPx,
                    )
                if (edgeFadeAlpha <= 0.01f && offset != 0) continue
                CarouselCard(item, offset, isFocused, cardSize, spacingPx, cameraDist, edgeFadeAlpha) {
                    if (isFocused) actions.onSelectItem(item) else actions.onFocusIndexChanged(index)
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
    cardSize: Dp,
    spacingPx: Float,
    cameraDist: Float,
    edgeFadeAlpha: Float,
    onClick: () -> Unit,
) {
    val pose = computeCarouselCardPose(offset = offset, isFocused = isFocused)
    val motion = spring<Float>(dampingRatio = 0.82f, stiffness = 360f)
    val tx by animateFloatAsState(offset * spacingPx, motion, label = "xr_card_tx")
    val scale by animateFloatAsState(pose.scale, motion, label = "xr_card_scale")
    val rotY by animateFloatAsState(pose.rotationYDeg, motion, label = "xr_card_rotY")
    val alpha by animateFloatAsState(pose.alpha * edgeFadeAlpha, motion, label = "xr_card_alpha")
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
                }.size(cardSize)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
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
