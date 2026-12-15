package dev.odindeck.launcher.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.core.model.FilterState
import dev.odindeck.launcher.core.model.GameCollection
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.components.ActiveFilterSummaryStrip
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleHeaderIconButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTabHeader
import dev.odindeck.launcher.ui.components.FavoriteHeartColor
import dev.odindeck.launcher.ui.components.SquareGameTile
import dev.odindeck.launcher.ui.components.UnifiedFilterBar
import dev.odindeck.launcher.ui.components.rememberIsCompactPortrait
import dev.odindeck.launcher.ui.components.resolveEffectiveGridColumns
import dev.odindeck.launcher.ui.input.LocalFocusMemoryStore
import dev.odindeck.launcher.ui.input.LocalStageFocusRestoreEpoch
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.blockFocusEntry
import dev.odindeck.launcher.ui.input.rememberStageFocusRestoreEpoch
import dev.odindeck.launcher.ui.systems.SystemIconBadge
import androidx.compose.foundation.lazy.itemsIndexed as rowItemsIndexed

@Composable
fun SystemLibraryScreen(
    platform: PlatformItem?,
    games: List<GameItem>,
    filter: FilterState,
    showFilterBar: Boolean,
    onToggleFilterBar: () -> Unit,
    onFilterChange: (FilterState) -> Unit,
    onOpenGame: (GameItem) -> Unit,
    onFocusGame: (GameItem) -> Unit,
    onSyncNow: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    showBackButton: Boolean = platform != null,
    gridColumns: Int = LauncherPreferences.DEFAULT_GRID_COLUMNS,
    libraryLayoutMode: String = LauncherPreferences.LIBRARY_LAYOUT_GRID,
    collections: List<GameCollection> = emptyList(),
    onManageCollections: (() -> Unit)? = null,
    onScrapeSystemArtwork: (() -> Unit)? = null,
    onToggleFavoritePlatform: (() -> Unit)? = null,
    onWakePc: (() -> Unit)? = null,
    onOpenQuickActions: ((GameItem) -> Unit)? = null,
    activeFilterEditingFieldKey: String? = null,
    onFilterEditingFieldChange: ((String?) -> Unit)? = null,
    isActiveLayer: Boolean = true,
) {
    val screenKey = platform?.let { "system:${it.id}" } ?: "tab:ALL_GAMES"
    val filterCloseEpoch = rememberStageFocusRestoreEpoch(showFilterBar)
    val installedCount = remember(games) { games.count { it.isInstalled } }
    val subtitleSuffix = if (platform == null) " • RomM, Local & Streaming" else ""
    val subtitle = "$installedCount installed • ${games.size} shown$subtitleSuffix"

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding)
                .padding(top = ConsoleScreenChrome.ScreenTopPadding),
    ) {
        ConsoleTabHeader(
            title = platform?.name ?: "All Games",
            subtitle = subtitle,
            onBack = if (showBackButton) onBack else null,
            modifier = Modifier.blockFocusEntry(showFilterBar),
            leadingBadge =
                platform?.let { p ->
                    { SystemIconBadge(slug = p.fsSlug.ifBlank { p.slug }, customIconPath = p.customIconPath, size = 40.dp) }
                },
            trailingContent = {
                LibraryHeaderActions(
                    platform = platform,
                    onToggleFavoritePlatform = onToggleFavoritePlatform,
                    onWakePc = onWakePc,
                    onScrapeSystemArtwork = onScrapeSystemArtwork,
                    onToggleFilterBar = onToggleFilterBar,
                    onSyncNow = onSyncNow,
                )
            },
        )

        LibraryFilterSection(
            showFilterBar = showFilterBar,
            filter = filter,
            collections = collections,
            activeFilterEditingFieldKey = activeFilterEditingFieldKey,
            isActiveLayer = isActiveLayer,
            onFilterChange = onFilterChange,
            onToggleFilterBar = onToggleFilterBar,
            onManageCollections = onManageCollections,
            onFilterEditingFieldChange = onFilterEditingFieldChange,
        )

        Spacer(Modifier.height(8.dp))

        Box(modifier = Modifier.weight(1f).blockFocusEntry(showFilterBar)) {
            if (games.isEmpty()) {
                LibraryEmptyState(
                    platform = platform,
                    filter = filter,
                    showFilterBar = showFilterBar,
                    onFilterChange = onFilterChange,
                    onSyncNow = onSyncNow,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (libraryLayoutMode == LauncherPreferences.LIBRARY_LAYOUT_SINGLE_ROW) {
                LibrarySingleRowCarousel(
                    screenKey = screenKey,
                    games = games,
                    showFilterBar = showFilterBar,
                    isActiveLayer = isActiveLayer,
                    extraRestoreEpoch = filterCloseEpoch,
                    onOpenGame = onOpenGame,
                    onFocusGame = onFocusGame,
                    onOpenQuickActions = onOpenQuickActions,
                )
            } else {
                LibraryGamesGrid(
                    screenKey = screenKey,
                    games = games,
                    gridColumns = resolveEffectiveGridColumns(gridColumns, isCompactPortrait = rememberIsCompactPortrait()),
                    showFilterBar = showFilterBar,
                    isActiveLayer = isActiveLayer,
                    extraRestoreEpoch = filterCloseEpoch,
                    onOpenGame = onOpenGame,
                    onFocusGame = onFocusGame,
                    onOpenQuickActions = onOpenQuickActions,
                )
            }
        }
    }
}

@Composable
private fun LibraryEmptyState(
    platform: PlatformItem?,
    filter: FilterState,
    showFilterBar: Boolean,
    onFilterChange: (FilterState) -> Unit,
    onSyncNow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val emptyTitle =
        when {
            filter.hasActiveFilters -> "No Matching Games"
            platform == null -> "No Games Yet"
            else -> "No Games in ${platform.name}"
        }
    val emptyMessage =
        when {
            filter.hasActiveFilters -> "No games match the active filters. Reset filters to see your full library."
            platform == null ->
                "Your library is empty. Pick a Base ROM Folder or connect RomM in Settings, then sync your libraries."
            else -> "No games have been synced for ${platform.name} yet. Sync your libraries to scan for ROMs."
        }
    ConsoleEmptyStateCard(
        icon = Icons.Rounded.SportsEsports,
        title = emptyTitle,
        message = emptyMessage,
        primaryActionLabel = if (filter.hasActiveFilters) "Reset Filters" else "Sync Libraries",
        onPrimaryAction = if (filter.hasActiveFilters) ({ onFilterChange(FilterState()) }) else onSyncNow,
        secondaryActionLabel = if (filter.hasActiveFilters) "Sync Libraries" else null,
        onSecondaryAction = if (filter.hasActiveFilters) onSyncNow else null,
        autoFocusPrimary = !showFilterBar,
        modifier = modifier,
    )
}

@Composable
private fun LibraryFilterSection(
    showFilterBar: Boolean,
    filter: FilterState,
    collections: List<GameCollection>,
    activeFilterEditingFieldKey: String?,
    isActiveLayer: Boolean,
    onFilterChange: (FilterState) -> Unit,
    onToggleFilterBar: () -> Unit,
    onManageCollections: (() -> Unit)?,
    onFilterEditingFieldChange: ((String?) -> Unit)?,
) {
    AnimatedVisibility(visible = showFilterBar) {
        Column {
            Spacer(Modifier.height(8.dp))
            UnifiedFilterBar(
                filter = filter,
                onFilterChange = onFilterChange,
                collections = collections,
                onManageCollections = onManageCollections,
                activeEditingFieldKey = activeFilterEditingFieldKey,
                onRequestEditField = onFilterEditingFieldChange,
                isActiveLayer = isActiveLayer,
            )
        }
    }
    AnimatedVisibility(visible = !showFilterBar && filter.hasActiveFilters) {
        Column {
            Spacer(Modifier.height(6.dp))
            ActiveFilterSummaryStrip(
                filter = filter,
                collections = collections,
                onEditFilters = onToggleFilterBar,
                onResetFilters = { onFilterChange(FilterState()) },
            )
        }
    }
}

@Composable
private fun LibraryHeaderActions(
    platform: PlatformItem?,
    onToggleFavoritePlatform: (() -> Unit)?,
    onWakePc: (() -> Unit)?,
    onScrapeSystemArtwork: (() -> Unit)?,
    onToggleFilterBar: () -> Unit,
    onSyncNow: () -> Unit,
) {
    if (platform != null && onToggleFavoritePlatform != null) {
        ConsoleHeaderIconButton(
            icon = Icons.Rounded.Favorite,
            contentDescription = if (platform.isFavorite) "Favorited System" else "Favorite System",
            tint = if (platform.isFavorite) FavoriteHeartColor else Color.Unspecified,
            onClick = onToggleFavoritePlatform,
        )
    }
    if (platform?.sourceType == SourceType.PLAYNITE_PC && onWakePc != null) {
        ConsoleHeaderIconButton(
            icon = Icons.Rounded.PowerSettingsNew,
            contentDescription = "Wake PC",
            onClick = onWakePc,
        )
    }
    if (platform != null && onScrapeSystemArtwork != null) {
        ConsoleHeaderIconButton(
            icon = Icons.Rounded.ImageSearch,
            contentDescription = "Scrape System Artwork",
            onClick = onScrapeSystemArtwork,
        )
    }
    ConsoleHeaderIconButton(
        icon = Icons.Rounded.FilterList,
        contentDescription = "Filter & Sort",
        onClick = onToggleFilterBar,
    )
    ConsoleHeaderIconButton(
        icon = Icons.Rounded.Sync,
        contentDescription = "Sync",
        onClick = onSyncNow,
    )
}

internal fun resolveVisibleFocusTargetIndex(
    preferredIndex: Int,
    visibleIndices: List<Int>,
    firstVisibleIndex: Int,
    itemCount: Int,
): Int {
    if (itemCount <= 0) return -1
    val clampedPreferred = preferredIndex.coerceIn(0, itemCount - 1)
    if (visibleIndices.isEmpty()) return clampedPreferred
    if (clampedPreferred in visibleIndices) return clampedPreferred
    return visibleIndices.firstOrNull { it in 0 until itemCount }
        ?: firstVisibleIndex.coerceIn(0, itemCount - 1)
}

@Composable
private fun LibraryGamesGrid(
    screenKey: String,
    games: List<GameItem>,
    gridColumns: Int,
    showFilterBar: Boolean,
    isActiveLayer: Boolean,
    extraRestoreEpoch: Int,
    onOpenGame: (GameItem) -> Unit,
    onFocusGame: (GameItem) -> Unit,
    onOpenQuickActions: ((GameItem) -> Unit)?,
) {
    val focusMemory = LocalFocusMemoryStore.current
    val stageRestoreEpoch = LocalStageFocusRestoreEpoch.current
    val saved = remember(screenKey) { focusMemory.get(screenKey) }
    val gridState =
        rememberLazyGridState(
            initialFirstVisibleItemIndex = saved?.firstVisibleItemIndex ?: 0,
            initialFirstVisibleItemScrollOffset = saved?.firstVisibleItemScrollOffset ?: 0,
        )
    DisposableEffect(screenKey, gridState) {
        onDispose {
            focusMemory.recordScroll(
                screenKey,
                gridState.firstVisibleItemIndex,
                gridState.firstVisibleItemScrollOffset,
            )
        }
    }
    val gameIds = remember(games) { games.map { it.id } }
    val preferredIndex =
        remember(screenKey, gameIds, stageRestoreEpoch, extraRestoreEpoch) {
            focusMemory.resolveTargetIndex(screenKey, gameIds)
        }
    val targetIndex =
        resolveVisibleFocusTargetIndex(
            preferredIndex = preferredIndex,
            visibleIndices = gridState.layoutInfo.visibleItemsInfo.map { it.index },
            firstVisibleIndex = gridState.firstVisibleItemIndex,
            itemCount = games.size,
        )
    val initialFocus = remember(screenKey) { FocusRequester() }
    RequestInitialFocus(
        focusRequester = initialFocus,
        key = screenKey,
        enabled = games.isNotEmpty() && !showFilterBar && isActiveLayer,
        extraRestoreEpoch = extraRestoreEpoch,
    )

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(gridColumns),
        contentPadding = ConsoleScreenChrome.GridContentPadding,
        horizontalArrangement = Arrangement.spacedBy(ConsoleScreenChrome.GridSpacing),
        verticalArrangement = Arrangement.spacedBy(ConsoleScreenChrome.GridSpacing),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexed(games, key = { _, g -> g.id }, contentType = { _, _ -> "game_tile" }) { index, game ->
            SquareGameTile(
                game = game,
                onClick = { onOpenGame(game) },
                onFocused = {
                    focusMemory.recordFocus(screenKey, game.id)
                    onFocusGame(game)
                },
                onLongClick = onOpenQuickActions?.let { cb -> { cb(game) } },
                focusRequester = if (index == targetIndex) initialFocus else null,
                modifier = Modifier.animateItem(),
            )
        }
    }
}

@Composable
private fun LibrarySingleRowCarousel(
    screenKey: String,
    games: List<GameItem>,
    showFilterBar: Boolean,
    isActiveLayer: Boolean,
    extraRestoreEpoch: Int,
    onOpenGame: (GameItem) -> Unit,
    onFocusGame: (GameItem) -> Unit,
    onOpenQuickActions: ((GameItem) -> Unit)?,
) {
    val focusMemory = LocalFocusMemoryStore.current
    val stageRestoreEpoch = LocalStageFocusRestoreEpoch.current
    val saved = remember(screenKey) { focusMemory.get(screenKey) }
    val rowState =
        rememberLazyListState(
            initialFirstVisibleItemIndex = saved?.firstVisibleItemIndex ?: 0,
            initialFirstVisibleItemScrollOffset = saved?.firstVisibleItemScrollOffset ?: 0,
        )
    DisposableEffect(screenKey, rowState) {
        onDispose {
            focusMemory.recordScroll(
                screenKey,
                rowState.firstVisibleItemIndex,
                rowState.firstVisibleItemScrollOffset,
            )
        }
    }
    val gameIds = remember(games) { games.map { it.id } }
    val preferredIndex =
        remember(screenKey, gameIds, stageRestoreEpoch, extraRestoreEpoch) {
            focusMemory.resolveTargetIndex(screenKey, gameIds)
        }
    val targetIndex =
        resolveVisibleFocusTargetIndex(
            preferredIndex = preferredIndex,
            visibleIndices = rowState.layoutInfo.visibleItemsInfo.map { it.index },
            firstVisibleIndex = rowState.firstVisibleItemIndex,
            itemCount = games.size,
        )
    val initialFocus = remember(screenKey) { FocusRequester() }
    RequestInitialFocus(
        focusRequester = initialFocus,
        key = screenKey,
        enabled = games.isNotEmpty() && !showFilterBar && isActiveLayer,
        extraRestoreEpoch = extraRestoreEpoch,
    )

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.CenterStart,
    ) {
        LazyRow(
            state = rowState,
            contentPadding = ConsoleScreenChrome.RowContentPadding,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            rowItemsIndexed(games, key = { _, g -> g.id }, contentType = { _, _ -> "game_tile" }) { index, game ->
                SquareGameTile(
                    game = game,
                    onClick = { onOpenGame(game) },
                    onFocused = {
                        focusMemory.recordFocus(screenKey, game.id)
                        onFocusGame(game)
                    },
                    onLongClick = onOpenQuickActions?.let { cb -> { cb(game) } },
                    focusRequester = if (index == targetIndex) initialFocus else null,
                    titleMaxLines = 2,
                    modifier = Modifier.width(184.dp).animateItem(),
                )
            }
        }
    }
}
