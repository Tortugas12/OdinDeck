package dev.odindeck.launcher.ui.jellyfin

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.data.jellyfin.JellyfinMediaItem
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleFilterChip
import dev.odindeck.launcher.ui.components.ConsoleOutlinedButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTonalButton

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
) {
    if (!connectionState.isConnected) {
        ConsoleEmptyStateCard(
            icon = Icons.Rounded.Movie,
            title = "Connect your Jellyfin server",
            message = "Sign in with Quick Connect or username & password in Settings -> Jellyfin Media.",
            primaryActionLabel = "Configure Jellyfin",
            onPrimaryAction = onOpenSettings,
            modifier = modifier,
        )
        return
    }
    var selectedTab by rememberSaveable { mutableStateOf(MediaSubTab.DISCOVER) }
    val filterState = filterConfig.filterState
    val allMediaItems =
        remember(libraryState.movies, libraryState.tvShows) {
            (libraryState.movies + libraryState.tvShows).distinctBy { it.id }
        }
    val availableGenres = remember(allMediaItems) { extractMediaGenres(allMediaItems) }
    val resetFiltersAction: (() -> Unit)? =
        if (filterState.isActive) {
            { filterConfig.onFilterChange(MediaFilterState()) }
        } else {
            null
        }
    Column(modifier = modifier.fillMaxSize()) {
        MediaSubTabHeader(
            selectedTab = selectedTab,
            serverName = connectionState.serverName.ifBlank { connectionState.baseUrl },
            isLoading = libraryState.isLoading,
            showFilterBar = filterConfig.showFilterBar,
            isFilterActive = filterState.isActive,
            onSelectTab = { selectedTab = it },
            onToggleFilterBar = filterConfig.onToggleFilterBar,
            onRefresh = onRefresh,
        )
        MediaFilterSection(
            selectedTab = selectedTab,
            availableGenres = availableGenres,
            filterConfig = filterConfig,
        )
        if (libraryState.isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(3.dp))
        }
        libraryState.errorMessage?.let { error ->
            MediaErrorBanner(
                message = error,
                isUnauthorized = libraryState.isUnauthorized,
                onRetry = onRefresh,
                onOpenSettings = onOpenSettings,
            )
        }
        when (selectedTab) {
            MediaSubTab.DISCOVER ->
                if (filterState.isActive) {
                    val filtered = remember(allMediaItems, filterState) { applyMediaFilters(allMediaItems, filterState) }
                    MediaPosterGrid(filtered, gridColumns, "No matching movies or shows", onSelectItem, resetFiltersAction)
                } else {
                    MediaDiscoverContent(libraryState, onSelectItem, onRefresh)
                }
            MediaSubTab.MOVIES -> {
                val filteredMovies =
                    remember(libraryState.movies, filterState) {
                        applyMediaFilters(libraryState.movies, filterState.copy(typeFilter = MediaTypeFilter.ALL))
                    }
                val emptyTitle = if (filterState.isActive) "No matching movies" else "No movies in library"
                MediaPosterGrid(filteredMovies, gridColumns, emptyTitle, onSelectItem, resetFiltersAction)
            }
            MediaSubTab.TV_SHOWS -> {
                val filteredShows =
                    remember(libraryState.tvShows, filterState) {
                        applyMediaFilters(libraryState.tvShows, filterState.copy(typeFilter = MediaTypeFilter.ALL))
                    }
                val emptyTitle = if (filterState.isActive) "No matching TV shows" else "No TV shows in library"
                MediaPosterGrid(filteredShows, gridColumns, emptyTitle, onSelectItem, resetFiltersAction)
            }
        }
    }
}

@Composable
private fun MediaFilterSection(
    selectedTab: MediaSubTab,
    availableGenres: List<String>,
    filterConfig: MediaFilterConfig,
) {
    AnimatedVisibility(visible = filterConfig.showFilterBar) {
        MediaFilterBar(
            filter = filterConfig.filterState,
            availableGenres = availableGenres,
            showTypeFilter = selectedTab == MediaSubTab.DISCOVER,
            activeEditingFieldKey = filterConfig.activeEditingFieldKey,
            onRequestEditField = filterConfig.onEditingFieldChange,
            onFilterChange = filterConfig.onFilterChange,
            modifier = Modifier.padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding, vertical = 4.dp),
        )
    }
    AnimatedVisibility(visible = !filterConfig.showFilterBar && filterConfig.filterState.isActive) {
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
    onSelectTab: (MediaSubTab) -> Unit,
    onToggleFilterBar: () -> Unit,
    onRefresh: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = ConsoleScreenChrome.ScreenHorizontalPadding, vertical = 10.dp),
    ) {
        MediaSubTab.entries.forEach { tab ->
            ConsoleFilterChip(
                selected = tab == selectedTab,
                onClick = { onSelectTab(tab) },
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
            leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text(if (isFilterActive) "Filter •" else "Filter", maxLines = 1, softWrap = false) },
        )
        ConsoleOutlinedButton(onClick = onRefresh, enabled = !isLoading) {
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
    onSelectItem: (JellyfinMediaItem) -> Unit,
    onRefresh: () -> Unit,
) {
    val hasAny =
        libraryState.continueWatching.isNotEmpty() ||
            libraryState.nextUp.isNotEmpty() ||
            libraryState.movies.isNotEmpty() ||
            libraryState.tvShows.isNotEmpty()
    if (!hasAny && !libraryState.isLoading) {
        ConsoleEmptyStateCard(
            icon = Icons.Rounded.Movie,
            title = "Your Jellyfin library is empty",
            message = "Add movies or TV shows on your Jellyfin server, then tap Refresh.",
            primaryActionLabel = "Refresh Library",
            onPrimaryAction = onRefresh,
        )
        return
    }
    LazyColumn(
        contentPadding =
            PaddingValues(
                horizontal = ConsoleScreenChrome.ScreenHorizontalPadding,
                vertical = 8.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (libraryState.continueWatching.isNotEmpty()) {
            item(key = "cw_row") { MediaShelfRow("Continue Watching", libraryState.continueWatching, onSelectItem) }
        }
        if (libraryState.nextUp.isNotEmpty()) {
            item(key = "next_up_row") { MediaShelfRow("Next Up", libraryState.nextUp, onSelectItem) }
        }
        if (libraryState.movies.isNotEmpty()) {
            item(key = "movies_row") { MediaShelfRow("Movies", libraryState.movies.take(20), onSelectItem) }
        }
        if (libraryState.tvShows.isNotEmpty()) {
            item(key = "shows_row") { MediaShelfRow("TV Shows", libraryState.tvShows.take(20), onSelectItem) }
        }
    }
}

@Composable
private fun MediaShelfRow(
    title: String,
    items: List<JellyfinMediaItem>,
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
            items(items, key = { it.id }, contentType = { "media_poster" }) { item ->
                MediaPosterCard(
                    item = item,
                    onClick = { onSelectItem(item) },
                    modifier = Modifier.width(136.dp),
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
    onSelectItem: (JellyfinMediaItem) -> Unit,
    onResetFilters: (() -> Unit)? = null,
) {
    if (items.isEmpty()) {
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
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(gridColumns.coerceIn(3, 7)),
        contentPadding =
            PaddingValues(
                horizontal = ConsoleScreenChrome.ScreenHorizontalPadding,
                vertical = 10.dp,
            ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(items, key = { it.id }, contentType = { "media_grid_poster" }) { item ->
            MediaPosterCard(item = item, onClick = { onSelectItem(item) })
        }
    }
}
