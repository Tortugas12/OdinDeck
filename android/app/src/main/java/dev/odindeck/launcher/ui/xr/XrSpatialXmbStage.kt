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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.ui.companion.SbsDepthPlane
import dev.odindeck.launcher.ui.companion.sbsDepthPlane
import dev.odindeck.launcher.ui.input.LocalStageFocusRestoreEpoch
import kotlin.math.roundToInt

private val XmbCardBg = Color(0xFF141A26)

@Composable
fun XrSpatialXmbStage(
    state: XrSpatialXmbState,
    actions: XrSpatialXmbActions,
    modifier: Modifier = Modifier,
) {
    val hasAnchor = state.anchor != null
    val columns = resolveXmbColumns(state.gridColumns, hasAnchor)
    var focusedIndex by remember(state.anchor?.title ?: "all_games") { mutableIntStateOf(0) }
    val safeIndex = focusedIndex.coerceIn(0, (state.games.size - 1).coerceAtLeast(0))
    val focusedGame = state.games.getOrNull(safeIndex)
    val focusRestoreEpoch = LocalStageFocusRestoreEpoch.current
    val focusRequester = remember { FocusRequester() }
    var entered by remember { mutableStateOf(false) }

    LaunchedEffect(Unit, focusRestoreEpoch) {
        entered = true
        runCatching { focusRequester.requestFocus() }
    }
    LaunchedEffect(focusedGame?.id) { actions.onFocusedGameChanged(focusedGame) }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { handleXmbKey(it, state.games, safeIndex, columns, actions) { focusedIndex = it } },
    ) {
        Box(Modifier.fillMaxSize().sbsDepthPlane(SbsDepthPlane.BACKDROP).background(Color.Black))
        state.anchor?.let { anchor ->
            XmbLeftAnchorCard(anchor, entered, Modifier.align(Alignment.CenterStart))
        }
        if (state.games.isEmpty()) {
            SpatialEmptyGlassCard(
                title = state.emptyTitle,
                actionLabel = state.emptyActionLabel,
                onAction = actions.onEmptyAction,
                modifier = Modifier.align(Alignment.Center).padding(start = if (hasAnchor) 180.dp else 0.dp),
            )
        } else {
            XmbContinuousRibbon(state.games, columns, safeIndex, hasAnchor) { idx, game ->
                if (idx == safeIndex) actions.onOpenGame(game) else focusedIndex = idx
            }
        }
    }
}

@Composable
private fun XmbContinuousRibbon(
    games: List<GameItem>,
    columns: Int,
    focusedIndex: Int,
    hasAnchor: Boolean,
    onFocusAndOpen: (Int, GameItem) -> Unit,
) {
    val rows = remember(games, columns) { games.chunked(columns) }
    val focusedRow = (focusedIndex / columns).coerceIn(0, (rows.size - 1).coerceAtLeast(0))
    val cardSize =
        when {
            !hasAnchor -> 204.dp
            columns == 3 -> 220.dp
            else -> 196.dp
        }
    val density = LocalDensity.current
    val rowPitchPx = with(density) { (cardSize + 48.dp).toPx() }
    val topRestPx = with(density) { 108.dp.toPx() }
    val scrollPx by animateFloatAsState(
        targetValue = computeXmbRibbonScrollOffsetPx(focusedRow, rowPitchPx, topRestPx),
        animationSpec = spring(0.85f, 340f),
        label = "xr_xmb_ribbon_scroll",
    )
    val startRow = (focusedRow - 2).coerceAtLeast(0)
    val endRow = (focusedRow + 3).coerceAtMost(rows.lastIndex)
    val containerPadding =
        if (hasAnchor) {
            Modifier.padding(start = 284.dp, end = 48.dp)
        } else {
            Modifier.padding(horizontal = 64.dp)
        }
    val rowArrangement =
        if (hasAnchor) {
            Arrangement.spacedBy(22.dp)
        } else {
            Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally)
        }

    Box(Modifier.fillMaxSize().then(containerPadding)) {
        for (rowIdx in startRow..endRow) {
            Row(
                modifier = Modifier.fillMaxWidth().offset { IntOffset(0, (scrollPx + rowIdx * rowPitchPx).roundToInt()) },
                horizontalArrangement = rowArrangement,
            ) {
                rows[rowIdx].forEachIndexed { colIdx, game ->
                    val globalIdx = rowIdx * columns + colIdx
                    XmbGameTile(game, cardSize, rowIdx, focusedRow, globalIdx == focusedIndex) { onFocusAndOpen(globalIdx, game) }
                }
            }
        }
    }
}

@Composable
private fun XmbGameTile(
    game: GameItem,
    cardSize: Dp,
    rowIdx: Int,
    focusedRow: Int,
    isFocusedGame: Boolean,
    onClick: () -> Unit,
) {
    val plane = resolveXmbItemPlane(rowIdx, focusedRow, isFocusedGame)
    val motion = spring<Float>(0.82f, 360f)
    val targetScale =
        if (isFocusedGame) {
            1.13f
        } else if (rowIdx == focusedRow) {
            1f
        } else {
            0.92f
        }
    val scale by animateFloatAsState(targetScale, motion, label = "xr_xmb_tile_scale")
    val alpha by animateFloatAsState(if (rowIdx == focusedRow) 1f else 0.78f, motion, label = "xr_xmb_tile_alpha")
    val shape = RoundedCornerShape(18.dp)
    val border = if (isFocusedGame) BorderStroke(2.5.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, Color.White.copy(0.14f))

    val planeModifier =
        if (plane != SbsDepthPlane.BACKGROUND_ROWS) {
            Modifier.sbsDepthPlane(plane)
        } else {
            Modifier
        }

    Column(
        modifier =
            Modifier
                .width(cardSize)
                .then(planeModifier)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                }.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .size(cardSize)
                .clip(shape)
                .background(XmbCardBg)
                .border(border, shape),
            contentAlignment = Alignment.Center,
        ) {
            SpatialArtworkOrTitle(game.effectiveCover ?: game.effectiveHero, game.title)
        }
        Text(
            text = game.title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (isFocusedGame) FontWeight.SemiBold else FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun handleXmbKey(
    event: KeyEvent,
    games: List<GameItem>,
    safeIndex: Int,
    columns: Int,
    actions: XrSpatialXmbActions,
    onSetIndex: (Int) -> Unit,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val lastIdx = (games.size - 1).coerceAtLeast(0)
    return when (event.key) {
        Key.DirectionLeft -> true.also { onSetIndex((safeIndex - 1).coerceAtLeast(0)) }
        Key.DirectionRight -> true.also { onSetIndex((safeIndex + 1).coerceAtMost(lastIdx)) }
        Key.DirectionUp -> true.also { onSetIndex((safeIndex - columns).coerceAtLeast(0)) }
        Key.DirectionDown -> true.also { onSetIndex((safeIndex + columns).coerceAtMost(lastIdx)) }
        Key.Enter, Key.DirectionCenter, Key.ButtonA -> true.also { confirmXmbSelection(games, safeIndex, actions) }
        Key.ButtonX -> true.also { games.getOrNull(safeIndex)?.let(actions.onQuickActionGame) }
        Key.Escape, Key.ButtonB -> true.also { actions.onBack() }
        else -> false
    }
}

private fun confirmXmbSelection(
    games: List<GameItem>,
    safeIndex: Int,
    actions: XrSpatialXmbActions,
) {
    val game = games.getOrNull(safeIndex)
    if (game != null) {
        actions.onOpenGame(game)
    } else if (games.isEmpty()) {
        actions.onEmptyAction()
    }
}
