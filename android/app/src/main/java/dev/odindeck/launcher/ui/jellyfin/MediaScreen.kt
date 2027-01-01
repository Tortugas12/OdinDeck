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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    discoverGridState: LazyGridState = rememberLazyGridState(),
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
    val filtered = rememberFilteredMedia(unifiedCatalog, filterState)
    val filterActive = filtered.filter.isActive
    val hasLibraryItems = hasVisibleMediaItems(selectedTab, filterActive, effectiveConnected, libraryState, filtered)
    val shownGridState = if (selectedTab == MediaSubTab.DISCOVER) discoverGridState else gridState
    MediaInlineVisibilityEffect(hasLibraryItems, shownGridState, inlineFilter)
    val libraryFirstFocus = remember { FocusRequester() }
    val headerFirstFocus = remember { FocusRequester() }
    val headerFocusTarget = if (!filterActive) headerFirstFocus else null
    MediaScreenFocusEffects(selectedTab, hasLibraryItems, filterConfig, libraryFirstFocus, headerFirstFocus)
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
    MediaInitialScrollEffect(selectedTab, filterActive, shownGridState)
    Box(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().blockFocusEntry(filterConfig.showFilterBar)) {
            MediaSubTabAnimatedBody(
                selectedTab = selectedTab,
                subTabTransitionForward = subTabTransitionForward,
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
                discoverGridState = discoverGridState,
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
    gridState: LazyGridState,
) {
    LaunchedEffect(selectedTab, filterActive) {
        delay(180L)
        if (gridState.firstVisibleItemIndex <= 1 && gridState.firstVisibleItemScrollOffset > 0) {
            gridState.scrollToItem(0)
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
    hasLibraryItems: Boolean,
    gridState: LazyGridState,
    inlineFilter: InlineFilterCallbacks,
) {
    val isInlineVisible by
        remember(hasLibraryItems, gridState) {
            derivedStateOf {
                !hasLibraryItems || (gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset <= 24)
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
    discoverGridState: LazyGridState,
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
                content =
                    rememberMediaTabContent(
                        selectedTab = currentTab,
                        isConnected = isConnected,
                        libraryState = libraryState,
                        unifiedCatalog = unifiedCatalog,
                        filtered = filtered,
                        onRefresh = onRefresh,
                        resetFiltersAction = resetFiltersAction,
                    ),
                gridColumns = gridColumns,
                focusTargets = focusTargets,
                cardCallbacks = cardCallbacks,
                headerContent = headerContent,
                gridState = if (currentTab == MediaSubTab.DISCOVER) discoverGridState else gridState,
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

/** Counts the changes of [key] that should move the focus. Those made by typing in the search box should not. */
internal class FocusMoves(
    private var key: Any,
) {
    private var count = 0

    fun after(
        newKey: Any,
        isTyping: Boolean,
    ): Int {
        if (newKey != key && !isTyping) count++
        key = newKey
        return count
    }
}

@Composable
private fun MediaScreenFocusEffects(
    selectedTab: MediaSubTab,
    hasLibraryItems: Boolean,
    filterConfig: MediaFilterConfig,
    libraryFirstFocus: FocusRequester,
    headerFirstFocus: FocusRequester,
) {
    val filterCloseEpoch = rememberStageFocusRestoreEpoch(hasOverlayOpen = filterConfig.showFilterBar)
    val isTyping = filterConfig.activeEditingFieldKey != null
    val focusKey = selectedTab to filterConfig.filterState.isActive
    val moves = remember { FocusMoves(focusKey) }.after(focusKey, isTyping)
    val isFree = !filterConfig.showFilterBar && !isTyping
    RequestInitialFocus(
        focusRequester = libraryFirstFocus,
        key = moves,
        enabled = hasLibraryItems && isFree,
        extraRestoreEpoch = filterCloseEpoch,
    )
    RequestInitialFocus(
        focusRequester = headerFirstFocus,
        key = moves,
        enabled = !hasLibraryItems && isFree,
        extraRestoreEpoch = filterCloseEpoch,
    )
}

/** What a tab shows below its header: shelves, posters, or a card that says why there is nothing. */
private data class MediaTabContent(
    val shelves: List<Pair<String, List<UnifiedMediaItem>>> = emptyList(),
    val posters: List<UnifiedMediaItem> = emptyList(),
    val emptyCard: MediaEmptyCard? = null,
)

private data class MediaEmptyCard(
    val title: String,
    val message: String,
    val actionLabel: String?,
    val onAction: (() -> Unit)?,
)

@Composable
private fun rememberMediaTabContent(
    selectedTab: MediaSubTab,
    isConnected: Boolean,
    libraryState: JellyfinLibraryUiState,
    unifiedCatalog: UnifiedMediaCatalog,
    filtered: FilteredMediaState,
    onRefresh: () -> Unit,
    resetFiltersAction: (() -> Unit)?,
): MediaTabContent {
    val filterActive = filtered.filter.isActive
    if (selectedTab == MediaSubTab.DISCOVER && !filterActive) {
        val shelves = rememberDiscoverShelves(isConnected, libraryState, unifiedCatalog)
        val emptyCard =
            MediaEmptyCard(
                title = stringResource(R.string.ui_your_video_library_is_empty),
                message = stringResource(R.string.ui_connect_to_jellyfin_or_add_local_files_to),
                actionLabel = stringResource(R.string.ui_refresh_library),
                onAction = onRefresh,
            )
        return MediaTabContent(shelves = shelves, emptyCard = emptyCard.takeIf { shelves.isEmpty() && !libraryState.isLoading })
    }
    val (posters, emptyTitle) =
        when (selectedTab) {
            MediaSubTab.DISCOVER -> filtered.all to "No matching movies or shows"
            MediaSubTab.MOVIES -> filtered.movies to if (filterActive) "No matching movies" else "No movies in library"
            MediaSubTab.TV_SHOWS -> filtered.shows to if (filterActive) "No matching TV shows" else "No TV shows in library"
        }
    val emptyMessage =
        if (resetFiltersAction != null) {
            stringResource(R.string.ui_try_clearing_or_adjusting_your_active_search_and)
        } else {
            stringResource(R.string.ui_try_refreshing_your_library_or_pick_movies_tv)
        }
    val emptyCard = MediaEmptyCard(emptyTitle, emptyMessage, if (resetFiltersAction != null) "Reset Filters" else null, resetFiltersAction)
    return MediaTabContent(posters = posters, emptyCard = emptyCard.takeIf { posters.isEmpty() })
}

@Composable
private fun rememberDiscoverShelves(
    isConnected: Boolean,
    libraryState: JellyfinLibraryUiState,
    unifiedCatalog: UnifiedMediaCatalog,
): List<Pair<String, List<UnifiedMediaItem>>> =
    remember(isConnected, libraryState.continueWatching, libraryState.nextUp, unifiedCatalog) {
        val unifiedById = (unifiedCatalog.movies + unifiedCatalog.tvShows).associateBy { it.item.id }
        val fromServer: (List<JellyfinMediaItem>) -> List<UnifiedMediaItem> = { items ->
            if (isConnected) {
                items.map { unifiedById[it.id] ?: UnifiedMediaItem(it, isStreaming = true, isLocal = false) }
            } else {
                emptyList()
            }
        }
        listOf(
            "Continue Watching" to fromServer(libraryState.continueWatching),
            "Next Up" to fromServer(libraryState.nextUp),
            "Movies" to unifiedCatalog.movies.take(20),
            "TV Shows" to unifiedCatalog.tvShows.take(20),
        ).filter { it.second.isNotEmpty() }
    }

/**
 * One grid for everything a tab can show, with the header always its first item. The search box is in that header:
 * a layout of its own for shelves, results or no results would replace the box while the user is typing in it.
 */
@Composable
private fun MediaTabBody(
    content: MediaTabContent,
    gridColumns: Int,
    focusTargets: MediaTabFocusTargets,
    cardCallbacks: MediaCardCallbacks,
    headerContent: @Composable () -> Unit,
    gridState: LazyGridState,
    modifier: Modifier = Modifier,
) {
    val clampedCols = resolveEffectiveGridColumns(gridColumns, isCompactPortrait = rememberIsCompactPortrait()).coerceIn(2, 7)
    val coroutineScope = rememberCoroutineScope()
    val scrollUpModifier =
        Modifier.scrollToTopFromFirstRow(
            isScrolledPastTop = {
                shouldScrollToHeaderOnUp(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset)
            },
            onScrollToTop = { coroutineScope.launch { gridState.animateScrollToItem(0) } },
            onScrollToHeaderOnUp = {
                coroutineScope.launchScrollToHeader({ gridState.animateScrollToItem(0) }, focusTargets.header)
            },
        )
    val dockClearanceDp = dev.odindeck.launcher.core.config.LocalBottomDockClearanceDp.current
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = if (clampedCols >= 5) 128.dp else 148.dp),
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
        item(key = "media_header", span = { GridItemSpan(maxLineSpan) }) {
            headerContent()
        }
        content.emptyCard?.let { card ->
            item(key = "media_empty", span = { GridItemSpan(maxLineSpan) }) {
                ConsoleEmptyStateCard(
                    icon = Icons.Rounded.Movie,
                    title = card.title,
                    message = card.message,
                    primaryActionLabel = card.actionLabel,
                    onPrimaryAction = card.onAction,
                )
            }
        }
        content.shelves.forEachIndexed { shelfIndex, (title, items) ->
            item(key = "shelf_$title", span = { GridItemSpan(maxLineSpan) }) {
                MediaShelfRow(
                    title = title,
                    items = items,
                    gridColumns = gridColumns,
                    firstItemFocusRequester = if (shelfIndex == 0) focusTargets.firstItem else null,
                    upModifier = if (shelfIndex == 0) scrollUpModifier else Modifier,
                    cardCallbacks = cardCallbacks,
                )
            }
        }
        gridItemsIndexed(
            content.posters,
            key = { _, u -> u.item.id },
            contentType = { _, _ -> "media_grid_poster" },
        ) { index, unified ->
            val cardModifier =
                Modifier
                    .let { if (index == 0) it.focusRequester(focusTargets.firstItem) else it }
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

private data class FilteredMediaState(
    val catalog: UnifiedMediaCatalog,
    val filter: MediaFilterState,
    val availableGenres: List<String>,
    val all: List<UnifiedMediaItem>,
    val movies: List<UnifiedMediaItem>,
    val shows: List<UnifiedMediaItem>,
)

/** Filters away from the main thread: thousands of films on every letter would keep the keyboard waiting. */
@Composable
private fun rememberFilteredMedia(
    unifiedCatalog: UnifiedMediaCatalog,
    filterState: MediaFilterState,
): FilteredMediaState {
    var filtered by remember { mutableStateOf(computeFilteredMedia(unifiedCatalog, filterState)) }
    LaunchedEffect(unifiedCatalog, filterState) {
        if (filtered.catalog !== unifiedCatalog || filtered.filter != filterState) {
            filtered = withContext(Dispatchers.Default) { computeFilteredMedia(unifiedCatalog, filterState) }
        }
    }
    return filtered
}

private fun computeFilteredMedia(
    unifiedCatalog: UnifiedMediaCatalog,
    filterState: MediaFilterState,
): FilteredMediaState {
    val allUnified = (unifiedCatalog.movies + unifiedCatalog.tvShows).distinctBy { it.item.id }
    val typeAllFilter = filterState.copy(typeFilter = MediaTypeFilter.ALL)
    return FilteredMediaState(
        catalog = unifiedCatalog,
        filter = filterState,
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
