package dev.odindeck.launcher.ui.jellyfin

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.data.jellyfin.offline.LocalVideoFile
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleFilterChip
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTonalButton
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.input.blockFocusEntry
import dev.odindeck.launcher.ui.input.launchScrollToHeader
import dev.odindeck.launcher.ui.input.rememberStageFocusRestoreEpoch
import dev.odindeck.launcher.ui.input.scrollToTopOnUp
import dev.odindeck.launcher.ui.input.shouldScrollToHeaderOnUp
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
) {
    val hasLocalAccess =
        downloadsState.hasAnyDownloadsOrLocalFolder || downloadsState.localVideos.isNotEmpty()
    if (!connectionState.isConnected && !hasLocalAccess) {
        MediaDisconnectedEmptyState(onOpenSettings = onOpenSettings, modifier = modifier)
        return
    }
    val initialTab = resolveInitialMediaSubTab(connectionState.isConnected)
    var selectedTab by rememberSaveable { mutableStateOf(initialTab) }
    val unifiedCatalog =
        remember(libraryState.movies, libraryState.tvShows, downloadsState.localVideos) {
            buildUnifiedMediaCatalog(
                streamingMovies = if (connectionState.isConnected) libraryState.movies else emptyList(),
                streamingShows = if (connectionState.isConnected) libraryState.tvShows else emptyList(),
                localVideos = downloadsState.localVideos,
            )
        }
    val filterState = filterConfig.filterState
    val filtered = remember(unifiedCatalog, filterState) { computeFilteredMedia(unifiedCatalog, filterState) }
    val hasLibraryItems = hasVisibleMediaItems(selectedTab, filterState.isActive, connectionState.isConnected, libraryState, filtered)
    val libraryFirstFocus = remember { FocusRequester() }
    val headerFirstFocus = remember { FocusRequester() }
    val filterActive = filterState.isActive
    val headerFocusTarget = if (!filterActive) headerFirstFocus else null
    val downFocusTarget = if (hasLibraryItems && !filterActive) libraryFirstFocus else null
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
        if (connectionState.isConnected) onRefresh()
        onRefreshLocal()
    }

    val headerContent: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth()) {
            MediaSubTabHeader(
                selectedTab = selectedTab,
                serverName = resolveMediaServerLabel(connectionState),
                isLoading = libraryState.isLoading || downloadsState.isScanning,
                showFilterBar = filterConfig.showFilterBar,
                isFilterActive = filterActive,
                headerFirstFocus = headerFirstFocus,
                downFocusTarget = downFocusTarget,
                onSelectTab = { selectedTab = it },
                onToggleFilterBar = filterConfig.onToggleFilterBar,
                onRefresh = refreshAction,
                modifier = Modifier.blockFocusEntry(filterConfig.showFilterBar),
            )
            MediaFilterSection(selectedTab = selectedTab, availableGenres = filtered.availableGenres, filterConfig = filterConfig)
            if (libraryState.isLoading || downloadsState.isScanning) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(3.dp))
            }
            if (connectionState.isConnected) {
                libraryState.errorMessage?.let { error ->
                    MediaErrorBanner(error, libraryState.isUnauthorized, onRetry = refreshAction, onOpenSettings = onOpenSettings)
                }
            }
        }
    }
    MediaTabBody(
        selectedTab = selectedTab,
        filterActive = filterActive,
        isConnected = connectionState.isConnected,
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
        modifier = modifier.fillMaxSize(),
    )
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
private fun MediaFilterSection(
    selectedTab: MediaSubTab,
    availableGenres: List<String>,
    filterConfig: MediaFilterConfig,
) {
    if (filterConfig.showFilterBar) {
        MediaFilterBar(
            filter = filterConfig.filterState,
            availableGenres = availableGenres,
            showTypeFilter = selectedTab == MediaSubTab.DISCOVER,
            activeEditingFieldKey = filterConfig.activeEditingFieldKey,
            onRequestEditField = filterConfig.onEditingFieldChange,
            onFilterChange = filterConfig.onFilterChange,
            modifier = Modifier.padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding, vertical = 4.dp),
            isActiveLayer = filterConfig.isActiveLayer,
        )
    } else if (filterConfig.filterState.isActive) {
        ActiveMediaFilterSummaryStrip(
            filter = filterConfig.filterState,
            onEditFilters = filterConfig.onToggleFilterBar,
            onResetFilters = { filterConfig.onFilterChange(MediaFilterState()) },
            modifier = Modifier.padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding, vertical = 4.dp),
        )
    }
}

@Composable
private fun MediaSubTabHeader(
    selectedTab: MediaSubTab,
    serverName: String,
    isLoading: Boolean,
    showFilterBar: Boolean,
    isFilterActive: Boolean,
    headerFirstFocus: FocusRequester,
    downFocusTarget: FocusRequester?,
    onSelectTab: (MediaSubTab) -> Unit,
    onToggleFilterBar: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val downLink = if (downFocusTarget != null) Modifier.focusProperties { down = downFocusTarget } else Modifier
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding, vertical = 10.dp),
    ) {
        MediaSubTab.entries.forEach { tab ->
            ConsoleFilterChip(
                selected = tab == selectedTab,
                onClick = { onSelectTab(tab) },
                focusRequester = if (tab == selectedTab) headerFirstFocus else null,
                modifier = downLink,
                label = { Text(tab.label, maxLines = 1, softWrap = false) },
            )
        }
        Spacer(Modifier.weight(1f))
        if (serverName.isNotBlank()) {
            Text(
                text = serverName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 4.dp),
            )
        }
        ConsoleFilterChip(
            selected = showFilterBar || isFilterActive,
            onClick = onToggleFilterBar,
            modifier = downLink,
            leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text(if (isFilterActive) "Filter •" else "Filter", maxLines = 1, softWrap = false) },
        )
        ConsoleOutlinedButton(onClick = onRefresh, enabled = !isLoading, modifier = downLink) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Refresh", maxLines = 1, softWrap = false)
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
                text = if (isUnauthorized) "Session expired: $message" else message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            ConsoleTonalButton(onClick = onRetry) { Text("Retry", maxLines = 1) }
            ConsoleOutlinedButton(onClick = onOpenSettings) {
                Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Settings", maxLines = 1)
            }
        }
    }
}

@Composable
private fun MediaDiscoverContent(
    isConnected: Boolean,
    libraryState: JellyfinLibraryUiState,
    unifiedCatalog: UnifiedMediaCatalog,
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
        Column(modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            headerContent?.invoke()
            ConsoleEmptyStateCard(
                icon = Icons.Rounded.Movie,
                title = "Your media library is empty",
                message = "Connect to Jellyfin or add local files to your Movies / TV SAF folders, then tap Refresh.",
                primaryActionLabel = "Refresh Library",
                onPrimaryAction = onRefresh,
            )
        }
        return
    }
    val coroutineScope = rememberCoroutineScope()
    val isScrolledPastTop = {
        shouldScrollToHeaderOnUp(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
    }
    val scrollUpModifier =
        Modifier.scrollToTopOnUp(
            isScrolledPastTop = isScrolledPastTop,
            onScrollToTop = {
                coroutineScope.launchScrollToHeader({ listState.animateScrollToItem(0) }, headerFocusRequester)
            },
        )
    LazyColumn(
        state = listState,
        contentPadding =
            PaddingValues(
                horizontal = ConsoleScreenChrome.ScreenHorizontalPadding,
                vertical = 8.dp,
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
    firstItemFocusRequester: FocusRequester?,
    upModifier: Modifier,
    cardCallbacks: MediaCardCallbacks,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
        ) {
            itemsIndexed(items, key = { _, u -> u.item.id }, contentType = { _, _ -> "media_poster" }) { index, unified ->
                val cardModifier =
                    Modifier
                        .width(136.dp)
                        .let { if (index == 0 && firstItemFocusRequester != null) it.focusRequester(firstItemFocusRequester) else it }
                        .then(upModifier)
                MediaPosterCard(
                    item = unified.item,
                    isStreaming = unified.isStreaming,
                    isLocal = unified.isLocal,
                    onClick = { cardCallbacks.onSelect(unified) },
                    onLongClick = { cardCallbacks.onOpenDetails(unified) },
                    onFocused = { cardCallbacks.onFocus?.invoke(unified) },
                    modifier = cardModifier,
                )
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
        Column(modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            headerContent?.invoke()
            ConsoleEmptyStateCard(
                icon = Icons.Rounded.Movie,
                title = emptyTitle,
                message =
                    if (onResetFilters != null) {
                        "Try clearing or adjusting your active search and filters."
                    } else {
                        "Try refreshing your library or pick Movies / TV SAF folders in Settings."
                    },
                primaryActionLabel = if (onResetFilters != null) "Reset Filters" else null,
                onPrimaryAction = onResetFilters,
            )
        }
        return
    }
    val clampedCols = gridColumns.coerceIn(3, 7)
    val coroutineScope = rememberCoroutineScope()
    val isScrolledPastTop = {
        shouldScrollToHeaderOnUp(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset)
    }
    val scrollUpModifier =
        Modifier.scrollToTopOnUp(
            isScrolledPastTop = isScrolledPastTop,
            onScrollToTop = {
                coroutineScope.launchScrollToHeader({ gridState.animateScrollToItem(0) }, headerFocusRequester)
            },
        )
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(clampedCols),
        contentPadding =
            PaddingValues(
                horizontal = ConsoleScreenChrome.ScreenHorizontalPadding,
                vertical = 10.dp,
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
                onClick = { cardCallbacks.onSelect(unified) },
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
private fun MediaDisconnectedEmptyState(
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ConsoleEmptyStateCard(
        icon = Icons.Rounded.Movie,
        title = "Connect your Jellyfin server",
        message = "Sign in with Quick Connect or username & password in Settings -> Jellyfin Media, or pick Movies / TV SAF Folders.",
        primaryActionLabel = "Configure Jellyfin",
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

private fun resolveMediaServerLabel(connectionState: JellyfinConnectionUiState): String =
    if (connectionState.isConnected) {
        connectionState.serverName.ifBlank { connectionState.baseUrl }
    } else {
        "Offline • Local Library"
    }
