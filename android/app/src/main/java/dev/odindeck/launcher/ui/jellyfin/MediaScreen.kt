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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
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
) {
    val hasLocalAccess = !downloadsState.localFolderUri.isNullOrBlank() || downloadsState.localVideos.isNotEmpty()
    if (!connectionState.isConnected && !hasLocalAccess) {
        MediaDisconnectedEmptyState(onOpenSettings = onOpenSettings, modifier = modifier)
        return
    }
    val initialTab = if (connectionState.isConnected) MediaSubTab.DISCOVER else MediaSubTab.LOCAL
    var selectedTab by rememberSaveable { mutableStateOf(initialTab) }
    val filterState = filterConfig.filterState
    val filtered = remember(libraryState, filterState) { computeFilteredMedia(libraryState, filterState) }
    val hasLibraryItems = hasVisibleMediaItems(selectedTab, filterState.isActive, libraryState, filtered, downloadsState)
    val libraryFirstFocus = remember { FocusRequester() }
    val headerFirstFocus = remember { FocusRequester() }
    val filterActive = filterState.isActive
    val headerFocusTarget = if (!filterActive) headerFirstFocus else null
    val downFocusTarget = if (hasLibraryItems && !filterActive) libraryFirstFocus else null
    MediaScreenFocusEffects(selectedTab, filterActive, hasLibraryItems, filterConfig.showFilterBar, libraryFirstFocus, headerFirstFocus)
    val resetFiltersAction: (() -> Unit)? = if (filterActive) ({ filterConfig.onFilterChange(MediaFilterState()) }) else null

    val headerContent: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth()) {
            MediaSubTabHeader(
                selectedTab = selectedTab,
                serverName = connectionState.serverName.ifBlank { connectionState.baseUrl },
                isLoading = libraryState.isLoading,
                showFilterBar = filterConfig.showFilterBar,
                isFilterActive = filterActive,
                headerFirstFocus = headerFirstFocus,
                downFocusTarget = downFocusTarget,
                onSelectTab = { selectedTab = it },
                onToggleFilterBar = filterConfig.onToggleFilterBar,
                onRefresh = onRefresh,
                modifier = Modifier.blockFocusEntry(filterConfig.showFilterBar),
            )
            MediaFilterSection(selectedTab = selectedTab, availableGenres = filtered.availableGenres, filterConfig = filterConfig)
            if (libraryState.isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(3.dp))
            libraryState.errorMessage?.let { error ->
                MediaErrorBanner(error, libraryState.isUnauthorized, onRetry = onRefresh, onOpenSettings = onOpenSettings)
            }
        }
    }
    MediaTabBody(
        selectedTab = selectedTab,
        filterActive = filterActive,
        libraryState = libraryState,
        filteredAll = filtered.all,
        filteredMovies = filtered.movies,
        filteredShows = filtered.shows,
        gridColumns = gridColumns,
        focusTargets = MediaTabFocusTargets(libraryFirstFocus, headerFocusTarget),
        onSelectItem = onSelectItem,
        onRefresh = onRefresh,
        resetFiltersAction = resetFiltersAction,
        downloadsState = downloadsState,
        onPlayLocalVideo = onPlayLocalVideo,
        onOpenSettings = onOpenSettings,
        onRefreshLocal = onRefreshLocal,
        headerContent = headerContent,
        modifier = modifier.fillMaxSize(),
    )
}

private data class MediaTabFocusTargets(
    val firstItem: FocusRequester,
    val header: FocusRequester?,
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
    libraryState: JellyfinLibraryUiState,
    filteredAll: List<JellyfinMediaItem>,
    filteredMovies: List<JellyfinMediaItem>,
    filteredShows: List<JellyfinMediaItem>,
    gridColumns: Int,
    focusTargets: MediaTabFocusTargets,
    onSelectItem: (JellyfinMediaItem) -> Unit,
    onRefresh: () -> Unit,
    resetFiltersAction: (() -> Unit)?,
    downloadsState: JellyfinDownloadsUiState = JellyfinDownloadsUiState(),
    onPlayLocalVideo: (LocalVideoFile) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onRefreshLocal: () -> Unit = {},
    headerContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    when (selectedTab) {
        MediaSubTab.DISCOVER ->
            if (filterActive) {
                MediaPosterGrid(
                    items = filteredAll,
                    gridColumns = gridColumns,
                    emptyTitle = "No matching movies or shows",
                    firstItemFocusRequester = focusTargets.firstItem,
                    headerFocusRequester = focusTargets.header,
                    onSelectItem = onSelectItem,
                    onResetFilters = resetFiltersAction,
                    headerContent = headerContent,
                    modifier = modifier,
                )
            } else {
                MediaDiscoverContent(
                    libraryState = libraryState,
                    firstItemFocusRequester = focusTargets.firstItem,
                    headerFocusRequester = focusTargets.header,
                    onSelectItem = onSelectItem,
                    onRefresh = onRefresh,
                    headerContent = headerContent,
                    modifier = modifier,
                )
            }
        MediaSubTab.MOVIES ->
            MediaPosterGrid(
                items = filteredMovies,
                gridColumns = gridColumns,
                emptyTitle = if (filterActive) "No matching movies" else "No movies in library",
                firstItemFocusRequester = focusTargets.firstItem,
                headerFocusRequester = focusTargets.header,
                onSelectItem = onSelectItem,
                onResetFilters = resetFiltersAction,
                headerContent = headerContent,
                modifier = modifier,
            )
        MediaSubTab.TV_SHOWS ->
            MediaPosterGrid(
                items = filteredShows,
                gridColumns = gridColumns,
                emptyTitle = if (filterActive) "No matching TV shows" else "No TV shows in library",
                firstItemFocusRequester = focusTargets.firstItem,
                headerFocusRequester = focusTargets.header,
                onSelectItem = onSelectItem,
                onResetFilters = resetFiltersAction,
                headerContent = headerContent,
                modifier = modifier,
            )
        MediaSubTab.LOCAL ->
            LocalMediaTabContent(
                downloadsState = downloadsState,
                gridColumns = gridColumns,
                firstItemFocusRequester = focusTargets.firstItem,
                headerFocusRequester = focusTargets.header,
                onPlayLocalVideo = onPlayLocalVideo,
                onOpenSettings = onOpenSettings,
                onRefreshLocal = onRefreshLocal,
                headerContent = headerContent,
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
    libraryState: JellyfinLibraryUiState,
    firstItemFocusRequester: FocusRequester,
    headerFocusRequester: FocusRequester?,
    onSelectItem: (JellyfinMediaItem) -> Unit,
    onRefresh: () -> Unit,
    headerContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val shelves =
        listOf(
            "Continue Watching" to libraryState.continueWatching,
            "Next Up" to libraryState.nextUp,
            "Movies" to libraryState.movies.take(20),
            "TV Shows" to libraryState.tvShows.take(20),
        ).filter { it.second.isNotEmpty() }
    if (shelves.isEmpty() && !libraryState.isLoading) {
        Column(modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            headerContent?.invoke()
            ConsoleEmptyStateCard(
                icon = Icons.Rounded.Movie,
                title = "Your Jellyfin library is empty",
                message = "Add movies or TV shows on your Jellyfin server, then tap Refresh.",
                primaryActionLabel = "Refresh Library",
                onPrimaryAction = onRefresh,
            )
        }
        return
    }
    val listState = rememberLazyListState()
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
                    onSelectItem = onSelectItem,
                )
            }
        }
    }
}

@Composable
private fun MediaShelfRow(
    title: String,
    items: List<JellyfinMediaItem>,
    firstItemFocusRequester: FocusRequester?,
    upModifier: Modifier,
    onSelectItem: (JellyfinMediaItem) -> Unit,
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
            itemsIndexed(items, key = { _, item -> item.id }, contentType = { _, _ -> "media_poster" }) { index, item ->
                val cardModifier =
                    Modifier
                        .width(136.dp)
                        .let { if (index == 0 && firstItemFocusRequester != null) it.focusRequester(firstItemFocusRequester) else it }
                        .then(upModifier)
                MediaPosterCard(
                    item = item,
                    onClick = { onSelectItem(item) },
                    modifier = cardModifier,
                )
            }
        }
    }
}

@Composable
private fun MediaPosterGrid(
    items: List<JellyfinMediaItem>,
    gridColumns: Int,
    emptyTitle: String,
    firstItemFocusRequester: FocusRequester,
    headerFocusRequester: FocusRequester?,
    onSelectItem: (JellyfinMediaItem) -> Unit,
    onResetFilters: (() -> Unit)? = null,
    headerContent: (@Composable () -> Unit)? = null,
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
                        "Try refreshing your library or check your Jellyfin user permissions."
                    },
                primaryActionLabel = if (onResetFilters != null) "Reset Filters" else null,
                onPrimaryAction = onResetFilters,
            )
        }
        return
    }
    val clampedCols = gridColumns.coerceIn(3, 7)
    val gridState = rememberLazyGridState()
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
        gridItemsIndexed(items, key = { _, item -> item.id }, contentType = { _, _ -> "media_grid_poster" }) { index, item ->
            val cardModifier =
                Modifier
                    .let { if (index == 0) it.focusRequester(firstItemFocusRequester) else it }
                    .let { if (index < clampedCols) it.then(scrollUpModifier) else it }
            MediaPosterCard(
                item = item,
                onClick = { onSelectItem(item) },
                modifier = cardModifier,
            )
        }
    }
}

private data class FilteredMediaState(
    val availableGenres: List<String>,
    val all: List<JellyfinMediaItem>,
    val movies: List<JellyfinMediaItem>,
    val shows: List<JellyfinMediaItem>,
)

private fun computeFilteredMedia(
    libraryState: JellyfinLibraryUiState,
    filterState: MediaFilterState,
): FilteredMediaState {
    val allMediaItems = (libraryState.movies + libraryState.tvShows).distinctBy { it.id }
    val typeAllFilter = filterState.copy(typeFilter = MediaTypeFilter.ALL)
    return FilteredMediaState(
        availableGenres = extractMediaGenres(allMediaItems),
        all = if (filterState.isActive) applyMediaFilters(allMediaItems, filterState) else emptyList(),
        movies = applyMediaFilters(libraryState.movies, typeAllFilter),
        shows = applyMediaFilters(libraryState.tvShows, typeAllFilter),
    )
}

private fun hasVisibleMediaItems(
    selectedTab: MediaSubTab,
    filterActive: Boolean,
    libraryState: JellyfinLibraryUiState,
    filtered: FilteredMediaState,
    downloadsState: JellyfinDownloadsUiState,
): Boolean =
    when (selectedTab) {
        MediaSubTab.DISCOVER ->
            if (filterActive) {
                filtered.all.isNotEmpty()
            } else {
                libraryState.continueWatching.isNotEmpty() ||
                    libraryState.nextUp.isNotEmpty() ||
                    libraryState.movies.isNotEmpty() ||
                    libraryState.tvShows.isNotEmpty()
            }
        MediaSubTab.MOVIES -> filtered.movies.isNotEmpty()
        MediaSubTab.TV_SHOWS -> filtered.shows.isNotEmpty()
        MediaSubTab.LOCAL -> downloadsState.localVideos.isNotEmpty()
    }

@Composable
private fun MediaDisconnectedEmptyState(
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ConsoleEmptyStateCard(
        icon = Icons.Rounded.Movie,
        title = "Connect your Jellyfin server",
        message = "Sign in with Quick Connect or username & password in Settings -> Jellyfin Media, or pick a Local Video Folder.",
        primaryActionLabel = "Configure Jellyfin",
        onPrimaryAction = onOpenSettings,
        modifier = modifier,
    )
}
