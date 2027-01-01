package dev.odindeck.launcher.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.core.config.LocalBottomDockClearanceDp
import dev.odindeck.launcher.core.model.FilterState
import dev.odindeck.launcher.core.model.GameCollection
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.data.theme.LauncherPreferences
import dev.odindeck.launcher.ui.InlineFilterCallbacks
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleHeaderIconButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTabHeader
import dev.odindeck.launcher.ui.components.FavoriteHeartColor
import dev.odindeck.launcher.ui.components.FilterPopupOverlay
import dev.odindeck.launcher.ui.components.SquareGameTile
import dev.odindeck.launcher.ui.components.UnifiedFilterBar
import dev.odindeck.launcher.ui.components.UserPullToRefreshBox
import dev.odindeck.launcher.ui.components.rememberGridContentPaddingWithDock
import dev.odindeck.launcher.ui.components.rememberIsCompactPortrait
import dev.odindeck.launcher.ui.components.resolveEffectiveGridColumns
import dev.odindeck.launcher.ui.input.LocalFocusMemoryStore
import dev.odindeck.launcher.ui.input.LocalStageFocusRestoreEpoch
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.blockFocusEntry
import dev.odindeck.launcher.ui.input.rememberGridScrollToTopModifier
import dev.odindeck.launcher.ui.input.rememberStageFocusRestoreEpoch
import kotlinx.coroutines.delay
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
    inlineFilter: InlineFilterCallbacks = InlineFilterCallbacks(),
    hiddenGamesCount: Int = 0,
    isRefreshing: Boolean = false,
) {
    val screenKey = platform?.let { "system:${it.id}" } ?: "tab:ALL_GAMES"
    val filterCloseEpoch = rememberStageFocusRestoreEpoch(showFilterBar)
    val installedCount = remember(games) { games.count { it.isInstalled } }
    val subtitleSuffix = if (platform == null) " • RomM, Local & Streaming" else ""
    val subtitle = "$installedCount installed • ${games.size} shown$subtitleSuffix"
    val hasInlineScrollableGrid = games.isNotEmpty() && libraryLayoutMode != LauncherPreferences.LIBRARY_LAYOUT_SINGLE_ROW
    DisposableEffect(Unit) {
        onDispose {
            inlineFilter.onVisibleChanged(false)
            inlineFilter.onFocusedChanged(false)
        }
    }
    LaunchedEffect(hasInlineScrollableGrid) {
        if (!hasInlineScrollableGrid) inlineFilter.onVisibleChanged(true)
    }

    val headerContent: @Composable () -> Unit = {
        LibraryHeaderBlock(
            platform = platform,
            subtitle = subtitle,
            showBackButton = showBackButton && platform == null,
            showFilterBar = showFilterBar,
            filter = filter,
            collections = collections,
            activeFilterEditingFieldKey = activeFilterEditingFieldKey,
            isActiveLayer = isActiveLayer && !showFilterBar,
            inlineFilter = inlineFilter,
            hiddenGamesCount = hiddenGamesCount,
            callbacks =
                LibraryHeaderCallbacks(
                    onBack = onBack,
                    onToggleFavoritePlatform = onToggleFavoritePlatform,
                    onWakePc = onWakePc,
                    onScrapeSystemArtwork = onScrapeSystemArtwork,
                    onToggleFilterBar = onToggleFilterBar,
                    onSyncNow = onSyncNow,
                    onFilterChange = onFilterChange,
                    onManageCollections = onManageCollections,
                    onFilterEditingFieldChange = onFilterEditingFieldChange,
                ),
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        LibraryBodyContent(
            platform = platform,
            games = games,
            filter = filter,
            screenKey = screenKey,
            gridColumns = gridColumns,
            libraryLayoutMode = libraryLayoutMode,
            showFilterBar = showFilterBar,
            isActiveLayer = isActiveLayer && activeFilterEditingFieldKey == null,
            filterCloseEpoch = filterCloseEpoch,
            onOpenGame = onOpenGame,
            onFocusGame = onFocusGame,
            onOpenQuickActions = onOpenQuickActions,
            onFilterChange = onFilterChange,
            onSyncNow = onSyncNow,
            isRefreshing = isRefreshing,
            onHeaderVisibleChanged = inlineFilter.onVisibleChanged,
            headerContent = headerContent,
        )
        FilterPopupOverlay(
            visible = showFilterBar,
            title = stringResource(R.string.ui_filter_sort),
            matchCountLabel = if (games.size == 1) "1 game" else "${games.size} games",
            hasActiveFilters = filter.hasActiveFilters,
            onResetFilters = { onFilterChange(FilterState()) },
            onDismiss = onToggleFilterBar,
        ) {
            UnifiedFilterBar(
                filter = filter,
                onFilterChange = onFilterChange,
                collections = collections,
                onManageCollections = onManageCollections,
                activeEditingFieldKey = activeFilterEditingFieldKey,
                onRequestEditField = onFilterEditingFieldChange,
                isActiveLayer = isActiveLayer && showFilterBar,
                isPopupMode = true,
                hiddenGamesCount = hiddenGamesCount,
            )
        }
    }
}

@Composable
@Suppress("LongParameterList")
private fun LibraryBodyContent(
    platform: PlatformItem?,
    games: List<GameItem>,
    filter: FilterState,
    screenKey: String,
    gridColumns: Int,
    libraryLayoutMode: String,
    showFilterBar: Boolean,
    isActiveLayer: Boolean,
    filterCloseEpoch: Int,
    onOpenGame: (GameItem) -> Unit,
    onFocusGame: (GameItem) -> Unit,
    onOpenQuickActions: ((GameItem) -> Unit)?,
    onFilterChange: (FilterState) -> Unit,
    onSyncNow: () -> Unit,
    isRefreshing: Boolean,
    onHeaderVisibleChanged: (Boolean) -> Unit,
    headerContent: @Composable () -> Unit,
) {
    // Once there was something to search, a search without results stays in the same layout. The search box is part of
    // that layout, and a different one would replace the box while the user is typing in it.
    var keepsLayout by remember(screenKey) { mutableStateOf(false) }
    if (!keepsLayout && (games.isNotEmpty() || filter.hasActiveFilters)) keepsLayout = true
    val headerAndEmptyState: @Composable () -> Unit = {
        Column {
            headerContent()
            if (games.isEmpty()) LibraryEmptyState(platform, filter, showFilterBar, onFilterChange, onSyncNow)
        }
    }
    UserPullToRefreshBox(
        isLoading = isRefreshing,
        onRefresh = onSyncNow,
        modifier = Modifier.fillMaxSize().blockFocusEntry(showFilterBar),
    ) {
        if (!keepsLayout) {
            val emptyScrollState = rememberScrollState()
            LaunchedEffect(screenKey, games.isEmpty()) {
                delay(180L)
                if (emptyScrollState.value > 0) emptyScrollState.scrollTo(0)
            }
            val dockClearanceDp = LocalBottomDockClearanceDp.current
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(emptyScrollState)
                        .padding(
                            start = ConsoleScreenChrome.ScreenHorizontalPadding,
                            end = ConsoleScreenChrome.ScreenHorizontalPadding,
                            bottom = dockClearanceDp.dp,
                        ),
            ) {
                headerAndEmptyState()
            }
        } else if (libraryLayoutMode == LauncherPreferences.LIBRARY_LAYOUT_LIST_DETAIL ||
            libraryLayoutMode == LauncherPreferences.LIBRARY_LAYOUT_COVERFLOW
        ) {
            LibraryAltLayoutBody(
                libraryLayoutMode = libraryLayoutMode,
                screenKey = screenKey,
                games = games,
                showFilterBar = showFilterBar,
                isActiveLayer = isActiveLayer,
                filterCloseEpoch = filterCloseEpoch,
                onOpenGame = onOpenGame,
                onFocusGame = onFocusGame,
                onOpenQuickActions = onOpenQuickActions,
                headerContent = headerAndEmptyState,
            )
        } else if (libraryLayoutMode == LauncherPreferences.LIBRARY_LAYOUT_SINGLE_ROW) {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding),
            ) {
                headerAndEmptyState()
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
            }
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
                onHeaderVisibleChanged = onHeaderVisibleChanged,
                headerContent = headerAndEmptyState,
                modifier = Modifier.padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding),
            )
        }
    }
}

private data class LibraryHeaderCallbacks(
    val onBack: () -> Unit,
    val onToggleFavoritePlatform: (() -> Unit)?,
    val onWakePc: (() -> Unit)?,
    val onScrapeSystemArtwork: (() -> Unit)?,
    val onToggleFilterBar: () -> Unit,
    val onSyncNow: () -> Unit,
    val onFilterChange: (FilterState) -> Unit,
    val onManageCollections: (() -> Unit)?,
    val onFilterEditingFieldChange: ((String?) -> Unit)?,
)

@Composable
private fun LibraryHeaderBlock(
    platform: PlatformItem?,
    subtitle: String,
    showBackButton: Boolean,
    showFilterBar: Boolean,
    filter: FilterState,
    collections: List<GameCollection>,
    activeFilterEditingFieldKey: String?,
    isActiveLayer: Boolean,
    inlineFilter: InlineFilterCallbacks,
    hiddenGamesCount: Int,
    callbacks: LibraryHeaderCallbacks,
) {
    val onBack = callbacks.onBack
    val onToggleFavoritePlatform = callbacks.onToggleFavoritePlatform
    val onWakePc = callbacks.onWakePc
    val onScrapeSystemArtwork = callbacks.onScrapeSystemArtwork
    val onToggleFilterBar = callbacks.onToggleFilterBar
    val onSyncNow = callbacks.onSyncNow
    val onFilterChange = callbacks.onFilterChange
    val onManageCollections = callbacks.onManageCollections
    val onFilterEditingFieldChange = callbacks.onFilterEditingFieldChange
    Column(modifier = Modifier.padding(top = if (platform != null) 4.dp else ConsoleScreenChrome.ScreenTopPadding)) {
        if (platform != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().blockFocusEntry(showFilterBar),
            ) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LibraryHeaderActions(
                        platform = platform,
                        onToggleFavoritePlatform = onToggleFavoritePlatform,
                        onWakePc = onWakePc,
                        onScrapeSystemArtwork = onScrapeSystemArtwork,
                        onToggleFilterBar = onToggleFilterBar,
                        onSyncNow = onSyncNow,
                    )
                }
            }
        } else {
            ConsoleTabHeader(
                title = stringResource(R.string.ui_all_games),
                subtitle = subtitle,
                onBack = if (showBackButton) onBack else null,
                modifier = Modifier.blockFocusEntry(showFilterBar),
                trailingContent = {
                    LibraryHeaderActions(
                        platform = null,
                        onToggleFavoritePlatform = onToggleFavoritePlatform,
                        onWakePc = onWakePc,
                        onScrapeSystemArtwork = onScrapeSystemArtwork,
                        onToggleFilterBar = onToggleFilterBar,
                        onSyncNow = onSyncNow,
                    )
                },
            )
        }
        Spacer(Modifier.height(8.dp))
        UnifiedFilterBar(
            filter = filter,
            onFilterChange = onFilterChange,
            collections = collections,
            onManageCollections = onManageCollections,
            activeEditingFieldKey = activeFilterEditingFieldKey,
            onRequestEditField = onFilterEditingFieldChange,
            isActiveLayer = isActiveLayer,
            isPopupMode = false,
            expanded = inlineFilter.isExpanded,
            onExpandedChange = inlineFilter.onExpandedChange,
            focusRequestEpoch = inlineFilter.focusRequestEpoch,
            onBarFocusChanged = inlineFilter.onFocusedChanged,
            hiddenGamesCount = hiddenGamesCount,
        )
        Spacer(Modifier.height(8.dp))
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
        primaryActionLabel =
            if (filter.hasActiveFilters) {
                stringResource(
                    R.string.ui_reset_filters,
                )
            } else {
                stringResource(R.string.ui_sync_libraries)
            },
        onPrimaryAction = if (filter.hasActiveFilters) ({ onFilterChange(FilterState()) }) else onSyncNow,
        secondaryActionLabel = if (filter.hasActiveFilters) "Sync Libraries" else null,
        onSecondaryAction = if (filter.hasActiveFilters) onSyncNow else null,
        autoFocusPrimary = !showFilterBar,
        modifier = modifier,
    )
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
            contentDescription =
                if (platform.isFavorite) {
                    stringResource(
                        R.string.ui_favorited_system,
                    )
                } else {
                    stringResource(R.string.ui_favorite_system)
                },
            tint = if (platform.isFavorite) FavoriteHeartColor else Color.Unspecified,
            onClick = onToggleFavoritePlatform,
        )
    }
    if (platform?.sourceType == SourceType.PLAYNITE_PC && onWakePc != null) {
        ConsoleHeaderIconButton(
            icon = Icons.Rounded.PowerSettingsNew,
            contentDescription = stringResource(R.string.ui_wake_pc),
            onClick = onWakePc,
        )
    }
    if (platform != null && onScrapeSystemArtwork != null) {
        ConsoleHeaderIconButton(
            icon = Icons.Rounded.ImageSearch,
            contentDescription = stringResource(R.string.ui_scrape_system_artwork),
            onClick = onScrapeSystemArtwork,
        )
    }
    ConsoleHeaderIconButton(
        icon = Icons.Rounded.FilterList,
        contentDescription = stringResource(R.string.ui_filter_sort),
        onClick = onToggleFilterBar,
    )
    ConsoleHeaderIconButton(
        icon = Icons.Rounded.Sync,
        contentDescription = stringResource(R.string.ui_sync),
        onClick = onSyncNow,
    )
}

internal fun resolveLibraryLayoutScrollKey(
    screenKey: String,
    isSingleRow: Boolean,
): String = if (isSingleRow) "$screenKey:single_row" else "$screenKey:grid"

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
    onHeaderVisibleChanged: (Boolean) -> Unit,
    headerContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusMemory = LocalFocusMemoryStore.current
    val stageRestoreEpoch = LocalStageFocusRestoreEpoch.current
    val scrollKey = resolveLibraryLayoutScrollKey(screenKey, isSingleRow = false)
    val saved = remember(scrollKey) { focusMemory.get(scrollKey) }
    val gridState =
        rememberLazyGridState(
            initialFirstVisibleItemIndex = saved?.firstVisibleItemIndex ?: 0,
            initialFirstVisibleItemScrollOffset = saved?.firstVisibleItemScrollOffset ?: 0,
        )
    val isHeaderVisible by
        remember(gridState) {
            derivedStateOf { gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset <= 24 }
        }
    LaunchedEffect(isHeaderVisible) { onHeaderVisibleChanged(isHeaderVisible) }
    DisposableEffect(scrollKey, gridState) {
        onDispose {
            focusMemory.recordScroll(
                scrollKey,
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
    val headerOffset = 1
    val targetIndex by
        remember(gridState, preferredIndex, games.size) {
            derivedStateOf {
                resolveVisibleFocusTargetIndex(
                    preferredIndex = preferredIndex,
                    visibleIndices =
                        gridState.layoutInfo.visibleItemsInfo.mapNotNull {
                            (it.index - headerOffset).takeIf { i -> i >= 0 }
                        },
                    firstVisibleIndex = (gridState.firstVisibleItemIndex - headerOffset).coerceAtLeast(0),
                    itemCount = games.size,
                )
            }
        }
    val initialFocus = remember(screenKey) { FocusRequester() }
    val topRowScrollMod = rememberGridScrollToTopModifier(gridState)
    RequestInitialFocus(
        focusRequester = initialFocus,
        key = screenKey,
        enabled = games.isNotEmpty() && !showFilterBar && isActiveLayer,
        extraRestoreEpoch = extraRestoreEpoch,
    )

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(gridColumns),
        contentPadding = rememberGridContentPaddingWithDock(),
        horizontalArrangement = Arrangement.spacedBy(ConsoleScreenChrome.GridSpacing),
        verticalArrangement = Arrangement.spacedBy(ConsoleScreenChrome.GridSpacing),
        modifier = modifier.fillMaxSize(),
    ) {
        item(key = "library_header", span = { GridItemSpan(maxLineSpan) }) {
            headerContent()
        }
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
                modifier = Modifier.animateItem().let { if (index < gridColumns) it.then(topRowScrollMod) else it },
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
    val scrollKey = resolveLibraryLayoutScrollKey(screenKey, isSingleRow = true)
    val saved = remember(scrollKey) { focusMemory.get(scrollKey) }
    val rowState =
        rememberLazyListState(
            initialFirstVisibleItemIndex = saved?.firstVisibleItemIndex ?: 0,
            initialFirstVisibleItemScrollOffset = saved?.firstVisibleItemScrollOffset ?: 0,
        )
    DisposableEffect(scrollKey, rowState) {
        onDispose {
            focusMemory.recordScroll(
                scrollKey,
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
    val targetIndex by
        remember(rowState, preferredIndex, games.size) {
            derivedStateOf {
                resolveVisibleFocusTargetIndex(
                    preferredIndex = preferredIndex,
                    visibleIndices = rowState.layoutInfo.visibleItemsInfo.map { it.index },
                    firstVisibleIndex = rowState.firstVisibleItemIndex,
                    itemCount = games.size,
                )
            }
        }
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
