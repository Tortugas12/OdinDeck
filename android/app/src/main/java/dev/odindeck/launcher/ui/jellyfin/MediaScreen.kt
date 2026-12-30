package dev.odindeck.launcher.ui.jellyfin

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.R
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.offline.LocalVideoFile
import dev.odindeck.launcher.ui.InlineFilterCallbacks
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.components.FilterPopupOverlay
import dev.odindeck.launcher.ui.components.rememberIsCompactPortrait
import dev.odindeck.launcher.ui.components.resolveEffectiveGridColumns
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.blockFocusEntry
import dev.odindeck.launcher.ui.input.launchScrollToHeader
import dev.odindeck.launcher.ui.input.rememberStageFocusRestoreEpoch
import dev.odindeck.launcher.ui.input.scrollToTopFromFirstRow
import dev.odindeck.launcher.ui.input.shouldScrollToHeaderOnUp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed

@Composable
fun MediaScreen(
    connectionState: JellyfinConnectionUiState,
    libraryState: JellyfinLibraryUiState,
    gridColumns: Int,
    onSelectItem: (JellyfinMediaItem) -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    filterConfig: MediaFilterConfig = MediaFilterConfig(),
    downloadsState: JellyfinDownloadsUiState = JellyfinDownloadsUiState(),
    onPlayLocalVideo: (LocalVideoFile) -> Unit = {},
    onRefreshLocal: () -> Unit = {},
    onSelectUnifiedItem: ((UnifiedMediaItem) -> Unit)? = null,
    onOpenUnifiedDetails: ((UnifiedMediaItem) -> Unit)? = null,
    onFocusUnifiedItem: ((UnifiedMediaItem?) -> Unit)? = null,
    discoverListState: LazyListState = rememberLazyListState(),
    gridState: LazyGridState = rememberLazyGridState(),
    selectedTabOverride: MediaSubTab? = null,
    subTabTransitionForward: Boolean = true,
    inlineFilter: InlineFilterCallbacks = InlineFilterCallbacks(),
    isJellyfinEnabled: Boolean = true,
) {
    val effectiveConnected = isJellyfinEnabled && connectionState.isConnected
    if (!effectiveConnected && !hasMediaScreenLocalAccess(isJellyfinEnabled, downloadsState)) {
        MediaDisconnectedEmptyState(onOpenSettings = onOpenSettings, modifier = modifier)
        return
    }
    val visibleMediaSubTabs = rememberVisibleMediaSubTabs(isJellyfinEnabled, downloadsState.localVideos)
    val initialTab = resolveInitialMediaSubTab(effectiveConnected)
    val localSelectedTab by rememberSaveable { mutableStateOf(initialTab) }
    val selectedTab = sanitizeSelectedMediaSubTab(selectedTabOverride ?: localSelectedTab, visibleMediaSubTabs)
    val unifiedCatalog = rememberMediaUnifiedCatalog(effectiveConnected, libraryState, downloadsState.localVideos)
    val filterState = filterConfig.filterState
    val filtered = remember(unifiedCatalog, filterState) { computeFilteredMedia(unifiedCatalog, filterState) }
    val hasLibraryItems = hasVisibleMediaItems(selectedTab, filterState.isActive, effectiveConnected, libraryState, filtered)
    val isShowingGrid = selectedTab != MediaSubTab.DISCOVER || filterState.isActive
    MediaInlineVisibilityEffect(isShowingGrid, hasLibraryItems, discoverListState, gridState, inlineFilter)
    val libraryFirstFocus = remember { FocusRequester() }
    val headerFirstFocus = remember { FocusRequester() }
    val filterActive = filterState.isActive
    val headerFocusTarget = if (!filterActive) headerFirstFocus else null
    MediaScreenFocusEffects(selectedTab, filterActive, hasLibraryItems, filterConfig.showFilterBar, libraryFirstFocus, headerFirstFocus)
    val resetFiltersAction: (() -> Unit)? = if (filterActive) ({ filterConfig.onFilterChange(MediaFilterState()) }) else null
    val handleSelectUnified: (UnifiedMediaItem) -> Unit = { unified ->
        dispatchUnifiedSelection(unified, onSelectUnifiedItem, onPlayLocalVideo, onSelectItem)
    }
    val handleOpenDetails: (UnifiedMediaItem) -> Unit = { unified ->
        if (onOpenUnifiedDetails != null) {
            onOpenUnifiedDetails(unified)
        } else {
            dispatchUnifiedSelection(unified, onSelectUnifiedItem, onPlayLocalVideo, onSelectItem)
        }
    }
    val refreshAction: () -> Unit = {
        if (effectiveConnected) onRefresh()
        onRefreshLocal()
    }
    val matchCount = resolveMediaMatchCount(selectedTab, filterActive, unifiedCatalog, filtered)
    val isRefreshing = (isJellyfinEnabled && libraryState.isLoading) || downloadsState.isScanning
    val headerContent: @Composable () -> Unit = {
        MediaInlineHeader(
            selectedTab = selectedTab,
            availableGenres = filtered.availableGenres,
            filterConfig = filterConfig,
            inlineFilter = inlineFilter,
            headerFirstFocus = headerFirstFocus,
            isLoading = (isJellyfinEnabled && libraryState.isLoading) || downloadsState.isScanning,
            errorMessage = if (effectiveConnected) libraryState.errorMessage else null,
            isUnauthorized = isJellyfinEnabled && libraryState.isUnauthorized,
            onRetry = refreshAction,
            onOpenSettings = onOpenSettings,
        )
    }
    MediaInitialScrollEffect(selectedTab, filterActive, isShowingGrid, discoverListState, gridState)
    Box(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().blockFocusEntry(filterConfig.showFilterBar)) {
            MediaSubTabAnimatedBody(
                selectedTab = selectedTab,
                subTabTransitionForward = subTabTransitionForward,
                filterActive = filterActive,
                isConnected = effectiveConnected,
                isRefreshing = isRefreshing,
                libraryState = libraryState,
                unifiedCatalog = unifiedCatalog,
                filtered = filtered,
                gridColumns = gridColumns,
                focusTargets = MediaTabFocusTargets(libraryFirstFocus, headerFocusTarget),
                cardCallbacks = MediaCardCallbacks(handleSelectUnified, handleOpenDetails, onFocusUnifiedItem),
                onRefresh = refreshAction,
                resetFiltersAction = resetFiltersAction,
                headerContent = headerContent,
                discoverListState = discoverListState,
                gridState = gridState,
            )
        }
        MediaFilterPopupHost(
            selectedTab = selectedTab,
            matchCount = matchCount,
            availableGenres = filtered.availableGenres,
            filterActive = filterActive,
            filterConfig = filterConfig,
        )
    }
}

@Composable
private fun MediaInitialScrollEffect(
    selectedTab: MediaSubTab,
    filterActive: Boolean,
    isShowingGrid: Boolean,
    discoverListState: LazyListState,
    gridState: LazyGridState,
) {
    LaunchedEffect(selectedTab, filterActive) {
        delay(180L)
        if (isShowingGrid) {
            if (gridState.firstVisibleItemIndex <= 1 && gridState.firstVisibleItemScrollOffset > 0) {
                gridState.scrollToItem(0)
            }
        } else {
            if (discoverListState.firstVisibleItemIndex <= 1 && discoverListState.firstVisibleItemScrollOffset > 0) {
                discoverListState.scrollToItem(0)
            }
        }
    }
}

private fun resolveMediaMatchCount(
    selectedTab: MediaSubTab,
    filterActive: Boolean,
    unifiedCatalog: UnifiedMediaCatalog,
    filtered: FilteredMediaState,
): Int =
    when (selectedTab) {
        MediaSubTab.DISCOVER ->
            if (filterActive) filtered.all.size else (unifiedCatalog.movies.size + unifiedCatalog.tvShows.size)
        MediaSubTab.MOVIES -> filtered.movies.size
        MediaSubTab.TV_SHOWS -> filtered.shows.size
    }

@Composable
private fun MediaInlineVisibilityEffect(
    isShowingGrid: Boolean,
    hasLibraryItems: Boolean,
    discoverListState: LazyListState,
    gridState: LazyGridState,
    inlineFilter: InlineFilterCallbacks,
) {
    val isInlineVisible by
        remember(isShowingGrid, hasLibraryItems, discoverListState, gridState) {
            derivedStateOf {
                if (!hasLibraryItems) {
                    true
                } else if (isShowingGrid) {
                    gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset <= 24
                } else {
                    discoverListState.firstVisibleItemIndex == 0 && discoverListState.firstVisibleItemScrollOffset <= 24
                }
            }
        }
    LaunchedEffect(isInlineVisible) { inlineFilter.onVisibleChanged(isInlineVisible) }
    DisposableEffect(Unit) {
        onDispose {
            inlineFilter.onVisibleChanged(false)
            inlineFilter.onFocusedChanged(false)
        }
    }
}

@Composable
private fun MediaInlineHeader(
    selectedTab: MediaSubTab,
    availableGenres: List<String>,
    filterConfig: MediaFilterConfig,
    inlineFilter: InlineFilterCallbacks,
    headerFirstFocus: FocusRequester,
    isLoading: Boolean,
    errorMessage: String?,
    isUnauthorized: Boolean,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        MediaFilterBar(
            filter = filterConfig.filterState,
            availableGenres = availableGenres,
            showTypeFilter = selectedTab == MediaSubTab.DISCOVER,
            activeEditingFieldKey = filterConfig.activeEditingFieldKey,
            onRequestEditField = filterConfig.onEditingFieldChange,
            onFilterChange = filterConfig.onFilterChange,
            modifier = Modifier.padding(vertical = 4.dp),
            isActiveLayer = filterConfig.isActiveLayer && !filterConfig.showFilterBar,
            isPopupMode = false,
            expanded = inlineFilter.isExpanded,
            onExpandedChange = inlineFilter.onExpandedChange,
            focusRequestEpoch = inlineFilter.focusRequestEpoch,
            onBarFocusChanged = inlineFilter.onFocusedChanged,
            externalSearchFocusRequester = headerFirstFocus,
        )
        if (isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(3.dp))
        }
        errorMessage?.let { error ->
            MediaErrorBanner(error, isUnauthorized, onRetry = onRetry, onOpenSettings = onOpenSettings)
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
@Suppress("LongParameterList")
private fun MediaSubTabAnimatedBody(
    selectedTab: MediaSubTab,
    subTabTransitionForward: Boolean,
    filterActive: Boolean,
    isConnected: Boolean,
    isRefreshing: Boolean,
    libraryState: JellyfinLibraryUiState,
    unifiedCatalog: UnifiedMediaCatalog,
    filtered: FilteredMediaState,
    gridColumns: Int,
    focusTargets: MediaTabFocusTargets,
    cardCallbacks: MediaCardCallbacks,
    onRefresh: () -> Unit,
    resetFiltersAction: (() -> Unit)?,
    headerContent: @Composable () -> Unit,
    discoverListState: LazyListState,
    gridState: LazyGridState,
) {
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        AnimatedContent(
            targetState = selectedTab,
            transitionSpec = {
                val sign = if (subTabTransitionForward) 1 else -1
                (
                    slideInHorizontally(tween(190, easing = FastOutSlowInEasing)) { sign * (it / 8) } +
                        fadeIn(tween(170))
                ) togetherWith (
                    slideOutHorizontally(tween(150, easing = FastOutSlowInEasing)) { -sign * (it / 8) } +
                        fadeOut(tween(120))
                )
            },
            label = "media_subtab_body",
        ) { currentTab ->
            MediaTabBody(
                selectedTab = currentTab,
                filterActive = filterActive,
                isConnected = isConnected,
                libraryState = libraryState,
                unifiedCatalog = unifiedCatalog,
                filtered = filtered,
                gridColumns = gridColumns,
                focusTargets = focusTargets,
                cardCallbacks = cardCallbacks,
                onRefresh = onRefresh,
                resetFiltersAction = resetFiltersAction,
                headerContent = headerContent,
                discoverListState = discoverListState,
                gridState = gridState,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun MediaFilterPopupHost(
    selectedTab: MediaSubTab,
    matchCount: Int,
    availableGenres: List<String>,
    filterActive: Boolean,
    filterConfig: MediaFilterConfig,
) {
    FilterPopupOverlay(
        visible = filterConfig.showFilterBar,
        title = stringResource(R.string.ui_filter_videos),
        matchCountLabel = if (matchCount == 1) "1 item" else "$matchCount items",
        hasActiveFilters = filterActive,
        onResetFilters = { filterConfig.onFilterChange(MediaFilterState()) },
        onDismiss = filterConfig.onToggleFilterBar,
    ) {
        MediaFilterBar(
            filter = filterConfig.filterState,
            availableGenres = availableGenres,
            showTypeFilter = selectedTab == MediaSubTab.DISCOVER,
            activeEditingFieldKey = filterConfig.activeEditingFieldKey,
            onRequestEditField = filterConfig.onEditingFieldChange,
            onFilterChange = filterConfig.onFilterChange,
            isActiveLayer = filterConfig.isActiveLayer && filterConfig.showFilterBar,
            isPopupMode = true,
        )
    }
}

private data class MediaTabFocusTargets(
    val firstItem: FocusRequester,
    val header: FocusRequester?,
)

private data class MediaCardCallbacks(
    val onSelect: (UnifiedMediaItem) -> Unit,
    val onOpenDetails: (UnifiedMediaItem) -> Unit,
    val onFocus: ((UnifiedMediaItem?) -> Unit)?,
)

@Composable
private fun MediaScreenFocusEffects(
    selectedTab: MediaSubTab,
    filterActive: Boolean,
    hasLibraryItems: Boolean,
    showFilterBar: Boolean,
    libraryFirstFocus: FocusRequester,
    headerFirstFocus: FocusRequester,
) {
    val filterCloseEpoch = rememberStageFocusRestoreEpoch(hasOverlayOpen = showFilterBar)
    val focusKey = selectedTab to filterActive
    RequestInitialFocus(
        focusRequester = libraryFirstFocus,
        key = focusKey,
        enabled = hasLibraryItems && !showFilterBar,
        extraRestoreEpoch = filterCloseEpoch,
    )
    RequestInitialFocus(
        focusRequester = headerFirstFocus,
        key = focusKey,
        enabled = !hasLibraryItems && !showFilterBar,
        extraRestoreEpoch = filterCloseEpoch,
    )
}

@Composable
private fun MediaTabBody(
    selectedTab: MediaSubTab,
    filterActive: Boolean,
    isConnected: Boolean,
    libraryState: JellyfinLibraryUiState,
    unifiedCatalog: UnifiedMediaCatalog,
    filtered: FilteredMediaState,
    gridColumns: Int,
    focusTargets: MediaTabFocusTargets,
    cardCallbacks: MediaCardCallbacks,
    onRefresh: () -> Unit,
    resetFiltersAction: (() -> Unit)?,
    headerContent: (@Composable () -> Unit)? = null,
    discoverListState: LazyListState = rememberLazyListState(),
    gridState: LazyGridState = rememberLazyGridState(),
    modifier: Modifier = Modifier,
) {
    when (selectedTab) {
        MediaSubTab.DISCOVER ->
            if (filterActive) {
                MediaPosterGrid(
                    items = filtered.all,
                    gridColumns = gridColumns,
                    emptyTitle = "No matching movies or shows",
                    firstItemFocusRequester = focusTargets.firstItem,
                    headerFocusRequester = focusTargets.header,
                    cardCallbacks = cardCallbacks,
                    onResetFilters = resetFiltersAction,
                    headerContent = headerContent,
                    gridState = gridState,
                    modifier = modifier,
                )
            } else {
                MediaDiscoverContent(
                    isConnected = isConnected,
                    libraryState = libraryState,
                    unifiedCatalog = unifiedCatalog,
                    gridColumns = gridColumns,
                    firstItemFocusRequester = focusTargets.firstItem,
                    headerFocusRequester = focusTargets.header,
                    cardCallbacks = cardCallbacks,
                    onRefresh = onRefresh,
                    headerContent = headerContent,
                    listState = discoverListState,
                    modifier = modifier,
                )
            }
        MediaSubTab.MOVIES ->
            MediaPosterGrid(
                items = filtered.movies,
                gridColumns = gridColumns,
                emptyTitle = if (filterActive) "No matching movies" else "No movies in library",
                firstItemFocusRequester = focusTargets.firstItem,
                headerFocusRequester = focusTargets.header,
                cardCallbacks = cardCallbacks,
                onResetFilters = resetFiltersAction,
                headerContent = headerContent,
                gridState = gridState,
                modifier = modifier,
            )
        MediaSubTab.TV_SHOWS ->
            MediaPosterGrid(
                items = filtered.shows,
                gridColumns = gridColumns,
                emptyTitle = if (filterActive) "No matching TV shows" else "No TV shows in library",
                firstItemFocusRequester = focusTargets.firstItem,
                headerFocusRequester = focusTargets.header,
                cardCallbacks = cardCallbacks,
                onResetFilters = resetFiltersAction,
                headerContent = headerContent,
                gridState = gridState,
                modifier = modifier,
            )
    }
}

@Composable
private fun MediaErrorBanner(
    message: String,
    isUnauthorized: Boolean,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding, vertical = 6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text(
                text = if (isUnauthorized) stringResource(R.string.ui_session_expired, message) else message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            ConsoleTonalButton(onClick = onRetry) { Text(stringResource(R.string.ui_retry), maxLines = 1) }
            ConsoleOutlinedButton(onClick = onOpenSettings) {
                Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.ui_settings), maxLines = 1)
            }
        }
    }
}

@Composable
private fun MediaDiscoverContent(
    isConnected: Boolean,
    libraryState: JellyfinLibraryUiState,
    unifiedCatalog: UnifiedMediaCatalog,
    gridColumns: Int,
    firstItemFocusRequester: FocusRequester,
    headerFocusRequester: FocusRequester?,
    cardCallbacks: MediaCardCallbacks,
    onRefresh: () -> Unit,
    headerContent: (@Composable () -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier,
) {
    val unifiedById =
        remember(unifiedCatalog) {
            (unifiedCatalog.movies + unifiedCatalog.tvShows).associateBy { it.item.id }
        }
    val continueUnified =
        remember(isConnected, libraryState.continueWatching, unifiedById) {
            if (isConnected) {
                libraryState.continueWatching.map { unifiedById[it.id] ?: UnifiedMediaItem(it, isStreaming = true, isLocal = false) }
            } else {
                emptyList()
            }
        }
    val nextUpUnified =
        remember(isConnected, libraryState.nextUp, unifiedById) {
            if (isConnected) {
                libraryState.nextUp.map { unifiedById[it.id] ?: UnifiedMediaItem(it, isStreaming = true, isLocal = false) }
            } else {
                emptyList()
            }
        }
    val shelves =
        listOf(
            "Continue Watching" to continueUnified,
            "Next Up" to nextUpUnified,
            "Movies" to unifiedCatalog.movies.take(20),
            "TV Shows" to unifiedCatalog.tvShows.take(20),
        ).filter { it.second.isNotEmpty() }
    if (shelves.isEmpty() && !libraryState.isLoading) {
        MediaEmptyStateBody(
            headerContent = headerContent,
            title = stringResource(R.string.ui_your_video_library_is_empty),
            message = stringResource(R.string.ui_connect_to_jellyfin_or_add_local_files_to),
            primaryActionLabel = stringResource(R.string.ui_refresh_library),
            onPrimaryAction = onRefresh,
            modifier = modifier,
        )
        return
    }
    val coroutineScope = rememberCoroutineScope()
    val isScrolledPastTop = {
        shouldScrollToHeaderOnUp(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
    }
    val scrollUpModifier =
        Modifier.scrollToTopFromFirstRow(
            isScrolledPastTop = isScrolledPastTop,
            onScrollToTop = { coroutineScope.launch { listState.animateScrollToItem(0) } },
            onScrollToHeaderOnUp = {
                coroutineScope.launchScrollToHeader({ listState.animateScrollToItem(0) }, headerFocusRequester)
            },
        )
    val dockClearanceDp = dev.odindeck.launcher.core.config.LocalBottomDockClearanceDp.current
    LazyColumn(
        state = listState,
        contentPadding =
            PaddingValues(
                start = ConsoleScreenChrome.ScreenHorizontalPadding,
                end = ConsoleScreenChrome.ScreenHorizontalPadding,
                top = 8.dp,
                bottom = 8.dp + dockClearanceDp.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        if (headerContent != null) {
            item(key = "media_discover_header") {
                headerContent()
            }
        }
        shelves.forEachIndexed { shelfIndex, (title, items) ->
            item(key = title) {
                MediaShelfRow(
                    title = title,
                    items = items,
                    gridColumns = gridColumns,
                    firstItemFocusRequester = if (shelfIndex == 0) firstItemFocusRequester else null,
                    upModifier = if (shelfIndex == 0) scrollUpModifier else Modifier,
                    cardCallbacks = cardCallbacks,
                )
            }
        }
    }
}

@Composable
private fun MediaShelfRow(
    title: String,
    items: List<UnifiedMediaItem>,
    gridColumns: Int,
    firstItemFocusRequester: FocusRequester?,
    upModifier: Modifier,
    cardCallbacks: MediaCardCallbacks,
) {
    val isCompactPortrait = rememberIsCompactPortrait()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val cardWidth = resolveMediaPosterCardWidth(maxWidth, gridColumns, isCompactPortrait)
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                itemsIndexed(items, key = { _, u -> u.item.id }, contentType = { _, _ -> "media_poster" }) { index, unified ->
                    val cardModifier =
                        Modifier
                            .width(cardWidth)
                            .let { if (index == 0 && firstItemFocusRequester != null) it.focusRequester(firstItemFocusRequester) else it }
                            .then(upModifier)
                    MediaPosterCard(
                        item = unified.item,
                        isStreaming = unified.isStreaming,
                        isLocal = unified.isLocal,
                        onClick = { cardCallbacks.onOpenDetails(unified) },
                        onLongClick = { cardCallbacks.onOpenDetails(unified) },
                        onFocused = { cardCallbacks.onFocus?.invoke(unified) },
                        modifier = cardModifier,
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaPosterGrid(
    items: List<UnifiedMediaItem>,
    gridColumns: Int,
    emptyTitle: String,
    firstItemFocusRequester: FocusRequester,
    headerFocusRequester: FocusRequester?,
    cardCallbacks: MediaCardCallbacks,
    onResetFilters: (() -> Unit)? = null,
    headerContent: (@Composable () -> Unit)? = null,
    gridState: LazyGridState = rememberLazyGridState(),
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) {
        MediaEmptyStateBody(
            headerContent = headerContent,
            title = emptyTitle,
            message =
                if (onResetFilters != null) {
                    stringResource(R.string.ui_try_clearing_or_adjusting_your_active_search_and)
                } else {
                    stringResource(R.string.ui_try_refreshing_your_library_or_pick_movies_tv)
                },
            primaryActionLabel = if (onResetFilters != null) "Reset Filters" else null,
            onPrimaryAction = onResetFilters,
            modifier = modifier,
        )
        return
    }
    val clampedCols = resolveEffectiveGridColumns(gridColumns, isCompactPortrait = rememberIsCompactPortrait()).coerceIn(2, 7)
    val coroutineScope = rememberCoroutineScope()
    val isScrolledPastTop = {
        shouldScrollToHeaderOnUp(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset)
    }
    val scrollUpModifier =
        Modifier.scrollToTopFromFirstRow(
            isScrolledPastTop = isScrolledPastTop,
            onScrollToTop = { coroutineScope.launch { gridState.animateScrollToItem(0) } },
            onScrollToHeaderOnUp = {
                coroutineScope.launchScrollToHeader({ gridState.animateScrollToItem(0) }, headerFocusRequester)
            },
        )
    val dockClearanceDp = dev.odindeck.launcher.core.config.LocalBottomDockClearanceDp.current
    val adaptiveMinCellDp = if (clampedCols >= 5) 128.dp else 148.dp
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = adaptiveMinCellDp),
        contentPadding =
            PaddingValues(
                start = ConsoleScreenChrome.ScreenHorizontalPadding,
                end = ConsoleScreenChrome.ScreenHorizontalPadding,
                top = 10.dp,
                bottom = 10.dp + dockClearanceDp.dp,
            ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        if (headerContent != null) {
            item(key = "media_grid_header", span = { GridItemSpan(maxLineSpan) }) {
                headerContent()
            }
        }
        gridItemsIndexed(items, key = { _, u -> u.item.id }, contentType = { _, _ -> "media_grid_poster" }) { index, unified ->
            val cardModifier =
                Modifier
                    .let { if (index == 0) it.focusRequester(firstItemFocusRequester) else it }
                    .let { if (index < clampedCols) it.then(scrollUpModifier) else it }
            MediaPosterCard(
                item = unified.item,
                isStreaming = unified.isStreaming,
                isLocal = unified.isLocal,
                onClick = { cardCallbacks.onOpenDetails(unified) },
                onLongClick = { cardCallbacks.onOpenDetails(unified) },
                onFocused = { cardCallbacks.onFocus?.invoke(unified) },
                modifier = cardModifier,
            )
        }
    }
}

private data class FilteredMediaState(
    val availableGenres: List<String>,
    val all: List<UnifiedMediaItem>,
    val movies: List<UnifiedMediaItem>,
    val shows: List<UnifiedMediaItem>,
)

private fun computeFilteredMedia(
    unifiedCatalog: UnifiedMediaCatalog,
    filterState: MediaFilterState,
): FilteredMediaState {
    val allUnified = (unifiedCatalog.movies + unifiedCatalog.tvShows).distinctBy { it.item.id }
    val typeAllFilter = filterState.copy(typeFilter = MediaTypeFilter.ALL)
    return FilteredMediaState(
        availableGenres = extractMediaGenres(allUnified.map { it.item }),
        all = if (filterState.isActive) applyUnifiedMediaFilters(allUnified, filterState) else emptyList(),
        movies = applyUnifiedMediaFilters(unifiedCatalog.movies, typeAllFilter),
        shows = applyUnifiedMediaFilters(unifiedCatalog.tvShows, typeAllFilter),
    )
}

private fun hasVisibleMediaItems(
    selectedTab: MediaSubTab,
    filterActive: Boolean,
    isConnected: Boolean,
    libraryState: JellyfinLibraryUiState,
    filtered: FilteredMediaState,
): Boolean =
    when (selectedTab) {
        MediaSubTab.DISCOVER ->
            if (filterActive) {
                filtered.all.isNotEmpty()
            } else {
                (isConnected && (libraryState.continueWatching.isNotEmpty() || libraryState.nextUp.isNotEmpty())) ||
                    filtered.movies.isNotEmpty() ||
                    filtered.shows.isNotEmpty()
            }
        MediaSubTab.MOVIES -> filtered.movies.isNotEmpty()
        MediaSubTab.TV_SHOWS -> filtered.shows.isNotEmpty()
    }

@Composable
private fun MediaEmptyStateBody(
    headerContent: (@Composable () -> Unit)?,
    title: String,
    message: String,
    primaryActionLabel: String?,
    onPrimaryAction: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val dockClearanceDp = dev.odindeck.launcher.core.config.LocalBottomDockClearanceDp.current
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(
                    start = ConsoleScreenChrome.ScreenHorizontalPadding,
                    end = ConsoleScreenChrome.ScreenHorizontalPadding,
                    top = 8.dp,
                    bottom = 8.dp + dockClearanceDp.dp,
                ),
    ) {
        headerContent?.invoke()
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
        ) {
            ConsoleEmptyStateCard(
                icon = Icons.Rounded.Movie,
                title = title,
                message = message,
                primaryActionLabel = primaryActionLabel,
                onPrimaryAction = onPrimaryAction,
            )
        }
    }
}

@Composable
private fun MediaDisconnectedEmptyState(
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ConsoleEmptyStateCard(
        icon = Icons.Rounded.Movie,
        title = stringResource(R.string.ui_connect_your_jellyfin_server),
        message = stringResource(R.string.ui_sign_in_with_quick_connect_or_username_password),
        primaryActionLabel = stringResource(R.string.ui_configure_jellyfin),
        onPrimaryAction = onOpenSettings,
        modifier = modifier,
    )
}

private fun dispatchUnifiedSelection(
    unified: UnifiedMediaItem,
    onSelectUnifiedItem: ((UnifiedMediaItem) -> Unit)?,
    onPlayLocalVideo: (LocalVideoFile) -> Unit,
    onSelectItem: (JellyfinMediaItem) -> Unit,
) {
    when {
        onSelectUnifiedItem != null -> onSelectUnifiedItem(unified)
        !unified.isStreaming && unified.localFile != null -> onPlayLocalVideo(unified.localFile)
        else -> onSelectItem(unified.item)
    }
}
