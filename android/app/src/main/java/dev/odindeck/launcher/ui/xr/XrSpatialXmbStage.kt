package dev.odindeck.launcher.ui.xr

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.core.model.FilterState
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.ui.companion.SbsDepthPlane
import dev.odindeck.launcher.ui.companion.sbsDepthPlane
import dev.odindeck.launcher.ui.components.ConsoleGlassPill
import dev.odindeck.launcher.ui.components.UnifiedFilterBar
import dev.odindeck.launcher.ui.input.LocalExternalPresentationHost
import dev.odindeck.launcher.ui.input.LocalStageFocusRestoreEpoch
import dev.odindeck.launcher.ui.input.acquireFocusWithRetry
import dev.odindeck.launcher.ui.input.blockFocusEntry
import kotlin.math.roundToInt

@Composable
fun XrSpatialXmbStage(
    state: XrSpatialXmbState,
    actions: XrSpatialXmbActions,
    modifier: Modifier = Modifier,
) {
    val hasAnchor = state.anchor != null
    val columns = resolveXmbColumns(state.gridColumns, hasAnchor)
    var xmbNav by
        remember(state.anchor?.title ?: "all_games", state.filter.hasActiveFilters) {
            mutableStateOf(SpatialXmbNavState(filterFocused = state.games.isEmpty()))
        }
    var wasGamesEmpty by
        remember(state.anchor?.title ?: "all_games", state.filter.hasActiveFilters) {
            mutableStateOf(state.games.isEmpty())
        }
    LaunchedEffect(state.games.isEmpty(), state.games.size) {
        val isNowEmpty = state.games.isEmpty()
        xmbNav = reconcileSpatialXmbNavForCatalogChange(xmbNav, wasEmpty = wasGamesEmpty, itemCount = state.games.size)
        wasGamesEmpty = isNowEmpty
    }
    val safeIndex = xmbNav.itemIndex.coerceIn(0, (state.games.size - 1).coerceAtLeast(0))
    val focusedGame = if (xmbNav.filterFocused) null else state.games.getOrNull(safeIndex)
    val focusRequester = remember { FocusRequester() }
    var entered by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { entered = true }
    SpatialXmbFocusEffect(focusRequester = focusRequester, showFilterBar = state.showFilterBar)
    LaunchedEffect(focusedGame?.id) { actions.onFocusedGameChanged(focusedGame) }

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .blockFocusEntry(state.showFilterBar)
                    .onPreviewKeyEvent { event ->
                        if (state.showFilterBar) return@onPreviewKeyEvent false
                        handleXmbKey(
                            event = event,
                            nav = xmbNav,
                            games = state.games,
                            safeIndex = safeIndex,
                            columns = columns,
                            hasActiveFilters = state.filter.hasActiveFilters,
                            actions = actions,
                            onUpdateNav = { xmbNav = it },
                        )
                    }.focusRequester(focusRequester)
                    .focusable(),
        ) {
            Box(Modifier.fillMaxSize().sbsDepthPlane(SbsDepthPlane.BACKDROP).background(Color.Black))
            state.anchor?.let { anchor ->
                XmbLeftAnchorCard(anchor, entered, Modifier.align(Alignment.CenterStart))
            }
            SpatialXmbStageContent(
                state = state,
                columns = columns,
                safeIndex = safeIndex,
                hasAnchor = hasAnchor,
                filterFocused = xmbNav.filterFocused,
                actions = actions,
                onSelectIndex = { idx -> xmbNav = xmbNav.copy(filterFocused = false, itemIndex = idx) },
                modifier = Modifier.align(Alignment.Center),
            )
            SpatialXmbFilterPill(
                showFilterBar = state.showFilterBar,
                hasActiveFilters = state.filter.hasActiveFilters,
                filterFocused = xmbNav.filterFocused,
                onClick = {
                    xmbNav = xmbNav.copy(filterFocused = true)
                    actions.onToggleFilterBar()
                },
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 14.dp, end = 48.dp),
            )
        }
        if (state.showFilterBar) {
            SpatialXmbFilterOverlay(
                state = state,
                actions = actions,
            )
        }
    }
}

@Composable
private fun SpatialXmbStageContent(
    state: XrSpatialXmbState,
    columns: Int,
    safeIndex: Int,
    hasAnchor: Boolean,
    filterFocused: Boolean,
    actions: XrSpatialXmbActions,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.games.isEmpty()) {
        val hasFilters = state.filter.hasActiveFilters
        SpatialEmptyGlassCard(
            title = if (hasFilters) "No matching games" else state.emptyTitle,
            actionLabel = if (hasFilters) "Reset Filters" else state.emptyActionLabel,
            onAction = {
                if (hasFilters) actions.onFilterChange(FilterState()) else actions.onEmptyAction()
            },
            modifier = modifier.padding(start = if (hasAnchor) 180.dp else 0.dp),
        )
    } else {
        XmbContinuousRibbon(
            games = state.games,
            columns = columns,
            focusedIndex = if (filterFocused) -1 else safeIndex,
            hasAnchor = hasAnchor,
        ) { idx, game ->
            if (!filterFocused && idx == safeIndex) {
                actions.onOpenGame(game)
            } else {
                onSelectIndex(idx)
            }
        }
    }
}

@Composable
private fun SpatialXmbFilterOverlay(
    state: XrSpatialXmbState,
    actions: XrSpatialXmbActions,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .sbsDepthPlane(SbsDepthPlane.OVERLAY_SCRIM)
                    .background(dev.odindeck.launcher.ui.components.ConsoleGlassTokens.ScrimColor)
                    .pointerInput(Unit) { detectTapGestures { actions.onToggleFilterBar() } }
                    .focusProperties { canFocus = false },
        )
        Box(
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(start = 48.dp, top = 64.dp, end = 48.dp)
                    .sbsDepthPlane(SbsDepthPlane.OVERLAY)
                    .pointerInput(Unit) { detectTapGestures { } },
        ) {
            UnifiedFilterBar(
                filter = state.filter,
                onFilterChange = actions.onFilterChange,
                collections = state.collections,
                onManageCollections = actions.onManageCollections,
                activeEditingFieldKey = state.activeFilterEditingFieldKey,
                onRequestEditField = actions.onFilterEditingFieldChange,
                isActiveLayer = state.isFilterBarActiveLayer,
            )
        }
    }
}

@Composable
private fun SpatialXmbFilterPill(
    showFilterBar: Boolean,
    hasActiveFilters: Boolean,
    filterFocused: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ConsoleGlassPill(
        selected = showFilterBar || hasActiveFilters,
        focusedOverride = filterFocused,
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
        modifier = modifier.sbsDepthPlane(SbsDepthPlane.HUD_ANCHOR),
    ) {
        Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
        Text(
            text = if (hasActiveFilters) "Filter •" else "Filter",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun SpatialXmbFocusEffect(
    focusRequester: FocusRequester,
    showFilterBar: Boolean,
) {
    val inputModeManager = LocalInputModeManager.current
    val focusRestoreEpoch = LocalStageFocusRestoreEpoch.current
    val windowInfo = LocalWindowInfo.current
    val isExternalPresentation = LocalExternalPresentationHost.current
    val effectiveWindowFocused = windowInfo.isWindowFocused || isExternalPresentation
    LaunchedEffect(Unit, focusRestoreEpoch, showFilterBar, effectiveWindowFocused) {
        if (!showFilterBar && effectiveWindowFocused) {
            acquireFocusWithRetry(
                focusRequester = focusRequester,
                inputModeManager = inputModeManager,
                isWindowFocused = { windowInfo.isWindowFocused || isExternalPresentation },
            )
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

    Box(Modifier.fillMaxSize().clipToBounds().then(containerPadding)) {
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
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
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
    nav: SpatialXmbNavState,
    games: List<GameItem>,
    safeIndex: Int,
    columns: Int,
    hasActiveFilters: Boolean,
    actions: XrSpatialXmbActions,
    onUpdateNav: (SpatialXmbNavState) -> Unit,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    return when (event.key) {
        Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown -> {
            onUpdateNav(stepSpatialXmbNav(nav, event.key.nativeKeyCode, games.size, columns))
            true
        }
        Key.Enter, Key.DirectionCenter, Key.ButtonA -> {
            if (nav.filterFocused) {
                actions.onToggleFilterBar()
            } else {
                confirmXmbSelection(games, safeIndex, hasActiveFilters, actions)
            }
            true
        }
        Key.ButtonY -> true.also { actions.onToggleFilterBar() }
        Key.ButtonX -> {
            if (!nav.filterFocused) games.getOrNull(safeIndex)?.let(actions.onQuickActionGame)
            true
        }
        Key.Escape, Key.ButtonB -> true.also { actions.onBack() }
        else -> false
    }
}

private fun confirmXmbSelection(
    games: List<GameItem>,
    safeIndex: Int,
    hasActiveFilters: Boolean,
    actions: XrSpatialXmbActions,
) {
    val game = games.getOrNull(safeIndex)
    if (game != null) {
        actions.onOpenGame(game)
    } else if (games.isEmpty()) {
        if (hasActiveFilters) actions.onFilterChange(FilterState()) else actions.onEmptyAction()
    }
}
