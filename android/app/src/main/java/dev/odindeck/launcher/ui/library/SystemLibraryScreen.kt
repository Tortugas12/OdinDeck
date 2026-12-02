package dev.odindeck.launcher.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import dev.odindeck.launcher.core.model.FilterState
import dev.odindeck.launcher.core.model.GameItem
import dev.odindeck.launcher.core.model.PlatformItem
import dev.odindeck.launcher.core.model.SourceType
import dev.odindeck.launcher.ui.components.ConsoleEmptyStateCard
import dev.odindeck.launcher.ui.components.ConsoleHeaderIconButton
import dev.odindeck.launcher.ui.components.ConsoleScreenChrome
import dev.odindeck.launcher.ui.components.ConsoleTabHeader
import dev.odindeck.launcher.ui.components.SquareGameTile
import dev.odindeck.launcher.ui.components.UnifiedFilterBar
import dev.odindeck.launcher.ui.input.LocalFocusMemoryStore
import dev.odindeck.launcher.ui.input.RequestInitialFocus
import dev.odindeck.launcher.ui.systems.SystemIconBadge
import dev.odindeck.launcher.ui.theme.LocalThemePack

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
    onScrapeSystemArtwork: (() -> Unit)? = null,
    onWakePc: (() -> Unit)? = null,
    onOpenQuickActions: ((GameItem) -> Unit)? = null,
    activeFilterEditingFieldKey: String? = null,
    onFilterEditingFieldChange: ((String?) -> Unit)? = null,
) {
    val screenKey = platform?.let { "system:${it.id}" } ?: "tab:ALL_GAMES"
    val subtitle =
        if (platform == null) {
            "${games.count { it.isInstalled }} installed • ${games.size} shown • RomM, Local & Streaming"
        } else {
            "${games.count { it.isInstalled }} installed • ${games.size} shown"
        }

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
            leadingBadge =
                if (platform != null) {
                    {
                        SystemIconBadge(
                            slug = platform.fsSlug.ifBlank { platform.slug },
                            customIconPath = platform.customIconPath,
                            size = 40.dp,
                        )
                    }
                } else {
                    null
                },
            trailingContent = {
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
            },
        )

        AnimatedVisibility(visible = showFilterBar) {
            Column {
                Spacer(Modifier.height(10.dp))
                UnifiedFilterBar(
                    filter = filter,
                    onFilterChange = onFilterChange,
                    activeEditingFieldKey = activeFilterEditingFieldKey,
                    onRequestEditField = onFilterEditingFieldChange,
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        if (games.isEmpty()) {
            ConsoleEmptyStateCard(
                icon = Icons.Rounded.SportsEsports,
                title = if (platform == null) "No Games Found" else "No Games in ${platform.name}",
                message = "No games match the current filter. Try clearing your filter or syncing your libraries.",
                primaryActionLabel = "Sync Libraries",
                onPrimaryAction = onSyncNow,
            )
        } else {
            LibraryGamesGrid(
                screenKey = screenKey,
                games = games,
                onOpenGame = onOpenGame,
                onFocusGame = onFocusGame,
                onOpenQuickActions = onOpenQuickActions,
            )
        }
    }
}

@Composable
private fun LibraryGamesGrid(
    screenKey: String,
    games: List<GameItem>,
    onOpenGame: (GameItem) -> Unit,
    onFocusGame: (GameItem) -> Unit,
    onOpenQuickActions: ((GameItem) -> Unit)?,
) {
    val pack = LocalThemePack.current
    val focusMemory = LocalFocusMemoryStore.current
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
    val targetIndex = remember(screenKey, games) { focusMemory.resolveTargetIndex(screenKey, games.map { it.id }) }
    val initialFocus = remember(screenKey) { FocusRequester() }
    RequestInitialFocus(focusRequester = initialFocus, key = "$screenKey:${games.size}", enabled = games.isNotEmpty())

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(pack.gridColumns),
        contentPadding = ConsoleScreenChrome.GridContentPadding,
        horizontalArrangement = Arrangement.spacedBy(ConsoleScreenChrome.GridSpacing),
        verticalArrangement = Arrangement.spacedBy(ConsoleScreenChrome.GridSpacing),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexed(games, key = { _, g -> g.id }) { index, game ->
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
